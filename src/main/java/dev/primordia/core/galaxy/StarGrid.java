package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Stars by where they are, so that finding those near a place doesn't look at the whole galaxy. Never changes once made. */
final class StarGrid {
    private static final double CELL = 32;

    private final List<Star> stars;
    private final double left, top;
    private final int wide, tall;
    /** The stars of cell c, as places in the list, are {@code in[from[c]]} up to {@code in[from[c + 1]]}. */
    private final int[] from, in;

    StarGrid(List<Star> stars) {
        this.stars = stars;
        double x0 = 0, y0 = 0, x1 = 0, y1 = 0;
        for (Star s : stars) {
            x0 = Math.min(x0, s.x());
            y0 = Math.min(y0, s.y());
            x1 = Math.max(x1, s.x());
            y1 = Math.max(y1, s.y());
        }
        left = x0;
        top = y0;
        wide = (int) ((x1 - x0) / CELL) + 1;
        tall = (int) ((y1 - y0) / CELL) + 1;
        from = new int[wide * tall + 1];
        for (Star s : stars) from[cell(s) + 1]++;
        for (int i = 1; i < from.length; i++) from[i] += from[i - 1];
        in = new int[stars.size()];
        int[] next = from.clone();
        for (int i = 0; i < stars.size(); i++) in[next[cell(stars.get(i))]++] = i;
    }

    private int cell(Star s) {
        return (int) ((s.y() - top) / CELL) * wide + (int) ((s.x() - left) / CELL);
    }

    List<Star> near(double x, double y, double far) {
        int c0 = at(x - far - left, wide), c1 = at(x + far - left, wide), r0 = at(y - far - top, tall), r1 = at(y + far - top, tall);
        int[] found = new int[16];
        int n = 0;
        for (int r = r0; r <= r1; r++) for (int i = from[r * wide + c0]; i < from[r * wide + c1 + 1]; i++) {
            Star s = stars.get(in[i]);
            double dx = s.x() - x, dy = s.y() - y;
            if (Math.sqrt(dx * dx + dy * dy) > far) continue; // as Star.distance has it, to the last digit
            if (n == found.length) found = Arrays.copyOf(found, n * 2);
            found[n++] = in[i];
        }
        Arrays.sort(found, 0, n);
        List<Star> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(stars.get(found[i]));
        return out;
    }

    private static int at(double d, int cells) {
        return (int) Math.max(0, Math.min(cells - 1, Math.floor(d / CELL)));
    }
}
