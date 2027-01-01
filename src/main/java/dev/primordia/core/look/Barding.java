package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher.ArmourSlot;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Armour made for a creature's body (docs/creature-armour.md): a helmet that leaves its eyes, ears and horns free, plates that lap down its
 * back over a breastplate and a girth, plates on its thighs, and boots its claws come out of. Each piece is cut once, to the body as it
 * stands at rest, and then rides the {@link WearPoints} of whatever pose the body is in, so nothing has to be measured again.
 *
 * <p>Right-handed like all of the rig: x to the creature's right, y up, z ahead, in blocks.
 */
public final class Barding {
    private Barding() {}

    /** How a material is worked: what shapes its armour has, and how {@link BardingPainter} draws it. */
    public enum Style {
        LEATHER(2, false), HIDE(2, false), CHAIN(2, false), PLATE(3, true), GOLD(3, true), GEM(3, true), DARK(3, true), SHELL(1, true);

        /** Plates over the chest, and whether it is hard enough to stand off the body. */
        final int lames;
        final boolean hard;

        Style(int lames, boolean hard) {
            this.lames = lames;
            this.hard = hard;
        }

        /** By the name of a material's texture, Minecraft's, ours or another mod's. {@code dyed}: it takes dye. */
        public static Style of(String name, boolean dyed) {
            if (name.equals("hide")) return HIDE;
            if (name.contains("leather")) return LEATHER;
            if (name.contains("chain")) return CHAIN;
            if (name.contains("gold")) return GOLD;
            if (name.contains("diamond")) return GEM;
            if (name.contains("netherite")) return DARK;
            if (name.contains("turtle")) return SHELL;
            return dyed ? LEATHER : PLATE;
        }
    }

    /** What a box is, for the painter. */
    public enum Role { PLATE, SIDE, SLEEVE, BAND, STRAP, RIDGE, SPIKE, GEM, PLUME }

    /**
     * One box of armour on a frame of the body: its middle and axes in that frame's own measure.
     *
     * @param frame which of {@link WearPoints#frames} it rides
     */
    public record Plate(int frame, Vec3 at, Vec3 ax, Vec3 ay, Vec3 az, double hx, double hy, double hz, Role role) {
        /** Its size in whole pixels of its picture, {@link #FINE} to one of the body's. */
        int px(double half) { return Math.max(1, (int) Math.round(2 * half * FINE / CreatureLook.PX)); }
    }

    /** One piece of armour for one body: its boxes, and where each has its picture. */
    public record Piece(List<Plate> plates, List<Skin> skins, int w, int h) {
        /** The boxes in a pose. Empty for a piece this body has nowhere to wear. */
        public List<OrientedBox> in(WearPoints pose) {
            List<OrientedBox> out = new ArrayList<>(plates.size());
            for (int i = 0; i < plates.size(); i++) {
                Plate p = plates.get(i);
                CreatureLook.Frame f = p.frame < pose.frames().size() ? pose.frames().get(p.frame) : null;
                if (f != null) out.add(OrientedBox.skinned(WearPoints.at(f, p.at), WearPoints.turn(f, p.ax), WearPoints.turn(f, p.ay), WearPoints.turn(f, p.az), p.hx, p.hy, p.hz, skins.get(i)));
            }
            return out;
        }
    }

    private static final double PX = CreatureLook.PX;

    /** How many pixels armour has to one of the body's: most plates are only four or five of those wide, too few to draw rivets, rings or a seam with. */
    private static final int FINE = 2;

    /** How much higher a crown sits when there is a helmet under it, in blocks. */
    public static final double CROWN_LIFT = 1.8 * PX;

    /** Cuts a piece to a body that stands at rest. */
    public static Piece cut(List<OrientedBox> boxes, WearPoints rest, ArmourSlot slot, Style style) {
        Cutter c = new Cutter(boxes, rest, style);
        switch (slot) {
            case HEAD -> c.helmet();
            case CHEST -> c.chestplate();
            case LEGS -> c.leggings();
            case FEET -> c.boots();
        }
        return BardingPainter.lay(c.out);
    }

