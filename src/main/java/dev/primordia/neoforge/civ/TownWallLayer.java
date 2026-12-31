package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownGround;
import dev.primordia.core.civ.TownRampart;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The citizens put up the town's wall ({@link TownWall}): every 5 seconds a whole gate, and when
 * the gates are up a few columns, out to the corners. The land is measured once, when a size's wall is first due, and kept with the world; the wall steps up
 * and down with it on a stone footing. Trees on its line are felled and a player's own blocks are never taken. When the
 * town grows, the smaller edge comes down as the bigger one goes up. Someone else's claimed land is left alone.
 *
 * <p>A wall from before 0.39, laid level with the Hall on banks of dirt, is taken down and put up again at once.
 */
public final class TownWallLayer {
    private TownWallLayer() {}

    // ---- the land, kept ---------------------------------------------------------------------------------------------

    /** The land measured round one Hall, by the ring of the wall it was measured for: a town's and a city's share one. */
    public record Survey(List<Integer> hall, Map<Integer, int[]> rings) {
        static final Codec<int[]> HEIGHTS = Codec.INT_STREAM.xmap(IntStream::toArray, IntStream::of);
        static final Codec<Integer> RING = Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Integer.parseInt(s));
            } catch (NumberFormatException e) {
                return DataResult.error(() -> "Not a ring: " + s);
            }
        }, String::valueOf);
        static final Codec<Survey> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT.listOf(), "Hall", List.<Integer>of()).forGetter(Survey::hall),
                WorldCodecs.field(WorldCodecs.map(RING, HEIGHTS), "Rings", Map.<Integer, int[]>of()).forGetter(Survey::rings)
        ).apply(i, Survey::new));

        Optional<int[]> of(CitySize size) {
            return Optional.ofNullable(rings.get(TownWall.ring(size)));
        }

        /** Whether it has land measured for a wall on another ring than this size's. */
        boolean hasOthers(CitySize size) {
            return rings.keySet().stream().anyMatch(r -> r != TownWall.ring(size));
        }

        /** The survey with only this size's ring. */
        Survey only(CitySize size) {
            return new Survey(hall, of(size).map(h -> Map.of(TownWall.ring(size), h)).orElse(Map.of()));
        }

        Survey with(CitySize size, int[] heights) {
            return new Survey(hall, WorldCodecs.with(rings, TownWall.ring(size), heights));
        }
    }

    public static final class Data extends WorldStore<Map<UUID, Survey>> {
        public static final String NAME = "primordia_town_walls";
        static final Codec<Map<UUID, Survey>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Survey.CODEC), "Towns", Map.<UUID, Survey>of()).codec();
        public static final Kind<Map<UUID, Survey>, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_WALLS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Survey> m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** The survey made round this Hall; an empty one if there is none, or the Hall has moved. */
        Survey of(UUID town, BlockPos hall) {
            List<Integer> at = List.of(hall.getX(), hall.getY(), hall.getZ());
            Survey s = get().get(town);
            return s != null && s.hall().equals(at) ? s : new Survey(at, Map.of());
        }
    }

    /** A Great City's or a Capital's wall is long: with nothing to do on it, it is looked over again after this many ticks. */
    private static final int GREAT_REST = 600;

    /** What a town was when its whole wall was last found up, and until when that is taken for true. */
    private record Looked(String key, long until) {}

    private static final ServerScoped<Map<UUID, Looked>> LOOKED = ServerScoped.of(HashMap::new); // memory-only: they look again half a minute later anyway

    static void lay(MinecraftServer server) {
        List<Town> towns = List.copyOf(TownSavedData.get(server).all());
        for (Town t : towns) {
            long now = server.overworld().getGameTime();
            String key = Towns.size(server, t) + "/" + t.level();
            Looked was = t.great() ? LOOKED.get().get(t.id()) : null;
            if (was != null && was.key().equals(key) && now < was.until()) continue;
            if (layFor(server, t, TownWall.COLUMNS_PER_PASS) == 0 && t.great()) LOOKED.get().put(t.id(), new Looked(key, now + GREAT_REST));
        }
        Data data = Data.get(server);
        for (UUID id : data.get().keySet()) if (towns.stream().noneMatch(t -> t.id().equals(id))) {
            data.update(m -> WorldCodecs.without(m, id));
            break;
        }
    }

    // ---- the work ---------------------------------------------------------------------------------------------------

    /** A town's wall on its land: its columns, those of each gate, those between the gates, what comes down, what earlier walls put where, and what goes where now. */
    record Work(List<TownWall.Column> columns, List<List<TownWall.Column>> gates, List<TownWall.Column> rest, List<TownWall.Spot> outgrown, Map<Long, List<String>> earlier, Map<Long, String> now, TownRampart.Land land, CityKit kit) {
        /** Whether the wall, or one the town had before, puts this block here. */
        boolean has(int x, int y, int z, String id) {
            long k = CityBuilder.Plan.keyOf(x, y, z);
            String want = now.get(k);
            return want != null && TownWall.sameButColour(want, id) || earlier.getOrDefault(k, List.of()).stream().anyMatch(b -> TownWall.sameButColour(b, id));
        }
    }

    private record WorkKey(UUID town, Survey survey, String palette, List<String> others, CitySize size, int townLevel) {}

    /** The town last asked about longest ago goes first. */
    private static final ServerScoped<Map<WorkKey, Work>> WORK = ServerScoped.of(() -> new LinkedHashMap<>(16, 0.75f, true) { // memory-only: worked out from the survey
        @Override
        protected boolean removeEldestEntry(Map.Entry<WorkKey, Work> e) {
            return size() > 8;
        }
    });

    /** The work for a town as it is now, or empty while its land hasn't been measured. */
    static Optional<Work> work(MinecraftServer server, ServerLevel level, Town town, CitySize size) {
        BlockPos hall = Towns.hallOf(town);
        Survey survey = Data.get(server).of(town.id(), hall);
        if (survey.of(size).isEmpty()) return Optional.empty();
        String palette = TownBuildings.palette(server, town, level, hall);
        List<String> others = TownDressLayer.looks(level, town, hall);
        return Optional.of(WORK.get().computeIfAbsent(new WorkKey(town.id(), survey, palette, others, size, town.level()), k -> {
            Map<CitySize, TownWall.Ground> lands = lands(survey);
            CityKit kit = TownWall.kit(palette, town.level());
            List<CityKit> kits = TownWall.kits(palette, others, town.level());
            CityBuilder.Plan plan = TownWall.plan(kit, size, lands.get(size));
            List<CityBuilder.Plan> before = TownWall.before(kit, size, kits, lands);
            List<CityBuilder.Plan> down = before;
            if (size.ownOnly()) { // the old wall stays till this one is up (openUp)
                Map<CitySize, TownWall.Ground> here = new EnumMap<>(CitySize.class);
                here.put(size, lands.get(size));
                down = TownWall.before(kit, size, kits, here);
            }
            Map<Long, String> now = new HashMap<>();
            plan.forEach((x, y, z, b) -> { if (!TownWall.isAir(b)) now.put(CityBuilder.Plan.keyOf(x, y, z), TownWall.id(b)); });
            List<TownWall.Column> columns = TownWall.columns(plan);
            List<List<TownWall.Column>> gates = TownWall.gates(columns, kit, size);
            Set<Long> inGates = new HashSet<>();
            for (List<TownWall.Column> gate : gates) for (TownWall.Column c : gate) inGates.add(TownWall.key(c.x(), c.z()));
            List<TownWall.Column> rest = columns.stream().filter(c -> !inGates.contains(TownWall.key(c.x(), c.z()))).toList();
            return new Work(columns, gates, rest, TownWall.outgrown(plan, down), TownWall.earlier(before), now, lands.get(size), kit);
        }));
    }

    private static Map<CitySize, TownWall.Ground> lands(Survey survey) {
        Map<CitySize, TownWall.Ground> out = new EnumMap<>(CitySize.class);
        for (CitySize s : CitySize.TOWNS) survey.of(s).ifPresent(h -> out.put(s, new TownWall.Ground(TownWall.ring(s), h)));
        return out;
    }

    /**
     * Puts up to {@code budget} columns of one town's wall, or a gate, which goes up whole however many it has (and takes
     * down what it outgrew); returns how many changed.
     */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        if (Towns.sizeState(server, town).citizens() == 0) return 0;
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        if (level == null || !level.hasChunkAt(hall)) return 0;
        CitySize size = Towns.size(server, town);
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        if (Data.get(server).of(town.id(), hall).of(size).isEmpty()) {
            if (!TownGroundLayer.ready(server, town, TownGround.reach(size))) return 0; // it stands on the ground as it will stay
            if (!loaded(level, hall, TownWall.farthest(size))) return 0;
            // A wall already standing comes down whole, so its new one goes up whole too: no gap to walk in by.
            if (measure(server, level, town, hall, size, land)) budget = Integer.MAX_VALUE;
        }
        Work w = work(server, level, town, size).orElseThrow();
        int done = 0;
        for (TownWall.Spot s : w.outgrown()) {
            BlockPos at = hall.offset(s.x(), s.y() - 1, s.z());
            if (level.hasChunkAt(at) && ours(server, level, at, land)) takeDown(level, at, s.block());
        }
        for (List<TownWall.Column> gate : w.gates()) {
            if (done >= budget) break;
            if (!gate.stream().allMatch(c -> level.hasChunkAt(hall.offset(c.x(), -1, c.z())))) continue; // half of it would stand till the rest is loaded
            for (TownWall.Column c : gate) if (layIfOurs(server, level, hall, c, w, town, land)) done++;
        }
        for (TownWall.Column c : w.rest()) {
            if (done >= budget) break;
            if (layIfOurs(server, level, hall, c, w, town, land)) done++;
        }
        if (size.ownOnly() && done == 0 && budget > 0 && loaded(level, hall, TownWall.farthest(size))) done = openUp(server, level, town, hall, land, size);
        return done;
    }

    /** Whether the land under a size's wall has been measured, so the wall stands or is going up. */
    static boolean measured(MinecraftServer server, Town town, CitySize size) {
        return Data.get(server).of(town.id(), Towns.hallOf(town)).of(size).isPresent();
    }

    /** Whether something stands in one of a town's gates. */
    public static boolean inGate(MinecraftServer server, ServerLevel level, Town town, net.minecraft.world.phys.AABB box) {
        if (level != Towns.levelOf(server, town)) return false;
        BlockPos hall = Towns.hallOf(town);
        return work(server, level, town, Towns.size(server, town)).filter(w -> w.gates().stream().flatMap(List::stream)
                .anyMatch(c -> box.maxX > hall.getX() + c.x() && box.minX < hall.getX() + c.x() + 1 && box.maxZ > hall.getZ() + c.z() && box.minZ < hall.getZ() + c.z() + 1)).isPresent();
    }

    private static boolean layIfOurs(MinecraftServer server, ServerLevel level, BlockPos hall, TownWall.Column c, Work w, Town town, Claimant land) {
        BlockPos base = hall.offset(c.x(), -1, c.z());
        return level.hasChunkAt(base) && ours(server, level, base, land) && layColumn(level, base, c, w, town);
    }

    /** Puts up all of a town's wall now, for the Test menu's towns. */
    public static void finish(MinecraftServer server, Town town) {
        for (int i = 0; i < 4 && layFor(server, town, Integer.MAX_VALUE) > 0; i++); // again for what hung on a block laid after it
    }

    /**
     * Takes down the old wall of a Great City or a Capital, all at once, when the new one round its outer wards is up, and mends the ground
     * it stood in. Its survey is then dropped, so nothing built there later is ever taken for the old wall. Returns the
     * blocks changed.
     */
    private static int openUp(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Claimant land, CitySize size) {
        Data data = Data.get(server);
        Survey survey = data.of(town.id(), hall);
        if (!survey.hasOthers(size)) return 0;
        Map<CitySize, TownWall.Ground> lands = lands(survey);
        lands.remove(size);
        int[] done = {0};
        List<CityKit> kits = TownWall.kits(TownBuildings.palette(server, town, level, hall), TownDressLayer.looks(level, town, hall), town.level());
        CityKit own = TownWall.kit(TownBuildings.palette(server, town, level, hall));
        for (Map.Entry<CitySize, TownWall.Ground> e : lands.entrySet()) if (e.getKey() != CitySize.VILLAGE) for (CityKit kit : kits)
            TownWall.plan(kit, e.getKey(), e.getValue()).forEach((x, y, z, b) -> {
                if (Math.max(Math.abs(x), Math.abs(z)) < CityGrid.WALL_STREET) return; // a Builder's inner wall stays
                TownWall.Mend mend = TownWall.mend(x, y, z, b, e.getValue().at(x, z), TownWall.ring(e.getKey()));
                BlockPos at = hall.offset(x, y - 1, z);
                if (mend == TownWall.Mend.LEAVE || !ours(server, level, at, land) || TownRefits.holdsSomething(level, at)) return;
                BlockState have = level.getBlockState(at);
                if (mend == TownWall.Mend.FILL ? !have.canBeReplaced() || !have.getFluidState().isEmpty() : !TownWall.sameButColour(id(have), TownWall.id(b))) return;
                level.setBlock(at, mend == TownWall.Mend.AIR ? Blocks.AIR.defaultBlockState() : earth(level, at, own, x, z), Block.UPDATE_CLIENTS);
                done[0]++;
            });
        Survey next = survey.only(size);
        data.update(m -> WorldCodecs.with(m, town.id(), next));
        return done[0];
    }

    private static void takeDown(ServerLevel level, BlockPos at, String block) {
        if (TownWall.sameButColour(id(level.getBlockState(at)), TownWall.id(block)) && !TownRefits.holdsSomething(level, at))
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    static boolean loaded(ServerLevel level, BlockPos hall, int r) {
        for (int x = (hall.getX() - r) >> 4; x <= (hall.getX() + r) >> 4; x++)
            for (int z = (hall.getZ() - r) >> 4; z <= (hall.getZ() + r) >> 4; z++) if (!level.hasChunk(x, z)) return false;
        return true;
    }

    /**
     * Measures the land for a size's wall and keeps it. A wall laid level with the Hall, as they were before 0.39, comes
     * down with its bank of dirt. Returns whether there was one.
     */
    private static boolean measure(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, CitySize size, Claimant land) {
        int ground = hall.getY() - 1;
        Data data = Data.get(server);
        Survey survey = data.of(town.id(), hall);
        // What walls of the town's may stand here now, by spot: the old level ones, and those on land measured before.
        List<CityBuilder.Plan> level0 = new ArrayList<>(), standing = new ArrayList<>();
        Map<CitySize, TownWall.Ground> lands = lands(survey);
        for (CityKit kit : TownWall.kits(TownBuildings.palette(server, town, level, hall), TownDressLayer.looks(level, town, hall), town.level())) for (CitySize s : CitySize.TOWNS) {
            if (s.ordinal() > size.ordinal()) continue;
            if (lands.isEmpty()) level0.add(TownWall.level(kit, s));
            else if (lands.containsKey(s)) standing.add(TownWall.plan(kit, s, lands.get(s)));
        }
        Set<Long> stood = new HashSet<>();
        List<BlockPos> down = new ArrayList<>();
        for (CityBuilder.Plan p : level0) p.forEach((x, y, z, b) -> {
            BlockPos at = hall.offset(x, y - 1, z);
            if (TownWall.isAir(b) || !ours(server, level, at, land) || !TownWall.sameButColour(id(level.getBlockState(at)), TownWall.id(b))) return;
            if (y == 1 || y == 2) stood.add(TownWall.key(x, z));
            // Its paving is street like any other, and stays till the new gate's is laid.
            if (y > 0 && !TownRefits.holdsSomething(level, at)) down.add(at);
        });
        // A few fences and lanterns on the line are not a wall.
        boolean had = stood.size() >= CityBuilder.VILLAGE_HALF;
        if (!had) stood.clear();
        standing.addAll(level0);
        Map<Long, List<String>> known = TownWall.earlier(standing);
        TownRampart.Land natural = (x, z) -> landAt(level, hall, x, z, known);
        List<int[]> cells = TownWall.cells(TownWall.ring(size));
        int[] heights = new int[cells.size()];
        for (int i = 0; i < heights.length; i++) {
            int x = cells.get(i)[0], z = cells.get(i)[1];
            // Under the old wall, and a block beside it, the ground is the wall's own bank or trench.
            boolean under = false;
            for (int dx = -1; dx <= 1 && !under; dx++) for (int dz = -1; dz <= 1 && !under; dz++) under = stood.contains(TownWall.key(x + dx, z + dz));
            int far = Math.max(Math.abs(x), Math.abs(z));
            boolean outer = far >= CityGrid.WALL_STREET && far <= CityBuilder.WALLED_HALF;
            boolean village = far == CityBuilder.VILLAGE_HALF;
            heights[i] = under && (outer || village) ? TownWall.between(x, z, outer ? CitySize.TOWN : CitySize.VILLAGE, natural) : natural.at(x, z);
        }
        if (had) {
            for (BlockPos at : down) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int i = 0; i < heights.length; i++) {
                int x = cells.get(i)[0], z = cells.get(i)[1];
                if (!stood.contains(TownWall.key(x, z))) continue;
                BlockPos at = hall.offset(x, -1, z);
                for (int y = 0; y > heights[i]; y--)
                    if (level.getBlockState(at.above(y)).is(Blocks.DIRT)) level.setBlock(at.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        Survey next = survey.with(size, heights);
        data.update(m -> WorldCodecs.with(m, town.id(), next));
        return had;
    }

    /** The land's height at an offset, from the Hall's ground: the top block of natural ground, street or water, whatever is built or grows on it. */
    static int landAt(ServerLevel level, BlockPos hall, int x, int z, Map<Long, List<String>> known) {
        int ground = hall.getY() - 1, wx = hall.getX() + x, wz = hall.getZ() + z;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = Math.min(level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1 - ground, TownWall.REACH); y > -TownWall.REACH; y--) {
            BlockState s = level.getBlockState(at.set(wx, ground + y, wz));
            if (!s.getFluidState().isEmpty()) return y;
            if (s.canBeReplaced() || s.isAir()) continue;
            String id = id(s);
            boolean soil = TownStreets.natural(id) || TownStreets.tierOf(id) >= 0 || s.is(Blocks.FARMLAND)
                    || s.is(TribeHuts.HUT_CLEARABLE) && s.isCollisionShapeFullBlock(level, at) && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS);
            if (!soil || s.is(Blocks.SNOW)) continue;
            List<String> wall = known.get(CityBuilder.Plan.keyOf(x, y, z));
            if (y > 0 && wall != null && wall.stream().anyMatch(b -> TownWall.sameButColour(b, id))) continue;
            return y;
        }
        return -TownWall.REACH;
    }

    /** The town's palette changed from {@code was}: what stands of its wall is put in the new one at once, and a Martial city's old ditch is filled. */
    static void redress(MinecraftServer server, Town town, String was) {
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        if (level == null || !level.hasChunkAt(hall)) return;
        CitySize size = Towns.size(server, town);
        Work w = work(server, level, town, size).orElse(null);
        if (w == null) return; // no wall yet, or an old one: the citizens' next round sees to it
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        // Which columns the old wall stood in, read before anything of it comes down.
        Set<Long> stood = new HashSet<>();
        CityBuilder.Plan old = TownWall.plan(TownWall.kit(was, town.level()), size, w.land());
        old.forEach((x, y, z, b) -> {
            BlockPos at = hall.offset(x, y - 1, z);
            if (!TownWall.isAir(b) && level.hasChunkAt(at) && TownWall.sameButColour(id(level.getBlockState(at)), TownWall.id(b))) stood.add(TownWall.key(x, z));
        });
        if (stood.isEmpty()) return;
        layFor(server, town, 0); // what the new wall has no place for comes down
        for (TownWall.Column c : w.columns()) {
            BlockPos base = hall.offset(c.x(), -1, c.z());
            // A tower or gate may be a little wider in one look than another: a column beside the old wall is part of it.
            boolean beside = false;
            for (int dx = -2; dx <= 2 && !beside; dx++) for (int dz = -2; dz <= 2 && !beside; dz++) beside = stood.contains(TownWall.key(c.x() + dx, c.z() + dz));
            if (beside && level.hasChunkAt(base) && ours(server, level, base, land)) layColumn(level, base, c, w, town);
        }
        if (TownForms.look(was) == CityKit.Look.MARTIAL) old.forEach((x, y, z, b) -> {
            BlockPos at = hall.offset(x, y - 1, z);
            if (Math.max(Math.abs(x), Math.abs(z)) <= TownWall.ring(size) + 2 || !TownWall.isAir(b) || !level.hasChunkAt(at) || !ours(server, level, at, land)
                    || w.now().containsKey(CityBuilder.Plan.keyOf(x, y, z))) return;
            if (level.getBlockState(at).canBeReplaced()) level.setBlock(at, earth(level, at, TownWall.kit(TownBuildings.palette(server, town, level, hall)), x, z), Block.UPDATE_CLIENTS);
        });
    }

    /** Whether the town's wall stands: most of the columns it may build here are up. Its chunks have to be loaded, or what was {@code before} holds. */
    public static boolean stands(MinecraftServer server, Town town, boolean before) {
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        if (level == null || !level.hasChunkAt(hall)) return before;
        // While the new wall of a Great City or a Capital goes up its old one stands, and counts.
        CitySize size = Towns.size(server, town);
        if (town.great() && Data.get(server).of(town.id(), hall).hasOthers(size)) return before;
        Work w = work(server, level, town, size).orElse(null);
        if (w == null) return before;
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int may = 0, up = 0;
        for (TownWall.Column c : w.columns()) {
            BlockPos base = hall.offset(c.x(), -1, c.z());
            if (!level.hasChunkAt(base)) return before;
            if (!ours(server, level, base, land)) continue;
            may++;
            if (c.spots().stream().allMatch(s -> TownWall.isAir(s.block()) || Building.matches(level, base.above(s.y()), s.block()))) up++;
        }
        return may > 0 && up >= may * 0.8;
    }

    /** Whether a spot is the town's to build on: its own land or no one's. */
    static boolean ours(MinecraftServer server, ServerLevel level, BlockPos at, Claimant land) {
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), at);
        return owner.isEmpty() || owner.get().equals(land);
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
    }

    static BlockState block(String id) {
        return Building.stateOf(id).orElse(Blocks.AIR.defaultBlockState());
    }

    private static final int GROUND_UP = 11, GROUND_DOWN = 8;

    /** The column's ground, relative to the Hall's: the top solid block that isn't a plant, leaves or a tree. */
    static int groundAt(ServerLevel level, int x, int z, int hallGround) {
        int top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, hallGround + GROUND_UP);
        for (int y = top; y >= hallGround - GROUND_DOWN - 1; y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.isAir() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || (s.canBeReplaced() && s.getFluidState().isEmpty())) continue;
            return y - hallGround;
        }
        return -GROUND_DOWN - 1;
    }

    /** Puts up one column if it needs it; returns whether anything changed. */
    static boolean layColumn(ServerLevel level, BlockPos base, TownWall.Column c, Work w, Town town) {
        int land = w.land().at(c.x(), c.z());
        if (Math.abs(land) >= TownWall.REACH) return false;
        // A tree on the line comes down, if it is one that grew there.
        BlockPos trunk = base.above(land + 1);
        if (c.bottom().isPresent() && level.getBlockState(trunk).is(BlockTags.LOGS) && level.getBlockState(trunk.below()).is(BlockTags.DIRT)
                && !w.has(c.x(), land + 1, c.z(), id(level.getBlockState(trunk))))
            TownClearing.fell(level, town, trunk, Towns.hallOf(town), Set.of());
        return layColumn(level, base, c, w.earlier(), land, w.kit().stone());
    }

    /** As above, on ground {@code land} above the Hall's, with a footing of {@code stone} down through water or a hollow. */
    public static boolean layColumn(ServerLevel level, BlockPos base, TownWall.Column c, Map<Long, List<String>> earlier, int land, CityKit.Mix stone) {
        boolean changed = false;
        int foot = c.bottom().orElse(Integer.MAX_VALUE);
        if (foot <= land + 1)
            for (int y = foot - 1; y >= foot - TownRampart.MAX_FOOTING; y--) {
                BlockPos at = base.above(y);
                if (!level.getBlockState(at).canBeReplaced()) break;
                Optional<BlockState> want = Building.stateOf(stone.at(c.x(), y, c.z()));
                if (want.isEmpty()) break;
                level.setBlock(at, want.get(), Block.UPDATE_CLIENTS);
                changed = true;
            }
        for (TownWall.Spot s : c.spots()) {
            BlockPos at = base.above(s.y());
            if (Building.matches(level, at, s.block())) continue;
            BlockState have = level.getBlockState(at);
            List<String> before = earlier.get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z()));
            if (!TownWall.mayReplace(id(have), have.canBeReplaced(), before) || TownRefits.holdsSomething(level, at)) continue;
            Optional<BlockState> want = TownWall.isAir(s.block()) ? Optional.of(Blocks.AIR.defaultBlockState()) : Building.stateOf(s.block());
            if (want.isEmpty()) continue;
            level.setBlock(at, want.get(), Block.UPDATE_CLIENTS);
            changed = true;
        }
        return changed;
    }

    /** The land's own ground for a mended spot. Sand with nothing under it would fall, so sandstone goes there. */
    private static BlockState earth(ServerLevel level, BlockPos at, CityKit kit, int x, int z) {
        BlockState earth = Building.stateOf(kit.earth(x, z)).orElseThrow();
        return earth.is(Blocks.SAND) && net.minecraft.world.level.block.FallingBlock.isFree(level.getBlockState(at.below())) ? Blocks.SANDSTONE.defaultBlockState() : earth;
    }
}
