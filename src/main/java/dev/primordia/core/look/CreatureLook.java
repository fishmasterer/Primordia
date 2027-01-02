package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Neck;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.FootLanes;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How one genome looks in the Tidepool style: the fur body kit sized to its spine (pixel sizes fixed per
 * genome), and one texture atlas holding the body painted in body space plus every hand-built part sheet in
 * the genome's colours. Build once per genome and reuse it every frame; {@link #mesh} poses it.
 *
 * <p>Body kit pieces, tail to head: three tail cubes that shrink 2 px each, hips, chest (with a fur coat
 * overlay 0.5 px out), neck and a big head. One cube per mass: roundness comes from the light bands in the
 * texture and the outline, not from extra cubes. The head sits higher than the back so the top line rises and
 * falls; the hips are 1 px lower than the chest.
 */
public final class CreatureLook {
    public static final double PX = 1 / 16.0;

    public enum Kind { TAIL3, TAIL2, TAIL1, HIPS, CHEST, NECK, HEAD }

    /**
     * One body piece. Sizes are whole pixels: w across, h tall, d long. s0..s1 is where it sits on the spine
     * (tail pieces past the spine's end have none). along0 is its back end measured from the tail tip, in px.
     */
    public record Piece(Kind kind, int w, int h, int d, double s0, double s1, int along0,
                        int u, int v, int coatU, int coatV, boolean coat, boolean glow) {}

    /** A placed frame in rig space: x right (or outward), y up, z forward; units are blocks. */
    public record Frame(Vec3 o, Vec3 x, Vec3 y, Vec3 z) {
        /** A point given in model pixels (model north = -Z = this frame's forward). */
        public Vec3 at(double mx, double my, double mz) {
            return o.add(x.scale(mx * PX)).add(y.scale(my * PX)).add(z.scale(-mz * PX));
        }
    }

    /** The posed look: boxes to draw, the head frame, and which placements it drew (the rest use slot shapes). */
    /**
     * How many boxes at the start of every {@link #mesh} are the body kit (spine, head, neck and coats), before
     * the parts. The same for every pose; 0 until the first mesh.
     *
     * <p>It answers for the last mesh the calling thread built. Whoever has the {@link Mesh} asks that ({@code Mesh.bodyBoxes()}),
     * which is right whatever thread built it.
     */
    public int bodyBoxes() {
        return posedAt.get()[0];
    }

    public record Mesh(List<OrientedBox> boxes, Frame head, double headHalfW, double headHalfH, double headHalfL,
                       Set<Integer> drawnPlacements, List<Integer> owners, int headFrom, int headTo, Map<Integer, List<Mount>> mounts, int bodyBoxes,
                       OrganSeat.Rest rest, Throat throat, WearPoints wear) {
        /** The plain head box, on whose surface {@link #headSurface} places what rides the head. */
        public OrientedBox headBox() {
            return new OrientedBox(head.o(), head.x(), head.y(), head.z(), headHalfW, headHalfH, headHalfL, OrientedBox.Paint.BASE);
        }
    }

    /** The boxes of a body's own neck, and how a spot on them is told as a place along the spine and an angle around it: null for the tip of a mane or a flare, which is no place for a part. */
    public record Throat(int from, int to, java.util.function.Function<Vec3, dev.primordia.core.genome.EditorGeometry.Surface> at) {}

    /** How a part follows a drag in the editor. */
    public enum Hold {
        /** On whatever spot of the hide it is put, limbs and tail too: an organ ({@link OrganSeat}). */
        ANYWHERE,
        /** Over the body, by its place along the spine and its angle around it. */
        SURFACE,
        /** From a place the head or body gives it, by the placement's offset (eyes, mouths, arms with a drawn shoulder). */
        SOCKET,
        /** Not at all: a tail's end. */
        FIXED
    }

    /**
     * Where one copy of a part is mounted. {@code at} is where its place is before the placement's offset, {@code side}
     * is -1 on a mirrored copy, {@code unit} is how many blocks one of the offset's is, and {@code drawn} is where it ended up.
     */
    public record Mount(Hold hold, Frame at, double side, double unit, Vec3 drawn) {
        /** The offset that puts the part at {@code p}: the inverse of {@link CreatureLook#shifted}. */
        public Vec3 offsetTo(Vec3 p) {
            Vec3 d = p.sub(at.o()).scale(1 / unit);
            return new Vec3(d.dot(at.x()) * side, d.dot(at.y()), d.dot(at.z()));
        }
    }

    /** A point moved from a socket by a placement's offset: x out to the side (mirrored on the left copy), y up, z forward. */
    static Vec3 shifted(Frame at, Vec3 offset, double side, double unit) {
        return at.o().add(at.x().scale(offset.x() * side * unit)).add(at.y().scale(offset.y() * unit)).add(at.z().scale(offset.z() * unit));
    }

    /** Names whose the boxes added since the last call are. */
    static void own(List<Integer> owners, List<OrientedBox> out, int placement) {
        while (owners.size() < out.size()) owners.add(placement);
    }

