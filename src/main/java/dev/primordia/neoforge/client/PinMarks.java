package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the marks of your own places on the planets' globes, the same on the galaxy map and in flight ({@link GlobePin}). */
final class PinMarks {
    /** How wide and tall a mark is, and how far over its spot its middle is. */
    static final int SIZE = 7, OVER = 7;
    private static final int INK = 0x0A1424;
    private static final String[][] SHAPES = { // by GlobePin.Kind
            {"...#...", "..###..", "..###..", "..###..", ".#####.", "##.#.##", "#.....#"}, // a ship on its pad
            {"#.#.#.#", "#######", ".#####.", ".#####.", ".##.##.", ".##.##.", "###.###"}, // a town's hall
            {"...#...", "..###..", ".#####.", "#######", ".#####.", ".##.##.", ".##.##."}, // a house
            {"...#...", "..###..", ".##.##.", "##...##", ".##.##.", "..###..", "...#..."}, // a gem
    };
    private static final int[] COLOURS = {0xFFFFFF, 0xFFD877, 0x7FE3D4, 0xE6A8FF};

    private PinMarks() {}

    /** A mark ready to draw: where its spot is on the screen, and where the mark went so that none lies on another. */
    record Mark(GlobePin.Kind kind, int x, int y, int atX, int atY) {
        boolean under(double mx, double my) {
            return Math.abs(mx - atX) <= 4.5 && Math.abs(my - atY) <= 4.5;
        }
    }

    static Map<String, List<GlobePin>> read(CompoundTag t) {
        Map<String, List<GlobePin>> out = new HashMap<>();
        for (String id : t.getAllKeys()) out.put(id, GlobePin.unpack(t.getIntArray(id)).stream().sorted(Comparator.comparing(GlobePin::kind)).toList());
        return out;
    }

    /** Places a mark over a spot, beside those there already. */
    static void place(List<Mark> marks, GlobePin.Kind kind, double x, double y) {
        int sx = (int) Math.round(x), sy = (int) Math.round(y);
        for (int k : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            int ax = sx + k * (SIZE + 2), ay = sy - OVER;
            if (marks.stream().anyMatch(m -> Math.abs(m.atX - ax) < SIZE + 2 && Math.abs(m.atY - ay) < SIZE + 2)) continue;
            marks.add(new Mark(kind, sx, sy, ax, ay));
            return;
        }
        // So many in one place that they can't all be told apart: those that matter most are there.
    }

    /** Draws them, the ones that matter most last and so on top. */
    static void draw(GuiGraphics g, List<Mark> marks, double k) {
        int a = (int) (255 * Math.max(0, Math.min(1, k)));
        if (a < 8) return;
        for (Mark m : marks) { // what each stands on, under them all
            g.fill(m.x - 1, m.y - 1, m.x + 2, m.y + 2, a << 24 | INK);
            g.fill(m.x, m.y, m.x + 1, m.y + 1, a << 24 | COLOURS[m.kind.ordinal()]);
        }
        for (Mark m : new ArrayList<>(marks).reversed()) shape(g, m.kind, m.atX - SIZE / 2, m.atY - SIZE / 2, a);
    }

    /** One mark by itself, its top left corner at a place. */
    static void shape(GuiGraphics g, GlobePin.Kind kind, int x, int y, int alpha) {
        String[] rows = SHAPES[kind.ordinal()];
        for (int j = -1; j <= SIZE; j++) for (int i = -1; i <= SIZE; i++) {
            boolean own = set(rows, i, j), rim = false; // a dark rim, so it shows on any ground
            for (int k = 0; k < 9 && !own; k++) rim |= set(rows, i + k % 3 - 1, j + k / 3 - 1);
            if (own || rim) g.fill(x + i, y + j, x + i + 1, y + j + 1, alpha << 24 | (own ? COLOURS[kind.ordinal()] : INK));
        }
    }

    private static boolean set(String[] rows, int i, int j) {
        return i >= 0 && j >= 0 && i < SIZE && j < SIZE && rows[j].charAt(i) == '#';
    }

    /** What a kind of place is called, {@code n} of them. */
    static String name(GlobePin.Kind kind, int n) {
        String key = "voyage.pin." + kind.name().toLowerCase(java.util.Locale.ROOT);
        return n == 1 ? Tidepool.tr(key) : Tidepool.tr(key + "s", n);
    }
}
