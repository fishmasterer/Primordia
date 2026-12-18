package dev.primordia.core.part;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What a body earns from how it is built, on top of the stats its parts bring: the shape of the torso, how the
 * legs are sculpted, and where armour sits. This is what makes placement and sculpting matter in the
 * editor. Every trait is small and most are a trade, and a body left at its defaults earns none, so nothing
 * changes for a creature until its player shapes it on purpose.
 *
 * <p>Derived from the genome every time, like all stats; never stored.
 */
public final class BodyTraits {
    private BodyTraits() {}

    public enum Trait {
        /** A thick torso: tougher, slower. */
        BULKY(new Stats(3, -0.01, 0, 0, 0, 0)),
        /** A thin torso: quicker, frailer. */
        SLENDER(new Stats(-2, 0.01, 0, 0, 0, 0)),
        /** Legs sculpted long: a longer stride, a little less sturdy. */
        LONG_LEGGED(new Stats(0, 0.015, 0, -1, 0, 0.03)),
        /** Legs sculpted short and thick: planted and hard to hurt, a shorter hop. */
        STOCKY(new Stats(2, 0, 0, 1, 0, -0.03)),
        /** Two or more armour parts along the top of the back. */
        ARMOURED_BACK(new Stats(0, 0, 0, 1, 0, 0));

        public final Stats bonus;

        Trait(Stats bonus) { this.bonus = bonus; }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** The widest the torso can be before it counts as bulky, and the thinnest before slender (body radius, blocks). */
    public static final double BULKY_RADIUS = 0.52, SLENDER_RADIUS = 0.22;
    /** Average leg length (scale times sculpted length) from which legs count as long, and up to which as short. */
    public static final double LONG_LEGS = 1.25, SHORT_LEGS = 0.8;
    /** Short legs also have to be this thick, on average, to be stocky. */
    public static final double STOCKY_WIDTH = 1.2;
    /** Armour within this many degrees of the top centre line is on the back. */
    public static final double BACK_DEG = 45;

    /** The traits a body has earned, in {@link Trait} order. */
    public static Set<Trait> of(Genome g, PartLookup parts) {
        Set<Trait> out = EnumSet.noneOf(Trait.class);
        double radius = g.maxRadius();
        if (radius >= BULKY_RADIUS) out.add(Trait.BULKY);
        else if (radius > 0 && radius <= SLENDER_RADIUS) out.add(Trait.SLENDER);

        List<PartPlacement> legs = new ArrayList<>();
        int backArmour = 0;
        for (PartPlacement p : g.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null) continue;
            if (def.slot().is(PartSlot.LEG)) legs.add(p);
            boolean onBack = Math.min(p.angleDeg(), 360 - p.angleDeg()) <= BACK_DEG;
            if (def.stats().defence() > 0 && onBack && !def.slot().is(PartSlot.LEG) && !def.slot().is(PartSlot.MOUTH)) backArmour += p.instances();
        }
        if (!legs.isEmpty()) {
            double length = 0, width = 0;
            int n = 0;
            for (PartPlacement p : legs) {
                length += p.reachScale() * p.instances();
                width += p.shape().width() * p.instances();
                n += p.instances();
            }
            length /= n;
            width /= n;
            if (length >= LONG_LEGS) out.add(Trait.LONG_LEGGED);
            else if (length <= SHORT_LEGS && width >= STOCKY_WIDTH) out.add(Trait.STOCKY);
        }
        if (backArmour >= 2) out.add(Trait.ARMOURED_BACK);
        return out;
    }

    /** The traits' stats added up. */
    public static Stats bonus(Set<Trait> traits) {
        Stats total = Stats.ZERO;
        for (Trait t : traits) total = total.plus(t.bonus);
        return total;
    }
}