    /** How far some boxes reach along three axes. */
    private record Span(double x0, double x1, double y0, double y1, double z0, double z1) {
        double y(double k) { return y0 + (y1 - y0) * k; }
        double z(double k) { return z0 + (z1 - z0) * k; }
        double cx() { return (x0 + x1) / 2; }
        double cy() { return (y0 + y1) / 2; }
        double cz() { return (z0 + z1) / 2; }
        double hx() { return (x1 - x0) / 2; }
        double hy() { return (y1 - y0) / 2; }
        double hz() { return (z1 - z0) / 2; }
    }

    private static final class Cutter {
        final List<Plate> out = new ArrayList<>();
        final List<OrientedBox> boxes;
        final WearPoints rest;
        final Style style;
        /** How thick a plate is. */
        final double t;
        /** What is being worked on: the frame plates go on, and the frame they are measured in. */
        int on;
        CreatureLook.Frame by;

        Cutter(List<OrientedBox> boxes, WearPoints rest, Style style) {
            this.boxes = boxes;
            this.rest = rest;
            this.style = style;
            OrientedBox chest = WearPoints.biggest(solid(rest.chest()));
            double size = chest == null ? 1 : Math.max(0.55, Math.min(1.5, Math.cbrt(WearPoints.volume(chest)) / (3.5 * PX)));
            t = PX * size * (style.hard ? 0.8 : 0.55);
        }

        /** The boxes of a range that make its shape: no tufts, spines or fins. */
        List<OrientedBox> solid(int[]... ranges) {
            List<OrientedBox> all = new ArrayList<>(), some = new ArrayList<>();
            for (int[] r : ranges) all.addAll(boxes.subList(r[0], r[1]));
            OrientedBox most = WearPoints.biggest(all);
            for (OrientedBox b : all) if (WearPoints.volume(b) >= 0.05 * WearPoints.volume(most) && Math.min(b.hx(), Math.min(b.hy(), b.hz())) > 0.6 * PX) some.add(b);
            return some.isEmpty() && most != null ? List.of(most) : some;
        }

