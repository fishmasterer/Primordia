package dev.primordia.core.editor;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * How far the parts of a creature lie in its body and in each other, measured on the boxes it is drawn with, so a part whose
 * art changes needs nothing here. Every part joins the body somewhere, and what is under the skin there is meant to be: only
 * what its art shows above the skin counts. All of it is a share of the part, 0 (clear) to 1 (swallowed). Pure maths, so it
 * is unit tested.
 */
public final class Clearance {
    private static final double PX = 1 / 16.0;
    /** A box thinner than this is a painted plane: a feather, a mane, a fin. */
    private static final double THIN = 0.005;
    /** Texels fainter than this aren't drawn. */
    private static final int SEEN = 26;
    /** The most points a copy of a part is measured at. */
    private static final int POINTS = 420;
    /** Fewer points than this count as this many, so a pixel of a tiny part isn't a quarter of it. */
    private static final int FEW = 24;
    /** How high over the skin a part's art has to be, in blocks, to be meant to show. */
    private static final double ROOT = PX;
    /** How much of a leg and of an arm, from the hip or the shoulder, may be in the body or under a hide. */
    private static final double THIGH = 0.45, SHOULDER = 0.35;

    /** A box ready to be asked how deep in it a point is. */
    private static final class Solid {
        final double cx, cy, cz, xx, xy, xz, yx, yy, yz, zx, zy, zz, hx, hy, hz, r;
        final boolean plane;
        final OrientedBox box;

        Solid(OrientedBox b) {
            Vec3[] m = b.measures();
            cx = b.center().x(); cy = b.center().y(); cz = b.center().z();
            xx = m[0].x(); xy = m[0].y(); xz = m[0].z();
            yx = m[1].x(); yy = m[1].y(); yz = m[1].z();
            zx = m[2].x(); zy = m[2].y(); zz = m[2].z();
            hx = b.hx(); hy = b.hy(); hz = b.hz();
            plane = Math.min(hx, Math.min(hy, hz)) < THIN;
            box = b;
            r = hx * b.ax().length() + hy * b.ay().length() + hz * b.az().length() < 1e-9 ? 0 : Math.sqrt(hx * hx + hy * hy + hz * hz) * 1.05 + PX;
        }

        /** How much of the pixel at a point is in this box: 0 beside it, 1 from half a pixel under its surface on. */
        double holds(double px, double py, double pz, boolean flat, Img atlas) {
            double dx = px - cx, dy = py - cy, dz = pz - cz;
            if (dx * dx + dy * dy + dz * dz > r * r) return 0;
            double a = dx * xx + dy * xy + dz * xz, b = dx * yx + dy * yy + dz * yz, c = dx * zx + dy * zy + dz * zz;
            double da = hx - Math.abs(a), db = hy - Math.abs(b), dc = hz - Math.abs(c);
            if (!plane) {
                double d = Math.min(da, Math.min(db, dc));
                return d <= (flat ? 0 : -PX / 2) ? 0 : Math.min(1, flat ? 2 * d / PX : d / PX + 0.5);
            }
            // A picture has no inside: what counts is how near its sheet the pixel is, and whether anything is painted there.
            double off = flat ? 0.3 * PX : 0.5 * PX, near;
            int face;
            if (hx <= hy && hx <= hz) { if (db < 0 || dc < 0) return 0; near = Math.abs(a); face = 0; }
            else if (hy <= hz) { if (da < 0 || dc < 0) return 0; near = Math.abs(b); face = 2; }
            else { if (da < 0 || db < 0) return 0; near = Math.abs(c); face = 4; }
            if (near >= off || !painted(box, face, hx < THIN ? 0 : a / hx, hy < THIN ? 0 : b / hy, hz < THIN ? 0 : c / hz, atlas)) return 0;
            return Math.min(1, 2 * (off - near) / off);
        }
    }

