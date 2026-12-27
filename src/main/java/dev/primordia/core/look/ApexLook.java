package dev.primordia.core.look;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;

/**
 * An apex's sculpted look: a {@link BodyKit} whose id starts with {@code kit_apex_} (drawn by tools/art/redesign/apex_*.py),
 * named in its design file's {@code "body"} line. It is only a look. It has no part file, so nobody can find it, wear it
 * or inherit it, and it adds nothing to a fight. The parts the design lists still give the apex its moves, its stats and
 * what its remains hold, but the sculpture has its own horns, plates and teeth, so those parts aren't drawn over it. Its
 * legs and arms are drawn with {@code leg_apex_<name>} and {@code arm_apex_<name>}; without the latter it has no arms to see.
 */
public final class ApexLook {
    private ApexLook() {}

    private static final String BODY = "primordia:" + BodyKit.PREFIX + "apex_";

    /** The body part id for a design's {@code "body"} name. */
    public static String body(String name) { return BODY + name; }

    /** Whether a part id is an apex's sculpted body. */
    public static boolean is(String partId) { return partId != null && partId.startsWith(BODY); }

    /** The name of the apex body a genome wears, or null. */
    public static String of(Genome g) {
        for (PartPlacement p : g.parts()) if (is(p.partId())) return p.partId().substring(BODY.length());
        return null;
    }

    /** The genome without its sculpture: only real parts, for whatever judges a body by them. */
    public static Genome bare(Genome g) { return g.withParts(g.parts().stream().filter(p -> !is(p.partId())).toList()); }

    /** Whether the sculpture stands in for this part's own art. */
    public static boolean covers(PartDefinition def) { return !def.slot().is(PartSlot.LEG) && !def.slot().is(PartSlot.ARM); }

    /** The id of the art a leg or an arm is drawn with on this body. */
    public static String limb(String name, PartDefinition def) {
        return "primordia:" + (def.slot().is(PartSlot.LEG) ? "leg" : "arm") + "_apex_" + name;
    }
}
