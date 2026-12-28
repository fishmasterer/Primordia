package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.PlanTidy;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.LandShapes;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Builds a city on a plan (docs/big-cities.md, "Building one"): a strip of a row at a time, and every strip done is saved, so a
 * restart goes on where it was. Growing changes only the blocks that differ between the two sizes, and leaves alone what
 * somebody else has built.
 */
public final class BigCityWorld {
    private BigCityWorld() {}

    /** What is drawn for a city: how it will look at a size, and as it stands now. Too slow for the server's own thread. */
    private record Drawn(CityGround ground, CitySize size, CityBuilder.Plan now, Optional<CityBuilder.Plan> before, Optional<String> from, @javax.annotation.Nullable LowGround.Cavern cavern) {}

    private static final ServerScoped<Map<UUID, CompletableFuture<Drawn>>> DRAWN = ServerScoped.of(HashMap::new); // memory-only: drawn again after a restart, the same

    /**
     * How far a city is with growing to its next size, saved.
     *
     * @param to   the size it is on its way to, whatever it has grown to since; empty while it is on its way to none
     * @param part how many strips of its present row are done
     * @param due  the day it begins; its holder is told the day before
     * @param read whether the new ground has been looked over
     * @param kept chunks of it that somebody has built on, which it goes round
     * @param from the palette it is being rebuilt out of, when it takes a new colour or look and doesn't grow
     */
    public record Work(Optional<CitySize> to, int part, long due, boolean read, Set<Long> kept, Optional<String> from) {
        static final Work NONE = new Work(Optional.empty(), 0, -1, false, Set.of(), Optional.empty());

        Work from(Optional<String> palette) { return new Work(to, 0, due, read, kept, palette); }

        Work part(int p) { return new Work(to, p, due, read, kept, from); }

        Work to(CitySize size) { return new Work(Optional.of(size), 0, due, read, kept, from); }

        Work due(long day) { return new Work(to, part, day, read, kept, from); }

        Work read(Set<Long> built) { return new Work(to, part, due, true, Set.copyOf(built), from); }
    }

    /** Days after a defeat before a city grows, and the most a tower rises over the ground of its city. */
    private static final int AFTER_DEFEAT = 2, HIGH = 40;

    // ---- its plan -----------------------------------------------------------------------------------------------------

    private static Optional<Drawn> drawn(ServerLevel level, RivalCity c, CitySize size, Optional<CitySize> before, Optional<String> from) {
        CompletableFuture<Drawn> f = DRAWN.get().get(c.id());
        if (f != null && f.isDone() && (f.isCompletedExceptionally() || f.join().size() != size || !f.join().from().equals(from) || !f.join().ground().equals(c.ground()))) f = null;
        if (f == null) {
            CityKit kit = RivalCityWorld.kit(level, c), was = from.map(TownForms::kit).orElse(kit);
            CityGround ground = c.ground();
            int seed = (int) c.id().getLeastSignificantBits();
            int top = LowCityWorld.top(level, c);
            int as = RivalCityData.get(level.getServer()).shown(c.id())[2];
            f = CompletableFuture.supplyAsync(() -> {
                CityBuilder.Plan now = BigCityBuilder.build(ground, kit, seed, size);
                Optional<CityBuilder.Plan> then = before.map(s -> BigCityBuilder.build(ground, was, seed, s, as));
                LowGround.Cavern cavern = c.dwelling() == dev.primordia.core.dwell.Dwelling.UNDERGROUND ? LowGround.cavern(now, ground, size) : null;
                if (LowCityWorld.low(c)) {
                    LowCityWorld.ways(c, top, now);
                    then.ifPresent(p -> LowCityWorld.ways(c, top, p));
                }
                now.forEach(0, 0, (x, y, z, b) -> {}); // sorts its rows
                return new Drawn(ground, size, now, then, from, cavern);
            }, Util.backgroundExecutor());
            DRAWN.get().put(c.id(), f);
        }
        return f.isDone() ? Optional.of(f.join()) : Optional.empty();
    }

    /** Lets it begin today. */
    public static void forTestsDue(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        Work w = data.work(city);
        if (w.to().isEmpty() && w.due() > WorldClock.day(server)) data.setWork(city, w.due(WorldClock.day(server)));
    }

    /** For a city that is to stand at once: it begins today, and its plan is waited for and not come back to later. */
    static void hurry(MinecraftServer server, UUID city) {
        forTestsDue(server, city);
        CompletableFuture<Drawn> plan = DRAWN.get().get(city);
        if (plan != null) plan.join();
    }

    /** One strip, whatever else there is to do. */
    public static void forTestsStrip(ServerLevel level, RivalCity c) {
        grow(level, c);
    }

    /** Forgets what is only in memory, as a restart does. */
    public static void forTestsRestart(MinecraftServer server, UUID city) {
        forget(server, city);
    }

