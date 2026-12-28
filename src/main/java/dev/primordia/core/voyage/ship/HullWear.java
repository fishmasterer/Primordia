package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.ShipMesh;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * How a ship or a vehicle shows the hits it takes, worked out on each player's own game: where a shot lands on the hull, the
 * scorch marks it leaves until the hull is mended, the ripple of a shield that held, and lamps that fail as the hull goes.
 * Nothing here changes a part: marks are laid over the faces there are. Lengths are in pixels of rig space, as {@link ShipMesh}'s.
 */
public final class HullWear {
    /** A flat piece of hull: its corners in turn, and the way it looks. */
    public record Quad(float[][] c, float[] n) {}

    /** A place on the hull, and the way the hull looks there. */
    public record Spot(float[] at, float[] n) {}

    /** A mark: where, which of the {@link #LOOKS}, the way its picture is turned, and the tick it was made, or below nought for an old one. */
    public record Scar(Spot spot, int look, int turn, int born) {}

    /** A hit just taken: the side it came from as a unit, where it landed (null for one a shield held), and the share of the hull or of the pool it took. */
    public record Strike(float[] way, Spot spot, float share, boolean broke, int born) {}

    /** A corner of a piece of a mark: where it is, and where on the marks' picture, 0 to 1 both ways. */
    public record Corner(float x, float y, float z, float u, float v) {}

    /** Below these shares of its hull it smokes, and its lamps begin to fail and it sparks. */
    public static final float SMOKES = 0.6f, FAILS = 0.4f;
    /** Ticks a flash, a shield's ripple, a shield's breaking and a mark's embers last. */
    public static final int FLASH = 6, RIPPLE = 16, BREAK = 20, EMBERS = 70;

    private final List<Scar> scars = new ArrayList<>();
    private final List<Strike> strikes = new ArrayList<>(), fresh = new ArrayList<>();
    /** Each mark as it lies on {@link #on}, worked out once. */
    private final java.util.Map<Scar, List<Corner[]>> laid = new java.util.IdentityHashMap<>();
    private Object on;
    private int ticks, filled;
    private float hull = -1, pool = -1;
    private float[] hitFrom, wardFrom;
    private int hitAge, wardAge;
    private long seed;

    // ---- from tick to tick ------------------------------------------------------------------------------------

    /** The hull was hit from this way, a unit in rig space. How hard is read off the hull as it drops, which is told a little later. */
    public void struck(float[] way) {
        hitFrom = way;
        hitAge = 0;
    }

    /** The shield was hit from this way. */
    public void warded(float[] way) {
        wardFrom = way;
        wardAge = 0;
    }

    /**
     * One tick.
     *
     * @param hullNow the share of its hull it has
     * @param poolNow the share its shield's pool holds
     * @param marks   the most marks it wears, with its hull all but gone
     */
    public void tick(long seed, float hullNow, float poolNow, int marks, java.util.function.Supplier<List<Quad>> quads) {
        this.seed = seed;
        ticks++;
        if (hull < 0) hull = hullNow;
        if (pool < 0) pool = poolNow;
        // A blow and what it took come in two messages: wait a tick for the second.
        if (hitFrom != null && (hullNow < hull || ++hitAge > 2)) {
            Spot at = land(quads.get(), hitFrom, new Random(seed * 31 + ticks));
            float share = Math.max(0.01f, hull - hullNow);
            if (at != null) {
                add(new Strike(hitFrom, at, share, false, ticks));
                scars.add(new Scar(at, look(share, ticks), ticks & 3, ticks));
            }
            hitFrom = null;
        }
        if (wardFrom != null && (poolNow < pool || ++wardAge > 2)) {
            add(new Strike(wardFrom, null, Math.max(0.01f, pool - poolNow), poolNow <= 0, ticks));
            wardFrom = null;
        }
        hull = hullNow;
        pool = poolNow;
        strikes.removeIf(s -> ticks - s.born > BREAK);
        // One hurt out of sight wears the marks it should; one mended loses its oldest.
        int want = marks(hullNow, marks);
        while (scars.size() > want) laid.remove(scars.remove(0));
        for (int tries = 0; scars.size() < want && tries < 4; tries++) {
            Random r = new Random(seed * 131 + filled++);
            double a = r.nextDouble() * Math.PI * 2, up = r.nextDouble() * 1.3 - 0.4, flat = Math.sqrt(1 - Math.min(1, up * up));
            Spot at = land(quads.get(), new float[]{(float) (Math.cos(a) * flat), (float) up, (float) (Math.sin(a) * flat)}, r);
            if (at != null) scars.add(0, new Scar(at, r.nextInt(LOOKS), r.nextInt(4), -EMBERS));
        }
    }

