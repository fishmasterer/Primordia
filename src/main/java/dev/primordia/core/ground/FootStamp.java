package dev.primordia.core.ground;

/**
 * The marks feet leave, as pixels: one shape for each kind of foot, turned to sixteen headings and in a few sizes, on one sheet.
 * A print is one piece of it, so its pixels stay on the ground's own grid whichever way the foot points.
 */
public final class FootStamp {
    private FootStamp() {}

    /** The kinds of foot, by the mark they leave. */
    public enum Kind {
        /** A pad and four toes. */ PAW,
        /** Two halves of a hoof. */ HOOF,
        /** Three long toes, and one behind. */ TALON,
        /** A round, heavy foot with blunt nails. */ PILLAR,
        /** Toes with skin between them. */ WEB,
        /** A small round point: insects and pegs. */ POINT;

        /** What a leg part's foot leaves. An add-on's leg this doesn't know gets a paw's. */
        public static Kind of(String part) {
            String id = part.substring(part.indexOf(':') + 1);
            if (has(id, "paddle", "flipper", "swimmer", "otter", "newt")) return WEB;
            if (has(id, "insect", "peg", "stilt", "crawler", "tentacle", "creepers", "skitter")) return POINT;
            if (has(id, "talon", "raptor", "strider", "strutter", "moa")) return TALON;
            if (has(id, "stout", "pillar", "armored", "treads", "brute")) return PILLAR;
            if (has(id, "fast", "browser", "centaur", "grazer")) return HOOF;
            return PAW;
        }

        private static boolean has(String id, String... words) {
            for (String w : words) if (id.contains(w)) return true;
            return false;
        }
    }

    public static final int HEADINGS = 16;
    /** The sizes on the sheet, in pixels from heel to toe. A bigger foot's print is the last of them, stretched. */
    public static final int[] SIZES = {3, 5, 7, 10, 14};
    /** Each print's square on the sheet, in pixels. */
    public static final int CELL = 16;
    public static final int SHEET_W = HEADINGS * CELL, SHEET_H = Kind.values().length * SIZES.length * CELL;

    /** Which of {@link #SIZES} is nearest a foot this many pixels long. */
    public static int size(double pixels) {
        int best = 0;
        for (int i = 1; i < SIZES.length; i++) if (Math.abs(SIZES[i] - pixels) < Math.abs(SIZES[best] - pixels)) best = i;
        return best;
    }

    /** The heading nearest a yaw in degrees, the way the game counts it. */
    public static int heading(double yaw) {
        return Math.floorMod((int) Math.round(yaw / 360 * HEADINGS), HEADINGS);
    }

    public static int column(int heading) { return heading * CELL; }

    public static int row(Kind kind, int size) { return (kind.ordinal() * SIZES.length + size) * CELL; }

    /** How deep the print is at a pixel of the sheet: 0 none, 1 its edge, 2 pressed in. */
    public static int depth(int x, int y) {
        int cell = y / CELL;
        Kind kind = Kind.values()[cell / SIZES.length];
        int size = SIZES[cell % SIZES.length];
        double turn = x / CELL * 2 * Math.PI / HEADINGS;
        // Yaw 0 looks along +z (down the sheet), and a quarter turn along -x. An odd size is centred on a pixel.
        double middle = CELL / 2.0 + (size % 2 == 0 ? 0 : 0.5);
        double px = x % CELL + 0.5 - middle, pz = y % CELL + 0.5 - middle;
        double ahead = -px * Math.sin(turn) + pz * Math.cos(turn), side = px * Math.cos(turn) + pz * Math.sin(turn);
        double in = inside(kind, side * 2 / size, ahead * 2 / size, size);
        return in <= 0 ? 0 : in * size / 2 < 0.75 ? 1 : 2;
    }

    /** How far inside the shape a point is (0 and less: outside), with the foot from -1 (heel) to 1 (toe). */
    private static double inside(Kind kind, double s, double a, int size) {
        double e = Math.abs(s);
        if (size <= 3) return switch (kind) { // too small for toes
            case HOOF, POINT -> round(s, a, 0, 0, 0.7, 0.8);
            case TALON -> Math.max(bar(s, a, 0, -1, 0, 1, 0.3), bar(e, a, 0, 0, 0.8, 0.8, 0.3));
            default -> round(s, a, 0, 0, 1, 1);
        };
        return switch (kind) {
            case PAW -> Math.max(round(s, a, 0, -0.35, 0.62, 0.5), Math.max(round(e, a, 0.24, 0.62, 0.2, 0.32), round(e, a, 0.66, 0.28, 0.2, 0.3)));
            case HOOF -> e < 0.14 && size > 5 ? 0 : round(e, a, 0.32, 0, 0.4, 0.95);
            case TALON -> Math.max(bar(s, a, 0, -0.8, 0, 0.82, 0.16), bar(e, a, 0, -0.35, 0.66, 0.5, 0.16));
            case PILLAR -> Math.max(round(s, a, 0, -0.08, 0.86, 0.86), Math.max(round(s, a, 0, 0.86, 0.2, 0.2), round(e, a, 0.52, 0.7, 0.2, 0.2)));
            case WEB -> a < -0.85 || a > 0.95 - 0.25 * Math.abs(Math.sin(e * 6)) ? 0 : (0.12 + (a + 0.85) * 0.46 - e) * 0.9;
            case POINT -> round(s, a, 0, 0, 0.45, 0.45);
        };
    }

    private static double round(double s, double a, double cs, double ca, double rs, double ra) {
        return (1 - Math.hypot((s - cs) / rs, (a - ca) / ra)) * Math.min(rs, ra);
    }

    /** A straight bar between two points. */
    private static double bar(double s, double a, double s0, double a0, double s1, double a1, double half) {
        double ds = s1 - s0, da = a1 - a0, t = Math.max(0, Math.min(1, ((s - s0) * ds + (a - a0) * da) / (ds * ds + da * da)));
        return half - Math.hypot(s - s0 - ds * t, a - a0 - da * t);
    }
}
