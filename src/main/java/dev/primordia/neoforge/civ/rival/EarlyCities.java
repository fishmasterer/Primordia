package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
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
        boolean free(int x, int z);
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
     * The band of a town's ring a city counts in. An early village has one out to {@link #PARTNER_REACH} blocks and in
     * to the Hall: it comes with the other, wherever in the ring that stands.
     */
    static Optional<RivalCityRules.Band> band(MinecraftServer server, RivalCity c, int hallX, int hallZ) {
        double d = c.distanceTo(hallX, hallZ);
        Optional<RivalCityRules.Band> band = RivalCityRules.bandAt(d);
        if (band.isPresent() || !ids(server).contains(c.id()) || d > PARTNER_REACH) return band;
        return Optional.of(d < RivalCityRules.BANDS.get(0).from() ? RivalCityRules.BANDS.get(0) : RivalCityRules.BANDS.get(RivalCityRules.BANDS.size() - 1));
    }

    /** The outer band's edge and the furthest the villages stand apart. */
    static final int PARTNER_REACH = RivalCityRules.BANDS.get(RivalCityRules.BANDS.size() - 1).to() + EarlyPeoplesRules.CITIES_REACH;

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

    /** The sleeping village that is too near for a Totem at {@code pos}. */
    public static Optional<RivalCity> tooNear(ServerLevel level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        return all(level.getServer()).stream().filter(c -> c.dim().equals(dim) && c.distanceTo(pos.getX(), pos.getZ()) < EarlyPeoplesRules.TOTEM_FROM_CITY
                && asleep(level.getServer(), c.id())).findFirst();
    }

    /**
     * Puts both villages on record, or neither if there is no room for two. No chunk is loaded or made: the land is
     * judged by the noise biomes, and by where a vanilla village could start.
     */
    public static List<RivalCity> place(ServerLevel level, Ground ground) {
        BlockPos spawn = level.getSharedSpawnPos();
        long seed = level.getSeed();
        for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES; n++) {
            RivalRules.Spot first = EarlyPeoplesRules.citySpot(seed, n, spawn.getX(), spawn.getZ());
            if (!fits(level, ground, first)) continue;
            for (int k = 0; k < EarlyPeoplesRules.TRIES / 2; k++) {
                RivalRules.Spot second = EarlyPeoplesRules.sisterSpot(seed, n * EarlyPeoplesRules.TRIES + k, first);
                if (!EarlyPeoplesRules.cityReach(Math.hypot(second.x() - spawn.getX(), second.z() - spawn.getZ()), n >= EarlyPeoplesRules.TRIES)
                        || !fits(level, ground, second)) continue;
                return found(level, seed ^ 0x3A21C171E5L, first, second);
            }
        }
        return List.of();
    }

    private static List<RivalCity> found(ServerLevel level, long seed, RivalRules.Spot first, RivalRules.Spot second) {
        MinecraftServer server = level.getServer();
        long today = WorldClock.day(server);
        int village = RivalCityRules.BANDS.get(0).level();
        List<RivalCity> out = List.of(
                RivalCities.create(level, seed, new int[]{first.x(), first.z()}, village, today),
                RivalCities.create(level, seed * 0x9E3779B97F4A7C15L + 1, new int[]{second.x(), second.z()}, village, today));
        out.forEach(RivalCityData.get(server)::put);
        Civilizations.ensure(server, out);
        return out;
    }

    private static boolean fits(ServerLevel level, Ground ground, RivalRules.Spot s) {
        Holder<Biome> biome = level.getUncachedNoiseBiome(s.x() >> 2, level.getSeaLevel() >> 2, s.z() >> 2);
        return !biome.is(BiomeTags.IS_OCEAN) && !biome.is(BiomeTags.IS_RIVER) && ground.free(s.x(), s.z()) && !villageMayStart(level, s.x(), s.z());
    }

    /** Whether the seed gives a vanilla village a place to start within {@link RivalCities#VILLAGE_BUFFER} blocks. Asks no chunk, so it may refuse land where none comes. */
    private static boolean villageMayStart(ServerLevel level, int x, int z) {
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) return false;
        var state = level.getChunkSource().getGeneratorState();
        int reach = RivalCities.VILLAGE_BUFFER / 16 + 1, cx = x >> 4, cz = z >> 4;
        for (Holder<Structure> village : level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getTagOrEmpty(StructureTags.VILLAGE))
            for (var placement : state.getPlacementsForStructure(village)) {
                if (!(placement instanceof RandomSpreadStructurePlacement spread)) continue;
                for (int dx = -reach; dx <= reach; dx += reach)
                    for (int dz = -reach; dz <= reach; dz += reach) {
                        ChunkPos at = spread.getPotentialStructureChunk(state.getLevelSeed(), cx + dx, cz + dz);
                        if (Math.abs(at.x - cx) <= reach && Math.abs(at.z - cz) <= reach) return true;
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
        List<RivalCity> out = found(level, level.getSeed() ^ at.asLong(), first, EarlyPeoplesRules.sisterSpot(level.getSeed(), 0, first));
        EarlyPeoples.forTestsAddCities(level.getServer(), out.stream().map(RivalCity::id).toList());
        return out;
    }
}
