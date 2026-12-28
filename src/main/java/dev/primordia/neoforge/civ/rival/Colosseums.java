package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.ColosseumGate;
import dev.primordia.core.civ.rival.ColosseumSite;
import dev.primordia.core.civ.rival.ColosseumSite.Spot;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The colosseums of rival cities (docs/championships.md). A square city has no room for one, so once it stands as a city it builds a
 * small gatehouse for it outside a gate, on the evenest ground of the eight spots there that nobody has built on or claimed. Those
 * that built a whole one there before the fights moved keep it.
 */
public final class Colosseums {
    private Colosseums() {}

    /**
     * One that stands or is being built.
     *
     * @param y    the height of its ground layer
     * @param rows rows built so far, from the west; all of them once it stands
     */
    public record Arena(Spot spot, int y, int rows) {
        public boolean stands() { return rows >= spot.width(); }

        /** A place of the building's own in the world. */
        public BlockPos at(int x, int up, int z) { return new BlockPos(spot.x() + x, y + up, spot.z() + z); }
    }

    private static Codec<Map<UUID, Arena>> cities(int longSide, int shortSide) {
        Codec<Spot> spot = RecordCodecBuilder.<Spot>create(i -> i.group(
                Codec.INT.fieldOf("X").forGetter(Spot::x),
                Codec.INT.fieldOf("Z").forGetter(Spot::z),
                Codec.INT.fieldOf("Width").forGetter(Spot::width),
                Codec.INT.fieldOf("Depth").forGetter(Spot::depth),
                Codec.intRange(0, 3).fieldOf("Front").forGetter(Spot::front)
        ).apply(i, Spot::new)).validate(s -> Math.max(s.width(), s.depth()) == longSide && Math.min(s.width(), s.depth()) == shortSide
                ? com.mojang.serialization.DataResult.success(s) : com.mojang.serialization.DataResult.error(() -> "none is " + s.width() + " by " + s.depth()));
        Codec<Arena> arena = RecordCodecBuilder.create(i -> i.group(
                spot.fieldOf("Spot").forGetter(Arena::spot),
                Codec.INT.fieldOf("Y").forGetter(Arena::y),
                WorldCodecs.field(Codec.INT, "Rows", 0).forGetter(Arena::rows)
        ).apply(i, Arena::new));
        return WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, arena), "Cities", Map.<UUID, Arena>of()).codec();
    }

    /** The whole ones outside square cities. None is begun any more. */
    public static final class Data extends WorldStore<Map<UUID, Arena>> {
        public static final String NAME = "primordia_colosseums";
        static final Codec<Map<UUID, Arena>> CODEC = cities(Colosseum.LONG, Colosseum.SHORT);
        public static final Kind<Map<UUID, Arena>, Data> KIND = WorldStore.kind(NAME, SaveFormats.COLOSSEUMS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Arena> m) { super(KIND, m); }

        static Data get(MinecraftServer server) { return KIND.get(server); }
    }

    /** The gatehouses outside square cities. */
    public static final class Gates extends WorldStore<Map<UUID, Arena>> {
        public static final String NAME = "primordia_colosseum_gates";
        static final Codec<Map<UUID, Arena>> CODEC = cities(ColosseumGate.WIDE, ColosseumGate.DEEP);
        public static final Kind<Map<UUID, Arena>, Gates> KIND = WorldStore.kind(NAME, SaveFormats.COLOSSEUM_GATES, CODEC, Map::of, Gates::new);
        public static final Factory<Gates> FACTORY = KIND.factory();

        private Gates(Map<UUID, Arena> m) { super(KIND, m); }

        static Gates get(MinecraftServer server) { return KIND.get(server); }
    }

    /** What a square city has or is building. */
    private static Arena known(MinecraftServer server, UUID city) {
        Arena whole = Data.get(server).get().get(city);
        return whole != null ? whole : Gates.get(server).get().get(city);
    }

    private static void keep(MinecraftServer server, UUID city, Arena a) {
        if (a.spot().whole()) Data.get(server).update(m -> WorldCodecs.with(m, city, a));
        else Gates.get(server).update(m -> WorldCodecs.with(m, city, a));
    }

    /** What each city has seen of the ground at its eight spots: how uneven, or -1 where none can stand. */
    private static final ServerScoped<Map<UUID, Map<Integer, Integer>>> SEEN = ServerScoped.of(HashMap::new); // memory-only: looked at again after a restart
    /** The building a city is at work on, by row. */
    private static final ServerScoped<Map<UUID, List<List<Placed>>>> WORK = ServerScoped.of(HashMap::new); // memory-only: worked out again from the ground

    private record Placed(int x, int y, int z, String block) {}

    static void register() { WorldClock.every(RivalCityLayout.PASS_TICKS, Colosseums::tick); }

    // ---- asking ------------------------------------------------------------------------------------------------------

    /** The colosseum of a city, once it stands. */
    public static Optional<Arena> of(MinecraftServer server, UUID city) {
        Optional<RivalCity> planned = RivalCityData.get(server).get(city).filter(c -> c.ground().planned());
        if (planned.isPresent()) return planned.filter(c -> wants(server, c)).map(Colosseums::inside);
        return Optional.ofNullable(known(server, city)).filter(Arena::stands);
    }

    /** The one a city on a plan has inside its walls: it is built with the rest of it. */
    private static Arena inside(RivalCity c) {
        var spot = c.ground().shape().orElseThrow().places().stream().filter(s -> s.kind() == dev.primordia.core.civ.CityShape.Place.ARENA).findFirst().orElseThrow();
        int turn = c.ground().turn();
        var g = dev.primordia.core.civ.rival.CityGround.turned(spot.ground(), turn);
        Spot s = new Spot(c.x() + g.x0(), c.z() + g.z0(), g.x1() - g.x0() + 1, g.z1() - g.z0() + 1, Math.floorMod(spot.front() + turn, 4));
        return new Arena(s, c.y(), s.width());
    }

    /** Whether a city is one that has a colosseum: a city by size, not a village or a town. */
    static boolean wants(MinecraftServer server, RivalCity c) {
        return c.placed() && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).filter(s -> s.atLeast(CitySize.CITY)).isPresent();
    }

    // ---- building ----------------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        if (!RivalCities.enabled() || !PrimordiaConfig.get(PrimordiaConfig.RIVAL_CITY_BUILDS)) return;
        RivalCityData data = RivalCityData.get(server);
        boolean looked = false;
        for (RivalCity c : data.all()) {
            Arena a = known(server, c.id());
            if (a != null && a.stands() || c.ground().planned() || !wants(server, c)) continue;
            ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
            if (level == null) continue;
            if (a != null) build(level, c, a, false);
            else if (!looked && level.hasChunkAt(new BlockPos(c.x(), 0, c.z()))) looked = look(level, c); // one a pass: it reads some thousand columns
        }
    }

    /** Looks at one more spot of a city's, and starts building when one will do. Whether it looked at any. */
    private static boolean look(ServerLevel level, RivalCity c) {
        List<Spot> spots = ColosseumSite.round(c.x(), c.z(), RivalCityLayout.maxFootprint(), c.id().getLeastSignificantBits());
        Map<Integer, Integer> seen = SEEN.get().computeIfAbsent(c.id(), k -> new HashMap<>());
        for (int i = 0; i < spots.size(); i++) {
            if (seen.containsKey(i) || !loaded(level, spots.get(i))) continue;
            int uneven = judge(level, c, spots.get(i));
            seen.put(i, uneven);
            if (uneven >= 0 && uneven <= ColosseumSite.EVEN) begin(level, c, spots.get(i));
            return true;
        }
        if (seen.size() < spots.size()) return false;
        // Every spot is seen and none is even: the least uneven of those that will do, looked at again in case somebody has built there since.
        var best = seen.entrySet().stream().filter(e -> e.getValue() >= 0 && loaded(level, spots.get(e.getKey()))).min(Map.Entry.comparingByValue());
        if (best.isEmpty()) return false;
        Spot s = spots.get(best.get().getKey());
        int uneven = judge(level, c, s);
        if (uneven >= 0) begin(level, c, s);
        else seen.put(best.get().getKey(), uneven);
        return true;
    }

    private static boolean loaded(ServerLevel level, Spot s) { return RivalCityWorld.loaded(level, s.midX(), s.midZ(), s.look() + ColosseumSite.TAPER); }

    private static List<RivalCityLayout.Sample> samples(ServerLevel level, Spot s) {
        int step = s.whole() ? 4 : 2;
        List<RivalCityLayout.Sample> out = new ArrayList<>();
        for (int x = 0; x < s.width(); x += step) for (int z = 0; z < s.depth(); z += step) out.add(RivalCityWorld.sample(level, s.x() + x, s.z() + z, new int[] {x, z}));
        return out;
    }

    /** How uneven a spot is, or -1 if it is wet, steep, claimed or built on. */
    private static int judge(ServerLevel level, RivalCity c, Spot s) {
        Claimant me = RivalCityWorld.claimant(c.id());
        for (ChunkRef ch : ground(c, s)) if (Claims.map(level.getServer()).ownerAt(ch).filter(o -> !o.equals(me)).isPresent()) return -1;
        List<RivalCityLayout.Sample> samples = samples(level, s);
        int uneven = ColosseumSite.judge(samples);
        if (uneven < 0) return -1;
        int y = ColosseumSite.level(samples);
        return RivalCityWorld.builtBy(level, s.midX(), s.midZ(), s.look(), y, ColosseumSite.WORST) != null
                || RivalCityWorld.madeBlocks(level, s.midX(), s.midZ(), s.look(), y, ColosseumSite.WORST) >= RivalCityWorld.MADE_LIMIT ? -1 : uneven;
    }

    private static Set<ChunkRef> ground(RivalCity c, Spot s) {
        Set<ChunkRef> out = new HashSet<>();
        for (int x = s.x() >> 4; x <= (s.x() + s.width() - 1) >> 4; x++) for (int z = s.z() >> 4; z <= (s.z() + s.depth() - 1) >> 4; z++) out.add(new ChunkRef(c.dim(), x, z));
        return out;
    }

    private static Arena begin(ServerLevel level, RivalCity c, Spot s) {
        SEEN.get().remove(c.id());
        MinecraftServer server = level.getServer();
        for (ChunkRef ch : ground(c, s)) if (Claims.map(server).ownerAt(ch).isEmpty()) Claims.claim(server, ch, RivalCityWorld.claimant(c.id()), 0, null);
        Arena a = new Arena(s, ColosseumSite.level(samples(level, s)), 0);
        keep(server, c.id(), a);
        return a;
    }

    /** The next few rows, or with {@code all} every one, and then the slope from its ground into the land. */
    private static void build(ServerLevel level, RivalCity c, Arena a, boolean all) {
        Spot s = a.spot();
        if (!loaded(level, s)) return;
        List<List<Placed>> rows = WORK.get().computeIfAbsent(c.id(), k -> plan(level, c, s));
        boolean watched = level.players().stream().anyMatch(p -> !p.isSpectator() && p.distanceToSqr(s.midX(), a.y(), s.midZ()) <= (double) RivalCityLayout.WATCHED * RivalCityLayout.WATCHED);
        int stop = all ? s.width() : Math.min(s.width(), a.rows() + RivalCityLayout.rowsPerPass(watched));
        RivalCityWorld.Ground land = RivalCityWorld.untouched(level, c);
        for (int row = a.rows(); row < stop; row++)
            for (Placed b : rows.get(row)) {
                BlockState st = Building.stateOf(b.block()).orElse(null);
                BlockPos at = a.at(b.x(), b.y(), b.z());
                if (st == null || !land.mine().test(at.getX(), at.getZ())) continue;
                if (b.y() == 0) RivalCityWorld.levelColumn(level, at.getX(), at.getY(), at.getZ(), st, land.under());
                else level.setBlock(at, st, Block.UPDATE_CLIENTS);
            }
        if (stop >= s.width()) {
            WORK.get().remove(c.id());
            for (int x = s.x() - ColosseumSite.TAPER; x < s.x() + s.width() + ColosseumSite.TAPER; x++)
                for (int z = s.z() - ColosseumSite.TAPER; z < s.z() + s.depth() + ColosseumSite.TAPER; z++) {
                    int d = s.outside(x, z);
                    if (d > 0) RivalCityWorld.taper(level, land, a.y(), x, z, d, ColosseumSite.TAPER, (tx, tz) -> s.outside(tx, tz) > RivalCityWorld.CLEAR && c.ground().beyond(tx - c.x(), tz - c.z(), CitySize.CITY) > RivalCityWorld.CLEAR);
                }
        }
        Arena now = new Arena(s, a.y(), stop);
        keep(level.getServer(), c.id(), now);
    }

    /** The building's blocks by row from the west, the ground's first in each. What the building leaves open is plain ground. */
    private static List<List<Placed>> plan(ServerLevel level, RivalCity c, Spot s) {
        List<List<Placed>> floor = new ArrayList<>(), rows = new ArrayList<>();
        for (int x = 0; x < s.width(); x++) {
            floor.add(new ArrayList<>());
            rows.add(new ArrayList<>());
        }
        s.building().build(RivalCityWorld.kit(level, c), (x, y, z, b) -> (y == 0 ? floor : rows).get(x).add(new Placed(x, y, z, b)));
        for (int x = 0; x < s.width(); x++) rows.get(x).addAll(0, floor.get(x));
        return rows;
    }

    static void forget(MinecraftServer server, UUID city) {
        SEEN.get().remove(city);
        WORK.get().remove(city);
        if (Data.get(server).get().containsKey(city)) Data.get(server).update(m -> WorldCodecs.without(m, city));
        if (Gates.get(server).get().containsKey(city)) Gates.get(server).update(m -> WorldCodecs.without(m, city));
    }

    /** For tests and the Try it menu: a city's colosseum built whole at once. Empty if no spot takes one. */
    public static Optional<Arena> buildNow(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        if (c.ground().planned()) return of(server, c.id());
        if (known(server, c.id()) == null) {
            Spot best = null;
            int least = Integer.MAX_VALUE;
            for (Spot s : ColosseumSite.round(c.x(), c.z(), RivalCityLayout.maxFootprint(), c.id().getLeastSignificantBits())) {
                RivalCityWorld.make(level, new BlockPos(s.midX(), 0, s.midZ()), s.look() + ColosseumSite.TAPER);
                int uneven = judge(level, c, s);
                if (uneven < 0 || uneven >= least) continue;
                best = s;
                least = uneven;
                if (uneven <= ColosseumSite.EVEN) break;
            }
            if (best == null) return Optional.empty();
            begin(level, c, best);
        }
        Arena a = known(server, c.id());
        if (!a.stands()) {
            RivalCityWorld.make(level, new BlockPos(a.spot().midX(), 0, a.spot().midZ()), a.spot().look() + ColosseumSite.TAPER);
            build(level, c, a, true);
        }
        return of(server, c.id());
    }

    /** Whether a player is in a city's colosseum, or by its gatehouse. */
    public static boolean inside(Arena a, ServerPlayer p) {
        return a.spot().outside(p.getBlockX(), p.getBlockZ()) == 0 && p.getY() >= a.y() - 2 && p.getY() <= a.y() + a.spot().building().top();
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var now = Data.get(server).get();
        var gates = Gates.get(server).get();
        return Data.CODEC.encodeStart(ops, now).flatMap(t -> Data.CODEC.parse(ops, t)).result().filter(now::equals).isPresent()
                && Gates.CODEC.encodeStart(ops, gates).flatMap(t -> Gates.CODEC.parse(ops, t)).result().filter(gates::equals).isPresent();
    }

    /** As if this city had built a whole one before the fights moved. */
    public static Arena forTestsWhole(MinecraftServer server, UUID city, Spot s, int y) {
        Arena a = new Arena(s, y, s.width());
        keep(server, city, a);
        return a;
    }
}
