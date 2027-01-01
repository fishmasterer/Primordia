package dev.primordia.core.body;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * The two ends of a body, cut from its own model for {@link BodyBar}: its head with all that grows there, and what its tail ends in.
 * Seen from the side, in blocks: z ahead and y up.
 *
 * @param joint where the head meets the neck, and the tail's end its tail
 * @param reach the most it is seen to take up either way
 */
public record BodyEnds(List<OrientedBox> boxes, Vec3 joint, double wide, double high) {
    /** How far along the spine a part has to sit to belong to the head, or at the most to the tail's end. */
    private static final double HEAD = 0.84, TAIL = 0.09;

    public static BodyEnds head(Genome g, PartLookup parts, CreatureLook.Mesh mesh) {
        List<OrientedBox> own = new ArrayList<>(), skull = new ArrayList<>();
        int[] range = mesh.wear() == null ? new int[]{0, 0} : mesh.wear().head();
        for (int i = 0; i < mesh.boxes().size(); i++) {
            boolean head = i >= range[0] && i < range[1];
            if (head) skull.add(mesh.boxes().get(i));
            if (head || grows(g, parts, mesh, i, true)) own.add(mesh.boxes().get(i));
        }
        double[] s = span(skull.isEmpty() ? own : skull);
        double near = 0.55 * Math.max(s[1] - s[0], s[3] - s[2]);
        own.removeIf(b -> !skull.contains(b) && b.center().z() < s[2] - near); // what stands on the shoulders is no part of it
        return of(own, new Vec3(0, s[0] + (s[1] - s[0]) * 0.42, s[2] + (s[3] - s[2]) * 0.12));
    }

    /** What the tail ends in: a club, a blade, a fin. Nothing for most bodies. */
    public static BodyEnds tail(Genome g, PartLookup parts, CreatureLook.Mesh mesh) {
        List<OrientedBox> own = new ArrayList<>();
        for (int i = 0; i < mesh.boxes().size(); i++) if (grows(g, parts, mesh, i, false)) own.add(mesh.boxes().get(i));
        double[] s = span(own);
        return of(own, new Vec3(0, (s[0] + s[1]) / 2, s[3]));
    }

    private static BodyEnds of(List<OrientedBox> own, Vec3 joint) {
        double[] s = span(own);
        return new BodyEnds(List.copyOf(own), joint, s[3] - s[2], s[1] - s[0]);
    }

    private static boolean grows(Genome g, PartLookup parts, CreatureLook.Mesh mesh, int box, boolean head) {
        int owner = box < mesh.owners().size() ? mesh.owners().get(box) : -1;
        if (owner < 0 || owner >= g.parts().size()) return false;
        PartPlacement p = g.parts().get(owner);
        PartSlot slot = parts.get(p.partId()).map(PartDefinition::slot).orElse(null);
        if (slot == null || slot.is(PartSlot.LEG) || slot.is(PartSlot.ARM) || slot.is(PartSlot.WING) || slot.is(PartSlot.BODY)) return false;
        return head ? slot.is(PartSlot.MOUTH) || slot.is(PartSlot.EYES) || p.seg() >= HEAD : p.seg() <= TAIL;
    }

    /** The lowest and highest y, and the same for z. */
    private static double[] span(List<OrientedBox> of) {
        if (of.isEmpty()) return new double[4];
        double[] s = {1e9, -1e9, 1e9, -1e9};
        for (OrientedBox b : of) for (int i = 0; i < 8; i++) {
            Vec3 c = b.corner(i);
            s[0] = Math.min(s[0], c.y());
            s[1] = Math.max(s[1], c.y());
            s[2] = Math.min(s[2], c.z());
            s[3] = Math.max(s[3], c.z());
        }
        return s;
    }
}