        Span span(List<OrientedBox> of) {
            double[] lo = {9e9, 9e9, 9e9}, hi = {-9e9, -9e9, -9e9};
            for (OrientedBox b : of) {
                Vec3 c = WearPoints.local(by, b.center().sub(by.o())), x = WearPoints.local(by, b.ax()).scale(b.hx()), y = WearPoints.local(by, b.ay()).scale(b.hy()), z = WearPoints.local(by, b.az()).scale(b.hz());
                double[] m = {c.x(), c.y(), c.z()}, r = {Math.abs(x.x()) + Math.abs(y.x()) + Math.abs(z.x()), Math.abs(x.y()) + Math.abs(y.y()) + Math.abs(z.y()), Math.abs(x.z()) + Math.abs(y.z()) + Math.abs(z.z())};
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], m[i] - r[i]);
                    hi[i] = Math.max(hi[i], m[i] + r[i]);
                }
            }
            return new Span(lo[0], hi[0], lo[1], hi[1], lo[2], hi[2]);
        }

        /** How far out from a point of {@link #by} the boxes go that way: the farthest side a line leaves them by, or {@code none}. */
        double reach(List<OrientedBox> of, double x, double y, double z, Vec3 way, double none) {
            Vec3 from = WearPoints.at(by, new Vec3(x, y, z)), dir = WearPoints.turn(by, way);
            double far = -9e9;
            for (OrientedBox b : of) {
                Vec3 d = b.center().sub(from);
                double in = -9e9, leave = 9e9;
                Vec3[] ax = {b.ax(), b.ay(), b.az()};
                double[] h = {b.hx(), b.hy(), b.hz()};
                for (int i = 0; i < 3 && in <= leave; i++) {
                    double e = d.dot(ax[i]), f = dir.dot(ax[i]);
                    if (Math.abs(f) < 1e-9) {
                        if (Math.abs(e) > h[i]) leave = -9e9;
                        continue;
                    }
                    double a = (e - h[i]) / f, c = (e + h[i]) / f;
                    in = Math.max(in, Math.min(a, c));
                    leave = Math.min(leave, Math.max(a, c));
                }
                if (in <= leave && leave > 0) far = Math.max(far, leave);
            }
            return far < -8e9 ? none : far;
        }

        void add(Role role, double x, double y, double z, double hx, double hy, double hz) { add(role, x, y, z, hx, hy, hz, 0, 0, 0); }

        /** A box in {@link #by}, turned by degrees about that frame's x, then z, then y. */
        void add(Role role, double x, double y, double z, double hx, double hy, double hz, double rx, double ry, double rz) {
            if (hx <= 1e-4 || hy <= 1e-4 || hz <= 1e-4) return;
            CreatureLook.Frame to = rest.frames().get(on);
            out.add(new Plate(on, WearPoints.local(to, WearPoints.at(by, new Vec3(x, y, z)).sub(to.o())), way(to, new Vec3(1, 0, 0), rx, ry, rz), way(to, new Vec3(0, 1, 0), rx, ry, rz), way(to, new Vec3(0, 0, 1), rx, ry, rz),
                    hx, hy, hz, role));
        }

        private Vec3 way(CreatureLook.Frame to, Vec3 v, double rx, double ry, double rz) {
            double a = Math.toRadians(rx), c = Math.cos(a), s = Math.sin(a);
            v = new Vec3(v.x(), v.y() * c - v.z() * s, v.y() * s + v.z() * c);
            a = Math.toRadians(rz); c = Math.cos(a); s = Math.sin(a);
            v = new Vec3(v.x() * c - v.y() * s, v.x() * s + v.y() * c, v.z());
            a = Math.toRadians(ry); c = Math.cos(a); s = Math.sin(a);
            v = new Vec3(v.x() * c + v.z() * s, v.y(), v.z() * c - v.x() * s);
            return WearPoints.local(to, WearPoints.turn(by, v));
        }

        // ------------------------------------------------------------------------------------------ body

        /** A plate across the back from {@code z0} to {@code z1} and one down each side. Each that lies further forward stands a little higher, and laps the next. */
        void lame(List<OrientedBox> body, double z0, double z1, double lift, double hang) {
            double zm = (z0 + z1) / 2, hz = (z1 - z0) / 2, r = 0.8 * hz;
            Span s = span(body);
            double wide = 0, mid = 0, low = 9e9, ridge = -9e9;
            double[] zs = {zm - r, zm, zm + r}, tops = new double[9];
            for (double z : zs) {
                for (int side = -1; side <= 1; side += 2) for (double y : new double[]{s.y(0.45), s.y(0.6)}) mid = Math.max(mid, reach(body, 0, y, z, new Vec3(side, 0, 0), 0));
                low = Math.min(low, s.cy() - reach(body, 0, s.cy(), z, new Vec3(0, -1, 0), 0));
            }
            if (mid == 0) return;
            for (double z : zs) ridge = Math.max(ridge, s.cy() + high(reach(body, 0, s.cy(), z, new Vec3(0, 1, 0), 0), reach(body, 0.3 * mid, s.cy(), z, new Vec3(0, 1, 0), 0), reach(body, -0.3 * mid, s.cy(), z, new Vec3(0, 1, 0), 0)));
            // Across the top it is as wide as the body is just under it: on a peaked back the sides lean like a roof's.
            for (double z : zs) for (int side = -1; side <= 1; side += 2) wide = Math.max(wide, reach(body, 0, ridge - 1.5 * PX, z, new Vec3(side, 0, 0), 0));
            wide = Math.max(wide, 0.4 * mid);
            for (int i = 0; i < 9; i++) tops[i] = s.cy() + reach(body, (i % 3 - 1) * 0.6 * wide, s.cy(), zs[i / 3], new Vec3(0, 1, 0), 0);
            // As high as the back is there, and sloping as it does; a lone bump comes through.
            double rear = high(tops[0], tops[1], tops[2]), fore = high(tops[6], tops[7], tops[8]), lean = Math.max(-16, Math.min(16, -Math.toDegrees(Math.atan2(fore - rear, 2 * r))));
            double up = Math.max((rear + fore) / 2, high(tops[3], tops[4], tops[5])) + lift, half = wide + lift, down = (up - low) * hang / 2; // a lone bump comes through
            // The sides lean out as the flanks do.
            double flare = Math.toDegrees(Math.atan2(Math.max(0, mid - wide), Math.max(PX, up - s.y(0.55)))) + (style.hard ? 4 : 1);
            add(Role.PLATE, 0, up + t / 2, zm, half + 0.3 * t, t / 2, hz, lean, 0, 0);
            for (int side = -1; side <= 1; side += 2) {
                double a = Math.toRadians(flare);
                add(Role.SIDE, side * (half + t / 2 + Math.sin(a) * down), up + t - Math.cos(a) * down, zm, t / 2, down, hz * 0.97, 0, 0, side * flare);
            }
            switch (style) {
                case PLATE -> add(Role.RIDGE, 0, up + t, zm, t * 0.6, t * 0.6, hz * 0.98, lean, 0, 0);
                case GOLD -> {
                    add(Role.RIDGE, 0, up + t, zm, t * 1.2, t * 0.5, hz * 0.98, lean, 0, 0);
                    add(Role.GEM, 0, up + 1.6 * t, zm, t * 0.8, t * 0.5, t * 0.8, 0, 45, 0);
                }
                case GEM -> add(Role.GEM, 0, up + t, zm, t * 1.5, t * 1.5, hz * 0.8, 0, 0, 45);
                case DARK -> add(Role.SPIKE, 0, up + 1.6 * t, zm - hz * 0.2, t * 0.8, t * 2, hz * 0.55, -28, 0, 0);
                default -> {}
            }
        }

        /** The highest of three, or the middle one if the highest stands out. */
        private static double high(double a, double b, double c) {
            double most = Math.max(a, Math.max(b, c)), mid = Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
            return most - mid > 0.8 * PX ? mid + 0.4 * PX : most;
        }

        void chestplate() {
            if (rest.frames().get(WearPoints.CHEST) == null) return;
            on = WearPoints.CHEST;
            by = upright(rest.frames().get(on));
            List<OrientedBox> chest = solid(rest.chest());
            Span s = span(chest);
            double long1 = s.z1() - s.z0(), lap = long1 * 0.06;
            int n = long1 < 4 * PX ? Math.min(2, style.lames) : style.lames;
            for (int i = 0; i < n; i++) lame(chest, s.z(0.02 + 0.94 * i / n) - lap, s.z(0.02 + 0.94 * (i + 1) / n), 0.25 * t + i * 0.45 * t, style.hard ? 0.42 + 0.06 * i : 0.62);
            // The girth, under the belly, and the breastplate on the front of the chest.
            double wide = Math.max(reach(chest, 0, s.cy(), s.cz(), new Vec3(1, 0, 0), 0), reach(chest, 0, s.cy(), s.cz(), new Vec3(-1, 0, 0), 0)), low = reach(chest, 0, s.cy(), s.cz(), new Vec3(0, -1, 0), 0);
            if (wide > 0 && low > 0) add(Role.STRAP, 0, s.cy() - low / 2, s.z(0.4), wide + 0.3 * t, low / 2 + 0.3 * t, Math.max(PX * 0.7, 0.05 * long1));
            double y = s.y(0.36), half = 0.72 * wide, front = -9e9;
            for (double x : new double[]{-0.6, 0, 0.6}) for (double k : new double[]{0.2, 0.4}) front = Math.max(front, s.cz() + reach(boxes.subList(rest.chest()[0], rest.chest()[1]), x * half, s.y(k), s.cz(), new Vec3(0, 0, 1), -9e9));
            if (front > -8e9) {
                double tall = 0.3 * (s.y1() - s.y0());
                if (style.hard) {
                    for (int side = -1; side <= 1; side += 2) add(Role.PLATE, side * half * 0.49, y, front + t * 0.9, half * 0.52, tall, t / 2, 0, side * 14, 0);
                    add(style == Style.GEM || style == Style.GOLD ? Role.GEM : Role.RIDGE, 0, y, front + 1.7 * t, t * 0.9, style == Style.GEM || style == Style.GOLD ? t * 1.3 : tall * 0.95, t * 0.7, 0, 0, style == Style.GEM ? 45 : 0);
                } else add(Role.PLATE, 0, y, front + t * 0.6, half, tall, t / 2);
            }
            // Over the shoulders of the front legs.
            for (int i = 0; i < rest.limbs().size(); i++) if (shoulder(i)) pauldron(i);
        }

        /** Whether a leg is one of the front ones, whose shoulders a chestplate covers. */
        private boolean shoulder(int leg) {
            double ahead = rest.limbs().stream().mapToDouble(WearPoints.Limb::seg).max().orElse(0);
            return rest.limbs().get(leg).seg() > ahead - 0.06 && (ahead > 0.45 || rest.limbs().size() <= 2);
        }

        /** The frame with its up kept as near to the world's as its axes allow, and ahead still ahead. */
        private CreatureLook.Frame upright(CreatureLook.Frame f) { return lined(f, new Vec3(1, 0, 0)); }

        /** The axes of a box told apart: x is the one that looks most the given way, y the one that looks most up, z the one left, ahead. */
        private CreatureLook.Frame lined(CreatureLook.Frame f, Vec3 outward) {
            Vec3[] a = {f.x(), f.y(), f.z()};
            int x = 0;
            for (int i = 1; i < 3; i++) if (Math.abs(a[i].dot(outward)) > Math.abs(a[x].dot(outward)) + 1e-6) x = i;
            int y = x == 0 ? 1 : 0, z = 3 - x - y;
            if (Math.abs(a[z].y()) > Math.abs(a[y].y())) {
                int k = y;
                y = z;
                z = k;
            }
            return new CreatureLook.Frame(f.o(), facing(a[x], outward), facing(a[y], Vec3.UP), facing(a[z], new Vec3(0, 0, 1)));
        }

        private static Vec3 facing(Vec3 a, Vec3 way) { return a.dot(way) < 0 ? a.scale(-1) : a; }

        /** Turns to a bone of a leg, measured with x outward. False if it has none. */
        private boolean limb(int leg, int bone) {
            on = WearPoints.LIMBS + 4 * leg + bone;
            CreatureLook.Frame f = rest.frames().get(on);
            if (f == null) return false;
            by = lined(f, new Vec3(rest.limbs().get(leg).side(), 0, 0));
            return true;
        }

        /** The box that a bone of a leg is, without the tufts and spurs on it. */
        private List<OrientedBox> bone(int leg, int bone) {
            int[] r = rest.limbs().get(leg).bones()[bone];
            return List.of(WearPoints.biggest(boxes.subList(r[0], r[1])));
        }

        /** How far the whole leg goes one way from the middle of a place on a bone, so that no plate there is lost in it. */
        private double over(int leg, double y, double z, double wide, double tall, boolean ahead, double none) {
            int[][] r = rest.limbs().get(leg).bones();
            List<OrientedBox> all = boxes.subList(r[WearPoints.THIGH][0], r[WearPoints.THIGH][1]), more = boxes.subList(r[WearPoints.HAUNCH][0], r[WearPoints.HAUNCH][1]);
            double[] found = new double[5];
            for (int i = 0; i < 5; i++) {
                double a = i == 0 ? 0 : i < 3 ? -0.6 : 0.6, b = i == 0 ? 0 : i % 2 == 0 ? -0.6 : 0.6;
                Vec3 way = ahead ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
                double x = ahead ? a * wide : 0, h = y + b * tall, d = ahead ? z : z + a * wide;
                found[i] = Math.max(reach(all, x, h, d, way, 0), reach(more, x, h, d, way, 0));
            }
            java.util.Arrays.sort(found);
            return Math.max(none, (ahead ? z : 0) + (found[4] - found[3] > 2 * PX ? found[3] : found[4]));
        }

        void pauldron(int leg) {
            int b = rest.frames().get(WearPoints.LIMBS + 4 * leg + WearPoints.HAUNCH) != null ? WearPoints.HAUNCH : WearPoints.THIGH;
            if (!limb(leg, b)) return;
            Span s = span(bone(leg, b));
            double tall = s.y1() - s.y0(), hz = s.hz() + t;
            s = new Span(s.x0(), over(leg, s.y(0.66), s.cz(), s.hz(), tall * 0.25, false, s.x1()), s.y0(), s.y1(), s.z0(), s.z1());
            if (!style.hard) {
                add(Role.SIDE, s.x1() + t / 2, s.y(0.7), s.cz(), t / 2, tall * 0.34, hz * 0.95, 0, 0, 4);
                return;
            }
            add(Role.PLATE, s.x1() - s.hx() * 0.45 + t, s.y1() + t * 0.6, s.cz(), s.hx() * 0.5 + t, t / 2, hz * 0.9);
            add(Role.SIDE, s.x1() + t * 1.9, s.y(0.82), s.cz(), t / 2, tall * 0.2, hz, 0, 0, 10);
            add(Role.SIDE, s.x1() + t * 1.1, s.y(0.56), s.cz(), t / 2, tall * 0.2, hz * 0.85, 0, 0, 10);
            switch (style) {
                case DARK -> {
                    add(Role.SPIKE, s.x1() + 2.4 * t, s.y1() + 2.2 * t, s.cz(), t * 0.9, t * 2.6, t * 0.9, 0, 0, -28);
                    add(Role.SPIKE, s.x1() + 2.2 * t, s.y1() + 1.2 * t, s.z(0.15), t * 0.7, t * 1.8, t * 0.7, -20, 0, -28);
                }
                case GEM -> add(Role.GEM, s.x1() + 2.6 * t, s.y(0.86), s.cz(), t * 0.8, t * 1.5, t * 1.5, 45, 0, 0);
                case GOLD -> add(Role.RIDGE, s.x1() + 1.6 * t, s.y1() + 1.2 * t, s.cz(), t * 0.5, t * 1.3, hz * 0.8, 0, 0, -12);
                default -> {}
            }
        }

        void leggings() {
            if (rest.frames().get(WearPoints.HIPS) != null) { // over the rump
                on = WearPoints.HIPS;
                by = upright(rest.frames().get(on));
                List<OrientedBox> hips = solid(rest.hips());
                Span s = span(hips);
                int n = style.hard && s.z1() - s.z0() > 4 * PX ? 2 : 1;
                for (int i = 0; i < n; i++) lame(hips, s.z(0.08 + 0.88 * i / n), s.z(0.08 + 0.88 * (i + 1) / n), 0.05 * t + 0.4 * t * i, style.hard ? 0.38 : 0.55);
            }
            for (int i = 0; i < rest.limbs().size(); i++) {
                // The haunch is the outside of a leg that has one. On a front leg the chestplate has the upper half.
                int b = rest.frames().get(WearPoints.LIMBS + 4 * i + WearPoints.HAUNCH) != null ? WearPoints.HAUNCH : WearPoints.THIGH;
                if (!limb(i, b)) continue;
                Span s = span(bone(i, b));
                double tall = s.y1() - s.y0(), high = shoulder(i) ? 0.44 : 0.78, half = (high - 0.06) / 2;
                double side = over(i, s.y(0.06 + half), s.cz(), s.hz(), tall * half, false, s.x1()), fore = over(i, s.y(0.25), s.cz(), s.hx(), tall * 0.19, true, s.z1());
                add(Role.SIDE, side + t * 0.6, s.y(0.06 + half), s.cz(), t / 2, tall * half, s.hz() * 0.94 + t * 0.3, 0, 0, style.hard ? 3 : 0);
                add(Role.PLATE, s.cx(), s.y(0.25), fore + t * 0.5, s.hx() * 0.9, tall * 0.19, t / 2);
                add(Role.STRAP, s.cx(), s.y(0.2), s.cz(), s.hx() + 0.25 * t, Math.min(PX * 0.6, tall * 0.08), s.hz() + 0.25 * t);
                if (style.hard && limb(i, WearPoints.SHIN)) { // the knee
                    Span k = span(bone(i, WearPoints.SHIN));
                    add(Role.RIDGE, k.cx(), k.y1() - t, k.z1() + t * 0.8, k.hx() * 0.75, Math.max(1.2 * t, 0.12 * (k.y1() - k.y0())), t * 0.9);
                }
            }
        }

        void boots() {
            for (int i = 0; i < rest.limbs().size(); i++) {
                if (limb(i, WearPoints.SHIN)) {
                    Span s = span(bone(i, WearPoints.SHIN));
                    double tall = s.y1() - s.y0(), pad = 0.3 * t, top = s.y(0.66);
                    add(Role.SLEEVE, s.cx(), (top + s.y(0.04)) / 2, s.cz(), s.hx() + pad, (top - s.y(0.04)) / 2, s.hz() + pad);
                    add(Role.BAND, s.cx(), top, s.cz(), s.hx() + pad + 0.5 * t, Math.max(0.5 * PX, 0.06 * tall), s.hz() + pad + 0.5 * t);
                    if (style.hard) add(Role.RIDGE, s.cx(), s.y(0.38), s.z1() + pad + 0.3 * t, Math.max(0.7 * t, s.hx() * 0.3), tall * 0.24, 0.5 * t);
                    if (style == Style.DARK) add(Role.SPIKE, s.x1() + pad, s.y(0.62), s.z0() - t, 0.5 * t, t, 1.9 * t, -25, 0, 0); // a spur
                }
                if (limb(i, WearPoints.FOOT)) {
                    Span s = span(bone(i, WearPoints.FOOT));
                    add(Role.SLEEVE, s.cx(), s.cy() + 0.3 * t, s.cz() - 0.06 * s.hz(), s.hx() + 0.45 * t, s.hy() + 0.3 * t - 0.002, s.hz() * 0.94 + 0.3 * t);
                    if (style.hard) add(Role.RIDGE, s.cx(), s.y1() + 0.5 * t, s.z(0.72), s.hx() * 0.8, 0.6 * t, s.hz() * 0.26);
                }
            }
        }

        // ------------------------------------------------------------------------------------------ head

        void helmet() {
            on = WearPoints.HEAD;
            by = rest.frames().get(on);
            OrientedBox skull = by == null ? null : WearPoints.biggest(boxes.subList(rest.head()[0], rest.head()[1]));
            if (skull == null) return;
            List<OrientedBox> head = new ArrayList<>();
            OrientedBox most = WearPoints.biggest(HeadPieces.seats(boxes, rest.head()[0], rest.head()[1]));
            for (OrientedBox b : HeadPieces.seats(boxes, rest.head()[0], rest.head()[1])) if (WearPoints.volume(b) >= 0.12 * WearPoints.volume(most)) head.add(b);
            Span s = span(List.of(skull));
            double wide = 0, top = -9e9, t = Math.min(this.t, 0.16 * s.hx() + 0.2 * PX);
            for (double z : new double[]{s.z(0.25), s.z(0.5), s.z(0.75)}) {
                for (double y : new double[]{s.y(0.5), s.y(0.8)}) for (int side = -1; side <= 1; side += 2) wide = Math.max(wide, reach(head, s.cx(), y, z, new Vec3(side, 0, 0), 0));
                for (double x : new double[]{-0.6, 0, 0.6}) top = Math.max(top, s.cy() + reach(head, x * s.hx(), s.cy(), z, new Vec3(0, 1, 0), 0));
            }
            // Where the eyes are: nothing may come down over them.
            double tallEye = -9e9, backEye = 9e9, inEye = 9e9;
            for (OrientedBox b : boxes) {
                if (b.paint() != OrientedBox.Paint.WHITE || b.skin() == null) continue;
                Span e = span(List.of(b));
                if (Math.abs(e.cx()) > 2.5 * wide || e.cz() < s.z0() - s.hz() || Math.abs(e.cy() - s.cy()) > 3 * s.hy()) continue;
                tallEye = Math.max(tallEye, e.y1());
                backEye = Math.min(backEye, e.z0());
                inEye = Math.min(inEye, Math.min(Math.abs(e.x0()), Math.abs(e.x1())));
            }
            boolean eyes = tallEye > -8e9;
            if (!eyes) {
                tallEye = s.y(0.6);
                backEye = s.z(0.55);
                inEye = wide;
            }
            double gap = 0.35 * PX, w = wide + 0.3 * t, rim = Math.min(top - 0.5 * t, Math.max(tallEye + gap, s.y(0.5))), up = top + 0.25 * t;
            double front = s.z1() + 0.2 * t, back = s.z0() - 0.2 * t;
            // Eyes on the very top of the head: the cap stays behind them.
            boolean crowned = tallEye + gap > top;
            double ahead = crowned ? Math.max(back + 2 * t, Math.min(front, backEye - gap)) : front, hz = (ahead - back) / 2, zm = (ahead + back) / 2;
            add(Role.PLATE, 0, up + t / 2, zm, w, t / 2, hz);
            if (style != Style.CHAIN) add(Role.PLATE, 0, up + 1.4 * t, zm - 0.06 * hz, w * 0.72, t * 0.6, hz * 0.78);
            add(Role.SIDE, 0, (up + s.y(0.12)) / 2, back - t / 2, w, (up - s.y(0.12)) / 2, t / 2); // the neck
            double cheek = Math.min(ahead, backEye - gap), low = s.y(style.hard ? 0.16 : 0.05);
            for (int side = -1; side <= 1; side += 2) {
                double x = side * (w + t / 2);
                if (cheek - back > 1.2 * PX) add(Role.SIDE, x, (up + t + low) / 2, (cheek + back) / 2, t / 2, (up + t - low) / 2, (cheek - back) / 2);
                if (!crowned && ahead > cheek) add(Role.BAND, x + side * 0.12 * t, (up + t + rim) / 2 + 0.08 * t, (Math.max(cheek, back) + ahead) / 2, t / 2, (up + t - rim) / 2, (ahead - Math.max(cheek, back)) / 2 + t * 0.5);
            }
            if (!crowned) add(Role.BAND, 0, (up + t + rim) / 2 + 0.16 * t, front + t / 2, w + t, (up + t - rim) / 2, t * 0.7);
            // A plate down the nose, between the eyes, as a horse's has.
            if (style.hard && style != Style.SHELL && !crowned && inEye > 1.1 * PX) {
                double half = Math.min(0.42 * w, inEye - gap), tip = s.cz() + reach(head, 0, s.y(0.42), s.cz(), new Vec3(0, 0, 1), s.hz());
                add(Role.RIDGE, 0, (rim + s.y(0.4)) / 2, Math.max(front, tip) + t * 0.5, Math.max(0.5 * PX, half * 0.6), Math.max(t, (rim - s.y(0.4)) / 2), t * 0.6);
            }
            double high = up + 2 * t;
            switch (style) {
                case PLATE -> add(Role.RIDGE, 0, high + 0.5 * t, zm, 0.55 * t, 1.1 * t, hz * 0.85);
                case GOLD -> {
                    for (int k = -1; k <= 1; k++) add(Role.SPIKE, k * w * 0.62, up + 2.2 * t - Math.abs(k) * 0.5 * t, ahead - 0.2 * t, 0.9 * t, 2.1 * t - Math.abs(k) * 0.5 * t, 0.5 * t, 0, 0, -k * 10);
                    add(Role.GEM, 0, up + 1.2 * t, ahead + 0.9 * t, 0.8 * t, 0.8 * t, 0.5 * t, 0, 0, 45);
                }
                case GEM -> {
                    add(Role.GEM, 0, high, zm - hz * 0.1, 1.5 * t, 1.5 * t, hz * 0.7, 0, 0, 45);
                    if (!crowned) add(Role.GEM, 0, (up + t + rim) / 2, front + 1.3 * t, 1.2 * t, 1.2 * t, 0.5 * t, 0, 0, 45);
                }
                case DARK -> {
                    for (int side = -1; side <= 1; side += 2) {
                        add(Role.SPIKE, side * (w + 0.8 * t), up + 1.6 * t, zm - 0.3 * hz, 0.9 * t, 2.4 * t, 0.9 * t, -25, 0, -side * 24);
                        add(Role.SPIKE, side * (w + 1.9 * t), up + 4.3 * t, zm - 0.3 * hz - 1.6 * t, 0.55 * t, 1.5 * t, 0.55 * t, -38, 0, -side * 8);
                    }
                }
                case HIDE -> {
                    double[] lean = {-26, 0, 26};
                    for (double a : lean) add(Role.PLUME, Math.sin(Math.toRadians(-a)) * -3.4 * PX * w / (4 * PX), up + t + 2.6 * PX * Math.cos(Math.toRadians(a)), back + 0.6 * t, 0.8 * PX, 2.8 * PX, 0.25 * PX, -18, 0, -a);
                }
                default -> {}
            }
        }
    }
}
