package dev.primordia.core.editor;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.EditorGeometry;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.OrganSeat;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * What dragging a part in the creature editor does to its placement, worked out from how the last frame was drawn, so a
 * part always goes where the mouse is on the body the player sees: the plain one or any sculpted one. Pure maths, so
 * it is unit tested.
 */
public final class PartDrag {
    private PartDrag() {}

    /** A mouth or a middle eye this near the head's middle line, in blocks, clicks onto it. */
    static final double MIDDLE_SNAP = 0.04;

    /** An organ this near the middle line, in blocks, sits on it, alone; farther out it has a twin on the other side. */
    private static final double ONE_MIDDLE = 0.1;

    /** How the part follows a drag; {@link CreatureLook.Hold#SURFACE} when it isn't drawn from art. */
    public static CreatureLook.Hold hold(BodyMesher.Built drawn, int part) {
        List<CreatureLook.Mount> at = mounts(drawn, part);
        return at.isEmpty() ? CreatureLook.Hold.SURFACE : at.get(0).hold();
    }

    /** Where each copy of a part is mounted, empty if it isn't drawn from art. */
    public static List<CreatureLook.Mount> mounts(BodyMesher.Built drawn, int part) {
        return drawn == null || drawn.mesh() == null ? List.of() : drawn.mesh().mounts().getOrDefault(part, List.of());
    }

    /** -2 for nothing, -1 for the body, otherwise the index of the part the hit box belongs to. */
    public static int ownerOf(EditorGeometry.Hit hit, BodyMesher.Built drawn) {
        return hit == null ? -2 : hit.box() < drawn.owners().size() ? drawn.owners().get(hit.box()) : -1;
    }

    /**
     * Which copy of a mirrored part a box belongs to: 0 for its own side, 1 for the mirrored one. A part's copies are drawn
     * one after the other with the same boxes each; an eye part can have several on a side.
     */
    public static int copyOf(BodyMesher.Built drawn, int box, int instances) {
        if (instances < 2) return 0;
        int owner = drawn.owners().get(box), before = 0, all = 0;
        for (int i = 0; i < drawn.owners().size(); i++) {
            if (drawn.owners().get(i) != owner) continue;
            if (i < box) before++;
            all++;
        }
        List<CreatureLook.Mount> at = mounts(drawn, owner);
        int copies = at.isEmpty() || all % at.size() != 0 ? instances : at.size();
        int k = Math.min(copies - 1, before / Math.max(1, all / copies));
        return copies == instances ? k : at.get(k).side() < 0 ? 1 : 0;
    }

    /**
     * The part as a player takes it in hand. A sculpted body draws a species' eyes and mouth at its skull's size, whatever
     * their own; from the first edit they are drawn at their own, which starts from what is on screen.
     */
    public static PartPlacement inHand(PartPlacement p, PartSlot slot, boolean sculpted) {
        if (p.inHand() || !sculpted || !slot.is(PartSlot.EYES) && !slot.is(PartSlot.MOUTH)) return p;
        return GenomeEdits.withScale(p, 1).withOffset(PartPlacement.IN_HAND);
    }

    /** The offset kept inside what a save accepts, and never quite nothing, so the part stays in hand. */
    public static PartPlacement withOffset(PartPlacement p, Vec3 offset) {
        double max = GenomeValidator.MAX_OFFSET - 1e-3, len = offset.length();
        if (len > max) offset = offset.scale(max / len);
        return p.withOffset(offset.length() < 1e-4 ? PartPlacement.IN_HAND : offset);
    }

