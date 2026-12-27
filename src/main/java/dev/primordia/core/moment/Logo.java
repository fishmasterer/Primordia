package dev.primordia.core.moment;

import java.util.List;

import static dev.primordia.core.moment.Ease.clamp;
import static dev.primordia.core.moment.Ease.soft;

/**
 * The PRIMORDIA logo putting itself together at the end of an opening: its star grows, the letters come out of it to both
 * sides, the moon swings round into its place, and the sparkles light one by one. Places are in dots of the main menu's
 * {@code textures/gui/title/logo.png} (made by {@code tools/art/make_title_screen.py}), which it is cut from.
 */
public final class Logo {
    private Logo() {}

    public static final int WIDE = 101, HIGH = 30;
    /** The middle of the star. */
    public static final double STAR_X = 51.5, STAR_Y = 15.5;
    /** Seconds until all of it stands, and until the shine has crossed it. */
    public static final double WHOLE = 1.5, SHONE = 2.2;

    public enum Kind { LETTER, STAR, MOON, SPARK }

    /** One piece: its corner and size in the picture, and the second it begins to come. Drawn in the order of {@link #PIECES}. */
    public record Piece(Kind kind, int u, int v, int w, int h, double from) {}

    /** Where a piece is at a moment: how far from its place, how large round its own middle, and how strongly it shows. */
    public record Pose(double dx, double dy, double size, double shown) {}

    public static final List<Piece> PIECES = List.of(
            new Piece(Kind.LETTER, 7, 10, 9, 12, 0.60), new Piece(Kind.LETTER, 16, 10, 9, 12, 0.48), new Piece(Kind.LETTER, 25, 10, 8, 12, 0.36), new Piece(Kind.LETTER, 33, 10, 11, 12, 0.24),
            new Piece(Kind.LETTER, 59, 10, 9, 12, 0.24), new Piece(Kind.LETTER, 68, 10, 9, 12, 0.36), new Piece(Kind.LETTER, 77, 10, 8, 12, 0.48), new Piece(Kind.LETTER, 85, 10, 9, 12, 0.60),
            new Piece(Kind.STAR, 44, 9, 13, 14, 0), new Piece(Kind.STAR, 57, 11, 2, 12, 0), new Piece(Kind.MOON, 57, 7, 4, 4, 0.55),
            new Piece(Kind.SPARK, 19, 4, 3, 3, 0.90), new Piece(Kind.SPARK, 30, 3, 1, 1, 1.00), new Piece(Kind.SPARK, 79, 3, 3, 3, 1.05),
            new Piece(Kind.SPARK, 9, 7, 1, 1, 1.12), new Piece(Kind.SPARK, 70, 7, 1, 1, 1.18), new Piece(Kind.SPARK, 36, 6, 1, 1, 1.24), new Piece(Kind.SPARK, 91, 6, 1, 1, 1.30));

    /** A piece {@code x} seconds in. The star's size is round the star's middle, the others' round their own. */
    public static Pose pose(Piece p, double x) {
        double q = x - p.from;
        if (q <= 0) return new Pose(0, 0, 0, 0);
        return switch (p.kind) {
            case STAR -> new Pose(0, 0, springs(q / 0.45), 1);
            case LETTER -> {
                double k = springs(q / 0.40), side = STAR_X - (p.u + p.w / 2.0);
                yield new Pose(side * 0.45 * (1 - k), 5 * (1 - k), 1, clamp(q / 0.12));
            }
            case MOON -> {
                // Three quarters of a turn, over the star and round to where it stays.
                double left = 1 - soft(0, 0.75, q), at = Math.atan2(p.v + 2 - STAR_Y, p.u + 2 - STAR_X), r = Math.hypot(p.u + 2 - STAR_X, p.v + 2 - STAR_Y), a = at - left * 1.5 * Math.PI;
                yield new Pose(r * (Math.cos(a) - Math.cos(at)), r * (Math.sin(a) - Math.sin(at)), 1, clamp(q / 0.15));
            }
            case SPARK -> new Pose(0, 0, springs(q / 0.2), 0.75 + 0.25 * Math.cos((x - p.from) * 5));
        };
    }

    /** How strongly the shine lies on a column of the picture: a band that crosses once. */
    public static double shine(int column, double x) {
        double at = -12 + (WIDE + 24) * clamp((x - WHOLE) / (SHONE - WHOLE));
        return x <= WHOLE || x >= SHONE ? 0 : Math.max(0, 1 - Math.abs(column - at) / 9);
    }

    /** How strongly the line under it shows. */
    public static double line(double x) { return soft(1.1, 1.6, x); }

    /** 0 to 1, going a little past before it rests. */
    private static double springs(double k) {
        if (k >= 1) return 1;
        double a = k - 1;
        return 1 + 2.7 * a * a * a + 1.7 * a * a;
    }
}
