package dev.primordia.core.breeding;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.wild.WildDesigns;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The hatchery, part one ({@code docs/hatchery.md}): the one part an egg takes from the land round it in the first third
 * of its time. What there is most of the time decides it; two signs that contradict each other cancel out. The part must
 * be one its keeper has found, so finding parts stays the way a body grows.
 */
public enum LandGift {
    /** From snow and ice. */
    FUR("fur", "primordia:body_fur"),
    /** From water. */
    GILLS("gills", "primordia:gill_slits"),
    /** From the dark. They take the place of the eyes it had. */
    NIGHT_EYES("night_eyes", "primordia:eyes_glow"),
    /** From a lightning strike, which settles it at once. */
    SPARK("spark", "primordia:spark_gland");

    /** How far round the egg counts, in blocks: the same as what keeps it warm. */
    public static final int RANGE = 2;
    /** Blocks of snow and ice, or of water, that make a sign of it. */
    public static final int ENOUGH = 4;
    /** The brightest that is still dark, for the sky's light and for that of blocks. */
    public static final int DARK = 3;
    /** How near lightning has to strike, in blocks. */
    public static final int STRIKE_RANGE = 4;

    public final String id;
    public final String part;

    LandGift(String id, String part) {
        this.id = id;
        this.part = part;
    }

    public static Optional<LandGift> byId(String id) {
        for (LandGift g : values()) if (g.id.equals(id)) return Optional.of(g);
        return Optional.empty();
    }

    /** What stands round an egg: blocks of cold and of water, whether something burns there, and whether it is dark. */
    public record Spot(int cold, int water, boolean fire, boolean dark) {
        public boolean isCold() { return cold >= ENOUGH; }
        public boolean isWet() { return water >= ENOUGH; }
        /** Two signs that contradict each other: cold with water, or cold with a fire. */
        public boolean mixed() { return isCold() && (isWet() || fire); }
    }

    /** What this spot gives. The dark counts only where there is no cold or water: deep water and ice caves are dark by themselves. */
    public static Optional<LandGift> of(Spot s) {
        if (s.mixed()) return Optional.empty();
        if (s.isCold()) return Optional.of(FUR);
        if (s.isWet()) return Optional.of(GILLS);
        return s.dark() ? Optional.of(NIGHT_EYES) : Optional.empty();
    }

    /** Whether an egg this far along has had its first third. */
    public static boolean over(int progress) { return progress >= BreedingRules.INCUBATION_TICKS / 3; }

    /** What the egg took: the one seen in more than half of all the looks. {@code seen} counts them by {@link #ordinal}. */
    public static Optional<LandGift> most(int looks, int[] seen) {
        for (LandGift g : values()) if (seen[g.ordinal()] * 2 > looks) return Optional.of(g);
        return Optional.empty();
    }

    /** What becomes of a gift in a body. */
    public enum Fate {
        TAKES,
        /** Its keeper hasn't found the part. */
        UNFOUND,
        /** It has the part, or one that does the same. */
        HAS,
        /** The body would be more than a young creature can be. */
        NO_ROOM
    }

    public Fate fate(Genome body, boolean found, PartLookup parts) {
        PartDefinition def = parts.get(part).orElse(null);
        if (def == null) return Fate.NO_ROOM;
        for (PartPlacement p : body.parts()) {
            if (PartTiers.baseOf(p.partId()).equals(part)) return Fate.HAS;
            PartDefinition worn = parts.get(p.partId()).orElse(null);
            if (worn != null && !def.abilities().isEmpty() && worn.abilities().containsAll(def.abilities())) return Fate.HAS;
        }
        if (!found) return Fate.UNFOUND;
        return WildDesigns.valid(grow(body, def, parts), parts) ? Fate.TAKES : Fate.NO_ROOM;
    }

    /** The body with the gift, and the ids of the eyes it took the place of, in order. */
    public record Given(Genome body, List<String> was) {}

    public Given give(Genome body, PartLookup parts) {
        PartDefinition def = parts.get(part).orElseThrow();
        List<String> was = new ArrayList<>();
        if (def.slot().is(PartSlot.EYES)) for (PartPlacement p : body.parts()) if (isEyes(p, parts)) was.add(p.partId());
        return new Given(grow(body, def, parts), List.copyOf(was));
    }

    private static Genome grow(Genome body, PartDefinition def, PartLookup parts) {
        if (!def.slot().is(PartSlot.EYES) || body.parts().stream().noneMatch(p -> isEyes(p, parts))) return GenomeEdits.addPart(body, def);
        return body.withParts(body.parts().stream().map(p -> isEyes(p, parts) ? withId(p, def.id()) : p).toList());
    }

    private static boolean isEyes(PartPlacement p, PartLookup parts) {
        return parts.get(p.partId()).map(d -> d.slot().is(PartSlot.EYES)).orElse(false);
    }

    private static PartPlacement withId(PartPlacement p, String id) {
        return new PartPlacement(id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape());
    }

    /** The body as its parents gave it, which is what its own young are born with: the land's gift is this one creature's. */
    public Genome without(Genome body, List<String> was) {
        List<PartPlacement> out = new ArrayList<>(body.parts());
        if (was.isEmpty()) {
            for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).partId().equals(part)) {
                out.remove(i);
                break;
            }
        } else {
            int n = 0;
            for (int i = 0; i < out.size() && n < was.size(); i++)
                if (out.get(i).partId().equals(part)) out.set(i, withId(out.get(i), was.get(n++)));
        }
        return body.withParts(out);
    }
}
