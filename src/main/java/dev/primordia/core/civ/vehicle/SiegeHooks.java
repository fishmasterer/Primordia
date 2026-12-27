package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalCityLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * The numbers the Force route reads from siege vehicles (civilization-win-routes.md 4.3, which replaces the ram and
 * catapult lines of research 9.6). The ram opens gates and does nothing after that; the catapult never opens a gate,
 * but each hit on a wall post makes its guard duck. No block is ever broken. The gate meter and the siege itself
 * belong to the siege code; vehicles only report what they do through {@code VehicleEvent.RamAtGate} and
 * {@code VehicleEvent.CatapultHit}.
 */
public final class SiegeHooks {
    private SiegeHooks() {}

    /** Seconds to open a gate on foot (the same with one attacker or six). */
    public static final int FOOT_PALISADE_SECONDS = 120, FOOT_STONE_SECONDS = 240;
    /** Seconds to open a gate with a crewed ram against it. */
    public static final int RAM_PALISADE_SECONDS = 30, RAM_STONE_SECONDS = 60;
    /** A ram counts when it is this close to a gate cell (blocks, from its box). */
    public static final double RAM_REACH = 1.0;
    /** A catapult reaches wall posts this far away (blocks, horizontal). */
    public static final int CATAPULT_RANGE = 16;
    /** A wall post's guard ducks this long after a hit: 8 seconds. */
    public static final int CATAPULT_SUPPRESS_TICKS = 8 * 20;
    /** A catapult lobs once every 5 seconds, so one can keep one post down and two can keep two. */
    public static final int CATAPULT_RELOAD_TICKS = 5 * 20;
    /** Siege vehicles a war party may bring (4.2). */
    public static final int WAR_PARTY_VEHICLES = 3;

    /** A bolt thrower's reach (blocks across), its reload, what a bolt does, and how far off a rider's look it still aims (degrees). */
    public static final int BOLT_RANGE = 20, BOLT_RELOAD_TICKS = 3 * 20;
    public static final double BOLT_DAMAGE = 4, BOLT_CONE = 20;

    /** Whether something at {@code (dx, dy, dz)} from a rider is where they look (a unit vector). */
    public static boolean inLook(double dx, double dy, double dz, double lookX, double lookY, double lookZ) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return len < 1e-6 || (dx * lookX + dy * lookY + dz * lookZ) / len >= Math.cos(Math.toRadians(BOLT_CONE));
    }

    /** A siege tower docks with its middle this near the wall ring, outside it. */
    public static final int TOWER_REACH = 6;

    /** The side of the wall a tower at an offset from the city's centre is docked against, if it is. */
    public static java.util.Optional<dev.primordia.core.civ.war.SiegeRules.Gate> towerDocks(CitySize size, double dx, double dz) {
        if (RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.NONE) return java.util.Optional.empty();
        if (size == CitySize.CASTLE) { // before the attacked side, where the ground is level and the wall plain
            double out = dz - CastlePlan.RING;
            return Math.abs(dx) > CastlePlan.FRONT || out < 0 || out > TOWER_REACH ? java.util.Optional.empty() : java.util.Optional.of(dev.primordia.core.civ.war.SiegeRules.Gate.SOUTH);
        }
        double out = Math.max(Math.abs(dx), Math.abs(dz)) - RivalCityLayout.wallRing(size);
        return out < 0 || out > TOWER_REACH ? java.util.Optional.empty()
                : java.util.Optional.of(dev.primordia.core.civ.war.SiegeRules.gateToward((int) Math.round(dx), (int) Math.round(dz)));
    }

    /** Seconds to open a gate in this wall, with a ram or on foot. A village has no wall, so 0. */
    public static int gateSeconds(RivalCityLayout.Wall wall, boolean ram) {
        return switch (wall) {
            case NONE -> 0;
            case PALISADE -> ram ? RAM_PALISADE_SECONDS : FOOT_PALISADE_SECONDS;
            case STONE -> ram ? RAM_STONE_SECONDS : FOOT_STONE_SECONDS;
        };
    }

    /** The share of a gate meter one second fills (0 to 1), with a ram or on foot. */
    public static double gateFillPerSecond(RivalCityLayout.Wall wall, boolean ram) {
        int s = gateSeconds(wall, ram);
        return s == 0 ? 1.0 : 1.0 / s;
    }

    /**
     * A city's wall posts, as offsets from its centre, where watchers stand (city-design spec section 9): the top of
     * each corner tower, then the roof of each gatehouse, then (a stone city only) the two towers along each side.
     * Empty for a village. A castle has all its towers, then its one gatehouse.
     */
    public static List<int[]> wallPosts(CitySize size) {
        return wallPosts(size, RivalCityLayout.wallRing(size));
    }

    /** The same for a wall that stands {@code r} blocks out. */
    public static List<int[]> wallPosts(CitySize size, int r) {
        List<int[]> out = new ArrayList<>();
        if (RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.NONE) return out;
        if (size == CitySize.CASTLE) { // its towers, the attacked side's corners first, and its one gatehouse
            out.addAll(dev.primordia.core.civ.CastlePlan.towers());
            out.add(new int[]{0, r});
            return out;
        }
        for (int sx : new int[]{-1, 1}) for (int sz : new int[]{-1, 1}) out.add(new int[]{sx * r, sz * r});
        out.add(new int[]{0, r});
        out.add(new int[]{r, 0});
        out.add(new int[]{0, -r});
        out.add(new int[]{-r, 0});
        if (RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.STONE)
            for (int m : dev.primordia.core.civ.CityBuilder.midTowers(r)) for (int s : new int[]{-1, 1}) {
                out.add(new int[]{s * m, -r});
                out.add(new int[]{s * m, r});
                out.add(new int[]{-r, s * m});
                out.add(new int[]{r, s * m});
            }
        return out;
    }

    /** Whether a wall post is a gatehouse roof (on an avenue) rather than a tower top. */
    public static boolean gatePost(int[] post) {
        return post[0] == 0 || post[1] == 0;
    }

    /** The nearest wall post within catapult range of a point (offsets from the city's centre), or null. */
    public static int[] catapultTarget(CitySize size, double dx, double dz) {
        int[] best = null;
        double bestD = (double) CATAPULT_RANGE * CATAPULT_RANGE;
        for (int[] p : wallPosts(size)) {
            double d = (p[0] - dx) * (p[0] - dx) + (p[1] - dz) * (p[1] - dz);
            if (d <= bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** The gate cell (offset from the city's centre) within ram reach of a box, or null. Box in centre offsets. */
    public static int[] gateTouched(CitySize size, double minX, double minZ, double maxX, double maxZ) {
        if (RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.NONE) return null;
        for (int[] c : RivalCityLayout.wallCells(size)) {
            if (RivalCityLayout.wallAt(c[0], c[1], size).orElse(null) != RivalCityLayout.WallPart.GATE) continue;
            // A cell covers [c, c+1) on each axis.
            if (c[0] + 1 >= minX - RAM_REACH && c[0] <= maxX + RAM_REACH && c[1] + 1 >= minZ - RAM_REACH && c[1] <= maxZ + RAM_REACH)
                return c;
        }
        return null;
    }
}
