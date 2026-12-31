package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Where everything on the card for a star goes, in the thin style's fine pixels: kept apart from the drawing so that a test can lay it out
 * with the longest names and see that no words leave their room or cross. {@code width} says how long some words are.
 */
public final class StarCardPlan {
    /** The margin, the room between the bars, how high a line of words is, a button and a tag. */
    public static final double EDGE = 9, GAP = 12, LINE = 9, BUTTON_H = 14, TAG_H = 23;
    /** The widest window that gets the short words and the bars with no line under them, as on a phone. */
    public static final double SMALL = 760;

    /** Words, where they start and how much room they have. */
    public record Line(String text, double x, double y, double w, double room) {}

    /** A tag in the picture and the way it is about. */
    public record Tag(int way, double x, double y, double w, double h) {}

    public final double w, h;
    public final boolean small;
    private final ToDoubleFunction<String> width;

    public StarCardPlan(double w, double h, ToDoubleFunction<String> width) {
        this.w = w;
        this.h = h;
        this.width = width;
        small = w < SMALL;
    }

    // ---- the top corners ----------------------------------------------------------------------------------------------------

    /** The three lines at the left: the star's name (in the title face, {@code title} long), who holds it, and what winning it brings. */
    public List<Line> head(String star, double title, String of, String win, double standing) {
        return List.of(new Line(star, EDGE, 8, title, w - 2 * EDGE - standing - GAP), line(of, EDGE, 21, w - 2 * EDGE - standing - GAP), line(win, EDGE, 33, w - 2 * EDGE - (small ? words : standing) - GAP));
    }

    /** The two lines at the right about the standing; {@code icon} is the room of the face before the first. */
    public List<Line> standing(String band, String of) {
        return List.of(right(band, 9), right(of, 22));
    }

    // ---- the bars -----------------------------------------------------------------------------------------------------------

    /** Where the row of bars begins, and the top of the dark they stand on. */
    public double bars() { return h - (small ? 68 : 66); }

    public double foot() { return bars() - (small ? 8 : 20); }

    /** How wide a way's column is, and where it starts. */
    public double column() { return (w - 2 * EDGE - 2 * GAP) / 3; }

    public double left(int way) { return EDGE + way * (column() + GAP); }

    /** A way's name after its icon, its number at the end, and in a large window the line under its bar. */
    public List<Line> way(int way, String name, String value, String hint) {
        double x = left(way), y = bars(), end = width.applyAsDouble(value);
        List<Line> out = new ArrayList<>(List.of(line(name, x + 12, y, column() - 12 - end - 4), new Line(value, x + column() - end, y, end, end)));
        if (!small) out.add(line(hint, x + 12, y + 12, column() - 12));
        return out;
    }

    /** The bar itself: where it starts, its height on the screen and how long it is. Names of one row take the same room. */
    public double[] track(int way, double longestName) {
        double x = left(way);
        if (small) return new double[]{x, bars() + 11, column()};
        return new double[]{x + 12 + longestName + 8, bars() + 2, column() - 12 - longestName - 8 - 22};
    }

    /** The line over the bars, in a large window. */
    public Line over(String text) { return line(text, EDGE, bars() - 15, w - 2 * EDGE - words - GAP); }

    // ---- what is pressed ----------------------------------------------------------------------------------------------------

    /** How long the two bare words at the right are, as they stand: one over the other in a small window, else side by side. */
    private double words;

    /** The places of the two bare words, back to the galaxy and on to the worlds. */
    public double[][] words(double back, double worlds) {
        words = small ? Math.max(back, worlds) : back + 16 + worlds;
        double y = small ? 36 : bars() - 15;
        return new double[][]{{w - EDGE - back, y}, small ? new double[]{w - EDGE - worlds, y + 13} : new double[]{w - EDGE - back - 16 - worlds, y}};
    }

    private double edge = 1e9;

    /** The places of the gold button and the plain one before it, which is 0 wide if there is none. */
    public double[][] buttons(double gold, double plain) {
        double y = h - (small ? 21 : 30), x = w - EDGE - gold, x2 = x - 8 - plain;
        edge = plain > 0 ? x2 : x;
        return new double[][]{{x, y}, {x2, y}};
    }

    /**
     * The words about the picked way, after its name in a large window: the first thing, then the second. In a small one they
     * run on over three rows, the last of them beside the buttons.
     */
    public List<Line> about(String name, String first, String second) {
        List<Line> out = new ArrayList<>();
        if (!small) {
            double x = EDGE + (name.isEmpty() ? 0 : width.applyAsDouble(name) + 8), room = Math.min(edge, w) - GAP;
            out.add(line(first, x, h - 33, room - x));
            out.add(line(second, EDGE, h - 20, room - EDGE));
            return out;
        }
        for (String s : new String[]{first, second}) {
            String rest = s;
            while (!rest.isEmpty()) {
                double room = out.size() < 2 ? w - 2 * EDGE : Math.min(edge, w) - GAP - EDGE;
                String row = row(rest, room);
                out.add(line(row, EDGE, h - 45 + 12 * out.size(), room));
                rest = rest.substring(row.length()).strip();
            }
        }
        return out;
    }

    /** As many of the words as go on one row. */
    private String row(String s, double room) {
        if (width.applyAsDouble(s) <= room) return s;
        int cut = -1;
        for (int i = s.indexOf(' '); i >= 0; i = s.indexOf(' ', i + 1)) {
            if (width.applyAsDouble(s.substring(0, i)) > room) break;
            cut = i;
        }
        return cut < 0 ? s : s.substring(0, cut);
    }

    // ---- the tags in the picture ----------------------------------------------------------------------------------------------

    /**
     * Where a way's tag goes: about a point in the picture, moved up or down clear of those already there and of the words round the
     * edge. Null if there is no room for it.
     */
    public Tag tag(int way, double x, double y, String over, String under, List<Tag> there) {
        double wide = Math.max(width.applyAsDouble(over), width.applyAsDouble(under)) + 8, top = small ? 63 : 46, low = foot() - TAG_H - 4;
        if (low < top) return null;
        double left = Math.round(Math.clamp(x - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide)));
        for (int tries = 0; tries < 60; tries++) {
            double down = Math.round(Math.clamp(y - TAG_H / 2 + (tries % 2 == 0 ? 1 : -1) * ((tries + 1) / 2) * 13, top, low));
            if (there.stream().noneMatch(t -> left < t.x + t.w + 3 && t.x < left + wide + 3 && down < t.y + t.h + 2 && t.y < down + TAG_H + 2)) return new Tag(way, left, down, wide, TAG_H);
        }
        return null;
    }

    private Line line(String s, double x, double y, double room) { return new Line(s, x, y, width.applyAsDouble(s), room); }

    private Line right(String s, double y) {
        double wide = width.applyAsDouble(s);
        return new Line(s, w - EDGE - wide, y, wide, w / 2);
    }
}