    private static boolean painted(OrientedBox b, int face, double u, double v, double w, Img atlas) {
        if (b.skin() == null || atlas == null) return true;
        if (b.skin().bare(face)) return false;
        float[] uv = b.skin().uv(), at = b.skin().at(face, clamp(u, -1, 1), clamp(v, -1, 1), clamp(w, -1, 1));
        double u0 = Math.min(uv[face * 4], uv[face * 4 + 2]), u1 = Math.max(uv[face * 4], uv[face * 4 + 2]);
        double v0 = Math.min(uv[face * 4 + 1], uv[face * 4 + 3]), v1 = Math.max(uv[face * 4 + 1], uv[face * 4 + 3]);
        int x = (int) Math.floor(clamp(at[0], u0, u1 - 1e-3)), y = (int) Math.floor(clamp(at[1], v0, v1 - 1e-3));
        return x >= 0 && y >= 0 && x < atlas.w() && y < atlas.h() && Img.alpha(atlas.get(x, y)) >= SEEN;
    }

    /** One copy of a part as it stands in a pose. */
    static final class Copy {
        final int part, copy;
        final PartSlot slot;
        final List<Solid> solids = new ArrayList<>();
        /** Its pixels: place, how high over the skin, and how far from where it joins the body. */
        double[] at = new double[64 * 5];
        boolean[] flat = new boolean[64];
        /** How much of each pixel the body hides. */
        double[] hidden;
        int n;
        /** Where each of its boxes' pixels begin, and the balls round them: x, y, z, r. */
        final List<Integer> from = new ArrayList<>();
        final List<double[]> balls = new ArrayList<>();
        double x, y, z, r, reach;
        /** Where it joins the body, and which way is out of it; null for a limb, which is measured from its joint. */
        Vec3 mount, out;

        Copy(int part, int copy, PartSlot slot) {
            this.part = part;
            this.copy = copy;
            this.slot = slot;
        }

        /** An organ grows on a limb or a tail end as it does on the body, and goes with it. */
        boolean organ;

        boolean limb() { return slot.is(PartSlot.LEG) || slot.is(PartSlot.ARM); }

        private void add(Vec3 p, boolean plane) {
            if (n == flat.length) {
                at = java.util.Arrays.copyOf(at, at.length * 2);
                flat = java.util.Arrays.copyOf(flat, n * 2);
            }
            at[n * 5] = p.x();
            at[n * 5 + 1] = p.y();
            at[n * 5 + 2] = p.z();
            Vec3 d = p.sub(mount);
            at[n * 5 + 3] = out == null ? 0 : d.dot(out);
            at[n * 5 + 4] = d.length();
            flat[n++] = plane;
        }

        /** The same, somewhere else. */
        Copy by(Vec3 d) {
            Copy c = new Copy(part, copy, slot);
            for (Solid s : solids) c.solids.add(new Solid(s.box.placed(1, d)));
            c.at = at.clone();
            c.flat = flat;
            c.hidden = hidden;
            c.n = n;
            for (int i = 0; i < n; i++) {
                c.at[i * 5] += d.x();
                c.at[i * 5 + 1] += d.y();
                c.at[i * 5 + 2] += d.z();
            }
            c.from.addAll(from);
            for (double[] b : balls) c.balls.add(new double[]{b[0] + d.x(), b[1] + d.y(), b[2] + d.z(), b[3]});
            c.x = x + d.x();
            c.y = y + d.y();
            c.z = z + d.z();
            c.r = r;
            c.reach = reach;
            c.mount = mount.add(d);
            c.out = out;
            c.organ = organ;
            return c;
        }