    /**
     * The placement that puts the dragged part under the mouse ray.
     *
     * @param bodyBoxes how many of the drawn boxes, from the first, are the body
     * @param sculpted  whether the creature wears a sculpted body
     * @param oneSide   keep it on one side instead of mirroring it
     */
    public static PartPlacement to(BodyMesher.Built drawn, int bodyBoxes, List<Vec3> spine, int part, PartPlacement p, PartSlot slot,
                                   boolean sculpted, Vec3 origin, Vec3 dir, boolean oneSide) {
        CreatureLook.Hold hold = hold(drawn, part);
        if (hold == CreatureLook.Hold.FIXED) return p;
        List<OrientedBox> body = drawn.boxes().subList(0, Math.min(bodyBoxes, drawn.boxes().size()));
        if (hold == CreatureLook.Hold.ANYWHERE) return anywhere(drawn, body, spine, part, p, origin, dir, oneSide);
        if (hold == CreatureLook.Hold.SOCKET) return fromSocket(drawn, body, part, inHand(p, slot, sculpted), slot, origin, dir, oneSide);

        CreatureLook.Mesh mesh = drawn.mesh();
        boolean rides = slot.is(PartSlot.EYES) || slot.is(PartSlot.DETAIL) || slot.is(PartSlot.BODY);
        if (!rides && mesh != null) {
            // Limbs, wings and fins don't go on the head, so a head in front of them doesn't catch the drag.
            body = new ArrayList<>(body);
            body.subList(mesh.headFrom(), mesh.headTo()).clear();
        }
        List<Vec3> back = mesh == null || mesh.throat() == null ? spine : trunk(spine);
        EditorGeometry.Hit hit = EditorGeometry.raycast(origin, dir, body);
        if (rides && hit != null && mesh != null && hit.box() >= mesh.headFrom() && hit.box() < mesh.headTo() && overhangs(hit.point(), mesh)) {
            // A crest or a plume that streams back over the shoulders is no place on the head: the drag goes to the body under it.
            body = new ArrayList<>(body);
            body.subList(mesh.headFrom(), mesh.headTo()).clear();
            return EditorGeometry.moveTo(p, slot, onBody(under(origin, dir, body, back), spine, back), oneSide);
        }
        if (rides && hit != null && mesh != null && hit.box() >= mesh.headFrom() && hit.box() < mesh.headTo()) {
            // On the head: horns and frills go over the head's own surface, and eyes back into the face.
            EditorGeometry.Surface surf = EditorGeometry.onHead(hit.point(), mesh.headBox(), slot);
            if (!slot.is(PartSlot.EYES)) return EditorGeometry.moveTo(p, slot, surf, oneSide);
            return new PartPlacement(p.partId(), surf.seg(), surf.angleDeg() > 180 && !oneSide ? 360 - surf.angleDeg() : surf.angleDeg(),
                    p.offset(), p.scale(), !oneSide, p.shape());
        }
        // A neck of its own is bent and held its own way: how far up it a spot is, the neck says.
        if (rides && hit != null && mesh != null && mesh.throat() != null && hit.box() >= mesh.throat().from() && hit.box() < mesh.throat().to()) {
            EditorGeometry.Surface on = mesh.throat().at().apply(hit.point());
            if (on != null) return EditorGeometry.moveTo(p, slot, on, oneSide);
            // The end of a mane that stands over the back: the drag goes to the body under it, as with a crest.
            body = new ArrayList<>(body);
            body.subList(mesh.throat().from(), mesh.headTo()).clear();
            return EditorGeometry.moveTo(p, slot, onBody(under(origin, dir, body, back), spine, back), oneSide);
        }
        // Off the body the part keeps following: aim at the spine point nearest the mouse ray.
        Vec3 point = hit != null ? hit.point() : EditorGeometry.nearestOnRay(origin, dir, spine);
        return EditorGeometry.moveTo(p, slot, hit == null ? EditorGeometry.surfaceAt(point, spine) : onBody(point, spine, back), oneSide);
    }

    /** Where a spot on the body is: along the spine or along the trunk, whichever has it further back. */
    private static EditorGeometry.Surface onBody(Vec3 point, List<Vec3> spine, List<Vec3> trunk) {
        EditorGeometry.Surface a = EditorGeometry.surfaceAt(point, spine), b = EditorGeometry.surfaceAt(point, trunk);
        return b.seg() < a.seg() ? b : a;
    }

    /** The spine as if it ran straight on from the shoulders: what is on the back belongs to the back, though a steep neck may be nearer. */
    private static List<Vec3> trunk(List<Vec3> spine) {
        int last = spine.size() - 1, from = (int) Math.round(CreatureRig.NECK_FROM * last);
        List<Vec3> out = new ArrayList<>(spine.subList(0, from + 1));
        Vec3 step = spine.get(from).sub(spine.get(from - 1));
        for (int i = from + 1; i <= last; i++) out.add(out.get(i - 1).add(step));
        return out;
    }

