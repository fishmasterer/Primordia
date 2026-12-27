package dev.primordia.neoforge.home;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.home.HomeFindBook;
import dev.primordia.core.home.HomeFindShapes;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Old camps (docs/home-finds.md): two near each tribe, put on land already made by the rival camps' way of placing,
 * a band of outcasts to win over or drive off, and a cache that is the tribe's once.
 */
public final class HomeCamps {
    private HomeCamps() {}

    /** How near the fire the outcasts keep, how far a call carries, and how long a fleeing outcast runs before it is gone. */
    static final int KEEP = 10, HEARD = 16, FLEE_TICKS = 60;

    /** The day a band last came for each tribe at each camp: a new band comes at the next dawn. */
    private static final ServerScoped<Map<String, Long>> bandDay = ServerScoped.of(HashMap::new); // memory-only: a day long

    static void register() {
        WorldClock.every(100, HomeCamps::check);
    }

    // ---- putting them near each tribe -----------------------------------------------------------------------------

    /** Every five seconds: each tribe has its two camps chosen, and a chosen camp whose land is loaded is built. */
    static void check(MinecraftServer server) {
        if (dev.primordia.neoforge.util.SharedTestWorld.is(server)) return; // camps would be built over other tests' arenas
        ServerLevel level = server.overworld();
        if (!HomeFindsWorld.gridded(level)) return;
        String dim = level.dimension().location().toString();
        for (Tribe t : TribeSavedData.get(server).all())
            if (t.totem().dim().equals(dim)) choose(server, level, t);
        for (HomeFindBook.OldCamp c : HomeFindsData.get(server).get().camps())
            if (!c.placed() && c.dim().equals(dim)) build(server, level, c);
    }

    /** Chooses a tribe's camps if it hasn't two within reach: a camp already near counts, as tribes share them. */
    static void choose(MinecraftServer server, ServerLevel level, Tribe t) {
        int near = 0;
        for (HomeFindBook.OldCamp c : HomeFindsData.get(server).get().camps())
            if (c.dim().equals(t.totem().dim()) && HomeFinds.campNear(c.x(), c.z(), t.totem().x(), t.totem().z())) near++;
        for (int i = near; i < HomeFinds.CAMPS; i++) {
            Optional<int[]> spot = spot(server, level, t, i);
            if (spot.isEmpty()) return; // nowhere round the ring now; look again later
            int[] xz = spot.get();
            HomeFinds.Camp kind = HomeFinds.camp(i);
            HomeFindsData.get(server).update(b -> b.withCamp(new HomeFindBook.OldCamp(b.nextCampKey(), t.totem().dim(), xz[0],
                    HomeFindBook.OldCamp.UNPLACED, xz[1], kind, Math.floorMod(xz[0] * 31 + xz[1], 4))));
        }
    }

    /** The first spot round the tribe's ring that keeps 120 blocks from every rival camp, Totem, claim, find and camp. */
    static Optional<int[]> spot(MinecraftServer server, ServerLevel level, Tribe t, int index) {
        List<int[]> keep = keepFrom(server, t.totem().dim());
        for (int k = 0; k < HomeFinds.CAMP_TRIES; k++) {
            int[] xz = HomeFinds.campSpot(level.getSeed(), t.id().getMostSignificantBits(), index, k, t.totem().x(), t.totem().z());
            if (clear(server, level, t.totem().dim(), xz[0], xz[1], keep)) return Optional.of(xz);
        }
        return Optional.empty();
    }

    static List<int[]> keepFrom(MinecraftServer server, String dim) {
        List<int[]> out = new ArrayList<>();
        for (RivalTribe r : RivalSavedData.get(server).all()) if (r.camp().dim().equals(dim)) out.add(new int[]{r.camp().x(), r.camp().z()});
        for (Tribe o : TribeSavedData.get(server).all()) if (o.totem().dim().equals(dim)) out.add(new int[]{o.totem().x(), o.totem().z()});
        for (HomeFindBook.OldCamp c : HomeFindsData.get(server).get().camps()) if (c.dim().equals(dim)) out.add(new int[]{c.x(), c.z()});
        return out;
    }

