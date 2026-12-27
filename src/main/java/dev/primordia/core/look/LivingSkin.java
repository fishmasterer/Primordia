package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A creature's atlas made ready for the world: darker where its parts meet, and with the highlights taken out of its eyes, so
 * that they can be drawn where the light is ({@link #glint}). Worked out once for a design from how it stands at rest, so it costs
 * nothing while it is drawn. The look's own atlas isn't changed.
 */
public final class LivingSkin {
    /** How dark a corner gets at most, and in how many steps. */
    private static final double MOST = 0.42;
    private static final int STEPS = 4;
    /** How far off a face another part still shades it, in blocks. */
    private static final double REACH = 3.2 / 16;
    /** The colours of a highlight and of a pupil on eye sheets, which no design's paint changes. */
    private static final int GLINT = 0xFFF0F0F0, PUPIL = 0xFF1E1B26;

    /** One texel of a pupil that a highlight can sit on: its middle on the front of its eye, from -1 to 1 along the box's x and y, and half its size there. */
    public record Spot(double x, double y, double halfX, double halfY) {}

    private final Img atlas;
    /** By the first texel of an eye's front face. Only eyes that are open and had a highlight are here. */
    private final Map<Integer, List<Spot>> pupils;
    /** The least and greatest key of {@link #pupils}: few boxes of a body are between them. */
    private final int least, greatest;

    private LivingSkin(Img atlas, Map<Integer, List<Spot>> pupils) {
        this.atlas = atlas;
        this.pupils = pupils;
        least = pupils.keySet().stream().mapToInt(k -> k).min().orElse(Integer.MAX_VALUE);
        greatest = pupils.keySet().stream().mapToInt(k -> k).max().orElse(-1);
    }

    /** The atlas, one row taller than the look's: that row is white, for {@link #WHITE_U}. */
    public Img atlas() { return atlas; }

    /** The middle of a white texel, from the left; its row is the atlas's last. */
    public static final float WHITE_U = 0.5f;

    /** @param rest the look's mesh as it stands at rest */
    public static LivingSkin of(CreatureLook look, CreatureLook.Mesh rest) {
        Img from = look.atlas(), to = new Img(from.w(), from.h() + 1);
        to.blit(from, 0, 0);
        for (int x = 0; x < to.w(); x++) to.set(x, from.h(), 0xFFFFFFFF);
        List<int[]> eyes = look.eyeSheets();
        shade(to, from, rest.boxes(), eyes);
        return new LivingSkin(to, pupils(to, from, rest.boxes(), eyes));
    }

    // ---- eyes ----------------------------------------------------------------------------------------------------

    /** Finds each eye frame's pupil, and fills its highlight in. */
    private static Map<Integer, List<Spot>> pupils(Img to, Img from, List<OrientedBox> boxes, List<int[]> eyes) {
        Map<Integer, List<Spot>> out = new HashMap<>();
        for (int[] e : eyes) { // x, y, w, h, frame stride across and down
            for (OrientedBox b : boxes) {
                if (b.skin() == null || !inside(b.skin(), e)) continue;
                float[] uv = b.skin().uv();
                // The same box in every frame of its sheet: the rest pose shows only one.
                int u = Math.floorMod((int) uv[20] - e[0], Math.max(1, e[4])) + e[0], v = Math.floorMod((int) uv[21] - e[1], Math.max(1, e[5])) + e[1];
                int w = Math.round(uv[22] - uv[20]), h = Math.round(uv[23] - uv[21]);
                if (w <= 0 || h <= 0) continue;
                for (int fv = v; fv + h <= e[1] + e[3]; fv += Math.max(1, e[5])) for (int fu = u; fu + w <= e[0] + e[2]; fu += Math.max(1, e[4])) {
                    int key = fv * from.w() + fu;
                    if (out.containsKey(key)) continue;
                    List<Spot> spots = pupil(to, from, fu, fv, w, h);
                    if (!spots.isEmpty()) out.put(key, spots);
                }
            }
        }
        return out;
    }

    private static List<Spot> pupil(Img to, Img from, int u, int v, int w, int h) {
        boolean lit = false, dark = false;
        List<Spot> out = new ArrayList<>(), edge = new ArrayList<>();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int c = from.get(u + x, v + y);
            lit |= c == GLINT;
            dark |= c == PUPIL;
            // The front face's picture runs from the box's +x and +y (Skin.at).
            if (c == GLINT || c == PUPIL) (deep(from, u, v, w, h, x, y) ? out : edge).add(new Spot(1 - 2 * (x + 0.5) / w, 1 - 2 * (y + 0.5) / h, 1.0 / w, 1.0 / h));
        }
        if (!lit || !dark) return List.of();
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (from.get(u + x, v + y) == GLINT)
            to.set(u + x, v + y, deep(from, u, v, w, h, x, y) ? PUPIL : beside(from, u, v, w, h, x, y));
        if (out.size() < 2) out.addAll(edge); // a small pupil is all rim
        return List.copyOf(out);
    }

    /** Whether a texel lies well in the pupil, with more of it on two sides or more: a highlight on its rim would look like a tear. */
    private static boolean deep(Img img, int u, int v, int w, int h, int x, int y) {
        int n = 0;
        for (int[] d : SIDES) if (x + d[0] >= 0 && y + d[1] >= 0 && x + d[0] < w && y + d[1] < h) {
            int c = img.get(u + x + d[0], v + y + d[1]);
            if (c == PUPIL || c == GLINT) n++;
        }
        return n >= 2;
    }

    /** The iris next to a highlight that lies outside the pupil, to fill it with. */
    private static int beside(Img img, int u, int v, int w, int h, int x, int y) {
        for (int[] d : SIDES) if (x + d[0] >= 0 && y + d[1] >= 0 && x + d[0] < w && y + d[1] < h) {
            int c = img.get(u + x + d[0], v + y + d[1]);
            if (Img.alpha(c) >= 128 && c != PUPIL && c != GLINT) return c;
        }
        return PUPIL;
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** The pupil on the front of a box, or an empty list: it is no open eye. */
    public List<Spot> pupil(OrientedBox b) {
        if (b.skin() == null) return List.of();
        float[] uv = b.skin().uv();
        int key = (int) uv[21] * atlas.w() + (int) uv[20];
        return key < least || key > greatest ? List.of() : pupils.getOrDefault(key, List.of());
    }

    /** Where on a pupil the light shows: the texel furthest toward it. {@code x} and {@code y}: the way to the light along the box's axes. */
    public static Spot glint(List<Spot> pupil, double x, double y) {
        Spot best = pupil.get(0);
        double most = -Double.MAX_VALUE;
        for (Spot s : pupil) {
            double k = s.x * x + s.y * y;
            if (k > most + 1e-6) {
                most = k;
                best = s;
            }
        }
        return best;
    }

    /** A highlight: the eye it is in and where on its pupil. */
    public record Glint(OrientedBox eye, Spot at) {}

    /**
     * The highlights of all eyes of a drawn body, for light from {@code way}. They sit alike in every eye: judged one by one, two eyes
     * that look out to different sides catch the light in different corners, and seem to look two ways.
     */
    public List<Glint> glints(List<OrientedBox> boxes, Vec3 way) {
        List<Glint> out = List.of();
        Vec3 ahead = Vec3.ZERO, up = Vec3.ZERO;
        for (OrientedBox b : boxes) {
            List<Spot> pupil = pupil(b);
            if (pupil.isEmpty()) continue;
            if (out.isEmpty()) out = new ArrayList<>(4);
            out.add(new Glint(b, pupil.get(0)));
            ahead = ahead.add(b.az());
            up = up.add(b.ay());
        }
        Vec3 side = up.cross(ahead);
        boolean face = side.length() > 0.2; // else the eyes look straight away from each other: each has its own light
        if (face) side = side.normalize();
        for (int i = 0; i < out.size(); i++) {
            OrientedBox b = out.get(i).eye;
            double x = face ? way.dot(side) * (b.ax().dot(side) < 0 ? -1 : 1) : way.dot(b.ax()), y = way.dot(face ? up.normalize() : b.ay());
            out.set(i, new Glint(b, glint(pupil(b), x, y)));
        }
        return out;
    }

    private static boolean inside(Skin s, int[] sheet) {
        float u = s.uv()[20], v = s.uv()[21];
        return u >= sheet[0] && v >= sheet[1] && u < sheet[0] + sheet[2] && v < sheet[1] + sheet[3];
    }

    // ---- where parts meet ----------------------------------------------------------------------------------------

    /** A box as numbers, for the many questions whether a point lies in it. */
    private static final class Solid {
        final double cx, cy, cz, xx, xy, xz, yx, yy, yz, zx, zy, zz, hx, hy, hz, round;
        /** Where it is along the sides of the face now looked at, and how near a point there must be for it to matter. */
        double atS, atT, wideS, wideT;

        Solid(OrientedBox b) {
            Vec3 c = b.center(), x = b.ax(), y = b.ay(), z = b.az();
            cx = c.x(); cy = c.y(); cz = c.z();
            xx = x.x(); xy = x.y(); xz = x.z();
            yx = y.x(); yy = y.y(); yz = y.z();
            zx = z.x(); zy = z.y(); zz = z.z();
            hx = b.hx(); hy = b.hy(); hz = b.hz();
            round = Math.sqrt(hx * hx + hy * hy + hz * hz);
        }

        /** How far it reaches from its middle along a way. */
        double along(Vec3 n) {
            return Math.abs(xx * n.x() + xy * n.y() + xz * n.z()) * hx + Math.abs(yx * n.x() + yy * n.y() + yz * n.z()) * hy + Math.abs(zx * n.x() + zy * n.y() + zz * n.z()) * hz;
        }

        boolean holds(double x, double y, double z) {
            x -= cx; y -= cy; z -= cz;
            return Math.abs(x * xx + y * xy + z * xz) < hx && Math.abs(x * yx + y * yy + z * yz) < hy && Math.abs(x * zx + y * zy + z * zz) < hz;
        }
    }

    /** Four ways that lean out from a face, and how far along each is looked, in blocks. */
    private static final double[][] LEAN = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final double[] STEP = {0.8 / 16, 2 / 16.0, 3.2 / 16};

    private static void shade(Img to, Img from, List<OrientedBox> boxes, List<int[]> eyes) {
        int n = boxes.size();
        List<Solid> solids = new ArrayList<>();
        List<Integer> whose = new ArrayList<>();
        boolean[] eye = new boolean[n];
        for (int i = 0; i < n; i++) {
            OrientedBox b = boxes.get(i);
            if (b.skin() != null) for (int[] e : eyes) eye[i] |= inside(b.skin(), e);
            if (eye[i] || Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.2 / 16 || b.skin() != null && !full(from, b.skin())) continue;
            solids.add(new Solid(b));
            whose.add(i);
        }
        // Texels that several boxes share (a pair of legs) take the lightest shade any of them would; -1: none has asked yet.
        byte[] shade = new byte[from.argb().length];
        java.util.Arrays.fill(shade, (byte) -1);
        Solid[] near = new Solid[solids.size()], ahead = new Solid[solids.size()], row = new Solid[solids.size()], here = new Solid[solids.size()];
        for (int i = 0; i < n; i++) {
            OrientedBox b = boxes.get(i);
            if (b.skin() == null || eye[i]) continue;
            double round = Math.sqrt(b.hx() * b.hx() + b.hy() * b.hy() + b.hz() * b.hz()) + REACH;
            int close = 0;
            for (int s = 0; s < solids.size(); s++) {
                Solid o = solids.get(s);
                double dx = o.cx - b.center().x(), dy = o.cy - b.center().y(), dz = o.cz - b.center().z(), far = round + o.round;
                if (whose.get(s) != i && dx * dx + dy * dy + dz * dz < far * far) near[close++] = o;
            }
            for (int f = 0; f < 6; f++) face(shade, from, b, f, near, close, ahead, row, here);
        }
        for (int i = 0; i < shade.length; i++) {
            if (shade[i] <= 0) continue;
            double k = 1 - MOST * shade[i] / STEPS;
            int c = from.argb()[i];
            // Blue goes last: a shade is a little cooler than the hide.
            to.argb()[i] = c & 0xFF000000 | (int) ((c >> 16 & 255) * k) << 16 | (int) ((c >> 8 & 255) * k) << 8 | (int) ((c & 255) * (k + (1 - k) * 0.25));
        }
    }

    private static void face(byte[] shade, Img img, OrientedBox b, int f, Solid[] around, int many, Solid[] near, Solid[] mine, Solid[] here) {
        float[] uv = b.skin().uv();
        double u0 = uv[f * 4], v0 = uv[f * 4 + 1], u1 = uv[f * 4 + 2], v1 = uv[f * 4 + 3];
        if (Math.abs(u1 - u0) < 0.5 || Math.abs(v1 - v0) < 0.5) return;
        Vec3 n = b.faceNormal(f), s = f < 2 ? b.az() : b.ax(), t = f < 4 && f > 1 ? b.az() : b.ay(), c = b.center();
        // Only what comes within reach of this face: of the boxes round a body most lie to its other sides.
        double hn = f < 2 ? b.hx() : f < 4 ? b.hy() : b.hz(), hs = f < 2 ? b.hz() : b.hx(), ht = f < 4 && f > 1 ? b.hz() : b.hy();
        int close = 0;
        for (int i = 0; i < many; i++) {
            Solid o = around[i];
            double dx = o.cx - c.x(), dy = o.cy - c.y(), dz = o.cz - c.z(), out = dx * n.x() + dy * n.y() + dz * n.z() - hn, wide = o.along(n);
            if (out + wide <= 0 || out - wide >= REACH) continue;
            o.atS = dx * s.x() + dy * s.y() + dz * s.z();
            o.atT = dx * t.x() + dy * t.y() + dz * t.z();
            o.wideS = REACH + o.along(s);
            o.wideT = REACH + o.along(t);
            if (Math.abs(o.atS) < hs + o.wideS && Math.abs(o.atT) < ht + o.wideT) near[close++] = o;
        }
        for (int y = (int) Math.floor(Math.min(v0, v1) + 0.01); y < Math.max(v0, v1) - 0.01; y++) {
            // A row of the picture runs along s: what is out of its reach is left out once for all of it.
            double d = 1 - 2 * clamp((y + 0.5 - v0) / (v1 - v0)), atT = f == 3 ? -d * b.hz() : f == 2 ? d * b.hz() : d * b.hy();
            int row = 0;
            for (int i = 0; i < close; i++) if (Math.abs(near[i].atT - atT) < near[i].wideT) mine[row++] = near[i];
            for (int x = (int) Math.floor(Math.min(u0, u1) + 0.01); x < Math.max(u0, u1) - 0.01; x++) {
                if (x < 0 || y < 0 || x >= img.w() || y >= img.h() || Img.alpha(img.get(x, y)) < 128) continue;
                int at = y * img.w() + x;
                if (shade[at] == 0) continue; // it can't get lighter
                double a = 1 - 2 * clamp((x + 0.5 - u0) / (u1 - u0)), px, py, pz;
                switch (f) { // Skin.at the other way round
                    case 5 -> { px = a; py = d; pz = 1; }
                    case 4 -> { px = -a; py = d; pz = -1; }
                    case 1 -> { px = 1; py = d; pz = -a; }
                    case 0 -> { px = -1; py = d; pz = a; }
                    case 3 -> { px = a; py = 1; pz = -d; }
                    default -> { px = a; py = -1; pz = d; }
                }
                px *= b.hx();
                py *= b.hy();
                pz *= b.hz();
                double wx = c.x() + b.ax().x() * px + b.ay().x() * py + b.az().x() * pz, wy = c.y() + b.ax().y() * px + b.ay().y() * py + b.az().y() * pz,
                        wz = c.z() + b.ax().z() * px + b.ay().z() * py + b.az().z() * pz;
                double atS = f < 2 ? pz : px;
                int by = 0;
                for (int i = 0; i < row; i++) if (Math.abs(mine[i].atS - atS) < mine[i].wideS) here[by++] = mine[i];
                byte k = (byte) shade(here, by, wx, wy, wz, n, s, t);
                if (k >= 0 && (shade[at] < 0 || k < shade[at])) shade[at] = k;
            }
        }
    }

    /** How dark a point on a face is, from 0 to {@link #STEPS}, or -1: it lies inside another part and isn't seen. */
    private static int shade(Solid[] near, int close, double x, double y, double z, Vec3 n, Vec3 s, Vec3 t) {
        if (close == 0) return 0;
        if (held(near, close, x + n.x() * 0.005, y + n.y() * 0.005, z + n.z() * 0.005)) return -1;
        double hit = 0;
        for (double[] way : LEAN) {
            double dx = (n.x() + s.x() * way[0] + t.x() * way[1]) * 0.7071, dy = (n.y() + s.y() * way[0] + t.y() * way[1]) * 0.7071, dz = (n.z() + s.z() * way[0] + t.z() * way[1]) * 0.7071;
            for (int k = 0; k < STEP.length; k++) if (held(near, close, x + dx * STEP[k], y + dy * STEP[k], z + dz * STEP[k])) {
                hit += 1 - 0.27 * k; // the closer, the darker
                break;
            }
        }
        if (held(near, close, x + n.x() * STEP[1], y + n.y() * STEP[1], z + n.z() * STEP[1])) hit += 1;
        return (int) Math.min(STEPS, Math.round(hit / 2 * STEPS));
    }

    private static boolean held(Solid[] near, int close, double x, double y, double z) {
        for (int i = 0; i < close; i++) if (near[i].holds(x, y, z)) return true;
        return false;
    }

    /** Whether a box is drawn all over. Fur and fins are mostly clear, and shade nothing. */
    private static boolean full(Img img, Skin skin) {
        int clear = 0, all = 0;
        float[] uv = skin.uv();
        for (int f = 0; f < 6; f++) for (int k = 0; k < 9; k++) {
            int x = (int) (uv[f * 4] + (uv[f * 4 + 2] - uv[f * 4]) * (k % 3 + 0.5) / 3), y = (int) (uv[f * 4 + 1] + (uv[f * 4 + 3] - uv[f * 4 + 1]) * (k / 3 + 0.5) / 3);
            if (x < 0 || y < 0 || x >= img.w() || y >= img.h()) continue;
            all++;
            if (Img.alpha(img.get(x, y)) < 128) clear++;
        }
        return clear * 8 < all;
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
}