    static void forget(MinecraftServer server, UUID city) {
        READING.get().remove(city);
        DRAWN.get().remove(city);
    }

    // ---- the open edge ------------------------------------------------------------------------------------------------

    /** How far past the open edge the land is looked at, and the most a quay's city may lie above its water. */
    private static final int LOOK = 14, OVER_WATER = 12;
    /** Towers stand out from the wall by no more than this. */
    private static final int TOWERS = 6;
    /** A quay lies this far over the water. */
    private static final int QUAY = 2;
    /** A drop's land lies at least this far under the city's. */
    private static final int FALL = 5;

    /** What the open edge turned out to be, and the level the city is laid at. */
    record Edge(boolean open, int y) {}

    /** Where the land past a plan's quay or drop is looked at, as offsets; nowhere if it has neither. */
    static List<int[]> edgeLooks(CityGround on) {
        List<int[]> out = new ArrayList<>();
        if (on.shape().isEmpty() || on.shape().get().open() == CityShape.Edge.WALL) return out;
        CityShape.Rect b = on.bounds(CitySize.CITY);
        for (int dx = b.x0() - LOOK; dx <= b.x1() + LOOK; dx += 3)
            for (int dz = b.z0() - LOOK; dz <= b.z1() + LOOK; dz += 3) {
                double far = on.beyond(dx, dz, CitySize.CITY);
                if (far >= 3 && far <= LOOK && open(on, dx, dz)) out.add(new int[] {dx, dz});
            }
        return out;
    }

    /**
     * What a plan's quay or drop is, before the first block is laid: half of it must be water
     * near the city's level, or land well under it. Else the wall goes all the way round, for good.
     *
     * @param seen the land at its {@link #edgeLooks}
     * @param land the level of its land
     * @param deck how far over that it is laid: a quay stands as far over its water in the marsh as anywhere
     */
    static Edge edge(RivalCity c, List<RivalCityLayout.Sample> seen, int land, int deck) {
        int y = land + deck;
        CityShape s = c.ground().shape().orElseThrow();
        if (s.open() == CityShape.Edge.WALL) return new Edge(true, y);
        int all = seen.size(), found = 0;
        List<Integer> water = new ArrayList<>();
        for (RivalCityLayout.Sample at : seen)
            if (s.open() == CityShape.Edge.QUAY) {
                if (!at.wet()) continue;
                found++;
                water.add(at.y());
            } else if (at.y() <= land - FALL) found++;
        if (all == 0 || found * 2 < all) return new Edge(false, y);
        if (s.open() != CityShape.Edge.QUAY) return new Edge(true, y);
        water.sort(Integer::compare);
        int surface = water.get(water.size() / 2);
        return land - surface > OVER_WATER || land < surface ? new Edge(false, y) : new Edge(true, Math.min(y, surface + QUAY));
    }

    /** Whether a spot lies out from the side of its plan that has the quay or the drop. */
    private static boolean open(CityGround on, int dx, int dz) {
        int[] p = CityGround.turned(dx, dz, 4 - on.turn());
        CityShape s = on.shape().orElseThrow();
        return s.open() != CityShape.Edge.WALL && s.edgeTowards(p[0], p[1]) == s.open(); // one with a wall all round has no open side
    }

    // ---- building -----------------------------------------------------------------------------------------------------

    /** Whether a city that stands may start on its next size now; one that is on it finishes it. */
    private static boolean mayStart(MinecraftServer server, RivalCity c, CitySize size) {
        RivalCityData data = RivalCityData.get(server);
        long day = WorldClock.day(server);
        if (c.lastDefeatDay() >= 0 && day - c.lastDefeatDay() < AFTER_DEFEAT || fought(server, c)) return false;
        Work w = data.work(c.id());
        if (w.due() < 0) {
            data.setWork(c.id(), w.due(day + 1));
            RivalCities.tellHolder(server, c, "civ.rival_cities.grows_tomorrow", c.name(), size.displayName.toLowerCase(java.util.Locale.ROOT));
            return false;
        }
        return day >= w.due();
    }

    /** Whether anybody fights over a city: a siege of a town's or of a lord's. */
    private static boolean fought(MinecraftServer server, RivalCity c) {
        return dev.primordia.neoforge.civ.war.Sieges.shut(server, c.id());
    }

    /** Whether a city on a plan is being built or added to: it isn't besieged until that is done. */
    public static boolean building(MinecraftServer server, RivalCity c) {
        if (!c.ground().planned() || !c.placed()) return false;
        int[] s = RivalCityData.get(server).shown(c.id());
        Work w = RivalCityData.get(server).work(c.id());
        return s[1] <= 0 || w.to().isPresent() || w.from().filter(p -> TownForms.look(p) != CityLooks.look(server, c, CityDress.WALL)).isPresent();
    }