    private void add(Strike s) {
        strikes.add(s);
        fresh.add(s);
        if (fresh.size() > 8) fresh.remove(0); // nobody is looking
    }

    /** The hits since this was last asked. */
    public List<Strike> takeFresh() {
        if (fresh.isEmpty()) return List.of();
        List<Strike> out = List.copyOf(fresh);
        fresh.clear();
        return out;
    }

    public List<Scar> scars() {
        return scars;
    }

    public List<Strike> strikes() {
        return strikes;
    }

    /** A mark's pieces on what is drawn now, a model; {@code size} is as in {@link #lay}. */
    public List<Corner[]> laid(Scar s, Object model, float size, java.util.function.Supplier<List<Quad>> quads) {
        if (on != model) laid.clear();
        on = model;
        return laid.computeIfAbsent(s, k -> lay(k, quads.get(), size));
    }

    /** It is another shape now: its marks are put on afresh. */
    public void reshaped() {
        scars.clear();
        strikes.clear();
        laid.clear();
        on = null;
    }

    /** Ticks since something with this birthday. */
    public float age(int born, float partial) {
        return ticks - born + partial;
    }

    public float hull() {
        return hull < 0 ? 1 : hull;
    }

    /** Marks worn with this share of the hull left: none for a scratch. */
    public static int marks(float hull, int most) {
        return hull > 0.97f ? 0 : Math.max(1, Math.round(most * Math.max(0, Math.min(1, 1 - hull))));
    }

    /** The most marks for a ship this big, in blocks. */
    public static int most(ShipMesh.Frame f) {
        return (int) Math.max(8, Math.min(32, 8 + 1.2 * (f.hl() + f.hw())));
    }

    private static int look(float share, int salt) {
        return share > 0.12f ? LOOKS - 1 : share > 0.04f ? 1 + (salt & 1) : 0;
    }

    /** How bright its lamps are, 0 to 1: steady until {@link #FAILS}, then some go down and come back, slowly enough to look at. */
    public float lamps(float partial) {
        if (hull() >= FAILS) return 1;
        double bad = 1 - hull() / FAILS, t = (ticks + partial) / 9.0;
        long at = (long) Math.floor(t);
        double k = t - at;
        k = Math.min(1, k * 4);
        double a = lamp(at - 1, bad), b = lamp(at, bad);
        return (float) (a + (b - a) * k);
    }

    private double lamp(long at, double bad) {
        double r = new Random(seed ^ at * 0x9E3779B97F4A7C15L).nextDouble();
        return r < 0.25 + 0.4 * bad ? 0.75 - 0.6 * bad : 1;
    }

    // ---- where a shot lands -----------------------------------------------------------------------------------

    /** The faces of a ship that can be marked: what stands still and is no lamp or window. */
    public static List<Quad> quads(ShipMesh.Model m) {
        List<Quad> out = new ArrayList<>();
        for (ShipMesh.Face f : m.faces()) {
            if (!f.box().stays() || f.box().mat().lit() || f.box().mat() == ShipMesh.Mat.GLASS) continue;
            float[] n = switch (f.side()) {
                case 'u' -> new float[]{0, 1, 0};
                case 'd' -> new float[]{0, -1, 0};
                case 's' -> new float[]{0, 0, 1};
                case 'n' -> new float[]{0, 0, -1};
                case 'e' -> new float[]{1, 0, 0};
                default -> new float[]{-1, 0, 0};
            };
            out.add(new Quad(f.corners(), n));
        }
        return out;
    }

    /** Where a shot from this way lands: on the first face in its path to somewhere about the middle of the hull. Null if it finds none. */
    public static Spot land(List<Quad> hull, float[] way, Random r) {
        if (hull.isEmpty()) return null;
        float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (Quad q : hull) for (float[] c : q.c) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        float far = hi[0] - lo[0] + hi[1] - lo[1] + hi[2] - lo[2];
        for (int tries = 0; tries < 8; tries++) {
            float[] from = new float[3], d = {-way[0], -way[1], -way[2]};
            for (int k = 0; k < 3; k++) from[k] = (lo[k] + hi[k]) / 2 + (hi[k] - lo[k]) * (r.nextFloat() - 0.5f) * 0.8f * (1 - tries / 9f) + way[k] * far;
            Spot at = first(hull, from, d);
            if (at != null) return at;
        }
        return null;
    }

