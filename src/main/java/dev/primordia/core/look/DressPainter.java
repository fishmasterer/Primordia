package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Paints a {@link Dress} onto a creature's atlas. Paint goes on the hide's own texels. Cloth goes on a second copy of the
 * atlas below the first, and every body box that has some is drawn once more a little larger with that copy, clear where there is
 * no cloth: so both follow whatever body wears them.
 */
final class DressPainter {
    /** How far cloth stands off the hide, in blocks. */
    static final double THICK = 0.55 / 16;

    enum Region { HEAD, NECK, CHEST, HIPS, TAIL, LEG }

    /** The region a group of a sculpted body is. */
    static Region region(String group) {
        return switch (group) {
            case "head" -> Region.HEAD;
            case "neck" -> Region.NECK;
            case "chest" -> Region.CHEST;
            case "hips" -> Region.HIPS;
            default -> Region.TAIL;
        };
    }

    /**
     * Where a texel is on its region, in pixels of a sixteenth of a block.
     *
     * @param u    across, right of the middle
     * @param v    down from the region's top
     * @param w    back from its front
     * @param eye  how far the eyes are back from the front, on the head
     * @param brow how far the eyes are down from the top
     * @param side which way it faces: 'T' top, 'B' under, 'S' a side, 'F' ahead, 'R' behind
     */
    record At(Region on, double u, double v, double w, double wide, double tall, double longs, char side, double eye, double brow) {
        /** Round the body from the middle of the back: across the top, then down the side. */
        double round() { return side == 'T' ? Math.abs(u) : wide / 2 + v; }

        double down() { return tall <= 0 ? 0 : v / tall; }
    }

    private static final class Bounds {
        Vec3 x, y, z;
        double biggest;
        final double[] lo = {9e9, 9e9, 9e9}, hi = {-9e9, -9e9, -9e9};
    }

    private final Dress dress;
    /** Where the eyes are, or null. */
    private Vec3 eyes;
    private final int[] cloth, straw = Ramp.of(0xC9A24E), leather = Ramp.of(0x7A4F2C), fur = Ramp.of(0x5A4030), wool = Ramp.of(0xE6DAC0), herb = Ramp.of(0x6E8F3C);
    private static final int[] IRON = Ramp.of(0x9AA6AE), GOLD = Ramp.of(0xE3AC2C);

    private DressPainter(Dress dress) {
        this.dress = dress;
        cloth = Ramp.of(dress.cloth());
    }

    /** The boxes of a body that wear cloth, by where their pictures are in the atlas. */
    record Dressed(Img atlas, Img glow, Set<Long> boxes, int down) {}

    static long key(Skin s) {
        float[] f = s.uv();
        return (long) (f[0] * 8) << 48 ^ (long) (f[1] * 8) << 32 ^ (long) (f[20] * 8) << 16 ^ (long) (f[21] * 8);
    }