    static boolean clear(MinecraftServer server, ServerLevel level, String dim, int x, int z, List<int[]> keep) {
        if (!HomeFinds.campClear(x, z, keep)) return false;
        if (!HomeFindsWorld.nearAbove(level, x, z, HomeFinds.CAMP_APART).isEmpty()) return false;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                ChunkRef c = ChunkRef.ofBlock(dim, x + dx * 16, z + dz * 16);
                if (dev.primordia.neoforge.claim.Claims.map(server).ownerAt(c).isPresent() || Rivals.reservedBy(server, c).isPresent()) return false;
            }
        return true;
    }

    /** Builds a chosen camp once its land is loaded: here if it fits, else the next fitting spot round the same ring. */
    static void build(MinecraftServer server, ServerLevel level, HomeFindBook.OldCamp c) {
        if (!loaded(level, c.x(), c.z())) return;
        int x = c.x(), z = c.z();
        if (!fits(level, x, z)) {
            Optional<int[]> moved = Optional.empty();
            Tribe owner = nearestTribe(server, c);
            if (owner != null) {
                double d = Math.hypot(x - owner.totem().x(), z - owner.totem().z()), a0 = Math.atan2(z - owner.totem().z(), x - owner.totem().x());
                List<int[]> keep = keepFrom(server, c.dim());
                keep.removeIf(o -> o[0] == c.x() && o[1] == c.z());
                for (int k = 1; k <= 12 && moved.isEmpty(); k++)
                    for (int sign = -1; sign <= 1 && moved.isEmpty(); sign += 2) {
                        double a = a0 + sign * k * HomeFinds.CAMP_STEP / 2;
                        int nx = owner.totem().x() + (int) Math.round(Math.cos(a) * d), nz = owner.totem().z() + (int) Math.round(Math.sin(a) * d);
                        if (loaded(level, nx, nz) && fits(level, nx, nz) && clear(server, level, c.dim(), nx, nz, keep)) moved = Optional.of(new int[]{nx, nz});
                    }
            }
            if (moved.isEmpty()) return; // look again when more is loaded
            x = moved.get()[0];
            z = moved.get()[1];
        }
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        HomeFindBook.OldCamp built = c.at(x, y, z);
        HomeFindsData.get(server).update(b -> b.replacing(built));
        HomeFindsWorld.draw(level, HomeFindsWorld.camp(built), null);
    }

    static boolean loaded(ServerLevel level, int x, int z) {
        int r = Kind.OLD_CAMP.reach() + 2;
        for (int dx = -r; dx <= r; dx += 2 * r)
            for (int dz = -r; dz <= r; dz += 2 * r)
                if (!level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) return false;
        return true;
    }

    /** Dry, fairly level ground with nobody's building on it. */
    static boolean fits(ServerLevel level, int x, int z) {
        var biome = level.getBiome(new BlockPos(x, 64, z));
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) return false;
        if (Rivals.spread(level, x, z) > 10) return false; // as steep as a rival camp may be (Rivals.CAMP_STEEP)
        int r = Kind.OLD_CAMP.radius;
        for (int dx = -r; dx <= r; dx += 2)
            for (int dz = -r; dz <= r; dz += 2) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
                BlockPos ground = new BlockPos(x + dx, y - 1, z + dz);
                if (!level.getFluidState(ground).isEmpty()) return false;
                for (int dy = 0; dy <= 4; dy++) if (Rivals.built(level, ground.above(dy))) return false;
            }
        return true;
    }

    @Nullable
    static Tribe nearestTribe(MinecraftServer server, HomeFindBook.OldCamp c) {
        Tribe best = null;
        double bd = Double.MAX_VALUE;
        for (Tribe t : TribeSavedData.get(server).all()) {
            if (!t.totem().dim().equals(c.dim())) continue;
            double d = Math.hypot(c.x() - t.totem().x(), c.z() - t.totem().z());
            if (d < bd) { bd = d; best = t; }
        }
        return best;
    }

    // ---- the outcasts ---------------------------------------------------------------------------------------------

    static String bandKey(String key, UUID tribe) {
        return key + "|" + tribe;
    }

    /** A tribe member near a camp their tribe hasn't settled: a band of outcasts is there, once a day. */
    static void near(ServerPlayer p, ServerLevel level, HomeFindsWorld.Placed f, double d) {
        if (d > HomeFinds.WAKE) return;
        Optional<UUID> tribe = HomeFindWork.tribeOf(p);
        if (tribe.isEmpty()) return;
        if (HomeFinds.has(tribeBits(p.server, f.key(), tribe.get()), HomeFinds.SETTLED_BIT)) return;
        if (HomeFindWork.live().containsKey(f.key())) return; // one band at a time
        long today = WorldClock.day(p.server);
        Long last = bandDay.get().get(bandKey(f.key(), tribe.get()));
        if (last != null && last >= today) return;
        bandDay.get().put(bandKey(f.key(), tribe.get()), today);
        wake(level, f, tribe.get());
    }

    static int tribeBits(MinecraftServer server, String key, UUID tribe) {
        return HomeFindsData.get(server).get().find(key).tribe(tribe);
    }

    /** The body of the weakest rival this tribe hasn't won, or the land's own species if it has won them all. */
    static Genome outcastBody(ServerLevel level, HomeFindsWorld.Placed f, UUID tribe) {
        RivalTribe weakest = null;
        for (RivalTribe r : Rivals.of(level.getServer(), tribe))
            if (!r.won() && !r.nether() && (weakest == null || r.size() < weakest.size())) weakest = r;
        if (weakest != null) {
            Optional<Genome> body = SpeciesRegistry.get(level.getServer()).find(weakest.species()).map(s -> s.body());
            if (body.isPresent()) return body.get();
        }
        return HomeFindWork.boneFieldBody(level, f);
    }

    static HomeFindWork.Encounter wake(ServerLevel level, HomeFindsWorld.Placed f, UUID tribe) {
        HomeFindWork.Encounter e = new HomeFindWork.Encounter(f.key(), Kind.OLD_CAMP, level, f.centre());
        e.tribe = tribe;
        e.call = MusicRules.Instrument.values()[Math.floorMod(level.getRandom().nextInt(), MusicRules.Instrument.values().length)];
        HomeFindWork.remember(e); // before they join the world, which refuses guards of no encounter
        Genome body = outcastBody(level, f, tribe);
        for (int i = 0; i < HomeFinds.OUTCAST_COUNT; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            BlockPos spot = HomeFindWork.ground(level, f.x() + (i - 1) * 3, f.z() + (i == 1 ? -3 : 2));
            c.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.random.nextFloat() * 360, 0);
            c.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), MobSpawnType.EVENT, null);
            HomeFindWork.toughen(c, HomeFinds.OUTCASTS); // a rival's gain for each win doesn't apply to them
            c.setCustomName(Notify.text("home_finds.camp.outcast"));
            e.own(c);
            level.addFreshEntity(c);
        }
        for (ServerPlayer p : members(level, f, tribe)) Notify.bar(p, Notify.Tone.HINT, "home_finds.camp.band", e.call.title);
        level.playSound(null, f.centre(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(0).value(), SoundSource.NEUTRAL, 0.6f, 0.7f);
        return e;
    }

    /** The tribe's members near a camp. */
    static List<ServerPlayer> members(ServerLevel level, HomeFindsWorld.Placed f, UUID tribe) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && f.distance(p.getX(), p.getZ()) <= HomeFinds.GIANT_IN && HomeFindWork.tribeOf(p).filter(tribe::equals).isPresent()) out.add(p);
        return out;
    }

    /** A blow: the band will not be won over now, and an outcast at a quarter of its health runs instead of dying. */
    static void struck(HomeFindWork.Encounter e, CreatureEntity c, ServerPlayer p, LivingIncomingDamageEvent ev) {
        e.struck = true;
        if (e.fled.contains(c.getUUID())) {
            ev.setCanceled(true);
            return;
        }
        if (c.getHealth() - ev.getAmount() > c.getMaxHealth() * HomeFinds.FLEES_AT) {
            if (c.getTarget() == null) c.setTarget(p);
            return;
        }
        ev.setCanceled(true);
        c.setHealth((float) Math.max(1, c.getMaxHealth() * HomeFinds.FLEES_AT));
        flee(e, c);
    }

    static void flee(HomeFindWork.Encounter e, CreatureEntity c) {
        e.fled.add(c.getUUID());
        e.fledAt.put(c.getUUID(), e.level.getGameTime());
        c.setTarget(null);
        Vec3 away = c.position().subtract(Vec3.atCenterOf(e.centre)).normalize().scale(24).add(c.position());
        c.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
        e.level.playSound(null, c.blockPosition(), SoundEvents.FOX_SCREECH, SoundSource.NEUTRAL, 0.8f, 0.7f);
    }

    /** Every half second: outcasts keep near their fire and go for whoever struck; fled ones go; the band ends. */
    static void tick(HomeFindWork.Encounter e) {
        HomeFindsWorld.Placed f = HomeFindsWorld.byKey(e.level, e.key).orElse(null);
        if (f == null || e.tribe == null) {
            HomeFindWork.ended(e);
            return;
        }
        long now = e.level.getGameTime();
        for (CreatureEntity c : List.copyOf(e.guards)) {
            Long at = e.fledAt.get(c.getUUID());
            if (at != null && now - at > FLEE_TICKS) {
                e.guards.remove(c);
                HomeFindWork.poof(c);
            }
        }
        if (e.guards.isEmpty() && !e.fled.isEmpty() && !e.settled) {
            settle(e, f, false);
            return;
        }
        if (e.guards.stream().allMatch(c -> !c.isAlive() || c.isRemoved())) { // gone some other way: a new band at dawn
            HomeFindWork.ended(e);
            return;
        }
        if (members(e.level, f, e.tribe).isEmpty()) {
            HomeFindWork.ended(e);
            return;
        }
        for (CreatureEntity c : e.guards) {
            if (e.fled.contains(c.getUUID())) continue;
            if (c.getTarget() instanceof ServerPlayer t && (!e.struck || f.distance(t.getX(), t.getZ()) > KEEP * 2)) c.setTarget(null);
            if (c.getTarget() == null && c.distanceToSqr(Vec3.atCenterOf(e.centre)) > KEEP * KEEP)
                c.getNavigation().moveTo(e.centre.getX() + 0.5, e.centre.getY(), e.centre.getZ() + 0.5, 1.0);
        }
    }

    /** An instrument played near a camp: the right answer to the band's call wins it over, once. */
    public static boolean played(ServerPlayer p, MusicRules.Instrument inst) {
        Optional<UUID> tribe = HomeFindWork.tribeOf(p);
        if (tribe.isEmpty()) return false;
        for (HomeFindWork.Encounter e : List.copyOf(HomeFindWork.live().values())) {
            if (e.kind != Kind.OLD_CAMP || e.settled || !tribe.get().equals(e.tribe) || e.level != p.serverLevel()) continue;
            if (p.distanceToSqr(Vec3.atCenterOf(e.centre)) > HEARD * HEARD) continue;
            if (e.struck || e.callTried) {
                Notify.bar(p, Notify.Tone.NOTE, e.struck ? "home_finds.camp.struck" : "home_finds.camp.heard");
                return false;
            }
            e.callTried = true;
            if (inst != e.call) {
                Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.wrong", e.call.title);
                return false;
            }
            HomeFindsWorld.byKey(e.level, e.key).ifPresent(f -> settle(e, f, true));
            return false; // the note still sounds
        }
        return false;
    }

    /** Food left at the fire: 20 of the tribe's food wins the band over, if nobody struck. */
    static void offer(ServerPlayer p, HomeFindWork.Encounter e, HomeFindsWorld.Placed f) {
        if (e.struck) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.struck");
            return;
        }
        Optional<Tribe> t = TribeSavedData.get(p.server).get(e.tribe);
        if (t.isEmpty() || t.get().food() < HomeFinds.CAMP_GIFT) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.no_food", HomeFinds.CAMP_GIFT);
            return;
        }
        TribeSavedData.get(p.server).put(t.get().spendFood(HomeFinds.CAMP_GIFT));
        settle(e, f, true);
    }

    /**
     * The band is settled for the tribe: won over, one outcast joins if there is room (else 15 food); driven off, 15
     * food. Either way each member within 64 blocks has 40 DNA, once.
     */
    static void settle(HomeFindWork.Encounter e, HomeFindsWorld.Placed f, boolean wonOver) {
        if (e.settled || e.tribe == null) return;
        e.settled = true;
        MinecraftServer server = e.level.getServer();
        UUID tribeId = e.tribe;
        HomeFindsData.get(server).update(b -> b.markTribe(f.key(), tribeId, HomeFinds.SETTLED_BIT | (wonOver ? HomeFinds.WON_BIT : 0)));
        List<ServerPlayer> there = members(e.level, f, tribeId);
        for (ServerPlayer p : there) {
            if (HomeFinds.has(HomeFindWork.bits(p, f.key()), HomeFinds.SETTLED_BIT)) continue;
            HomeFindWork.mark(p, f.key(), HomeFinds.SETTLED_BIT | HomeFinds.FOUND_BIT);
            Progression.giveDna(p, HomeFinds.CAMP_DNA, wonOver ? "won over an old camp's outcasts" : "drove off an old camp's outcasts");
        }
        Optional<Tribe> found = TribeSavedData.get(server).get(tribeId);
        boolean joined = false;
        if (wonOver && found.isPresent()) {
            Tribe t = found.get();
            boolean room = t.population() < t.cap(Tribes.maxMembers(server, t.id()));
            ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
            CreatureEntity c = e.guards.stream().filter(g -> g.isAlive() && !e.fled.contains(g.getUUID())).findFirst().orElse(null);
            if (room && c != null && chief != null) {
                c.getPersistentData().remove(HomeFindWork.GUARD);
                c.setCustomName(null);
                c.setTarget(null);
                c.tame(chief);
                Ownership.assign(c, Owner.settlement(t.id()));
                t = t.join(c.getUUID(), TribeMember.Kind.COMPANION, Tribes.maxMembers(server, t.id()));
                TribeSavedData.get(server).put(t);
                TribeRoles.applyJob(c, dev.primordia.core.sim.Roles.IDLE, Tribes.totemPos(t));
                e.guards.remove(c);
                joined = true;
            }
        }
        if (!joined) food(server, tribeId, HomeFinds.settledFood(wonOver, false));
        for (ServerPlayer p : there) {
            if (joined) Notify.bar(p, Notify.Tone.NEWS, "home_finds.camp.joined");
            else Notify.bar(p, Notify.Tone.NEWS, wonOver ? "home_finds.camp.won" : "home_finds.camp.driven", HomeFinds.SETTLED_FOOD);
        }
        HomeFindWork.ended(e);
    }

    static void food(MinecraftServer server, UUID tribeId, int points) {
        if (points <= 0) return;
        TribeSavedData.get(server).get(tribeId).ifPresent(t -> TribeSavedData.get(server).put(t.storeFood(points).tribe()));
    }

    // ---- the cache ------------------------------------------------------------------------------------------------

    /** Which a camp is: a saved camp knows; a test camp is the armoury or the larder by its seed. */
    static HomeFinds.Camp campKind(MinecraftServer server, HomeFindsWorld.Placed f) {
        return HomeFindsData.get(server).get().camp(f.key()).map(HomeFindBook.OldCamp::kind)
                .orElse(HomeFinds.camp((int) Math.floorMod(f.seed(), 2L)));
    }

    /** Using a camp's cache: food for the band while it is there, else the tribe's share once it is settled. */
    static void cache(ServerPlayer p, HomeFindsWorld.At a) {
        HomeFindsWorld.Placed f = a.find();
        Optional<UUID> tribe = HomeFindWork.tribeOf(p);
        if (tribe.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.no_tribe");
            return;
        }
        HomeFindWork.Encounter e = HomeFindWork.live().get(f.key());
        if (e != null && e.kind == Kind.OLD_CAMP && tribe.get().equals(e.tribe) && !e.settled) {
            offer(p, e, f);
            return;
        }
        int bits = tribeBits(p.server, f.key(), tribe.get());
        if (!HomeFinds.has(bits, HomeFinds.SETTLED_BIT)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.unsettled");
            return;
        }
        if (HomeFinds.has(bits, HomeFinds.SHARE_BIT)) {
            Notify.bar(p, Notify.Tone.NOTE, "home_finds.camp.had");
            return;
        }
        UUID t = tribe.get();
        HomeFinds.Camp kind = campKind(p.server, f);
        if (kind == HomeFinds.Camp.LARDER) {
            HomeFindsData.get(p.server).update(b -> b.markTribe(f.key(), t, HomeFinds.SHARE_BIT));
            food(p.server, t, HomeFinds.LARDER_FOOD);
            Notify.bar(p, Notify.Tone.NEWS, "home_finds.camp.larder", HomeFinds.LARDER_FOOD);
        } else {
            Optional<Weapon> lacking = lacking(p.server, t);
            int rack = lacking.map(w -> HomeFinds.spotBit(w.ordinal())).orElse(0);
            HomeFindsData.get(p.server).update(b -> b.markTribe(f.key(), t, HomeFinds.SHARE_BIT | rack));
            if (lacking.isPresent()) Notify.bar(p, Notify.Tone.NEWS, "home_finds.camp.rack", Notify.text("home_finds.camp.weapon." + lacking.get().name().toLowerCase(java.util.Locale.ROOT)));
            else {
                food(p.server, t, HomeFinds.armouryFood(false));
                Notify.bar(p, Notify.Tone.NEWS, "home_finds.camp.armoury_food", HomeFinds.ARMOURY_FOOD);
            }
        }
        p.serverLevel().playSound(null, a.pos(), SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.8f, 0.9f);
        p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, a.pos().getX() + 0.5, a.pos().getY() + 1, a.pos().getZ() + 0.5, 10, 0.4, 0.3, 0.4, 0.02);
    }

    /** The first weapon whose rack the tribe lacks, counting racks old armouries gave it. */
    static Optional<Weapon> lacking(MinecraftServer server, UUID tribe) {
        Optional<Tribe> t = TribeSavedData.get(server).get(tribe);
        if (t.isEmpty()) return Optional.empty();
        EnumSet<Weapon> have = TribeWorkData.get(server).of(t.get()).weapons();
        have.addAll(freeRacks(server, tribe));
        for (Weapon w : Weapon.values()) if (!have.contains(w)) return Optional.of(w);
        return Optional.empty();
    }

    /** The racks old armouries gave a tribe: they stand at its Totem and need no building. */
    public static EnumSet<Weapon> freeRacks(MinecraftServer server, UUID tribe) {
        EnumSet<Weapon> out = EnumSet.noneOf(Weapon.class);
        for (HomeFindBook.Find f : HomeFindsData.get(server).get().finds().values()) {
            int bits = f.tribe(tribe);
            if (bits == 0) continue;
            for (Weapon w : Weapon.values()) if (HomeFinds.has(bits, HomeFinds.spotBit(w.ordinal()))) out.add(w);
        }
        return out;
    }

    /** Which way the tribe's settled camps lean its mark, for a tie (above 0 Welcoming, below 0 Aggressive). */
    public static int lean(MinecraftServer server, UUID tribe) {
        List<Integer> bits = new ArrayList<>();
        for (HomeFindBook.Find f : HomeFindsData.get(server).get().finds().values()) {
            int b = f.tribe(tribe);
            if (b != 0) bits.add(b);
        }
        return HomeFinds.lean(bits);
    }

    /** Whether a place is on an old camp that one of these players settled: a Waystation there starts as a rest stop. */
    public static boolean settledCampAt(ServerLevel level, BlockPos pos, java.util.Collection<UUID> players) {
        for (HomeFindsWorld.Placed f : HomeFindsWorld.near(level, pos.getX(), pos.getZ(), 0)) {
            if (f.kind() != Kind.OLD_CAMP) continue;
            HomeFindBook.Find rec = HomeFindsData.get(level.getServer()).get().find(f.key());
            for (UUID p : players) if (HomeFinds.has(rec.player(p), HomeFinds.SETTLED_BIT)) return true;
        }
        return false;
    }

    // ---- for tests ------------------------------------------------------------------------------------------------

    public static void forTestsReset() {
        bandDay.get().clear();
    }

    public static void forTestsWake(ServerLevel level, HomeFindsWorld.Placed f, UUID tribe) {
        wake(level, f, tribe);
    }

    public static void forTestsCache(ServerPlayer p, BlockPos pos) {
        HomeFindsWorld.workAt(p.serverLevel(), pos).ifPresent(a -> cache(p, a));
    }

    public static Optional<int[]> forTestsSpot(MinecraftServer server, ServerLevel level, Tribe t, int index) {
        return spot(server, level, t, index);
    }
}
