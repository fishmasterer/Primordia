package dev.primordia.core.nest;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * What a Nest's Scout brings: at most one lead each dawn, a place worth a visit (Nest system design, step 6). It never
 * brings DNA; you still go there and earn it. With a Scout at home a raid is seen sooner, and from which side.
 */
public final class NestScouting {
    private NestScouting() {}

    /** What a lead is about, in the order a Scout would tell of them. */
    public enum Kind { NEW_SPECIES, WAYMARK, FOSSIL, ALPHA, HERD }

    /** Something seen: {@code what} is the species' name, or "" for a fossil or a planet's Waymark. */
    public record Sight(Kind kind, String what, int x, int y, int z) {
        public double distance(double ox, double oz) { return Math.hypot(x + 0.5 - ox, z + 0.5 - oz); }

        /** "FOSSIL|x|y|z|name": how it is saved and sent. */
        public String line() { return kind + "|" + x + "|" + y + "|" + z + "|" + what; }

        /** Reads {@link #line}; empty for anything else. */
        public static Optional<Sight> parse(String s) {
            String[] p = s.split("\\|", 5);
            try {
                return p.length < 5 ? Optional.empty() : Optional.of(new Sight(Kind.valueOf(p[0]), p[4], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
    }

    /** Coming this close to a lead, in blocks across the ground, follows it. */
    public static final double FOLLOWED = 24;
    /** A Scout doesn't send you to within this of one of its last leads again. */
    public static final double SAME_PLACE = 48;
    /** How many past leads it remembers. */
    public static final int REMEMBERS = 8;
    /** Wild creatures of one kind near each other that make a herd worth telling of. */
    public static final int HERD = 4;
    /** With a Scout at home a raid is announced this many times earlier. */
    public static final int WARNING = 3;

    /** How far round the Nest a Scout sees, by its pips. */
    public static int range(int pips) {
        return 32 + 32 * Math.max(1, pips);
    }

    /**
     * The lead for this dawn: something new rather than the kind told last, then by {@link Kind} order, then the nearest.
     * Empty when nothing seen is a new place.
     */
    public static Optional<Sight> choose(List<Sight> seen, List<Sight> told, double x, double z) {
        Kind last = told.isEmpty() ? null : told.get(told.size() - 1).kind();
        return seen.stream().filter(s -> told.stream().noneMatch(t -> Math.hypot(t.x() - s.x(), t.z() - s.z()) < SAME_PLACE))
                .min(Comparator.<Sight>comparingInt(s -> s.kind() == last ? 1 : 0).thenComparing(Sight::kind).thenComparingDouble(s -> s.distance(x, z)));
    }
}
