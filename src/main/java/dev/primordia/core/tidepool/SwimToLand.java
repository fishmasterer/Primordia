package dev.primordia.core.tidepool;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.progress.Diet;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Crawling out: a full-size Spawnling's swim body becomes its first land body.
 * <ul>
 *   <li>Side fins become a pair of paddle legs where they were; a body without side fins grows a pair of stout legs.</li>
 *   <li>The mouth follows what it ate ({@link FoodLog#diet()}): a swim mouth of that diet is kept, otherwise it is
 *       swapped for the plain mouth of that diet. Diet comes from mouths, so this is how eating sets the diet.</li>
 *   <li>Everything else (tail and back fins, eyes, spikes, quills, spine and paint) carries over.</li>
 * </ul>
 * The result is the founder body of the species from then on (the swimmer was a larva, not the founder).
 */
public final class SwimToLand {
    private SwimToLand() {}

    public static final String PADDLE_LEG = "primordia:leg_paddle", STOUT_LEG = "primordia:leg_stout";

    /** The plain mouth for each diet, used when the swim mouth doesn't match what the Spawnling ate. */
    public static String mouthFor(Diet diet) {
        return switch (diet) {
            case HERBIVORE -> "primordia:mouth_grazer";
            case CARNIVORE -> "primordia:mouth_fangs";
            default -> "primordia:mouth_basic";
        };
    }

    /** Land parts a crawl-out can add that the player may not have unlocked: unlock these with the new body. */
    public static List<String> partsAdded(Genome swim, Genome land) {
        List<String> before = swim.parts().stream().map(PartPlacement::partId).toList();
        return land.parts().stream().map(PartPlacement::partId).filter(id -> !before.contains(id)).distinct().toList();
    }

    /**
     * What a crawl-out kept and changed, for the message that spells it out: side fins that became legs (0 means it
     * grew stout legs), the first mouth before and after (null before if it had none), and how many other parts came
     * across unchanged.
     */
    public record Carried(int finLegs, String mouthBefore, String mouthAfter, int kept) {}

    public static Carried carried(Genome swim, Genome land) {
        int fins = 0, kept = 0;
        String before = null, after = null;
        for (PartPlacement p : swim.parts()) {
            if (p.partId().equals("primordia:fin_side")) fins++;
            else if (before == null && p.partId().startsWith("primordia:mouth_")) before = p.partId();
            else if (!p.partId().startsWith("primordia:mouth_")) kept++;
        }
        for (PartPlacement p : land.parts())
            if (p.partId().startsWith("primordia:mouth_")) { after = p.partId(); break; }
        return new Carried(fins, before, after, kept);
    }

    public static Genome convert(Genome swim, FoodLog food, PartLookup parts) {
        Diet diet = food.diet();
        List<PartPlacement> out = new ArrayList<>();
        boolean legs = false, mouthDone = false;
        for (PartPlacement p : swim.parts()) {
            Optional<PartDefinition> def = parts.get(p.partId());
            PartSlot slot = def.map(PartDefinition::slot).orElse(null);
            if (p.partId().equals("primordia:fin_side")) {
                out.add(new PartPlacement(PADDLE_LEG, clampSeg(p.seg()), 90, Vec3.ZERO, p.scale(), true));
                legs = true;
            } else if (slot != null && slot.is(PartSlot.MOUTH)) {
                if (mouthDone) continue; // one mouth on land: the first one, swapped if its diet is wrong
                boolean matches = def.get().diet() == diet;
                out.add(matches ? p : new PartPlacement(mouthFor(diet), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror()));
                mouthDone = true;
            } else {
                if (slot != null && slot.is(PartSlot.LEG)) legs = true;
                out.add(p);
            }
        }
        if (!mouthDone) out.add(new PartPlacement(mouthFor(diet), 1.0, 0, Vec3.ZERO, 1.0, false));
        if (!legs) {
            out.add(new PartPlacement(STOUT_LEG, 0.3, 90, Vec3.ZERO, 0.8, true));
            out.add(new PartPlacement(STOUT_LEG, 0.7, 90, Vec3.ZERO, 0.8, true));
        }
        return new Genome(swim.format(), swim.id(), swim.name(), swim.author(), swim.segments(), swim.spineLength(),
                out, swim.paint(), swim.generation() + 1, swim.dnaSpent(), swim.build());
    }

    /** Legs at the very ends of the spine look wrong; keep them on the body. */
    private static double clampSeg(double seg) {
        return Math.max(0.2, Math.min(0.8, seg));
    }
}