        private void close() {
            double x0 = 1e9, y0 = 1e9, z0 = 1e9, x1 = -1e9, y1 = -1e9, z1 = -1e9;
            for (int i = 0; i < n; i++) {
                x0 = Math.min(x0, at[i * 5]); x1 = Math.max(x1, at[i * 5]);
                y0 = Math.min(y0, at[i * 5 + 1]); y1 = Math.max(y1, at[i * 5 + 1]);
                z0 = Math.min(z0, at[i * 5 + 2]); z1 = Math.max(z1, at[i * 5 + 2]);
                reach = Math.max(reach, at[i * 5 + 4]);
            }
            x = (x0 + x1) / 2; y = (y0 + y1) / 2; z = (z0 + z1) / 2;
            for (int i = 0; i < n; i++) r = Math.max(r, dist(at[i * 5] - x, at[i * 5 + 1] - y, at[i * 5 + 2] - z));
            r += PX;
            from.add(n);
        }

        /** A box's own pixels come next. */
        private void next(OrientedBox b) {
            if (!from.isEmpty() && from.get(from.size() - 1) == n) balls.remove(balls.size() - 1);
            else from.add(n);
            balls.add(new double[]{b.center().x(), b.center().y(), b.center().z(), dist(b.hx(), b.hy(), b.hz()) * 1.05 + PX});
        }

        /** Whether a pixel is past what is meant to be under the skin, or under a hide that stands {@code over} so high here. */
        private boolean shows(int i, double over) {
            if (limb()) return at[i * 5 + 4] > (slot.is(PartSlot.LEG) ? THIGH : SHOULDER) * reach;
            return at[i * 5 + 3] >= over + ROOT;
        }
    }

    private static double dist(double x, double y, double z) { return Math.sqrt(x * x + y * y + z * z); }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    /** A creature in one pose. */
    static final class Scene {
        final List<Solid> body = new ArrayList<>();
        final List<Copy> copies = new ArrayList<>();
        final Img atlas;
        final BodyMesher.Built drawn;
        static final int ALL = -1, LEGS = -2;

        /**
         * @param only the one part to look at, or {@link #ALL}, or {@link #LEGS}
         * @param like the same body in the same pose, if there is one, or null
         */
        Scene(BodyMesher.Built drawn, Genome g, PartLookup parts, Img atlas, int only, Scene like) {
            this.atlas = atlas;
            this.drawn = drawn;
            int bodyBoxes = drawn.mesh() == null ? 0 : drawn.mesh().bodyBoxes();
            if (like != null) body.addAll(like.body);
            else for (int i = 0; i < bodyBoxes; i++) {
                Solid s = new Solid(drawn.boxes().get(i));
                if (!s.plane) body.add(s);
            }
            for (int i = 0; i < g.parts().size(); i++) {
                if (only >= 0 && i != only) continue;
                PartPlacement p = g.parts().get(i);
                PartDefinition def = parts.get(p.partId()).orElse(null);
                if (only == LEGS && (def == null || !def.slot().is(PartSlot.LEG))) continue;
                List<CreatureLook.Mount> mounts = PartDrag.mounts(drawn, i);
                if (def == null || mounts.isEmpty()) continue;
                Copy[] two = new Copy[2];
                double area = 0;
                List<OrientedBox> own = new ArrayList<>();
                List<Integer> whose = new ArrayList<>();
                for (int b = bodyBoxes; b < drawn.boxes().size(); b++) if (drawn.owners().get(b) == i) own.add(drawn.boxes().get(b));
                // As PartDrag.copyOf tells them apart: each copy's boxes one after the other, an eye part maybe with several copies on a side.
                int drawnAs = p.instances() < 2 ? 1 : own.size() % mounts.size() != 0 ? p.instances() : mounts.size(), each = Math.max(1, own.size() / drawnAs);
                for (int b = 0; b < own.size(); b++) {
                    int k = Math.min(drawnAs - 1, b / each);
                    whose.add(drawnAs <= 2 ? k : mounts.get(k).side() < 0 ? 1 : 0);
                }
                for (int b = 0; b < own.size(); b++) if (whose.get(b) == 0) area += pixels(own.get(b), PX);
                double step = PX * Math.max(1, Math.sqrt(area / POINTS));
                for (int b = 0; b < own.size(); b++) {
                    int k = whose.get(b);
                    if (two[k] == null) {
                        two[k] = new Copy(i, k, def.slot());
                        CreatureLook.Mount m = mounts.get(0);
                        for (CreatureLook.Mount q : mounts) if (def.slot().is(PartSlot.EYES) ? q.side() < 0 == (k == 1) : mounts.indexOf(q) == k) m = q;
                        two[k].mount = m.drawn();
                        CreatureLook.Frame f = CreatureLook.turned(m.at(), k == 1 ? p.shape().mirrored() : p.shape());
                        if (!two[k].limb()) two[k].out = def.slot().is(PartSlot.WING) ? m.at().y() : def.slot().is(PartSlot.EYES) || def.slot().is(PartSlot.MOUTH) ? f.z()
                                : m.hold() == CreatureLook.Hold.FIXED ? f.z() : CreatureLook.out(m, p, k == 1);
                        two[k].organ = m.hold() == CreatureLook.Hold.ANYWHERE;
                    }
                    two[k].solids.add(new Solid(own.get(b)));
                    fill(two[k], own.get(b), step);
                }
                for (Copy c : two) if (c != null && c.n > 0) {
                    c.close();
                    hide(c);
                    copies.add(c);
                }
            }
        }