    static Dressed paint(Dress dress, Img atlas, Img glow, List<OrientedBox> boxes, List<Region> regions, Vec3 eyes) {
        DressPainter p = new DressPainter(dress);
        p.eyes = eyes;
        int down = atlas.h();
        Img to = new Img(atlas.w(), down * 2), lit = new Img(atlas.w(), down * 2);
        to.blit(atlas, 0, 0);
        lit.blit(glow, 0, 0);
        if (dress.trait(3) > 0) p.shade(to, down);
        Map<Region, Bounds> bounds = new EnumMap<>(Region.class);
        for (int i = 0; i < boxes.size(); i++) {
            Region r = regions.get(i);
            OrientedBox b = boxes.get(i);
            if (r == null || r == Region.LEG) continue;
            Bounds of = bounds.computeIfAbsent(r, k -> new Bounds());
            double size = b.hx() * b.hy() * b.hz();
            if (size > of.biggest) {
                of.biggest = size;
                of.x = b.ax();
                of.y = b.ay();
                of.z = b.az();
            }
        }
        for (int i = 0; i < boxes.size(); i++) {
            Bounds of = regions.get(i) == null ? null : bounds.get(regions.get(i));
            // Fins, crests and thin plates don't count for how big the body under the cloth is.
            if (of == null || of.x == null || thin(boxes.get(i))) continue;
            for (int c = 0; c < 8; c++) {
                Vec3 q = boxes.get(i).corner(c);
                double[] at = {q.dot(of.x), q.dot(of.y), q.dot(of.z)};
                for (int k = 0; k < 3; k++) {
                    of.lo[k] = Math.min(of.lo[k], at[k]);
                    of.hi[k] = Math.max(of.hi[k], at[k]);
                }
            }
        }
        Set<Long> worn = new HashSet<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < boxes.size(); i++) {
            OrientedBox b = boxes.get(i);
            Region r = regions.get(i);
            if (r == null || b.skin() == null || !seen.add(key(b.skin()))) continue;
            Bounds of = r == Region.LEG ? p.leg(b) : bounds.get(r);
            if (of.x == null) continue;
            boolean any = false;
            for (int f = 0; f < 6; f++) any |= p.face(atlas, to, b, f, r, of, down, thin(b));
            if (any) worn.add(key(b.skin()));
        }
        return new Dressed(to, lit, worn, down);
    }

    /** The whole hide a little darker, paler or warmer than its kin's. */
    private void shade(Img to, int down) {
        double[] by = switch (dress.trait(3)) {
            case 1 -> new double[]{0.76, 0.76, 0.8};
            case 2 -> new double[]{1.18, 1.16, 1.1};
            default -> new double[]{1.12, 0.95, 0.76};
        };
        for (int y = 0; y < down; y++) for (int x = 0; x < to.w(); x++) {
            int c = to.get(x, y);
            if (Img.alpha(c) < 128) continue;
            int out = c & 0xFF000000;
            for (int i = 0; i < 3; i++) out |= (int) Math.min(255, (c >> 16 - 8 * i & 255) * by[i]) << 16 - 8 * i;
            to.set(x, y, out);
        }
    }

    private static boolean thin(OrientedBox b) { return Math.min(b.hx(), Math.min(b.hy(), b.hz())) < 0.6 / 16; }

    /** A leg's boxes are each a region of their own: they stretch and bend apart. */
    private Bounds leg(OrientedBox b) {
        Bounds of = new Bounds();
        of.x = b.ax();
        of.y = b.ay();
        of.z = b.az();
        for (int c = 0; c < 8; c++) {
            Vec3 q = b.corner(c);
            double[] at = {q.dot(of.x), q.dot(of.y), q.dot(of.z)};
            for (int k = 0; k < 3; k++) {
                of.lo[k] = Math.min(of.lo[k], at[k]);
                of.hi[k] = Math.max(of.hi[k], at[k]);
            }
        }
        return of;
    }

    private boolean face(Img from, Img to, OrientedBox b, int face, Region r, Bounds of, int down, boolean thin) {
        if (b.skin().bare(face)) return false;
        int[] c = OrientedBox.FACES.get(face);
        float[][] uv = new float[3][];
        for (int k = 0; k < 3; k++) uv[k] = b.skin().corner(face, (c[k] & 1) != 0 ? 1 : -1, (c[k] & 2) != 0 ? 1 : -1, (c[k] & 4) != 0 ? 1 : -1);
        Vec3 mid = b.corner(c[1]), one = b.corner(c[0]).sub(mid), two = b.corner(c[2]).sub(mid), n = b.faceNormal(face);
        double ax = uv[0][0] - uv[1][0], ay = uv[0][1] - uv[1][1], bx = uv[2][0] - uv[1][0], by = uv[2][1] - uv[1][1], det = ax * by - ay * bx;
        if (Math.abs(det) < 1e-6) return false;
        double nx = n.dot(of.x), ny = n.dot(of.y), nz = n.dot(of.z);
        char side = ny > 0.6 ? 'T' : ny < -0.6 ? 'B' : nz > 0.7 ? 'F' : nz < -0.7 ? 'R' : 'S';
        // Patterns are drawn for a body 10 pixels tall; on a smaller one they are as much finer, as its hide's own pixels are.
        double px = r == Region.LEG ? 16 : 16 * Math.max(1, Math.min(3, 10 / Math.max(1, 16 * (of.hi[1] - of.lo[1]))));
        double wide = px * (of.hi[0] - of.lo[0]), tall = px * (of.hi[1] - of.lo[1]), longs = px * (of.hi[2] - of.lo[2]), middle = (of.lo[0] + of.hi[0]) / 2;
        double eye = eyes == null ? longs * 0.45 : px * (of.hi[2] - eyes.dot(of.z));
        double brow = eyes == null ? tall * 0.4 : px * (of.hi[1] - eyes.dot(of.y));
        float[] at = b.skin().uv();
        int u0 = (int) Math.floor(Math.min(at[face * 4], at[face * 4 + 2]) + 0.01), u1 = (int) Math.ceil(Math.max(at[face * 4], at[face * 4 + 2]) - 0.01);
        int v0 = (int) Math.floor(Math.min(at[face * 4 + 1], at[face * 4 + 3]) + 0.01), v1 = (int) Math.ceil(Math.max(at[face * 4 + 1], at[face * 4 + 3]) - 0.01);
        boolean any = false;
        for (int y = Math.max(0, v0); y < Math.min(from.h(), v1); y++) for (int x = Math.max(0, u0); x < Math.min(from.w(), u1); x++) {
            int was = from.get(x, y);
            if (Img.alpha(was) < 128) continue;
            double du = x + 0.5 - uv[1][0], dv = y + 0.5 - uv[1][1], s = (du * by - dv * bx) / det, t = (ax * dv - ay * du) / det;
            Vec3 q = mid.add(one.scale(s)).add(two.scale(t));
            At where = new At(r, px * (q.dot(of.x) - middle), px * (of.hi[1] - q.dot(of.y)), px * (of.hi[2] - q.dot(of.z)), wide, tall, longs, side, eye, brow);
            int paint = paint(where), mark = paint >= 0 ? 0 : marking(where);
            if (paint >= 0) to.set(x, y, 0xFF000000 | wash(was, paint));
            else if (mark != 0) to.set(x, y, 0xFF000000 | mix(to.get(x, y), mark > 0 != pale(was) ? 0xF4EAD2 : 0x3A2A22, 0.74));
            int over = thin ? -1 : cloth(where);
            if (over < 0 && !thin) over = keepsake(where);
            if (over >= 0) {
                to.set(x, y + down, 0xFF000000 | over);
                any = true;
            }
        }
        return any;
    }

    /** Paint on hide: the hide's own light and shade show through it. */
    private static int wash(int hide, int paint) {
        double l = (0.3 * (hide >> 16 & 255) + 0.59 * (hide >> 8 & 255) + 0.11 * (hide & 255)) / 255, k = 0.8 + 0.4 * l;
        int out = 0;
        for (int sh = 0; sh <= 16; sh += 8) out |= (int) Math.max(0, Math.min(255, (paint >> sh & 255) * k * 0.88 + (hide >> sh & 255) * 0.12)) << sh;
        return out;
    }

    // ---- faces ---------------------------------------------------------------------------------------------------

    private static int mix(int a, int b, double k) {
        int out = 0;
        for (int sh = 0; sh <= 16; sh += 8) out |= (int) ((a >> sh & 255) * (1 - k) + (b >> sh & 255) * k) << sh;
        return out;
    }

    private static boolean pale(int c) { return 0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255) > 150; }

    /** The marking someone was born with, at a place: 1 for pale, -1 for dark, each the other way on a pale hide; 0 for none. */
    private int marking(At a) {
        if (dress.face() == 0) return 0;
        if (a.on == Region.HEAD) return switch (dress.trait(0) + 1) {
            case 1 -> (a.side == 'T' || a.side == 'F') && Math.abs(a.u) < Math.max(1.1, a.wide * 0.13) ? 1 : 0; // a blaze
            case 2 -> a.u > 0.5 && a.side != 'B' && Math.hypot(a.w - a.eye, a.v - a.brow) < 3.6 ? -1 : 0; // a patch over one eye
            case 3 -> a.side != 'T' && a.v > a.brow && Quirks.hash(31, (long) Math.floor(a.w), (long) Math.floor(a.v), a.u > 0 ? 1 : 0) < 0.24 ? -1 : 0; // freckles
            case 4 -> a.w < a.eye - 1.5 || a.v > a.brow + 3 ? 1 : 0; // a pale muzzle
            case 5 -> a.v < a.brow - 1.5 && a.w > a.eye - 1 ? -1 : 0; // a dark cap
            case 6 -> a.side == 'S' && a.w > a.eye + 1 && mod(a.v, 3) < 1.2 ? -1 : 0; // striped cheeks
            case 7 -> a.u < 0 && a.w < a.eye + 3 ? 1 : 0; // half a face pale
            default -> 0;
        };
        if (a.on == Region.HIPS || a.on == Region.CHEST) return switch (dress.trait(1)) {
            case 1 -> a.side != 'B' && a.down() < 0.7 && Quirks.hash(37, (long) Math.floor(a.w / 2), (long) Math.floor(a.round() / 2), a.u > 0 ? 1 : 0) < 0.16 ? 1 : 0; // spots
            case 2 -> a.on == Region.HIPS && a.round() < a.wide * 0.5 + a.tall * 0.22 && a.w > 1 ? -1 : 0; // a saddle
            case 3 -> a.on == Region.HIPS && a.side != 'B' && a.w > a.longs * 0.62 ? 1 : 0; // a pale rump
            default -> 0;
        };
        return a.on == Region.TAIL && dress.trait(1) == 3 && a.w > a.longs * 0.72 ? 1 : 0;
    }

    /** Something small of their own: beads or a scarf at the neck, or a cord round the tail. 0xRRGGBB, or -1. */
    private int keepsake(At a) {
        int what = dress.trait(2), own = PIGMENTS[Math.floorMod(dress.face(), PIGMENTS.length)];
        if (what == 1 && a.on == Region.NECK && Math.abs(a.w - a.longs * 0.3) < 0.9) return mod(a.round(), 2) < 1 ? own : 0xF2E9D0;
        if (what == 2 && a.on == Region.NECK && Math.abs(a.w - a.longs * 0.3) < 1.7) return Ramp.tone(Ramp.of(own), tone(a));
        if (what == 3 && a.on == Region.TAIL && Math.abs(a.w - a.longs * 0.35) < 1.3) return Ramp.tone(Ramp.of(own), tone(a));
        return -1;
    }

    private static final int[] PIGMENTS = {0xB2452A, 0x3F74A8, 0xD9A02E, 0x6E8F3C, 0x7A4F9A};

    // ---- paint ---------------------------------------------------------------------------------------------------

    private static boolean ring(double a, double b, double r, double thick) {
        double d = Math.sqrt(a * a + b * b);
        return d <= r && d > r - thick;
    }

    private static double mod(double a, double n) { return a - Math.floor(a / n) * n; }

    /** The paint at a place, or -1. */
    private int paint(At a) {
        int p = dress.paint();
        boolean flank = a.side == 'S' && a.down() > 0.12 && a.down() < 0.8;
        if (dress.war()) { // over the face, and claws down the shoulder
            if (a.on == Region.HEAD && a.side != 'B' && Math.abs(a.v - a.brow) < 5) {
                double back = a.w - a.eye;
                if (Math.abs(back) < 2.6) return Dress.SOOT;
                if (back >= 2.6 && back < 4.2) return Dress.OCHRE;
            }
            if (a.on == Region.CHEST && flank && mod(a.w + a.v * 0.5, 4) < 2 && a.w < a.longs * 0.6) return Dress.OCHRE;
        }
        if (dress.noble()) return -1;
        if (a.on == Region.TAIL) return a.side != 'B' && dress.job() != Dress.Job.PLAIN && mod(a.w, 6) < 2 && a.w > a.longs * 0.45 ? p : -1;
        return switch (dress.job()) {
            case GATHERER -> { // seeds sown in rows along the flank
                if ((a.on == Region.HIPS || a.on == Region.CHEST) && flank && mod(a.w, 4) < 2 && mod(a.v, 5) < 2) yield p;
                yield a.on == Region.HEAD && a.side == 'S' && mod(a.w, 3) < 1.5 && a.down() > 0.55 && a.down() < 0.68 && a.w > a.longs * 0.4 ? p : -1;
            }
            case HUNTER -> { // claw marks, and a mask over the eyes
                if (a.on == Region.HIPS && flank && mod(a.w - a.v * 0.6, 5) < 2.2 && a.w > 1 && a.w < a.longs - 1) yield p;
                yield a.on == Region.HEAD && a.side != 'B' && Math.abs(a.w - a.eye) < 2.6 && Math.abs(a.v - a.brow) < 4.5 ? p : -1;
            }
            case BUILDER -> { // a hand on each haunch
                yield a.on == Region.HIPS && a.side == 'S' && hand(a.w - a.longs * 0.5, a.v - a.tall * 0.42) ? p : -1;
            }
            case GUARD -> { // broad chevrons on the haunch, a bar down the face
                if (a.on == Region.HIPS && flank && mod(a.w + Math.abs(a.v - a.tall * 0.45), 6) < 3) yield p;
                yield a.on == Region.HEAD && (a.side == 'T' || a.side == 'F') && Math.abs(a.v - a.brow) < 7 && Math.abs(a.u) < Math.max(1, a.wide * 0.12) ? p : -1;
            }
            case TRADER -> a.on == Region.HEAD && a.side == 'S' && a.down() > 0.45 && a.down() < 0.8 && a.w > a.longs * 0.45 && Math.abs(mod(a.w, 6) - 3) > a.v - a.tall * 0.45 && Math.abs(mod(a.w, 6) - 3) < a.v - a.tall * 0.45 + 1.6 ? p : -1;
            case HEALER -> { // rings within rings
                double w = a.w - a.longs * 0.5, v = a.v - a.tall * 0.45, r = Math.min(a.longs, a.tall) * 0.36;
                if (a.on == Region.HIPS && a.side == 'S' && (ring(w, v, r, 1.4) || ring(w, v, r * 0.45, 9))) yield p;
                yield a.on == Region.HEAD && (a.side == 'T' || a.side == 'F') && ring(a.u, a.w - a.eye - 1, Math.max(2.4, a.wide * 0.22), 1.4) ? p : -1;
            }
            case CHIEF -> a.on == Region.HEAD && a.side != 'B' && a.w > a.eye - 3 && Math.abs(a.v - a.brow) < 6 && mod(a.w - a.eye + 3, 4) < 2 ? p
                    : a.on == Region.HIPS && flank && mod(a.w, 6) < 3 && a.v < a.tall * (0.35 + 0.1 * mod(Math.floor(a.w / 6), 3)) ? p : -1;
            default -> -1;
        };
    }

    /** A painted hand, a palm with four fingers up and a thumb. */
    private static boolean hand(double x, double y) {
        if (Math.abs(x) <= 2.5 && y > -1 && y < 3.5) return true;
        if (y <= -1 && y > -4.5 && Math.abs(x) <= 3.5 && mod(x + 3.5, 2) < 1.2) return true;
        return x > 2 && x < 5 && y > -0.5 && y < 1;
    }

    // ---- cloth ---------------------------------------------------------------------------------------------------

    /** A tone from where on the body it is: lit above, darker down the side. */
    private static double tone(At a) {
        return a.side == 'T' ? 1 : a.side == 'B' ? 3 : a.side == 'F' ? 1.5 : 1.75 + 0.8 * a.down();
    }

    private static int weave(int[] ramp, At a, double tone) {
        boolean over = mod(Math.floor(a.w / 1.4) + Math.floor(a.round() / 1.4), 2) < 1;
        return Ramp.tone(ramp, tone + (over ? -0.5 : 0.25));
    }

    /** A band round the body, {@code from} to {@code to} pixels back, with darker edges. */
    private static int band(int[] ramp, At a, double from, double to) {
        if (a.w < from || a.w > to) return -1;
        boolean edge = a.w < from + 0.8 || a.w > to - 0.8;
        return Ramp.tone(ramp, tone(a) + (edge ? 1 : 0));
    }

    /** A piece laid over the back that hangs down each side as far as {@code hem}, a share of the height, with a fringe. */
    private static boolean over(At a, double hem, double from, double to) {
        double fringe = mod(a.w, 2.6) < 1.3 ? 1.6 : 0;
        return a.w >= from && a.w <= to && a.side != 'B' && a.v <= a.tall * hem + fringe;
    }

    /** The cloth at a place, 0xRRGGBB, or -1. */
    private int cloth(At a) {
        double t = tone(a);
        boolean chest = a.on == Region.CHEST, hips = a.on == Region.HIPS, neck = a.on == Region.NECK;
        switch (dress.job()) {
            case PLAIN -> {
                if (chest) return band(cloth, a, a.longs * 0.12, a.longs * 0.12 + 2.6);
            }
            case GATHERER -> { // a straw sash and a cape of leaves
                if (hips) return a.w > a.longs * 0.12 && a.w < a.longs * 0.12 + 5 ? a.w > a.longs * 0.12 + 1.6 && a.w < a.longs * 0.12 + 3.2 ? Ramp.tone(cloth, t) : weave(straw, a, t) : -1;
                if (chest && over(a, 0.34, 0, a.longs * 0.6)) {
                    double leaf = mod(a.round() + (mod(Math.floor(a.w / 3), 2) < 1 ? 0 : 1.5), 3);
                    return Ramp.tone(herb, t + (leaf < 1 ? -0.5 : 0.5) + (mod(a.w, 3) < 0.9 ? 1 : 0));
                }
            }
            case HUNTER -> { // a pelt over the shoulders, its hem as it was torn
                if (chest) {
                    double torn = 2.4 * Quirks.hash(77, 5, (long) Math.floor(a.w / 2), 0);
                    if (a.side != 'B' && a.w < a.longs * 0.72 && a.v < a.tall * 0.5 + torn) {
                        double lock = Quirks.hash(77, (long) Math.floor(a.w), (long) Math.floor((a.round() + 2 * Quirks.hash(77, 9, (long) Math.floor(a.w), 1)) / 3), 2);
                        return Ramp.tone(fur, t + (lock < 0.35 ? 0.8 : lock > 0.75 ? -0.8 : 0) + (a.v > a.tall * 0.5 ? 0.6 : 0));
                    }
                }
                if (hips) return band(leather, a, a.longs * 0.1, a.longs * 0.1 + 2);
            }
            case BUILDER -> { // a harness: two straps, a belt and a bib
                if (chest) {
                    int strap = band(leather, a, a.longs * 0.2, a.longs * 0.2 + 2.4);
                    if (strap >= 0) return strap;
                    if (a.side == 'F' && Math.abs(a.u) < a.wide * 0.34 && a.down() > 0.2) return Ramp.tone(leather, t + (Math.abs(a.u) > a.wide * 0.34 - 1 ? -1 : 0.3));
                }
                if (chest || hips) if ((a.side == 'T') && Math.abs(Math.abs(a.u) - a.wide * 0.3) < 1.2) return Ramp.tone(leather, t + 0.4);
                if (hips && a.w > a.longs * 0.3 && a.w < a.longs * 0.3 + 4) {
                    double in = a.w - a.longs * 0.3;
                    return in < 1 || in > 3 ? Ramp.tone(leather, t + 0.8) : mod(a.round(), 5) < 1.4 ? 0xE2C98A : Ramp.tone(cloth, t);
                }
            }
            case GUARD -> { // thick hide with studs of bone, edged in the tribe's colour
                if (chest && over(a, 0.72, 0, a.longs)) {
                    if (a.v > a.tall * 0.72 - 1.8) return Ramp.tone(cloth, t);
                    if (mod(a.w, 5) < 1.4 && mod(a.round() + 1, 5) < 1.4) return mod(a.w, 5) < 0.7 ? 0xF2E9D0 : 0xCDBE98;
                    return Ramp.tone(leather, t + (mod(a.w, 5) > 3.8 ? 0.9 : 0.2));
                }
                if (neck && a.w > a.longs * 0.45) return Ramp.tone(leather, t + (mod(a.w, 3) < 1 ? 1 : 0));
            }
            case TRADER -> { // a striped blanket from the shoulders to the tail
                if ((chest || hips) && over(a, 0.62, chest ? a.longs * 0.25 : 0, chest ? a.longs : a.longs * 0.8)) {
                    double k = mod(a.round(), 12);
                    if (k < 3.4) return weave(cloth, a, t);
                    if (k < 4.6 || k >= 10.8) return Ramp.tone(wool, t - 0.4);
                    if (k >= 7 && k < 8.6 && Math.abs(mod(a.w, 6) - 3) < 1.8) return Ramp.tone(wool, t);
                    return weave(Ramp.of(0x9A3F2B), a, t);
                }
            }
            case HEALER -> { // a pale shawl over neck and shoulders
                if (neck && a.w > a.longs * 0.35 || chest && over(a, 0.6 - 0.25 * a.w / a.longs, 0, a.longs * 0.8)) {
                    double hem = a.tall * (0.6 - 0.25 * a.w / a.longs);
                    if (chest && (a.v > hem - 2 || a.w > a.longs * 0.8 - 2)) return Ramp.tone(cloth, t);
                    if (chest && a.v > hem - 3.4 && mod(a.w, 3) < 1.4) return Ramp.tone(cloth, t);
                    return Ramp.tone(wool, t - 0.3 + (mod(a.w + a.v * 0.4, 5) < 1 ? 0.7 : 0));
                }
                if (hips) return band(cloth, a, a.longs * 0.1, a.longs * 0.1 + 2);
            }
            case CHIEF -> { // a cloak of the tribe's colour, with a bone border
                if ((chest || hips) && over(a, 0.66, 0, chest ? a.longs : a.longs * 0.7)) {
                    if (a.v > a.tall * 0.66 - 1.4) return Ramp.tone(wool, t - 0.3);
                    if (a.v > a.tall * 0.66 - 4 && Math.abs(mod(a.w, 4) - 2) < 1) return Ramp.tone(wool, t);
                    return Ramp.tone(cloth, t + (mod(a.w, 7) < 1 ? 0.7 : 0));
                }
            }
            case LORD, RULER -> { // plate over the chest, mail at the neck, and a long cloak with a border and a sign on each side
                int[] metal = dress.job() == Dress.Job.RULER ? GOLD : IRON;
                double hem = 0.8;
                if ((chest || hips) && over(a, hem, 0, a.longs) && !(chest && a.side == 'F')) {
                    double up = a.tall * hem - a.v;
                    if (up < 1.6) return Ramp.tone(GOLD, t - 0.3);
                    if (dress.job() == Dress.Job.RULER && up > 2.8 && up < 4) return Ramp.tone(GOLD, t - 0.3);
                    double w = a.w - a.longs / 2, v = a.v - a.tall * 0.36, r = Math.abs(w) + Math.abs(v);
                    if (hips && a.side == 'S' && (r < 1.6 || r > 2.6 && r < 4.2)) return Ramp.tone(GOLD, t - 0.3);
                    return Ramp.tone(cloth, t + (mod(a.w, 5) < 1 ? 0.8 : 0));
                }
                if (chest) return Ramp.tone(metal, t + (Math.abs(a.u) < 0.7 ? -0.9 : mod(a.v, 4) < 1 ? 0.9 : 0));
                if (neck) return Ramp.tone(metal, t + 0.6 + (mod(a.w + (mod(Math.floor(a.round() / 1.5), 2) < 1 ? 0 : 1), 2) < 1 ? 0.9 : -0.3));
            }
            default -> { }
        }
        if (dress.noble()) { // greaves
            if (a.on != Region.LEG || a.tall <= 4 || a.down() < 0.25 || a.down() > 0.85) return -1;
            boolean rim = a.down() < 0.36 || a.down() > 0.74;
            return Ramp.tone(rim || dress.job() == Dress.Job.RULER ? GOLD : IRON, 1.6 + (rim ? 0 : a.side == 'F' ? -0.6 : 0.5));
        }
        // Wraps round the shins of all who work.
        if (a.on == Region.LEG && dress.job() != Dress.Job.PLAIN && a.tall > 4 && a.down() > 0.3 && a.down() < 0.8 && mod(a.v + a.w * 0.4, 3) < 1.9) return Ramp.tone(dress.job() == Dress.Job.HEALER ? wool : leather, 1.8 + (mod(a.v + a.w * 0.4, 3) < 0.9 ? 0.8 : 0));
        return -1;
    }
}
