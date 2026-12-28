package dev.primordia.core.civ.war;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * How defenders stand at a way in: in lines across it with room for their size, the first line at the front and each
 * next one behind it, only where the ground can be walked to. As one falls, whoever stands behind steps up.
 */
public final class GuardLines {
    private GuardLines() {}

    /** How far to either side of the middle the lines reach at most, and how far in. */
    public static final int ASIDE = 8, DEEP = 20;

    /** The blocks from one of them to the next in a line, and from a line to the one behind it. */
    public static int apart(double wide) {
        return Math.max(2, (int) Math.ceil(wide + 0.3));
    }

    /**
     * The places for {@code n}, front line first and the middle of a line before its ends.
     *
     * @param open whether somebody can stand so far aside and so far in; the middle of the front is 0, 0
     * @return less than {@code n} if there is no room for more. Once the lines are full the gaps between them are used
     */
    public static List<int[]> places(int n, int aside, int deep, BiPredicate<Integer, Integer> open) {
        Set<Long> reach = new HashSet<>();
        ArrayDeque<int[]> next = new ArrayDeque<>();
        next.add(new int[]{0, 0});
        reach.add(key(0, 0));
        while (!next.isEmpty()) {
            int[] at = next.poll();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = at[0] + d[0], in = at[1] + d[1];
                if (Math.abs(a) > ASIDE || in < 0 || in > DEEP || reach.contains(key(a, in)) || !open.test(a, in)) continue;
                reach.add(key(a, in));
                next.add(new int[]{a, in});
            }
        }
        List<int[]> out = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        for (int pass = 0; pass < 2; pass++) for (int in = 0; in <= DEEP; in += pass == 0 ? deep : 1) for (int k = 0; k <= 2 * ASIDE; k++) {
            int a = (k + 1) / 2 * (k % 2 == 0 ? -1 : 1);
            if (out.size() >= n) return out;
            if (pass == 0 && a % aside != 0 || !reach.contains(key(a, in)) || !used.add(key(a, in))) continue;
            out.add(new int[]{a, in});
        }
        return out;
    }

    private static long key(int a, int in) {
        return a * 1000L + in;
    }

    /** How far somebody is from the {@code i}th place. */
    public interface Far {
        double of(UUID who, int i);
    }

    /**
     * Who stands where: everybody keeps their place, and a place further forward that is free goes to the nearest of those
     * behind it, and theirs to the next.
     */
    public static Map<UUID, Integer> take(List<UUID> who, Map<UUID, Integer> had, Far far) {
        Map<Integer, UUID> at = new HashMap<>();
        List<UUID> free = new ArrayList<>();
        for (UUID id : who) if (!had.containsKey(id) || at.putIfAbsent(had.get(id), id) != null) free.add(id);
        Map<UUID, Integer> out = new HashMap<>();
        for (int i = 0; i < who.size(); i++) {
            UUID here = at.remove(i);
            if (here == null) {
                int place = i;
                List<UUID> behind = new ArrayList<>(free);
                behind.addAll(at.values());
                here = behind.stream().min(java.util.Comparator.<UUID>comparingDouble(id -> far.of(id, place)).thenComparing(id -> id)).orElseThrow();
                if (!free.remove(here)) at.values().remove(here);
            }
            out.put(here, i);
        }
        return out;
    }
}
