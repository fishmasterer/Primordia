package dev.primordia.neoforge.client.editor;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.editor.Clearance;
import dev.primordia.core.editor.NoClip;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.part.PartSlot;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.look.CreatureLooks;
import net.minecraft.Util;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The editor's No clipping switch: hands what the player does with a part to {@link NoClip}, and finds out what lies in what on
 * the creature as it is. The switch is kept with the player's settings, so it is as they left it.
 */
final class EditorRoom {
    /** The edit of one part under way, and the draft and part it is for: anything else changing the draft ends it. */
    private NoClip room;
    private Genome of;
    private int part = -1;
    private String own, worn;

    /** What the drag under way is measured against: the creature stands still for it, so its ways don't shake the part. */
    private Matrix4f back;
    private BodyMesher.Built drawn;
    private List<Vec3> spine;
    private int bodyBoxes;
    private double scale, fromX, fromY;
    private boolean oneSide;
    private PartPlacement held;

    static boolean on() { return PrimordiaConfig.get(PrimordiaClientConfig.NO_CLIPPING); }

    static void set(boolean on) {
        PrimordiaClientConfig.NO_CLIPPING.set(on);
        PrimordiaClientConfig.NO_CLIPPING.save();
    }

    /** The edit is over: the next one looks at the creature anew. */
    void done() {
        room = null;
        back = null;
        against = NoClip.NOTHING;
    }

    /** Ready to keep part {@code i} of the draft clear; false if the creature isn't drawn from art. */
    boolean ready(Genome draft, Genome dressed, int i) {
        if (room != null && of == draft && part == i) return true;
        done();
        CreatureRig rig = new CreatureRig(dressed, WeaponDrawing.PARTS);
        CreatureLook look = CreatureLooks.get(dressed, rig).look();
        if (look == null || i < 0 || i >= dressed.parts().size()) return false;
        room = new NoClip(dressed, WeaponDrawing.PARTS, rig, look, i);
        of = draft;
        part = i;
        own = draft.parts().get(i).partId();
        worn = dressed.parts().get(i).partId();
        return true;
    }

    /** The part is new and has no place yet. */
    void fresh() { room.fresh(); }

    /** The draft with the part where it has been put: the edit goes on from it. */
    Genome with(Genome draft, PartPlacement p) { return of = dev.primordia.core.genome.GenomeEdits.setPart(draft, part, p); }

    private static PartPlacement named(PartPlacement p, String id) {
        return p.partId().equals(id) ? p : new PartPlacement(id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape());
    }

    /** As near to what was asked as there is room for: a size, a turn, a slider. */
    PartPlacement toward(PartPlacement asked) {
        PartPlacement p = named(room.toward(named(asked, worn)), own);
        against = room.against();
        return p;
    }

    /** The nearest clear place to one. */
    PartPlacement settle(PartPlacement wish) { return named(room.settle(named(wish, worn)), own); }

    /** Whether the part lies in something where it would be. */
    boolean troubled(PartPlacement p) { return room.trouble(named(p, worn)) > 0; }

    boolean homeless() { return room != null && room.homeless(); }

    /** What is in the way of what the player last asked for ({@link NoClip#against}). */
    int against() { return against; }

    private int against = NoClip.NOTHING;

    // ---- dragging ---------------------------------------------------------------------------------------------------------

    /** How a drag guides a part it has put under the mouse, or null for as it is. */
    interface Guide { PartPlacement to(PartPlacement p); }

    /** Notes how everything stands as a drag begins, or again when it is to be on one side only from here on. */
    void hold(Matrix4f view, double scale, BodyMesher.Built drawn, int bodyBoxes, List<Vec3> spine, PartPlacement held, boolean oneSide, double x, double y) {
        if (back != null && this.oneSide == oneSide && !leg()) return;
        if (back == null || this.oneSide != oneSide) {
            fromX = x;
            fromY = y;
            this.scale = Math.max(1e-3, scale);
            this.held = held;
            this.oneSide = oneSide;
        }
        // A leg lifts the body as it goes, so it is measured on the creature as it stands now.
        back = new Matrix4f(view).invert();
        this.drawn = drawn;
        this.bodyBoxes = bodyBoxes;
        this.spine = spine;
    }

