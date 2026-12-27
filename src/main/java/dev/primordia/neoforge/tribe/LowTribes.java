package dev.primordia.neoforge.tribe;

import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.LowTribeRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.dwell.DwellSearch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Where;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * The free tribes of the sea floor and the caves (docs/low-tribes.md): a world starts with one of each, where it has room
 * for them. They are records like any other free tribe's, chosen by the world's noise and built by {@link LowCampBuilder}
 * when a player first comes near. One that finds no place stays unbuilt: it never goes up on land.
 */
public final class LowTribes {
    private LowTribes() {}

    /** Where a camp that can't stand where it was put has got to: how many places it has tried, and when it looks again. */
    private record Search(int tried, long again) {}

    private static final ServerScoped<Map<UUID, Search>> searches = ServerScoped.of(HashMap::new); // memory-only: a restart begins the search again

    // ---- placing ------------------------------------------------------------------------------------------------

    /** Places the world's sea tribe and cave tribe, on ground {@code clear} says yes to. A home with no place for one gets none. */
    static List<RivalTribe> place(ServerLevel level, java.util.function.BiPredicate<Integer, Integer> clear) {
        List<RivalTribe> out = new ArrayList<>();
        BlockPos spawn = level.getSharedSpawnPos();
        for (Dwelling home : LowTribeRules.HOMES)
            for (int n = 0; n < 2 * LowTribeRules.tries(home); n++) {
                RivalRules.Spot s = LowTribeRules.spot(level.getSeed(), home, n, spawn.getX(), spawn.getZ());
                if (!clear.test(s.x(), s.z())) continue;
                OptionalInt floor = floor(level, home, s.x(), s.z());
                if (floor.isEmpty()) continue;
                Optional<RivalTribe> r = create(level, home, level.getSeed() ^ (home.ordinal() + 11) * 0x9E3779B97F4A7C15L, s, floor.getAsInt());
                if (r.isEmpty()) break;
                RivalSavedData.get(level.getServer()).put(r.get());
                out.add(r.get());
                break;
            }
        return out;
    }

    /** The floor a camp of this home would have here by the world's noise. None in a frozen sea: icebergs hang down to its bed. */
    private static OptionalInt floor(ServerLevel level, Dwelling home, int x, int z) {
        if (home == Dwelling.WATER) {
            Holder<Biome> sea = level.getUncachedNoiseBiome(x >> 2, level.getSeaLevel() >> 2, z >> 2);
            if (sea.is(Biomes.FROZEN_OCEAN) || sea.is(Biomes.DEEP_FROZEN_OCEAN)) return OptionalInt.empty();
        }
        return DwellSearch.floor(level, home, DwellSites.Need.CAMP, x, z);
    }

    /** A free tribe of this home, of a species that lives there in herds. Empty if nothing does. */
    static Optional<RivalTribe> create(ServerLevel level, Dwelling home, long seed, RivalRules.Spot s, int floor) {
        return species(level, home, seed, s, floor).map(body -> EarlyPeoples.of(level, seed, s, LowTribeRules.SIZE, body, null).living(home));
    }

    private static Optional<Genome> species(ServerLevel level, Dwelling home, long seed, RivalRules.Spot s, int floor) {
        Holder<Biome> here = level.getUncachedNoiseBiome(s.x() >> 2, floor >> 2, s.z() >> 2);
        ResourceKey<Biome> own = home == Dwelling.WATER ? Biomes.OCEAN : Biomes.DRIPSTONE_CAVES;
        for (Holder<Biome> biome : List.of(here, level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(own))) {
            String id = SpawnProbe.biomeId(biome);
            List<Niche> herds = Habitats.resolve(id, SpawnProbe.biomeTags(biome)).niches().stream()
                    .filter(n -> n.slot() < 0 && Dwelling.of(n.context()) == home && n.herdMax() >= 4).toList();
            if (!herds.isEmpty()) return Optional.of(WildSpawns.designForNiche(level, id, biome, herds.get(Math.floorMod(seed, herds.size()))));
        }
        return Optional.empty();
    }

    // ---- building -----------------------------------------------------------------------------------------------

