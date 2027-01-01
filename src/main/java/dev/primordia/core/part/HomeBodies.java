package dev.primordia.core.part;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.List;

/**
 * The sculpted home bodies (kit_home_*, drawn for the wild in core/wild) as a choice in the editor: free for
 * every creature from the start, one at a time, sized to the creature's own spine the way the wild's are. The
 * mouth and eyes sit on the body's sockets; legs and the rest attach by the genome as ever.
 */
public final class HomeBodies {
    private HomeBodies() {}

    /** Every home body, plan by plan: each plan's own, then its second. */
    public static final List<String> ALL;
    static {
        List<String> all = new ArrayList<>();
        for (BodyPlan plan : BodyPlan.ALL.subList(0, BodyPlan.FIRST)) all.addAll(WildDesigns.kitsOf(plan));
        ALL = List.copyOf(all);
    }

    /** Whether a part id is a home body: free to wear, never found or bought. */
    public static boolean isHome(String partId) {
        return partId != null && partId.contains(":kit_home_");
    }

    /** The home body a genome wears, or null for the classic built body. */
    public static String worn(Genome g) {
        for (PartPlacement p : g.parts()) if (isHome(p.partId())) return p.partId();
        return null;
    }

    /** The sculpted body a genome wears, a home one or one from another planet, or null for the classic built body. */
    public static String body(Genome g) {
        for (PartPlacement p : g.parts()) if (dev.primordia.core.look.BodyKit.is(p.partId())) return p.partId();
        return null;
    }

    /** The plan a home body was drawn for, or null. */
    static BodyPlan planOf(String kitId) {
        for (BodyPlan plan : BodyPlan.ALL) if (WildDesigns.kitsOf(plan).contains(kitId)) return plan;
        return null;
    }

    /**
     * {@code g} wearing {@code kitId} in place of any sculpted body it wore (null: back to the classic built body).
     * Wearing one takes off body coats, shells and ears, which have nothing to sit on.
     * A home body is sized to the spine as the wild's are: length against the plan's, girth against its thickest point.
     */
    public static Genome wear(Genome g, String kitId, PartLookup lookup) {
        BodyPlan plan = kitId == null ? null : planOf(kitId);
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            if (dev.primordia.core.look.BodyKit.is(p.partId())) continue;
            // As on the wild's sculpted bodies (WildDesigns.sculpted): coats, shells and box shapes for the torso,
            // and ears, have nothing to sit on, so they come off. Undo puts them back.
            if (kitId != null && (p.partId().contains(":ears_")
                    || lookup.get(p.partId()).map(d -> d.slot().is(PartSlot.BODY)).orElse(false))) continue;
            parts.add(p);
        }
        if (plan != null) parts.add(sized(g, kitId, plan));
        else if (kitId != null) parts.add(new PartPlacement(kitId, 0.5, 0, Vec3.ZERO, 1, false));
        return g.withParts(parts);
    }

    /** The home body's placement at the size of {@code g}'s spine. */
    private static PartPlacement sized(Genome g, String kitId, BodyPlan plan) {
        double length = (plan.minLength() + plan.maxLength()) / 2, radius = 0;
        for (double r : plan.radii()) radius = Math.max(radius, r);
        double size = Math.max(0.5, Math.min(1.5, g.spineLength() / length));
        double wide = Math.max(PartShape.MIN_WIDTH, Math.min(PartShape.MAX_WIDTH, g.maxRadius() / radius / size));
        return new PartPlacement(kitId, 0.5, 0, Vec3.ZERO, size, false, PartShape.DEFAULT.withWidth(wide));
    }

    /** {@code g} with the home body it wears sized to its spine again, after the length or girth changed; itself without one. */
    public static Genome refit(Genome g) {
        String kitId = worn(g);
        BodyPlan plan = kitId == null ? null : planOf(kitId);
        if (plan == null) return g;
        List<PartPlacement> parts = new ArrayList<>(g.parts());
        parts.replaceAll(p -> p.partId().equals(kitId) ? sized(g, kitId, plan) : p);
        return g.withParts(parts);
    }
}
