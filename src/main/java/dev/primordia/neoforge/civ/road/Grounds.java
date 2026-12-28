package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.road.Trails;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The surface of a world as {@link Footing} sees it: only what is loaded. */
public final class Grounds {
    private Grounds() {}

    /** How far from its place a party may be put into the world, when that is in a hole. */
    private static final int ASIDE = 32;

    /** How far ahead on a road a party that is seen looks, further than it plans at once. */
    public static final double AHEAD = WayPlan.REACH;
    /** The tick in which somebody last planned a stretch: one a tick is enough for everybody, and the others go straight on meanwhile. */
    private static final ServerScoped<long[]> PLANNED = ServerScoped.of(() -> new long[]{Long.MIN_VALUE}); // memory-only: a tick

    /** One who begins or ends this near a path to a tribe may take it. */
    private static final int BY = 32;

    /** Where a party goes next on its long way, by road where that serves ({@link Trails}). */
    public static double[] next(MinecraftServer server, double x, double z, double tx, double tz, double ahead) {
        double straight = Math.hypot(tx - x, tz - z);
        List<RouteLine> roads = new ArrayList<>();
        if (straight > ahead) for (Roads.Road r : Roads.Data.get(server).every()) {
            // Farther round than this, even a road all the way is no shorter than going straight.
            if ((r.outside(x, z) + r.outside(tx, tz)) * Trails.ROAD >= straight) continue;
            // A path to a tribe leads nowhere else.
            if (r.path() && r.outside(x, z) > BY && r.outside(tx, tz) > BY) continue;
            RouteLine l = r.trodden();
            if (l.usable()) roads.add(l);
        }
        return Trails.next(roads, x, z, tx, tz, ahead);
    }

    /** Whether somebody may plan now. */
    public static boolean mayPlan(ServerLevel level) {
        long now = level.getServer().getTickCount();
        if (PLANNED.get()[0] == now) return false;
        PLANNED.get()[0] = now;
        return true;
    }

    /** The next stretch over the ground that is loaded, or null if there is no way. */
    @Nullable
    public static WayPlan plan(ServerLevel level, double x, double z, double tx, double tz) {
        return plan(level, of(level), x, z, tx, tz);
    }

    /** As {@link #plan(ServerLevel, double, double, double, double)}, over the ground as somebody else sees it, such as one who is {@link #wide}. */
    @Nullable
    public static WayPlan plan(ServerLevel level, Footing.Ground g, double x, double z, double tx, double tz) {
        Set<Long> road = new HashSet<>();
        for (Roads.Road r : Roads.Data.get(level.getServer()).all()) {
            List<RouteLine.Point> p = r.line().points();
            for (int i = 1; i < p.size(); i++) {
                RouteLine.Point a = p.get(i - 1), b = p.get(i);
                if (r.line().usable() && Math.hypot(a.x() - x, a.z() - z) <= 2 * WayPlan.REACH) RouteLine.segment(a, b).forEach(c -> road.add(square(c.x(), c.z())));
            }
        }
        return WayPlan.of(g, (cx, cz) -> road.contains(square(cx, cz)), x, z, tx, tz);
    }

    private static long square(int x, int z) {
        return new RouteLine.Point(x >> 2, z >> 2).key();
    }

    /** Whether the ground there is ready. {@code hasChunk} says so too while it is still being made, and whoever reads it then waits for it, and the server with them. */
    public static boolean there(ServerLevel level, int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    /** The same for all the ground within so many blocks. */
    public static boolean allThere(ServerLevel level, BlockPos at, int round) {
        for (int x = at.getX() - round >> 4; x <= at.getX() + round >> 4; x++)
            for (int z = at.getZ() - round >> 4; z <= at.getZ() + round >> 4; z++) if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    public static Footing.Ground of(ServerLevel level) {
        return new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                return there(level, x, z) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : UNKNOWN;
            }

            @Override
            public boolean wet(int x, int z) {
                return !level.getFluidState(new BlockPos(x, y(x, z) - 1, z)).isEmpty();
            }
        };
    }

    /** The ground under something that reaches so many blocks to each side: as high as the highest of it, so that it keeps that far from a cliff. */
    public static Footing.Ground wide(ServerLevel level, int reach) {
        Footing.Ground g = of(level);
        return new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                int y = g.y(x, z);
                if (y != UNKNOWN) for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) y = Math.max(y, g.y(x + dx, z + dz));
                return y;
            }

            @Override
            public boolean wet(int x, int z) {
                return g.wet(x, z);
            }
        };
    }

    public static boolean hole(ServerLevel level, double x, double z) {
        return Footing.hole(of(level), (int) Math.floor(x), (int) Math.floor(z));
    }

    /** How deep under a roof a room may begin. */
    private static final int ROOM = 8;

    /** Whether somebody stands on a roof, or hovers over one, that nobody could walk up to from outside. A rock with sheer sides has no room under it. */
    public static boolean roof(ServerLevel level, Vec3 at) {
        int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z), y = of(level).y(x, z);
        if (y == Footing.Ground.UNKNOWN || at.y < y - 1) return false; // indoors
        // Looked for a step to each side as well: under the eaves is the wall.
        return (room(level, x, y, z) || room(level, x + 2, y, z) || room(level, x - 2, y, z) || room(level, x, y, z + 2) || room(level, x, y, z - 2)) && Footing.perched(of(level), x, z);
    }

    private static boolean room(ServerLevel level, int x, int y, int z) {
        if (!there(level, x, z)) return false;
        for (int i = 2; i <= ROOM; i++) {
            BlockPos at = new BlockPos(x, y - i, z);
            if (level.isOutsideBuildHeight(at)) return false; // the void under a flat world is no room
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return true;
        }
        return false;
    }

    /** How far from a roof somebody who should be there is put down instead. */
    private static final int BESIDE = 32;

    /** Where somebody is put down at a spot: on the ground there, or in the street beside the house that stands there. */
    public static BlockPos ground(ServerLevel level, int x, int z) {
        BlockPos top = top(level, new Footing.Spot(x, z));
        if (!roof(level, Vec3.atBottomCenterOf(top))) return top;
        return Footing.street(of(level), x, z, BESIDE, top.getY()).map(s -> top(level, s)).orElse(top);
    }

    /** The street nearest to a place, for one whose own height is {@code level}: on no roof and no wall. */
    public static Optional<BlockPos> street(ServerLevel level, double x, double z, int within, int height) {
        return Footing.street(of(level), x, z, within, height).map(s -> top(level, s)).filter(level::isPositionEntityTicking);
    }

    /** The first free block above the surface at a spot. */
    public static BlockPos top(ServerLevel level, Footing.Spot s) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(s.x(), 0, s.z()));
    }

    /**
     * Where a party whose place is (x, z) comes into the world, on its way to (tx, tz): there, or beside the hole or the cliff that is there,
     * on its far side if that is near.
     */
    public static BlockPos stand(ServerLevel level, double x, double z, double tx, double tz) {
        Footing.Spot here = new Footing.Spot((int) Math.floor(x), (int) Math.floor(z));
        Footing.Ground g = of(level);
        BlockPos at = top(level, here);
        if (roof(level, Vec3.atBottomCenterOf(at))) return ground(level, here.x(), here.z());
        if (!Footing.hole(g, here.x(), here.z()) && !Footing.cliff(g, here.x(), here.z())) return at;
        return top(level, Footing.along(g, x, z, tx, tz, 2, ASIDE).or(() -> Footing.near(g, x, z, ASIDE)).filter(s -> level.isPositionEntityTicking(new BlockPos(s.x(), 0, s.z()))).orElse(here));
    }
}