    /** Builds this tribe's camp once its ground has loaded, if it fits there; if it doesn't, it looks for another place, a few a time. */
    static RivalTribe build(MinecraftServer server, ServerLevel level, RivalTribe r) {
        int x = r.camp().x(), z = r.camp().z();
        long now = server.overworld().getGameTime();
        Search search = searches.get().getOrDefault(r.id(), new Search(0, 0));
        if (search.again() > now || !NetherCamps.loaded(level, x, z)) return r;
        if (!NetherCamps.taken(server, r, x, z)) {
            OptionalInt floor = DwellSearch.floor(level, r.dwelling(), DwellSites.Need.CAMP, x, z);
            Optional<BlockPos> totem = floor.isEmpty() ? Optional.empty() : LowCampBuilder.build(level, r, floor.getAsInt());
            if (totem.isPresent()) {
                searches.get().remove(r.id());
                return r.placedAt(totem.get().getY());
            }
        }
        BlockPos spawn = level.getSharedSpawnPos();
        int last = 2 * LowTribeRules.tries(r.dwelling()), n = search.tried(), stop = n + LowTribeRules.movesAtOnce(r.dwelling());
        for (; n < stop && n < last; n++) {
            RivalRules.Spot s = LowTribeRules.spot(r.seed(), r.dwelling(), n, spawn.getX(), spawn.getZ());
            if (NetherCamps.taken(server, r, s.x(), s.z()) || floor(level, r.dwelling(), s.x(), s.z()).isEmpty()) continue;
            searches.get().put(r.id(), new Search(n + 1, 0));
            RivalTribe there = r.movedTo(s.x(), s.z());
            MeetingStones.moved(server, there);
            return there;
        }
        searches.get().put(r.id(), n < last ? new Search(n, 0) : new Search(0, now + EarlyPeoplesRules.CHIEF_BACK_TICKS));
        return r;
    }

    // ---- standing there -----------------------------------------------------------------------------------------