        private static double pixels(OrientedBox b, double step) {
            double x = Math.max(1, 2 * b.hx() / step), y = Math.max(1, 2 * b.hy() / step), z = Math.max(1, 2 * b.hz() / step);
            return Math.max(1, x * y * z - Math.max(0, x - 2) * Math.max(0, y - 2) * Math.max(0, z - 2));
        }

        /** The pixels on the outside of a box, in the middle of each. */
        private void fill(Copy c, OrientedBox b, double step) {
            boolean plane = Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN;
            int nx = count(b.hx(), step), ny = count(b.hy(), step), nz = count(b.hz(), step);
            int face = b.hx() < THIN ? 0 : b.hy() < THIN ? 2 : 4;
            c.next(b);
            for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) for (int k = 0; k < nz; k++) {
                if (i > 0 && i < nx - 1 && j > 0 && j < ny - 1 && k > 0 && k < nz - 1) continue;
                double u = (2 * i + 1.0) / nx - 1, v = (2 * j + 1.0) / ny - 1, w = (2 * k + 1.0) / nz - 1;
                if (plane && !painted(b, face, u, v, w, atlas)) continue;
                c.add(b.center().add(b.ax().scale(u * b.hx())).add(b.ay().scale(v * b.hy())).add(b.az().scale(w * b.hz())), plane);
            }
        }

        private static int count(double half, double step) { return Math.max(1, (int) Math.round(2 * half / step)); }

        private void hide(Copy c) {
            c.hidden = new double[c.n];
            List<Solid> near = near(body, c.x, c.y, c.z, c.r);
            for (int q = 0; q < c.balls.size(); q++) {
                double[] ball = c.balls.get(q);
                List<Solid> by = near(near, ball[0], ball[1], ball[2], ball[3]);
                if (!by.isEmpty()) for (int i = c.from.get(q); i < c.from.get(q + 1); i++) c.hidden[i] = most(by, c, i, 1);
            }
        }

        /** How deep in any of the boxes a pixel is. */
        private double most(List<Solid> in, Copy c, int i, double enough) {
            double best = 0;
            for (int s = 0; s < in.size() && best < enough; s++) best = Math.max(best, in.get(s).holds(c.at[i * 5], c.at[i * 5 + 1], c.at[i * 5 + 2], c.flat[i], atlas));
            return best;
        }

        private static List<Solid> near(List<Solid> all, double x, double y, double z, double r) {
            List<Solid> out = new ArrayList<>();
            for (Solid s : all) {
                double dx = s.cx - x, dy = s.cy - y, dz = s.cz - z, far = s.r + r;
                if (dx * dx + dy * dy + dz * dz < far * far) out.add(s);
            }
            return out;
        }

