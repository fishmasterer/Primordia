package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.LowCityRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimPolicy;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.dwell.DwellSearch;
import dev.primordia.neoforge.tribe.LowTribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The world's city of the sea floor and its city of the caves (docs/low-cities.md). Each is a free city ({@link FreeCities}):
 * it is on every town's Atlas and trades with all, but nobody wins it, besieges it or marches from it. Founded by the
 * world's noise once there is a town, and built by {@link BigCityWorld} on ground {@link LowCityWorld} makes.
 */
public final class LowCities {
    private LowCities() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Structures no city is dug or laid over: the world has few of them, and one of them its only way on. */
    private static final Set<String> KEPT = Set.of("stronghold", "ancient_city", "trial_chambers", "monument");

    /** How far the search for each home's place has got: every place is tried once a session. */
    private static final ServerScoped<Map<Dwelling, Integer>> LOOKED = ServerScoped.of(HashMap::new); // memory-only: a restart looks again from the start, and finds the same
    private static final ServerScoped<Map<Dwelling, CompletableFuture<Looked>>> LOOKING = ServerScoped.of(HashMap::new); // memory-only: as above
    private static final ServerScoped<Map<UUID, Survey>> SURVEYS = ServerScoped.of(HashMap::new); // memory-only: a restart reads the site afresh