    /** Whether a body has room at {@code p}: water for one of the sea, air for the rest. */
    private static boolean room(ServerLevel level, BlockPos p, boolean wet) {
        return wet ? level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p).getCollisionShape(level, p).isEmpty() : level.getBlockState(p).isAir();
    }

    /** A spot on a camp's floor at {@code x, z}, near the height {@code y}; null if there is none. */
    @Nullable
    static Vec3 floorAt(ServerLevel level, int x, int z, int y, boolean wet) {
        for (int d = 0; d <= 4; d++) for (int up : d == 0 ? new int[]{0} : new int[]{d, -d}) {
            BlockPos p = new BlockPos(x, y + up, z);
            if (room(level, p, wet) && room(level, p.above(), wet) && level.getBlockState(p.below()).isSolid()) return Vec3.atBottomCenterOf(p);
        }
        return null;
    }

    /** Puts one of this camp's people down somewhere on its floor, out of its walls and off its hearth. */
    static void stand(ServerLevel level, RivalTribe r, CreatureEntity c) {
        BlockPos fire = RivalLife.fire(r);
        int y = r.camp().y() - 1; // the Totem stands on a post
        for (int i = 0; i < 40; i++) {
            double turn = c.getRandom().nextDouble() * Math.PI * 2, d = 3.5 + c.getRandom().nextDouble() * 5;
            Vec3 at = floorAt(level, (int) Math.floor(fire.getX() + Math.cos(turn) * d), (int) Math.floor(fire.getZ() + Math.sin(turn) * d), y, r.dwelling() == Dwelling.WATER);
            if (at == null || !level.noCollision(c, c.getDimensions(c.getPose()).makeBoundingBox(at))) continue;
            c.moveTo(at.x, at.y, at.z, c.getYRot(), 0);
            return;
        }
        c.moveTo(fire.getX() + 0.5, y, fire.getZ() + 4.5, c.getYRot(), 0);
    }

    /** Who has heard which camp: once each until the server stops. */
    private static final ServerScoped<Set<String>> heard = ServerScoped.of(HashSet::new); // memory-only: heard again after a restart

    /** A camp under the sea or the ground shows nothing from above: whoever passes near hears its drums, and which way they are. */
    static void drums(ServerLevel level, RivalTribe r) {
        BlockPos camp = RivalCamps.campPos(r);
        for (ServerPlayer p : level.players()) {
            double dx = camp.getX() - p.getX(), dz = camp.getZ() - p.getZ();
            if (p.isSpectator() || Math.hypot(dx, dz) > LowTribeRules.HEARD || p.blockPosition().closerThan(camp, LowTribeRules.SEEN) || !heard.get().add(p.getUUID() + " " + r.id())) continue;
            boolean sea = r.dwelling() == Dwelling.WATER;
            int down = p.getBlockY() - camp.getY();
            if (down >= 8) Notify.bar(p, Notify.Tone.HINT, sea ? "tribe.low.drums_sea" : "tribe.low.drums_cave", Where.compass(dx, dz), down);
            else Notify.bar(p, Notify.Tone.HINT, sea ? "tribe.low.drums_sea_near" : "tribe.low.drums_cave_near", Where.compass(dx, dz));
            p.playNotifySound(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BASEDRUM.value(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.6f);
        }
    }

    /** Test tools: builds a tribe of this home at the nearest place with room and puts the player at its gate. Null if there is no place in reach. */
    @Nullable
    public static RivalTribe visit(ServerPlayer p, Dwelling home) {
        ServerLevel level = p.serverLevel();
        RivalTribe r = forTests(level, home, p.blockPosition()).orElse(null);
        for (int i = 0; r != null && !r.placed() && i < 8; i++) { // the real ground may turn it away: then the next place it picks
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.getChunk((r.camp().x() >> 4) + x, (r.camp().z() >> 4) + z);
            r = build(p.server, level, r);
        }
        if (r == null) return null;
        if (!r.placed()) {
            RivalSavedData.get(p.server).remove(r.id());
            return null;
        }
        RivalSavedData.get(p.server).put(r);
        BlockPos fire = RivalLife.fire(r).below(CampPlan.TOTEM[1]);
        CampPlan.Pos g = CampPlan.turned(new CampPlan.Pos(0, 1, (int) LowTribeRules.FLOOR - 1), RivalCampBuilder.turns(r));
        BlockPos gate = fire.offset(g.x(), g.y(), g.z());
        p.teleportTo(level, gate.getX() + 0.5, gate.getY() + 0.1, gate.getZ() + 0.5, (float) Math.toDegrees(Math.atan2(gate.getX() - fire.getX(), fire.getZ() - gate.getZ())), 0);
        return r;
    }

    /** Tests: a tribe of this home at the nearest place to {@code from} that has room for one. */
    private static Optional<RivalTribe> forTests(ServerLevel level, Dwelling home, BlockPos from) {
        return DwellSearch.nearest(level, home, DwellSites.Need.CAMP, from.getX(), from.getZ())
                .flatMap(at -> create(level, home, level.getSeed() ^ at.asLong(), new RivalRules.Spot(at.getX(), at.getZ()), at.getY()))
                .map(r -> {
                    RivalSavedData.get(level.getServer()).put(r);
                    return r;
                });
    }

    /** For tests: a tribe of this home with its camp's hearth over {@code floor}, built there. Empty if it can't stand there. */
    public static Optional<RivalTribe> forTestsBuild(ServerLevel level, Dwelling home, BlockPos floor, long seed) {
        RivalTribe r = create(level, home, seed, new RivalRules.Spot(floor.getX(), floor.getZ()), floor.getY()).orElseThrow();
        CampPlan.Pos t = CampPlan.totem(RivalCampBuilder.turns(r));
        RivalTribe there = r.movedTo(floor.getX() + t.x(), floor.getZ() + t.z());
        return LowCampBuilder.build(level, there, floor.getY()).map(totem -> {
            RivalTribe built = there.placedAt(totem.getY());
            RivalSavedData.get(level.getServer()).put(built);
            return built;
        });
    }

    /** For tests: a tribe of this home whose camp is said to lie at {@code at}, with nothing built. */
    public static RivalTribe forTestsTribe(ServerLevel level, Dwelling home, BlockPos at, long seed) {
        RivalTribe r = create(level, home, seed, new RivalRules.Spot(at.getX(), at.getZ()), at.getY()).orElseThrow();
        RivalSavedData.get(level.getServer()).put(r);
        return r;
    }

    /** For tests: the blocks this tribe's camp is made of, by where they stand. */
    public static Map<BlockPos, String> forTestsPlan(RivalTribe r) {
        Map<BlockPos, String> out = new HashMap<>();
        BlockPos fire = RivalLife.fire(r).below(CampPlan.TOTEM[1]);
        LowCampBuilder.plan(r).forEach((p, block) -> out.put(fire.offset(p.x(), p.y(), p.z()), block));
        return out;
    }
}
