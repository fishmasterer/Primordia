package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.war.SiegeRules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Some new cities prefer the sea: one in {@link #ONE_IN} looks for a shore near its first pick and stands so that the
 * water begins just outside one of its gates, which gives it a harbour in a siege
 * ({@link dev.primordia.core.civ.war.HarbourRules}). One with no shore near by stays where it was. The land is read
 * from the world's noise, so no ground has to be loaded, and a city that already has its place is never moved.
 */
public final class CoastRules {
    private CoastRules() {}

    public static final int ONE_IN = 3;
    /** How far from its first pick a city looks for a shore, and how coarsely. */
    public static final int SEARCH = 288, STEP = 24;
    /** Sea this far out from the wall is worth a closer look. */
    private static final int REACH = 32;
    /** Where the water should begin, out from the wall ring: past the bank the city's own ground slopes down by. */
    public static final int SHORE = 9;
    /** Shores looked at closely before it gives up, and how far apart: reading ground from noise is slow. */
    public static final int TRIES = 5, APART = 64;

    /** The land by the world's noise: whether a place is open sea, and the height of its ground, under any water. */
    public interface Land {
        boolean sea(int x, int z);

        /** The first height above the ground. */
        int ground(int x, int z);

        int seaLevel();

        /** Whether the ground here stands out of the water. Cheaper than {@link #ground}, where the land can tell without it. */
        default boolean dry(int x, int z) {
            return ground(x, z) >= seaLevel();
        }

        /** About how high the ground lies, to a few blocks and without its sharpest peaks: for reading hundreds of columns at once. */
        default int rough(int x, int z) {
            return ground(x, z);
        }

        /** Whether water stands here, as quickly told as {@link #rough}: a hollow under a cliff may be taken for either. */
        default boolean roughWet(int x, int z) {
            return !dry(x, z);
        }

        /** Whether pools lie on the lowest ground here, which its height doesn't tell. */
        default boolean marsh(int x, int z) {
            return false;
        }
    }

    public interface Fits {
        boolean at(int x, int z);
    }

    /** Whether the city of this seed prefers the sea. */
    public static boolean prefers(long seed) {
        return Math.floorMod((seed ^ seed >>> 29) * 0xBF58476D1CE4E5B9L >>> 33, ONE_IN) == 0;
    }

    private record Shore(int x, int z, SiegeRules.Gate gate, double far) {}

    /** A site by the sea near {@code first} that {@code fits}, if there is one: the nearest of those looked at. */
    public static Optional<int[]> site(int[] first, Land land, Fits fits) {
        int ring = dev.primordia.core.civ.CityGrid.WALL;
        Map<Long, Boolean> seen = new HashMap<>();
        List<Shore> shores = new ArrayList<>();
        for (int dx = -SEARCH; dx <= SEARCH; dx += STEP) for (int dz = -SEARCH; dz <= SEARCH; dz += STEP) {
            int x = first[0] + dx, z = first[1] + dz;
            if (sea(land, seen, x, z)) continue;
            for (SiegeRules.Gate g : SiegeRules.Gate.values())
                if (!sea(land, seen, x + g.dx * ring, z + g.dz * ring) && sea(land, seen, x + g.dx * (ring + REACH), z + g.dz * (ring + REACH)))
                    shores.add(new Shore(x, z, g, Math.hypot(dx, dz)));
        }
        shores.sort(Comparator.comparingDouble(Shore::far));
        List<Shore> tried = new ArrayList<>();
        for (Shore s : shores) {
            if (tried.size() >= TRIES) break;
            if (tried.stream().anyMatch(t -> t.gate == s.gate && Math.hypot(t.x - s.x, t.z - s.z) < APART)) continue;
            tried.add(s);
            // Slide along the gate's way until the water begins where it should.
            int dry = ring - STEP / 2, out = ring + REACH + STEP;
            if (wet(land, s.x + s.gate.dx * dry, s.z + s.gate.dz * dry) || !wet(land, s.x + s.gate.dx * out, s.z + s.gate.dz * out)) continue;
            while (out - dry > 1) {
                int mid = (dry + out) / 2;
                if (wet(land, s.x + s.gate.dx * mid, s.z + s.gate.dz * mid)) out = mid;
                else dry = mid;
            }
            int slide = out - ring - SHORE;
            int x = s.x + s.gate.dx * slide, z = s.z + s.gate.dz * slide;
            if (suits(land, x, z, s.gate, ring) && fits.at(x, z)) return Optional.of(new int[]{x, z});
        }
        return Optional.empty();
    }

    /** Dry under the city but for a corner at most, and open water two deep past the shore. */
    private static boolean suits(Land land, int x, int z, SiegeRules.Gate g, int ring) {
        if (wet(land, x, z)) return false;
        int wet = 0;
        for (int dx = -ring; dx <= ring; dx += ring) for (int dz = -ring; dz <= ring; dz += ring)
            if (wet(land, x + dx, z + dz) && ++wet > 1) return false; // a corner in the shallows is banked up, as any city's is
        for (int out = ring + SHORE + 3; out <= ring + SHORE + 15; out += 6) for (int a = -4; a <= 4; a += 8)
            if (land.ground(x + g.dx * out + g.dz * a, z + g.dz * out + g.dx * a) > land.seaLevel() - 2) return false;
        return true;
    }

    /** Whether water stands over a place's ground. */
    public static boolean wet(Land land, int x, int z) {
        return land.ground(x, z) < land.seaLevel();
    }

    private static boolean sea(Land land, Map<Long, Boolean> seen, int x, int z) {
        int cx = Math.floorDiv(x, STEP), cz = Math.floorDiv(z, STEP);
        return seen.computeIfAbsent((long) cx << 32 | cz & 0xFFFFFFFFL, k -> land.sea(cx * STEP + STEP / 2, cz * STEP + STEP / 2));
    }
}
