package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.tribe.CampPlan;

/**
 * What a headquarters is drawn with (docs/headquarters.md): boxes, walls that lean in, and blades, which are long curved
 * tapering pieces. Everything goes into a {@link CityBuilder.Plan}, so a capital is laid as any other city is. Pure.
 */
final class Mason {
    /** What a spot is made of. */
    interface Mix {
        String at(int x, int y, int z);
    }

    final CityBuilder.Plan p;

    Mason(CityBuilder.Plan p) {
        this.p = p;
    }

    static double chance(int x, int y, int z, int salt) {
        return CampPlan.h(x, y, z, salt);
    }

    void set(int x, int y, int z, String b) {
        p.set(x, y, z, b);
    }

    void set(int x, int y, int z, Mix m) {
        p.set(x, y, z, m.at(x, y, z));
    }

    String get(int x, int y, int z) {
        return p.get(x, y, z);
    }

    boolean empty(int x, int y, int z) {
        String b = p.get(x, y, z);
        return b == null || b.equals("air");
    }

    void box(int x0, int y0, int z0, int x1, int y1, int z1, Mix m) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                for (int y = y0; y <= y1; y++) p.set(x, y, z, m.at(x, y, z));
    }

    void box(int x0, int y0, int z0, int x1, int y1, int z1, String b) {
        box(x0, y0, z0, x1, y1, z1, (x, y, z) -> b);
    }

    void air(int x0, int y0, int z0, int x1, int y1, int z1) {
        box(x0, y0, z0, x1, y1, z1, "air");
    }

    /** How a wall that leans in is cut and dressed: one block in for every {@code lean} up, a rib every {@code gap} along it. */
    record Lean(int lean, int gap, Mix wall, Mix rib) {
        int in(int y) {
            return y / lean;
        }
    }

    /**
     * A solid block of masonry from {@code y0} up to {@code y1}, leaning in on each side whose letter is in {@code sides}
     * (n, s, e, w), with ribs that stand one out of it. Its inside is {@code core}, or open where that is null and it is {@code thick} walled.
     */
    void mass(int x0, int z0, int x1, int z1, int y0, int y1, String sides, Lean l, Mix core, int thick) {
        boolean n = sides.contains("n"), s = sides.contains("s"), e = sides.contains("e"), w = sides.contains("w");
        for (int y = y0; y <= y1; y++) {
            int in = l.in(y - y0), ax = x0 + (w ? in : 0), bx = x1 - (e ? in : 0), az = z0 + (n ? in : 0), bz = z1 - (s ? in : 0);
            for (int x = ax; x <= bx; x++)
                for (int z = az; z <= bz; z++) {
                    int deep = Math.min(Math.min(x - ax, bx - x), Math.min(z - az, bz - z));
                    if (deep == 0) p.set(x, y, z, l.wall.at(x, y, z));
                    else if (core != null) p.set(x, y, z, core.at(x, y, z));
                    else if (deep < thick) p.set(x, y, z, l.wall.at(x, y, z));
                    else p.set(x, y, z, "air");
                }
            if (l.gap <= 0) continue;
            for (int x = ax; x <= bx; x++) {
                if (!rib(x, x0, x1, l.gap)) continue;
                if (n) p.set(x, y, az - 1, l.rib.at(x, y, az - 1));
                if (s) p.set(x, y, bz + 1, l.rib.at(x, y, bz + 1));
            }
            for (int z = az; z <= bz; z++) {
                if (!rib(z, z0, z1, l.gap)) continue;
                if (w) p.set(ax - 1, y, z, l.rib.at(ax - 1, y, z));
                if (e) p.set(bx + 1, y, z, l.rib.at(bx + 1, y, z));
            }
        }
    }

    /** Ribs are counted from the middle of a wall, so both halves of it are alike. */
    static boolean rib(int at, int from, int to, int gap) {
        int two = 2 * at - from - to;
        return Math.floorMod(Math.abs(two) + gap, 2 * gap) < 2;
    }

    /**
     * A blade: it follows a curve through four points (a Bezier's), {@code wide} across at its foot and {@code tip} at its
     * end, and {@code thick} through. The side its curve bends to is honed.
     *
     * @param alongX whether it stands in the plane of x and y, at {@code at} on z; else in that of z and y, at {@code at} on x
     */
    void blade(boolean alongX, int at, double[] a, double[] b, double[] c, double[] d, double wide, double tip, double thick, Mix body, String edge) {
        int n = 240;
        double[][] q = new double[n + 1][4];
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, u = 1 - t;
            for (int k = 0; k < 2; k++) {
                q[i][k] = u * u * u * a[k] + 3 * u * u * t * b[k] + 3 * u * t * t * c[k] + t * t * t * d[k];
                q[i][k + 2] = 3 * u * u * (b[k] - a[k]) + 6 * u * t * (c[k] - b[k]) + 3 * t * t * (d[k] - c[k]);
            }
        }
        double bend = (b[0] - a[0]) * (d[1] - a[1]) - (b[1] - a[1]) * (d[0] - a[0]) > 0 ? -1 : 1;
        double lo = 1e9, hi = -1e9, low = 1e9, high = -1e9;
        for (double[] s : q) {
            lo = Math.min(lo, s[0]);
            hi = Math.max(hi, s[0]);
            low = Math.min(low, s[1]);
            high = Math.max(high, s[1]);
        }
        for (int h = (int) Math.floor(lo - wide); h <= hi + wide; h++)
            for (int y = (int) Math.floor(low); y <= Math.ceil(high); y++) {
                double best = 1e9;
                int near = 0;
                for (int i = 0; i <= n; i++) {
                    double dd = (q[i][0] - h) * (q[i][0] - h) + (q[i][1] - y) * (q[i][1] - y);
                    if (dd < best) {
                        best = dd;
                        near = i;
                    }
                }
                double t = near / (double) n, half = (wide + (tip - wide) * t) / 2, far = Math.sqrt(best);
                if (far > Math.max(half, 0.55)) continue;
                double side = ((h - q[near][0]) * q[near][3] - (y - q[near][1]) * q[near][2]) * bend;
                boolean honed = edge != null && side >= 0 && far > half - 1.15;
                int th = Math.max(0, (int) Math.round((thick * (1 - 0.55 * t) - 1) / 2));
                if (honed) th = Math.max(0, th - 1);
                for (int o = -th; o <= th; o++) {
                    int x = alongX ? h : at + o, z = alongX ? at + o : h;
                    p.set(x, y, z, honed ? edge : body.at(x, y, z));
                }
            }
    }

    /** A flight of steps, {@code from} to {@code to} across it, that rises one a block toward {@code facing} from (x or z) {@code start} for {@code rise} steps, filled under. */
    void steps(String facing, int from, int to, int start, int y0, int rise, String stair, Mix under) {
        boolean z = facing.equals("north") || facing.equals("south");
        int dir = facing.equals("north") || facing.equals("west") ? -1 : 1;
        for (int i = 0; i < rise; i++)
            for (int a = Math.min(from, to); a <= Math.max(from, to); a++) {
                int along = start + dir * i, x = z ? a : along, zz = z ? along : a;
                for (int y = y0; y < y0 + i; y++) p.set(x, y, zz, under.at(x, y, zz));
                p.set(x, y0 + i, zz, stair + "[facing=" + facing + "]");
                for (int y = y0 + i + 1; y <= y0 + i + 4; y++) p.set(x, y, zz, "air");
            }
    }

    /** A disc or a ring on the ground plan. */
    void ring(int cx, int cz, double r0, double r1, int y0, int y1, Mix m) {
        int r = (int) Math.ceil(r1);
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                double d = Math.hypot(x, z);
                if (d >= r0 && d <= r1) for (int y = y0; y <= y1; y++) p.set(cx + x, y, cz + z, m.at(cx + x, y, cz + z));
            }
    }
}
