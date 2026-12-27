package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.List;

/** The short moments of the Creature stage: how each goes over its seconds, and which of them a player has seen in which world. */
public final class Staged {
    private Staged() {}

    public enum Kind {
        /** A new body, out of the editor. The only one that takes the controls. */ BODY(3.6),
        /** The first of a wild species. */ MEETING(4),
        /** An alpha, and an apex. */ ALPHA(4), APEX(5),
        /** A new brain level. */ LEVEL(3.2);

        /** Seconds, the first time in a world. */
        public final double full;

        Kind(double full) { this.full = full; }
    }

    /** Seconds each takes after the first time. */
    public static final double SHORT = 1.6;
    /** The most entries remembered; the oldest go first. */
    public static final int MOST = 1500;

    public static double length(Kind kind, boolean full) { return full ? kind.full : SHORT; }

    /** How much of the view a moment that leaves the controls alone takes, 0 to 0.5: more would feel like losing them. */
    public static double pull(double t, double length) {
        return 0.5 * Ease.soft(0, 0.9, t) * (1 - Ease.soft(length - 1.2, length - 0.1, t));
    }

    /** How strongly words and shade show, 0 to 1. */
    public static double shown(double t, double length) {
        return Ease.soft(0, 0.3, t) * (1 - Ease.soft(length - 0.6, length - 0.05, t));
    }

    /** As much of a name as has been written. */
    public static String written(String name, double t, boolean full) {
        int all = name.codePointCount(0, name.length()), n = (int) Math.ceil(all * Ease.line(0.25, full ? 1.8 : 0.7, t));
        return name.substring(0, name.offsetByCodePoints(0, Math.min(all, n)));
    }

    /** Where the view stands while a new body is shown: degrees round from its front, and how near, 1 to 0.82. */
    public static double round(double t) { return Ease.mix(38, -14, Ease.soft(0, Kind.BODY.full, t)); }

    public static double near(double t) { return Ease.mix(1, 0.82, Ease.soft(0, Kind.BODY.full, t)); }

    /** How far a roar's wind has come, in blocks, and how strong it still is there, 0 to 1. */
    public static double gust(double t) { return 22 * Ease.line(0, 1.6, t); }

    public static double gusts(double t) { return t < 0 ? 0 : 1 - Ease.soft(1.2, 2.6, t); }

    // ---- what was seen --------------------------------------------------------------------------------------------

    /** One thing seen in one world. The world's name isn't kept, only a number made of it. */
    public static String entry(String world, String what) { return Integer.toHexString(world.hashCode()) + ":" + Integer.toHexString(what.hashCode()); }

    /** The list with one more, or the same list if it is there already. */
    public static List<String> with(List<String> seen, String entry) {
        if (seen.contains(entry)) return seen;
        List<String> out = new ArrayList<>(seen);
        out.add(entry);
        return List.copyOf(out.size() > MOST ? out.subList(out.size() - MOST, out.size()) : out);
    }
}
