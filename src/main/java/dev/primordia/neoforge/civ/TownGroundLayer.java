package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownGardens;
import dev.primordia.core.civ.TownGround;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.CampBlocks;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Sculpting;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The citizens level their town ({@link TownGround}), from the square outward, a round of columns at a time: holes are filled,
 * bumps cut, and a rise between two levels is held with stone. The Hall, the streets, the gardens and the wall wait for the
 * ground they stand on. What the citizens laid before is taken up and laid again; a building of the town's or a camp hut
 * standing too high or low is moved first, one at a time and for nothing. Whatever a player built stays, by the checks a
 * Shaper's crew makes ({@link Sculpting.Crew}).
 *
 * <p>A new town does this by itself. One that stood before asks its leader at the Hall ({@link #offered}).
 *
 * <p>Citizens with nothing else to do dig where they can be seen ({@code TownCrewGoal}). With none to spare for a minute of
 * daylight the work goes on without them.
 */
public final class TownGroundLayer {
    private TownGroundLayer() {}

    /** Ticks between two strokes of a citizen's shovel, and how many blocks each moves. */
    static final int STROKE = 10, BLOCKS_PER_STROKE = 3;
    /** Blocks moved every 5 seconds with nobody there, and how long nobody has to have been. */
    static final int ALONE_PER_PASS = 30, ALONE_AFTER = 1200;
    /** How far round where a citizen stands its shovel reaches. */
    private static final int ARM = 2;
    /** Looks at a column somebody stands on, 5 seconds apart, before the rest of the town goes on without it. */
    private static final int PATIENCE = 6;
    /** How far out the land is looked over before the work starts: past the gates of a town and the ground eased beyond them. */
    private static final int MEASURED = 48;
    /** Columns looked out at a time for the citizens to spread over. */
    private static final int AT_ONCE = 120;
    /** How long the ground waits for one building or hut to be raised again before the next is left where it stands. */
    private static final int MOVE_WAIT = 12_000;

    static void register() {
        WorldClock.every(100, TownGroundLayer::lay);
        WorldClock.every(STROKE, TownGroundLayer::strokes);
        PlacedGround.register();
    }

    static boolean on() {
        return TownRefits.on();
    }

    // ---- saved state --------------------------------------------------------------------------------------------------

    /**
     * What a town's citizens are to do with the ground round one Hall.
     *
     * @param hall  the Hall it is about: a Hall set elsewhere starts anew
     * @param yes   whether they may; false after a leader's "not now"
     * @param gates the land at the four gates, empty until it could be measured
     * @param done  how far out all is done, in blocks; -1 at the start
     * @param edge  how far out the plan went for the town's size then; past it the ground is only eased into the land
     */
    record Plan(List<Integer> hall, boolean yes, List<Integer> gates, int done, int edge) {
        static final Codec<Plan> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.INT.listOf(), "Hall", List.<Integer>of()).forGetter(Plan::hall),
                WorldCodecs.field(Codec.BOOL, "Yes", false).forGetter(Plan::yes),
                WorldCodecs.field(Codec.INT.listOf(), "Gates", List.<Integer>of()).forGetter(Plan::gates),
                WorldCodecs.field(Codec.INT, "Done", -1).forGetter(Plan::done),
                WorldCodecs.field(Codec.INT, "Edge", 0).forGetter(Plan::edge)
        ).apply(i, Plan::new));

        Optional<TownGround> ground() {
            return gates.size() == 4 ? Optional.of(new TownGround(gates.get(0), gates.get(1), gates.get(2), gates.get(3))) : Optional.empty();
        }

        Plan done(int out) {
            return new Plan(hall, yes, gates, out, edge);
        }

        /** For a town grown since: what was only eased into the land is still to be levelled. */
        Plan upTo(int further) {
            return further <= edge ? this : new Plan(hall, yes, gates, edge == 0 ? done : Math.min(done, edge), further);
        }
    }

    /** @param placed what players built of dirt, stone and the like, by settlement ({@link PlacedGround}) */
    record Saved(Map<UUID, Plan> towns, Map<UUID, Set<Long>> placed) {
        private static final Codec<Set<Long>> POSITIONS = Codec.LONG_STREAM.xmap(s -> s.boxed().collect(java.util.stream.Collectors.toUnmodifiableSet()), s -> s.stream().mapToLong(Long::longValue).sorted());
        static final Codec<Saved> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Plan.CODEC), "Towns", Map.<UUID, Plan>of()).forGetter(Saved::towns),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, POSITIONS), "Placed", Map.<UUID, Set<Long>>of()).forGetter(Saved::placed)
        ).apply(i, Saved::new));

        Saved with(UUID town, Plan p) {
            return new Saved(WorldCodecs.with(towns, town, p), placed);
        }

        Saved without(UUID town) {
            return new Saved(WorldCodecs.without(towns, town), placed);
        }

        Set<Long> placedIn(UUID settlement) {
            return placed.getOrDefault(settlement, Set.of());
        }

        Saved withPlaced(UUID settlement, Set<Long> all) {
            return new Saved(towns, all.isEmpty() ? WorldCodecs.without(placed, settlement) : WorldCodecs.with(placed, settlement, Set.copyOf(all)));
        }
    }

    public static final class Data extends WorldStore<Saved> {
        public static final String NAME = "primordia_town_ground";
        public static final Kind<Saved, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_GROUND, Saved.CODEC, () -> new Saved(Map.of(), Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Saved m) {
            super(KIND, m);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static List<Integer> at(Town t) {
        return List.of(t.hall().x(), t.hall().y(), t.hall().z());
    }

    /** What was said about a town's ground, or empty if nobody has been asked yet. */
    private static Optional<Plan> plan(MinecraftServer server, Town t) {
        return Optional.ofNullable(Data.get(server).get().towns().get(t.id())).filter(p -> p.hall().equals(at(t)));
    }

    private static void put(MinecraftServer server, Town t, Plan p) {
        Data.get(server).update(m -> m.with(t.id(), p));
    }

    /** The plan of a town whose citizens level it, once the land at its gates is measured. */
    private static Optional<Plan> live(MinecraftServer server, Town t) {
        return on() ? plan(server, t).filter(p -> p.yes() && !p.gates().isEmpty()) : Optional.empty();
    }

    /** From now on the citizens level this town. A town is founded so. */
    static void begin(MinecraftServer server, Town t) {
        if (open(server, t)) put(server, t, new Plan(at(t), true, List.of(), -1, 0));
    }

    /** Whether the Hall stands under the sky and on dry land: a town in a cave or on the sea floor keeps its ground. */
    private static boolean open(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos hall = Towns.hallOf(t);
        return level != null && level.hasChunkAt(hall) && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.getX(), hall.getZ()) <= hall.getY() + 1
                && level.getFluidState(hall.above()).isEmpty();
    }

    /** Whether the Hall has yet to ask a town's leader if the citizens may level it. */
    static boolean offered(MinecraftServer server, Town t) {
        return on() && plan(server, t).isEmpty() && open(server, t);
    }

    /** Whether a leader may still say yes: nobody was asked, or the answer was "not now". */
    static boolean asks(MinecraftServer server, Town t) {
        return on() && !levels(server, t) && open(server, t);
    }

    /** Whether the citizens level this town, or have. */
    public static boolean levels(MinecraftServer server, Town t) {
        return on() && plan(server, t).filter(Plan::yes).isPresent();
    }

    /** The leader's answer at the Hall. */
    static void answer(ServerPlayer p, Town t, boolean yes) {
        if (!dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BUILD) || levels(p.server, t)) return;
        if (!yes) put(p.server, t, new Plan(at(t), false, List.of(), -1, 0));
        else {
            begin(p.server, t);
            Notify.event(p, "town", levels(p.server, t) ? "civ.town_ground.starts" : "civ.town_ground.covered", t.name());
        }
    }

    // ---- what the rest of the town asks --------------------------------------------------------------------------------

    /** Whether the ground a town's citizens would build on so far out is as it will stay. */
    static boolean ready(MinecraftServer server, Town t, int out) {
        if (!on()) return true;
        Optional<Plan> p = plan(server, t).filter(Plan::yes);
        int edge = edge(server, t);
        return p.isEmpty() || p.get().upTo(edge).done() >= Math.min(out, edge);
    }

    /** How far the ground is, in hundredths of the way out to the wall; empty with nothing to do. */
    static Optional<Integer> progress(MinecraftServer server, Town t) {
        int edge = edge(server, t);
        return live(server, t).map(p -> p.upTo(edge)).filter(p -> p.done() < edge).map(p -> {
            int side = 2 * p.done() + 1, all = 2 * edge + 1;
            return side * side * 100 / (all * all);
        });
    }

    /** The y a building stands at on a plot with this middle: on the ground as it will be, or {@code asked} where it won't change. */
    static int floor(MinecraftServer server, ServerLevel level, Town t, int dx, int dz, int asked) {
        Optional<Plan> p = live(server, t);
        if (p.isEmpty() || TownGround.out(dx, dz) > CityGrid.HALF) return asked;
        int y = t.hall().y() + p.get().ground().orElseThrow().at(dx, dz);
        // Done, and still not level: something of a player's is there.
        return TownGround.out(dx, dz) <= p.get().done() && land(level, t.hall().x() + dx, t.hall().z() + dz) != y - 1 ? asked : y;
    }

    /** As above, for the building on a plot. */
    static int floor(MinecraftServer server, ServerLevel level, Town t, CityPlan.Plot plot, int asked) {
        return floor(server, level, t, plot.minX() + CityPlan.PLOT / 2, plot.minZ() + CityPlan.PLOT / 2, asked);
    }

    /** Levels a plot or a ward now, as its builders stake it out. Its corner and size are offsets from the Hall. */
    static void stake(MinecraftServer server, ServerLevel level, Town t, int x0, int z0, int size) {
        stake(server, level, t, x0, z0, size, Set.of());
    }

    /** @param mine plots of a building just taken down, which is raised again there */
    static void stake(MinecraftServer server, ServerLevel level, Town t, int x0, int z0, int size, Collection<CityPlan.Plot> mine) {
        Optional<Plan> p = live(server, t);
        if (p.isEmpty()) return;
        Site site = new Site(server, level, t, p.get(), CityGrid.HALF); // a plot may lie past the town's edge
        site.taken.removeAll(mine);
        Sculpting.Crew crew = site.crew(x0 + size / 2, z0 + size / 2, size);
        for (int x = x0; x < x0 + size; x++) for (int z = z0; z < z0 + size; z++)
            for (int i = 0; i <= TownGround.DEEPEST && site.dig(crew, x, z) == Dug.MOVED; i++);
        for (int x = x0; x < x0 + size; x++) for (int z = z0; z < z0 + size; z++) site.face(x, z, Integer.MAX_VALUE);
    }

    /** Whether a block is ground the citizens cut away to stand something on the level. */
    static boolean cuts(MinecraftServer server, ServerLevel level, Town t, BlockPos at) {
        int dx = at.getX() - t.hall().x(), dz = at.getZ() - t.hall().z();
        return live(server, t).isPresent() && TownGround.out(dx, dz) <= CityGrid.HALF && TownStreets.natural(TownWallLayer.id(level.getBlockState(at)))
                && at.getY() >= floor(server, level, t, dx, dz, Integer.MAX_VALUE) && !PlacedGround.is(server, t.id(), at);
    }

    /** Whether a block is stone the citizens hold a rise with: breaking it drops nothing, as with the rest of what they lay. */
    static boolean holds(MinecraftServer server, ServerLevel level, Town t, BlockPos pos, String id) {
        if (!id.equals(FACE)) return false;
        int dx = pos.getX() - t.hall().x(), dz = pos.getZ() - t.hall().z(), out = TownGround.out(dx, dz);
        Optional<Plan> p = live(server, t).filter(x -> out <= x.done() + 1);
        return p.isPresent() && !PlacedGround.is(server, t.id(), pos) && pos.getY() < land(level, pos.getX(), pos.getZ()) && out <= edge(server, t) + TownGround.EASE;
    }

    /** How far out the plan goes: to the wall, or to the street inside one that already stands on the land as it was. */
    private static int edge(MinecraftServer server, Town t) {
        CitySize size = Towns.size(server, t);
        return TownWallLayer.measured(server, t, size) ? Math.min(TownGround.reach(size), TownWall.ring(size) - 1) : TownGround.reach(size);
    }

    /**
     * How far out the last round lies: past the edge, where the ground is eased into the land. A wall that stood before the
     * citizens came to level the ground keeps what it stands on.
     */
    private static int end(MinecraftServer server, Town t, Plan p) {
        CitySize size = Towns.size(server, t);
        int edge = p.edge();
        return edge == TownWall.ring(size) - 1 && TownWallLayer.measured(server, t, size) ? edge : edge + TownGround.EASE;
    }

    // ---- the ground itself ---------------------------------------------------------------------------------------------

    static final String FACE = "minecraft:stone_bricks";

    /** The y of a column's top block of ground, under what grows on it. */
    public static int land(ServerLevel level, int x, int z) {
        int y = Sculpting.ground(level, x, z);
        if (y == Sculpt.NONE) return y;
        for (BlockPos at = new BlockPos(x, y, z); ; at = at.below()) {
            BlockState s = level.getBlockState(at);
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && s.blocksMotion() && !TownStreetLayer.ours(s)) return at.getY();
            if (y - at.getY() > TownStreetLayer.RANGE || at.getY() <= level.getMinBuildHeight()) return y;
        }
    }

    private enum Dug {
        /** It is as it should be, a block nearer to it, or somebody stands there. */
        DONE, MOVED, OCCUPIED,
        /** It stays as it is: a player's, someone else's, or a cliff. */
        NEVER
    }

    /** One town's ground, for one pass over it. Columns are offsets from the Hall. */
    private static final class Site {
        final MinecraftServer server;
        final ServerLevel level;
        final Town town;
        final BlockPos hall;
        final TownGround ground;
        final int edge;
        final Claimant land;
        final BlockPos totem;
        private final Set<CityPlan.Plot> taken = new HashSet<>();
        /** Columns a player built up with something that looks like ground. */
        private final Set<Long> built;
        private final boolean hallStands;
        private List<CityKit> looks;
        private Map<Long, String> crops;

        Site(MinecraftServer server, ServerLevel level, Town town, Plan plan, int edge) {
            this.server = server;
            this.level = level;
            this.town = town;
            hall = Towns.hallOf(town);
            ground = plan.ground().orElseThrow();
            this.edge = edge;
            land = new Claimant(Claimant.SETTLEMENT, town.id());
            totem = TribeSavedData.get(server).get(town.id()).filter(t -> t.totem().dim().equals(town.hall().dim()))
                    .map(t -> new BlockPos(t.totem().x(), t.totem().y(), t.totem().z())).orElse(null);
            for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id())) taken.addAll(b.plots());
            built = PlacedGround.columns(server, level, town.id(), hall);
            hallStands = TownDressLayer.hallBegun(server, level, town);
        }

        Sculpting.Crew crew(int dx, int dz, int reach) {
            return Sculpting.Crew.ofTown(level, town.id(), hall.getX() + dx, hall.getZ() + dz, reach);
        }

        /** The y a column's top block should have. */
        int target(int dx, int dz, int now) {
            int base = hall.getY() - 1, y = base + ground.eased(dx, dz, now - base, edge);
            return totem == null ? y : TownGround.byTotem(y, totem.getY() - 1, TownGround.out(hall.getX() + dx - totem.getX(), hall.getZ() + dz - totem.getZ()));
        }

        /** Whether a column is kept for something that stands: a building of the town's, its Hall, or what a player built. */
        private boolean kept(int dx, int dz) {
            return built.contains(TownWall.key(dx, dz)) || towns(dx, dz);
        }

        private boolean towns(int dx, int dz) {
            return hallStands && TownDress.onHall(dx, dz) || CityPlan.plotAt(dx, dz, CityPlan.MAX_RINGS).filter(taken::contains).isPresent();
        }

        /** The y of a column's top block of ground: under the lamp or tree the citizens set there, too. */
        private int top(int dx, int dz) {
            int y = land(level, hall.getX() + dx, hall.getZ() + dz);
            if (y == Sculpt.NONE) return y;
            return TownDressLayer.under(server, level, town, dx, dz, y);
        }

        /** Whether anything is left to do at a column, as far as can be told from its height. */
        boolean wants(int dx, int dz) {
            int x = hall.getX() + dx, z = hall.getZ() + dz, now = top(dx, dz);
            if (now == Sculpt.NONE) return false;
            int to = target(dx, dz, now);
            return now != to && Math.abs(now - to) <= TownGround.DEEPEST && !kept(dx, dz) && TownDressLayer.ours(server, level, new BlockPos(x, now, z), land);
        }

        /** Moves one block of a column toward where it should be. */
        Dug dig(Sculpting.Crew crew, int dx, int dz) {
            int x = hall.getX() + dx, z = hall.getZ() + dz, now = top(dx, dz);
            if (now == Sculpt.NONE) return Dug.NEVER;
            int to = target(dx, dz, now);
            if (now == to) return Dug.DONE;
            if (!wants(dx, dz) || !takeUp(dx, dz, now)) return Dug.NEVER;
            return crew.shape(x, z, now + Integer.signum(to - now)).map(no -> no == Sculpt.Refusal.OCCUPIED ? Dug.OCCUPIED : Dug.NEVER).orElse(Dug.MOVED);
        }

        /** Takes up what the citizens laid on a column, and the tree on it. False where something else than bare ground is left. */
        private boolean takeUp(int dx, int dz, int now) {
            BlockPos top = new BlockPos(hall.getX() + dx, now, hall.getZ() + dz);
            TownDressLayer.takeUp(server, level, town, dx, dz, now);
            BlockState over = level.getBlockState(top.above()), at = level.getBlockState(top);
            if (TownStreetLayer.ours(over)) level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            else if (over.is(BlockTags.LOGS) && !TownClearing.fellAt(level, town, top.above())) return false;
            else if (crop(dx, dz, over)) level.setBlock(top.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            if (laid(dx, dz, at)) level.setBlock(top, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }

        /** Whether what stands on a column was sown by the citizens. */
        private boolean crop(int dx, int dz, BlockState s) {
            if (crops == null) {
                crops = new HashMap<>();
                for (var c : TownGardens.cells(Towns.size(server, town).rings, taken)) if (!c.water()) crops.put(TownWall.key(c.x(), c.z()), "minecraft:" + c.crop());
            }
            return TownWallLayer.id(s).equals(crops.get(TownWall.key(dx, dz)));
        }

        /** Whether the citizens laid a column's top block: a street, the square, a kerb, a field, or a path worn by feet. */
        private boolean laid(int dx, int dz, BlockState s) {
            if (s.getBlock() instanceof CampBlocks.Trodden) return true;
            String id = TownWallLayer.id(s);
            if (looks == null) looks = TownDressLayer.looks(level, town, hall).stream().map(TownWall::kit).toList();
            return switch (CityPlan.partAt(dx, dz, CitySize.CITY.rings)) {
                case PLAZA -> looks.stream().anyMatch(k -> id.equals(TownWall.id(k.townSquare(dx, dz))));
                case AVENUE, STREET -> TownStreets.tierOf(id) >= 0;
                case VERGE -> looks.stream().anyMatch(k -> id.equals(TownWall.id(k.townKerb())));
                case PLOT -> s.is(Blocks.FARMLAND) && (crops == null || crops.containsKey(TownWall.key(dx, dz)));
                default -> false;
            };
        }

        /** Holds the rise between a column and its neighbours up to {@code out} with stone, where it is two or more. */
        void face(int dx, int dz, int out) {
            int here = land(level, hall.getX() + dx, hall.getZ() + dz);
            if (here == Sculpt.NONE || kept(dx, dz)) return;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = dx + d[0], nz = dz + d[1];
                if (TownGround.out(nx, nz) > out) continue;
                int there = land(level, hall.getX() + nx, hall.getZ() + nz);
                if (there == Sculpt.NONE || Math.abs(there - here) < 2 || Math.abs(there - here) > TownGround.DEEPEST) continue;
                BlockPos high = hall.offset(there > here ? nx : dx, 0, there > here ? nz : dz);
                if (kept(nx, nz) || !TownDressLayer.ours(server, level, high, land)) continue;
                BlockState top = level.getBlockState(high.atY(Math.max(here, there)));
                if (!TownStreets.natural(TownWallLayer.id(top)) && !laid(there > here ? nx : dx, there > here ? nz : dz, top)) continue; // something built, on whatever it stands
                for (int y = Math.min(here, there) + 1; y < Math.max(here, there); y++) {
                    BlockPos at = high.atY(y);
                    if (TownStreets.natural(TownWallLayer.id(level.getBlockState(at)))) level.setBlock(at, TownWallLayer.block(FACE), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    // ---- the work ------------------------------------------------------------------------------------------------------

    /** Memory of a town's work: what is left of this round, who is at it, and what won't change. */
    private static final class Work {
        List<Integer> hall = List.of();
        /** Columns of the round under way that are still to do, and those somebody stands on, with the looks taken. */
        final List<int[]> left = new ArrayList<>();
        final Map<Long, Integer> waits = new HashMap<>();
        final Set<Long> never = new HashSet<>();
        /** Columns passed over because somebody stood there. */
        final List<int[]> late = new ArrayList<>();
        final Set<UUID> stays = new HashSet<>();
        /** Whether what players built before was looked for. */
        boolean looked;
        /** Where each citizen digs, and when it last said so. */
        final Map<UUID, Hand> hands = new HashMap<>();
        /** When somebody last dug, or the work was first looked at: -1 before. */
        long lastHand = -1, movingSince = -1;
    }

    /** @param dx the middle of what it digs, as offsets from the Hall */
    private record Hand(int dx, int dz, long at) {}

    private static final ServerScoped<Map<UUID, Work>> WORK = ServerScoped.of(HashMap::new); // memory-only: worked out again from the ground

    private static Work work(Town t) {
        Work w = WORK.get().computeIfAbsent(t.id(), k -> new Work());
        if (!w.hall.equals(at(t))) {
            w = new Work();
            w.hall = at(t);
            WORK.get().put(t.id(), w);
        }
        return w;
    }

    private static void lay(MinecraftServer server) {
        if (!on()) return;
        Collection<Town> towns = List.copyOf(TownSavedData.get(server).all());
        for (Town t : towns) {
            Work w = work(t);
            ServerLevel level = Towns.levelOf(server, t);
            if (level != null && w.lastHand < 0) w.lastHand = level.getGameTime();
            boolean alone = level != null && level.getGameTime() - w.lastHand > ALONE_AFTER && !WorldClock.isNight(server);
            pass(server, t, alone ? ALONE_PER_PASS : 0, false);
        }
        Data data = Data.get(server);
        for (UUID id : data.get().towns().keySet()) if (towns.stream().noneMatch(t -> t.id().equals(id))) {
            data.update(m -> m.without(id));
            WORK.get().remove(id);
            break;
        }
        for (UUID id : data.get().placed().keySet()) if (towns.stream().noneMatch(t -> t.id().equals(id)) && TribeSavedData.get(server).get(id).isEmpty()) {
            data.update(m -> m.withPlaced(id, Set.of()));
            break;
        }
    }

    /** Looks at the round under way, goes on to the next when it is done, and moves up to {@code budget} blocks. Returns whether anything is left. */
    private static boolean pass(MinecraftServer server, Town t, int budget, boolean now) {
        Optional<Plan> said = plan(server, t).filter(Plan::yes);
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos hall = Towns.hallOf(t);
        if (said.isEmpty() || level == null || Towns.sizeState(server, t).citizens() == 0) return false;
        int edge = edge(server, t);
        Work w = work(t);
        Plan p = said.get().upTo(edge);
        int end = end(server, t, p);
        if (p.done() >= end && w.late.isEmpty()) return false;
        if (!TownWallLayer.loaded(level, hall, p.gates().isEmpty() ? MEASURED : Math.min(end, p.done() + 1))) return false;
        if (p.gates().isEmpty()) {
            // Before the first shovel: what the land is like, and what of it was built.
            p = new Plan(p.hall(), true, measure(level, hall), p.done(), p.edge());
            put(server, t, p);
        }
        if (p.done() < 0 && !w.looked) {
            w.looked = true;
            Site before = new Site(server, level, t, p, edge);
            PlacedGround.look(server, level, t.id(), hall, MEASURED, TownGround.DEEPEST, before::towns);
        }
        Site site = new Site(server, level, t, p, edge);
        w.late.removeIf(c -> !site.wants(c[0], c[1]));
        w.left.clear();
        int out = p.done() + 1;
        for (; out <= end && TownWallLayer.loaded(level, hall, out); out++) {
            if (moves(server, level, t, w, out, now)) {
                w.never.clear(); // what stood there is on its way
                break;
            }
            for (int[] c : TownGround.round(out)) {
                long k = TownWall.key(c[0], c[1]);
                if (!site.wants(c[0], c[1]) || w.never.contains(k)) continue;
                if (w.waits.getOrDefault(k, 0) >= PATIENCE) w.late.add(c);
                else w.left.add(c);
            }
            if (!w.left.isEmpty()) {
                // Room for everybody to dig: some of the next rounds too.
                for (int next = out + 1; next <= edge && w.left.size() < AT_ONCE; next++)
                    for (int[] c : TownGround.round(next)) if (site.wants(c[0], c[1]) && !w.never.contains(TownWall.key(c[0], c[1]))) w.left.add(c);
                break;
            }
            w.waits.clear();
            for (int[] c : TownGround.round(out)) site.face(c[0], c[1], out);
            if (out == edge) tell(server, t, "civ.town_ground.done");
        }
        if (out - 1 > p.done() || p.edge() != said.get().edge()) put(server, t, p.done(out - 1));
        if (now) {
            Sculpting.Crew crew = site.crew(0, 0, end);
            for (int[] c : w.left) {
                Dug got = Dug.MOVED;
                for (int i = 0; i <= TownGround.DEEPEST && got == Dug.MOVED; i++) got = site.dig(crew, c[0], c[1]);
                if (got != Dug.DONE) w.never.add(TownWall.key(c[0], c[1]));
            }
            w.late.clear();
        } else if (budget > 0) {
            List<int[]> all = new ArrayList<>(w.left);
            all.addAll(w.late);
            if (!all.isEmpty()) dig(site, w, all, 0, 0, end, budget);
        }
        return out <= end;
    }

    private static List<Integer> measure(ServerLevel level, BlockPos hall) {
        List<Integer> out = new ArrayList<>();
        for (int[] d : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
            List<Integer> at = new ArrayList<>();
            for (int a = -TownGround.GATE_HALF; a <= TownGround.GATE_HALF; a++) for (int b = -TownGround.GATE_HALF; b <= TownGround.GATE_HALF; b++) {
                int x = hall.getX() + d[0] * TownGround.GATE + a, z = hall.getZ() + d[1] * TownGround.GATE + b, y = land(level, x, z);
                if (y != Sculpt.NONE) at.add(Math.max(y, shore(level, x, z)) - hall.getY() + 1);
            }
            out.add(TownGround.gate(at.stream().mapToInt(Integer::intValue).toArray()));
        }
        return List.copyOf(out);
    }

    /** The y of the water standing on a column, or far down on dry land. */
    private static int shore(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        return level.getFluidState(new BlockPos(x, y, z)).isEmpty() ? Integer.MIN_VALUE : y;
    }

    /** Moves up to {@code budget} blocks of the columns given, near ones first. Returns how many. */
    private static int dig(Site site, Work w, List<int[]> columns, int dx, int dz, int reach, int budget) {
        Sculpting.Crew crew = site.crew(dx, dz, reach);
        int[] i = {0}, last = {-1};
        int moved = crew.run(() -> i[0] < columns.size() && i[0] < budget, () -> {
            int[] c = columns.get(i[0]++);
            long k = TownWall.key(c[0], c[1]);
            switch (site.dig(crew, c[0], c[1])) {
                case MOVED -> {
                    last[0] = i[0] - 1;
                    return 1;
                }
                case OCCUPIED -> w.waits.merge(k, 1, Integer::sum);
                case NEVER -> w.never.add(k);
                case DONE -> {}
            }
            return 0;
        });
        if (last[0] >= 0) {
            int[] c = columns.get(last[0]);
            BlockPos at = site.hall.offset(c[0], 0, c[1]);
            at = at.atY(land(site.level, at.getX(), at.getZ()));
            site.level.playSound(null, at, site.level.getBlockState(at).getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.8f);
        }
        return moved;
    }

    /** Every half second each citizen at work moves a few blocks round where it stands. */
    private static void strokes(MinecraftServer server) {
        if (!on()) return;
        for (Map.Entry<UUID, Work> e : List.copyOf(WORK.get().entrySet())) {
            Work w = e.getValue();
            if (w.hands.isEmpty()) continue;
            Optional<Town> t = TownSavedData.get(server).get(e.getKey());
            Optional<Plan> p = t.flatMap(x -> live(server, x));
            if (p.isEmpty()) continue;
            ServerLevel level = Towns.levelOf(server, t.get());
            long now = level.getGameTime();
            w.hands.values().removeIf(h -> now - h.at() > 2 * STROKE);
            if (w.hands.isEmpty()) continue;
            w.lastHand = now;
            Site site = new Site(server, level, t.get(), p.get(), edge(server, t.get()));
            for (Hand h : List.copyOf(w.hands.values())) {
                List<int[]> near = new ArrayList<>();
                for (List<int[]> of : List.of(w.left, w.late)) for (int[] c : of)
                    if (TownGround.out(c[0] - h.dx(), c[1] - h.dz()) <= ARM && site.wants(c[0], c[1]) && !w.never.contains(TownWall.key(c[0], c[1]))) near.add(c);
                if (near.isEmpty()) {
                    if (w.left.stream().noneMatch(c -> site.wants(c[0], c[1]))) pass(server, t.get(), 0, false);
                    continue;
                }
                java.util.Collections.shuffle(near, new java.util.Random(now + h.dx() * 31L + h.dz()));
                dig(site, w, near, h.dx(), h.dz(), ARM + 1, BLOCKS_PER_STROKE);
            }
        }
    }

    // ---- what citizens are seen at -------------------------------------------------------------------------------------

    /** Something to do in a town: where, as what, and whether the ground there waits for the shovel. */
    public record Job(BlockPos at, Activity as, boolean digs) {}

    /** Where the citizens last laid something that rises or is paved by itself, for a helper to stand by. */
    private record Shown(BlockPos at, Activity as, long when) {}

    private static final ServerScoped<Map<UUID, Shown>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: where work was last seen
    private static final int SHOWN_FOR = 160;

    static void show(ServerLevel level, UUID town, BlockPos at, Activity as) {
        SHOWN.get().put(town, new Shown(at.immutable(), as, level.getGameTime()));
    }

    /** Something near for a citizen to do, the middle of the town first and away from where others dig; empty with none, or with hands enough. */
    public static Optional<Job> job(MinecraftServer server, UUID town, UUID who, BlockPos from) {
        Optional<Town> t = TownSavedData.get(server).get(town);
        if (t.isEmpty() || !on()) return Optional.empty();
        ServerLevel level = Towns.levelOf(server, t.get());
        if (level == null) return Optional.empty();
        Work w = work(t.get());
        BlockPos hall = Towns.hallOf(t.get());
        int[] best = null;
        double near = Double.MAX_VALUE;
        for (int[] c : w.left) { // where somebody stands and stays, the rest goes on without it
            // A citizen can't fill the hollow it stands in itself: it goes on to the next, and somebody comes back once this round is done.
            if (w.waits.getOrDefault(TownWall.key(c[0], c[1]), 0) >= PATIENCE) continue;
            if (w.never.contains(TownWall.key(c[0], c[1])) || w.hands.entrySet().stream().anyMatch(h -> !h.getKey().equals(who)
                    && TownGround.out(c[0] - h.getValue().dx(), c[1] - h.getValue().dz()) <= ARM)) continue;
            // Near, and the middle of the town before what is further out.
            double d = Math.hypot(hall.getX() + c[0] - from.getX(), hall.getZ() + c[1] - from.getZ()) + 3 * TownGround.out(c[0], c[1]);
            if (d < near) {
                near = d;
                best = c;
            }
        }
        if (best != null) {
            BlockPos at = hall.offset(best[0], 0, best[1]);
            return Optional.of(new Job(at.atY(land(level, at.getX(), at.getZ()) + 1), Activity.PAVE, true));
        }
        Shown s = SHOWN.get().get(town);
        return s == null || level.getGameTime() - s.when() > SHOWN_FOR ? Optional.empty() : Optional.of(new Job(s.at(), s.as(), false));
    }

    /** A citizen stands by {@code at} with its shovel: the ground round it is dug while it keeps saying so. */
    public static void digs(MinecraftServer server, UUID town, UUID who, BlockPos at) {
        TownSavedData.get(server).get(town).ifPresent(t -> {
            Work w = work(t);
            long now = Towns.levelOf(server, t).getGameTime();
            w.hands.put(who, new Hand(at.getX() - t.hall().x(), at.getZ() - t.hall().z(), now));
        });
    }

    // ---- buildings and huts at another height ----------------------------------------------------------------------------

    /** Moves the first building or hut in this round that stands too high, too low or in the way. True while the round waits for one. */
    private static boolean moves(MinecraftServer server, ServerLevel level, Town t, Work w, int out, boolean now) {
        if (out > edge(server, t)) return false;
        boolean busy = !now && !WorkData.get(server).board().open(Owner.settlement(t.id())).isEmpty();
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) {
            if (!b.done() || b.refitting() || b.kind() == TownBuilding.SPIRE || w.stays.contains(b.order())) continue;
            int near = b.plots().stream().mapToInt(p -> nearest(p.minX(), p.minZ(), CityPlan.PLOT)).min().orElse(0);
            Optional<WorkOrder> o = WorkData.get(server).board().get(b.order());
            if (near > out || o.isEmpty()) continue;
            CityPlan.Plot p = b.plots().get(0);
            int y = t.hall().y() + plan(server, t).flatMap(Plan::ground).orElseThrow().at(p.minX() + CityPlan.PLOT / 2, p.minZ() + CityPlan.PLOT / 2);
            if (o.get().y() == y) continue;
            if (busy) return waits(w, level, b.order());
            w.movingSince = -1;
            if (hasBuilder(server, t) && TownChanges.relevel(server, level, t, b, y)) {
                tell(server, t, "civ.town_ground.moving", b.kind().displayName);
                return true;
            }
            w.stays.add(b.order());
        }
        Optional<UUID> hut = HallGround.campHut(server, level, t, out, w.stays);
        if (hut.isEmpty()) return false;
        if (busy || hutGoesUp(server, t)) return waits(w, level, hut.get());
        w.movingSince = -1;
        if (HallGround.toCamp(server, level, t, hut.get())) return true;
        w.stays.add(hut.get());
        return false;
    }

    /** Whether a hut is under way, or was finished so lately that the tribe hasn't counted it yet. */
    private static boolean hutGoesUp(MinecraftServer server, Town t) {
        return TribeSavedData.get(server).get(t.id()).filter(x -> HutRules.building(TribeRoles.work(server, x).huts()).isPresent()).isPresent();
    }

    /** Whether to go on waiting for the builders before the next is moved; after long enough that one stays. */
    private static boolean waits(Work w, ServerLevel level, UUID order) {
        if (w.movingSince < 0) w.movingSince = level.getGameTime();
        if (level.getGameTime() - w.movingSince < MOVE_WAIT) return true;
        w.movingSince = -1;
        w.stays.add(order);
        return false;
    }

    private static boolean hasBuilder(MinecraftServer server, Town t) {
        return TribeSavedData.get(server).get(t.id()).filter(x -> x.members().stream().anyMatch(m -> Roles.BUILDER.equals(m.role()))).isPresent();
    }

    /** How far out the nearest column of a square lies. */
    static int nearest(int x0, int z0, int size) {
        int x = Math.max(0, Math.max(x0, -(x0 + size - 1))), z = Math.max(0, Math.max(z0, -(z0 + size - 1)));
        return Math.max(x, z);
    }

    private static void tell(MinecraftServer server, Town t, String key, Object... more) {
        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
        if (leader == null) return;
        Object[] args = new Object[more.length + 1];
        args[0] = t.name();
        System.arraycopy(more, 0, args, 1, more.length);
        Notify.event(leader, "town", key, args);
    }

    /** Levels all of a town now, with what has to move raised again at once: for the Test menu's towns, and tests. */
    public static void finish(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        for (int i = 0; i < 400 && pass(server, t, 0, true); i++) {
            for (WorkOrder o : List.copyOf(WorkData.get(server).board().open(Owner.settlement(t.id())))) Building.finishNow(level, o);
            // The tribe counts a hut it finds finished a little later; nothing waits for that here.
            TribeSavedData.get(server).get(t.id()).ifPresent(x -> TribeRoles.work(server, x).huts().stream().filter(h -> !h.done()
                    && WorkData.get(server).board().get(h.order()).filter(o -> !o.status().open()).isPresent()).findFirst().ifPresent(h -> TribeHuts.finish(server, x, h)));
        }
    }

    // ---- tests ---------------------------------------------------------------------------------------------------------

    /** Has a town levelled as one founded here would be, or asked about it as an old one. */
    public static void forTestsStart(MinecraftServer server, Town t, boolean levels) {
        Data.get(server).update(m -> m.without(t.id()).withPlaced(t.id(), Set.of()));
        if (levels) begin(server, t);
    }

    /** The y a column's top block should have. */
    public static int forTestsTarget(MinecraftServer server, Town t, int dx, int dz) {
        ServerLevel level = Towns.levelOf(server, t);
        return new Site(server, level, t, plan(server, t).orElseThrow(), edge(server, t)).target(dx, dz, land(level, t.hall().x() + dx, t.hall().z() + dz));
    }

    public static int forTestsLand(ServerLevel level, int x, int z) {
        return land(level, x, z);
    }

    /** Whether a block breaks to nothing, as stone the citizens laid. */
    public static boolean forTestsHolds(ServerLevel level, Town t, BlockPos at) {
        return holds(level.getServer(), level, t, at, TownWallLayer.id(level.getBlockState(at)));
    }

    public static int forTestsDone(MinecraftServer server, Town t) {
        return plan(server, t).map(Plan::done).orElse(-1);
    }

    public static void forTestsAnswer(ServerPlayer p, Town t, boolean yes) {
        answer(p, t, yes);
    }
}