    private static Spot first(List<Quad> hull, float[] from, float[] d) {
        float best = Float.MAX_VALUE;
        Quad on = null;
        for (Quad q : hull) {
            float down = dot(d, q.n);
            if (down > -0.05f) continue;
            float[] a = q.c[0], u = sub(q.c[1], a), v = sub(q.c[3], a);
            float t = dot(sub(a, from), q.n) / down;
            if (t <= 0 || t >= best) continue;
            float[] p = {from[0] + d[0] * t - a[0], from[1] + d[1] * t - a[1], from[2] + d[2] * t - a[2]};
            float s = dot(p, u) / dot(u, u), w = dot(p, v) / dot(v, v);
            if (s < 0 || s > 1 || w < 0 || w > 1) continue;
            best = t;
            on = q;
        }
        return on == null ? null : new Spot(new float[]{from[0] + d[0] * best, from[1] + d[1] * best, from[2] + d[2] * best}, on.n);
    }

    // ---- marks laid on the hull -------------------------------------------------------------------------------

    /** A mark's picture is this many texels across, each this many pixels. */
    public static final int TEXELS = 32, TEXEL = 2;
    /** Pictures of marks, small to big. */
    public static final int LOOKS = 4;
    /** A mark lies on faces no further than this off its own plane, in pixels. */
    private static final float DEEP = 10;

    /** As below at full size. */
    public static List<Corner[]> lay(Scar s, List<Quad> hull) {
        return lay(s, hull, 1);
    }

    /** The pieces of a mark this many times its size, four corners each, cut to the faces they lie on, so that none hangs over an edge. */
    public static List<Corner[]> lay(Scar s, List<Quad> hull, float size) {
        float[] n = s.spot.n, at = s.spot.at;
        float[] u = Math.abs(n[1]) < 0.9f ? unit(cross(new float[]{0, 1, 0}, n)) : new float[]{1, 0, 0}, v = cross(n, u);
        for (int i = 0; i < s.turn; i++) {
            float[] w = u;
            u = v;
            v = new float[]{-w[0], -w[1], -w[2]};
        }
        float half = TEXELS * TEXEL / 2f * size;
        List<Corner[]> out = new ArrayList<>();
        for (Quad q : hull) {
            if (dot(q.n, n) < 0.7f) continue;
            float off = dot(sub(q.c[0], at), n);
            if (Math.abs(off) > DEEP * size) continue;
            List<float[]> poly = new ArrayList<>();
            for (float[] c : q.c) {
                float[] d = sub(c, at);
                poly.add(new float[]{c[0], c[1], c[2], dot(d, u) / half, dot(d, v) / half});
            }
            for (int axis = 3; axis <= 4; axis++) for (int side = -1; side <= 1; side += 2) poly = cut(poly, axis, side);
            for (int i = 1; i + 1 < poly.size(); i += 2)
                out.add(new Corner[]{corner(poly.get(0), s.look), corner(poly.get(i), s.look), corner(poly.get(i + 1), s.look), corner(poly.get(Math.min(i + 2, poly.size() - 1)), s.look)});
        }
        return out;
    }

    private static Corner corner(float[] p, int look) {
        return new Corner(p[0], p[1], p[2], p[3] / 2 + 0.5f, (look + p[4] / 2 + 0.5f) / (LOOKS + 1));
    }

    private static List<float[]> cut(List<float[]> in, int axis, int side) {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            float[] a = in.get(i), b = in.get((i + 1) % in.size());
            float da = 1 - side * a[axis], db = 1 - side * b[axis];
            if (da >= 0) out.add(a);
            if (da > 0 && db < 0 || da < 0 && db > 0) {
                float k = da / (da - db);
                float[] m = new float[5];
                for (int j = 0; j < 5; j++) m[j] = a[j] + (b[j] - a[j]) * k;
                out.add(m);
            }
        }
        return out;
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    /**
     * The marks' soot, one under another and a blank last, {@link #TEXELS} wide. It is drawn as cracks in a block are, multiplied
     * into what is under it: mid grey leaves that as it is, darker darkens it.
     */
    public static int[] soot() {
        int[] out = new int[TEXELS * TEXELS * (LOOKS + 1)];
        java.util.Arrays.fill(out, 0xFF808080);
        for (int look = 0; look < LOOKS; look++) for (int y = 0; y < TEXELS; y++) for (int x = 0; x < TEXELS; x++) {
            double d = reach(look, x, y);
            if (d >= 1) continue;
            // In steps, as pixel art is.
            double k = d < 0.3 ? 0.16 : d < 0.52 ? 0.34 : d < 0.76 ? 0.56 : 0.78;
            if (torn(look, x, y)) k = 0.07;
            int g = (int) (128 * k);
            out[(look * TEXELS + y) * TEXELS + x] = 0xFF << 24 | (int) Math.min(128, g * 1.06) << 16 | g << 8 | (int) (g * 0.96);
        }
        return out;
    }

