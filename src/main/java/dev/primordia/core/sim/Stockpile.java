package dev.primordia.core.sim;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * A group's shared stores: one whole amount per {@link Resource}, each between zero and a cap. Immutable; every
 * change returns a new stockpile. Spending several resources at once is all or nothing ({@link #take}).
 */
public final class Stockpile {
    /** Cap for a new group's stores; buildings will raise it later. */
    public static final long DEFAULT_CAP = 1_000;
    public static final Stockpile EMPTY = new Stockpile(new long[Resource.values().length], DEFAULT_CAP);

    private final long[] amounts;
    private final long cap;

    private Stockpile(long[] amounts, long cap) {
        this.amounts = amounts;
        this.cap = Math.max(0, cap);
    }

    /** From saved amounts. Unknown or missing resources are zero; amounts are clamped to the cap. */
    public static Stockpile of(Map<Resource, Long> amounts, long cap) {
        long[] a = new long[Resource.values().length];
        long c = Math.max(0, cap);
        for (var e : amounts.entrySet()) a[e.getKey().ordinal()] = clamp(e.getValue(), c);
        return new Stockpile(a, c);
    }

    private static long clamp(long v, long cap) {
        return Math.max(0, Math.min(cap, v));
    }

    public long amount(Resource r) {
        return amounts[r.ordinal()];
    }

    public long cap() {
        return cap;
    }

    public Stockpile withCap(long newCap) {
        long c = Math.max(0, newCap);
        long[] a = amounts.clone();
        for (int i = 0; i < a.length; i++) a[i] = clamp(a[i], c);
        return new Stockpile(a, c);
    }

    /** Adds (or, with a negative amount, removes) up to the cap and down to zero. */
    public Stockpile add(Resource r, long n) {
        long[] a = amounts.clone();
        a[r.ordinal()] = clamp(a[r.ordinal()] + n, cap);
        return new Stockpile(a, cap);
    }

    public boolean has(Map<Resource, Long> cost) {
        for (var e : cost.entrySet()) if (amount(e.getKey()) < e.getValue()) return false;
        return true;
    }

    /** Spends all of {@code cost}, or nothing if any part of it is short. */
    public Optional<Stockpile> take(Map<Resource, Long> cost) {
        if (!has(cost)) return Optional.empty();
        long[] a = amounts.clone();
        for (var e : cost.entrySet()) a[e.getKey().ordinal()] -= Math.max(0, e.getValue());
        return Optional.of(new Stockpile(a, cap));
    }

    /** Both stockpiles together, under the larger cap (used when one group absorbs another). */
    public Stockpile plus(Stockpile other) {
        long c = Math.max(cap, other.cap);
        long[] a = new long[amounts.length];
        for (int i = 0; i < a.length; i++) a[i] = clamp(amounts[i] + other.amounts[i], c);
        return new Stockpile(a, c);
    }

    public Map<Resource, Long> asMap() {
        Map<Resource, Long> m = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) m.put(r, amounts[r.ordinal()]);
        return m;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Stockpile s && s.cap == cap && Arrays.equals(s.amounts, amounts);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(amounts) + Long.hashCode(cap);
    }

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (Resource r : Resource.values()) {
            if (!b.isEmpty()) b.append(", ");
            b.append(r.id()).append(' ').append(amount(r));
        }
        return b.append(" (cap ").append(cap).append(')').toString();
    }
}