    /** The next strip of a city on its way to its size. */
    static void grow(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        int[] s = data.shown(c.id());
        CitySize size = c.size();
        Optional<CitySize> stands = RivalCityWorld.builtSize(s);
        Work w = data.work(c.id());
        if (w.from().isPresent()) {
            if (stands.isPresent() && !fought(server, c)) restyle(level, c, stands.get(), w);
            return;
        }
        if (w.to().isEmpty() && stands.isPresent() && old(s)) {
            mend(level, c);
            return;
        }
        if (stands.filter(b -> b.atLeast(size)).isPresent()) return;
        if (w.to().isEmpty()) {
            if (stands.isPresent() && !mayStart(server, c, size)) return;
            data.setWork(c.id(), w = data.work(c.id()).to(size));
        }
        CitySize next = w.to().get();
        Optional<Drawn> drawn = drawn(level, c, next, stands, Optional.empty());
        if (drawn.isEmpty()) return;
        if (stands.isPresent() && !w.read()) {
            Optional<Set<Long>> built = builtOn(level, c, stands.get(), next);
            if (built.isEmpty()) return;
            data.setWork(c.id(), w = w.read(built.get()));
        }
        CityBuilder.Plan plan = drawn.get().now();
        Set<Long> kept = w.kept();
        CityShape.Rect b = c.ground().bounds(next);
        int bank = RivalCityLayout.WIDE_BANK, pad = BigCityBuilder.JETTY;
        int west = b.x0() - pad, rows = b.x1() + pad - west + 1, all = rows + b.x1() - b.x0() + 1 + 2 * bank;
        boolean laying = s[0] < rows;
        int dx = laying ? west + s[0] : b.x0() - bank + s[0] - rows;
        int north = b.z0() - (laying ? pad : bank), south = b.z1() + (laying ? pad : bank), parts = (south - north) / RivalCityWorld.PART + 1;
        int z0 = north + w.part() * RivalCityWorld.PART, z1 = Math.min(south, z0 + RivalCityWorld.PART - 1);
        if (s[0] % 16 == 0 && w.part() == 0) RivalCityWorld.ask(level, c.x() + dx + 1, c.x() + dx + 2 * 16, c.z() + north, c.z() + south); // what comes next, ahead of time
        if (!RivalCityWorld.ask(level, c.x() + dx, c.x() + dx, c.z() + z0, c.z() + z1)) return;
        if (s[0] == 0 && w.part() == 0) RivalCityWorld.claimRest(level, c);
        if (laying) {
            if (!stamp(level, c, drawn.get(), stands, next, w.kept(), dx, z0, z1)) return;
        } else {
            boolean deck = CityLooks.onDeck(server, c.id());
            slope(level, c, drawn.get().cavern(), plan, next, w.kept(), dx, z0, z1, bank, deck ? c.y() - LandShapes.DECK : c.y());
            if (deck) Marsh.strip(level, RivalCityWorld.ground(level, c), c.ground(), next, (x, z) -> !kept.contains(net.minecraft.world.level.ChunkPos.asLong(c.x() + x >> 4, c.z() + z >> 4)) && !openSide(c, next, x, z), dx, z0, z1);
        }
        if (w.part() + 1 < parts) {
            data.setWork(c.id(), w.part(w.part() + 1));
            return;
        }
        data.setWork(c.id(), w.part(0));
        if (laying && dx == 0 && stands.isEmpty()) RivalCityWorld.placeHall(level, c.x(), c.y(), c.z());
        if (s[0] + 1 < all) {
            data.setShown(c.id(), s[0] + 1, s[1]);
            return;
        }
        data.setShown(c.id(), 0, next.ordinal() + 1, RivalCityLayout.BIG_PLAN_VERSION);
        data.setWork(c.id(), Work.NONE);
        DRAWN.get().remove(c.id());
    }

    /** Whether what stands was built on a plan with a fault since put right. */
    static boolean old(int[] shown) {
        return shown[2] < RivalCityLayout.BIG_PLAN_VERSION;
    }

    /** One built on an older plan is gone over once: its old town at one go, then the rest as if it took the look it has. */
    private static void mend(ServerLevel level, RivalCity c) {
        if (!CityLooks.mend(level, c, false)) return;
        restyle(level.getServer(), c.id(), palette(level, c));
    }

    private static String palette(ServerLevel level, RivalCity c) {
        return CityLooks.pieces(level, c).get(CityDress.WALL);
    }

    /** Whether a city on a plan is busy with its size or its look: neither changes until that is done. */
    static boolean busy(MinecraftServer server, UUID city) {
        Work w = RivalCityData.get(server).work(city);
        return w.to().isPresent() || w.from().isPresent();
    }

    /** All of a city but its old town goes from one palette to the one it has now, a strip at a time. */
    static void restyle(MinecraftServer server, UUID city, String from) {
        RivalCityData data = RivalCityData.get(server);
        data.setWork(city, data.work(city).from(Optional.of(from)));
    }