    /** Marks every piece of the eyes, so that a small one far away keeps its white, its lids and its stalk with its pupil: a pupil alone hangs in the air ({@code MeshLod}). */
    private static void wholeEyes(List<OrientedBox> out, List<Integer> owners, List<PartPlacement> placements, PartLookup parts) {
        for (int i = 0; i < owners.size(); i++) {
            int o = owners.get(i);
            OrientedBox b = out.get(i);
            if (o < 0 || b.skin() == null || b.paint() == OrientedBox.Paint.WHITE || parts.get(placements.get(o).partId()).filter(d -> d.slot().is(PartSlot.EYES)).isEmpty()) continue;
            out.set(i, new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz(), OrientedBox.Paint.WHITE, b.skin()));
        }
    }

    /**
     * The spot on a head's drawn surface nearest {@code p}, as a frame looking outward there (z out, y as near the head's
     * up as it can be): where a moved eye sits. Flat painted planes don't count.
     */
    static Frame onFace(List<OrientedBox> out, int from, int to, Vec3 p, Frame head) {
        return onFace(out, from, to, p, head, false);
    }

    /** @param middle for an eye on the middle line: it doesn't take to a wall that looks to the side */
    private static Frame onFace(List<OrientedBox> out, int from, int to, Vec3 p, Frame head, boolean middle) {
        Vec3 best = p, normal = head.z();
        double near = Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            OrientedBox b = out.get(i);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue;
            Vec3 rel = p.sub(b.center());
            Vec3[] axes = {b.ax(), b.ay(), b.az()};
            double[] half = {b.hx(), b.hy(), b.hz()};
            for (int k = 0; k < 3; k++) for (int sign = -1; sign <= 1; sign += 2) {
                if (middle && Math.abs(axes[k].dot(head.x())) > 0.5) continue;
                Vec3 q = b.center().add(axes[k].scale(sign * half[k]));
                for (int m = 0; m < 3; m++) if (m != k) q = q.add(axes[m].scale(clamp(rel.dot(axes[m]), -half[m], half[m])));
                double d = q.distanceTo(p);
                if (d >= near - 1e-9 || buried(out, from, to, i, q)) continue;
                near = d;
                best = q;
                normal = axes[k].scale(sign);
            }
        }
        return facing(best, normal, head);
    }

    /** A frame at {@code o} looking along {@code normal}, upright as {@code like} is; one looking straight up has its top to the back. */
    private static Frame facing(Vec3 o, Vec3 normal, Frame like) {
        Vec3 y = like.y().sub(normal.scale(like.y().dot(normal)));
        if (y.length() < 0.2) y = like.z().scale(-Math.signum(like.y().dot(normal)));
        y = y.sub(normal.scale(y.dot(normal))).normalize();
        return new Frame(o, y.cross(normal).normalize(), y, normal);
    }

    /** Where an eye is drawn, and how thick a pad of hide it needs behind it so that no air shows, in blocks. */
    private record Seat(Frame at, double pad) {}

    /** Half an eye's width and height with all that surrounds it, in blocks at its own size; a stalk doesn't count. */
    private static double[] eyeHalf(PartArt art, PartPlacement p) {
        double x = 0, y = 0;
        for (GeoModel.Bone b : art.geo().bones()) {
            if (LivingEye.piece(b) || b.name().startsWith("spring_")) continue;
            for (GeoModel.Cube c : b.cubes()) {
                x = Math.max(x, Math.max(-c.origin().x(), c.origin().x() + c.size().x()));
                y = Math.max(y, Math.max(-c.origin().y(), c.origin().y() + c.size().y()));
            }
        }
        return new double[]{x * PX * (LivingEye.is(art) && eyeStyle(p.shape()) == EYE_ALMOND ? 1.25 : 1), y * PX};
    }

    private static double eyeSize(double scale) { return LocomotionLook.size(scale); }

    /** How high the surface stands over a point, along {@code n}: the highest near it, or NaN over an edge. */
    private static double rise(List<OrientedBox> out, int from, int to, Vec3 p, Vec3 n) {
        double best = Double.NaN;
        for (int i = from; i < to; i++) {
            OrientedBox b = out.get(i);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue;
            Vec3 rel = p.sub(b.center());
            Vec3[] axes = {b.ax(), b.ay(), b.az()};
            double[] half = {b.hx(), b.hy(), b.hz()};
            double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
            for (int k = 0; k < 3; k++) {
                double o = rel.dot(axes[k]), d = n.dot(axes[k]);
                if (Math.abs(d) < 1e-9) {
                    if (Math.abs(o) > half[k]) hi = Double.NEGATIVE_INFINITY;
                    continue;
                }
                double a = (-half[k] - o) / d, c = (half[k] - o) / d;
                lo = Math.max(lo, Math.min(a, c));
                hi = Math.min(hi, Math.max(a, c));
            }
            if (lo <= hi && hi >= -2 * PX && hi <= 2.5 * PX && !(hi <= best)) best = hi;
        }
        return best;
    }

    /**
     * Sits an eye on what is drawn there: slid in from an edge it would hang over, up to the highest of what it covers, and
     * lifted as far as its turn would push a corner of it under.
     *
     * @param grow   the eye's size
     * @param settle whether to look at the surface; an eye in the socket a head gives it fits already
     */
    private Seat seat(List<OrientedBox> out, int from, int to, Frame f, PartArt art, PartPlacement p, double grow, double side, boolean settle) {
        double[] half = eyeHalf(art, p);
        double w = half[0] * grow, h = half[1] * grow, pad = 0;
        Vec3 o = f.o();
        if (settle) {
            for (int axis = 0; axis < 2; axis++) {
                Vec3 along = axis == 0 ? f.x() : f.y();
                double reach = axis == 0 ? w : h;
                for (double gone = 0; gone < reach; gone += PX / 4) {
                    boolean plus = Double.isNaN(rise(out, from, to, o.add(along.scale(reach)), f.z())), minus = Double.isNaN(rise(out, from, to, o.sub(along.scale(reach)), f.z()));
                    if (plus == minus) break;
                    o = o.add(along.scale(plus ? -PX / 4 : PX / 4));
                }
            }
            double top = rise(out, from, to, o, f.z()), low = top;
            for (int k = 0; k < 4; k++) {
                double r = rise(out, from, to, o.add(f.x().scale((k & 1) == 0 ? 0.8 * w : -0.8 * w)).add(f.y().scale(k < 2 ? 0.8 * h : -0.8 * h)), f.z());
                if (Double.isNaN(r)) r = -PX;
                else top = Double.isNaN(top) ? r : Math.max(top, r);
                low = Double.isNaN(low) ? r : Math.min(low, r);
            }
            if (!Double.isNaN(top)) {
                o = o.add(f.z().scale(top));
                pad = Math.max(0, top - low);
            }
        }
        // On top of a head or a back it props itself up to look ahead, as a frog's does.
        double prop = stalked(art) ? 0 : Math.toRadians(40) * clamp((f.z().y() - 0.7) / 0.2, 0, 1), c = Math.cos(prop), s = Math.sin(prop);
        Frame t = turned(new Frame(o, f.x(), f.y().scale(c).add(f.z().scale(s)), f.z().scale(c).sub(f.y().scale(s))), turnOf(p, side));
        if (stalked(art)) return new Seat(t, 0);
        if (LivingEye.is(art)) { // what surrounds the eye itself may sink in
            GeoModel.Cube white = art.geo().bone("eye").orElseThrow().cubes().get(0);
            w = Math.min(w, (Math.max(-white.origin().x(), white.origin().x() + white.size().x()) + 0.3) * PX * grow * (eyeStyle(p.shape()) == EYE_ALMOND ? 1.25 : 1));
            h = Math.min(h, (Math.max(-white.origin().y(), white.origin().y() + white.size().y()) + 0.3) * PX * grow);
        }
        double lift = Math.abs(t.x().dot(f.z())) * w + Math.abs(t.y().dot(f.z())) * h;
        o = o.add(f.z().scale(lift));
        pad += 2 * lift;
        // Whatever still lies over it: out from under that, until the eye sees.
        for (double up = 0; up < 6 * PX && covered(out, from, to, new Frame(o, t.x(), t.y(), t.z()), art, grow, settle ? 1 : 0.8, alien ? 0.4 * PX : 0); up += PX / 4) {
            o = o.add(f.z().scale(PX / 4));
            pad += PX / 4;
        }
        return new Seat(new Frame(o, t.x(), t.y(), t.z()), pad);
    }

    /** Whether part of the body lies over the front of an eye's white, as far from its middle as {@code reach} of its size. */
    private static boolean covered(List<OrientedBox> out, int from, int to, Frame f, PartArt art, double grow, double reach, double masks) {
        GeoModel.Cube c = art.geo().bone("eye").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
        if (c == null) return false;
        Vec3 mid = c.origin().add(c.size().scale(0.5));
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) {
            Vec3 q = f.at(grow * (mid.x() + reach * x * c.size().x() / 4), grow * (mid.y() + reach * y * c.size().y() / 4), grow * (c.origin().z() - 0.13) + (masks > 0 ? 0.3 : 0));
            for (int i = from; i < to; i++) {
                OrientedBox b = out.get(i);
                // A mask painted on a face is a plane just before it: an eye level with it is under it.
                double mask = Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN ? masks : 0;
                if (mask == 0 && Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue;
                Vec3 d = q.sub(b.center());
                if (Math.abs(d.dot(b.ax())) < Math.max(mask, b.hx()) && Math.abs(d.dot(b.ay())) < Math.max(mask, b.hy()) && Math.abs(d.dot(b.az())) < Math.max(mask, b.hz())) return true;
            }
        }
        return false;
    }

    /**
     * Where the two of a moved pair go: {the right one, the left one}. Two that would lie over one another stand side by side,
     * and two dragged onto the middle line are one eye there (the same point twice).
     */
    private static Vec3[] apart(List<OrientedBox> out, int from, int to, Frame head, Frame right, Frame left, PartPlacement p, PartArt art, double grow, double unit, double[] sides) {
        Vec3 r = shifted(right, p.offset(), 1, unit), l = shifted(left, p.offset(), -1, unit);
        if (sides.length < 2) return new Vec3[]{r, l};
        double w = eyeHalf(art, p)[0] * grow;
        Vec3 or = onFace(out, from, to, r, head).o(), ol = onFace(out, from, to, l, head).o(), mid = r.add(l).scale(0.5);
        double gap = or.distanceTo(ol);
        if (gap >= 2 * w) return new Vec3[]{r, l};
        if (gap < w) return new Vec3[]{mid, mid};
        double way = r.sub(l).dot(head.x()) < 0 ? -1 : 1;
        return new Vec3[]{mid.add(head.x().scale(way * w)), mid.sub(head.x().scale(way * w))};
    }

    /** The spot for one eye in the middle of a sculpted head: over its snout on the front of its brow, or on top of one without a brow. */
    private static Frame forehead(List<OrientedBox> out, int from, int to, Frame head, Vec3 eye, double half) {
        // The first height at which nothing below it, as far as the eye reaches, stands out in front of it.
        for (int up = 0; up <= 12; up++) {
            Vec3 p = head.at(0, eye.y() + up, eye.z());
            double at = ahead(out, from, to, head, p), under = ahead(out, from, to, head, head.at(0, eye.y() + up - half - 1.5, eye.z()));
            if (Double.isNaN(at)) break;
            if (at < 3 * PX && (Double.isNaN(under) || under < at + PX)) return new Frame(p.add(head.z().scale(at)), head.x(), head.y(), head.z());
        }
        Vec3 p = head.at(0, eye.y(), eye.z() + half);
        return facing(onHide(out, from, to, new Frame(p, head.x(), head.y(), head.z())).o(), head.y(), head);
    }

    /** How far before a point the head's front is, or NaN if the head isn't there. */
    private static double ahead(List<OrientedBox> out, int from, int to, Frame head, Vec3 p) {
        Frame f = new Frame(p, head.x(), head.z(), head.y()), on = onHide(out, from, to, f);
        return on == f ? Double.NaN : on.o().sub(p).dot(head.z());
    }

    /**
     * The dark hollows a sculpted head has for its eyes are filled with hide where no eye is in them, or one too small
     * or too turned to fill it: an empty one looks like a hole.
     */
    private void fillPits(List<OrientedBox> out, int from, int to, BodyKit kit, List<PartPlacement> placements, PartLookup parts) {
        boolean right = false, left = false;
        for (PartPlacement p : placements) {
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null || !def.slot().is(PartSlot.EYES) || p.seg() < 0.8 || p.moved() || stalked(art) || p.shape().turned()
                    || p.inHand() && (LocomotionLook.size(p.scale()) < 0.9 || !p.mirror() && Math.abs(Math.sin(Math.toRadians(p.angleDeg()))) < 0.2)) continue;
            for (double side : eyeSides(p, false)) if (side > 0) right = true; else left = true;
        }
        if (right && left) return;
        int[] at = sheetAt.get(kit.art().partId());
        GeoModel.Cube skull = null;
        for (GeoModel.Cube c : kit.art().geo().bone("head").map(GeoModel.Bone::cubes).orElse(List.of())) if (skull == null || c.size().x() * c.size().y() * c.size().z() > skull.size().x() * skull.size().y() * skull.size().z()) skull = c;
        if (skull == null || at == null) return;
        for (GeoModel.Bone b : kit.art().geo().bones()) for (GeoModel.Cube c : b.cubes()) {
            if (!pit(b, c) || (c.origin().x() + c.size().x() / 2 > 0 ? right : left)) continue;
            float[] uv = Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false).uv();
            for (int i = from; i < to; i++) {
                OrientedBox o = out.get(i);
                if (o.skin() == null || o.skin().uv()[20] != uv[20] || o.skin().uv()[21] != uv[21]) continue;
                float[] side = Skin.box(at[0] + skull.u(), at[1] + skull.v(), skull.px().x(), skull.px().y(), skull.px().z(), false).uv(), f = new float[24];
                for (int k = 0; k < 6; k++) { // the skull's own cheek
                    f[4 * k] = side[0];
                    f[4 * k + 1] = side[1];
                    f[4 * k + 2] = Math.min(side[2], side[0] + (float) (k < 2 ? c.px().z() : c.px().x()));
                    f[4 * k + 3] = Math.min(side[3], side[1] + (float) (k == 2 || k == 3 ? c.px().z() : c.px().y()));
                }
                out.set(i, new OrientedBox(o.center(), o.ax(), o.ay(), o.az(), o.hx(), o.hy(), o.hz(), o.paint(), new Skin(f, o.skin().glow())));
            }
        }
    }

    /** Whether a cube is the hollow behind an eye of a sculpted head. */
    static boolean pit(GeoModel.Bone b, GeoModel.Cube c) {
        return b.name().equals("brow") && c.px().x() == 6 && c.px().y() == 4 && c.px().z() <= 2;
    }

    /** Whether a point on box {@code self} lies inside another of the boxes. */
    private static boolean buried(List<OrientedBox> out, int from, int to, int self, Vec3 q) {
        for (int i = from; i < to; i++) {
            if (i == self) continue;
            OrientedBox b = out.get(i);
            Vec3 r = q.sub(b.center());
            if (Math.abs(r.dot(b.ax())) < b.hx() - 1e-4 && Math.abs(r.dot(b.ay())) < b.hy() - 1e-4 && Math.abs(r.dot(b.az())) < b.hz() - 1e-4) return true;
        }
        return false;
    }

    /** Which copies of a hand-placed eye are drawn: both of a pair, or the one on its own side. */
    private static double[] eyeSides(PartPlacement p, boolean middle) {
        if (middle) return new double[]{1};
        double sin = Math.sin(Math.toRadians(p.angleDeg()));
        if (p.inHand() && !p.mirror() && Math.abs(sin) >= 0.2) return new double[]{sin >= 0 ? 1 : -1};
        return new double[]{1, -1};
    }

    /** A part's Shape turn as one of its two copies takes it. */
    private static dev.primordia.core.genome.PartShape turnOf(PartPlacement p, double side) {
        return side < 0 ? p.shape().mirrored() : p.shape();
    }

    private final Genome genome;
    /**
     * Where the pose this thread built last put its boxes: how many are the body's, and from which to which a sculpted body's hide runs.
     * Each thread has its own, as a look in use is posed by several at once ({@code BodyQueue}) and each asks about the pose it built itself.
     */
    private final ThreadLocal<int[]> posedAt = ThreadLocal.withInitial(() -> new int[3]);
    private final List<Piece> pieces;
    private final Map<String, int[]> sheetAt = new HashMap<>();
    private final Map<String, PartArt> arts = new HashMap<>();
    private Img atlas, glow;
    /** What it wears, once it is dressed ({@link #dress}). */
    private DressPainter.Dressed dressed;
    /**
     * Which part of the body each box of a sculpted one is, as posed for {@link #dress}, which alone asks for it; null at any other time.
     * A look is posed by several threads at once once it is in use ({@code BodyQueue}), so a pose must write nothing that they share.
     */
    private List<DressPainter.Region> bodyGroups;
    private final int pupilRow;
    private final long seed;
    private final int headRaisePx;
    private final boolean anyGlow;
    /** Whether it wears a body from another planet: their eye places lie a little under a painted face. */
    private final boolean alien;
    private final boolean lidless;
    /** Whether it wears the face of a small swimmer ({@link SeaFace}). */
    private final boolean sea;
    /** Whether it wears an apex's sculpted body. */
    private final boolean apex, lowFaced;

    private CreatureLook(Genome genome, List<Piece> pieces, Img atlas, Img glow, int pupilRow, long seed, int headRaisePx, boolean anyGlow, boolean sea) {
        this.genome = genome;
        this.pieces = pieces;
        this.atlas = atlas;
        this.glow = glow;
        this.pupilRow = pupilRow;
        this.seed = seed;
        this.headRaisePx = headRaisePx;
        this.anyGlow = anyGlow;
        String body = dev.primordia.core.part.HomeBodies.body(genome);
        this.apex = ApexLook.of(genome) != null;
        this.lowFaced = "primordia:kit_home_ant".equals(body);
        this.sea = sea;
        this.lidless = sea || body != null && LIDLESS.contains(body);
        this.alien = body != null && !dev.primordia.core.part.HomeBodies.isHome(body) && !body.contains(":kit_apex_");
    }

    /**
     * The shape of the same creature with its parts put elsewhere, for the editor to try a place, a size or a turn on: {@code g} has this
     * one's body and parts, in the same order. Its paint is this one's, so only the boxes are to be used, and it costs next to nothing.
     *
     * @param moved the one part that is not where it was, the only one to be drawn on the body (eyes with the mouth, which they look for), or -1 for all of them
     */
    public CreatureLook tried(Genome g, int moved) {
        CreatureLook to = new CreatureLook(g, pieces, atlas, glow, pupilRow, seed, headRaisePx, anyGlow, sea);
        to.only = moved;
        to.sheetAt.putAll(sheetAt);
        to.arts.putAll(arts);
        to.anyGlowParts = anyGlowParts;
        to.kit = kit;
        to.troop = troop;
        to.joined = joined;
        to.shrunk.addAll(shrunk);
        to.lift = lift;
        to.muzzle = muzzle;
        to.chin = chin;
        return to;
    }

    /** The one part drawn on the body, or -1 for every one ({@link #tried}). */
    private int only = -1;

    /** The same body in the same pose, whose boxes a tried look takes as they are, or null. */
    private Mesh known;

    /** As {@link #tried}, for one pose only: {@code body} is what this look drew in it. */
    public CreatureLook tried(Genome g, int moved, Mesh body) {
        CreatureLook to = tried(g, moved);
        if (kit != null) to.known = body;
        PartArt art = moved < 0 || moved >= g.parts().size() ? null : arts.get(g.parts().get(moved).partId());
        if (art != null && OrganMotion.organ(art)) to.grownOn = body;
        return to;
    }

    /** The same body and limbs in the same pose, for the one organ that is drawn on them, or null. */
    private Mesh grownOn;

    /** Takes the places parts were given on the body at rest from another look at the same creature: a pose in mid stride is no time to find them. */
    public CreatureLook seatedAs(CreatureLook other) {
        seats.putAll(other.seats);
        draped.putAll(other.draped);
        organs.putAll(other.organs);
        return this;
    }

    public boolean organ(int part) {
        PartArt art = arts.get(genome.parts().get(part).partId());
        return art != null && OrganMotion.organ(art);
    }

    /** The part an organ grew on, -1 for the body, or -2 if the part isn't one. */
    public int grewOn(int part) {
        OrganSeat.Hold hold = organs.get(2 * part);
        return hold == null ? -2 : hold.owner();
    }

    /** Where this body's feet stand, as {@link CreatureRig#stand} takes it: for another rig of the same creature. */
    public FootLanes.Stance feet() { return feet; }

    private volatile FootLanes.Stance feet;

    /** Which way is out of the skin for a part that stands on it, as it is drawn. */
    public static Vec3 out(Mount m, PartPlacement p, boolean mirrored) {
        if (HeadPieces.CHEST.equals(p.partId())) return m.at().z();
        PartShape s = HeadPieces.is(p.partId()) ? HeadPieces.shape(p) : p.shape();
        return turned(m.at(), mirrored ? s.mirrored() : s).y();
    }

    boolean leftOut(int part) { return only >= 0 && part != only; }

    public Img atlas() { return atlas; }

    /** Full-bright layer, premultiplied, same size as the atlas; black where nothing glows. */
    public Img glow() { return glow; }

    /** Where the eyes' sheets are in the atlas: x, y, width, height, and how far apart their frames sit across and down. */
    List<int[]> eyeSheets() {
        List<int[]> out = new ArrayList<>();
        for (var e : arts.entrySet()) {
            if (!e.getKey().contains("eyes")) continue;
            int[] pos = sheetAt.get(e.getKey()), stride = frameStride(e.getValue());
            out.add(new int[]{pos[0], pos[1], e.getValue().texture().w(), e.getValue().texture().h(), stride[0], stride[1]});
        }
        return out;
    }

    public boolean hasGlow() { return anyGlow; }

    public List<Piece> pieces() { return pieces; }

    public Genome genome() { return genome; }

    /** Where a part's coloured sheet sits in the atlas, or null if the genome has no art for it. */
    int[] sheetAt(String partId) { return sheetAt.get(partId); }

    private static final Set<String> WARNED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * A part's sheet for posing, or null (and a warning, once per part) when the look has none. Callers then skip
     * the part: a missing sheet must never take down rendering.
     */
    static int[] sheetOrWarn(CreatureLook look, String partId) {
        int[] at = look.sheetAt.get(partId);
        if (at == null && WARNED.add(partId)) {
            System.getLogger("primordia").log(System.Logger.Level.WARNING,
                    "Part " + partId + " has no sheet in this creature's atlas; drawing it is skipped");
        }
        return at;
    }

    /** Parts warned about so far (tests). */
    static Set<String> warnedParts() { return Set.copyOf(WARNED); }

    /** A part's art, if this genome uses it. */
    PartArt art(String partId) { return arts.get(partId); }

    static int px(double blocks) { return Math.max(2, (int) Math.round(blocks * 16)); }

    // ------------------------------------------------------------------------------------------ building

    /** The body's height over its width at {@code t}: the overall build times the vertebrae's own depth there, kept sane. */
    static double depthAt(Genome g, BodyBuild form, double t) {
        return Math.max(0.4, Math.min(2.0, form.depth() * dev.primordia.core.genome.GenomeEdits.depthAt(g.segments(), t)));
    }

    public static CreatureLook build(Genome g, PartLookup parts, CreatureRig rig, ArtLookup art) {
        return build(g, parts, rig, art, TroopBody.NONE);
    }

    /** @param troop how much younger or older than the genome's own build it is drawn, for a troop ({@link TroopLook}) */
    public static CreatureLook build(Genome g, PartLookup parts, CreatureRig rig, ArtLookup art, TroopBody troop) {
        return build(g, parts, rig, art, troop, SeaFace.of(g, parts));
    }

    /** @param sea whether it wears the face of a small swimmer ({@link SeaFace}) */
    public static CreatureLook build(Genome g, PartLookup parts, CreatureRig rig, ArtLookup landArt, TroopBody troop, boolean sea) {
        ArtLookup art = sea ? SeaFace.art(landArt) : HomeFace.art(landArt, g);
        double len = g.spineLength();
        // The body build: a deeper torso is taller and narrower for the same girth; the head scales on its own.
        BodyBuild form = g.build();
        // On top of the overall build, each vertebra can make the body flatter or taller where it sits (the editor's
        // vertebra Depth), so the chest, hips, tail and neck each read their own.
        double chestD = depthAt(g, form, 0.58), hipsD = depthAt(g, form, 0.3);
        double fw = 1 / Math.sqrt(chestD), fh = Math.sqrt(chestD);
        double hw = 1 / Math.sqrt(hipsD), hh = Math.sqrt(hipsD);
        // The tail is cut from the hips and the neck from the chest, so they take their depth against those.
        double tailD = depthAt(g, form, 0.07) / hipsD, neckD = depthAt(g, form, 0.77) / chestD;
        int minHead = form.isDefault() ? 10 : 8;
        boolean shaggy = g.parts().stream().anyMatch(p -> p.partId().endsWith("body_fur"));

        // Kit sizes, from the rig's radius at a few points. Chest is the reference mass.
        int chestW = px(2 * rig.radiusAt(0.58) * fw), chestH = px(1.8 * rig.radiusAt(0.58) * fh);
        int hipsW = Math.max(4, px(2 * rig.radiusAt(0.3) * hw) - 1), hipsH = Math.max(4, px(1.8 * rig.radiusAt(0.3) * hh) - 1);
        // Vertebrae thickened or thinned near the ends (the editor's vertebra handles) swell or shrink the tail, neck
        // and head, measured against the starter's taper so an unsculpted body keeps the kit's proportions.
        double chestR = Math.max(1e-6, rig.radiusAt(0.58));
        double tailK = endFactor(rig.radiusAt(0.07) / chestR, 0.72), neckK = endFactor(rig.radiusAt(0.77) / chestR, 0.85);
        double headK = endFactor(rig.radiusAt(0.92) / chestR, 0.73);
        int tail1W = Math.max(3, (int) Math.round((hipsW - 2) * tailK / Math.sqrt(tailD))), tail1H = Math.max(3, (int) Math.round((hipsH - 2) * tailK * Math.sqrt(tailD)));
        int neckW = Math.max(4, (int) Math.round(chestW * 0.7 * neckK / Math.sqrt(neckD))), neckH = Math.max(4, (int) Math.round(chestH * 0.7 * neckK * Math.sqrt(neckD)));
        // Big heads read as charming: 0.85 to 0.9 of the chest, never too small to hold a face.
        int headH = Math.max(minHead, (int) Math.round(chestH / fh * 0.9 * headK * form.headTall())), headW = Math.max(minHead, (int) Math.round(chestW / fw * 0.9 * headK * form.headWide()));
        int headL = Math.max(px(0.28 * len), (int) Math.round(headH * 0.8));
        // The tip vertebra shapes the head: thinner than the starter's tip stretches it into a long snout,
        // thicker makes it short and tall. An unsculpted body keeps the kit's head.
        double[] shape = headShape(rig.radiusAt(1.0) / Math.max(1e-6, rig.radiusAt(0.92)));
        headL = Math.max(8, (int) Math.round(headL * shape[0]));
        headH = Math.max(minHead, (int) Math.round(headH * shape[1]));
        int headRaise = (int) Math.round(chestH / 2.0 + 1.5 - headH / 2.0);

        double[][] spans = {{0.00, 0.15}, {0.13, 0.45}, {0.42, 0.74}, {0.70, 0.84}};
        int tailSegL = Math.max(3, px(len * 0.13));
        int hipsL = px(len * (spans[1][1] - spans[1][0])), chestL = px(len * (spans[2][1] - spans[2][0]));
        int neckL = px(len * (spans[3][1] - spans[3][0]));

        record Dim(Kind kind, int w, int h, int d, double s0, double s1, boolean coat) {}
        List<Dim> dims = List.of(
                new Dim(Kind.TAIL3, Math.max(2, tail1W - 4), Math.max(2, tail1H - 4), tailSegL, -1, -1, false),
                new Dim(Kind.TAIL2, Math.max(2, tail1W - 2), Math.max(2, tail1H - 2), tailSegL, -1, -1, false),
                new Dim(Kind.TAIL1, tail1W, tail1H, tailSegL, spans[0][0], spans[0][1], false),
                new Dim(Kind.HIPS, hipsW, hipsH, hipsL, spans[1][0], spans[1][1], shaggy),
                new Dim(Kind.CHEST, chestW, chestH, chestL, spans[2][0], spans[2][1], shaggy || !BodyPainter.calm(g.paint().pattern())),
                new Dim(Kind.NECK, neckW, neckH, neckL, spans[3][0], spans[3][1], false),
                new Dim(Kind.HEAD, headW, headH, headL, 0.84, 1.0, shaggy));

        // Parts with art: one coloured sheet each.
        Map<String, PartArt> used = new LinkedHashMap<>();
        Diet diet = Diet.NONE;
        String apex = ApexLook.of(g);
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (ApexLook.is(p.partId())) art.get(p.partId()).ifPresent(a -> used.putIfAbsent(p.partId(), a));
            if (def == null) continue;
            if (def.slot().is(PartSlot.MOUTH)) diet = diet.combine(def.diet());
            // A tier id can wear a lower tier's art (tier IV wears tier III's); key it by the placement's own id so
            // the sheet and the art always agree on the name (Sky's crash: a tier IV mouth had no sheet).
            String id = p.partId();
            if (apex != null && ApexLook.covers(def)) continue;
            var own = apex == null ? java.util.Optional.<PartArt>empty() : art.get(ApexLook.limb(apex, def));
            if (apex != null && own.isEmpty() && def.slot().is(PartSlot.ARM)) continue; // no arms on this sculpture
            (own.isPresent() ? own : art.get(id)).map(a -> id.equals(a.partId()) ? a : new PartArt(id, a.geo(), a.texture(), a.mask(), a.glow(), a.anim()))
                    .ifPresent(a -> used.putIfAbsent(id, a));
        }

        if (troop.side() >= 0) used.replaceAll((id, a) -> TroopParts.is(id) ? TroopParts.side(a, troop.side()) : a);
        Map<String, PartArt> joined = joinMuzzle(g, parts, used);

        // Pack: body blocks, coats, then part sheets, tallest first on shelves.
        record Item(String key, int w, int h) {}
        List<Item> items = new ArrayList<>();
        for (Dim d : dims) {
            items.add(new Item(d.kind.name(), 2 * d.d + 2 * d.w, d.d + d.h));
            if (d.coat) items.add(new Item(d.kind.name() + "_coat", 2 * d.d + 2 * d.w, d.d + d.h));
        }
        for (var e : used.entrySet()) items.add(new Item("part:" + e.getKey(), e.getValue().texture().w(), e.getValue().texture().h()));
        int width = 128;
        for (Item it : items) while (it.w > width) width *= 2;
        List<Item> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingInt((Item it) -> -it.h));
        Map<String, int[]> at = new HashMap<>();
        int x = 0, y = 0, shelf = 0;
        for (Item it : sorted) {
            if (x + it.w > width) { x = 0; y += shelf; shelf = 0; }
            at.put(it.key, new int[]{x, y});
            x += it.w;
            shelf = Math.max(shelf, it.h);
        }
        int height = 16;
        while (height < y + shelf) height *= 2;

        long seed = seedOf(g);
        // Eye sockets on the head's front face (column 0 at the creature's right), for the face markings.
        List<int[]> eyeRects = new ArrayList<>();
        boolean mouthArt = false;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot().is(PartSlot.MOUTH) && p.seg() >= 0.8 && used.containsKey(p.partId())) mouthArt = true;
        }
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || !def.slot().is(PartSlot.EYES) || p.seg() < 0.8 || !used.containsKey(p.partId())) continue;
            if (p.moved()) continue; // moved by hand: the painted socket would stay behind
            if (stalked(used.get(p.partId()))) continue; // stalks stand on top of the head; no sockets in its face
            double[] e = eyeCentre(headW, headH, p.angleDeg(), mouthArt, sea);
            double sin = Math.sin(Math.toRadians(p.angleDeg()));
            List<Double> xs = Math.abs(sin) < 0.2 && !p.mirror() ? List.of(0.0) : p.mirror() ? List.of(e[0], -e[0]) : List.of(Math.signum(sin) * e[0]);
            for (double ex : xs) {
                // The socket ring hugs the eye's own size.
                GeoModel.Cube ec = used.get(p.partId()).geo().bone("eye").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
                int ew = ec == null ? 4 : (int) ec.size().x(), eh = ec == null ? 5 : (int) ec.size().y();
                int col = (int) Math.round(headW / 2.0 - ex - ew / 2.0), row = (int) Math.round(headH / 2.0 - e[1] - eh / 2.0);
                boolean decal = ec != null && ec.size().z() <= 1; // painted-on eyes carry no socket ring
                eyeRects.add(new int[]{col, row, ew, eh, ex > 0.01 ? 1 : ex < -0.01 ? -1 : 0, decal ? 1 : 0});
            }
        }
        Img atlas = new Img(width, height), glow = new Img(width, height);
        int[][] ramps = {Ramp.of(g.paint().base()), Ramp.of(g.paint().accent()), Ramp.of(g.paint().detail())};
        // A sculpted body is shaded by hand in all nine tones, so it keeps the whole ramp; the plain boxes of a calm
        // skin get a softer one.
        boolean sculptedBody = used.keySet().stream().anyMatch(BodyKit::is);
        if (BodyPainter.calm(g.paint().pattern()) && !sculptedBody) for (int i = 0; i < ramps.length; i++) ramps[i] = Ramp.soft(ramps[i]);

        List<Piece> pieces = new ArrayList<>();
        int along = 0;
        // A coat's marking goes over the finished body (CleanCoat); only small swimmers still have it drawn on their parts' sheets.
        boolean clean = !sea || sculptedBody;
        String pattern = g.paint().pattern() == null ? "solid" : !clean ? g.paint().pattern() : BodyPainter.calm(g.paint().pattern()) ? "calm" : "solid";
        Hide hide = Hide.of(g, seed);
        int total = 0;
        for (Dim d : dims) total += d.d;
        boolean anyGlow = false;
        for (Dim d : dims) {
            int[] main = at.get(d.kind.name());
            int[] coat = d.coat ? at.get(d.kind.name() + "_coat") : new int[]{0, 0};
            Piece p = new Piece(d.kind, d.w, d.h, d.d, d.s0, d.s1, along, main[0], main[1], coat[0], coat[1], d.coat, false);
            boolean lit = BodyPainter.paint(atlas, glow, p, ramps, pattern, hide, seed, total, false, d.kind == Kind.HEAD ? eyeRects : List.of());
            if (d.coat) BodyPainter.paint(atlas, glow, p, ramps, pattern, hide, seed, total, true, List.of());
            if (lit) p = new Piece(p.kind, p.w, p.h, p.d, p.s0, p.s1, p.along0, p.u, p.v, p.coatU, p.coatV, p.coat, true);
            anyGlow |= lit;
            pieces.add(p);
            along += d.d;
        }

        int pupilRow = diet == Diet.HERBIVORE ? 1 : diet == Diet.CARNIVORE ? 2 : 0;
        CreatureLook look = new CreatureLook(g, List.copyOf(pieces), atlas, glow, pupilRow, seed, headRaise, anyGlow, sea);
        for (var e : used.entrySet()) {
            int[] pos = at.get("part:" + e.getKey());
            atlas.blit(e.getValue().colour(ramps, pattern, seed), pos[0], pos[1]);
            if (e.getValue().glow() != null) {
                glow.blit(e.getValue().glowLayer(g.paint().detail()), pos[0], pos[1]);
                look.anyGlowParts = true;
            }
            look.sheetAt.put(e.getKey(), pos);
            look.arts.put(e.getKey(), e.getValue());
        }
        look.kit = BodyKit.of(g, parts, look.arts, seed, troop);
        look.troop = troop;
        look.carryHide(ramps);
        look.joined = joined;
        look.fitWorn((rig.spinePoint(SHOULDER).y() + rig.radiusAt(SHOULDER)));
        look.stand(parts, rig);
        look.lift = look.lift(parts, rig); // before it is dressed: the cloth round its feet would count as the body's
        if (!sea || look.kit != null) { // small swimmers keep theirs until they have a new shape
            CreatureRig.Motion still = new CreatureRig.Motion(0, 0, 0, 0);
            CreatureRig.Pose stands = rig.pose(still, CreatureRig.FLAT, look.lift);
            look.anyGlowParts |= CleanCoat.paint(atlas, glow, ramps, g, parts, look.mesh(parts, rig, stands, still, 0, FaceInput.NONE), stands.spine(), rig::radiusAt, seed);
        }
        if (troop.dress().on()) look.dress(parts, rig);
        if (look.kit != null || !troop.worn().isEmpty()) { // its parts are seated as it stands at rest, not as it happens to be seen first
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            look.mesh(parts, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE);
        }
        return look;
    }

    /**
     * The thighs of legs that have a haunch wear the body's own markings: its nets, bars and patches run on down the leg, so that the
     * leg reads as grown from the flank. Taken from the middle of the sculpted hips' side, clear of the dark back and the pale belly.
     */
    private void carryHide(int[][] ramps) {
        if (kit == null || kit.art().mask() == null || !anyHaunch()) return;
        GeoModel.Cube flank = null;
        for (GeoModel.Bone b : kit.art().geo().bones()) if (kit.has(b.name()) && kit.groupOf(b).equals("hips")) for (GeoModel.Cube c : b.cubes())
            if (flank == null || side(c, 1) > side(flank, 1)) flank = c;
        if (flank == null) return;
        int fu = (int) flank.u(), fv = (int) (flank.v() + flank.px().z()), long0 = (int) flank.px().z(), high = (int) flank.px().y();
        int top = (int) Math.round(high * 0.24), rows = Math.max(2, (int) Math.round(high * 0.4)), cols = Math.max(1, long0 - 2);
        for (var e : arts.entrySet()) {
            PartArt leg = e.getValue();
            if (leg.mask() == null || leg.geo().bone("ik_haunch").isEmpty()) continue;
            int[] at = sheetAt.get(e.getKey());
            for (String name : List.of("ik_haunch", "ik_upper")) for (GeoModel.Cube c : leg.geo().bone(name).orElseThrow().cubes()) {
                int w = (int) c.px().x(), h = (int) c.px().y(), d = (int) c.px().z();
                if (w == 0 || h == 0 || d == 0) continue;
                double grain = h / c.size().y();
                int down = (int) Math.round((4 - c.origin().y() - c.size().y()) * grain), back = (int) Math.round((c.origin().z() + 16) * grain);
                for (int fy = 0; fy < h; fy++) for (int fx = 0; fx < 2 * (w + d); fx++) {
                    int x = (int) c.u() + fx, y = (int) c.v() + d + fy;
                    if (leg.channel(x, y) != 0) continue; // plates, horns and claws are the leg's own
                    // Round the box: outer side, front, inner side, back.
                    int along = fx < d ? back + d - fx : fx < d + w ? back - (fx - d) : fx < 2 * d + w ? back + fx - d - w : back + d + fx - 2 * d - w;
                    int sx = fu + 1 + fold(along, cols), row = down + fy, sy = fv + top + (row < rows ? row : rows - 1 - fold(row - rows, rows / 2)), ch = kit.art().channel(sx, sy);
                    if (ch < 0 || ch > 2) continue;
                    int grey = kit.art().texture().get(sx, sy) >> 16 & 255;
                    if (ch == 0) grey = Math.min(grey, leg.texture().get(x, y) >> 16 & 255); // the leg's own hair and shading show between the markings
                    atlas.set(at[0] + x, at[1] + y, 0xFF000000 | Ramp.tone(ramps[ch], Ramp.toneOf(grey)));
                }
            }
        }
    }

    private boolean anyHaunch() { return arts.values().stream().anyMatch(a -> a.geo().bone("ik_haunch").isPresent()); }

    /** A step along something {@code n} long, there and back again. */
    private static int fold(int i, int n) {
        int k = Math.floorMod(i, 2 * n);
        return k < n ? k : 2 * n - 1 - k;
    }

    private double lift;
    /** How far the head and its mouth reach ahead of the head's middle, and how far under it (below 0), in blocks. */
    private double muzzle, chin;

    /**
     * How much higher than its spine alone asks for this body stands, so that all of it shows: heads, tails and parts underneath
     * are bigger than the spine knows of. For {@link CreatureRig#pose(CreatureRig.Motion, CreatureRig.GroundHeight, double)}.
     * One with no legs lies right on its lowest box, and this may be below 0; one that stands is only ever raised.
     */
    public double lift() { return lift; }

    private double lift(PartLookup parts, CreatureRig rig) {
        boolean lies = rig.plan().legs().isEmpty();
        double low = lowest(parts, rig, 0);
        if (low == Double.MAX_VALUE) return 0;
        double up = lies ? -low : Math.max(0, -low);
        // A tail end or a wing turns up only as far as the ground makes it (LocomotionLook.offGround), so it hangs otherwise once the body is moved.
        for (int i = 0; i < 4 && up != 0; i++) {
            double left = lowest(parts, rig, up);
            if (left > -1e-9) break;
            up -= left;
        }
        return up;
    }

    /** The lowest of all but the legs at rest, held {@code up} higher than its spine alone asks for. */
    private double lowest(PartLookup parts, CreatureRig rig, double up) {
        CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
        BodyMesher.Built all = BodyMesher.built(genome, parts, rig, rig.pose(rest, CreatureRig.FLAT, up), rest, 0, this, FaceInput.NONE);
        double low = Double.MAX_VALUE;
        Frame head = all.mesh().head();
        for (int i = 0; i < all.boxes().size(); i++) {
            int of = i < all.owners().size() ? all.owners().get(i) : -1;
            if (i >= all.mesh().headFrom() && i < all.mesh().headTo() || of >= 0 && of < genome.parts().size() && onHead(genome.parts().get(of), parts)) for (int c = 0; c < 8; c++) {
                Vec3 at = all.boxes().get(i).corner(c).sub(head.o());
                muzzle = Math.max(muzzle, at.dot(head.z()));
                chin = Math.min(chin, at.dot(head.y()));
            }
            // Feet are on the ground already, and what grows on one goes where it goes.
            if (leg(parts, of) || organs.containsKey(2 * of) && leg(parts, organs.get(2 * of).owner())) continue;
            OrientedBox b = all.boxes().get(i);
            low = Math.min(low, b.center().y() - Math.abs(b.ax().y()) * b.hx() - Math.abs(b.ay().y()) * b.hy() - Math.abs(b.az().y()) * b.hz());
        }
        return low;
    }

    private boolean leg(PartLookup parts, int of) {
        return of >= 0 && of < genome.parts().size() && parts.get(genome.parts().get(of).partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent();
    }

    /** Paints and clothes the body as it stands at rest. */
    private void dress(PartLookup parts, CreatureRig rig) {
        CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
        CreatureRig.Pose stands = rig.pose(rest, CreatureRig.FLAT);
        bodyGroups = new ArrayList<>();
        Mesh m = mesh(parts, rig, stands, rest, 0, FaceInput.NONE);
        List<DressPainter.Region> regions = new ArrayList<>();
        Vec3 eye = Vec3.ZERO;
        int eyes = 0;
        double shin = stands.legs().stream().mapToDouble(l -> l.hip().y()).max().orElse(0);
        java.util.Set<Integer> hard = new java.util.HashSet<>(); // a leader's crown and horns
        for (int i = 0; i < m.boxes().size(); i++) {
            int own = i < m.owners().size() ? m.owners().get(i) : -1;
            if (troop.dress().noble() && own >= 0 && (genome.parts().get(own).partId().startsWith(TroopParts.KIN) || genome.parts().get(own).partId().endsWith(":detail_horns"))) hard.add(i);
            if (own >= 0 && parts.get(genome.parts().get(own).partId()).filter(d -> d.slot().is(PartSlot.EYES)).isPresent()) {
                eye = eye.add(m.boxes().get(i).center());
                eyes++;
            }
            if (i >= m.headFrom() && i < m.headTo()) regions.add(DressPainter.Region.HEAD);
            else if (i < posedAt.get()[0]) {
                double s = BodyMesher.spineParam(stands.spine(), m.boxes().get(i).center());
                regions.add(bodyGroups.size() > i && bodyGroups.get(i) != null ? bodyGroups.get(i)
                        : s < 0.13 ? DressPainter.Region.TAIL : s < 0.435 ? DressPainter.Region.HIPS : s < 0.72 ? DressPainter.Region.CHEST : DressPainter.Region.NECK);
            } else if (m.boxes().get(i).center().y() > 0.6 * shin) regions.add(null); // the thigh is left bare
            else regions.add(own >= 0 && parts.get(genome.parts().get(own).partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent() ? DressPainter.Region.LEG : null);
        }
        dressed = DressPainter.paint(troop.dress(), atlas, glow, m.boxes(), regions, hard, eyes == 0 ? null : eye.scale(1.0 / eyes));
        atlas = dressed.atlas();
        glow = dressed.glow();
        bodyGroups = null;
        settled.clear();
    }

    /** The cloth of a dressed body: its boxes again, a little larger. */
    private void clothe(List<OrientedBox> out) {
        int n = out.size();
        for (int i = 0; i < n; i++) {
            OrientedBox b = out.get(i);
            if (b.skin() == null || !dressed.boxes().contains(DressPainter.key(b.skin()))) continue;
            Skin s = b.skin().shifted(0, dressed.down());
            double k = DressPainter.THICK;
            out.add(new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + k, b.hy() + k, b.hz() + k, b.paint(), new Skin(s.uv(), false)));
        }
    }

    /**
     * Makes what a troop grows on its snout ({@link TroopParts#onMouth}) one piece with its mouth, so that it follows the head
     * as the mouth does and what is on the jaw opens with it. Takes the joined parts' own sheets out of {@code used} and
     * returns them by their ids. A sculpted head with a mouth of its own has no mouth part to join: there they stay parts by themselves.
     */
    private static Map<String, PartArt> joinMuzzle(Genome g, PartLookup parts, Map<String, PartArt> used) {
        for (PartPlacement p : g.parts())
            if (BodyKit.is(p.partId()) && used.containsKey(p.partId()) && used.get(p.partId()).geo().bone("at_mouth").isEmpty()) return Map.of();
        int at = mouthShown(g, parts, used::containsKey);
        if (at < 0) return Map.of();
        String mouth = g.parts().get(at).partId();
        Map<String, PartArt> on = new HashMap<>();
        for (String id : List.copyOf(used.keySet())) if (TroopParts.onMouth(id)) {
            PartArt art = used.remove(id);
            used.put(mouth, used.get(mouth).joined(art, joint(id)));
            on.put(id, art);
        }
        return on;
    }

    /**
     * Which part is the mouth on the head, or -1. A head shows one, however many the body has: a weapon worn on it, or else the last it got, which is
     * the fossil mouth of a herd's alpha and the one just added in the editor.
     */
    static int mouthShown(Genome g, PartLookup parts, java.util.function.Predicate<String> hasArt) {
        int shown = -1;
        for (int i = 0; i < g.parts().size(); i++) {
            PartPlacement p = g.parts().get(i);
            if (!onHead(p, parts) || !hasArt.test(p.partId())) continue;
            if (shown < 0 || WeaponLook.is(p.partId()) || !WeaponLook.is(g.parts().get(shown).partId())) shown = i;
        }
        return shown;
    }

    /** Whether it is a mouth on the head, and not one put elsewhere on the body. */
    private static boolean onHead(PartPlacement p, PartLookup parts) {
        return p.seg() >= 0.8 && parts.get(p.partId()).filter(d -> d.slot().is(PartSlot.MOUTH)).isPresent();
    }

    /** What the bones of a part that is one with the mouth begin with. */
    private static String joint(String partId) {
        return partId.substring(TroopParts.PREFIX.length()) + "_";
    }

    /**
     * How much an end of the kit grows with its vertebrae: the local-to-chest radius ratio over the starter's,
     * within 0.8 to 1.3 (a 2% dead zone keeps near-default bodies pixel-identical).
     */
    /** The starter's tip-to-head radius ratio (0.25 at the tip over 0.274 at the head). */
    static final double STARTER_TIP = 0.912;

    /** Head length and height factors for a tip-to-head radius ratio: {length, height}. */
    public static double[] headShape(double tipRatio) {
        double q = tipRatio / STARTER_TIP;
        if (Math.abs(q - 1) < 0.03) return new double[]{1, 1};
        if (q < 1) return new double[]{Math.min(1.5, 1 + (1 - q) * 1.4), Math.max(0.8, 1 - (1 - q) * 0.45)};
        return new double[]{Math.max(0.75, 1 - (q - 1) * 0.7), Math.min(1.15, 1 + (q - 1) * 0.5)};
    }

    public static double endFactor(double ratio, double starterRatio) {
        double k = ratio / starterRatio;
        if (Math.abs(k - 1) < 0.02) return 1;
        return Math.max(0.8, Math.min(1.3, k));
    }

    private boolean anyGlowParts;
    private BodyKit kit;
    private TroopBody troop = TroopBody.NONE;
    /** Parts drawn as part of the mouth ({@link #joinMuzzle}). */
    private Map<String, PartArt> joined = Map.of();
    /** Of those that are drawn smaller than the mouth is: what their bones begin with, by how much, and the point that stays where it is. */
    record Shrunk(String bones, double by, Vec3 at) {}
    private final List<Shrunk> shrunk = new ArrayList<>();
    /** Where along the spine the shoulder is. */
    private static final double SHOULDER = 0.62;
    /** How big each part of a troop's line is drawn on this body ({@link #fitWorn}). */
    private final Map<String, Double> fits = new HashMap<>();
    /** Where the sculpted body's boxes sit in the last posed frame. */


    /** The sculpted body this creature wears in place of the plain kit, or null ({@link BodyKit}). */
    public BodyKit kit() { return kit; }

    /** The seed for this body's idle quirk timers (blinks, sniffs, grazing). */
    /** What everything drawn by chance on a design is drawn from. */
    public static long seedOf(Genome g) { return g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(); }

    public long seed() { return seed; }

    public boolean glows() { return anyGlow || anyGlowParts; }

    /** A spine that starts thinner than this has no tail: an ape's or an upright walker's. */
    public static final double NO_TAIL = 0.02;

    private boolean tailless() { return genome.segments().get(0).radius() < NO_TAIL; }

    public Piece piece(Kind k) {
        for (Piece p : pieces) if (p.kind == k) return p;
        throw new IllegalStateException(k.name());
    }

    // ------------------------------------------------------------------------------------------ posing

    /**
     * Poses the body kit and every hand-built part for a frame.
     *
     * @param motion null for a still pose
     * @param attack attack swing progress 0..1
     */
    public Mesh mesh(PartLookup parts, CreatureRig rig, CreatureRig.Pose pose, CreatureRig.Motion motion, double attack, FaceInput face) {
        if (face == null) face = FaceInput.NONE;
        List<OrientedBox> out = new ArrayList<>();
        Map<String, int[]> seated = new LinkedHashMap<>(); // the boxes of each part of a troop's line, to settle them on the body at the end
        BodyMesher.Spine body = new BodyMesher.Spine(pose.spine());
        double t = motion == null ? 0 : motion.timeSeconds();
        double moving = motion == null ? 0 : motion.moving();
        dev.primordia.core.anim.Life life = motion == null ? dev.primordia.core.anim.Life.NONE : motion.life();
        double still = 1 - moving;
        // A troop's own way of fighting stands in for the plain bite of an attack; only its arms still swing with that.
        FightPose fight = face.downed() ? FightPose.NONE : life.fight();
        boolean fights = fight.get(FightPose.Ch.ON) > 0.5;
        double swing = attack;
        if (fights) attack = 0;
        // Idle acts (picked by the creature's temperament) and sleep.
        double lookAround = life.actHold(dev.primordia.core.anim.Personality.Act.LOOK_AROUND);
        double stretch = life.actHold(dev.primordia.core.anim.Personality.Act.STRETCH);
        double yawn = life.act(dev.primordia.core.anim.Personality.Act.YAWN) * Math.sin(Math.PI * life.actT());
        double scratch = life.actHold(dev.primordia.core.anim.Personality.Act.SCRATCH);
        double sit = life.actHold(dev.primordia.core.anim.Personality.Act.SIT);
        double hop = life.actHold(dev.primordia.core.anim.Personality.Act.HOP);
        double fluff = life.act(dev.primordia.core.anim.Personality.Act.SHAKE);
        double acting = life.actBlend();
        int sleepSide = life.sleepSide();
        double dreaming = CreatureRig.dream(life.seed(), t) * life.rest();

        // A sculpted body is drawn on the same frames as the boxes, once the head's pose is known.
        // reach: how long the stretch of body it covers is, in blocks; each piece is stretched from its own length to
        // fill it, so pieces sculpted shorter than the boxes they replace still meet their neighbours.
        record Sculpted(String group, Frame at, double reach) {}
        List<Sculpted> sculpted = new ArrayList<>();
        Map<String, Frame> groupAt = new HashMap<>();

        int[] chestAt = {0, 0}, hipsAt = {0, 0}; // what a chestplate and leggings are fitted to
        // Spine pieces follow the posed spine.
        for (Piece p : pieces) {
            if (p.s0 < 0 || p.kind == Kind.HEAD || p.kind == Kind.NECK || p.kind == Kind.TAIL1 && tailless()) continue;
            Vec3 a = body.pointAt(p.s0), b = body.pointAt(p.s1);
            int dropPx = p.kind == Kind.HIPS ? 0 : 0;
            if (kit != null) sculpted.add(new Sculpted(group(p.kind), pieceFrame(a, b), b.sub(a).length()));
            else {
                int cut = out.size();
                spineBox(out, p, a, b, dropPx);
                if (p.kind == Kind.CHEST || p.kind == Kind.HIPS) System.arraycopy(new int[]{cut, out.size()}, 0, p.kind == Kind.CHEST ? chestAt : hipsAt, 0, 2);
            }
        }

        // Tail past the spine's end: rises, sways, and the tip lags (follow-through).
        Piece t1 = piece(Kind.TAIL1);
        Vec3 back = body.pointAt(0);
        Vec3 dir = body.tangentAt(0).scale(-1);
        double cyc = motion == null ? 0 : motion.cyclePhase();
        double bend = motion == null ? 0 : motion.bend();
        dev.primordia.core.anim.Flow flow = motion == null ? dev.primordia.core.anim.Flow.NONE : motion.flow();
        double run = flow.run() * moving, trails = flow == dev.primordia.core.anim.Flow.NONE ? 0 : 1;
        Vec3 joint = back.add(dir.scale(PX)); // overlap 1 px
        // Carried lower the more hurt the body is (like a Minecraft wolf's), tucked on a flinch, low when resting,
        // high when celebrating.
        double tilt = 0.30 - 0.45 * (1 - life.health()) - 0.5 * life.hurt() - 0.35 * life.rest() + 0.2 * life.celebrate()
                // Tells lift the tail like a cat's before it springs; a spent body lets it drop.
                + 0.35 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK) + 0.4 * life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW) + 0.2 * life.windup(dev.primordia.core.companion.MoveRules.Pose.CROUCH) - 0.35 * life.spent()
                + 0.9 * life.windup(dev.primordia.core.companion.MoveRules.Pose.TAIL_HIGH) + 0.2 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_UP) // a tail slam's tell: the tail goes high
                // A play-bow stretch lifts the tail high; sitting lays it on the ground.
                + 0.55 * stretch - 0.3 * sit
                + fight.get(FightPose.Ch.TAIL);
        // Wags now and then, fast and wide when happy or celebrating. A body that sits or lies down keeps its tail still, curled
        // round to one side.
        double calm = (1 - life.rest()) * (1 - sit), wags = Math.max(Quirks.wag(seed ^ life.seed(), t, life.happy()), motion == null ? 0 : motion.swim());
        double glee = Math.max(Math.max(life.celebrate(), 0.7 * life.happy() * wags), hop) * calm;
        Vec3 tailEnd = joint;
        double loose = 1 + fight.get(FightPose.Ch.LOOSE), wide = 1 + fight.get(FightPose.Ch.BITE); // how practised it is with its tail and its jaws
        // A fighting tail goes no higher than nearly upright,
        tilt = Math.max(tilt, Math.min(tilt - fight.get(FightPose.Ch.TAIL), TAIL_LOW)); // nor lower than it can swing free
        tilt = Math.min(tilt, Math.max(tilt - fight.get(FightPose.Ch.TAIL), (TAIL_UPRIGHT - Math.asin(clamp(dir.y(), -1, 1))) / 2.7));
        // Its right is carried along it, and not worked out again from where it points: past upright that would turn it back to front.
        Vec3 tailRight = Vec3.UP.cross(dir.flatDir()).normalize();
        for (Kind k : new Kind[]{Kind.TAIL2, Kind.TAIL3}) {
            Piece p = piece(k);
            double follow = k == Kind.TAIL2 ? 1 : 1.7;
            // Overlapping action: each segment swings a beat (0.6 rad) after the one before it.
            double lag = k == Kind.TAIL2 ? 0 : 0.6;
            double wag = (0.22 * wags * Math.sin(2 * Math.PI * 0.5 * t - lag) + 0.03 * Math.sin(2 * Math.PI * 0.12 * t - lag)) * (1 - moving) * (1 - glee) * calm
                    + 0.18 * Math.sin(2 * Math.PI * cyc - lag) * moving * (1 - glee)
                    + 0.45 * Math.sin(2 * Math.PI * 2.4 * t - lag) * glee
                    // Asleep it wraps round toward the head on the sleeping tailRight, the tip flicking in dreams.
                    - 0.85 * sleepSide * life.rest() + (k == Kind.TAIL3 ? 0.3 * dreaming * Math.sin(2 * Math.PI * 4 * t) : 0);
            // It hangs back in a leap and flies up in a drop, streams out level behind a run, and the tip whips after each bound.
            boolean end3 = k == Kind.TAIL3;
            double whip = (end3 ? flow.riseTip() : flow.rise()) * 0.8 + run * (0.1 + 0.05 * flow.gallop()) * Math.sin(2 * Math.PI * (2 - flow.gallop()) * cyc - (end3 ? 2.4 : 1.3));
            Vec3 d = BodyMesher.rotate(dir, tailRight, -(tilt * (1 - 0.6 * run) * follow + whip * (1 - 0.7 * fight.get(FightPose.Ch.ON))));   // tip up
            double round = (wag * loose * (1 - 0.7 * fight.get(FightPose.Ch.ON)) + 0.6 * (trails == 0 ? bend : end3 ? clamp(flow.tip() * loose, -1.7, 1.7) : clamp(flow.mid() * loose, -1.3, 1.3))) * follow + 0.5 * fight.get(FightPose.Ch.CURL);
            d = BodyMesher.rotate(d, Vec3.UP, round).normalize();
            tailRight = BodyMesher.rotate(tailRight, Vec3.UP, round).normalize();
            Vec3 end = joint.add(d.scale(p.d * PX));
            if (tailless()) { }
            else if (kit != null) {
                Vec3 from = joint.sub(dir.scale(PX)); // back over the 1 px left between it and the piece before
                sculpted.add(new Sculpted(group(k), pieceFrame(end, from), end.sub(from).length()));
            }
            else spineBox(out, p, end, joint, 0);
            joint = end.sub(d.scale(PX));
            dir = d;
            tailEnd = end;
        }
        Frame tailTip = new Frame(tailEnd.sub(dir.scale(PX)), tailRight, dir.cross(tailRight).normalize(), dir);

        // Head: raised above the back, turned toward where the creature looks, dipping on a sniff, lagging
        // the breath by 4 ticks.
        Piece head = piece(Kind.HEAD), neck = piece(Kind.NECK);
        Vec3 neckBase = body.pointAt(neck.s0);
        Vec3 fwd = body.tangentAt(1.0);
        Vec3 flatFwd = fwd.flatDir();
        double yaw = clamp(face.lookYaw(), -0.9, 0.9) * (face.downed() ? 0 : 1);
        double busy = life.busy();
        double sniff = face.downed() ? 0 : Quirks.sniff(seed, t) * still * (1 - busy) * (1 - acting);
        // Plant-eating creatures graze now and then while standing about (not players: their head is theirs).
        boolean grazer = false;
        for (PartPlacement p : genome.parts()) {
            PartDefinition d = parts.get(p.partId()).orElse(null);
            if (d != null && d.slot().is(PartSlot.MOUTH) && d.diet() == Diet.HERBIVORE) grazer = true;
        }
        double graze = life.npc() && grazer && !face.downed() ? Quirks.graze(seed, t) * still * (1 - busy) * (1 - acting) : 0;
        double eatDip = Math.max(life.eat(), graze);
        // How this mouth eats, if it has a way of its own: a beak pecks, a cat tugs. Its clip moves the head too.
        int eater = mouthShown(genome, parts, arts::containsKey);
        PartAnim.Clip eatClip = eater < 0 || eatDip <= 0 ? null : arts.get(genome.parts().get(eater).partId()).anim().clip("eat");
        Map<String, Vec3> eating = eatClip == null ? Map.of() : eatClip.sample(t);
        Vec3 eatHead = eating.getOrDefault(HomeFace.HEAD, Vec3.ZERO).scale(eatDip * Math.PI / 180);
        // Work: a peck or chop in time with the body's dip.
        double chop = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 1.1 * t)), 2) * life.work();
        // From here on the neck and what rides it are placed along the posed neck; the body behind it is untouched.
        BodyMesher.Spine raised = rig.neck() != null ? new BodyMesher.Spine(rig.neckPose(pose, motion, attack, eatDip, face.downed()).spine()) : body;
        // A flinch tosses the head up and aside; celebrating holds it high, bobbing; resting lays it down.
        double hurtToss = life.hurt() * Math.sin(Math.PI * Math.min(1, life.hurt() * 1.2));
        double cheer = life.celebrate() * (0.25 + 0.12 * Math.sin(2 * Math.PI * 1.8 * t));
        double pitch = clamp(face.lookPitch(), -0.5, 0.5) * (1 - eatDip) * (1 - life.rest()) + 0.35 * sniff + (face.downed() ? 0.3 : 0)
                + 0.7 * (rig.neck() == null ? eatDip : eatDip * eatDip) - eatHead.x() + 0.5 * chop - 0.55 * hurtToss - cheer + 0.4 * life.rest()
                // Idle acts: a yawn tips the head back, a stretch and a look-around lift it, a scratch leans it in.
                - 0.6 * yawn - 0.25 * stretch - 0.15 * lookAround - 0.1 * sit + 0.15 * scratch
                // Asleep the head nods a little with each slow breath.
                + 0.04 * life.rest() * Math.sin(2 * Math.PI * 0.15 * t)
                // Tells: rear the head back to bite, drop it low to charge, level it to pounce. Spent: droop and pant.
                - 0.45 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK) + 0.6 * life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW) + 0.15 * life.windup(dev.primordia.core.companion.MoveRules.Pose.CROUCH)
                + 0.45 * life.spent() + 0.08 * Math.sin(2 * Math.PI * 2.5 * t) * life.spent()
                - 0.3 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_UP) + 0.15 * life.windup(dev.primordia.core.companion.MoveRules.Pose.SWIPE)
                + fight.get(FightPose.Ch.HEAD);
        // Reared up to look, the head stays level on the tipped body and turns as its owner looks.
        pitch += fight.get(FightPose.Ch.LEVEL) * Math.asin(clamp(fwd.y(), -1, 1));
        // A troop carries its head as its line does: level behind a shield or a horn, a calf's hanging.
        pitch += (troop.level() * Math.asin(clamp(fwd.y(), -1, 1)) + Math.toRadians(troop.droop())) * (1 - life.rest()) * (1 - eatDip) * (face.downed() ? 0 : 1);
        if (fights) { // a head that hangs low goes no further down than the ground
            double size = kit == null ? 1 : kit.headSize(), snout = (kit == null ? head.d : head.d / 2.0 - kit.reach("head")[0]) * size + MOUTH_AHEAD, room = raised.pointAt(neck.s1).y() / PX - 0.5 * head.h * size;
            double most = Math.asin(clamp(room / snout, -0.2, 1)) + Math.asin(clamp(fwd.y(), -1, 1))
                    - 0.6 * Math.max(0, fight.get(FightPose.Ch.JAW)); // and its lower jaw, if that hangs open, not either
            pitch -= fight.get(FightPose.Ch.ON) * Math.max(0, pitch - most);
        }
        yaw = yaw * (1 - life.rest()) * (1 - lookAround) + 0.85 * sleepSide * life.rest() + 0.25 * hurtToss * Math.sin(2 * Math.PI * 3 * t)
                // Looking around: one way, then the other; a scratch turns the head toward the itch.
                + 0.8 * Math.sin(2 * Math.PI * life.actT()) * lookAround + 0.45 * sleepSide * scratch
                + 0.3 * life.stunned() * Math.sin(2 * Math.PI * 1.2 * t) // dazed: the head wobbles
                + eatHead.y() + fight.get(FightPose.Ch.YAW);
        double neckTurn = 0, neckNod = 0;
        if (rig.neck() != null && !face.downed()) {
            // The neck goes first and the head follows it round: most of a turn and part of a nod are the neck's own.
            double first = yaw + 0.8 * (Math.sin(2 * Math.PI * (life.actT() + 0.05)) - Math.sin(2 * Math.PI * life.actT())) * lookAround;
            neckTurn = 0.55 * first;
            neckNod = 0.4 * clamp(face.lookPitch(), -0.5, 0.5) * (1 - eatDip) * (1 - life.rest());
        }
        BodyMesher.Spine spine = neckTurn == 0 && neckNod == 0 ? raised : swung(raised, neckTurn, neckNod);
        Vec3 hz = BodyMesher.rotate(fwd, Vec3.UP, yaw); // positive turns toward +x, the right
        Vec3 hRight = hz.upAcross().cross(hz).normalize(); // world up x forward, even when the neck points straight up
        hz = BodyMesher.rotate(hz, hRight, pitch).normalize(); // positive pitch looks down
        double tipped = fight.get(FightPose.Ch.ROLL) + eatHead.z();
        if (tipped != 0) hRight = BodyMesher.rotate(hRight, hz, tipped).normalize();
        Vec3 hy = hz.cross(hRight).normalize();
        double breathe = (0.5 + 0.5 * life.rest()) * PX * Math.sin(2 * Math.PI * (0.25 - 0.1 * life.rest()) * (t - 0.2));
        // The neck stretches down to reach the ground when eating, and the head rests low when lying down.
        double reachDown = (0.8 * eatDip + 0.4 * life.rest()) * headRaisePx * PX + 2 * PX * eatDip;
        Vec3 neckTop = spine.pointAt(neck.s1).add(Vec3.UP.scale(headRaisePx * PX * 0.6 + breathe - reachDown));
        Vec3 headCentre = neckTop.add(hz.scale((head.d / 2.0 - 1) * PX)).add(hy.scale(headRaisePx * PX * 0.4));
        if (rig.neck() != null && eatDip > 0) { // however long its neck and its muzzle, it eats off the ground, not from under it
            double under = eatDip * Math.max(0, -(headCentre.y() + hy.y() * chin + Math.min(0, hz.y() * muzzle)));
            headCentre = headCentre.add(Vec3.UP.scale(under));
        }
        Frame headFrame = new Frame(headCentre, hRight, hy, hz);
        Vec3 headBack = headCentre.sub(hz.scale((head.d / 2.0 - 1) * PX));
        boolean threat = attack > 0 && !face.downed();
        int headFrom = 0, headTo = 0, napeFrom = 0, napeTo = 0;
        Nape nape = null;
        if (kit != null) {
            Vec3 neckFrom = neckBase.add(flatFwd.scale(-PX));
            // The neck runs from the chest to the back of the sculpted head (not the plain box's), and is stretched
            // from its own length, so a short sculpted neck on a long spine still meets the head.
            Vec3 kitHeadBack = headCentre.sub(hz.scale(Math.max(0, kit.reach("head")[1]) * kit.headSize() * PX));
            sculpted.add(new Sculpted("neck", pieceFrame(neckFrom, kitHeadBack), kitHeadBack.sub(neckFrom).length()));
            sculpted.add(new Sculpted("head", headFrame, 0));
            // The model's own motion: its jaw, its clips, and whatever sways or flicks by its name.
            Map<String, Vec3> bp = new HashMap<>();
            PartAnim.Clip biteClip = kit.art().anim().clip("bite"), idleClip = kit.art().anim().clip("idle"), flare = kit.art().anim().clip("flare");
            double jaw = (face.downed() ? 0.25 : 0) + 0.06 * sniff + 0.25 * eatDip * (0.5 - 0.5 * Math.cos(2 * Math.PI * 2.5 * t)) + 0.3 * cheer
                    + 0.35 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK)
                    + 0.2 * life.spent() * (0.5 + 0.5 * Math.sin(2 * Math.PI * 2.5 * t)) + 0.95 * yawn + Math.max(0, fight.get(FightPose.Ch.JAW));
            if (biteClip != null) {
                if (threat) add(bp, biteClip.sampleFraction(attack), wide);
            } else {
                jaw = Math.max(0.7 * wide * biteCurve(attack), jaw);
            }
            if (grazer && attack <= 0) jaw += 0.12 * Quirks.chew(seed, t) * (1 - moving);
            add(bp, Map.of("jaw", new Vec3(-Math.toDegrees(jaw), 0, 0)), 1);
            if (idleClip != null && !face.downed()) add(bp, idleClip.sample(t), 1);
            if (flare != null && threat) add(bp, flare.sampleFraction(Math.min(1, attack * 1.6)), 1);
            if (ApexLook.is(kit.art().partId()) && motion != null) ApexParts.add(bp, kit.art(), fight, motion);
            if (!face.downed()) {
                double bristle = Math.max(threat ? Math.min(1, attack * 2) : 0, Math.max(life.windup(), 0.8 * life.hurt()));
                DetailMotion.add(bp, kit.art().geo().bones(), new DetailMotion.Drive(t, moving, bristle,
                        life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW), life.celebrate(),
                        motion == null ? 0 : rig.flight(motion), life.rest(), seed ^ 0x51C7));
                double flick = Quirks.earFlick(seed, t) * (1 - life.rest());
                Vec3 ear = new Vec3(30 * life.hurt() + 20 * life.rest() - 10 * life.celebrate() + 8 * moving + 14 * run + 30 * flow.rise() + 60 * flow.sink(), 0, 18 * flick);
                for (GeoModel.Bone b : kit.art().geo().bones()) if (b.name().startsWith("ear")) bp.merge(b.name(), ear, Vec3::add);
            }
            posedAt.get()[1] = out.size();
            List<DressPainter.Region> groups = bodyGroups;
            if (groups != null) {
                groups.clear();
                while (groups.size() < posedAt.get()[1]) groups.add(null);
            }
            if (known != null) {
                out.addAll(known.boxes().subList(0, known.bodyBoxes()));
                headFrom = known.headFrom();
                headTo = known.headTo();
                chestAt = known.wear().chest();
                hipsAt = known.wear().hips();
                if (known.throat() != null) {
                    napeFrom = known.throat().from();
                    napeTo = known.throat().to();
                }
            }
            for (Sculpted s : sculpted) {
                groupAt.put(s.group(), s.at());
                if (s.group().equals("neck") && rig.neck() != null && kit.has("neck")) nape = new Nape(s.at(), s.reach(), rig.neck(), rig.neckLength(), neckTurn);
                if (known != null) continue;
                if (s.group().equals("head")) headFrom = headTo = out.size();
                if (!kit.has(s.group())) continue;
                double[] own = kit.reach(s.group());
                double longer = own[1] > own[0] ? Math.max(1, s.reach() / ((own[1] - own[0]) * kit.size() * PX)) : 1;
                Vec3 st = kit.scale(s.group(), longer);
                int cut = out.size();
                pose(out, kit.art(), s.at(), bp, 0, 0, b -> kit.has(b.name()) && kit.art().geo().under(b, s.group()) && !(fight.get(FightPose.Ch.BARE) > 0 && ApexParts.shell(kit.art(), b)), st);
                if (s.group().equals("neck") && nape != null) {
                    curve(out, cut, nape, longer);
                    napeFrom = cut;
                    napeTo = out.size();
                }
                if (s.group().equals("head")) headTo = out.size();
                if (s.group().equals("chest")) chestAt = new int[]{cut, out.size()};
                if (s.group().equals("hips")) hipsAt = new int[]{cut, out.size()};
                DressPainter.Region r = DressPainter.region(s.group());
                if (groups != null) while (groups.size() < out.size()) groups.add(r);
            }
            posedAt.get()[2] = out.size();
        } else {
            headFrom = out.size();
            out.add(OrientedBox.skinned(headCentre, hRight, hy, hz, head.w * PX / 2, head.h * PX / 2, head.d * PX / 2,
                    Skin.box(head.u, head.v, head.w, head.h, head.d, head.glow)));
            headTo = out.size();
            if (head.coat) out.add(coat(head, headCentre, hRight, hy, hz));
            // Neck bridges the chest and the back of the head.
            spineBox(out, neck, neckBase.add(flatFwd.scale(-PX)), headBack, 0);
        }
        posedAt.get()[0] = out.size();
        List<Integer> owners = new ArrayList<>();
        own(owners, out, -1);
        Map<Integer, List<Mount>> mounts = new HashMap<>();

        Set<Integer> drawn = new java.util.HashSet<>();
        for (int i = 0; i < genome.parts().size(); i++) if (joined.containsKey(genome.parts().get(i).partId())) drawn.add(i); // with the mouth
        double hw = head.w * PX / 2, hh = head.h * PX / 2, hl = head.d * PX / 2;

        // Hand-built parts.
        boolean mouthModel = false;
        GeoModel.Bone mouthAt = null;
        List<PartPlacement> placements = genome.parts();
        if (kit != null) {
            // A sculpted head has its own mouth; the mouth part's art stays off it.
            drawn.add(kit.index());
            if (ApexLook.of(genome) != null) for (int i = 0; i < placements.size(); i++) {
                String id = placements.get(i).partId();
                if (parts.get(id).filter(d -> ApexLook.covers(d) || d.slot().is(PartSlot.ARM) && !arts.containsKey(id)).isPresent()) drawn.add(i);
            }
            // ...unless the head leaves a place for one (an at_mouth marker): then the creature's own mouth part goes there.
            mouthAt = kit.art().geo().bone("at_mouth").orElse(null);
            if (mouthAt == null) {
                mouthModel = true;
                for (int i = 0; i < placements.size(); i++) if (onHead(placements.get(i), parts)) drawn.add(i);
            }
        }
        int mouth = mouthShown(genome, parts, arts::containsKey);
        // Any other mouth stays off the head: without a place of its own it would be drawn as a plain box over the first.
        if (mouth >= 0) for (int i = 0; i < placements.size(); i++) if (i != mouth && onHead(placements.get(i), parts)) drawn.add(i);
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if ((kit == null || mouthAt != null) && i == mouth && !mouthModel) {
                mouthModel = true;
                if (leftOut(i) && !parts.get(placements.get(only).partId()).map(d -> d.slot().is(PartSlot.EYES)).orElse(false)) { drawn.add(i); continue; }
                // The jaw hangs just under the head like a chin, leaving room for low, friendly eyes.
                Vec3 mo = mouthAt == null ? null : mouthAt.pivot().scale(kit.headSize());
                Frame socket = new Frame(mo == null ? headFrame.at(0, -head.h / 2.0 + (sea ? 0 : MOUTH_UP), -head.d / 2.0) : headFrame.at(mo.x(), mo.y(), mo.z()), hRight, hy, hz);
                double unit = kit == null ? 1 : kit.headSize();
                Mount mount = new Mount(Hold.SOCKET, socket, 1, unit, shifted(socket, p.offset(), 1, unit));
                mounts.put(i, List.of(mount));
                socket = new Frame(mount.drawn(), hRight, hy, hz);
                Map<String, Vec3> bp = new HashMap<>();
                PartAnim.Clip biteClip = art.anim().clip("bite"), idleClip = art.anim().clip("idle");
                double jaw = (face.downed() ? 0.25 : 0) + 0.06 * sniff
                        + (eatClip != null ? 0 : 0.25 * eatDip * (0.5 - 0.5 * Math.cos(2 * Math.PI * 2.5 * t))) + 0.3 * cheer
                        // Jaws open as it rears back to bite; a spent body pants with its mouth open.
                        + 0.35 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK)
                        + 0.2 * life.spent() * (0.5 + 0.5 * Math.sin(2 * Math.PI * 2.5 * t))
                        + 0.95 * yawn // a big slow yawn
                        + Math.max(0, fight.get(FightPose.Ch.JAW));
                if (biteClip != null) {
                    if (threat) add(bp, biteClip.sampleFraction(attack), wide);
                } else {
                    jaw = Math.max(0.7 * wide * biteCurve(attack), jaw);
                }
                if (idleClip != null) {
                    // The part's own idle (a jaw snap, a gulp, a beak clack) on a seeded timer while standing.
                    double it = Quirks.burst(seed ^ art.partId().hashCode(), t, 5, 7, idleClip.length());
                    if (it >= 0 && !threat && !face.downed()) add(bp, idleClip.sample(it), 1 - moving);
                } else if (def.diet() == Diet.HERBIVORE && attack <= 0) {
                    jaw += 0.12 * Quirks.chew(seed, t) * (1 - moving);
                }
                add(bp, eating, eatDip);
                add(bp, Map.of("jaw", new Vec3(-Math.toDegrees(jaw), 0, 0)), 1);
                // On a sculpted head the mouth is sized to the skull, whatever size the species gave it, until a player sizes it.
                Vec3 mouthBy = stretch(p.shape(), def.slot(), false).scale(mouthAt != null ? 0.85 * kit.headSize() * (p.inHand() ? LocomotionLook.size(p.scale()) : 1) : LocomotionLook.size(p.scale()));
                if (kit != null && !HomeFace.is(art)) mouthBy = mul(mouthBy, muzzle(kit.art().partId()));
                Frame mouthIn = turned(socket, p.shape());
                pose(out, art, mouthIn, bp, 0, 0, b -> joined.keySet().stream().noneMatch(id -> b.name().startsWith(joint(id))), mouthBy);
                for (String id : joined.keySet()) {
                    int from = out.size();
                    TroopMotion.add(bp, joined.get(id), joint(id), fight, t);
                    pose(out, art, mouthIn, bp, 0, 0, b -> b.name().startsWith(joint(id)), mouthBy.scale(TroopMotion.swell(id, fight)));
                    if (out.size() > from) seated.put(id, new int[]{from, out.size()});
                }
                own(owners, out, i);
                drawn.add(i);
            }
        }
        int mouthTo = out.size();
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null) continue;
            if (def.slot().is(PartSlot.EYES)) {
                if (leftOut(i)) { drawn.add(i); continue; }
                Quirks.Eye expr = face.downed() ? Quirks.Eye.CLOSED
                        : life.hurt() > 0.4 || life.rest() > 0.7 || life.stunned() > 0.5 ? Quirks.Eye.CLOSED
                        : attack > 0 || life.windup() > 0.3 || fights ? Quirks.Eye.ANGRY
                        : life.spent() > 0.5 ? Quirks.Eye.HALF
                        : life.celebrate() > 0.5 || hop > 0.4 ? Quirks.Eye.HAPPY
                        : yawn > 0.4 ? Quirks.Eye.CLOSED
                        : scratch > 0.3 || stretch > 0.5 ? Quirks.Eye.HALF
                        : life.rest() > 0.3 || life.eat() > 0.5 ? Quirks.Eye.HALF
                        : !lidless && Quirks.blinking(seed ^ life.seed() ^ face.seed(), t) ? Quirks.Eye.CLOSED // all its eyes at once
                        : face.eyes() != null ? face.eyes()
                        : face.happy() ? Quirks.Eye.HAPPY
                        : sniff > 0.5 ? Quirks.Eye.HALF
                        : Quirks.Eye.OPEN;
                boolean living = LivingEye.is(art);
                int whites = out.size();
                LivingEye.Look lids = living ? LivingEye.look(life, face, attack, seed ^ life.seed() ^ face.seed(), t, lidless) : null;
                boolean shut = living && lids.up() > 0.7;
                int[] stride = frameStride(art);
                int rows = pupilRows(art);
                int row = pupilRow < rows && !face.dark() ? pupilRow : 0; // the first is round and wide
                // Sheets with several eye styles stack them in threes (round, bar, slit pupils); the placement's
                // shape picks the style.
                if (rows >= 6 && rows % 3 == 0) row += Math.min(eyeStyle(p.shape()), rows / 3 - 1) * 3;
                double du = living ? 0 : expr.ordinal() * stride[0], dv = living ? 0 : row * stride[1];
                double sin = Math.sin(Math.toRadians(p.angleDeg()));
                List<Double> pads = new ArrayList<>();
                if (p.seg() < 0.8) {
                    // On the body: flat on the hide and looking out of it, or standing up on a stalk.
                    int from = kit == null ? 0 : posedAt.get()[1], to = kit == null ? posedAt.get()[0] : posedAt.get()[2];
                    double grow = LocomotionLook.size(p.scale());
                    List<Mount> held = new ArrayList<>();
                    for (double side : p.mirror() && Math.abs(sin) > 0.05 ? new double[]{1, -1} : new double[]{1}) {
                        Frame on = surface(spine, p.seg(), side < 0 ? 360 - p.angleDeg() : p.angleDeg());
                        if (kit != null) on = onHide(out, from, to, on);
                        double hand = on.y().dot(hRight) < -0.05 ? -1 : 1;
                        held.add(new Mount(Hold.SURFACE, on, side, 1, on.o()));
                        Seat seat;
                        if (stalked(art)) seat = new Seat(new Frame(on.o(), on.x().scale(hand), on.y(), on.z()), 0);
                        else {
                            Frame f = facing(on.o(), on.y(), new Frame(on.o(), hRight, Vec3.UP, on.z()));
                            seat = seat(out, from, to, new Frame(f.o(), f.x().scale(hand), f.y(), f.z()), art, p, grow, side, true);
                        }
                        pads.add(seat.pad());
                        pose(out, art, seat.at(), Map.of(), du, dv, b -> LivingEye.drawn(b, shut), ONE.scale(grow));
                    }
                    if (living) livingEyes(out, whites, art, p, lids, life, face, headFrame, t, pads);
                    mounts.put(i, held);
                    own(owners, out, i);
                    drawn.add(i);
                    continue;
                }
                if (kit != null && !kit.eyes().isEmpty()) {
                    // A sculpted head says where its eyes go; the placement's offset moves them over it from there.
                    Vec3 es = ONE.scale(kit.troop().eyes() * (kit.art().partId().contains(":kit_home_") ? 0.95 * kit.headSize() * (p.inHand() ? LocomotionLook.size(p.scale()) : 1) : LocomotionLook.size(p.scale())));
                    List<Mount> held = new ArrayList<>();
                    for (GeoModel.Bone at : kit.eyes()) {
                        Vec3 o = at.pivot().scale(kit.headSize()), r = at.rotation();
                        Vec3 ex = turn(new Vec3(1, 0, 0), r), ey = turn(new Vec3(0, 1, 0), r), ez = turn(new Vec3(0, 0, -1), r);
                        double[] sides = eyeSides(p, Math.abs(o.x()) < 0.01);
                        if (p.inHand() && !p.mirror() && Math.abs(sin) < 0.2) { // one eye, in the middle of the brow
                            List<OrientedBox> front = new ArrayList<>(out.subList(headFrom, headTo));
                            front.addAll(out.subList(posedAt.get()[0], mouthTo));
                            Frame brow = forehead(front, 0, front.size(), headFrame, o, eyeHalf(art, p)[1] * es.x() / PX), rest = new Frame(brow.o(), hRight, hy, hz);
                            Frame f = p.moved() ? onFace(out, headFrom, headTo, shifted(rest, p.offset(), 1, kit.headSize()), headFrame, true) : brow;
                            if (stalked(art)) f = new Frame(f.o(), hRight, hy, hz);
                            Seat seat = seat(out, headFrom, headTo, f, art, p, es.x(), 1, !stalked(art));
                            held.add(new Mount(Hold.SOCKET, rest, 1, kit.headSize(), f.o()));
                            pads.add(seat.pad());
                            pose(out, art, seat.at(), Map.of(), du, dv, b -> LivingEye.drawn(b, shut), es);
                            break;
                        }
                        Vec3[] spots = p.moved() ? apart(out, headFrom, headTo, headFrame, new Frame(headFrame.at(o.x(), o.y(), o.z()), hRight, hy, hz),
                                new Frame(headFrame.at(-o.x(), o.y(), o.z()), hRight, hy, hz), p, art, es.x(), kit.headSize(), sides) : null;
                        for (double side : sides) {
                            Vec3 m = new Vec3(side, 1, 1);
                            Frame socket = new Frame(headFrame.at(o.x() * side, o.y(), o.z()), dir(headFrame, mul(ex, m)), dir(headFrame, mul(ey, m)), dir(headFrame, mul(ez, m)));
                            Frame rest = new Frame(socket.o(), hRight, hy, hz);
                            if (p.moved()) {
                                Frame f = onFace(out, headFrom, headTo, spots[side < 0 ? 1 : 0], headFrame, spots[0] == spots[1]);
                                socket = stalked(art) ? new Frame(f.o(), hRight.scale(side), hy, hz) : new Frame(f.o(), f.x().scale(side), f.y(), f.z());
                            }
                            held.add(new Mount(Hold.SOCKET, rest, side, kit.headSize(), socket.o()));
                            if (side < 0 && spots != null && spots[0] == spots[1]) continue; // the two met in the middle, as one
                            Seat seat = seat(out, headFrom, headTo, socket, art, p, es.x(), side, p.moved() && !stalked(art));
                            pads.add(seat.pad());
                            pose(out, art, seat.at(), Map.of(), du, dv, b -> LivingEye.drawn(b, shut), es);
                        }
                    }
                    if (living) livingEyes(out, whites, art, p, lids, life, face, headFrame, t, pads);
                    mounts.put(i, held);
                    own(owners, out, i);
                    drawn.add(i);
                    continue;
                }
                if (stalked(art)) {
                    // Stalks stand on top of the head and sway on springs: they lean back as the creature runs,
                    // drift while it stands, and trail a turn of the head.
                    double ex = Math.min(head.w / 2.0 - 2, Math.max(2, head.w / 2.0 * 0.45));
                    List<Mount> held = new ArrayList<>();
                    for (double side : p.mirror() || Math.abs(sin) >= 0.2 ? (p.mirror() ? new double[]{1, -1} : new double[]{sin >= 0 ? 1 : -1}) : new double[]{0}) {
                        double lean = 14 * moving + 5 * Math.sin(2 * Math.PI * 0.5 * t + side) * (1 - moving) + 10 * sniff;
                        double sway = 7 * Math.sin(2 * Math.PI * 0.25 * t + 1.7 * side) - 18 * face.lookYaw();
                        Map<String, Vec3> sp = new HashMap<>();
                        for (GeoModel.Bone b : art.geo().bones()) if (b.name().startsWith("spring_")) sp.put(b.name(), new Vec3(lean, 0, sway * (side == 0 ? 1 : side)));
                        Vec3 sx = side < 0 ? hRight.scale(-1) : hRight;
                        Frame socket = new Frame(headFrame.at(side * ex, head.h / 2.0, -head.d / 2.0 + 3), sx, hy, hz);
                        double hand = side < 0 ? -1 : 1;
                        Frame rest = new Frame(socket.o(), hRight, hy, hz);
                        if (p.moved()) socket = new Frame(onFace(out, headFrom, headTo, shifted(rest, p.offset(), hand, 1), headFrame).o(), sx, hy, hz);
                        held.add(new Mount(Hold.SOCKET, rest, hand, 1, socket.o()));
                        pose(out, art, turned(socket, turnOf(p, hand)), sp, du, dv, b -> LivingEye.drawn(b, shut), ONE.scale(LocomotionLook.size(p.scale())));
                    }
                    if (living) livingEyes(out, whites, art, p, lids, life, face, headFrame, t, pads);
                    mounts.put(i, held);
                    own(owners, out, i);
                    drawn.add(i);
                    continue;
                }
                double[] e = eyeCentre(head.w, head.h, p.angleDeg(), mouthModel, sea);
                double ex = e[0], ey = e[1];
                // Painted eyes keep about a third of the face's width: on big heads they grow with it.
                GeoModel.Cube eyeCube = art.geo().bone("eye").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
                double eyeScale = eyeCube != null && eyeCube.size().z() <= 1 ? p.scale() * Math.max(1, head.w / 14.0) : p.scale();
                double side = sin >= 0 ? 1 : -1;
                double[] sides = Math.abs(sin) < 0.2 && !p.mirror() ? new double[]{0} : p.mirror() ? new double[]{side, -side} : new double[]{side};
                // A pair never merges into one dark band across a small face: painted eyes move apart until
                // two pixels of face show between them.
                if (p.mirror() && eyeCube != null && eyeCube.size().z() <= 1) ex = Math.max(ex, eyeCube.size().x() * LocomotionLook.size(eyeScale) / 2 + 1);
                double half = eyeHalf(art, p)[0] * eyeSize(eyeScale) / PX;
                if (living && sides.length == 2) ex = Math.max(half, Math.min(ex, head.w / 2.0 - half)); // a big one doesn't hang over the head's side
                List<Mount> held = new ArrayList<>();
                Vec3[] spots = p.moved() && sides.length == 2 ? apart(out, headFrom, headTo, headFrame, new Frame(headFrame.at(ex, ey, -head.d / 2.0), hRight, hy, hz),
                        new Frame(headFrame.at(-ex, ey, -head.d / 2.0), hRight, hy, hz), p, art, eyeSize(eyeScale), 1, sides) : null;
                for (double s : sides) {
                    double hand = s < 0 ? -1 : 1;
                    Frame rest = new Frame(headFrame.at(s * ex, ey, -head.d / 2.0), hRight, hy, hz);
                    Frame spot = new Frame(rest.o(), hRight.scale(hand), hy, hz);
                    if (p.moved()) {
                        Frame f = onFace(out, headFrom, headTo, spots == null ? shifted(rest, p.offset(), hand, 1) : spots[hand < 0 ? 1 : 0], headFrame, spots != null && spots[0] == spots[1]);
                        spot = new Frame(f.o(), f.x().scale(hand), f.y(), f.z());
                    }
                    held.add(new Mount(Hold.SOCKET, rest, hand, 1, spot.o()));
                    if (spots != null && spots[0] == spots[1] && s != sides[0]) continue; // the two met in the middle, as one
                    Seat seat = seat(out, headFrom, headTo, spot, art, p, eyeSize(eyeScale), hand, p.moved());
                    pads.add(seat.pad());
                    eye(out, art, seat.at(), du, dv, eyeScale, shut);
                }
                if (living) livingEyes(out, whites, art, p, lids, life, face, headFrame, t, pads);
                mounts.put(i, held);
                own(owners, out, i);
                drawn.add(i);
            }
        }

        wholeEyes(out, owners, placements, parts);
        if (kit != null) fillPits(out, headFrom, headTo, kit, placements, parts);

        // On a sculpted body they stand on its drawn hide, not on the plain body it replaced (see onHide).
        // Surface details and body armour (spikes, horns, frills, quills, plates): stand on the kit's surface, +Y
        // outward, -Z toward the head. Placed at the head end (seg 0.84 and up) they ride the head. Frills, crests
        // and quills flare when the creature attacks and now and then on their own; plates brace.
        int skullFrom = headFrom, skullTo = headTo;
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null || (!def.slot().is(PartSlot.DETAIL) && !def.slot().is(PartSlot.BODY)) || LocomotionLook.tailEnd(art)) continue;
            if (kit != null && BodyKit.is(p.partId())) { // the body itself, or a second one an older design wears under it
                drawn.add(i);
                continue;
            }
            if (leftOut(i)) { drawn.add(i); continue; }
            if (TroopParts.onMouth(p.partId())) { // on a sculpted head whose mouth is its own: at the front of it, moving with its bite
                Vec3 nose = kit == null ? new Vec3(0, -head.h / 2.0, -head.d / 2.0) : new Vec3(0, -2, kit.reach("head")[0] + 3).scale(kit.headSize());
                double jaw = Math.max(0.7 * wide * (threat ? biteCurve(attack) : 0), 0.3 * cheer + 0.95 * yawn) + Math.max(0, fight.get(FightPose.Ch.JAW));
                int from = out.size();
                Map<String, Vec3> bp = new HashMap<>(Map.of("jaw", new Vec3(-Math.toDegrees(jaw), 0, 0)));
                TroopMotion.add(bp, art, "", fight, t);
                pose(out, art, new Frame(headFrame.at(nose.x(), nose.y(), nose.z()), hRight, hy, hz), bp, 0, 0, b -> true,
                        ONE.scale(TroopMotion.swell(p.partId(), fight) * 0.85 * (kit == null ? 1 : kit.headSize())));
                seated.put(p.partId(), new int[]{from, out.size()});
                own(owners, out, i);
                drawn.add(i);
                continue;
            }
            if (HeadPieces.CHEST.equals(p.partId()) || HeadPieces.is(p.partId())) {
                double alarm = Math.max(threat ? HeadPieces.alarm(attack) : 0, Math.max(life.windup(), 0.8 * life.hurt()));
                mounts.put(i, HeadPieces.CHEST.equals(p.partId())
                        ? wardenChest(out, art, p, spine, headFrame, head, kit == null ? 0 : posedAt.get()[1], kit == null ? headFrom : skullFrom, 2 * i, HeadPieces.beat(t, moving, alarm, seed ^ i))
                        : headPiece(out, art, p, spine, headFrame, head, skullFrom, skullTo, 2 * i, t, face.downed() ? 0 : alarm, moving, life.rest(), motion == null ? 0 : rig.flight(motion), life.celebrate()));
                own(owners, out, i);
                drawn.add(i);
                continue;
            }
            if (MobPieces.is(p.partId())) {
                boolean onHead = p.seg() >= HEAD_SEG;
                int key = MOB_SEATS + 64 * i;
                double alarm = face.downed() ? 0 : Math.max(threat ? HeadPieces.alarm(attack) : 0, Math.max(life.windup(), 0.8 * life.hurt()));
                Frame middle = headFrame;
                Nape on = nape != null && !onHead && p.seg() > piece(Kind.CHEST).s1 ? nape : null;
                int hideFrom = on != null ? napeFrom : posedAt.get()[1], hideTo = on != null ? napeTo : posedAt.get()[2];
                if (on != null) {
                    middle = on.surface(along(p.seg()), 0);
                } else if (!onHead) {
                    Vec3 ahead = spine.tangentAt(p.seg()), up = BodyMesher.radialDir(ahead, 0);
                    middle = new Frame(spine.pointAt(p.seg()), up.cross(ahead).normalize(), up, ahead);
                }
                mounts.put(i, MobPieces.draw(this, out, art, p, (seg, angle, nth) -> {
                    Frame at = onHead ? headSurface(headFrame, head, seg, angle) : on != null ? on.surface(along(seg), angle) : surface(spine, seg, angle);
                    return kit == null ? at : seat(key + nth, at, () -> onHead ? onSkull(out, skullFrom, skullTo, at, headFrame) : onHide(out, hideFrom, hideTo, at));
                }, middle, new MobPieces.Mood(t, alarm, moving, life.rest(), life.celebrate()), kit == null ? 1 : onHead ? mobFit(out, art, skullFrom, skullTo) : clamp(across("chest") / (15 * PX), 0.7, 1.45),
                        stretch(p.shape(), PartSlot.DETAIL, false), seed ^ i));
                own(owners, out, i);
                drawn.add(i);
                continue;
            }
            if (troop.worn().get(p.partId()) == TroopBody.Fit.SHIELD && headTo > headFrom) {
                Vec3 ahead = new Vec3(hz.x(), 0, hz.z()).normalize();
                int from = out.size();
                Map<String, Vec3> bp = new HashMap<>();
                TroopMotion.add(bp, art, "", fight, t);
                collar(out, art, Vec3.UP.cross(ahead).normalize(), ahead, headFrom, headTo, bp, SHIELD_TIPS * fight.get(FightPose.Ch.WORK));
                seated.put(p.partId(), new int[]{from, out.size()});
                own(owners, out, i);
                drawn.add(i);
                continue;
            }
            Map<String, Vec3> bp = new HashMap<>();
            PartAnim.Clip flare = art.anim().clip("flare"), idle = art.anim().clip("idle");
            if (flare != null) {
                double ft = Quirks.burst(seed ^ (art.partId().hashCode() * 31L), t, 9, 9, flare.length() * EASY);
                if (threat) add(bp, flare.sampleFraction(Math.min(1, attack * 1.6)), 1);
                else if (ft >= 0 && !face.downed()) add(bp, flare.sample(ft / EASY), 0.6 * still); // for itself: slow and small, and not on the move
            }
            if (flare != null && !threat && life.celebrate() > 0) add(bp, flare.sampleFraction(0.5), life.celebrate());
            if (idle != null && !face.downed()) add(bp, idle.sample(t), 1);
            if (!face.downed()) DetailMotion.sail(bp, art.geo().bones(), t, moving, motion == null ? 0 : motion.bend(), life.rest(), seed ^ i);
            if (art.partId().contains("ears_")) {
                // Ears flick now and then, lie back on a flinch or while resting, and perk up when celebrating.
                double flick = face.downed() ? 0 : Quirks.earFlick(seed ^ i, t) * (1 - life.rest()) + dreaming * Math.sin(2 * Math.PI * 6 * t);
                double earBack = 40 * life.hurt() + 30 * life.rest() + 25 * (1 - life.health()) - 12 * life.celebrate() + 10 * moving
                        // Ears perk while looking around, flop while shaking, and go back in a yawn.
                        - 15 * lookAround + 30 * fluff * Math.sin(2 * Math.PI * 8 * t) + 20 * yawn;
                bp.merge("ear", new Vec3(earBack, 0, 22 * flick), Vec3::add);
            }
            PartAnim.Clip brace = art.anim().clip("brace");
            if (brace != null && threat) add(bp, brace.sampleFraction(attack), 1);
            if (flare == null && brace == null && !face.downed()) {
                // Parts without clips of their own (horns, spikes, ridges, spines, crests, barbels) get small procedural
                // motion: they bristle, aim, sway and stream back in flight.
                double bristle = Math.max(threat ? Math.min(1, attack * 2) : 0, Math.max(life.windup(), 0.8 * life.hurt()));
                DetailMotion.add(bp, art.geo().bones(), new DetailMotion.Drive(t, moving, bristle,
                        life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW), life.celebrate(),
                        motion == null ? 0 : rig.flight(motion), life.rest(), seed ^ (art.partId().hashCode() * 131L) ^ i));
            }
            if (TroopParts.is(p.partId())) TroopMotion.add(bp, art, "", fight, t);
            boolean onHead = p.seg() >= HEAD_SEG;
            Nape on = nape != null && p.seg() > piece(Kind.CHEST).s1 ? nape : null; // up to there the chest covers it
            int hideFrom = on != null ? napeFrom : posedAt.get()[1], hideTo = on != null ? napeTo : posedAt.get()[2];
            Frame f = onHead ? headSurface(headFrame, head, p.seg(), p.angleDeg()) : on != null ? on.surface(along(p.seg()), p.angleDeg()) : surface(spine, p.seg(), p.angleDeg());
            if (kit != null) {
                Frame at = f;
                f = seat(2 * i, f, () -> onHead ? onSkull(out, skullFrom, skullTo, at, headFrame) : on != null ? onHide(out, hideFrom, hideTo, at) : onBack(out, at, p.partId()));
            }
            if (OrganMotion.organ(art)) continue; // grown on last, when the limbs it may be on are there
            double grow = LocomotionLook.size(p.scale()) * size(p.partId(), def.slot().is(PartSlot.DETAIL)) * (TroopParts.is(p.partId()) ? TroopMotion.swell(p.partId(), fight) : 1) * inProportion(art, onHead);
            List<Mount> held = new ArrayList<>(List.of(new Mount(Hold.SURFACE, f, 1, 1, f.o())));
            int partFrom = out.size();
            Map<String, Vec3> swell = new HashMap<>();
            if (!face.downed() && HideMotion.has(art)) HideMotion.add(swell, art, t, life.rest(), seed ^ i);
            if (!p.mirror() && def.slot().is(PartSlot.BODY) && HideMotion.has(art)) drape(out, art, spine, p, i, bp, swell, grow);
            else pose(out, art, turned(f, p.shape()), bp, 0, 0, b -> true, stretch(p.shape(), def.slot(), false).scale(grow), swell);
            if (troop.worn().containsKey(p.partId())) seated.put(p.partId(), new int[]{partFrom, out.size()});
            if (p.mirror()) {
                Frame m = onHead ? headSurface(headFrame, head, p.seg(), 360 - p.angleDeg()) : on != null ? on.surface(along(p.seg()), 360 - p.angleDeg()) : surface(spine, p.seg(), 360 - p.angleDeg());
                if (kit != null) {
                    Frame at = m;
                    m = seat(2 * i + 1, m, () -> onHead ? onSkull(out, skullFrom, skullTo, at, headFrame) : onHide(out, hideFrom, hideTo, at));
                }
                held.add(new Mount(Hold.SURFACE, m, -1, 1, m.o()));
                pose(out, art, turned(m, p.shape().mirrored()), bp, 0, 0, b -> true, stretch(p.shape(), def.slot(), false).scale(grow));
            }
            mounts.put(i, held);
            own(owners, out, i);
            drawn.add(i);
        }

        int armPairs = 0;
        // Arms with art: upper and lower arm stretch between the swung joints; the hand keeps its pixels and its
        // fingers move by the clips of its own art (ArmGrip).
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null || !def.slot().is(PartSlot.ARM)) continue;
            // A sculpted body says where its shoulders are: at_arm for the first pair of arms, at_arm1 for the next.
            GeoModel.Bone at = kit == null ? null : kit.art().geo().bone(armPairs == 0 ? "at_arm" : "at_arm" + armPairs).orElse(null);
            Frame on = at == null ? null : groupAt.get(kit.groupOf(at));
            armPairs++;
            if (leftOut(i)) { drawn.add(i); continue; }
            double right = Math.sin(Math.toRadians(p.angleDeg())) >= 0 ? 1 : -1;
            List<Mount> held = new ArrayList<>();
            for (int k = 0; k < p.instances(); k++) {
                double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg(), side = k == 0 ? right : -right;
                Mount mount;
                if (on == null) {
                    Frame f = surface(spine, rig.armSeg(p.seg()), angle);
                    mount = new Mount(Hold.SURFACE, f, side, 1, f.o());
                } else {
                    Frame rest = new Frame(kit.on(on, at, side), on.x(), on.y(), on.z());
                    mount = new Mount(Hold.SOCKET, rest, side, kit.size(), shifted(rest, p.offset(), side, kit.size()));
                }
                held.add(mount);
                arm(out, art, spine, rig, p, def, angle, k, motion, swing, on == null ? null : mount.drawn());
            }
            mounts.put(i, held);
            own(owners, out, i);
            drawn.add(i);
        }

        // Wings, fins and tail tips.
        LocomotionLook.attach(this, out, parts, spine, tailTip, motion, attack, drawn, owners, mounts);

        // Legs with art.
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def != null && def.slot().is(PartSlot.LEG) && arts.containsKey(p.partId())) drawn.add(i);
        }
        List<Integer> legOwners = legOwners(parts);
        List<WearPoints.Limb> limbs = new ArrayList<>();
        int nth = 0;
        for (CreatureRig.LegPose leg : pose.legs()) {
            int idx = leg.leg().index(), first = out.size(), owner = idx < legOwners.size() ? legOwners.get(idx) : -1;
            if (only >= 0 && (owner < 0 || leftOut(owner))) { nth++; continue; }
            leg = leg(out, parts, rig, pose, spine, leg, owner);
            limbs.add(WearPoints.limb(owner < 0 ? null : arts.get(placements.get(owner).partId()), first, out.size(), leg));
            // An apex's feet are so big that they stand in one another: each leg is a hair bigger than the last, they don't flicker through one another.
            if (apex) for (int b = first; b < out.size(); b++) out.set(b, bigger(out.get(b), nth * LEG_HAIR));
            nth++;
            own(owners, out, owner);
            if (owner < 0) continue;
            Vec3 hip = leg.hip();
            mounts.computeIfAbsent(owner, k -> new ArrayList<>()).add(new Mount(Hold.SURFACE, new Frame(hip, hRight, hy, hz), 1, 1, hip));
        }
        own(owners, out, -1);
        for (int i = 0; i < placements.size(); i++) {
            PartPlacement p = placements.get(i);
            PartArt art = arts.get(p.partId());
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (art == null || def == null || !def.slot().is(PartSlot.DETAIL) || !OrganMotion.organ(art)) continue;
            if (leftOut(i)) { drawn.add(i); continue; }
            if (rest == null && grownOn != null) rest = grownOn.rest();
            if (rest == null) rest = new OrganSeat.Rest(List.copyOf(out.subList(0, owners.size())), List.copyOf(owners), List.copyOf(pose.spine()));
            int partFrom = out.size();
            Map<String, Vec3> bp = new HashMap<>(), swell = new HashMap<>();
            if (!face.downed()) OrganMotion.add(bp, swell, art, t, life.windup(), threat ? attack : 0, life.rest(), seed ^ i);
            double grow = LocomotionLook.size(p.scale()) * size(p.partId(), false) * inProportion(art, p.seg() >= HEAD_SEG); // a higher tier has more to it, and is no bigger
            List<Mount> held = new ArrayList<>();
            List<OrientedBox> on = grownOn != null ? grownOn.boxes() : out;
            List<Integer> whose = grownOn != null ? grownOn.owners() : owners;
            for (int k = 0; k < p.instances(); k++) {
                OrganSeat.Hold hold = organs.get(2 * i + k);
                if (hold == null) {
                    hold = organ(on.subList(0, whose.size()), whose, parts, spine, p, k == 0 ? p.angleDeg() : 360 - p.angleDeg(), headFrame, head, skullFrom, skullTo);
                    if (hold == null) continue;
                    organs.put(2 * i + k, hold);
                }
                Frame f = OrganSeat.now(hold, on, whose);
                if (f == null) continue;
                held.add(new Mount(Hold.ANYWHERE, f, k == 0 ? 1 : -1, 1, f.o()));
                double fit = Math.max(0.65, Math.min(1, 1.1 * Math.min(hold.across(), hold.along()) / (width(art) * grow))); // no wider than the limb or the tail it is on
                pose(out, art, turned(f, k == 0 ? p.shape() : p.shape().mirrored()), bp, 0, 0, b -> true, stretch(p.shape(), def.slot(), false).scale(grow * fit), swell);
            }
            if (troop.worn().containsKey(p.partId())) seated.put(p.partId(), new int[]{partFrom, out.size()});
            mounts.put(i, held);
            own(owners, out, i);
            drawn.add(i);
        }
        settle(out, owners, seated, parts, headFrame);
        if (dressed != null) {
            clothe(out);
            own(owners, out, -1);
        }
        return new Mesh(out, headFrame, hw, hh, hl, drawn, owners, headFrom, headTo, mounts, posedAt.get()[0], rest, nape == null ? null : throat(out, nape, napeFrom, napeTo),
                WearPoints.of(out, headFrame, headFrom, headTo, chestAt, hipsAt, limbs));
    }

    /** Which part each leg of the rig is, in the order the rig counts them. */
    private List<Integer> legOwners(PartLookup parts) {
        List<Integer> owners = new ArrayList<>();
        for (int i = 0; i < genome.parts().size(); i++) {
            PartPlacement p = genome.parts().get(i);
            if (parts.get(p.partId()).filter(d -> d.slot().is(PartSlot.LEG)).isPresent()) for (int k = 0; k < p.instances(); k++) owners.add(i);
        }
        return owners;
    }

    /** Draws a leg, the genome's part {@code owner}, and says how it stands as drawn. */
    private CreatureRig.LegPose leg(List<OrientedBox> out, PartLookup parts, CreatureRig rig, CreatureRig.Pose pose, BodyMesher.Spine spine, CreatureRig.LegPose leg, int owner) {
        PartPlacement p = owner < 0 ? null : genome.parts().get(owner);
        PartArt art = p == null ? null : arts.get(p.partId());
        int[] at = art == null ? null : sheetOrWarn(this, p.partId());
        if (at == null) BodyMesher.plainLeg(out, leg, spine);
        else if (apex) LocomotionLook.leg(out, art, at, leg, spine, p.scale(), p.shape().width());
        else {
            LegSeat seat = seat(art, pose.legs(), leg, spine, rig, p.scale(), p.shape().width());
            leg = seat.pose();
            LocomotionLook.leg(out, art, at, leg, spine, seat.size(), p.shape().width(), seat.stout(), rig.footSize(leg.leg().index()), rig.footFold(), rig.toward(spine.tangentAt(leg.leg().seg()).flatDir()));
        }
        return leg;
    }

    /** The boxes of each leg's shin and of its foot in a pose, in the order of the pose's legs: for checking that they keep clear of one another. Empty for a leg with no art. */
    public List<LegBoxes> legBoxes(PartLookup parts, CreatureRig rig, CreatureRig.Pose pose) {
        BodyMesher.Spine spine = new BodyMesher.Spine(pose.spine());
        List<Integer> owners = legOwners(parts);
        List<LegBoxes> all = new ArrayList<>();
        for (CreatureRig.LegPose leg : pose.legs()) {
            int owner = leg.leg().index() < owners.size() ? owners.get(leg.leg().index()) : -1;
            PartArt art = owner < 0 ? null : arts.get(genome.parts().get(owner).partId());
            List<OrientedBox> out = new ArrayList<>();
            CreatureRig.LegPose drawn = leg(out, parts, rig, pose, spine, leg, owner);
            if (art == null) {
                all.add(new LegBoxes(drawn, List.of(), List.of()));
                continue;
            }
            int foot = art.geo().bones().stream().filter(FootMotion::onFoot).mapToInt(b -> b.cubes().size()).sum(), thigh = art.geo().bone("ik_upper").map(b -> b.cubes().size()).orElse(0);
            int shin = art.geo().bone("ik_lower").map(b -> b.cubes().size()).orElse(0);
            all.add(new LegBoxes(drawn, out.subList(thigh, thigh + shin), out.subList(out.size() - foot, out.size())));
        }
        return all;
    }

    /** Finds where this body's feet stand to keep clear of one another, and tells the rig. An apex's are part of its sculpture. */
    public void stand(PartLookup parts, CreatureRig rig) {
        rig.stand(null);
        feet = null;
        if (apex || rig.plan().legs().size() < 2) return;
        double step = rig.plan().stepLength() * RigAnimator.MAX_STRIDE;
        FootLanes.Stance found = new FootLanes.Stance(FootLanes.find(drawnFeet(parts, rig), step), 0);
        if (FootLanes.passes(found.feet())) { // with its toes together a foot takes less room, and the legs go the straighter down
            rig.stand(new FootLanes.Stance(null, TOES_IN));
            found = new FootLanes.Stance(FootLanes.find(drawnFeet(parts, rig), step), TOES_IN);
        }
        feet = found;
        rig.stand(found);
    }

    /** Where a body's feet are drawn at rest, and how big. */
    private List<FootLanes.Foot> drawnFeet(PartLookup parts, CreatureRig rig) {
        List<FootLanes.Foot> feet = new ArrayList<>();
        for (LegBoxes l : legBoxes(parts, rig, rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT))) {
            if (l.foot().isEmpty()) continue;
            int side = l.leg().leg().side();
            Vec3 at = l.leg().foot();
            double in = 0, out = 0, front = 0, back = 0, shin = 0;
            for (List<OrientedBox> boxes : List.of(l.foot(), l.shin())) for (OrientedBox b : boxes) {
                double x = Math.abs(b.ax().x()) * b.hx() + Math.abs(b.ay().x()) * b.hy() + Math.abs(b.az().x()) * b.hz(), z = Math.abs(b.ax().z()) * b.hx() + Math.abs(b.ay().z()) * b.hy() + Math.abs(b.az().z()) * b.hz();
                double dx = (b.center().x() - at.x()) * (side < 0 ? -1 : 1), dz = b.center().z() - at.z();
                if (boxes == l.shin()) { // it leans in and out, forward and back
                    shin = Math.max(shin, x);
                    continue;
                }
                in = Math.max(in, x - dx);
                out = Math.max(out, x + dx);
                front = Math.max(front, z + dz);
                back = Math.max(back, z - dz);
            }
            feet.add(new FootLanes.Foot(l.leg().leg().index(), side, Math.abs(at.x()), l.leg().hip().z(), in, out, front, back, shin, l.leg().leg().reach(), Math.abs(l.leg().hip().x())));
        }
        return feet;
    }

    public record LegBoxes(CreatureRig.LegPose leg, List<OrientedBox> shin, List<OrientedBox> foot) {}

    /** A head piece, upright on the skull, and its mirror image on the other side ({@link HeadPieces}). */
    private List<Mount> headPiece(List<OrientedBox> out, PartArt art, PartPlacement p, BodyMesher.Spine spine, Frame headFrame, Piece head, int from, int to, int key, double t, double threat, double moving, double rest, double fly, double cheer) {
        Map<String, Vec3> bp = new HashMap<>();
        HeadPieces.move(bp, p.partId(), t, threat, moving, rest, fly, cheer, seed ^ key);
        OrientedBox skull = HeadPieces.skull(out, from, to);
        double fit = HeadPieces.fit(skull == null ? 0 : skull.hx()), wild = inProportion(art, true);
        double grow = LocomotionLook.size(p.scale()) * PartTiers.lookScale(p.partId(), false) * (wild == 1 ? fit : Math.min(fit, wild));
        List<Mount> held = new ArrayList<>();
        for (int k = 0; k < (p.mirror() ? 2 : 1); k++) {
            double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg(), side = Math.sin(Math.toRadians(angle)) < -1e-6 ? -1 : 1;
            boolean onHead = p.seg() >= HEAD_SEG;
            Frame at = onHead ? headSurface(headFrame, head, p.seg(), angle) : surface(spine, p.seg(), angle);
            Frame on = kit == null && !onHead ? at : seat(key + k, at, () -> {
                if (!onHead) return onHide(out, posedAt.get()[1], posedAt.get()[2], at);
                List<OrientedBox> bone = HeadPieces.seats(out, from, to);
                Frame hit = onHide(bone, 0, bone.size(), at);
                return hit != at ? hit : onFace(bone, 0, bone.size(), at.o(), headFrame);
            });
            Frame f = HeadPieces.stand(new Frame(on.o(), at.x(), at.y(), at.z()), p.partId(), side);
            held.add(new Mount(Hold.SURFACE, f, 1, 1, f.o()));
            pose(out, art, turned(f, k == 0 ? HeadPieces.shape(p) : HeadPieces.shape(p).mirrored()), bp, 0, 0, b -> true, stretch(p.shape(), PartSlot.DETAIL, false).scale(grow));
        }
        return held;
    }

    /**
     * The warden's chest. Put under the front of the body it is on the breast, looking ahead, and the ribs down each flank are lit as well;
     * anywhere else the open ribs and the heart lie on the hide there, on both sides if it is worn as a pair.
     */
    private List<Mount> wardenChest(List<OrientedBox> out, PartArt art, PartPlacement p, BodyMesher.Spine spine, Frame headFrame, Piece head, int from, int to, int key, double beat) {
        double grow = LocomotionLook.size(p.scale()) * clamp(across("chest") / (15 * PX), 0.75, 1.5);
        Vec3 size = stretch(p.shape(), PartSlot.DETAIL, false).scale(grow);
        boolean onHead = p.seg() >= HEAD_SEG, breast = !onHead && p.seg() > 0.7 && Math.cos(Math.toRadians(p.angleDeg())) < -0.8;
        List<Mount> held = new ArrayList<>();
        for (int k = 0; k < (p.mirror() && !breast ? 2 : 1); k++) {
            double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg();
            Frame skin = onHead ? headSurface(headFrame, head, p.seg(), angle) : surface(spine, breast ? 0.8 : p.seg(), breast ? 180 : angle), at;
            if (breast) {
                Vec3 up = skin.y().scale(-1);
                at = new Frame(skin.o().add(up.scale(2 * PX * grow)), up.cross(skin.z()).normalize(), skin.z(), up.scale(-1));
            } else at = skin;
            Frame on = kit == null ? at : seat(key + k, at, () -> onHide(out, posedAt.get()[1], onHead ? posedAt.get()[2] : to, at));
            Vec3 n = at.y(), up = Vec3.UP.sub(n.scale(Vec3.UP.dot(n)));
            up = up.length() < 0.5 ? skin.z().sub(n.scale(skin.z().dot(n))).normalize() : up.normalize();
            Frame f = turned(new Frame(on.o().add(n.scale((breast ? 1.4 : 0.7) * PX * grow)), up.cross(n).normalize(), up, n), k == 0 ? p.shape() : p.shape().mirrored());
            pose(out, art, f, Map.of(), 0, 0, b -> b.name().equals("front"), size);
            pose(out, art, f, Map.of(), 0, 0, b -> b.name().equals("heart"), size.scale(beat));
            held.add(new Mount(Hold.SURFACE, f, 1, 1, f.o()));
        }
        if (breast) for (int side = 1; side >= -1; side -= 2) {
            Frame flank = surface(spine, 0.46, side > 0 ? 90 : 270);
            Frame by = kit == null ? flank : seat(-1 - 2 * key - (side > 0 ? 0 : 1), flank, () -> onHide(out, from, to, flank));
            pose(out, art, new Frame(by.o(), by.y(), Vec3.UP.sub(by.z().scale(Vec3.UP.dot(by.z()))).normalize(), by.z()), Map.of(), 0, 0, b -> b.name().equals("flank"), size);
        }
        return held;
    }

    /** A leg as it is drawn on this body, the size of its art, and how much thicker than that its bones are so that they look able to carry the body. */
    private record LegSeat(CreatureRig.LegPose pose, double size, double stout) {}

    /** How far a drawn knee stands out of the line from hip to foot, of how far the walk bends it: any more and front and hind thighs fold into one another. */
    private static final double KNEE_OUT = 0.5;
    /** How far toes that stand apart are held together where feet have to pass one another. */
    private static final double TOES_IN = 0.7;
    /** How far a drawn knee goes sideways to stand right over its foot, of the way there. */
    private static final double KNEE_OVER = 1;
    /** The most of the room to the next leg on its side that a thigh takes up, and the most of the body's width. */
    private static final double THIGH_ROOM = 0.68, THIGH_ACROSS = 0.42;
    /** How much of a thigh's width stands out of the flank it grows from. */
    private static final double THIGH_OUT = 0.3;
    /** How far a thigh's top is taken up into the body, of the body's radius there. */
    private static final double THIGH_UP = 0.35;

    /**
     * A leg made to fit the body it is on. The walk works on a tube of a body, and leg art comes in one size; here the thigh is
     * no bigger than the body has room for, and it starts up inside the drawn flank with only its outer side standing out of it.
     */
    private LegSeat seat(PartArt art, List<CreatureRig.LegPose> legs, CreatureRig.LegPose leg, BodyMesher.Spine spine, CreatureRig rig, double k, double thick) {
        double seg = leg.leg().seg(), r = rig.radiusAt(seg), wide = across(seg > 0.5 ? "chest" : "hips"), w = 0, d = 0, room = 9;
        List<GeoModel.Cube> meat = new ArrayList<>();
        for (String b : List.of("ik_upper", "ik_haunch")) art.geo().bone(b).ifPresent(x -> meat.addAll(x.cubes()));
        for (GeoModel.Cube c : meat) {
            if (Math.min(c.size().x(), c.size().z()) <= 0) continue; // feathers
            w = Math.max(w, c.size().x() * PX);
            d = Math.max(d, c.size().z() * PX);
        }
        for (CreatureRig.LegPose other : legs) if (other.leg().side() == leg.leg().side() && Math.abs(other.leg().seg() - seg) > 0.01)
            room = Math.min(room, Math.abs(other.leg().seg() - seg) * genome.spineLength());
        double size = thigh(w, d, room, wide, k, thick);
        double stout = stout(art, thigh(w, d, room, wide, 1, 1), wide, room); // for a leg nobody has sized: what a player sets comes on top
        Vec3 outward = Vec3.UP.cross(rig.toward(spine.tangentAt(seg).flatDir())).normalize().scale(leg.leg().side() >= 0 ? 1 : -1);
        double in = clamp(wide / 2 - (0.5 - THIGH_OUT) * w * size * thick - r * 0.8, -0.6 * r, 0.3 * r);
        Vec3 by = outward.scale(in), hip = leg.hip().add(by).add(new Vec3(0, THIGH_UP * r, 0)), foot = leg.foot().add(by);
        Vec3 line = foot.sub(leg.hip().add(by)), knee = leg.knee().add(by);
        double l2 = line.dot(line);
        if (l2 > 1e-9) {
            Vec3 on = leg.hip().add(by).add(line.scale(clamp(knee.sub(leg.hip().add(by)).dot(line) / l2, 0, 1)));
            knee = on.add(knee.sub(on).scale(KNEE_OUT));
            knee = knee.add(outward.scale(KNEE_OVER * foot.sub(knee).dot(outward))); // over the foot, so that shins keep to their feet's lanes
        }
        return new LegSeat(new CreatureRig.LegPose(leg.leg(), leg.shoulder(), hip, knee, foot, leg.planted(), leg.trail(), leg.tread()), size, stout);
    }

    /** How big a leg {@code k} times its size and {@code thick} times as thick is drawn, for its thigh to fit the body. */
    private static double thigh(double w, double d, double room, double wide, double k, double thick) {
        double size = Math.max(0.6, k);
        return w > 0 && d > 0 ? Math.min(size, Math.max(0.5 * size, Math.min(THIGH_ROOM * room / (d * thick), THIGH_ACROSS * wide / (w * thick)))) : size;
    }

    /**
     * How thick a shin has to be to look able to carry the body, of the body's width: so much, and more the stockier its art is
     * for its length. A strider's comes to about a fifth, a pillar's to nearly a third.
     */
    private static final double SHIN = 0.17, SHIN_BUILD = 0.3, SHIN_MOST = 0.32;
    /** The most a leg's bones are thickened, less the slenderer its shin is made (a strider's stay slim), and the most of the room to the next leg that a shin may take. */
    private static final double STOUT_MOST = 1.8, STOUT_BUILD = 1.9, SHIN_ROOM = 0.5;

    /** How much thicker than its art a leg's bones are drawn on this body, when its art is {@code size} times as big as it was made: 1 or more. */
    private static double stout(PartArt art, double size, double wide, double room) {
        List<GeoModel.Cube> shin = art.geo().bone("ik_lower").map(GeoModel.Bone::cubes).orElse(List.of());
        if (shin.isEmpty()) return 1;
        Vec3 c = shin.get(0).size();
        double across = Math.sqrt(c.x() * c.z());
        if (across <= 0) return 1;
        double build = across / Math.max(1, c.y()), most = Math.min(SHIN_MOST, SHIN + SHIN_BUILD * build) * wide;
        return clamp(Math.min(most, SHIN_ROOM * room) / (across * PX * size), 1, Math.min(STOUT_MOST, 1 + STOUT_BUILD * build));
    }

    /** How a part of a troop's line was settled on this body: moved by so much along its root's own axes, and drawn so much smaller about its root. */
    private record Settled(Vec3 by, double size) {}

    /** Found the first time a pose needs it. Poses are built on several threads at once ({@code BodyQueue}). */
    private final Map<String, Settled> settled = new java.util.concurrent.ConcurrentHashMap<>();
    /** The sizes a part is tried at until it hides no eye, and the views an eye must be seen from: degrees round from ahead, and how far above level. */
    private static final double[] SIZES = {1, 0.9, 0.8, 0.7, 0.6, 0.5, 0.4}, ROUND = {0, 45, -45, 90, -90}, ABOVE = {0, 0.25};

    /**
     * Seats the parts of a troop's line on this body, so that they look grown and not stuck on: a part whose root hangs clear of the
     * body is moved until the middle of its root is in the skin, and a part that hides an eye from ahead, from the side or from
     * between the two is drawn smaller about its root until the eye shows. Worked out once, on the first pose, and kept, so that
     * a part does not creep as the body moves.
     */
    private void settle(List<OrientedBox> out, List<Integer> owners, Map<String, int[]> seated, PartLookup parts, Frame head) {
        if (seated.isEmpty()) return;
        boolean[] part = new boolean[out.size()], eye = new boolean[out.size()];
        for (int[] r : seated.values()) for (int k = r[0]; k < r[1]; k++) part[k] = true;
        Vec3 mid = Vec3.ZERO;
        int bodies = 0;
        for (int k = 0; k < out.size(); k++) {
            int o = k < owners.size() ? owners.get(k) : -1;
            eye[k] = o >= 0 && o < genome.parts().size() && parts.get(genome.parts().get(o).partId()).filter(d -> d.slot().is(PartSlot.EYES)).isPresent();
            if (!part[k] && !eye[k]) { mid = mid.add(out.get(k).center()); bodies++; }
        }
        if (bodies == 0) return;
        Vec3 ahead = head.z().scale(head.o().sub(mid.scale(1.0 / bodies)).dot(head.z()) < 0 ? -1 : 1);
        for (Map.Entry<String, int[]> e : seated.entrySet()) {
            int from = e.getValue()[0], to = e.getValue()[1];
            if (to <= from) continue;
            OrientedBox root = out.get(from);
            Settled how = settled.get(e.getKey());
            if (how == null) {
                // The middle of the root goes to the nearest point of the body. If the part then hides an eye, it is tried a little
                // further forward, higher and further back on the body, and only then smaller: the first that hides none is taken.
                Vec3 c = root.center(), move = Vec3.ZERO;
                double size = SIZES[SIZES.length - 1];
                int fewest = Integer.MAX_VALUE;
                Vec3[] ways = TroopParts.onJaw(e.getKey()) ? new Vec3[]{Vec3.ZERO} : new Vec3[]{Vec3.ZERO, ahead, Vec3.UP, ahead.scale(-1)};
                search:
                for (double k : SIZES) for (int step = 0; step <= 3; step++) for (Vec3 way : ways) {
                    if (step == 0 != (way == Vec3.ZERO)) continue;
                    Vec3 want = c.add(way.scale(step * 2 * PX)), near = null;
                    double least = Double.MAX_VALUE;
                    for (int j = 0; j < out.size(); j++) {
                        if (part[j] || eye[j]) continue;
                        Vec3 q = nearest(want, out.get(j));
                        double d = q.sub(want).length();
                        if (d < least) { least = d; near = q; }
                    }
                    Vec3 tryMove = near == null ? Vec3.ZERO : near.sub(c);
                    if (step == 0 && least < 1e-9) tryMove = Vec3.ZERO;
                    Vec3 at = c.add(tryMove);
                    int hidden = 0;
                    for (int j = 0; j < out.size(); j++) {
                        if (!eye[j]) continue;
                        Vec3 from0 = out.get(j).center();
                        double side = from0.sub(head.o()).dot(head.x());
                        for (double round : ROUND) for (double above : ABOVE) {
                            Vec3 v = ahead.scale(Math.cos(Math.toRadians(round))).add(head.x().scale(Math.sin(Math.toRadians(round)))).add(Vec3.UP.scale(above)).normalize();
                            if (Math.abs(v.dot(head.x())) > 0.3 && side * v.dot(head.x()) < 0) continue; // an eye on the far side
                            for (int b = from; b < to; b++) if (crosses(from0, v, grown(out.get(b), at, tryMove, k))) { hidden++; break; }
                        }
                    }
                    if (hidden < fewest) { fewest = hidden; size = k; move = tryMove; }
                    if (hidden == 0) break search;
                }
                how = new Settled(new Vec3(move.dot(root.ax()), move.dot(root.ay()), move.dot(root.az())), size);
                Settled first = settled.putIfAbsent(e.getKey(), how); // another thread may have found one for its own pose meanwhile: all go by the first
                if (first != null) how = first;
            }
            Vec3 move = root.ax().scale(how.by.x()).add(root.ay().scale(how.by.y())).add(root.az().scale(how.by.z())), at = root.center().add(move);
            if (how.size == 1 && move.length() < 1e-9) continue;
            for (int b = from; b < to; b++) out.set(b, grown(out.get(b), at, move, how.size));
        }
    }

    /** A box moved by {@code move} and then drawn {@code k} times its size about {@code at}. */
    private static OrientedBox grown(OrientedBox b, Vec3 at, Vec3 move, double k) {
        Vec3 c = at.add(b.center().add(move).sub(at).scale(k));
        return new OrientedBox(c, b.ax(), b.ay(), b.az(), b.hx() * k, b.hy() * k, b.hz() * k, b.paint(), b.skin());
    }

    /** The point of a box nearest {@code p}: {@code p} itself inside it. */
    private static Vec3 nearest(Vec3 p, OrientedBox b) {
        Vec3 d = p.sub(b.center());
        return b.center().add(b.ax().scale(clamp(d.dot(b.ax()), -b.hx(), b.hx()))).add(b.ay().scale(clamp(d.dot(b.ay()), -b.hy(), b.hy()))).add(b.az().scale(clamp(d.dot(b.az()), -b.hz(), b.hz())));
    }

    /** Whether a ray from {@code o} along {@code dir} passes through a box. */
    private static boolean crosses(Vec3 o, Vec3 dir, OrientedBox b) {
        double t0 = 0, t1 = 64;
        Vec3 d = o.sub(b.center());
        Vec3[] ax = {b.ax(), b.ay(), b.az()};
        double[] h = {b.hx(), b.hy(), b.hz()};
        for (int i = 0; i < 3; i++) {
            double e = d.dot(ax[i]), f = dir.dot(ax[i]);
            if (Math.abs(f) < 1e-9) {
                if (Math.abs(e) > h[i]) return false;
                continue;
            }
            double a = (-h[i] - e) / f, c = (h[i] - e) / f;
            t0 = Math.max(t0, Math.min(a, c));
            t1 = Math.min(t1, Math.max(a, c));
            if (t0 > t1) return false;
        }
        return true;
    }

    /** How much wider than the body behind it a troop's shield is, and the least and the most any part of its line is scaled to fit. */
    private static final double SHIELD_WIDE = 1.2, FIT_LEAST = 0.4, FIT_MOST = 2;
    /** The hips a club is drawn for at its own size, in blocks across. */
    private static final double HIPS = 1;
    /** The width of the chest a mantle was drawn for, in blocks. */
    private static final double CHEST = 17 * PX;

    /** Sizes the parts of a troop's line to the body that wears them ({@link TroopBody.Fit}), whatever size their tier is on a creature. */
    private void fitWorn(double shoulder) {
        if (troop.worn().isEmpty()) return;
        double chest = across("chest"), hips = across("hips"), grown = 1 / Math.max(1, troop.size());
        joined.forEach((id, art) -> {
            double by = grown * TroopParts.trim(id);
            if (by < 1) shrunk.add(new Shrunk(joint(id), by, behind(art)));
        });
        troop.worn().forEach((id, to) -> {
            PartArt art = arts.get(id);
            if (art == null) return;
            double fit = (to == TroopBody.Fit.SHIELD ? 1 : grown) * TroopParts.trim(id) * switch (to) {
                case SHIELD -> SHIELD_WIDE * Math.max(chest, hips) / width(art);
                case HIPS, TAIL -> hips / HIPS;
                case CHEST -> chest / CHEST;
                case HEAD, NOSE -> kit == null ? 1 : id.startsWith(TroopParts.KIN) ? TroopParts.crown(id) ? clamp(across("head") / (14.5 * PX), 0.4, 1.7) : clamp(0.8 * across("head") / (12 * PX), 0.45, 1) : kit.headSize();
            };
            // A squat body would vanish under what a tall one carries well: its club is a little smaller, and the horns on its shoulders shorter.
            double most = TroopParts.rise(id) * shoulder / (fit * reach(art, true));
            if (to == TroopBody.Fit.TAIL) fit *= clamp(most, 0.85, 1);
            if (to == TroopBody.Fit.CHEST && most < 1) for (GeoModel.Bone b : art.geo().bones())
                if (TroopParts.hornRoot(b.name())) shrunk.add(new Shrunk(b.name().substring(0, b.name().length() - 1), Math.max(most, 0.4), b.pivot()));
            fit = Math.max(fit, grown * TroopParts.least(id) * chest / CHEST);
            fits.put(id, clamp(fit, FIT_LEAST, FIT_MOST));
        });
    }

    /** How far a shield is tipped forward over the head at most, radians. */
    private static final double SHIELD_TIPS = 0.7;

    /**
     * A shield stands behind the head, or on the shoulders of a body whose head sits right on them, so that the face is inside it from
     * the front: as wide as the body and wider and higher than the head by its tier ({@link TroopParts#frame}), and from the chin up.
     */
    private void collar(List<OrientedBox> out, PartArt art, Vec3 right, Vec3 ahead, int headFrom, int headTo, Map<String, Vec3> bones, double tip) {
        double[] frame = TroopParts.frame(art.partId());
        double[] x = span(out, headFrom, headTo, right), y = span(out, headFrom, headTo, Vec3.UP), z = span(out, headFrom, headTo, ahead);
        List<OrientedBox> own = new ArrayList<>();
        pose(own, art, new Frame(Vec3.ZERO, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1)), Map.of(), 0, 0, b -> true, ONE);
        double[] up = span(own, 0, own.size(), Vec3.UP);
        double body = Math.max(across("chest"), across("hips")), head = x[1] - x[0], wide = Math.max(frame[0] * head, clamp(1.75 * head, body, SHIELD_WIDE * body)) / width(art);
        double tall = clamp(frame[1] * (y[1] - y[0]) / (up[1] - up[0]), wide, 1.5 * wide);
        Vec3 at = right.scale((x[0] + x[1]) / 2).add(Vec3.UP.scale(y[0] - up[0] * tall)).add(ahead.scale(z[0] + 0.2 * (z[1] - z[0])));
        pose(out, art, new Frame(at, right, BodyMesher.rotate(Vec3.UP, right, tip), BodyMesher.rotate(ahead, right, tip)), bones, 0, 0, b -> true, new Vec3(wide, tall, wide));
    }

    /** How low a fighting tail is tipped at most, and how high it is held, radians. */
    private static final double TAIL_LOW = -0.1;
    private static final double TAIL_UPRIGHT = 1.25;

    /** About how far a mouth sticks out of the head, pixels. */
    private static final double MOUTH_AHEAD = 4;

    /** From where to where some boxes reach along a direction. */
    private static double[] span(List<OrientedBox> boxes, int from, int to, Vec3 along) {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            OrientedBox b = boxes.get(i);
            double at = b.center().dot(along), r = Math.abs(b.ax().dot(along)) * b.hx() + Math.abs(b.ay().dot(along)) * b.hy() + Math.abs(b.az().dot(along)) * b.hz();
            lo = Math.min(lo, at - r);
            hi = Math.max(hi, at + r);
        }
        return new double[]{lo, hi};
    }

    /** How deep a troop's part is set into the hide it lies on, in blocks. */
    private double seated(String partId) {
        TroopBody.Fit fit = troop.worn().get(partId);
        return fit == TroopBody.Fit.CHEST ? 0.2 * across("chest") : fit == TroopBody.Fit.HIPS ? 0.06 * across("hips") : 0;
    }

    /** How big a part is drawn beside its art: fitted to a troop that wears it for its line, and else by its tier. */
    double size(String partId, boolean detail) {
        Double fit = fits.get(partId);
        return fit != null ? fit : detail ? PartTiers.lookScale(partId, false) : 1;
    }

    /** How much slower than in a threat a part flares when nobody is there. */
    private static final double EASY = 2.5;

    /** The most of its head, seen from the side, that a wild creature's horns, jowls or other head piece may be, and of its chest what stands on its back. */
    private static final double HEAD_SHARE = 0.5, BACK_SHARE = 0.6;

    /**
     * How big an extra is on a wild creature beside its own size: its parts are drawn for a body of middle size, so they grow and
     * shrink with the body and the head they are on, and are never so big that they hide them. A player sizes their own.
     */
    private double inProportion(PartArt art, boolean onHead) {
        if (!dev.primordia.core.wild.WildDesigns.WILD.equals(genome.author()) || TroopParts.is(art.partId())) return 1;
        return proportions.computeIfAbsent(art.partId() + onHead, k -> {
            double by = kit == null ? 1 : onHead ? kit.headSize() : kit.scale("chest", 1).x(), body = 0;
            if (kit == null) {
                Piece piece = piece(onHead ? Kind.HEAD : Kind.CHEST);
                body = (double) piece.h() * piece.d();
            } else for (GeoModel.Bone b : kit.art().geo().bones()) if (kit.has(b.name()) && kit.groupOf(b).equals(onHead ? "head" : "chest"))
                for (GeoModel.Cube c : b.cubes()) body = Math.max(body, side(c, by));
            double[] part = new double[3];
            for (GeoModel.Bone b : art.geo().bones()) for (GeoModel.Cube c : b.cubes()) if (Math.min(c.size().x(), Math.min(c.size().y(), c.size().z())) > 0)
                for (int i = 0; i < 3; i++) part[i] += i == 0 ? c.size().y() * c.size().z() : i == 1 ? c.size().x() * c.size().z() : c.size().x() * c.size().y();
            double most = Math.max(part[0], Math.max(part[1], part[2]));
            return most <= 0 || body <= 0 ? by : Math.min(by, Math.sqrt((onHead ? HEAD_SHARE : BACK_SHARE) * body / most) / Math.pow(PartTiers.lookScale(art.partId(), false), 1.25)); // a better tier is drawn bigger, and spreads wider still
        });
    }

    private final Map<String, Double> proportions = new java.util.concurrent.ConcurrentHashMap<>();

    /** The side of a box as seen from the creature's side, in square pixels. */
    private static double side(GeoModel.Cube c, double by) {
        return c.size().y() * c.size().z() * by * by;
    }

    /** How wide a piece of the drawn body is, in blocks, however it is posed. */
    private double across(String group) {
        if (kit == null) return piece(group.equals("chest") ? Kind.CHEST : Kind.HIPS).w() * PX;
        double w = 0;
        for (GeoModel.Bone b : kit.art().geo().bones()) if (kit.has(b.name()) && kit.groupOf(b).equals(group)) for (GeoModel.Cube c : b.cubes())
            w = Math.max(w, Math.max(-c.origin().x(), c.origin().x() + c.size().x()));
        return 2 * w * kit.scale(group, 1).x() * PX;
    }

    /** Half the width, and the length between the first and the last row, of the back a hide is drawn for, in model pixels. */
    private static final double HIDE_HALF = 6, HIDE_LONG = 13;
    /** The stretch of the spine a hide may lie on, from the root of the tail to the shoulders: the neck bends on its own, so it stays bare. */
    private static final double HIDE_FROM = 0.08, HIDE_TO = 0.76;
    /** How the rows of a hide sit, by its part's place in the list: how far up and half the width of the body for each. Under -1 less that place, how long the trunk is. In blocks. */
    private final Map<Integer, double[]> draped = new java.util.concurrent.ConcurrentHashMap<>();

    /** How long the body is along its spine, in blocks. A neck of its own runs on further, so there it goes by the body up to the shoulders. */
    private double bodyLength(BodyMesher.Spine spine) {
        return Neck.of(genome) == null ? spine.pointAt(0).distanceTo(spine.pointAt(1)) : spine.pointAt(0).distanceTo(spine.pointAt(CreatureRig.NECK_FROM)) / CreatureRig.NECK_FROM;
    }

    /**
     * A hide or a shell lies over the body it is on: each of its rows (row0, row1 ... from the head back, with its pivot where it meets the back) sits on
     * the back at its own place along the spine, is as wide as the body there, and goes with the back as it bends. Measured once, on the body at rest.
     */
    private void drape(List<OrientedBox> out, PartArt art, BodyMesher.Spine spine, PartPlacement p, int i, Map<String, Vec3> pose, Map<String, Vec3> swell, double grow) {
        double trunk = draped.computeIfAbsent(-1 - i, k -> new double[]{trunk(out)})[0], full = Math.max(1e-3, bodyLength(spine));
        double along = Math.max(0.6, Math.min(1.6, 0.8 * trunk / (HIDE_LONG * PX)));
        Vec3 shape = stretch(p.shape(), PartSlot.BODY, false);
        List<GeoModel.Bone> rows = art.geo().bones().stream().filter(HideMotion::row).toList();
        double front = 1e9, back = -1e9;
        for (GeoModel.Bone b : art.geo().bones()) for (GeoModel.Cube q : b.cubes()) {
            front = Math.min(front, q.origin().z());
            back = Math.max(back, q.origin().z() + q.size().z());
        }
        double px = PX * along * grow * shape.z() / full, less = Math.min(1, (HIDE_TO - HIDE_FROM) / Math.max(1e-6, (back - front) * px)); // a hide longer than the trunk is drawn in to fit
        double mid = clamp(p.seg(), HIDE_FROM + back * px * less, HIDE_TO + front * px * less), length = along * less;
        List<Frame> on = new ArrayList<>();
        for (GeoModel.Bone row : rows) on.add(surface(spine, mid - row.pivot().z() * px * less, p.angleDeg()));
        double[] fit = draped.computeIfAbsent(i, k -> { // up and half the width for each row, each between those beside it, so that the rows run on without a step
            int n = rows.size();
            double[] raw = new double[2 * n], even = new double[2 * n];
            for (int r = 0; r < n; r++) {
                Frame top = onHide(out, trunkFrom(), trunkTo(), on.get(r), 0.25 * across("chest"), 2 * PX);
                raw[2 * r] = top.o().sub(on.get(r).o()).dot(on.get(r).y());
                raw[2 * r + 1] = halfAt(out, top);
            }
            for (int r = 0; r < n; r++) for (int q = 0; q < 2; q++) {
                double near = (raw[2 * Math.max(0, r - 1) + q] + raw[2 * Math.min(n - 1, r + 1) + q]) / 2;
                even[2 * r + q] = Math.max(raw[2 * r + q] - (q == 0 ? PX : 0.12 * raw[2 * r + q]), 0.5 * (raw[2 * r + q] + near));
            }
            return even;
        });
        for (int r = 0; r < rows.size(); r++) {
            GeoModel.Bone row = rows.get(r);
            Frame f = on.get(r);
            double wide = Math.max(0.5, Math.min(2.2, fit[2 * r + 1] / (HIDE_HALF * PX)));
            Vec3 st = new Vec3(wide * shape.x() * grow, Math.max(0.8, Math.min(1.25, Math.sqrt(wide))) * HIDE_THICK * shape.y() * grow, length * shape.z() * grow);
            Frame at = turned(new Frame(f.o().add(f.y().scale(fit[2 * r])), f.x(), f.y(), f.z()), p.shape());
            Vec3 pivot = row.pivot(); // the row's own foot comes to the frame, not the model's middle
            at = new Frame(at.at(-pivot.x() * st.x(), -pivot.y() * st.y(), -pivot.z() * st.z()), at.x(), at.y(), at.z());
            pose(out, art, at, pose, 0, 0, b -> art.geo().under(b, row.name()), st, swell);
        }
    }

    /** How high a hide of rows stands beside its art: close to the back, as skin is, and not on it like a saddle. */
    private static final double HIDE_THICK = 0.7;

    private int trunkFrom() { return kit == null ? 0 : posedAt.get()[1]; }

    private int trunkTo() { return kit == null ? posedAt.get()[0] : posedAt.get()[2]; }

    /** How long the trunk is, from the back of its hips to the front of its chest, in blocks. */
    private double trunk(List<OrientedBox> out) {
        if (kit == null) return (piece(Kind.CHEST).d + piece(Kind.HIPS).d) * PX;
        double lo = 1e9, hi = -1e9;
        for (GeoModel.Bone b : kit.art().geo().bones()) if (kit.has(b.name()) && (kit.groupOf(b).equals("chest") || kit.groupOf(b).equals("hips"))) {
            double k = kit.scale(kit.groupOf(b), 1).z() * PX, a = 0, c = 0;
            for (GeoModel.Cube q : b.cubes()) { a = Math.min(a, q.origin().z() * k); c = Math.max(c, (q.origin().z() + q.size().z()) * k); }
            lo = Math.min(lo, a);
            hi = Math.max(hi, c);
        }
        return hi < lo ? HIDE_LONG * PX : 2 * (hi - lo) * 0.8;
    }

    /** Half the width of the body just under a place on its back, in blocks. */
    private double halfAt(List<OrientedBox> out, Frame f) {
        double half = 0;
        for (int k = trunkFrom(); k < trunkTo() && k < out.size(); k++) {
            OrientedBox b = out.get(k);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue;
            Vec3 d = b.center().sub(f.o());
            double ry = reach(b, f.y()), rz = reach(b, f.z()), y = d.dot(f.y()), z = d.dot(f.z());
            if (y + ry < -5 * PX || y - ry > -3 * PX || Math.abs(z) > rz) continue;
            half = Math.max(half, Math.abs(d.dot(f.x())) + reach(b, f.x()));
        }
        return half > 0 ? half : across("chest") / 2;
    }

    /** How far a box reaches from its middle along {@code v}. */
    private static double reach(OrientedBox b, Vec3 v) {
        return Math.abs(b.ax().dot(v)) * b.hx() + Math.abs(b.ay().dot(v)) * b.hy() + Math.abs(b.az().dot(v)) * b.hz();
    }

    /** How wide a part is at its own size, in blocks. */
    private double width(PartArt art) {
        return reach(art, false);
    }

    /** The back of a part, where it meets what it grows on, in its model's pixels. */
    private static Vec3 behind(PartArt art) {
        GeoModel.Cube back = null;
        for (GeoModel.Bone b : art.geo().bones()) for (GeoModel.Cube c : b.cubes())
            if (back == null || c.origin().z() + c.size().z() > back.origin().z() + back.size().z()) back = c;
        return back == null ? Vec3.ZERO : new Vec3(0, back.centre().y(), back.origin().z() + back.size().z());
    }

    /** How far a part goes at its own size, in blocks: from side to side, or up from where it is held. */
    private double reach(PartArt art, boolean up) {
        List<OrientedBox> own = new ArrayList<>();
        pose(own, art, new Frame(Vec3.ZERO, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1)), Map.of(), 0, 0, b -> true, ONE);
        double w = PX;
        if (up) for (OrientedBox b : own) for (int k = 0; k < 8; k++) w = Math.max(w, b.corner(k).y());
        else for (OrientedBox b : own) w = Math.max(w, 2 * (Math.abs(b.center().x()) + Math.abs(b.ax().x()) * b.hx() + Math.abs(b.ay().x()) * b.hy() + Math.abs(b.az().x()) * b.hz()));
        return w;
    }

    /** How far up a plain head its mouth sits, in pixels: the jaw is in line with the foot of the head and doesn't hang under it. */
    private static final double MOUTH_UP = 2;

    /** Details placed at or past this spine position sit on the head instead of the neck. */
    static final double HEAD_SEG = 0.84;

    /** Adds a clip pose to a pose, scaled by k (0 leaves it out). */
    static void add(Map<String, Vec3> pose, Map<String, Vec3> clip, double k) {
        if (k <= 0) return;
        for (var e : clip.entrySet()) pose.merge(e.getKey(), e.getValue().scale(k), Vec3::add);
    }

    /** The jaw opening of a plain bite, 0..1: opens over the first 40% of the swing and snaps shut. */
    static double biteCurve(double attack) {
        return attack <= 0 ? 0 : attack < 0.4 ? attack / 0.4 : Math.max(0, 1 - (attack - 0.4) / 0.2);
    }

    /** How far apart an eye part's expression frames (u) and pupil rows (v) sit on its sheet. */
    static int[] frameStride(PartArt art) {
        GeoModel g = art.geo();
        if (LivingEye.is(art)) return new int[]{g.textureWidth(), g.textureHeight()}; // one frame, whose pieces move
        if (g.frameU() > 0) return new int[]{g.frameU(), g.frameV()};
        GeoModel.Cube c = g.bone("eye").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
        if (c == null) return new int[]{0, 0};
        return new int[]{(int) (2 * c.px().z() + 2 * c.px().x()), (int) (c.px().z() + c.px().y())};
    }

    /** How many pupil rows (round, bar, slit) an eye sheet holds; parts with one row use it for every diet. */
    static int pupilRows(PartArt art) {
        int[] s = frameStride(art);
        if (s[1] <= 0) return 1;
        int bottom = 0;
        for (GeoModel.Bone b : art.geo().bones()) {
            if (!art.geo().under(b, "eye")) continue;
            for (GeoModel.Cube c : b.cubes()) bottom = Math.max(bottom, c.v() + (int) (c.px().z() + c.px().y()));
        }
        // What isn't the eye (a brow over it) can lie under the first row: there are no more rows from there on.
        int end = art.geo().textureHeight();
        for (GeoModel.Bone b : art.geo().bones()) if (!art.geo().under(b, "eye")) for (GeoModel.Cube c : b.cubes()) if (c.v() >= bottom) end = Math.min(end, c.v());
        return Math.max(1, 1 + (end - bottom) / s[1]);
    }

    /** Eye styles on sheets that hold them, in sheet order. */
    public static final int EYE_ROUND = 0, EYE_ALMOND = 1, EYE_SLEEPY = 2, EYE_BEADY = 3;

    /** The eye style an eye placement's shape asks for: wide is almond, short is sleepy, narrow is beady. */
    public static int eyeStyle(dev.primordia.core.genome.PartShape shape) {
        if (shape.width() >= 1.2) return EYE_ALMOND;
        if (shape.length() <= 0.8) return EYE_SLEEPY;
        if (shape.width() <= 0.8) return EYE_BEADY;
        return EYE_ROUND;
    }

    /** Eyes on spring stalks stand on top of the head rather than sitting in its front face. */
    static boolean stalked(PartArt art) {
        return art.geo().bones().stream().anyMatch(b -> b.name().startsWith("spring_"));
    }

    /**
     * A frame on the head's surface: seg picks the spot from the back of the head (0.84) to its front (1.0), the
     * angle goes around it (0 = top, 90 = right). +Y is outward, -Z toward the snout.
     */
    static Frame headSurface(Frame head, Piece hp, double seg, double angleDeg) {
        double along = clamp((seg - HEAD_SEG) / (1 - HEAD_SEG), 0, 1);
        double mz = clamp(hp.d / 2.0 - along * hp.d, -hp.d / 2.0 + 2, hp.d / 2.0 - 1.5);
        double a = Math.toRadians(angleDeg);
        Vec3 radial = head.y().scale(Math.cos(a)).add(head.x().scale(Math.sin(a))).normalize();
        double hw = hp.w / 2.0, hh = hp.h / 2.0;
        double dist = Math.min(Math.abs(Math.sin(a)) < 1e-6 ? 1e9 : hw / Math.abs(Math.sin(a)),
                Math.abs(Math.cos(a)) < 1e-6 ? 1e9 : hh / Math.abs(Math.cos(a)));
        Vec3 o = head.at(0, 0, mz).add(radial.scale(dist * PX));
        return new Frame(o, radial.cross(head.z()).normalize(), radial, head.z());
    }

    /**
     * The part whose {@link ArmStance} an arm takes: an apex's sculpted arms are drawn in the pose they hang in, whatever part they stand for. An ant's eyes are as low as
     * its hands, so it carries its claws lower.
     */
    String stanceOf(String partId) { return apex ? "" : lowFaced && partId.startsWith("primordia:arm_claw") ? "primordia:arm_claw_low" : partId; }

    /**
     * One arm from its art: ik_upper and ik_lower stretch between the shoulder, elbow and wrist that
     * {@link BodyMesher#armJoints} swings; the hand bone (with any grip_* fingers) is placed at the wrist, its -Y
     * along the forearm and its front (-Z) toward the palm. How the arm is carried is {@link ArmStance}'s, and how the hand moves is {@link ArmGrip}'s. A sculpted body
     * gives its own shoulder ({@code sculptedShoulder}); otherwise the arm joins the side of the chest box.
     */
    private void arm(List<OrientedBox> out, PartArt art, BodyMesher.Spine spine, CreatureRig rig, PartPlacement p, PartDefinition def,
                     double angleDeg, int side, CreatureRig.Motion motion, double attack, Vec3 sculptedShoulder) {
        double seg = rig.armSeg(p.seg());
        Vec3 fwd = spine.tangentAt(seg);
        Vec3 radial = BodyMesher.radialDir(fwd, angleDeg);
        Frame shoulderAt = surface(spine, seg, angleDeg);
        double reach = def.reach() * p.reachScale();
        // Start 1.5 px inside the body so the shoulder never shows a gap.
        Vec3 shoulder = sculptedShoulder != null ? sculptedShoulder : shoulderAt.o().sub(radial.scale(1.5 * PX)).add(p.offset());
        BodyMesher.ArmJoints j = BodyMesher.armJoints(shoulder, fwd, radial, reach, motion, attack, side, p.shape().bend());
        double full = ArmStance.busy(motion, side);
        boolean floats = Grasp.floats(art);
        ArmStance.Held held = ArmStance.carried(stanceOf(art.partId()), j, radial, p.shape().bend(), motion, attack, side, floats);
        Vec3 hangs = j.lateral();
        j = held.joints();
        int[] at = sheetOrWarn(this, art.partId());
        if (at == null) return;
        GeoModel.Cube upper = art.geo().bone("ik_upper").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
        GeoModel.Cube lower = art.geo().bone("ik_lower").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0)).orElse(null);
        Vec3 lateral = j.lateral();
        double thick = p.shape().width();
        if (upper != null) armLimb(out, at, upper, art.geo().bone("ik_upper_plus").orElse(null), j.shoulder(), j.elbow(), hangs, radial, thick);
        if (lower != null) armLimb(out, at, lower, art.geo().bone("ik_lower_plus").orElse(null), j.elbow(), j.wrist(), lateral, radial, thick);
        GeoModel.Bone hand = art.geo().bone("hand").orElse(null);
        if (hand == null) return;
        Vec3 y = held.handDir().scale(-1);
        Vec3 z = BodyMesher.rotate(held.handDir(), held.handLateral(), -Math.PI / 2);
        z = z.sub(y.scale(z.dot(y))).normalize();
        Vec3 x = z.cross(y).normalize();
        if (x.dot(radial) < 0) x = x.scale(-1);
        double haft = motion == null || floats ? 0 : motion.life().fight(side == 0 ? FightPose.Ch.HAFT : FightPose.Ch.HAFT_LEFT) * (1 - Grasp.pinch(art, motion, side));
        if (haft != 0) {
            x = Grasp.thumbUp(x, held.handDir(), radial, haft);
            z = Grasp.thumbUp(z, held.handDir(), radial, haft);
        }
        // The hand bone's pivot lands on the wrist.
        Vec3 hp = hand.pivot();
        Vec3 o = j.wrist().sub(x.scale(hp.x() * PX)).sub(y.scale(hp.y() * PX)).add(z.scale(hp.z() * PX));
        Map<String, Vec3> pose = ArmGrip.pose(art.anim(), floats ? j.angles().grip() * (1 - full) : j.angles().grip(), 0.25, floats && full > 0.5 ? 0 : attack, (motion == null ? 0 : motion.timeSeconds()) + ArmGrip.start(seed, side),
                motion == null ? 1 : 1 - motion.moving(), floats ? 0 : full, Math.abs(haft)); // a hand with something before it stays open under it
        if (haft != 0) add(pose, Grasp.fist(this, art).bends(), Math.abs(haft));
        posePart(out, art, new Frame(o, x, y, z), pose, b -> art.geo().under(b, "hand"));
    }

    /**
     * An arm bone's cube stretched between two joints; it keeps its pixel width and depth. The cubes of {@code plus}
     * (the bone named ik_upper_plus or ik_lower_plus, if the arm has one) ride along it at their own size, placed by
     * how far down the stretched cube they were drawn: muscle, an elbow, fur, a bracer.
     */
    void armLimb(List<OrientedBox> out, int[] at, GeoModel.Cube c, GeoModel.Bone plus, Vec3 top, Vec3 bottom, Vec3 lateral, Vec3 radial, double thick) {
        Vec3 d = top.sub(bottom);
        double len = d.length();
        if (len < 1e-6) return;
        Vec3 ay = d.scale(1 / len);
        Vec3 az = ay.cross(lateral);
        az = az.length() < 1e-6 ? new Vec3(0, 0, 1) : az.normalize();
        Vec3 ax = ay.cross(az).normalize();
        if (ax.dot(radial) < 0) ax = ax.scale(-1);
        out.add(OrientedBox.skinned(top.add(bottom).scale(0.5), ax, ay, az, (c.size().x() / 2 + c.inflate()) * PX * thick, len / 2 + 0.5 * PX, (c.size().z() / 2 + c.inflate()) * PX * thick,
                Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), false)));
        if (plus == null) return;
        double topY = c.origin().y() + c.size().y(), nominal = Math.max(1, c.size().y());
        for (GeoModel.Cube r : plus.cubes()) {
            Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
            Vec3 mc = r.centre();
            if (r.rotation().length() > 1e-9) {
                mc = r.pivot().add(turn(mc.sub(r.pivot()), r.rotation()));
                ex = turn(ex, r.rotation());
                ey = turn(ey, r.rotation());
                en = turn(en, r.rotation());
            }
            double f = (topY - mc.y()) / nominal, inf = r.inflate() * PX; // f: 0 at the joint above, 1 at the joint below
            Vec3 centre = top.add(bottom.sub(top).scale(f)).add(ax.scale(mc.x() * PX * thick)).add(az.scale(-mc.z() * PX * thick));
            out.add(OrientedBox.skinned(centre, limbDir(ex, ax, ay, az), limbDir(ey, ax, ay, az), limbDir(en, ax, ay, az),
                    Math.max(r.size().x() * PX / 2 * thick + inf, PLANE), Math.max(r.size().y() * PX / 2 + inf, PLANE), Math.max(r.size().z() * PX / 2 * thick + inf, PLANE),
                    Skin.box(at[0] + r.u(), at[1] + r.v(), r.px().x(), r.px().y(), r.px().z(), false)));
        }
    }

    /** A model direction on an arm bone's axes (the bone's z is forward, the model's -Z). */
    private static Vec3 limbDir(Vec3 v, Vec3 ax, Vec3 ay, Vec3 az) {
        return ax.scale(v.x()).add(ay.scale(v.y())).add(az.scale(-v.z()));
    }

    /**
     * Where an eye sits on the head's front face, in pixels from its centre: {x to the side, y up}. Wide, and at
     * or just below the midline, reads young and friendly; the placement angle nudges it up or down.
     */
    static double[] eyeCentre(int headW, int headH, double angleDeg, boolean mouthModel, boolean sea) {
        double mouthTop = mouthModel ? -headH / 2.0 + 3 : -headH / 2.0 + 1;
        double up = mouthModel && !sea ? MOUTH_UP : 0; // the eyes keep their place over the snout
        double ey = clamp(headH / 2.0 * (0.25 - angleDeg / 180.0 * 0.9) + up, up + mouthTop + 2.5, headH / 2.0 - 3.5);
        double ex = Math.min(headW / 2.0 - 2, Math.max(3, headW / 2.0 * 0.6));
        return new double[]{ex, ey};
    }

    /**
     * A surface frame moved along its outward axis onto a sculpted body's hide: the outermost of the body's solid
     * boxes (out[from..to)) that a line through the frame's point meets. Flat painted planes (sails, fins) are
     * passed through, and a frame whose line misses the body stays where it was.
     */
    static Frame onHide(List<OrientedBox> out, int from, int to, Frame f) {
        return onHide(out, from, to, f, 0);
    }

    /** Half the thickness, in blocks, under which a box is a painted plane and not a piece of the body. */
    private static final double THIN = 0.005;

    /** @param broad half the width a box must have to count, so that what lies over the back doesn't perch on a sail or a ridge */
    private static Frame onHide(List<OrientedBox> out, int from, int to, Frame f, double broad) {
        return onHide(out, from, to, f, broad, Double.POSITIVE_INFINITY);
    }

    /** @param gap the most air there may be between the hide and a box over it for that to count as well: a horn that sweeps back over the body is not its back */
    private static Frame onHide(List<OrientedBox> out, int from, int to, Frame f, double broad, double gap) {
        List<double[]> met = new ArrayList<>();
        for (int i = from; i < to && i < out.size(); i++) {
            OrientedBox b = out.get(i);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue; // hair, quills and fins are pictures: nothing stands on them
            if (broad > 0 && Math.abs(b.ax().dot(f.x())) * b.hx() + Math.abs(b.ay().dot(f.x())) * b.hy() + Math.abs(b.az().dot(f.x())) * b.hz() < broad) continue;
            Vec3 rel = f.o().sub(b.center());
            Vec3[] axes = {b.ax(), b.ay(), b.az()};
            double[] half = {b.hx(), b.hy(), b.hz()};
            double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
            for (int k = 0; k < 3 && lo <= hi; k++) {
                double o = rel.dot(axes[k]), d = f.y().dot(axes[k]);
                if (Math.abs(d) < 1e-9) {
                    if (Math.abs(o) > half[k]) lo = Double.POSITIVE_INFINITY;
                    continue;
                }
                double t0 = (-half[k] - o) / d, t1 = (half[k] - o) / d;
                lo = Math.max(lo, Math.min(t0, t1));
                hi = Math.min(hi, Math.max(t0, t1));
            }
            if (lo <= hi) met.add(new double[]{lo, hi});
        }
        if (met.isEmpty()) return f;
        met.sort(Comparator.comparingDouble(b -> b[0]));
        double best = met.get(0)[1];
        for (double[] b : met) if (b[0] <= Math.max(best, 0) + gap) best = Math.max(best, b[1]);
        return new Frame(f.o().add(f.y().scale(best)), f.x(), f.y(), f.z());
    }

    /** How big a mob's part is on a head: as big as the skull asks for, and no bigger on a wild one than leaves its face to be seen. */
    private double mobFit(List<OrientedBox> out, PartArt art, int from, int to) {
        OrientedBox skull = HeadPieces.skull(out, from, to);
        double fit = HeadPieces.fit(skull == null ? 0 : skull.hx()), wild = inProportion(art, true);
        return wild == 1 ? fit : Math.min(fit, wild);
    }

    /** Where the seats of {@link MobPieces} begin in {@link #seats}: they may have many each. */
    private static final int MOB_SEATS = 1 << 20;

    /** How far each part that stands on a sculpted body is from its frame, along the frame's axes: by twice its place in the list, and one more for its mirror image. */
    private final Map<Integer, Vec3> seats = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Where a part stands on the hide. It is found once, on the body at rest ({@link #build}), and then goes with the back or the head. Looked up again in every
     * pose, it would hop from one box of the hide to the next, up to five pixels, as the back bends under it: a sail shook with each step.
     */
    private Frame seat(int key, Frame f, java.util.function.Supplier<Frame> find) {
        Vec3 by = seats.computeIfAbsent(key, k -> {
            Vec3 d = find.get().o().sub(f.o());
            return new Vec3(d.dot(f.x()), d.dot(f.y()), d.dot(f.z()));
        });
        return new Frame(f.o().add(f.x().scale(by.x())).add(f.y().scale(by.y())).add(f.z().scale(by.z())), f.x(), f.y(), f.z());
    }

    /** What each organ grew on, by twice its place in the list, and one more for its mirror image. Found once, on the body at rest, as {@link #seats} are. */
    private final Map<Integer, OrganSeat.Hold> organs = new java.util.concurrent.ConcurrentHashMap<>();

    /** The body the organs were seated on, null on one without any. */
    private volatile OrganSeat.Rest rest;

    private OrganSeat.Hold organ(List<OrientedBox> out, List<Integer> owners, PartLookup parts, BodyMesher.Spine spine, PartPlacement p, double angle,
                                 Frame headFrame, Piece head, int headFrom, int headTo) {
        boolean[] limb = new boolean[out.size()], hide = new boolean[out.size()];
        for (int i = 0; i < out.size(); i++) {
            int owner = owners.get(i);
            String id = owner < 0 ? null : genome.parts().get(owner).partId();
            PartDefinition def = id == null ? null : parts.get(id).orElse(null);
            limb[i] = def != null && (def.slot().is(PartSlot.LEG) || def.slot().is(PartSlot.ARM) || arts.get(id) != null && LocomotionLook.tailEnd(arts.get(id)));
            hide[i] = limb[i] || owner < 0 || BodyKit.is(id);
        }
        Vec3 ahead = spine.tangentAt(p.seg()), way = BodyMesher.radialDir(ahead, angle), spot;
        if (p.moved()) spot = OrganSeat.spot(spine, p, angle); // it was put on the hide, so the nearest hide is its place
        else {
            boolean onHead = p.seg() >= HEAD_SEG;
            Frame f = onHead ? headSurface(headFrame, head, p.seg(), angle) : surface(spine, p.seg(), angle);
            if (kit != null) f = onHead ? onSkull(out, headFrom, headTo, f, headFrame) : angle > 60 && angle < 300 ? onHide(out, posedAt.get()[1], posedAt.get()[2], f) : onBack(out, f, p.partId());
            way = f.y();
            spot = OrganSeat.clear(out, i -> limb[i], f.o(), way); // a shoulder or a thigh over the flank: it grows on that
        }
        return OrganSeat.on(out, owners, i -> hide[i], spot, way, ahead);
    }

    /** Is this point inside the body's solid hide? */
    private boolean inHide(List<OrientedBox> out, Vec3 p) {
        for (int i = posedAt.get()[1]; i < posedAt.get()[2] && i < out.size(); i++) {
            OrientedBox b = out.get(i);
            if (Math.min(b.hx(), Math.min(b.hy(), b.hz())) < THIN) continue;
            Vec3 at = p.sub(b.center());
            if (Math.abs(at.dot(b.ax())) < b.hx() && Math.abs(at.dot(b.ay())) < b.hy() && Math.abs(at.dot(b.az())) < b.hz()) return true;
        }
        return false;
    }

    /** The same for what stands on the back. On a wild creature it doesn't perch on a ridge or a hump narrower than it: it goes down to the back under it, if there is room. */
    private Frame onBack(List<OrientedBox> out, Frame f, String partId) {
        boolean wild = (dev.primordia.core.wild.WildDesigns.WILD.equals(genome.author()) || arts.get(partId) != null && (HideMotion.has(arts.get(partId)) || OrganMotion.has(arts.get(partId)))) && !TroopParts.is(partId); // a hide lies on the back itself, whoever wears it
        double gap = TroopParts.is(partId) ? Double.POSITIVE_INFINITY : 2 * PX;
        Frame on = wild ? onHide(out, posedAt.get()[1], posedAt.get()[2], f, 0.25 * across("chest"), gap) : f;
        Frame top = onHide(out, posedAt.get()[1], posedAt.get()[2], f, seated(partId), gap);
        if (on == f || on.o().distanceTo(top.o()) < PX) return top;
        int buried = 0; // a thin ridge over the seat is fine; a hump that would swallow the part isn't
        for (int up = 1; up <= 6; up++) if (inHide(out, on.o().add(f.y().scale(up * PX)))) buried++;
        if (buried > 3) return top;
        return on;
    }

    /** The same for what rides the head. A line that misses the whole body, past the end of a short skull, comes down on the nearest of the head instead. */
    private Frame onSkull(List<OrientedBox> out, int headFrom, int headTo, Frame f, Frame head) {
        Frame on = onHide(out, posedAt.get()[1], posedAt.get()[2], f);
        return on != f || headTo <= headFrom ? on : new Frame(onFace(out, headFrom, headTo, f.o(), head).o(), f.x(), f.y(), f.z());
    }

    /** A frame on the body kit's surface at spine position s, angle around it (0 = top, 90 = right). */
    Frame surface(BodyMesher.Spine spine, double s, double angleDeg) {
        Piece piece = piece(Kind.CHEST);
        for (Piece p : pieces) if (p.s0 >= 0 && p.kind != Kind.HEAD && s >= p.s0 && s <= p.s1) { piece = p; break; }
        Vec3 fwd = spine.tangentAt(s);
        Vec3 radial = BodyMesher.radialDir(fwd, angleDeg);
        double a = Math.toRadians(angleDeg);
        double hw = piece.w * PX / 2, hh = piece.h * PX / 2;
        double dist = Math.min(Math.abs(Math.sin(a)) < 1e-6 ? 1e9 : hw / Math.abs(Math.sin(a)),
                Math.abs(Math.cos(a)) < 1e-6 ? 1e9 : hh / Math.abs(Math.cos(a)));
        Vec3 o = spine.pointAt(s).add(radial.scale(dist));
        Vec3 x = radial.cross(fwd).normalize();
        return new Frame(o, x, radial, fwd);
    }

    /** An eye on the head's surface, grown or shrunk by the part's size (quarter steps keep texels even). */
    private void eye(List<OrientedBox> out, PartArt art, Frame face, double du, double dv, double scale, boolean shut) {
        // Painted eyes lie on the face: seen from the side, a whole pixel of air behind them shows.
        double deep = art.geo().bone("eye").filter(b -> !b.cubes().isEmpty()).map(b -> b.cubes().get(0).size().z()).orElse(2.0);
        double sunk = deep <= 1 && art.geo().bone("socket").filter(b -> !b.cubes().isEmpty()).isEmpty() ? LocomotionLook.size(scale) * deep - 0.25 : 0;
        Frame socket = new Frame(face.at(0, 0, sunk), face.x(), face.y(), face.z());
        pose(out, art, socket, Map.of(), du, dv, b -> LivingEye.drawn(b, shut), ONE.scale(LocomotionLook.size(scale)));
    }

    /** Puts pupils and lids on the whites drawn since {@code from} ({@link LivingEye}). */
    private void livingEyes(List<OrientedBox> out, int from, PartArt art, PartPlacement p, LivingEye.Look look, dev.primordia.core.anim.Life life, FaceInput face, Frame head, double t, List<Double> pads) {
        GeoModel.Cube white = art.geo().bone("eye").orElseThrow().cubes().get(0);
        float[] at = Skin.box(sheetAt.get(p.partId())[0] + white.u(), sheetAt.get(p.partId())[1] + white.v(), white.px().x(), white.px().y(), white.px().z(), false).uv();
        // The styles a placement's shape asks for, as on the painted sheets; what a body eats shows in its pupil.
        int style = eyeStyle(p.shape());
        double wide = style == EYE_ALMOND ? 1.25 : style == EYE_BEADY ? 0.8 : 1;
        look = new LivingEye.Look(style == EYE_SLEEPY && !lidless ? Math.max(look.up(), 0.36) : look.up(), look.low(), look.tilt(), look.pupil() * (pupilRow == 1 ? 1.1 : pupilRow == 2 ? 0.85 : 1));
        Vec3 target = LivingEye.target(head, face, life, seed ^ life.seed() ^ face.seed(), t);
        int nth = 0;
        for (int i = from, end = out.size(); i < end; i++) {
            OrientedBox b = out.get(i);
            if (b.skin() == null || b.skin().uv()[20] != at[20] || b.skin().uv()[21] != at[21]) continue;
            double size = 2 * b.hy() / white.px().y();
            if (wide != 1) out.set(i, b = OrientedBox.skinned(b.center(), b.ax(), b.ay(), b.az(), b.hx() * wide, b.hy(), b.hz(), b.skin()));
            LivingEye.add(out, art, b, size, look, target, nth < pads.size() ? pads.get(nth++) : 0, lidless,
                    c -> Skin.box(sheetAt.get(p.partId())[0] + c.u(), sheetAt.get(p.partId())[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), art.glow() != null));
        }
    }

    /** An ape's face is flat: any mouth is short and low on it, so that its eyes look out over it. */
    private static Vec3 muzzle(String kitId) {
        return kitId.endsWith("kit_home_ape") || kitId.endsWith("kit_home_walker") ? new Vec3(0.85, 0.75, 0.5) : ONE;
    }

    /** The bodies of fish, insects and soft creatures: their eyes have no lids, so they never blink. */
    private static final Set<String> LIDLESS = Set.of("primordia:kit_home_ant", "primordia:kit_home_beetle", "primordia:kit_home_skitter", "primordia:kit_harvester",
            "primordia:kit_glider", "primordia:kit_lurer", "primordia:kit_jetter", "primordia:kit_drifter");

    /** The body kit bone a piece stands for in a sculpted body. */
    private static String group(Kind k) {
        return k.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static Vec3 mul(Vec3 a, Vec3 b) {
        return new Vec3(a.x() * b.x(), a.y() * b.y(), a.z() * b.z());
    }

    /** The frame a spine piece is drawn on: at its middle, its forward along the spine and its up square to that. */
    /** The spine with its neck turned aside and dipped from the shoulders, and the head carried along. */
    private static BodyMesher.Spine swung(BodyMesher.Spine spine, double turn, double nod) {
        List<Vec3> pts = new ArrayList<>();
        for (int i = 0; i <= 8; i++) pts.add(spine.pointAt(i / 8.0));
        Vec3 root = pts.get(6), run = pts.get(7).sub(root), side = Vec3.UP.cross(run.flatDir()).normalize();
        Vec3 moved = BodyMesher.rotate(BodyMesher.rotate(run, side, nod), Vec3.UP, turn).sub(run);
        for (int i = 7; i <= 8; i++) pts.set(i, pts.get(i).add(moved));
        return new BodyMesher.Spine(pts);
    }

    /** About how long each length of a bent neck is, in blocks, and how far two of them reach into each other. */
    private static final double NECK_LENGTH = 0.3, NECK_JOIN = 0.6 * PX;

    /** How far along the neck a spot on the spine is, from 0 at the shoulders to 1 behind the head. */
    private double along(double seg) {
        Piece neck = piece(Kind.NECK);
        return clamp((seg - neck.s0) / (neck.s1 - neck.s0), 0, 1);
    }

    private Throat throat(List<OrientedBox> out, Nape nape, int from, int to) {
        double s0 = piece(Kind.NECK).s0, s1 = piece(Kind.NECK).s1, chest = piece(Kind.CHEST).s1;
        return new Throat(from, to, p -> {
            double[] on = nape.place(p);
            if (onHide(out, from, to, nape.surface(on[0], on[1])).o().distanceTo(p) > 2 * PX) return null;
            return new dev.primordia.core.genome.EditorGeometry.Surface(clamp(s0 + on[0] * (s1 - s0), chest + 1e-4, s1 - 1e-4), on[1]);
        });
    }

    /** A bent neck: the frame and the reach it would have if it were straight, and the curve it is laid along in a few stiff lengths. */
    private record Nape(Frame at, double reach, Neck neck, double length, double turn) {
        int lengths() {
            return Math.max(2, Math.min(5, (int) Math.round(length / NECK_LENGTH)));
        }

        /** The middle of a length, before the bend. */
        Vec3 straight(int k) {
            return at.o().add(at.z().scale(reach * ((k + 0.5) / lengths() - 0.5)));
        }

        /** The middle of a length, on the curve. */
        Vec3 middle(int k) {
            double t = (k + 0.5) / lengths();
            return straight(k).add(at.y().scale(reach * Math.toRadians(neck.bow()) * (t - t * t))).add(at.x().scale(reach * -0.5 * turn * (t - t * t)));
        }

        /** A direction on the straight neck, turned with a length of it. */
        Vec3 bend(int k, Vec3 v) {
            double off = 1 - 2 * (k + 0.5) / lengths();
            return BodyMesher.rotate(BodyMesher.rotate(v, at.x(), -Math.toRadians(neck.bow()) * off), at.y(), -0.5 * turn * off);
        }

        /** The other way round from {@link #surface}: how far along the neck a point is, and at what angle around it, 0 to 360. */
        double[] place(Vec3 p) {
            double[] best = null;
            double off = Double.MAX_VALUE;
            for (int k = 0; k < lengths(); k++) {
                Vec3 d = p.sub(middle(k));
                double along = d.dot(bend(k, at.z())) / reach, past = Math.max(0, Math.abs(along) - 0.5 / lengths());
                double across = d.dot(bend(k, at.x())), up = d.dot(bend(k, at.y()));
                if (past >= off) continue;
                off = past;
                double angle = Math.toDegrees(Math.atan2(across, up));
                best = new double[]{(k + 0.5) / lengths() + clamp(along, -0.5 / lengths(), 0.5 / lengths()), angle < 0 ? angle + 360 : angle};
            }
            return best;
        }

        /** Where a part stands: on the neck's middle line, facing out of it at the angle (0 = top, 90 = right), stiff with the length it is on. */
        Frame surface(double t, double angleDeg) {
            int k = (int) clamp(Math.floor(t * lengths()), 0, lengths() - 1);
            double a = Math.toRadians(angleDeg);
            Vec3 out = at.y().scale(Math.cos(a)).add(at.x().scale(Math.sin(a))), z = bend(k, at.z()), y = bend(k, out);
            return new Frame(middle(k).add(z.scale(reach * (t - (k + 0.5) / lengths()))), y.cross(z).normalize(), y, z);
        }
    }

    /**
     * Bends a drawn neck: every box from {@code first} on is cut at the same few places and each length turned as one, along a
     * curve that leaves the shoulders steeper than it meets the head and leans into a turn, thick at the root and slimmer behind the head.
     */
    private static void curve(List<OrientedBox> out, int first, Nape nape, double longer) {
        Frame at = nape.at();
        Neck neck = nape.neck();
        double reach = nape.reach();
        List<OrientedBox> straight = new ArrayList<>(out.subList(first, out.size()));
        out.subList(first, out.size()).clear();
        // Only what runs the whole neck is drawn out with it: the shoulders' own swelling stays at the shoulders, and a cheek ruff by the cheeks.
        for (int i = 0; i < straight.size(); i++) {
            OrientedBox b = straight.get(i);
            double here = b.center().sub(at.o()).dot(at.z()), half = b.hz() * Math.abs(b.az().dot(at.z()));
            if (2 * half > 0.7 * reach) continue;
            double end = here < 0 ? -reach / 2 : reach / 2, to = end + (here - end) / longer;
            straight.set(i, new OrientedBox(b.center().add(at.z().scale(to - here)), b.ax(), b.ay(), b.az(), b.hx(), b.hy(), b.hz() / longer, b.paint(), b.skin()));
        }
        int n = nape.lengths();
        for (int length = 0; length < n; length++) {
            int k = length;
            double thick = neck.root() + (neck.tip() - neck.root()) * k / (n - 1);
            Vec3 mid = nape.straight(k), on = nape.middle(k);
            java.util.function.UnaryOperator<Vec3> bend = v -> nape.bend(k, v);
            for (OrientedBox b : straight) {
                double along = b.az().dot(at.z()), here = b.center().sub(at.o()).dot(at.z());
                double lo = -1, hi = 1;
                if (Math.abs(along) < 0.7 || b.hz() < 1e-6) { // a frill across the neck stays whole, on the length it stands on
                    int own = (int) clamp(Math.floor((here / reach + 0.5) * n), 0, n - 1);
                    if (own != k) continue;
                } else {
                    double join = Math.min(NECK_JOIN, reach / n * 0.3);
                    if (k > 0) lo = Math.max(-1, ((k / (double) n - 0.5) * reach - join - here) / (b.hz() * along));
                    if (k < n - 1) hi = Math.min(1, (((k + 1) / (double) n - 0.5) * reach + join - here) / (b.hz() * along));
                    if ((hi - lo) * b.hz() < 0.2 * PX) continue;
                }
                Vec3 c = b.center().add(b.az().scale(b.hz() * (lo + hi) / 2)).sub(mid);
                double x = c.dot(at.x()) * thick, y = c.dot(at.y()) * thick, z = c.dot(at.z());
                Vec3 o = on.add(bend.apply(at.x().scale(x).add(at.y().scale(y)).add(at.z().scale(z))));
                out.add(new OrientedBox(o, bend.apply(b.ax()), bend.apply(b.ay()), bend.apply(b.az()), b.hx() * thick, b.hy() * thick,
                        b.hz() * (hi - lo) / 2, b.paint(), b.skin() == null ? null : b.skin().slice(lo, hi)));
            }
        }
    }

    private static Frame pieceFrame(Vec3 from, Vec3 to) {
        Vec3 dz = to.sub(from);
        double len = dz.length();
        Vec3 az = len < 1e-9 ? new Vec3(0, 0, 1) : dz.scale(1 / len);
        Vec3 ay = az.upAcross();
        return new Frame(from.add(to).scale(0.5), ay.cross(az).normalize(), ay, az);
    }

    private void spineBox(List<OrientedBox> out, Piece p, Vec3 from, Vec3 to, int dropPx) {
        Vec3 dz = to.sub(from);
        double len = dz.length();
        Vec3 az = len < 1e-9 ? new Vec3(0, 0, 1) : dz.scale(1 / len);
        Vec3 ay = az.upAcross();
        Vec3 ax = ay.cross(az).normalize();
        Vec3 c = from.add(to).scale(0.5).sub(ay.scale(dropPx * PX));
        // Pieces keep their pixel length (texture stays 1:1); the spine only places and turns them.
        out.add(OrientedBox.skinned(c, ax, ay, az, p.w * PX / 2, p.h * PX / 2, Math.max(len, p.d * PX) / 2,
                Skin.box(p.u, p.v, p.w, p.h, p.d, p.glow)));
        if (p.coat) out.add(coat(p, c, ax, ay, az, Math.max(len, p.d * PX) / 2));
    }

    private OrientedBox coat(Piece p, Vec3 c, Vec3 ax, Vec3 ay, Vec3 az) {
        return coat(p, c, ax, ay, az, p.d * PX / 2);
    }

    /** The fur coat: the same block 0.5 px further out, mostly clear, with clumps and a shaggy fringe. */
    private OrientedBox coat(Piece p, Vec3 c, Vec3 ax, Vec3 ay, Vec3 az, double halfLen) {
        double in = 0.5 * PX;
        return OrientedBox.skinned(c, ax, ay, az, p.w * PX / 2 + in, p.h * PX / 2 + in, halfLen + in,
                Skin.box(p.coatU, p.coatV, p.w, p.h, p.d, false));
    }

    /**
     * Places a part's cubes on a socket frame. A cube's own rotation turns it about its pivot in model space;
     * bone angles (radians) then turn a bone's cubes about the frame's x axis through the bone's pivot (positive
     * opens a jaw: its front moves down).
     */
    void placeModel(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Double> boneAngles, double du, double dv) {
        Map<String, Vec3> pose = new HashMap<>();
        for (var e : boneAngles.entrySet()) pose.put(e.getKey(), new Vec3(-Math.toDegrees(e.getValue()), 0, 0));
        pose(out, art, socket, pose, du, dv, b -> true);
    }

    private void posePart(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Vec3> pose, java.util.function.Predicate<GeoModel.Bone> which) {
        pose(out, art, socket, pose, 0, 0, which);
    }

    /**
     * Places a part's cubes on a socket frame in a pose: per bone, Euler degrees in model space (the clip
     * convention of {@link PartAnim}), added to the bone's rest rotation and applied about its pivot, children
     * carried by their parents. Only cubes under the bone named eye take the expression frame shift (du, dv).
     */
    void pose(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Vec3> pose, double du, double dv) {
        pose(out, art, socket, pose, du, dv, b -> true);
    }

    private void pose(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Vec3> pose, double du, double dv,
                      java.util.function.Predicate<GeoModel.Bone> which) {
        pose(out, art, socket, pose, du, dv, which, ONE);
    }

    private static final Vec3 ONE = new Vec3(1, 1, 1);

    /** As above, with the model stretched per model axis by {@code k} about the socket (the part's Shape sliders). */
    void pose(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Vec3> pose, double du, double dv,
              java.util.function.Predicate<GeoModel.Bone> which, Vec3 st) {
        pose(out, art, socket, pose, du, dv, which, st, Map.of());
    }

    /** As above, with some bones, and all that hangs on them, made bigger about their pivots along their own axes ({@code swell}: how many times). */
    private void pose(List<OrientedBox> out, PartArt art, Frame socket, Map<String, Vec3> pose, double du, double dv,
                      java.util.function.Predicate<GeoModel.Bone> which, Vec3 st, Map<String, Vec3> swell) {
        int[] at = sheetOrWarn(this, art.partId());
        if (at == null) return;
        GeoModel geo = art.geo();
        Shrunk blade = WeaponLook.blade(art.partId(), geo);
        for (GeoModel.Bone b : geo.bones()) {
            if (!which.test(b)) continue;
            Shrunk less = blade != null && b.name().startsWith(blade.bones) ? blade : null;
            for (Shrunk s : shrunk) if (b.name().startsWith(s.bones)) less = s;
            boolean framed = (du != 0 || dv != 0) && geo.under(b, "eye");
            for (GeoModel.Cube c : b.cubes()) {
                Vec3 size = c.size();
                Vec3 mc = c.origin().add(size.scale(0.5));
                // Model-space axes of the cube (x, y, and its north = -z), turned by the cube's rotation.
                Vec3 ex = new Vec3(1, 0, 0), ey = new Vec3(0, 1, 0), en = new Vec3(0, 0, -1);
                if (c.rotation().length() > 1e-9) {
                    Vec3 r = c.rotation();
                    mc = c.pivot().add(turn(mc.sub(c.pivot()), r));
                    ex = turn(ex, r);
                    ey = turn(ey, r);
                    en = turn(en, r);
                }
                if (less != null) mc = mc.sub(less.at).scale(less.by).add(less.at);
                double gx = 1, gy = 1, gn = 1;
                // Then each bone from this one up to the root turns it about its pivot.
                for (GeoModel.Bone k = b; k != null; k = k.parent() == null ? null : geo.bone(k.parent()).orElse(null)) {
                    Vec3 g = swell.isEmpty() ? null : swell.get(k.name());
                    if (g != null) {
                        Vec3 d = mc.sub(k.pivot());
                        mc = k.pivot().add(new Vec3(d.x() * g.x(), d.y() * g.y(), d.z() * g.z()));
                        gx *= axisScale(ex, g);
                        gy *= axisScale(ey, g);
                        gn *= axisScale(en, g);
                    }
                    Vec3 r = k.rotation().add(pose.getOrDefault(k.name(), Vec3.ZERO));
                    if (r.length() < 1e-9) continue;
                    Vec3 pivot = less != null && k.name().startsWith(less.bones) ? k.pivot().sub(less.at).scale(less.by).add(less.at) : k.pivot();
                    mc = pivot.add(turn(mc.sub(pivot), r));
                    ex = turn(ex, r);
                    ey = turn(ey, r);
                    en = turn(en, r);
                }
                Vec3 centre = socket.at(mc.x() * st.x(), mc.y() * st.y(), mc.z() * st.z());
                Vec3 ax = dir(socket, ex), ay = dir(socket, ey), az = dir(socket, en);
                double inf = c.inflate() * PX;
                boolean lit = art.glow() != null;
                Skin skin = Skin.box(at[0] + c.u(), at[1] + c.v(), c.px().x(), c.px().y(), c.px().z(), lit);
                if (framed) skin = skin.shifted(du, dv);
                // Flat parts are zero-thickness planes; keep a hair of depth so the box stays well formed.
                // A cube's own axes are turned by its pose; stretch its sizes by how much each lines up with a model axis.
                double by = less == null ? 1 : less.by, kx = by * gx * axisScale(ex, st), ky = by * gy * axisScale(ey, st), kz = by * gn * axisScale(en, st);
                // Fins along a back overlap in one plane: each a hair thicker than the last, they don't flicker through one another.
                double plane = PLANE * (1 + (out.size() & 7) * 0.75);
                out.add(OrientedBox.skinned(centre, ax, ay, az, Math.max(size.x() * PX / 2 * kx + inf, plane),
                        Math.max(size.y() * PX / 2 * ky + inf, plane), Math.max(size.z() * PX / 2 * kz + inf, plane), skin));
            }
        }
    }

    /** How much bigger each leg of an apex is than the one before it, on every side, in blocks. */
    private static final double LEG_HAIR = 0.09 * PX;

    private static OrientedBox bigger(OrientedBox b, double by) {
        return new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + by, b.hy() + by, b.hz() + by, b.paint(), b.skin());
    }

    /** How much a stretch {@code k} lengthens the model-space unit direction {@code d}. */
    static double axisScale(Vec3 d, Vec3 k) {
        if (k == ONE) return 1;
        return Math.sqrt(sq(d.x() * k.x()) + sq(d.y() * k.y()) + sq(d.z() * k.z()));
    }

    private static double sq(double v) { return v * v; }

    /**
     * The part's own turn on its socket: pitch about the socket's x (tips it toward head or tail), then yaw about
     * its outward y, then roll about its z.
     */
    public static Frame turned(Frame f, dev.primordia.core.genome.PartShape s) {
        if (s == null || !s.turned()) return f;
        Vec3 x = f.x(), y = f.y(), z = f.z();
        if (s.pitch() != 0) { double r = Math.toRadians(s.pitch()); y = BodyMesher.rotate(y, x, r); z = BodyMesher.rotate(z, x, r); }
        if (s.yaw() != 0) { double r = Math.toRadians(s.yaw()); x = BodyMesher.rotate(x, y, r); z = BodyMesher.rotate(z, y, r); }
        if (s.roll() != 0) { double r = Math.toRadians(s.roll()); x = BodyMesher.rotate(x, z, r); y = BodyMesher.rotate(y, z, r); }
        return new Frame(f.o(), x.normalize(), y.normalize(), z.normalize());
    }

    /**
     * Model-space stretch from a part's Length and Width: length runs along the part's main axis (outward +Y for
     * spikes, fins and mouths, the span +X for wings, along Z for tail tips), width across it.
     */
    public static Vec3 stretch(dev.primordia.core.genome.PartShape s, PartSlot slot, boolean tailEnd) {
        if (s == null || (s.length() == 1 && s.width() == 1)) return ONE;
        double l = s.length(), w = s.width();
        if (tailEnd) return new Vec3(w, w, l);
        if (slot.is(PartSlot.WING)) return new Vec3(l, w, w);
        if (slot.is(PartSlot.MOUTH)) return new Vec3(w, w, l);
        return new Vec3(w, l, w);
    }

    /** Half-thickness of a zero-thickness plane, in blocks (0.01 px, as the style guide allows). */
    static final double PLANE = 0.01 * PX;

    /** A model-space direction in the socket's rig frame (model -Z is the frame's forward). */
    private static Vec3 dir(Frame f, Vec3 v) {
        return f.x().scale(v.x()).add(f.y().scale(v.y())).add(f.z().scale(-v.z()));
    }

    /** Turns a model-space vector by Euler degrees: X, then Y, then Z, right-handed. */
    static Vec3 turn(Vec3 v, Vec3 deg) {
        if (deg.x() != 0) v = BodyMesher.rotate(v, new Vec3(1, 0, 0), Math.toRadians(deg.x()));
        if (deg.y() != 0) v = BodyMesher.rotate(v, new Vec3(0, 1, 0), Math.toRadians(deg.y()));
        if (deg.z() != 0) v = BodyMesher.rotate(v, new Vec3(0, 0, 1), Math.toRadians(deg.z()));
        return v;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
