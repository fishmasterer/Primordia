package dev.primordia.core.remains;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.GaitPlanner;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.OrientedBox.Paint;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a body leaves in the ground: its own bones, laid out flat as a digger finds them. Backbone, ribs, legs, arms, wings and
 * tail follow the design's own lengths and widths, and whatever was hard on the living body (horns, plates, quills) still sits
 * where it sat. Pure: the same boxes for the game and for the sheet ({@code ./gradlew bonesSheet}).
 *
 * <p>Boxes with no skin are bone, and their paint says which: BASE is bone, ACCENT weathered bone, DETAIL a hollow, WHITE a tooth.
 */
public final class Skeleton {
    private Skeleton() {}

    public static final int BONE = 0xE4DAC0, WEATHERED = 0xC2B393, HOLLOW = 0x3A3128, TOOTH = 0xF6F1E2;

    public static int colour(Paint p) {
        return switch (p) {
            case BASE -> BONE;
            case ACCENT -> WEATHERED;
            case DETAIL -> HOLLOW;
            case WHITE -> TOOTH;
        };
    }

    /** The design in the colours of old bone, with a breath of its own left, for what stays of its horns and plates. */
    public static Genome bleached(Genome g) {
        var p = g.paint();
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(),
                new dev.primordia.core.genome.Paint(pale(p.base(), BONE), pale(p.accent(), WEATHERED), pale(p.detail(), BONE), p.pattern()), g.generation(), g.dnaSpent(), g.build());
    }

    private static int pale(int rgb, int bone) {
        int out = 0;
        for (int at = 0; at <= 16; at += 8) out |= (int) Math.round((rgb >> at & 255) * 0.2 + (bone >> at & 255) * 0.8) << at;
        return out;
    }

    /** One pixel, the thinnest a bone is drawn. */
    private static final double PX = 1 / 16.0;
    private static final int SPINE = 16;

    /** The boxes, in rig space with the ground at 0 and the head toward +z; and how long and wide they lie. */
    public record Laid(List<OrientedBox> boxes, double length, double width) {}

    /** @param look the design's look in bleached paint, for its horns and plates; null leaves them out */
    public static Laid lay(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look) {
        Out o = new Out(g, rig);
        o.backbone();
        o.ribs();
        for (GaitPlanner.LegPhase l : rig.plan().legs()) o.leg(l.leg());
        for (PartPlacement p : g.parts()) {
            PartDefinition d = parts.get(p.partId()).orElse(null);
            if (d == null) continue;
            double reach = Math.max(0.2, d.reach() * p.reachScale());
            for (int side : p.mirror() ? new int[]{1, -1} : new int[]{1}) {
                if (d.slot().is(PartSlot.ARM)) o.arm(p.seg(), side, reach);
                else if (d.slot().is(PartSlot.WING)) o.wing(p.seg(), side, reach);
            }
        }
        CreatureLook.Mesh mesh = null;
        if (look != null) mesh = look.mesh(parts, rig, o.pose(), null, 0, FaceInput.NONE);
        o.skull(mesh);
        if (mesh != null) o.hard(mesh, parts);
        double lo = 0, hi = 0, wide = 0;
        for (OrientedBox b : o.out) {
            lo = Math.min(lo, b.center().z() - b.hz());
            hi = Math.max(hi, b.center().z() + b.hz());
            wide = Math.max(wide, Math.abs(b.center().x()));
        }
        return new Laid(List.copyOf(o.out), hi - lo, wide * 2);
    }

    private static final class Out {
        final List<OrientedBox> out = new ArrayList<>();
        final Genome g;
        final CreatureRig rig;
        final double length, thick;
        final List<Vec3> spine = new ArrayList<>();

        Out(Genome g, CreatureRig rig) {
            this.g = g;
            this.rig = rig;
            double len = 0;
            for (int i = 0; i < SPINE; i++) len += rig.spinePoint((i + 1.0) / SPINE).distanceTo(rig.spinePoint((double) i / SPINE));
            length = len;
            thick = Math.max(PX * 0.6, Math.min(0.09, 0.2 * g.maxRadius()));
            for (int i = 0; i <= SPINE; i++) spine.add(at((double) i / SPINE));
        }

        CreatureRig.Pose pose() { return new CreatureRig.Pose(spine, List.of(), g.maxRadius()); }

        /** The backbone as it came to rest, 0 at the hips' end and 1 at the head: high over the ribs, down at the neck, in a slow curve. */
        Vec3 at(double s) {
            double chest = Math.sin(Math.PI * Math.clamp(s / 0.84, 0, 1)); // level from the neck on, so that the head lies flat
            double y = g.maxRadius() * (0.42 + 0.72 * chest) + thick * 0.5;
            return new Vec3(Math.sin(s * 3.4 - 1.1) * length * 0.07, y, (s - 0.5) * length);
        }

        Vec3 ahead(double s) { return at(s + 0.02).sub(at(s - 0.02)).normalize(); }

        /** Out to a side of the backbone, level. */
        Vec3 aside(double s, int side) { return Vec3.UP.cross(ahead(s).flatDir()).normalize().scale(side); }

        void bone(Vec3 a, Vec3 b, double half, Paint paint) { out.add(OrientedBox.between(a, b, half, half, Vec3.UP, paint)); }

        /** A long bone: a shaft with a knuckle at each end. */
        void limb(Vec3 a, Vec3 b, double half) {
            bone(a, b, half, Paint.BASE);
            Vec3 d = b.sub(a).normalize().scale(half * 1.1);
            bone(a.sub(d), a.add(d), half * 1.4, Paint.ACCENT);
            bone(b.sub(d), b.add(d), half * 1.4, Paint.ACCENT);
        }

        void vertebra(Vec3 c, Vec3 dir, double long_, double half, double spike) {
            bone(c.sub(dir.scale(long_)), c.add(dir.scale(long_)), half, Paint.BASE);
            if (spike > 0) out.add(OrientedBox.between(c.add(new Vec3(0, half, 0)).sub(dir.scale(long_ * 0.4)), c.add(new Vec3(0, half, 0)).add(dir.scale(long_ * 0.4)),
                    half * 0.35, spike, Vec3.UP, Paint.ACCENT));
        }

        void backbone() {
            int n = Math.clamp((int) Math.round(length / 0.13), 7, 15);
            for (int i = 0; i < n; i++) {
                double s = (i + 0.5) / n;
                vertebra(at(s), ahead(s), length / n * 0.36, thick * (0.75 + 0.35 * Math.sin(Math.PI * s)), thick * (0.6 + 0.9 * Math.sin(Math.PI * s)));
            }
            // Hips, and the tail running out behind them, each piece smaller than the last.
            Vec3 hips = at(0.06);
            out.add(new OrientedBox(hips, aside(0.06, 1), Vec3.UP, ahead(0.06), Math.max(thick * 1.6, rig.radiusAt(0.08) * 0.75), thick * 0.8, thick * 1.7, Paint.ACCENT));
            Vec3 p = at(0), dir = ahead(0).scale(-1);
            int tail = 7;
            double step = length * 0.62 / tail;
            for (int i = 0; i < tail; i++) {
                double small = 1 - i / (tail + 1.0);
                dir = turn(dir, 0.16);
                Vec3 q = p.add(dir.scale(step));
                q = new Vec3(q.x(), Math.max(thick * 0.4 * small, q.y() - step * 0.35), q.z());
                Vec3 way = q.sub(p).normalize();
                bone(p.add(way.scale(step * 0.14)), q.sub(way.scale(step * 0.14)), Math.max(PX * 0.35, thick * 0.8 * small), Paint.BASE);
                p = q;
            }
        }

        void ribs() {
            int n = Math.clamp((int) Math.round(length * 0.5 / 0.14), 3, 7);
            double half = Math.max(PX * 0.35, thick * 0.42);
            for (int i = 0; i < n; i++) {
                double s = 0.34 + 0.42 * i / (n - 1);
                double r = Math.max(0.1, rig.radiusAt(s)) * 1.25 * (0.82 + 0.18 * Math.sin(Math.PI * (i + 0.5) / n));
                Vec3 top = at(s), back = ahead(s).scale(-r * 0.18);
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 x = aside(s, side);
                    Vec3 a = top, b = top.add(x.scale(r * 0.72)).add(new Vec3(0, r * 0.06, 0)).add(back),
                            c = new Vec3(top.x(), 0, top.z()).add(x.scale(r * 1.12)).add(new Vec3(0, top.y() * 0.5, 0)).add(back.scale(2)),
                            d = new Vec3(top.x(), 0, top.z()).add(x.scale(r * 0.92)).add(new Vec3(0, -0.02, 0)).add(back.scale(2.6));
                    bone(a, b, half, Paint.BASE);
                    bone(b, c, half, Paint.BASE);
                    bone(c, d, half * 0.85, Paint.ACCENT);
                }
            }
        }

        void leg(GaitPlanner.Leg l) {
            boolean front = l.seg() > 0.5;
            int side = l.side() == 0 ? 1 : l.side();
            Vec3 x = aside(l.seg(), side), f = ahead(l.seg()).flatDir().scale(front ? 1 : -1);
            double half = Math.max(PX * 0.55, Math.min(0.11, 0.1 * l.reach())), r = rig.radiusAt(l.seg());
            Vec3 hip = flat(at(l.seg()), 0).add(x.scale(r * 0.8)).add(new Vec3(0, half * 2.2, 0));
            Vec3 knee = flat(hip.add(x.scale(l.reach() * 0.5)).add(f.scale(l.reach() * 0.24 + side * 0.03)), half * 1.8);
            Vec3 foot = flat(knee.add(x.scale(l.reach() * 0.16)).add(f.scale(-l.reach() * 0.5)), half * 0.9);
            limb(hip, knee, half);
            limb(knee, foot, half * 0.75);
            digits(foot, x.scale(0.7).sub(f.scale(0.7)).normalize(), Math.max(0.09, l.reach() * 0.2), half * 0.5, 3);
        }

        void arm(double seg, int side, double reach) {
            double s = Math.min(seg, 0.86), half = Math.max(PX * 0.45, Math.min(0.06, 0.055 * reach));
            Vec3 x = aside(s, side), f = ahead(s).flatDir();
            Vec3 root = flat(at(s), half * 2).add(x.scale(rig.radiusAt(s) * 0.9));
            Vec3 elbow = flat(root.add(x.scale(reach * 0.4)).add(f.scale(reach * 0.12)), half * 1.5), hand = flat(elbow.add(f.scale(reach * 0.42)).add(x.scale(-reach * 0.05)), half);
            limb(root, elbow, half);
            limb(elbow, hand, half * 0.8);
            digits(hand, f, reach * 0.22, half * 0.5, 3);
        }

        /** An arm with fingers as long as itself, fanned: what carried a wing. */
        void wing(double seg, int side, double reach) {
            double s = Math.min(seg, 0.8), half = Math.max(PX * 0.4, Math.min(0.05, 0.04 * reach));
            Vec3 x = aside(s, side), f = ahead(s).flatDir();
            Vec3 root = flat(at(s), 0).add(x.scale(rig.radiusAt(s) * 0.8)).add(new Vec3(0, half * 3, 0));
            Vec3 elbow = flat(root.add(x.scale(reach * 0.34)).sub(f.scale(reach * 0.1)), half * 2), wrist = flat(elbow.add(x.scale(reach * 0.3)).add(f.scale(reach * 0.2)), half * 1.6);
            limb(root, elbow, half);
            limb(elbow, wrist, half * 0.85);
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(8 + 32 * i);
                Vec3 way = x.scale(Math.cos(a)).sub(f.scale(Math.sin(a)));
                Vec3 mid = flat(wrist.add(way.scale(reach * 0.3)), half * 1.2), tip = flat(mid.add(way.scale(reach * 0.24)).sub(f.scale(reach * 0.06)), half * 0.4);
                bone(wrist, mid, Math.max(PX * 0.3, half * 0.5), Paint.BASE);
                bone(mid, tip, Math.max(PX * 0.25, half * 0.38), Paint.ACCENT);
            }
        }

        void digits(Vec3 from, Vec3 way, double long_, double half, int n) {
            half = Math.max(PX * 0.35, half);
            for (int i = 0; i < n; i++) {
                Vec3 d = turn(way, (i - (n - 1) / 2.0) * 0.45);
                Vec3 mid = flat(from.add(d.scale(long_ * 0.6)), half * 1.1);
                bone(from, mid, half, Paint.BASE);
                bone(mid, flat(mid.add(d.scale(long_ * 0.45)), half * 0.3), half * 0.7, Paint.ACCENT);
            }
        }

        /** Lying on its jaw: a braincase, a narrower snout with teeth under it, brows, and the hollows of the eyes and nose. */
        void skull(CreatureLook.Mesh mesh) {
            double r = Math.max(0.1, rig.radiusAt(1));
            double w = mesh == null ? r : Math.max(0.09, mesh.headHalfW()), h = mesh == null ? r * 0.8 : Math.max(0.08, mesh.headHalfH()), l = mesh == null ? r : Math.max(0.1, mesh.headHalfL());
            Vec3 z = ahead(1).flatDir(), x = Vec3.UP.cross(z).normalize(), y = Vec3.UP;
            Vec3 c = mesh == null ? flat(at(1), h).add(z.scale(l)) : mesh.head().o();
            if (mesh != null) {
                z = mesh.head().z();
                x = mesh.head().x();
                y = mesh.head().y();
                w *= 0.86;
                h *= 0.86;
                l *= 0.86;
                c = c.sub(y.scale(h * 0.1));
            }
            double u = Math.min(w, h);
            box(c, x, y, z, 0, 0.12 * h, -0.3 * l, 0.82 * w, 0.74 * h, 0.62 * l, Paint.BASE);        // braincase
            box(c, x, y, z, 0, -0.12 * h, 0.72 * l, 0.56 * w, 0.42 * h, 0.55 * l, Paint.BASE);       // snout
            box(c, x, y, z, 0, 0.34 * h, 0.62 * l, 0.3 * w, 0.2 * h, 0.5 * l, Paint.ACCENT);         // the ridge of the nose
            box(c, x, y, z, 0, -0.84 * h, 0.45 * l, 0.5 * w, 0.13 * h, 0.78 * l, Paint.ACCENT);      // jaw
            for (int s = -1; s <= 1; s += 2) {
                box(c, x, y, z, s * 0.72 * w, 0.14 * h, 0.14 * l, 0.13 * w, 0.3 * h, 0.26 * l, Paint.DETAIL); // eye
                box(c, x, y, z, s * 0.42 * w, 0.2 * h, 0.33 * l, 0.27 * w, 0.27 * h, 0.03 * l, Paint.DETAIL);
                box(c, x, y, z, s * 0.62 * w, 0.58 * h, 0.12 * l, 0.28 * w, 0.14 * h, 0.4 * l, Paint.ACCENT); // brow
                box(c, x, y, z, s * 0.74 * w, -0.34 * h, 0.0, 0.12 * w, 0.14 * h, 0.55 * l, Paint.ACCENT);     // cheek
                box(c, x, y, z, s * 0.24 * w, 0.0, 1.27 * l, 0.13 * w, 0.14 * h, 0.02 * l, Paint.DETAIL);     // nostril
                for (int i = 0; i < 4; i++) box(c, x, y, z, s * 0.47 * w, -0.62 * h, (0.38 + 0.26 * i) * l, 0.09 * u, 0.16 * h, 0.07 * l, Paint.WHITE);
            }
        }

        void box(Vec3 c, Vec3 x, Vec3 y, Vec3 z, double px, double py, double pz, double hx, double hy, double hz, Paint paint) {
            out.add(new OrientedBox(c.add(x.scale(px)).add(y.scale(py)).add(z.scale(pz)), x, y, z, hx, hy, hz, paint));
        }

        /** Horns, plates and quills don't rot: they stay where the living body had them. */
        void hard(CreatureLook.Mesh mesh, PartLookup parts) {
            Map<Integer, List<OrientedBox>> all = new TreeMap<>();
            for (int i = 0; i < mesh.owners().size(); i++) {
                int who = mesh.owners().get(i);
                if (who < 0) continue;
                PartDefinition d = parts.get(g.parts().get(who).partId()).orElse(null);
                if (d != null && keeps(d)) all.computeIfAbsent(who, k -> new ArrayList<>()).add(mesh.boxes().get(i));
            }
            all.forEach((who, boxes) -> {
                // They sat on hide and flesh; with that gone they have come down onto the bone.
                double seg = g.parts().get(who).seg(), lowest = Double.MAX_VALUE;
                for (OrientedBox b : boxes) for (int k = 0; k < 8; k++) lowest = Math.min(lowest, b.corner(k).y());
                double on = seg > 0.86 ? mesh.head().o().y() + mesh.headHalfH() * 0.55 : at(seg).y() - thick;
                Vec3 down = new Vec3(0, Math.min(0, on - lowest), 0);
                for (OrientedBox b : boxes) out.add(new OrientedBox(b.center().add(down), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), b.paint(), b.skin()));
            });
        }

        private static Vec3 flat(Vec3 v, double y) { return new Vec3(v.x(), y, v.z()); }

        private static Vec3 turn(Vec3 v, double a) {
            double c = Math.cos(a), s = Math.sin(a);
            return new Vec3(v.x() * c + v.z() * s, v.y(), v.z() * c - v.x() * s);
        }
    }

    /** Whether a part outlasts the body it was on. */
    public static boolean keeps(PartDefinition d) {
        if (!d.slot().is(PartSlot.DETAIL) && !d.slot().is(PartSlot.BODY)) return false;
        return switch (RemainsRules.familyOf(d)) {
            case HORN, PLATE, QUILL -> true;
            default -> false;
        };
    }
}