    private static void restyle(ServerLevel level, RivalCity c, CitySize size, Work w) {
        RivalCityData data = RivalCityData.get(level.getServer());
        Optional<Drawn> drawn = drawn(level, c, size, Optional.of(size), w.from());
        if (drawn.isEmpty()) return;
        int[] s = data.shown(c.id());
        CityShape.Rect b = c.ground().bounds(size);
        boolean lookKept = w.from().get().equals(palette(level, c)), land = lookKept && old(s) && !LowCityWorld.low(c);
        int pad = BigCityBuilder.JETTY, west = b.x0() - pad, rows = b.x1() + pad - west + 1;
        if (s[0] >= rows) {
            grade(level, c, size, w, s, drawn.get().now(), s[0] - rows, b);
            return;
        }
        int dx = west + s[0], north = b.z0() - pad, south = b.z1() + pad;
        int z0 = north + w.part() * RivalCityWorld.PART, z1 = Math.min(south, z0 + RivalCityWorld.PART - 1);
        if (!RivalCityWorld.ask(level, c.x() + dx, c.x() + dx, c.z() + z0, c.z() + z1)) return;
        CityBuilder.Plan was = drawn.get().before().orElseThrow(), now = drawn.get().now();
        RivalCityWorld.Ground ground = RivalCityWorld.ground(level, c), wild = RivalCityWorld.untouched(level, c);
        if (inTheWay(level, c, was, now, dx, z0, z1)) return;
        if (s[2] < 5) liftOut(level, c, was, now, dx, z0, z1);
        for (int z = z0; z <= z1; z++) {
            if (!mine(ground, w.kept(), dx, z)) continue;
            if (land) RivalCityWorld.strays(level, wild, c.x() + dx, c.z() + z);
            if (Math.max(Math.abs(dx), Math.abs(z)) <= CityShape.OLD_TOWN) {
                // Its pieces are CityLooks' own, but a window that something was built up against since is none of a piece's.
                if (lookKept) for (int y = 1; y <= HIGH; y++) {
                    String from = was.get(dx, y, z), to = now.get(dx, y, z);
                    if (from != null && to != null && PlanTidy.window(from) && !PlanTidy.window(to)) change(level, c, dx, y, z, from, to);
                }
                continue;
            }
            rebuild(level, c, was, now, dx, z);
        }
        joinChanged(level, c, was, now, dx, z0, z1);
        if (z1 < south) {
            data.setWork(c.id(), w.part(w.part() + 1));
            return;
        }
        boolean done = s[0] + 1 >= rows;
        // One that took a new look was perhaps half done when the plan was put right: only a pass that changes no look counts.
        boolean mended = done && old(s) && lookKept;
        if (done && land) {
            data.setShown(c.id(), rows, s[1], s[2]);
            data.setWork(c.id(), w.part(0));
            return;
        }
        data.setShown(c.id(), done ? 0 : s[0] + 1, s[1], mended ? RivalCityLayout.BIG_PLAN_VERSION : s[2]);
        data.setWork(c.id(), done ? Work.NONE.due(w.due()) : w.part(0));
        if (done) DRAWN.get().remove(c.id());
    }

    /** A city with a wall all round had no land graded round it up to plan 3: gates opened onto a hillside, or a drop. */
    private static boolean neverGraded(ServerLevel level, RivalCity c, CitySize size) {
        return size.atLeast(CitySize.CITY) && c.ground().shape().filter(s -> s.open() == CityShape.Edge.WALL).isPresent() && !CityLooks.onDeck(level.getServer(), c.id());
    }

    /** One strip of the land round a standing city: what hangs in the air there goes, and one that never had it graded gets its slope; where somebody has built since, it stays as it is. */
    private static void grade(ServerLevel level, RivalCity c, CitySize size, Work w, int[] s, CityBuilder.Plan plan, int row, CityShape.Rect b) {
        RivalCityData data = RivalCityData.get(level.getServer());
        int bank = RivalCityLayout.WIDE_BANK, dx = b.x0() - bank + row, north = b.z0() - bank, south = b.z1() + bank;
        int z0 = north + w.part() * RivalCityWorld.PART, z1 = Math.min(south, z0 + RivalCityWorld.PART - 1);
        if (!RivalCityWorld.ask(level, c.x() + dx, c.x() + dx, c.z() + z0, c.z() + z1)) return;
        Set<Long> kept = new java.util.HashSet<>(w.kept());
        for (int z = c.z() + z0 >> 4; z <= c.z() + z1 >> 4; z++) if (settled(level, c, size, c.x() + dx >> 4, z)) kept.add(net.minecraft.world.level.ChunkPos.asLong(c.x() + dx >> 4, z));
        if (s[2] < 4 && neverGraded(level, c, size)) {
            slope(level, c, null, plan, size, kept, dx, z0, z1, bank, c.y());
            foundations(level, c, plan, size, kept, dx, z0, z1);
        }
        RivalCityWorld.Ground wild = RivalCityWorld.untouched(level, c);
        for (int z = z0; z <= z1; z++) RivalCityWorld.strays(level, wild, c.x() + dx, c.z() + z);
        if (z1 < south) {
            data.setWork(c.id(), w.part(w.part() + 1));
            return;
        }
        boolean done = dx >= b.x1() + bank;
        data.setShown(c.id(), done ? 0 : s[0] + 1, s[1], done ? RivalCityLayout.BIG_PLAN_VERSION : s[2]);
        data.setWork(c.id(), done ? Work.NONE.due(w.due()) : w.part(0));
        if (done) DRAWN.get().remove(c.id());
    }

