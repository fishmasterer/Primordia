package dev.primordia.core.civ.rival;

import dev.primordia.core.sim.Resource;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The contested middle (research 13.5; rival multiplayer design, step 5). When two towns' Halls stand within
 * {@link #RANGE} blocks, the server raises {@link #PER_PAIR} neutral free cities between them. Nobody wins a free
 * city: it is held, day by day, by the town with the fullest bar there (at least {@link #HOLD_MIN}), and pays that
 * town double tribute. It never counts toward the Spire or the won-city cap, so a team that ignores the middle still
 * finishes. Pure rules, no Minecraft types.
 */
public final class FreeCityRules {
    private FreeCityRules() {}

    /** Halls this close (in blocks) share a contested middle. */
    public static final int RANGE = 1500;
    /** Free cities raised between one pair of towns. */
    public static final int PER_PAIR = 2;
    /** How full a town's best bar must be before it can hold a free city at all. */
    public static final int HOLD_MIN = 25;
    /** A free city pays its holder this many times a joined city's tribute. */
    public static final int TRIBUTE_TIMES = 2;
    /** Goods of treasure for each of its levels, 50 credits each. */
    public static final int TREASURE = 4;
    /** The level a free city starts at: a palisaded town, the middle band. */
    public static final int LEVEL = 2;

    /** Whether two Halls this far apart share a middle. */
    public static boolean contested(double distance) {
        return distance <= RANGE;
    }

    /** The key for a pair of towns, the same whichever way round. */
    public static String pairKey(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /** Sideways steps from the line between the Halls, tried in order (blocks). Cities sit on both sides. */
    static final int[] SIDEWAYS = {160, 224, 288, 352};
    /** Steps along the line from the midpoint, tried in order (blocks). */
    static final int[] ALONG = {0, 64, -64, 128, -128};

    /**
     * Candidate sites for the free cities between Halls {@code a} and {@code b}, best first: about the midpoint,
     * stepped sideways off the line between them so that neither Hall is crowded. The caller takes the first
     * {@link #PER_PAIR} that fit the world and stay apart from each other.
     */
    public static List<int[]> candidates(int ax, int az, int bx, int bz) {
        double mx = (ax + bx) / 2.0, mz = (az + bz) / 2.0;
        double dx = bx - ax, dz = bz - az, len = Math.hypot(dx, dz);
        double ux = len == 0 ? 1 : dx / len, uz = len == 0 ? 0 : dz / len;
        double px = -uz, pz = ux;
        List<int[]> out = new ArrayList<>();
        for (int side : SIDEWAYS)
            for (int along : ALONG)
                for (int sign : new int[]{1, -1})
                    out.add(new int[]{(int) Math.round(mx + ux * along + px * side * sign), (int) Math.round(mz + uz * along + pz * side * sign)});
        return out;
    }

    /**
     * The town holding a free city: the one that stands best there, at least {@link #HOLD_MIN}. The current holder
     * keeps it on a tie, so a seat only passes when someone is strictly ahead.
     */
    public static Optional<UUID> holder(Map<UUID, Integer> loyalty, Optional<UUID> current) {
        int top = loyalty.values().stream().mapToInt(Integer::intValue).max().orElse(-1);
        if (top < HOLD_MIN) return Optional.empty();
        if (current.isPresent() && loyalty.getOrDefault(current.get(), -1) == top) return current;
        // Among equals with no holder, the lowest id, so the answer never depends on map order.
        return loyalty.entrySet().stream().filter(e -> e.getValue() == top).map(Map.Entry::getKey).min(UUID::compareTo);
    }

    /** A day's tribute to the holder: {@link #TRIBUTE_TIMES} a joined city's materials of the same level, and treasure, which is money by the time it arrives. */
    public static Map<Resource, Long> tribute(int level, long daysHeld) {
        Map<Resource, Long> base = RivalCityRules.tribute(HeldKind.JOINED, level, daysHeld, 0);
        Map<Resource, Long> out = new EnumMap<>(Resource.class);
        base.forEach((r, n) -> out.put(r, n * TRIBUTE_TIMES));
        out.put(Resource.WEALTH, (long) TREASURE * level);
        return out;
    }
}
