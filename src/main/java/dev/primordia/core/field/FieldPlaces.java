package dev.primordia.core.field;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Who stands on a battlefield and who waits (docs/battlefields.md, "Places and reserves"). An army of any size is a list of numbers; only so
 * many have a body at once, and the rest come in waves as those fall. As in Bannerlord. Pure.
 */
public final class FieldPlaces {
    private FieldPlaces() {}

    /** Places on one field, both sides together, unless the server says otherwise, and the least and most it may say. */
    public static final int USUAL = 200, LEAST = 100, MOST = 400;
    /** Places on all the fields of a server together. */
    public static final int SERVER = 400;
    /** The most of a field's places one side gets while the other could fill more. */
    public static final double SHARE = 0.75;
    /** A wave comes once so much of the number a side began with is gone, and is that many. */
    public static final double WAVE = 0.5;
    /** Ticks between two looks at whether a wave is due. */
    public static final int LOOK = 60;

    /** The places a new battle gets while others hold {@code taken}; 0 when there are too few left for one. */
    public static int free(int usual, int taken) {
        int left = Math.min(Math.max(LEAST, Math.min(MOST, usual)), SERVER - taken);
        return left < LEAST ? 0 : left;
    }

    /** How many of two sides stand on the field at first: by their size, {@link #SHARE} at most, and what a small side can't fill goes to the other. */
    public static int[] sides(int one, int two, int places) {
        if (one + two <= places) return new int[]{one, two};
        int most = (int) (places * SHARE);
        int a = Math.max(places - most, Math.min(most, (int) Math.round((double) places * one / (one + two))));
        a = Math.min(one, a);
        int b = Math.min(two, places - a);
        return new int[]{Math.min(one, places - b), b};
    }

    /** Places of one side shared between the parties in it by their size: none gets more than it can fill, and none goes to waste. */
    public static int[] parties(int[] sizes, int places) {
        int all = IntStream.of(sizes).sum(), left = Math.min(all, places);
        int[] out = new int[sizes.length];
        if (left == all) return sizes.clone();
        for (int i = 0; i < sizes.length; i++) out[i] = (int) ((long) left * sizes[i] / all);
        long given = left;
        // What rounding left over goes to those it cost the most.
        List<Integer> order = new ArrayList<>(IntStream.range(0, sizes.length).boxed().toList());
        order.sort(Comparator.comparingLong(i -> -(given * sizes[i] % all)));
        int spare = left - IntStream.of(out).sum();
        for (int i : order) if (spare > 0) {
            out[i]++;
            spare--;
        }
        return out;
    }

    /**
     * How many of each stack go when only {@code places} may: the highest tiers first, and those alike in step with their number.
     *
     * @param tiers  each stack's tier
     * @param counts how many of it could go
     */
    public static int[] first(int[] tiers, int[] counts, int places) {
        int[] out = new int[counts.length];
        int left = places;
        for (int tier : IntStream.of(tiers).distinct().boxed().sorted(Comparator.reverseOrder()).toList()) {
            int[] who = IntStream.range(0, tiers.length).filter(i -> tiers[i] == tier).toArray();
            int[] go = parties(IntStream.of(who).map(i -> counts[i]).toArray(), left);
            for (int k = 0; k < who.length; k++) {
                out[who[k]] = go[k];
                left -= go[k];
            }
        }
        return out;
    }

    /**
     * How many come in now.
     *
     * @param began   how many of the side stood on the field at first
     * @param stand   how many do now
     * @param waiting how many are left to come
     */
    public static int wave(int began, int stand, int waiting) {
        int wave = (int) Math.ceil(began * WAVE);
        return waiting <= 0 || began - stand < wave ? 0 : Math.min(waiting, began - stand);
    }
}