        /** The share of what a part means to show that the body hides. An eye always sits on the face: the look sees to that. */
        double sunk(Copy c) {
            if (c.slot.is(PartSlot.EYES)) return 0;
            double in = 0;
            int all = 0;
            for (int i = 0; i < c.n; i++) if (c.shows(i, 0)) {
                all++;
                in += c.hidden[i];
            }
            return in / Math.max(FEW, all);
        }

        /** The share of either of two parts, whichever is more, that is in the other where it can be seen. */
        double crossed(Copy a, Copy b) {
            if (dist(a.x - b.x, a.y - b.y, a.z - b.z) >= a.r + b.r) return 0;
            return Math.max(in(a, b), in(b, a));
        }

        private double in(Copy a, Copy b) {
            List<Solid> near = near(b.solids, a.x, a.y, a.z, a.r);
            if (near.isEmpty()) return 0;
            // What stands on the back comes up through a hide that lies over it there.
            boolean rooted = b.slot.is(PartSlot.BODY) && !a.slot.is(PartSlot.EYES) && !a.slot.is(PartSlot.MOUTH) || a.organ, under = a.slot.is(PartSlot.BODY) || b.organ;
            double over = rooted && a.out != null ? over(near, a) : 0;
            double sum = 0;
            for (int q = 0; q < a.balls.size(); q++) {
                double[] ball = a.balls.get(q);
                List<Solid> by = near(near, ball[0], ball[1], ball[2], ball[3]);
                if (by.isEmpty()) continue;
                for (int i = a.from.get(q); i < a.from.get(q + 1); i++) {
                    if (a.hidden[i] >= 1 || rooted && over >= 0 && !a.shows(i, over)) continue;
                    double d = most(by, a, i, 1);
                    if (d <= 0) continue;
                    // And the hide has a hole there: its own pixels round the root of the other don't count either.
                    if (under && root(b, a.at[i * 5], a.at[i * 5 + 1], a.at[i * 5 + 2])) continue;
                    sum += Math.min(d, 1 - a.hidden[i]);
                }
            }
            return sum / Math.max(FEW, a.n);
        }

        /** Whether a place is at the root of a part: by its joint, or right over where it stands. */
        private static boolean root(Copy c, double x, double y, double z) {
            if (c.slot.is(PartSlot.EYES) || c.slot.is(PartSlot.MOUTH)) return false;
            double d = dist(x - c.mount.x(), y - c.mount.y(), z - c.mount.z());
            return d < (c.limb() ? (c.slot.is(PartSlot.LEG) ? THIGH : SHOULDER) * c.reach : Math.max(2.5 * PX, 0.35 * c.reach));
        }