    /** Whether a city stands on the sea floor or in the rock. */
    public static boolean is(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).filter(LowCityWorld::low).isPresent();
    }

    public static boolean is(RivalCity c) {
        return LowCityWorld.low(c);
    }

    /** Where it lies and how one gets down to it, in a line. */
    static String where(RivalCity c) {
        return c.dwelling() == Dwelling.WATER ? "It lies on the sea floor. The towers of its keep and a lit mast rise out of the water: swim down through the opening beside it, and the bubbles lift you back up. In the light of its conduits you can breathe."
                : "It lies in the caves. A gatehouse stands on the land over it, with a stair down.";
    }

    private static String key(Dwelling home) {
        return "low:" + home.id();
    }

    /** The world's city of this home, if it has one yet. */
    public static Optional<RivalCity> of(MinecraftServer server, Dwelling home) {
        return FreeCities.keyed(server, key(home)).flatMap(RivalCityData.get(server)::get);
    }

    // ---- founding ------------------------------------------------------------------------------------------------------

    /** Founds each city there is none of yet, a few places looked at a go, and puts them on the Atlas of every town of their world. */
    static void ensure(MinecraftServer server) {
        Town first = null;
        for (Town t : TownSavedData.get(server).all())
            if (t.hall().dim().equals("minecraft:overworld") && (first == null || t.foundedDay() < first.foundedDay() || t.foundedDay() == first.foundedDay() && t.id().compareTo(first.id()) < 0)) first = t;
        if (first == null) return;
        for (Dwelling home : LowCityRules.HOMES) {
            Optional<RivalCity> c = of(server, home);
            if (c.isEmpty()) c = look(server.overworld(), home, first);
            c.ifPresent(x -> tell(server, x));
        }
    }

    /** Every town of its world hears of it once, and has it on its Atlas. */
    private static void tell(MinecraftServer server, RivalCity c) {
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all()) {
            if (!t.hall().dim().equals(c.dim()) || data.atlas(t.id()).contains(c.id())) continue;
            data.addToAtlas(t.id(), c.id());
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.low_cities.heard_" + c.dwelling().id(), c.name());
        }
    }

    private static Optional<RivalCity> look(ServerLevel level, Dwelling home, Town first) {
        Optional<int[]> at = next(level, home, null, first.hall().x(), first.hall().z());
        if (at.isEmpty()) return Optional.empty();
        Optional<RivalCity> c = create(level, home, level.getSeed(), at.get()[0], at.get()[1]);
        c.ifPresent(x -> LOG.info("The city {} ({}) is founded at {}, {}", x.name(), home.id(), x.x(), x.z()));
        return c;
    }

    /** What a look at some places came to: the first that takes a city, if any, and where to go on from. */
    private record Looked(@Nullable int[] at, int next) {}

    /**
     * The next place that takes a city of this home, or empty while none is found: reading land from noise is slow, so a few places are read
     * at a time, away from the server's own thread.
     */
    private static Optional<int[]> next(ServerLevel level, Dwelling home, @Nullable UUID self, int hallX, int hallZ) {
        CityGround ground = LowCityRules.ground(home, level.getSeed());
        CompletableFuture<Looked> looking = LOOKING.get().get(home);
        if (looking == null) {
            int n = LOOKED.get().getOrDefault(home, 0), last = 2 * LowCityRules.tries(home);
            if (n >= last) return Optional.empty();
            List<int[]> places = new ArrayList<>();
            for (; n < last && places.size() < LowCityRules.looks(home); n++) {
                int[] at = LowCityRules.spot(level.getSeed(), home, n, hallX, hallZ);
                if (free(level, ground, at, self)) places.add(new int[] {at[0], at[1], n});
            }
            int end = n;
            LOOKING.get().put(home, CompletableFuture.supplyAsync(() -> {
                for (int[] at : places) if (floor(level, home, ground, at[0], at[1]).isPresent()) return new Looked(at, at[2] + 1);
                return new Looked(null, end);
            }, Util.backgroundExecutor()));
            return Optional.empty();
        }
        if (!looking.isDone()) return Optional.empty();
        LOOKING.get().remove(home);
        Looked l = looking.join();
        LOOKED.get().put(home, l.next());
        return Optional.ofNullable(l.at()).filter(at -> free(level, ground, at, self));
    }

    /** Whether nobody's ground and no other city is near. */
    private static boolean free(ServerLevel level, CityGround ground, int[] at, @Nullable UUID self) {
        String dim = level.dimension().location().toString();
        return RivalCities.apart(level.getServer(), dim, at[0], at[1], self, ground.reach(dev.primordia.core.civ.CitySize.CITY), List.of())
                && RivalCities.unclaimed(level.getServer(), RivalCityWorld.outline(dim, at[0], at[1], ground), self);
    }

    /** The floor a city would have here by the world's noise. One in the rock has dry land over its stair. */
    private static OptionalInt floor(ServerLevel level, Dwelling home, CityGround ground, int x, int z) {
        if (home == Dwelling.WATER) {
            var land = RivalCities.land(level);
            if (!land.sea(x, z)) return OptionalInt.empty();
            var sea = level.getUncachedNoiseBiome(x >> 2, level.getSeaLevel() >> 2, z >> 2);
            if (sea.is(net.minecraft.world.level.biome.Biomes.FROZEN_OCEAN) || sea.is(net.minecraft.world.level.biome.Biomes.DEEP_FROZEN_OCEAN)) return OptionalInt.empty();
            return LowCityRules.bed(land, ground, x, z);
        } else {
            int[] way = LowGround.way(ground);
            if (!RivalCities.land(level).dry(x + way[0], z + way[1])) return OptionalInt.empty();
        }
        return DwellSearch.floor(level, home, LowCityWorld.need(ground), x, z);
    }

    /** A new city of this home, on record and nowhere yet. Empty if no species lives there. */
    static Optional<RivalCity> create(ServerLevel level, Dwelling home, long worldSeed, int x, int z) {
        MinecraftServer server = level.getServer();
        CityGround ground = LowCityRules.ground(home, worldSeed);
        long seed = worldSeed ^ (home.ordinal() + 5) * 0x9E3779B97F4A7C15L ^ x * 341873128712L ^ z * 132897987541L;
        while (dev.primordia.core.civ.rival.RivalCityRules.trait(seed) == RivalTrait.HERMIT) seed += 0x632BE59BD9B4E019L; // it is there to be dealt with
        Optional<Genome> people = LowTribes.people(level, home, seed, x, z, home == Dwelling.WATER ? 40 : -20);
        if (people.isEmpty()) return Optional.empty();
        RivalCity c = RivalCities.create(level, seed, new int[] {x, z}, LowCityRules.LEVEL, WorldClock.day(server)).withSpecies(people.get().id()).living(home).on(ground);
        var board = dev.primordia.core.civ.rival.RivalCityRules.board(seed, WorldClock.day(server) / dev.primordia.core.civ.rival.RivalCityRules.WANTS_ROTATE, dev.primordia.core.civ.rival.LayerGoods.made(home), home,
                dev.primordia.core.people.BodyNeeds.of(people.get(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE, home, false));
        c = c.withWants(board.wants(), board.speciality(), c.wantsDay());
        RivalCityData.get(server).put(c);
        RivalCityData.get(server).settle(c.id());
        FreeCities.add(server, c.id(), key(home));
        return Optional.of(c);
    }

    // ---- laying --------------------------------------------------------------------------------------------------------

    /** What has been read of a site so far. */
    private static final class Survey {
        final int x, z;
        final CompletableFuture<OptionalInt> floor;
        final ArrayDeque<ChunkRef> left;
        final List<Integer> beds = new ArrayList<>();
        int made;
        String no;

        Survey(ServerLevel level, RivalCity c) {
            x = c.x();
            z = c.z();
            floor = CompletableFuture.supplyAsync(() -> floor(level, c.dwelling(), c.ground(), x, z), Util.backgroundExecutor());
            left = new ArrayDeque<>(RivalCityWorld.outline(c.dim(), x, z, c.ground()));
        }
    }

    /** Reads the ground of a city that isn't laid yet, and lays it if it fits; else it goes on to the next place. */
    static void lay(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS)) return;
        Survey s = SURVEYS.get().get(c.id());
        if (s == null || s.x != c.x() || s.z != c.z()) SURVEYS.get().put(c.id(), s = new Survey(level, c));
        if (!s.floor.isDone()) return;
        if (s.floor.join().isEmpty()) s.no = "its ground doesn't take it";
        int y = s.floor.join().orElse(0);
        for (int n = 0, asked = 0, all = s.left.size(); n < all && asked < SiteSurvey.AHEAD && s.no == null; n++) {
            ChunkRef ch = s.left.poll();
            if (RivalCityWorld.ask(level, ch.x(), ch.z())) read(level, c, s, ch.x(), ch.z());
            else { s.left.add(ch); asked++; }
        }
        if (s.no == null && !s.left.isEmpty() || !RivalCityWorld.ask(level, c.x() >> 4, c.z() >> 4)) return;
        if (s.no == null && c.dwelling() == Dwelling.WATER) {
            s.beds.sort(null);
            y = LowCityRules.floor(s.beds.get(s.beds.size() / 2), level.getSeaLevel());
        }
        if (s.no == null && !RivalCities.unclaimed(server, RivalCityWorld.outline(c.dim(), c.x(), c.z(), c.ground()), c.id())) s.no = "the ground is claimed";
        if (s.no != null) { move(level, c, s.no); return; }
        SURVEYS.get().remove(c.id());
        RivalCityData data = RivalCityData.get(server);
        Claimant me = RivalCityWorld.claimant(c.id());
        for (ChunkRef ch : RivalCityWorld.claimed(c, data.extent(c))) if (Claims.map(server).ownerAt(ch).isEmpty()) Claims.claim(server, ch, me, 0, null);
        Claims.setPolicy(server, me, new ClaimPolicy(Set.of(), Set.of()));
        data.put(c.at(c.x(), y, c.z()));
        data.setExtent(c.id(), data.extent(c));
        data.setShown(c.id(), 0, 0);
        CityLooks.founded(level, data.get(c.id()).orElseThrow(), false);
        LOG.info("The city {} ({}) is laid at {}, {}, {}", c.name(), c.dwelling().id(), c.x(), y, c.z());
    }

    /** One chunk of its ground: how deep the sea is, what the world keeps there, and what anybody built. */
    private static void read(ServerLevel level, RivalCity c, Survey s, int cx, int cz) {
        var chunk = level.getChunk(cx, cz);
        boolean sea = c.dwelling() == Dwelling.WATER;
        int y = s.floor.join().orElseThrow();
        int low = y - 6, high = sea ? level.getMaxBuildHeight() : y + LowGround.HIGHEST + 2;
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var e : chunk.getAllReferences().entrySet()) {
            ResourceLocation id = e.getValue().isEmpty() ? null : structures.getKey(e.getKey());
            if (id == null || !KEPT.contains(id.getPath()) && id.getNamespace().equals("minecraft")) continue;
            // One that lies wholly under it, or over it, is none of its business.
            for (var start : level.structureManager().startsForStructure(SectionPos.of(new ChunkPos(cx, cz), 0), e.getKey()))
                if (start.getBoundingBox().minY() <= high && start.getBoundingBox().maxY() >= low) { s.no = "it is the place of " + id; return; }
        }
        for (var e : chunk.getBlockEntities().entrySet())
            if (e.getKey().getY() >= low && e.getKey().getY() <= high && !RivalCityWorld.natural(e.getValue())) { s.no = "somebody built at " + e.getKey().toShortString(); return; }
        int[] way = LowGround.way(c.ground());
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            boolean mouth = Math.max(Math.abs(x - c.x() - way[0]), Math.abs(z - c.z() - way[1])) <= LowGround.MOUTH;
            if (!sea && !mouth || c.ground().beyond(x - c.x(), z - c.z(), dev.primordia.core.civ.CitySize.CITY) > 0) continue;
            int top = level.getHeight(sea ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            if (sea && (x & 7) == 0 && (z & 7) == 0) {
                if (!level.getFluidState(at.set(x, level.getSeaLevel() - 3, z)).is(FluidTags.WATER)) { s.no = "it isn't all under water"; return; }
                s.beds.add(top);
            }
            // A wreck lies on the bed of many a sea; what somebody built stands out of the water, or over the stair.
            if (!sea && RivalCityWorld.made(level.getBlockState(at.set(x, top, z))) && ++s.made >= RivalCityWorld.MADE_LIMIT) { s.no = "somebody built over its stair"; return; }
            if (sea && RivalCityWorld.made(level.getBlockState(at.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z))) && at.getY() >= level.getSeaLevel() - 1
                    && ++s.made >= RivalCityWorld.MADE_LIMIT) { s.no = "somebody built on the water"; return; }
        }
    }

    /** The city goes to the next place that takes one. With none in reach there is no such city this session. */
    private static void move(ServerLevel level, RivalCity c, String why) {
        MinecraftServer server = level.getServer();
        Optional<Town> first = TownSavedData.get(server).all().stream().filter(t -> t.hall().dim().equals(c.dim())).findFirst();
        Optional<int[]> to = next(level, c.dwelling(), c.id(), first.map(t -> t.hall().x()).orElse(c.x()), first.map(t -> t.hall().z()).orElse(c.z()));
        if (to.isEmpty()) return; // it looks on, the next pass
        LOG.info("The city {} ({}) moves from {}, {} to {}, {}: {}", c.name(), c.dwelling().id(), c.x(), c.z(), to.get()[0], to.get()[1], why);
        RivalCityData.get(server).put(c.at(to.get()[0], RivalCity.UNPLACED, to.get()[1]));
    }

    /**
     * Test tools: the world's city of this home, founded round {@code from} if there is none, and built whole at once. Empty if no place in
     * reach takes one.
     */
    public static Optional<RivalCity> buildNow(ServerLevel level, Dwelling home, BlockPos from) {
        MinecraftServer server = level.getServer();
        for (int i = 0; i < 4 * LowCityRules.tries(home) && of(server, home).isEmpty(); i++) {
            next(level, home, null, from.getX(), from.getZ()).ifPresent(at -> create(level, home, level.getSeed(), at[0], at[1]));
            Optional.ofNullable(LOOKING.get().get(home)).ifPresent(CompletableFuture::join);
        }
        RivalCityData data = RivalCityData.get(server);
        for (int i = 0; i < 400; i++) {
            RivalCity c = of(server, home).orElse(null);
            if (c == null || c.placed()) break;
            RivalCityWorld.make(level, new BlockPos(c.x(), 0, c.z()), data.half(c) + dev.primordia.core.civ.rival.RivalCityLayout.WIDE_BANK + 16);
            lay(level, c);
            Optional.ofNullable(LOOKING.get().get(home)).ifPresent(CompletableFuture::join);
            Optional.ofNullable(SURVEYS.get().get(c.id())).ifPresent(s -> s.floor.join());
        }
        Optional<RivalCity> laid = of(server, home).filter(RivalCity::placed);
        laid.ifPresent(c -> {
            tell(server, c);
            RivalCityWorld.make(level, new BlockPos(c.x(), 0, c.z()), data.half(c) + dev.primordia.core.civ.rival.RivalCityLayout.WIDE_BANK + 16);
            long from_ = System.nanoTime(), most = 0;
            int strips = 0;
            while (System.nanoTime() - from_ < 120_000_000_000L && RivalCityWorld.builtSize(data.shown(c.id())).filter(s -> s.atLeast(c.size())).isEmpty()) {
                long one = System.nanoTime();
                RivalCityWorld.grow(level, c, 1);
                long took = System.nanoTime() - one;
                if (took > 100_000) strips++;
                most = Math.max(most, took);
                if (took <= 100_000) java.util.concurrent.locks.LockSupport.parkNanos(1_000_000); // its plan is being drawn, or its ground made
            }
            LOG.info("The city {} was built in {} ms, {} strips, the longest {} ms", c.name(), (System.nanoTime() - from_) / 1_000_000, strips, most / 1_000_000);
        });
        return laid;
    }

    /** Where somebody who comes by its way down stands: on the landing stage, or before the gatehouse. */
    public static BlockPos landing(ServerLevel level, RivalCity c) {
        int[] way = LowGround.way(c.ground());
        int out = c.dwelling() == Dwelling.WATER ? 2 : LowGround.MOUTH - 1;
        return new BlockPos(c.x() + way[0], c.y() + LowCityWorld.top(level, c) + 1, c.z() + way[1] + out);
    }

    // ---- tests ---------------------------------------------------------------------------------------------------------

    /** Test hook: a city of this home here and now, its floor at a height, with nothing built yet. */
    public static Optional<RivalCity> forTestsLaid(ServerLevel level, Dwelling home, BlockPos at, long seed) {
        Optional<RivalCity> c = create(level, home, seed, at.getX(), at.getZ()).map(x -> x.at(x.x(), at.getY(), x.z()));
        c.ifPresent(x -> {
            RivalCityData.get(level.getServer()).put(x);
            CityLooks.founded(level, x, false);
        });
        return c;
    }
}