    private boolean leg() { return WeaponDrawing.PARTS.get(worn).map(d -> d.slot().is(PartSlot.LEG)).orElse(false); }

    /** Whether the way the part is held differs from a drag that is on one side only. */
    boolean turns(boolean oneSide) { return back != null && this.oneSide != oneSide; }

    /** Drags the part to the mouse, at a point of the screen. */
    PartPlacement drag(double x, double y, PartSlot slot, boolean sculpted, Guide guide) {
        NoClip.Spot spot = (bx, by) -> {
            float sx = (float) (fromX + bx * scale), sy = (float) (fromY + by * scale);
            Vector3f near = back.transformPosition(new Vector3f(sx, sy, 1000)), far = back.transformPosition(new Vector3f(sx, sy, -1000));
            Vec3 o = new Vec3(near.x, near.y, near.z);
            return named(PartDrag.to(drawn, bodyBoxes, spine, part, held, slot, sculpted, o, new Vec3(far.x, far.y, far.z).sub(o).normalize(), oneSide), worn);
        };
        double bx = (x - fromX) / scale, by = (y - fromY) / scale;
        PartPlacement guided = guide == null ? null : guide.to(named(spot.at(bx, by), own));
        PartPlacement p = named(room.drag(bx, by, spot, guided == null ? null : named(guided, worn)), own);
        against = room.against();
        return p;
    }

    /** Whether the last drag has more to look at if it is asked again. */
    boolean more() { return room != null && back != null && room.more(); }

    // ---- what lies in what already ------------------------------------------------------------------------------------------

    private Genome lookedAt;
    private CompletableFuture<List<Clearance.Clash>> looking;
    private Set<Integer> tangled = Set.of();
    private CompletableFuture<Genome> clearing;
    private Genome clearingOf;

    /** The parts of the draft that lie in something, found beside the game's own work: it takes a few frames after a change. */
    Set<Integer> tangled(Genome draft, Genome dressed) {
        if (looking != null && looking.isDone()) {
            Set<Integer> found = new HashSet<>();
            if (!looking.isCompletedExceptionally()) for (Clearance.Clash c : looking.join()) {
                found.add(c.part());
                if (c.other() >= 0) found.add(c.other());
            }
            tangled = found;
            looking = null;
        }
        if (looking == null && lookedAt != draft) {
            lookedAt = draft;
            CreatureRig rig = new CreatureRig(dressed, WeaponDrawing.PARTS);
            CreatureLook look = CreatureLooks.get(dressed, rig).look();
            if (look == null) tangled = Set.of();
            else looking = CompletableFuture.supplyAsync(() -> Clearance.clashes(dressed, WeaponDrawing.PARTS, rig, look), Util.backgroundExecutor());
        }
        return tangled;
    }

    /** Begins to move the parts that lie in something clear. */
    void untangle(Genome draft, Genome dressed) {
        if (clearing != null) return;
        CreatureLook look = CreatureLooks.get(dressed, new CreatureRig(dressed, WeaponDrawing.PARTS)).look();
        if (look == null) return;
        clearingOf = draft;
        clearing = CompletableFuture.supplyAsync(() -> NoClip.untangle(dressed, WeaponDrawing.PARTS, look), Util.backgroundExecutor());
    }

    boolean clearing() { return clearing != null; }

    /** The draft with its parts moved clear, once that is done and if nothing else has changed since; else null. */
    Genome untangled(Genome draft) {
        if (clearing == null || !clearing.isDone()) return null;
        Genome done = clearing.isCompletedExceptionally() ? null : clearing.join();
        clearing = null;
        if (done == null || clearingOf != draft) return null;
        List<PartPlacement> parts = new java.util.ArrayList<>();
        for (int i = 0; i < draft.parts().size(); i++) parts.add(named(done.parts().get(i), draft.parts().get(i).partId()));
        return parts.equals(draft.parts()) ? draft : draft.withParts(parts);
    }
}