        /** How high a hide stands over the skin where a part comes up through it, or -1 if it isn't over it there. */
        private double over(List<Solid> hide, Copy c) {
            double top = -1, gap = 0;
            for (double up = -PX; up < 10 * PX && gap < 2 * PX; up += PX / 2) {
                Vec3 p = c.mount.add(c.out.scale(up));
                boolean in = false;
                for (Solid s : hide) if (s.holds(p.x(), p.y(), p.z(), false, atlas) > 0.5) { in = true; break; }
                if (in) { top = Math.max(0, up); gap = 0; } else gap += PX / 2;
            }
            return top;
        }
    }

    /** As much of a part as may be in something and still look clear of it: a graze. */
    static final double GRAZE = 0.05;
    /** As much of what a part shows as may be under the skin: the body is rounded and has its lumps, and nothing on it stands quite free of them. */
    static final double SUNK = 0.15;
    /** What the face holds lies closer: lids over lips. */
    static final double FACE = 0.15;
    /** Legs and arms brush by each other as the creature walks. */
    static final double STRIDE = 0.2;

    static final CreatureRig.Motion REST = new CreatureRig.Motion(0, 0, 0, 0);
    /** Four moments of a stride. */
    static final List<CreatureRig.Motion> WALK = List.of(new CreatureRig.Motion(0, 0, 0, 1), new CreatureRig.Motion(0.25, 0, 0, 1),
            new CreatureRig.Motion(0.5, 0, 0, 1), new CreatureRig.Motion(0.75, 0, 0, 1));

    static Scene scene(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, CreatureRig.Motion motion) {
        return scene(g, parts, rig, look, rig.pose(motion, CreatureRig.FLAT, look.lift()), motion, Scene.ALL);
    }

    static Scene scene(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, CreatureRig.Pose pose, CreatureRig.Motion motion, int only) {
        return new Scene(BodyMesher.built(g, parts, rig, pose, motion, 0, look, FaceInput.NONE), g, parts, look.atlas(), only, null);
    }

    /** The middle of the back, which a body that stands higher or bobs with its stride takes everything on it along with. */
    static Vec3 back(CreatureRig.Pose pose) { return pose.spine().get(pose.spine().size() / 2); }

    /** One part put somewhere on a body that stays as it is in {@code on}. {@code atRest} keeps its look from the first pose, at rest, for the others. */
    static Scene one(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look, CreatureRig.Pose pose, CreatureRig.Motion motion, int part, Scene on, CreatureLook[] atRest) {
        CreatureLook tried = look.tried(g, part, on.drawn.mesh());
        if (atRest[0] != null) tried.seatedAs(atRest[0]);
        else atRest[0] = tried;
        return new Scene(BodyMesher.built(g, parts, rig, pose, motion, 0, tried, FaceInput.NONE), g, parts, look.atlas(), part, on);
    }

    private static boolean face(Copy c) { return c.slot.is(PartSlot.EYES) || c.slot.is(PartSlot.MOUTH); }

    static double limit(Copy a, Copy b, boolean walking) {
        return face(a) && face(b) ? FACE : walking ? STRIDE : GRAZE;
    }

    /** Whether two copies are looked at at all: a pair of eyes that meets in the middle is one eye. */
    static boolean apart(Copy a, Copy b) { return a.part != b.part || !a.slot.is(PartSlot.EYES); }

    /** Two things that lie in each other: {@code other} is a part, or -1 for the body. */
    public record Clash(int part, int other, double share, boolean walking) {}

    /** Everything on a creature that lies in something else, as it stands and as it walks, the worst first. */
    public static List<Clash> clashes(Genome g, PartLookup parts, CreatureRig rig, CreatureLook look) {
        java.util.Map<Long, Clash> found = new java.util.LinkedHashMap<>();
        for (int k = -1; k < WALK.size(); k++) {
            Scene s = scene(g, parts, rig, look, k < 0 ? REST : WALK.get(k));
            boolean walking = k >= 0;
            for (int i = 0; i < s.copies.size(); i++) {
                Copy a = s.copies.get(i);
                double in = s.sunk(a);
                if (in > (walking ? STRIDE : SUNK)) keep(found, new Clash(a.part, -1, in, walking));
                for (int j = i + 1; j < s.copies.size(); j++) {
                    Copy b = s.copies.get(j);
                    if (!apart(a, b)) continue;
                    double share = s.crossed(a, b);
                    if (share > limit(a, b, walking)) keep(found, new Clash(Math.max(a.part, b.part), Math.min(a.part, b.part), share, walking));
                }
            }
        }
        List<Clash> out = new ArrayList<>(found.values());
        out.sort(java.util.Comparator.comparingDouble(c -> -c.share()));
        return out;
    }

    /** One of standing still stays; a worse one takes a lesser one's place. */
    private static void keep(java.util.Map<Long, Clash> found, Clash c) {
        found.merge((long) c.part() << 32 | c.other() + 1L, c, (a, b) -> !a.walking() && b.walking() || a.walking() == b.walking() && a.share() >= b.share() ? a : b);
    }
}
