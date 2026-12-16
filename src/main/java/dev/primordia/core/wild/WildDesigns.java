package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.GenomeValidator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Generates the designs of wild creatures. A biome's wild life is built from the starter parts plus the parts
 * native to that biome (the ones its fossils hold), so badlands creatures carry crusher mouths and befriending
 * them is another way to get those parts.
 */
public final class WildDesigns {
    private WildDesigns() {}

    /** Author id of wild designs. */
    public static final UUID WILD = new UUID(0, 0);

    private static final String[] NAME_START = {"Mur", "Tak", "Os", "Vel", "Quor", "Bra", "Ny", "Fen", "Gor", "Lum", "Skr", "Ash"};
    private static final String[] NAME_END = {"kin", "ra", "lop", "dax", "mel", "ith", "or", "uff", "ble", "ix", "a", "on"};

    /**
     * @param common parts every biome can use (starter parts)
     * @param nativeParts parts native to the biome where it spawns; preferred when present
     */
    /** Legs with at least this much defence (armoured legs) come as a single pair on a wild creature. */
    static final double ARMOURED_LEG_DEFENCE = 2;

    public static Genome generate(RandomGenerator rng, List<PartDefinition> common, List<PartDefinition> nativeParts,
                                  PartLookup lookup) {
        List<PartDefinition> pool = new ArrayList<>(common);
        for (PartDefinition d : nativeParts) if (!pool.contains(d)) pool.add(d);
        pool.sort(Comparator.comparing(PartDefinition::id)); // same seed, same creature

        double length = 0.9 + rng.nextDouble() * 1.0;
        double mid = 0.3 + rng.nextDouble() * 0.2;
        Genome g = new Genome(Genome.CURRENT_FORMAT, new UUID(rng.nextLong(), rng.nextLong()), name(rng), WILD,
                List.of(new SpineSegment(0, 0.18 + rng.nextDouble() * 0.1, 0), new SpineSegment(0.5, mid, -5 + rng.nextDouble() * 10),
                        new SpineSegment(1, 0.18 + rng.nextDouble() * 0.12, rng.nextDouble() * 15)),
                length, List.of(), paint(rng), 1, 0);

        // Legs: one, two or three pairs, or none for a swimmer when a fin is native here.
        PartDefinition fin = pick(rng, nativeParts, PartSlot.FIN);
        PartDefinition leg = prefer(rng, nativeParts, pool, PartSlot.LEG);
        boolean swimmer = fin != null && rng.nextDouble() < 0.6;
        if (fin != null) g = GenomeEdits.addPart(g, fin);
        if (leg != null && !swimmer) {
            int pairs = rng.nextDouble() < 0.2 ? 1 : rng.nextDouble() < 0.75 ? 2 : 3;
            // Armoured legs stack health and defence per pair: two pairs took 11 to 15 iron-sword hits and three
            // 17 to 19, far past the 3 to 6 target, so a wild creature wears one pair.
            if (leg.stats().defence() >= ARMOURED_LEG_DEFENCE) pairs = 1;
            for (int i = 0; i < pairs; i++) g = GenomeEdits.addPart(g, leg);
        }
        PartDefinition mouth = prefer(rng, nativeParts, pool, PartSlot.MOUTH);
        if (mouth != null) g = GenomeEdits.addPart(g, mouth);
        PartDefinition eyes = prefer(rng, nativeParts, pool, PartSlot.EYES);
        if (eyes != null) g = GenomeEdits.addPart(g, eyes);
        for (PartSlot extra : List.of(PartSlot.WING, PartSlot.DETAIL, PartSlot.ARM)) {
            PartDefinition d = pick(rng, nativeParts, extra);
            if (d != null && rng.nextDouble() < 0.7) g = GenomeEdits.addPart(g, d);
        }

        // Random sizes, then drop extras until the design is within the normal limits.
        List<PartPlacement> scaled = new ArrayList<>();
        for (PartPlacement p : g.parts()) scaled.add(GenomeEdits.withScale(p, 0.8 + rng.nextDouble() * 0.4));
        g = g.withParts(scaled);
        while (!valid(g, lookup) && g.parts().size() > 1) g = g.withParts(g.parts().subList(0, g.parts().size() - 1));
        return g;
    }

    /** True if the design passes every validator rule except unlocks and DNA, which don't apply to wild life. */
    public static boolean valid(Genome g, PartLookup lookup) {
        List<String> ids = g.parts().stream().map(PartPlacement::partId).distinct().toList();
        var ctx = new GenomeValidator.PlayerContext(java.util.Set.copyOf(ids), Integer.MAX_VALUE);
        return GenomeValidator.validate(null, g, lookup, ctx).isEmpty()
                && StatCalculator.profile(g, lookup).canMove();
    }

    private static PartDefinition prefer(RandomGenerator rng, List<PartDefinition> nativeParts, List<PartDefinition> pool, PartSlot slot) {
        PartDefinition n = pick(rng, nativeParts, slot);
        return n != null && rng.nextDouble() < 0.8 ? n : pick(rng, pool, slot);
    }

    private static PartDefinition pick(RandomGenerator rng, List<PartDefinition> from, PartSlot slot) {
        List<PartDefinition> c = from.stream().filter(d -> d.slot() == slot).sorted(Comparator.comparing(PartDefinition::id)).toList();
        return c.isEmpty() ? null : c.get(rng.nextInt(c.size()));
    }

    static String name(RandomGenerator rng) {
        return NAME_START[rng.nextInt(NAME_START.length)] + NAME_END[rng.nextInt(NAME_END.length)];
    }

    private static final String[] PATTERNS = {"solid", "belly", "spots", "gradient"};

    /** Earthy, natural colours: a muted base, a lighter accent and a dark detail. */
    static Paint paint(RandomGenerator rng) {
        float hue = rng.nextFloat();
        int base = hsb(hue, 0.35f + rng.nextFloat() * 0.3f, 0.35f + rng.nextFloat() * 0.3f);
        int accent = hsb((hue + 0.08f + rng.nextFloat() * 0.1f) % 1f, 0.3f + rng.nextFloat() * 0.4f, 0.7f + rng.nextFloat() * 0.25f);
        int detail = hsb(hue, 0.3f, 0.12f + rng.nextFloat() * 0.1f);
        return new Paint(base, accent, detail, PATTERNS[rng.nextInt(PATTERNS.length)]);
    }

    static int hsb(float h, float s, float b) {
        float r, g, bl;
        int i = (int) Math.floor(h * 6) % 6;
        float f = h * 6 - (float) Math.floor(h * 6), p = b * (1 - s), q = b * (1 - f * s), t = b * (1 - (1 - f) * s);
        switch (i) {
            case 0 -> { r = b; g = t; bl = p; }
            case 1 -> { r = q; g = b; bl = p; }
            case 2 -> { r = p; g = b; bl = t; }
            case 3 -> { r = p; g = q; bl = b; }
            case 4 -> { r = t; g = p; bl = b; }
            default -> { r = b; g = p; bl = q; }
        }
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (bl * 255);
    }

}