    /** What glows, laid out as {@link #soot}: a mark's embers in its torn plates, and last the flash of a hit. Black is nothing. */
    public static int[] glow() {
        int[] out = new int[TEXELS * TEXELS * (LOOKS + 1)];
        java.util.Arrays.fill(out, 0xFF000000);
        for (int look = 0; look < LOOKS; look++) for (int y = 0; y < TEXELS; y++) for (int x = 0; x < TEXELS; x++) {
            boolean near = torn(look, x + 1, y) || torn(look, x - 1, y) || torn(look, x, y + 1) || torn(look, x, y - 1);
            if (torn(look, x, y)) out[(look * TEXELS + y) * TEXELS + x] = 0xFFFFA63C;
            else if (near) out[(look * TEXELS + y) * TEXELS + x] = 0xFF8A2C08;
        }
        double mid = (TEXELS - 1) / 2.0;
        for (int y = 0; y < TEXELS; y++) for (int x = 0; x < TEXELS; x++) {
            double dx = Math.abs(x - mid), dy = Math.abs(y - mid), d = Math.hypot(dx, dy) / mid;
            // A star of four long points over a round middle.
            double star = Math.max(1 - (dx + dy * 5) / mid, 1 - (dy + dx * 5) / mid), k = Math.max(star, 1 - d * 2.1);
            int c = k > 0.62 ? 0xFFFFF6DC : k > 0.36 ? 0xFFFFD27A : k > 0.12 ? 0xFFC8702A : k > 0 ? 0xFF4A1E08 : 0xFF000000;
            out[(LOOKS * TEXELS + y) * TEXELS + x] = c;
        }
        return out;
    }

    /** How far out of a mark a texel is, 0 in the middle and 1 at its ragged edge. */
    private static double reach(int look, int x, int y) {
        double mid = (TEXELS - 1) / 2.0, dx = x - mid, dy = y - mid, a = Math.atan2(dy, dx);
        double ragged = 0.74 + 0.15 * Math.sin(a * 5 + look * 2.1) + 0.11 * Math.sin(a * 9 + look * 4.7);
        return Math.hypot(dx, dy) / ((9 + 2.5 * look) * ragged) + (grain(look, x, y) - 0.5) * 0.22;
    }

    /** Whether the plate is torn through here: a few crooked cracks out of the middle. */
    private static boolean torn(int look, int x, int y) {
        double mid = (TEXELS - 1) / 2.0, dx = x - mid, dy = y - mid, r = Math.hypot(dx, dy);
        if (r > 2.5 + 1.8 * look) return false;
        if (r < 1.2 + 0.4 * look) return true;
        double a = Math.atan2(dy, dx) + 0.35 * Math.sin(r * 1.3 + look);
        for (int i = 0; i < 3 + look; i++) {
            double to = i * Math.PI * 2 / (3 + look) + look * 0.8, off = Math.abs(Math.atan2(Math.sin(a - to), Math.cos(a - to)));
            if (off * r < 0.75) return true;
        }
        return false;
    }

    private static double grain(int a, int b, int c) {
        long h = (a * 73856093L ^ b * 19349663L ^ c * 83492791L) * 0x9E3779B97F4A7C15L;
        return (h >>> 40 & 1023) / 1023.0;
    }

    /** How big across the flash of a hit is, in blocks, for the share of the hull it took. */
    public static float flash(float share, float age) {
        return (2.2f + Math.min(3, 14 * share)) * (0.7f + 0.5f * Math.min(1, age / FLASH));
    }

