package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.DealRules;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.Rings;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.EarlyPeoples;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The two villages a world starts with, one civilization (docs/early-peoples.md). They are ordinary rival cities on
 * nobody's Atlas. While that is so they are {@link #asleep}: they grow nothing and neither fight nor are fought by
 * other cities. The first town that takes one onto its Atlas wakes it.
 */
public final class EarlyCities {
    private EarlyCities() {}

    /** Whether the ground round a place is free: nobody lives near and it was never made. */
    @FunctionalInterface
    public interface Ground {
        /** @param reach how far from {@code x, z} the ground must be as nobody ever saw it */
        boolean free(int x, int z, int reach);
    }

    /** The world's early villages that still stand in its records. */
    public static List<RivalCity> all(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        return ids(server).stream().map(data::get).flatMap(Optional::stream).toList();
    }

    private static List<UUID> ids(MinecraftServer server) {
        return EarlyPeoples.Data.get(server).get().cities();
    }

    /** Whether a city is one of the world's early villages, asleep or not. */
    static boolean is(MinecraftServer server, UUID city) {
        return ids(server).contains(city);
    }

    /** Whether a city is an early village on nobody's Atlas. */
    public static boolean asleep(MinecraftServer server, UUID city) {
        if (!ids(server).contains(city)) return false;
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all()) if (data.atlas(t.id()).contains(city)) return false;
        return true;
    }

    /** The way the early villages' cart goes, back and forth, while both sleep. */
    static Optional<List<UUID>> route(MinecraftServer server) {
        List<UUID> ids = ids(server);
        // The last two: a test command may have added villages to the world's own.
        return ids.size() < 2 ? Optional.empty() : Optional.of(ids.subList(ids.size() - 2, ids.size()))
                .filter(r -> r.stream().allMatch(id -> asleep(server, id) && RivalCityData.get(server).get(id).isPresent()));
    }

    /**
     * The band of a town's ring a city counts in. An early village has one out to {@link #partnerReach} blocks and in
     * to the Hall: it comes with the other, wherever in the ring that stands.
     */
    static Optional<RivalCityRules.Band> band(MinecraftServer server, RivalCity c, int hallX, int hallZ) {
        double d = c.distanceTo(hallX, hallZ);
        Rings rings = RivalCityData.get(server).rings();
        Optional<RivalCityRules.Band> band = rings.at(d);
        if (band.isPresent() || !ids(server).contains(c.id()) || d > partnerReach(rings)) return band;
        return Optional.of(d < rings.bands().get(0).from() ? rings.bands().get(0) : rings.bands().get(rings.bands().size() - 1));
    }

    /** Whether a village on nobody's Atlas may move here: still far enough from spawn, and a walk from the other one. */
    static boolean mayMove(ServerLevel level, UUID city, int x, int z) {
        BlockPos spawn = level.getSharedSpawnPos();
        if (!EarlyPeoplesRules.cityReach(Math.hypot(x - spawn.getX(), z - spawn.getZ()), true)) return false;
        for (RivalCity o : all(level.getServer())) if (!o.id().equals(city) && o.distanceTo(x, z) > RivalCityData.get(level.getServer()).rings().wide(EarlyPeoplesRules.CITIES_REACH)) return false;
        return true;
    }

    /** The outer band's edge and the furthest the villages stand apart. */
    static int partnerReach(Rings rings) {
        return rings.edge() + rings.wide(EarlyPeoplesRules.CITIES_REACH);
    }

    /**
     * A town's Atlas has taken this city in. An early village brings the other one with it: they stand under one ruler,
     * and the one that woke must never answer to one the town can't meet.
     */
    static void partner(MinecraftServer server, Town t, RivalCity c) {
        if (!ids(server).contains(c.id())) return;
        for (RivalCity o : all(server)) {
            if (o.id().equals(c.id()) || !Civilizations.together(server, c.id(), o.id()) || RivalCityData.get(server).atlas(t.id()).contains(o.id())) continue;
            band(server, o, t.hall().x(), t.hall().z()).ifPresent(b -> {
                adopted(server, o, b);
                RivalCityData.get(server).addToAtlas(t.id(), o.id());
            });
        }
    }

    /** A town's Atlas is taking a city in: an early village may now grow as far as the others of its band, a day at a time. */
    static void adopted(MinecraftServer server, RivalCity c, RivalCityRules.Band band) {
        if (ids(server).contains(c.id())) RivalCityData.get(server).put(c.inRing(band.level()));
    }

    /** How far from an early village a Totem stands: the inner edge of the ring its town will look for cities in. */
    public static int totemFrom(MinecraftServer server) {
        return RivalCityData.get(server).rings().bands().get(0).from();
    }

    /** The sleeping village that is too near for a Totem at {@code pos}. */
    public static Optional<RivalCity> tooNear(ServerLevel level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        return all(level.getServer()).stream().filter(c -> c.dim().equals(dim) && c.distanceTo(pos.getX(), pos.getZ()) < totemFrom(level.getServer())
                && asleep(level.getServer(), c.id())).findFirst();
    }

    /**
     * Puts both villages on record, or neither if there is no room for two. No chunk is loaded or made: the land is
     * judged by the noise biomes, and by where a vanilla village could start.
     */
    public static List<RivalCity> place(ServerLevel level, Ground ground) {
        BigCities.begin(level.getServer());
        if (BigCities.on()) {
            List<RivalCity> big = placeBig(level, ground);
            if (!big.isEmpty()) return big;
        }
        BlockPos spawn = level.getSharedSpawnPos();
        long seed = level.getSeed();
        Rings rings = RivalCityData.get(level.getServer()).rings();
        for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES; n++) {
            RivalRules.Spot first = EarlyPeoplesRules.citySpot(seed, n, spawn.getX(), spawn.getZ());
            if (!fits(level, ground, first)) continue;
            for (int k = 0; k < EarlyPeoplesRules.TRIES / 2; k++) {
                RivalRules.Spot second = EarlyPeoplesRules.sisterSpot(seed, n * EarlyPeoplesRules.TRIES + k, first, rings);
                if (!EarlyPeoplesRules.cityReach(Math.hypot(second.x() - spawn.getX(), second.z() - spawn.getZ()), n >= EarlyPeoplesRules.TRIES)
                        || !fits(level, ground, second)) continue;
                return found(level, seed ^ 0x3A21C171E5L, first, second);
            }
        }
        return List.of();
    }

    /** As above with both on plans, or neither: the land of so many spots is read and no more, or a new world would wait for it. */
    private static List<RivalCity> placeBig(ServerLevel level, Ground ground) {
        MinecraftServer server = level.getServer();
        BlockPos spawn = level.getSharedSpawnPos();
        String dim = level.dimension().location().toString();
        long seed = level.getSeed();
        Rings rings = RivalCityData.get(server).rings();
        int looks = 4 * BigCities.LOOKS;
        for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES && looks > 0; n++) {
            RivalRules.Spot first = EarlyPeoplesRules.citySpot(seed, n, spawn.getX(), spawn.getZ());
            if (!free(level, ground, first) || !BigCities.roomy(server, level, dim, first.x(), first.z(), null, List.of())) continue;
            looks--;
            Optional<CityGround> one = BigCities.plan(server, level, dim, first.x(), first.z(), seed + n, null, List.of());
            if (one.isEmpty()) continue;
            List<int[]> other = List.of(new int[] {first.x(), first.z(), one.get().reach(CitySize.CITY)});
            for (int k = 0; k < EarlyPeoplesRules.TRIES / 2 && looks > 0; k++) {
                RivalRules.Spot second = EarlyPeoplesRules.sisterSpot(seed, n * EarlyPeoplesRules.TRIES + k, first, rings);
                if (!EarlyPeoplesRules.cityReach(Math.hypot(second.x() - spawn.getX(), second.z() - spawn.getZ()), n >= EarlyPeoplesRules.TRIES)
                        || !free(level, ground, second) || !BigCities.roomy(server, level, dim, second.x(), second.z(), null, other)) continue;
                looks--;
                Optional<CityGround> two = BigCities.plan(server, level, dim, second.x(), second.z(), seed - n - k, null, other)
                        .filter(g -> g.shape().filter(s -> s == CityShape.GREAT).isEmpty() || !g.shape().equals(one.get().shape())); // one of those a world
                if (two.isEmpty()) continue;
                List<RivalCity> out = found(level, seed ^ 0x3A21C171E5L, first, second).stream()
                        .map(c -> c.on(c.x() == first.x() && c.z() == first.z() ? one.get() : two.get())).toList();
                out.forEach(RivalCityData.get(server)::put);
                return out;
            }
        }
        return List.of();
    }

    /** Whether a village on any plan may stand here: on ground that was never made, as far as the widest plan reaches. */
    private static boolean free(ServerLevel level, Ground ground, RivalRules.Spot s) {
        Holder<Biome> biome = level.getUncachedNoiseBiome(s.x() >> 2, level.getSeaLevel() >> 2, s.z() >> 2);
        return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && ground.free(s.x(), s.z(), BigCities.MOST);
    }

    private static List<RivalCity> found(ServerLevel level, long seed, RivalRules.Spot first, RivalRules.Spot second) {
        MinecraftServer server = level.getServer();
        long today = WorldClock.day(server);
        int village = RivalCityRules.BANDS.get(0).level();
        // They are the nearest cities of the first town, so each is open to a way of its own.
        long other = seed * 0x9E3779B97F4A7C15L + 1;
        RivalCity one = RivalCities.create(level, seed, new int[]{first.x(), first.z()}, village, today).dealt(DealRules.trait(seed, List.of()));
        List<RivalCity> out = List.of(one, RivalCities.create(level, other, new int[]{second.x(), second.z()}, village, today).dealt(DealRules.trait(other, List.of(one.trait()))));
        out.forEach(RivalCityData.get(server)::put);
        Civilizations.ensure(server, out);
        return out;
    }

    private static boolean fits(ServerLevel level, Ground ground, RivalRules.Spot s) {
        Holder<Biome> biome = level.getUncachedNoiseBiome(s.x() >> 2, level.getSeaLevel() >> 2, s.z() >> 2);
        return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && ground.free(s.x(), s.z(), RivalCityLayout.maxFootprint()) && !villageMayStart(level, s.x(), s.z())
                && RivalCities.dry(level, s.x(), s.z());
    }

    /** Whether the seed gives a vanilla village a place to start within {@link RivalCities#VILLAGE_BUFFER} blocks. Asks no chunk, so it may refuse land where none comes. */
    public static boolean villageMayStart(ServerLevel level, int x, int z) {
        return villageMayStart(level, x, z, RivalCities.VILLAGE_BUFFER);
    }

    static boolean villageMayStart(ServerLevel level, int x, int z, int blocks) {
        return villageMayStart(level, x, z, blocks, (village, at) -> true);
    }

    /**
     * The same, but only where the land is of a kind the village starts in. Still asks no chunk: the game's own search makes the ones it asks,
     * which takes a fifth of a second and leaves them in the world.
     */
    static boolean villageStarts(ServerLevel level, int x, int z, int blocks) {
        return villageMayStart(level, x, z, blocks, (village, at) -> {
            for (int up = 0; up <= 64; up += 32) // the surface may lie higher than the sea, over a cave's kind of land
                if (village.biomes().contains(level.getUncachedNoiseBiome(at.getMiddleBlockX() >> 2, (level.getSeaLevel() + up) >> 2, at.getMiddleBlockZ() >> 2))) return true;
            return false;
        });
    }

    private static boolean villageMayStart(ServerLevel level, int x, int z, int blocks, java.util.function.BiPredicate<Structure, ChunkPos> on) {
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) return false;
        var state = level.getChunkSource().getGeneratorState();
        int reach = blocks / 16 + 1, cx = x >> 4, cz = z >> 4;
        for (Holder<Structure> village : level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getTagOrEmpty(StructureTags.VILLAGE))
            for (var placement : state.getPlacementsForStructure(village)) {
                if (!(placement instanceof RandomSpreadStructurePlacement spread)) continue;
                for (int dx = -reach; dx <= reach; dx += reach)
                    for (int dz = -reach; dz <= reach; dz += reach) {
                        ChunkPos at = spread.getPotentialStructureChunk(state.getLevelSeed(), cx + dx, cz + dz);
                        if (Math.abs(at.x - cx) <= reach && Math.abs(at.z - cz) <= reach && on.test(village.value(), at)) return true;
                    }
            }
        return false;
    }

    /** Test command: the two villages either side of {@code at}, and their cart rolling past it. */
    public static RivalCity forTestsCart(ServerLevel level, BlockPos at) {
        MinecraftServer server = level.getServer();
        List<RivalCity> two = forTests(level, at.offset(-170, 0, 0));
        RivalCity a = two.get(0), b = two.get(1).at(at.getX() + 170, RivalCity.UNPLACED, at.getZ());
        RivalCityData.get(server).put(b);
        RivalRoads.forTestsSend(server, dev.primordia.core.civ.rival.RoadParties.Kind.TRADE, a, b, RivalRoads.forTestsWay(a, b) / 2 - 8);
        return a;
    }

    /** Test command: the two villages, the first at {@code at} and the second its usual walk away, asleep. */
    public static List<RivalCity> forTests(ServerLevel level, BlockPos at) {
        RivalRules.Spot first = new RivalRules.Spot(at.getX(), at.getZ());
        List<RivalCity> out = found(level, level.getSeed() ^ at.asLong(), first, EarlyPeoplesRules.sisterSpot(level.getSeed(), 0, first, RivalCityData.get(level.getServer()).rings()));
        EarlyPeoples.forTestsAddCities(level.getServer(), out.stream().map(RivalCity::id).toList());
        return out;
    }
}