    /** What stands out from the wall was put up round the land there: the land goes from between it, and what is missing of it comes. */
    private static void foundations(ServerLevel level, RivalCity c, CityBuilder.Plan plan, CitySize size, Set<Long> kept, int dx, int z0, int z1) {
        RivalCityWorld.Ground g = RivalCityWorld.untouched(level, c);
        Set<Integer> feet = new java.util.TreeSet<>();
        plan.forEach(dx, dx + 1, (x, y, z, b) -> { if (z >= z0 && z <= z1 && c.ground().beyond(x, z, size) > 0 && mine(g, kept, x, z)) feet.add(z); });
        for (int z : feet) {
            for (int y = HIGH; y > 0; y--) {
                String b = plan.get(dx, y, z);
                BlockPos at = new BlockPos(c.x() + dx, c.y() + y, c.z() + z);
                BlockState is = level.getBlockState(at), to = b == null ? Blocks.AIR.defaultBlockState() : Building.stateOf(b).orElse(is);
                if (!is.is(to.getBlock()) && (is.isAir() || RivalCityWorld.natural(is) || RivalCityWorld.overGround(is)) && !(is.isAir() && b == null)) level.setBlock(at, to, QUIET);
            }
            for (int y = 0; y > -RivalCityWorld.OPEN_DEEP; y--) {
                BlockPos at = new BlockPos(c.x() + dx, c.y() + y, c.z() + z);
                if (!level.getBlockState(at).canBeReplaced()) break;
                String b = y == 0 ? plan.get(dx, 0, z) : null;
                level.setBlock(at, b == null ? y == 0 ? g.top() : g.under() : Building.stateOf(b).orElse(g.top()), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** What crews pave a road with and set beside it. */
    private static boolean road(BlockState s) {
        return s.is(Blocks.DIRT_PATH) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.STONE_BRICK_WALL) || s.is(Blocks.OAK_FENCE) || s.is(Blocks.SPRUCE_FENCE);
    }

    /** Whether somebody lives in a chunk outside a city: a road through it doesn't count. */
    private static boolean settled(ServerLevel level, RivalCity c, CitySize size, int cx, int cz) {
        for (var e : level.getChunk(cx, cz).getBlockEntities().entrySet()) {
            BlockPos p = e.getKey();
            if (c.ground().beyond(p.getX() - c.x(), p.getZ() - c.z(), size) > TOWERS && !RivalCityWorld.natural(e.getValue()) && p.getY() > c.y() - 2 * RivalCityWorld.BUILT_DEPTH) return true;
        }
        int made = 0;
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            if (c.ground().beyond(x - c.x(), z - c.z(), size) <= TOWERS) continue;
            BlockState st = level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z));
            if (RivalCityWorld.made(st) && !road(st) && ++made >= RivalCityWorld.MADE_LIMIT) return true;
        }
        return false;
    }