    /** An organ on whatever is under the mouse: the body, the head, the tail or a limb. It keeps to the middle line where it is near it. */
    private static PartPlacement anywhere(BodyMesher.Built drawn, List<OrientedBox> body, List<Vec3> spine, int part, PartPlacement p,
                                          Vec3 origin, Vec3 dir, boolean oneSide) {
        List<OrientedBox> on = new ArrayList<>(body);
        List<Integer> which = new ArrayList<>();
        for (int i = 0; i < body.size(); i++) which.add(i);
        for (int i = body.size(); i < drawn.boxes().size() && i < drawn.owners().size(); i++) {
            if (drawn.owners().get(i) == part) continue;
            on.add(drawn.boxes().get(i));
            which.add(i);
        }
        EditorGeometry.Hit hit = EditorGeometry.raycast(origin, dir, on);
        Vec3 point = hit != null ? hit.point() : EditorGeometry.nearestOnRay(origin, dir, spine);
        if (hit != null && drawn.mesh().rest() != null) {
            // The place is kept as it is on the body at rest: the tail that is drawn now sways, and the legs may be walking.
            point = drawn.mesh().rest().at(drawn.boxes(), drawn.owners(), which.get(hit.box()), point);
            spine = drawn.mesh().rest().spine();
        }
        EditorGeometry.Surface at = EditorGeometry.surfaceAt(point, spine);
        int last = spine.size() - 1, i = (int) Math.min(last - 1, at.seg() * last);
        Vec3 a = spine.get(i), b = spine.get(i + 1), middle = a.add(b.sub(a).scale(at.seg() * last - i)), ahead = b.sub(a).normalize();
        double turn = at.angleDeg(), side = Math.sin(Math.toRadians(turn)) * point.distanceTo(middle);
        // Not off the side of a thin tail or a snout, all of which is near the middle: put there, it stays there.
        boolean one = Math.abs(side) <= ONE_MIDDLE && (hit == null || Math.abs(out(on.get(hit.box()), hit.point()).x()) < 0.7);
        if (one) turn = Math.cos(Math.toRadians(turn)) >= 0 ? 0 : 180;
        PartPlacement placed = new PartPlacement(p.partId(), at.seg(), !one && !oneSide && turn > 180 ? 360 - turn : turn, p.offset(), p.scale(), !one && !oneSide, p.shape());
        // Off the body it follows along the hide nearest the mouse; how far out that is, the look finds.
        return withOffset(placed, OrganSeat.offset(point, middle, BodyMesher.radialDir(ahead, turn), ahead));
    }

    /** The way the face of a box looks that a point on it is on. */
    private static Vec3 out(OrientedBox b, Vec3 p) {
        Vec3 d = p.sub(b.center());
        double x = d.dot(b.ax()) / b.hx(), y = d.dot(b.ay()) / b.hy(), z = d.dot(b.az()) / b.hz();
        double ox = Math.abs(x), oy = Math.abs(y), oz = Math.abs(z);
        return ox >= oy && ox >= oz ? b.ax().scale(Math.signum(x)) : oy >= oz ? b.ay().scale(Math.signum(y)) : b.az().scale(Math.signum(z));
    }

    /** Whether a point on the head's art is well behind the skull itself. */
    private static boolean overhangs(Vec3 point, CreatureLook.Mesh mesh) {
        return point.sub(mesh.head().o()).dot(mesh.head().z()) < -1.5 * mesh.headHalfL();
    }

    private static Vec3 under(Vec3 origin, Vec3 dir, List<OrientedBox> body, List<Vec3> spine) {
        EditorGeometry.Hit hit = EditorGeometry.raycast(origin, dir, body);
        return hit != null ? hit.point() : EditorGeometry.nearestOnRay(origin, dir, spine);
    }

    /** Eyes and mouths over the head, and arms over a body that draws their shoulder, by the offset from the place it gives them. */
    private static PartPlacement fromSocket(BodyMesher.Built drawn, List<OrientedBox> body, int part, PartPlacement p, PartSlot slot,
                                            Vec3 origin, Vec3 dir, boolean oneSide) {
        CreatureLook.Mesh mesh = drawn.mesh();
        boolean face = slot.is(PartSlot.EYES) || slot.is(PartSlot.MOUTH);
        EditorGeometry.Hit hit = EditorGeometry.raycast(origin, dir, face ? body.subList(mesh.headFrom(), mesh.headTo()) : body);
        List<CreatureLook.Mount> mounts = mounts(drawn, part);
        // Beside the head (or body) the part follows along its edge.
        Vec3 point = hit != null ? hit.point() : nearest(origin, dir, face ? mesh.head().o() : mounts.get(0).drawn());
        // The copy on the side the mouse is on is the one being dragged.
        CreatureLook.Mount held = mounts.get(0);
        for (CreatureLook.Mount m : mounts) if (m.at().o().distanceTo(point) < held.at().o().distanceTo(point)) held = m;
        Vec3 offset = held.offsetTo(point);
        if (slot.is(PartSlot.MOUTH)) {
            // A mouth faces forward, so it slides over the front of the face and stays in it.
            offset = new Vec3(Math.abs(offset.x()) < MIDDLE_SNAP ? 0 : offset.x(), offset.y(), 0);
        }
        PartPlacement placed = withOffset(p, offset);
        // Alt leaves the one eye or arm that is being dragged.
        double sin = Math.sin(Math.toRadians(p.angleDeg()));
        if (!slot.is(PartSlot.MOUTH) && oneSide && p.mirror() && Math.abs(sin) >= 0.2) {
            double angle = held.side() < 0 == sin >= 0 ? 360 - p.angleDeg() : p.angleDeg();
            placed = new PartPlacement(p.partId(), p.seg(), angle, placed.offset(), p.scale(), false, p.shape());
        }
        return placed;
    }

    /** The point on a ray nearest {@code to}. */
    private static Vec3 nearest(Vec3 origin, Vec3 dir, Vec3 to) {
        return origin.add(dir.scale(Math.max(0, to.sub(origin).dot(dir))));
    }
}
