package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Whose space is where on the galaxy map: every star an empire holds lends the space round it, stars near each other
 * run together, and where two empires meet the border lies midway. Pure, and slow enough over a whole galaxy to be
 * worked out on another thread.
 */
public final class EmpireSpace {
    /** How far a lone star's space goes. */
    public static final double REACH = 7.5;
    /** How softly the space of stars near each other runs together, and how far off a star still counts. */
    private static final double SOFT = 2.1, FAR = 14;
    /** How far outside a border its glow is seen. */
    private static final double GLOW = 0.8;

    /** A star someone holds: where, and the number of whoever it is. */
    public record Held(double x, double y, int who) {}

    private final Map<Long, List<Held>> cells = new HashMap<>();
    private final boolean empty;

    public EmpireSpace(List<Held> stars) {
        empty = stars.isEmpty();
        for (Held s : stars) cells.computeIfAbsent(cell(s.x, s.y, 0, 0), k -> new ArrayList<>()).add(s);
    }

    private static long cell(double x, double y, int di, int dj) {
        return (long) ((int) Math.floor(x / FAR) + di) << 32 ^ (int) Math.floor(y / FAR) + dj & 0xFFFFFFFFL;
    }

    /** What the stars round a place add up to for each empire there. */
    private final class Sums {
        final int[] who = new int[64];
        final double[] sum = new double[64];
        final List<List<Held>> near = new ArrayList<>(9);
        long at = Long.MIN_VALUE;
        int n;

        void at(double x, double y) {
            n = 0;
            long here = cell(x, y, 0, 0);
            if (here != at) {
                at = here;
                near.clear();
                for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                    List<Held> l = cells.get(cell(x, y, i, j));
                    if (l != null) near.add(l);
                }
            }
            for (List<Held> l : near) for (Held s : l) {
                double dx = s.x - x, dy = s.y - y, d = dx * dx + dy * dy;
                if (d >= FAR * FAR) continue;
                int i = 0;
                while (i < n && who[i] != s.who) i++;
                if (i == who.length) continue;
                if (i == n) {
                    who[n] = s.who;
                    sum[n++] = 0;
                }
                sum[i] += Math.exp(-Math.sqrt(d) / SOFT);
            }
        }

        /** Which of them is strongest here, or -1. */
        int most() {
            int best = -1;
            for (int i = 0; i < n; i++) if (best < 0 || sum[i] > sum[best]) best = i;
            return best;
        }

        /** How far inside its own border the i-th is here; less than 0 outside it. */
        double inside(int i) {
            double rival = 0;
            for (int k = 0; k < n; k++) if (k != i) rival = Math.max(rival, sum[k]);
            double in = REACH + SOFT * Math.log(sum[i]);
            return rival > 0 ? Math.min(in, SOFT * Math.log(sum[i] / rival) / 2) : in;
        }
    }

    /** Whose space a place is in, or -1. */
    public int at(double x, double y) {
        Sums s = new Sums();
        s.at(x, y);
        int m = s.most();
        return m >= 0 && s.inside(m) >= 0 ? s.who[m] : -1;
    }

    /** How far inside {@code who}'s border a place is; less than 0 outside it. */
    public double inside(int who, double x, double y) {
        Sums s = new Sums();
        s.at(x, y);
        for (int i = 0; i < s.n; i++) if (s.who[i] == who) return s.inside(i);
        return -FAR;
    }

    /**
     * A square of the disc painted with it, {@code n} by {@code n}, 0xAARRGGBB: each empire's colour, thick at its border
     * and thin in the middle.
     *
     * @param colours each empire's colour, by its number
     */
    public int[] paint(double cx, double cy, double half, int n, int[] colours) {
        int[] out = new int[n * n];
        if (empty) return out;
        Sums s = new Sums();
        double cell = 2 * half / n;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            s.at(cx - half + (i + 0.5) * cell, cy - half + (j + 0.5) * cell);
            int m = s.most();
            if (m < 0) continue;
            double in = s.inside(m), k = in < -GLOW ? 0 : in < 0 ? 0.3 * (1 + in / GLOW) : 0.2 + 0.38 * Math.exp(-Math.pow(in / 1.5, 1.2));
            // Even where it is clear it has its colour, or its edge would be drawn dark.
            out[j * n + i] = (int) (255 * k) << 24 | colours[s.who[m]] & 0xFFFFFF;
        }
        return out;
    }

    /** Borders as short lines: four numbers each, and whose it is. */
    public record Lines(float[] at, int[] who) {
        public int size() { return who.length; }
    }

    /** How far inside the true border its line is drawn, so that two empires' lines lie side by side. */
    private static final double INSET = 0.14;

    /** The borders in a square of the disc, worked out on a grid of {@code n} by {@code n}. */
    public Lines borders(double cx, double cy, double half, int n) {
        List<float[]> lines = new ArrayList<>();
        List<Integer> whose = new ArrayList<>();
        if (!empty) {
            double cell = 2 * half / n;
            Sums s = new Sums();
            int[][] own = new int[2][n + 1];
            for (int j = 0; j <= n; j++) {
                int[] here = own[j & 1], above = own[j + 1 & 1];
                for (int i = 0; i <= n; i++) {
                    s.at(cx - half + i * cell, cy - half + j * cell);
                    int m = s.most();
                    here[i] = m >= 0 && s.inside(m) >= INSET ? s.who[m] : -1;
                    if (i == 0 || j == 0) continue;
                    int[] four = {above[i - 1], above[i], here[i], here[i - 1]};
                    if (four[0] == four[1] && four[1] == four[2] && four[2] == four[3]) continue;
                    for (int c = 0; c < 4; c++) {
                        boolean told = four[c] < 0;
                        for (int b = 0; b < c; b++) told |= four[b] == four[c];
                        if (!told) cross(four[c], cx - half + (i - 1) * cell, cy - half + (j - 1) * cell, cell, lines, whose);
                    }
                }
            }
        }
        float[] at = new float[lines.size() * 4];
        for (int i = 0; i < lines.size(); i++) System.arraycopy(lines.get(i), 0, at, i * 4, 4);
        return new Lines(at, whose.stream().mapToInt(Integer::intValue).toArray());
    }

    /** One empire's border across one square of the grid. */
    private void cross(int who, double x, double y, double cell, List<float[]> lines, List<Integer> whose) {
        double[][] p = {{x, y}, {x + cell, y}, {x + cell, y + cell}, {x, y + cell}};
        double[] v = new double[4];
        for (int c = 0; c < 4; c++) v[c] = inside(who, p[c][0], p[c][1]) - INSET;
        List<float[]> cuts = new ArrayList<>(4);
        for (int c = 0; c < 4; c++) {
            int d = c + 1 & 3;
            if (v[c] >= 0 == v[d] >= 0) continue;
            double k = v[c] / (v[c] - v[d]);
            cuts.add(new float[]{(float) (p[c][0] + (p[d][0] - p[c][0]) * k), (float) (p[c][1] + (p[d][1] - p[c][1]) * k)});
        }
        for (int c = 0; c + 1 < cuts.size(); c += 2) {
            lines.add(new float[]{cuts.get(c)[0], cuts.get(c)[1], cuts.get(c + 1)[0], cuts.get(c + 1)[1]});
            whose.add(who);
        }
    }
}