    /** Whether a player stands where a strip gets a wall that wasn't there. */
    private static boolean inTheWay(ServerLevel level, RivalCity c, CityBuilder.Plan was, CityBuilder.Plan now, int dx, int z0, int z1) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            if (walledIn(c, was, now, dx, z0, z1, p.getBoundingBox())) return true;
        }
        return false;
    }

    private static boolean walledIn(RivalCity c, CityBuilder.Plan was, CityBuilder.Plan now, int dx, int z0, int z1, AABB box) {
        int x = c.x() + dx;
        if (box.maxX <= x || box.minX >= x + 1) return false;
        for (int z = Math.max(z0, (int) Math.floor(box.minZ) - c.z()); z <= Math.min(z1, (int) Math.floor(box.maxZ) - c.z()); z++)
            for (int y = (int) Math.floor(box.minY) - c.y(); y <= (int) Math.floor(box.maxY) - c.y(); y++) {
                String to = now.get(dx, y, z);
                if (to != null && !to.equals("air") && was.get(dx, y, z) == null) return true;
            }
        return false;
    }

    /** Whoever fell through the yard of a keep that was hollow stands on it again before the hollow is filled: a companion, or one of the city's own. */
    private static void liftOut(ServerLevel level, RivalCity c, CityBuilder.Plan was, CityBuilder.Plan now, int dx, int z0, int z1) {
        CityShape s = c.ground().shape().orElseThrow();
        CityShape.Rect keep = CityGround.turned(s.keepGround(), c.ground().turn());
        int from = Math.max(z0, keep.z0()), to = Math.min(z1, keep.z1());
        if (dx < keep.x0() || dx > keep.x1() || from > to) return;
        AABB hollow = new AABB(c.x() + dx, c.y(), c.z() + from, c.x() + dx + 1, c.y() + s.keepRise, c.z() + to + 1);
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, hollow, e -> !(e instanceof ServerPlayer) && walledIn(c, was, now, dx, from, to, e.getBoundingBox()))) {
            // Before the great hall's door: over the hollow there may be a wall, or the hall.
            GreatHall.place(c.ground(), CitySize.CITY, RivalCityLayout.BIG_PLAN_VERSION).ifPresent(hall -> {
                int[] at = hall.of(GreatHall.DOORSTEP);
                e.teleportTo(c.x() + at[0] + .5, c.y() + at[1], c.z() + at[2] + .5);
                e.resetFallDistance();
            });
        }
    }

    /**
     * Looks over the ground a city grows onto, a few chunks a go: the chunks of it where somebody has built. Empty while there
     * is more to read. It has been the city's own since it was laid, so there is hardly ever any.
     */
    private static Optional<Set<Long>> builtOn(ServerLevel level, RivalCity c, CitySize from, CitySize to) {
        Reading r = READING.get().computeIfAbsent(c.id(), k -> new Reading(new java.util.ArrayDeque<>(chunks(c, from, to)), new java.util.HashSet<>()));
        for (int n = 0; n < 8 && !r.left().isEmpty(); n++) {
            long at = r.left().peek();
            int cx = net.minecraft.world.level.ChunkPos.getX(at), cz = net.minecraft.world.level.ChunkPos.getZ(at);
            if (!RivalCityWorld.ask(level, cx, cz)) return Optional.empty();
            r.left().poll();
            if (builtOn(level, c, from, to, cx, cz)) r.built().add(at);
        }
        if (!r.left().isEmpty()) return Optional.empty();
        READING.get().remove(c.id());
        return Optional.of(r.built());
    }

    private record Reading(java.util.ArrayDeque<Long> left, Set<Long> built) {}

    private static final ServerScoped<Map<UUID, Reading>> READING = ServerScoped.of(HashMap::new); // memory-only: read again after a restart

    private static List<Long> chunks(RivalCity c, CitySize from, CitySize to) {
        Set<Long> out = new LinkedHashSet<>();
        for (CityShape.Rect r : c.ground().covers(to))
            for (int x = c.x() + r.x0() >> 4; x <= c.x() + r.x1() >> 4; x++)
                for (int z = c.z() + r.z0() >> 4; z <= c.z() + r.z1() >> 4; z++) out.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        return List.copyOf(out);
    }

    /** Whether a chunk has somebody's chest or some built blocks on the ground that is new to the city. */
    private static boolean builtOn(ServerLevel level, RivalCity c, CitySize from, CitySize to, int cx, int cz) {
        for (var e : level.getChunk(cx, cz).getBlockEntities().entrySet()) {
            BlockPos p = e.getKey();
            if (fresh(c, from, to, p.getX(), p.getZ()) && !RivalCityWorld.natural(e.getValue()) && p.getY() > c.y() - RivalCityWorld.BUILT_DEPTH) return true;
        }
        int made = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = cx << 4; x < (cx << 4) + 16; x++) for (int z = cz << 4; z < (cz << 4) + 16; z++) {
            if (!fresh(c, from, to, x, z) || Marsh.step(c.ground(), from, x - c.x(), z - c.z()) >= 0) continue; // its own steps down into the marsh aren't somebody's
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
            for (int dy = 0; dy < 3; dy++) if (RivalCityWorld.made(level.getBlockState(at.set(x, top - dy, z)))) {
                if (++made >= RivalCityWorld.MADE_LIMIT) return true;
                break;
            }
        }
        return false;
    }

    private static boolean fresh(RivalCity c, CitySize from, CitySize to, int x, int z) {
        return c.ground().beyond(x - c.x(), z - c.z(), from) > 0 && c.ground().beyond(x - c.x(), z - c.z(), to) <= 0;
    }

    /**
     * Lays one strip of a row: on ground that is new to the city every column is levelled and what the plan has on it put down;
     * where it stood already, only what is another block at this size. False if somebody stands where a block would go: it waits.
     */
    private static boolean stamp(ServerLevel level, RivalCity c, Drawn d, Optional<CitySize> stands, CitySize size, Set<Long> kept, int dx, int z0, int z1) {
        RivalCityWorld.Ground ground = RivalCityWorld.ground(level, c);
        List<Object[]> floor = new ArrayList<>(), up = new ArrayList<>();
        d.now().forEach(dx, dx + 1, (x, y, z, b) -> {
            if (z >= z0 && z <= z1 && mine(ground, kept, x, z) && (stood(c, stands, x, z) || !CityHands.column(level.getServer(), c.id(), c.x() + x, c.z() + z))) (y == 0 ? floor : up).add(new Object[] {y, z, b});
        });
        List<AABB> here = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && Math.abs(p.getX() - c.x() - dx - .5) < 2) here.add(p.getBoundingBox());
        for (Object[] o : up) {
            BlockPos at = new BlockPos(c.x() + dx, c.y() + (int) o[0], c.z() + (int) o[1]);
            if (here.stream().anyMatch(p -> p.intersects(new AABB(at))) && !level.getBlockState(at).is(Building.stateOf((String) o[2]).map(BlockState::getBlock).orElse(Blocks.AIR))) return false;
        }
        // Nobody is buried where a hollow is filled in.
        for (Object[] o : floor) {
            AABB column = new AABB(c.x() + dx, c.y() - 40, c.z() + (int) o[1], c.x() + dx + 1, c.y() + 1, c.z() + (int) o[1] + 1);
            if (!stood(c, stands, dx, (int) o[1]) && here.stream().anyMatch(column::intersects)) return false;
        }
        boolean low = LowCityWorld.low(c);
        for (Object[] o : floor) {
            int z = (int) o[1];
            Optional<BlockState> st = Building.stateOf((String) o[2]);
            if (st.isEmpty() || stood(c, stands, dx, z)) continue;
            // A jetty stands over the water, on nothing.
            if (low) LowCityWorld.column(level, c, d.cavern(), dx, z, st.get());
            else if (c.ground().beyond(dx, z, size) > 0) over(level, new BlockPos(c.x() + dx, c.y(), c.z() + z), st.get());
            else {
                RivalCityWorld.fell(level, c.x() + dx, c.z() + z, (x, tz) -> x >= c.x() + dx && RivalCityWorld.untouched(level, c).mine().test(x, tz) && !stood(c, stands, x - c.x(), tz - c.z()));
                RivalCityWorld.levelColumn(level, c.x() + dx, c.y(), c.z() + z, st.get(), ground.under());
            }
        }
        // A tower stands out from the wall by a few blocks: the land under it is levelled too, but where the wall is open.
        Set<Integer> feet = new java.util.HashSet<>();
        for (Object[] o : up) {
            int z = (int) o[1];
            if (c.ground().beyond(dx, z, size) > 0 && !stood(c, stands, dx, z) && !openSide(c, size, dx, z) && feet.add(z))
                if (low) LowCityWorld.slope(level, c, d.cavern(), dx, z, 1);
                else RivalCityWorld.levelColumn(level, c.x() + dx, c.y(), c.z() + z, ground.top(), ground.under());
        }
        for (Object[] o : up) if (!stood(c, stands, dx, (int) o[1])) {
            BlockPos at = new BlockPos(c.x() + dx, c.y() + (int) o[0], c.z() + (int) o[1]);
            Building.stateOf((String) o[2]).ifPresent(st -> {
                if (openSide(c, size, dx, at.getZ() - c.z())) over(level, at, st);
                else level.setBlock(at, low && c.dwelling() == dev.primordia.core.dwell.Dwelling.WATER ? LowCityWorld.wet(level, at, st) : st, QUIET);
            });
        }
        // Fences and panes join up once what is beside them stands: with this row, and with the next one when that comes.
        d.now().forEach(dx - 1, dx + 1, (x, y, z, b) -> {
            if (y > 0 && z >= z0 - 1 && z <= z1 && !b.equals("air") && !stood(c, stands, x, z) && mine(ground, kept, x, z)) join(level, new BlockPos(c.x() + x, c.y() + y, c.z() + z));
        });
        d.before().ifPresent(was -> {
            for (int z = z0; z <= z1; z++) {
                if (!stood(c, stands, dx, z) || !mine(ground, kept, dx, z)) continue;
                rebuild(level, c, was, d.now(), dx, z);
            }
            joinChanged(level, c, was, d.now(), dx, z0, z1);
        });
        return true;
    }

    /** Nothing beside a block set so hears of it: what hangs on a row that isn't there yet would fall and drop. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private static void join(ServerLevel level, BlockPos at) {
        BlockState is = level.getBlockState(at);
        if (!is.isAir() && !is.isSolidRender(level, at)) CityLooks.join(level, at, QUIET);
    }

    /** What stands beside a block that changed, in this row and the last, takes the shape its neighbours give it now. */
    private static void joinChanged(ServerLevel level, RivalCity c, CityBuilder.Plan was, CityBuilder.Plan now, int dx, int z0, int z1) {
        now.forEach(dx - 1, dx + 1, (x, y, z, b) -> {
            if (y <= 0 || z < z0 - 1 || z > z1 || b.equals("air")) return;
            boolean near = !b.equals(was.get(x, y, z));
            for (int[] o : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}})
                near |= !java.util.Objects.equals(now.get(x + o[0], y + o[1], z + o[2]), was.get(x + o[0], y + o[1], z + o[2]));
            if (near) join(level, new BlockPos(c.x() + x, c.y() + y, c.z() + z));
        });
    }

    /** One column goes from one plan to another. */
    private static void rebuild(ServerLevel level, RivalCity c, CityBuilder.Plan was, CityBuilder.Plan now, int dx, int z) {
        // From the ground up, so that what leans on a block finds it there; what goes is taken from the top.
        for (int y = HIGH; y >= -8; y--) if (was.get(dx, y, z) != null && now.get(dx, y, z) == null) change(level, c, dx, y, z, was.get(dx, y, z), "air");
        for (int y = -8; y <= HIGH; y++) {
            String to = now.get(dx, y, z), from = was.get(dx, y, z);
            // What was put over nothing has fallen since, though the plan has the same there now.
            boolean fell = to != null && y > 0 && PlanTidy.falls(to) && was.get(dx, y - 1, z) == null && level.getBlockState(new BlockPos(c.x() + dx, c.y() + y, c.z() + z)).isAir();
            if (to != null && (fell || !to.equals(from))) change(level, c, dx, y, z, from, to);
        }
    }

    /** One block of a city that stands becomes another, unless somebody has put something else there since. */
    private static void change(ServerLevel level, RivalCity c, int dx, int y, int z, String from, String to) {
        BlockPos at = new BlockPos(c.x() + dx, c.y() + y, c.z() + z);
        if (CityHands.touched(level.getServer(), c.id(), at)) return;
        BlockState is = level.getBlockState(at);
        boolean ours = from != null && Building.stateOf(from).filter(st -> is.is(st.getBlock())).isPresent();
        if (!ours && !is.isAir() && !RivalCityWorld.natural(is) || level.getBlockEntity(at) instanceof Container box && !box.isEmpty()) return;
        Building.stateOf(to).ifPresent(st -> level.setBlock(at, c.dwelling() == dev.primordia.core.dwell.Dwelling.WATER ? LowCityWorld.wet(level, at, st) : st, QUIET));
    }

    /** A block over water or a drop: never in place of land, or of anything built. */
    private static void over(ServerLevel level, BlockPos at, BlockState st) {
        BlockState is = level.getBlockState(at);
        if (is.isAir() || is.getFluidState().is(FluidTags.WATER) || is.canBeReplaced()) level.setBlock(at, st, Block.UPDATE_CLIENTS);
    }

    /** Whether a spot lies out over a quay's water or down a drop. */
    private static boolean openSide(RivalCity c, CitySize size, int dx, int dz) {
        return c.ground().open() == CityGround.Open.KEPT && size.atLeast(CitySize.CITY) && c.ground().beyond(dx, dz, size) > 0 && open(c.ground(), dx, dz);
    }

    private static boolean stood(RivalCity c, Optional<CitySize> stands, int dx, int dz) {
        return stands.isPresent() && c.ground().beyond(dx, dz, stands.get()) <= 0;
    }

    private static boolean mine(RivalCityWorld.Ground g, Set<Long> kept, int dx, int dz) {
        int x = g.x() + dx, z = g.z() + dz;
        return !kept.contains(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4)) && g.mine().test(x, z);
    }

    /** Grades a strip of the land round a city into its level; the water before a quay and the land under a drop stay as they are. */
    private static void slope(ServerLevel level, RivalCity c, @javax.annotation.Nullable LowGround.Cavern cavern, CityBuilder.Plan plan, CitySize size, Set<Long> kept, int dx, int z0, int z1, int bank, int foot) {
        Set<Integer> feet = new java.util.HashSet<>(); // of towers and jetties
        plan.forEach(dx, dx + 1, (x, y, z, b) -> feet.add(z));
        RivalCityWorld.Ground g = RivalCityWorld.untouched(level, c);
        for (int dz = z0; dz <= z1; dz++) {
            double far = c.ground().away(dx, dz, size);
            int d = (int) Math.ceil(c.ground().beyond(dx, dz, size));
            if (d <= 0 || d > bank || feet.contains(dz) || !mine(g, kept, dx, dz) || openSide(c, size, dx, dz)) continue;
            if (LowCityWorld.low(c)) LowCityWorld.slope(level, c, cavern, dx, dz, d);
            else if (far <= bank) RivalCityWorld.taper(level, g, foot, c.x() + dx, c.z() + dz, far, bank, (x, z) -> c.ground().beyond(x - c.x(), z - c.z(), size) > TOWERS);
        }
    }
}
