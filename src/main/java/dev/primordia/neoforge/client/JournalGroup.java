package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * What the Journal writes beside its picture: a gold heading with a few short lines under it. A group shows its first
 * {@link #brief} lines; the rest come when its heading is pressed, in the same column. So a page lists everything it knows here,
 * the most useful first, and the screen decides how much of it stands there at once.
 */
final class JournalGroup {
    /** A picture of nine by nine in front of a line. */
    interface Pic {
        void draw(GuiGraphics g, int x, int y);
    }

    /** One line: its words, a value at the right end or a small bar, and what a press on it does. */
    static final class Line {
        final String text;
        Pic pic;
        String value = "";
        int colour = JournalScreen.CREAM, valueColour = JournalScreen.BRIGHT;
        /** How full its bar is, or -1 for no bar. */
        double full = -1;
        int bar;
        Runnable go;
        List<String> tip;
        /** Words that go on over as many lines as they take, once the group is open. */
        boolean wraps;
        /** A smaller heading inside an open group. */
        boolean heading;
        /** The player's own note, typed here. */
        boolean note;
        /** Stands on the right half of the same line. */
        Line beside;

        Line(String text) { this.text = text; }

        Line icon(String name) { return pic((g, x, y) -> g.blitSprite(Tidepool.sprite("icon_" + name), x, y, 9, 9)); }

        Line pic(Pic p) { pic = p; return this; }

        Line value(String v) { value = v; return this; }

        Line value(String v, int c) { valueColour = c; return value(v); }

        Line colour(int c) { colour = c; return this; }

        /** Everything on the line in one colour. */
        Line all(int c) { valueColour = c; return colour(c); }

        Line full(double share, int c) { full = Math.max(0, Math.min(1, share)); bar = c; return this; }

        Line go(Runnable r) { go = r; return this; }

        Line tip(String... t) { tip = List.of(t); return this; }

        Line wraps() { wraps = true; return this; }

        Line beside(Line l) { beside = l; return this; }
    }

    /** What it is remembered by while its page is up. */
    final String id;
    final String title;
    /** Its name in the row of words of a small window. */
    String word;
    String value = "";
    int brief = 4;
    final List<Line> lines = new ArrayList<>();
    /** Pressing the heading does this, in place of showing more. */
    Runnable go;

    JournalGroup(String id, String title) {
        this.id = id;
        this.title = word = title;
    }

    JournalGroup word(String w) { word = w; return this; }

    JournalGroup value(String v) { value = v; return this; }

    JournalGroup brief(int n) { brief = n; return this; }

    JournalGroup go(Runnable r) { go = r; return this; }

    /** Adds a line and gives it back, to say more about it. */
    Line line(String text) {
        Line l = new Line(text);
        lines.add(l);
        return l;
    }

    Line line(String icon, String text, String value) { return line(text).icon(icon).value(value); }

    /** Words over several lines; nothing for empty ones. */
    Line words(String text) {
        Line l = new Line(text).wraps();
        if (!text.isEmpty()) lines.add(l);
        return l;
    }

    void heading(String text) {
        Line l = line(text);
        l.colour = JournalScreen.GOLD;
        l.heading = true;
    }

    /** Lines two by two, side by side. */
    void pairs(List<Line> all) {
        for (int i = 0; i < all.size(); i += 2) {
            Line l = all.get(i);
            if (i + 1 < all.size()) l.beside = all.get(i + 1);
            lines.add(l);
        }
    }

    boolean isEmpty() { return lines.isEmpty() && go == null; }

    /** How many lines of each group stand in a column with room for so many pixels: the longest give way first. */
    static int[] shown(List<JournalGroup> groups, int room, java.util.function.ToIntBiFunction<JournalGroup, Integer> tall) {
        int[] n = groups.stream().mapToInt(q -> Math.min(q.brief, q.lines.size())).toArray();
        while (true) {
            int all = 0, most = -1;
            for (int i = 0; i < n.length; i++) {
                all += tall.applyAsInt(groups.get(i), n[i]);
                if (n[i] > 0 && (most < 0 || n[i] >= n[most])) most = i;
            }
            if (all <= room || most < 0) return n;
            n[most]--;
        }
    }

    static List<JournalGroup> filled(Stream<JournalGroup> all) { return all.filter(q -> !q.isEmpty()).toList(); }
}