    /** The flash's three crossed squares, this far from middle to side, so that it is seen from anywhere: corners as its picture's. */
    public static float[][][] star(Spot s, float half) {
        float[] n = s.n, u = Math.abs(n[1]) < 0.9f ? unit(cross(new float[]{0, 1, 0}, n)) : new float[]{1, 0, 0}, v = cross(n, u);
        float[] at = {s.at[0] + n[0] * 2, s.at[1] + n[1] * 2, s.at[2] + n[2] * 2};
        float[][][] ways = {{u, v}, {u, n}, {v, n}}, out = new float[3][4][3];
        int[][] c = {{-1, 1}, {1, 1}, {1, -1}, {-1, -1}};
        for (int q = 0; q < 3; q++) for (int k = 0; k < 4; k++) for (int i = 0; i < 3; i++)
            out[q][k][i] = at[i] + (ways[q][0][i] * c[k][0] + ways[q][1][i] * c[k][1]) * half;
        return out;
    }

    // ---- the shield -------------------------------------------------------------------------------------------

    /** How many plates the shield is made of round it and from top to bottom. */
    private static final int ROUND = 44, DOWN = 22;

    /** Takes one plate of the shield: its corners in blocks of rig space, and how bright it is, 0 to 1. */
    @FunctionalInterface
    public interface Plates {
        void plate(float[][] corners, float bright);
    }

    /** The shield round a ship as a hit runs over it: a ring of plates lit outward from where it struck, or all of them as it breaks and flies apart. */
    public static void shield(ShipMesh.Frame f, Strike s, float age, Plates to) {
        int last = s.broke ? BREAK : RIPPLE;
        if (age < 0 || age >= last) return;
        double hw = f.hw() * 1.32 + 0.8, up = f.high() * 0.78 + 0.8, hl = f.hl() * 1.32 + 0.8, mid = f.high() / 2, k = age / last;
        // The way it came from, as the shield is stretched.
        double wx = s.way[0] / hw, wy = s.way[1] / up, wz = s.way[2] / hl, w = Math.sqrt(wx * wx + wy * wy + wz * wz);
        double strong = Math.min(1, 0.55 + 2 * s.share), front = 0.1 + 2.3 * k;
        for (int j = 0; j < DOWN; j++) for (int i = 0; i < ROUND; i++) {
            double b0 = Math.PI * (j + 0.05) / DOWN, b1 = Math.PI * (j + 0.95) / DOWN;
            double shift = (j & 1) * 0.5, a0 = Math.PI * 2 * (i + shift + 0.04) / ROUND, a1 = Math.PI * 2 * (i + shift + 0.96) / ROUND;
            double bm = (b0 + b1) / 2, am = (a0 + a1) / 2, mx = Math.sin(bm) * Math.cos(am), my = Math.cos(bm), mz = Math.sin(bm) * Math.sin(am);
            double off = Math.acos(Math.max(-1, Math.min(1, (mx * wx + my * wy + mz * wz) / w))), grain = grain(i, j, 7), bright;
            double out = 1;
            if (s.broke) {
                double gone = 0.25 + 0.75 * grain;
                bright = k > gone ? 0 : (0.5 - 0.15 * off / Math.PI) * (1 - k / gone);
                out = 1 + 0.35 * k * grain;
            } else {
                double ring = Math.exp(-Math.pow((off - front) / 0.17, 2)), heart = Math.exp(-off * off / 0.12) * (1 - Math.min(1, k * 2.2));
                bright = strong * (ring * (1 - k) * 0.7 + heart) * (0.65 + 0.35 * grain);
            }
            if (bright < 0.02) continue;
            float[][] c = new float[4][];
            double[][] at = {{b0, a0}, {b0, a1}, {b1, a1}, {b1, a0}};
            for (int q = 0; q < 4; q++) {
                double sb = Math.sin(at[q][0]);
                c[q] = new float[]{(float) (sb * Math.cos(at[q][1]) * hw * out), (float) (mid + Math.cos(at[q][0]) * up * out), (float) (sb * Math.sin(at[q][1]) * hl * out)};
            }
            to.plate(c, (float) Math.min(1, bright));
        }
    }

    // ---- sums -------------------------------------------------------------------------------------------------

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float[] sub(float[] a, float[] b) {
        return new float[]{a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static float[] unit(float[] a) {
        float l = (float) Math.sqrt(dot(a, a));
        return l < 1e-6f ? new float[]{0, 0, 1} : new float[]{a[0] / l, a[1] / l, a[2] / l};
    }
}
