package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestScouting;
import dev.primordia.core.nest.NestScouting.Kind;
import dev.primordia.core.nest.NestScouting.Sight;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Where;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A Nest's Scout on the server (Nest system design, step 6): what there is to see round a loaded Nest, the lead it tells
 * of at dawn, and its owner following it. The rules are in {@link NestScouting}. A Nest nobody is near tells of what its
 * Scout saw last; no chunk is loaded to look.
 */
public final class NestScouts {
    private NestScouts() {}

    /** At most this many things seen are kept. */
    private static final int KEPT = 16;

    static void register() {
        dev.primordia.neoforge.clock.WorldClock.everyPlayer(20, NestScouts::follow);
    }

    /** Everything worth telling {@code p} of within the Scout's range of a loaded Nest, in loaded chunks only. */
    static List<Sight> look(ServerLevel level, NestBlockEntity nest, ServerPlayer p, int pips) {
        BlockPos at = nest.getBlockPos();
        int range = NestScouting.range(pips);
        var met = Journals.get(p).species().keySet();
        List<Sight> out = new ArrayList<>();
        for (int cx = SectionPos.blockToSectionCoord(at.getX() - range); cx <= SectionPos.blockToSectionCoord(at.getX() + range); cx++)
            for (int cz = SectionPos.blockToSectionCoord(at.getZ() - range); cz <= SectionPos.blockToSectionCoord(at.getZ() + range); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                fossil(level, chunk).ifPresent(f -> out.add(sight(Kind.FOSSIL, "", f)));
                for (var be : chunk.getBlockEntities().values())
                    if (be instanceof HerdNestBlockEntity herd && !herd.species().isEmpty() && !met.contains(herd.species()))
                        out.add(sight(Kind.NEW_SPECIES, herd.speciesName(), herd.getBlockPos()));
            }
        Map<String, List<CreatureEntity>> herds = new HashMap<>();
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(range),
                c -> c.isAlive() && !c.isTame() && !c.isApex() && !c.isGiant() && !Raids.isRaider(c) && !Social.species(c).isEmpty())) {
            herds.computeIfAbsent(Social.species(c), k -> new ArrayList<>()).add(c);
            if (c.isAlpha()) out.add(sight(Kind.ALPHA, c.speciesName(), c.blockPosition()));
        }
        herds.forEach((species, herd) -> {
            CreatureEntity one = herd.get(0);
            if (!met.contains(species)) out.add(sight(Kind.NEW_SPECIES, one.speciesName(), one.blockPosition()));
            else if (herd.size() >= NestScouting.HERD) out.add(sight(Kind.HERD, one.speciesName(), one.blockPosition()));
        });
        out.removeIf(s -> s.distance(at.getX(), at.getZ()) > range);
        dev.primordia.neoforge.voyage.PlanetNests.waymark(level, p).ifPresent(out::add); // however far off
        out.sort(java.util.Comparator.comparing(Sight::kind).thenComparingDouble(s -> s.distance(at.getX(), at.getZ())));
        return out.size() > KEPT ? new ArrayList<>(out.subList(0, KEPT)) : out;
    }

    private static Sight sight(Kind kind, String what, BlockPos p) {
        return new Sight(kind, what, p.getX(), p.getY(), p.getZ());
    }

    /** One Fossil in this chunk, if it has any. Sections without one are skipped by their palette. */
    private static Optional<BlockPos> fossil(ServerLevel level, LevelChunk chunk) {
        var fossil = Primordia.FOSSIL.get();
        LevelChunkSection[] sections = chunk.getSections();
        for (int si = sections.length - 1; si >= 0; si--) {
            if (sections[si].hasOnlyAir() || !sections[si].maybeHas(s -> s.is(fossil))) continue;
            for (int i = 0; i < 4096; i++)
                if (sections[si].getBlockState(i & 15, i >> 8, i >> 4 & 15).is(fossil))
                    return Optional.of(new BlockPos(chunk.getPos().getMinBlockX() + (i & 15), (level.getSectionYFromSectionIndex(si) << 4) + (i >> 8), chunk.getPos().getMinBlockZ() + (i >> 4 & 15)));
        }
        return Optional.empty();
    }

    /** Looks round a loaded Nest again, if a fed Scout works there and its owner is in the world. */
    static void lookRound(ServerLevel level, NestBlockEntity nest) {
        int pips = nest.isCamp() ? campPips(level.getServer(), GlobalPos.of(level.dimension(), nest.getBlockPos())) : pips(nest.yard(), List.copyOf(nest.residents().values()));
        if (pips > 0 && level.getServer().getPlayerList().getPlayer(nest.owner()) instanceof ServerPlayer p) nest.yard().seen = look(level, nest, p, pips);
    }

    /** The best Scout's pips in the tribe whose camp this is, 0 for none or while it starves. One that isn't loaded counts for one. A tribe without a town has no Scouts: its guards, who walk the edge of its land, do this. */
    static int campPips(net.minecraft.server.MinecraftServer server, GlobalPos camp) {
        var tribe = dev.primordia.neoforge.tribe.Tribes.campAt(server, camp).filter(t -> !t.starving());
        ServerLevel level = server.getLevel(camp.dimension());
        if (tribe.isEmpty() || level == null) return 0;
        String scout = dev.primordia.core.job.JobCatalogue.SCOUT;
        boolean town = dev.primordia.neoforge.tribe.TribeUpgradeData.hasTown(server, tribe.get().id());
        int best = 0;
        for (var m : tribe.get().members()) {
            if (!m.role().equals(scout) && (town || !m.role().equals(dev.primordia.core.sim.Roles.GUARD))) continue;
            int pips = level.getEntity(m.id()) instanceof CreatureEntity c && c.genome().isPresent() ? NestJobs.ratings(c.genome(), c.work.days()).get(scout).pips() : 1;
            best = Math.max(best, Math.max(1, pips));
        }
        return best;
    }

    /** The best Scout's pips among the fed residents, 0 for no Scout. */
    static int pips(NestYard yard, List<Resident> living) {
        return NestDawnPay.workers(yard, living).stream().filter(w -> w.role().equals(dev.primordia.core.job.JobCatalogue.SCOUT)).mapToInt(w -> w.pips()).max().orElse(0);
    }

    /** Dawn at a Nest with a Scout: its lead for the day. With nothing new to tell, yesterday's stands until it is followed. */
    static void dawn(NestYard yard, GlobalPos at) {
        yard.newLead = false;
        NestScouting.choose(yard.seen, yard.told, at.pos().getX() + 0.5, at.pos().getZ() + 0.5).ifPresentOrElse(s -> {
            yard.told.add(s);
            while (yard.told.size() > NestScouting.REMEMBERS) yard.told.remove(0);
            yard.lead = Optional.of(s);
            yard.newLead = true;
            yard.followed = false;
        }, () -> {
            if (yard.followed) yard.lead = Optional.empty();
        });
    }

    /** "Your Scout found a fossil site to the east." */
    static Component line(GlobalPos at, Sight s) {
        return Notify.text("nest.scout." + s.kind().name().toLowerCase(java.util.Locale.ROOT), s.what(), Where.compass(s.x() - at.pos().getX(), s.z() - at.pos().getZ()));
    }

    /** Once a second: a player who comes to one of their leads has followed it. It pays nothing by itself. */
    public static void follow(ServerPlayer p) {
        for (GlobalPos at : NestLedger.ownedBy(p.server, p.getUUID())) {
            if (at.dimension() != p.level().dimension()) continue;
            NestYard yard = NestLedger.yard(p.server, at);
            if (yard.followed || yard.lead.isEmpty() || yard.lead.get().distance(p.getX(), p.getZ()) > NestScouting.FOLLOWED) continue;
            yard.followed = true;
            yard.leadsFollowed++;
            Notify.bar(p, Notify.Tone.NEWS, "nest.scout.followed");
        }
    }
}
