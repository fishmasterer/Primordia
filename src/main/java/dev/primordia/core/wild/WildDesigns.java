package dev.primordia.core.wild;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.GenomeValidator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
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

    // Species names: a start, an end and, for some pairs, a middle syllable between two consonants ("Thalimrok").
    // 40 x 40 pairs give 1,600 names, up from 144, so a world's species rarely share one.
    private static final String[] NAME_START = {"Mur", "Tak", "Os", "Vel", "Quor", "Bra", "Ny", "Fen", "Gor", "Lum", "Skr", "Ash",
            "Zir", "Hob", "Pell", "Kro", "Thal", "Wim", "Dru", "Ul", "Sev", "Jor", "Cal", "Rin", "Mok", "Tes", "Vor", "Ebb",
            "Gla", "Pim", "Sho", "Yar", "Bel", "Nim", "Orr", "Fla", "Kel", "Dov", "Sna", "Hux"};
    private static final String[] NAME_MIDDLE = {"a", "e", "i", "o", "u", "ar", "el", "im", "or", "un", "ab", "ith", "ow", "ur", "an", "ol"};
    private static final String[] NAME_END = {"kin", "ra", "lop", "dax", "mel", "ith", "or", "uff", "ble", "ix", "a", "on",
            "rok", "ling", "dor", "sa", "mox", "pid", "ster", "wen", "lux", "tor", "bo", "ny", "gar", "sel", "dun", "pa",
            "zel", "ret", "vin", "lo", "mund", "rax", "tle", "fin", "goth", "ri", "nok", "sha"};
    /** Chance that a name gets a middle syllable. */
    private static final double NAME_MIDDLE_CHANCE = 0.35;

    /**
     * @param common parts every biome can use (starter parts)
     * @param nativeParts parts native to the biome where it spawns; preferred when present
     */
    /** Legs with at least this much defence (armoured legs) come as a single pair on a wild creature. */
    static final double ARMOURED_LEG_DEFENCE = 2;

    public static Genome generate(RandomGenerator rng, List<PartDefinition> common, List<PartDefinition> nativeParts,
                                  PartLookup lookup) {
        return generate(rng, -1, common, nativeParts, lookup);
    }

    /**
     * @param plan index into {@link BodyPlan#ALL}, or -1 to pick one at random. A biome's species each pass a
     *             different plan so they look like different animals.
     */
    public static Genome generate(RandomGenerator rng, int plan, List<PartDefinition> common, List<PartDefinition> nativeParts,
                                  PartLookup lookup) {
        return generate(rng, plan, Climate.TEMPERATE, common, nativeParts, lookup);
    }

    /**
     * @param climate the biome's climate: cold species get pale coats and, where fur is native, often wear it; hot
     *                species get sandy coats. Temperate species come out exactly as without a climate.
     */
    public static Genome generate(RandomGenerator rng, int plan, Climate climate, List<PartDefinition> common,
                                  List<PartDefinition> nativeParts, PartLookup lookup) {
        List<PartDefinition> pool = new ArrayList<>(common);
        for (PartDefinition d : nativeParts) if (!pool.contains(d)) pool.add(d);
        pool.sort(Comparator.comparing(PartDefinition::id)); // same seed, same creature

        // The first draws are kept exactly as before so a species keeps its id and name (reputation is tracked
        // by the id). Everything visual then comes from a well-mixed generator: java.util.Random gives nearly
        // the same first number for neighbouring seeds, which used to give a biome's species one body length.
        rng.nextDouble();
        rng.nextDouble();
        UUID id = new UUID(rng.nextLong(), rng.nextLong());
        String name = name(rng);
        RandomGenerator v = new SplittableRandom(rng.nextLong());
        BodyPlan body = BodyPlan.ALL.get(plan >= 0 ? plan % BodyPlan.ALL.size() : v.nextInt(BodyPlan.ALL.size()));

        double length = range(v, body.minLength(), body.maxLength());
        double girth = range(v, 0.85, 1.15);
        List<SpineSegment> spine = new ArrayList<>();
        int n = body.radii().length;
        for (int i = 0; i < n; i++) {
            double r = Math.min(0.7, body.radii()[i] * girth * range(v, 0.9, 1.1));
            spine.add(new SpineSegment((double) i / (n - 1), r, body.pitches()[i] + range(v, -4, 4)));
        }
        // The head: its own size against the chest, and a tip that makes it a long snout or a short, tall face.
        double chest = spine.get(n / 2).radius();
        double headR = Math.min(0.7, chest * range(v, 0.5, 0.88));
        SpineSegment last = spine.remove(n - 1);
        if (spine.get(spine.size() - 1).t() >= 0.86) spine.remove(spine.size() - 1);
        spine.add(new SpineSegment(0.9, headR, last.pitchDeg()));
        spine.add(new SpineSegment(1, Math.min(0.7, headR * range(v, 0.55, 1.3)), last.pitchDeg()));
        Genome g = new Genome(Genome.CURRENT_FORMAT, id, name, WILD, spine, length, List.of(), climate.coat(paint(v)), 1, 0);

        // Legs from the plan, or none for a swimmer when a fin is native here.
        PartDefinition fin = pick(v, nativeParts, PartSlot.FIN);
        PartDefinition leg = prefer(v, nativeParts, pool, PartSlot.LEG);
        boolean swimmer = fin != null && v.nextDouble() < body.swimChance();
        if (fin != null) g = GenomeEdits.addPart(g, fin);
        if (leg != null && !swimmer) {
            int pairs = body.minPairs() + v.nextInt(body.maxPairs() - body.minPairs() + 1);
            // Armoured legs stack health and defence per pair (two pairs took 11 to 15 iron-sword hits, far past the
            // 3 to 6 target), so an armoured-legged creature wears as few pairs as its body plan allows.
            if (leg.stats().defence() >= ARMOURED_LEG_DEFENCE) pairs = Math.max(1, body.minPairs());
            for (int i = 0; i < pairs; i++) g = GenomeEdits.addPart(g, leg);
        }
        PartDefinition mouth = prefer(v, nativeParts, pool, PartSlot.MOUTH);
        if (mouth != null) g = GenomeEdits.addPart(g, mouth);
        PartDefinition eyes = prefer(v, nativeParts, pool, PartSlot.EYES);
        if (eyes != null) {
            // Eyes set high or low, big or small, and now and then a single eye in the middle of the face.
            boolean cyclops = v.nextDouble() < 0.12;
            g = GenomeEdits.addPart(g, eyes);
            int e = g.parts().size() - 1;
            PartPlacement p = g.parts().get(e);
            p = GenomeEdits.withMirror(GenomeEdits.withAngle(p, cyclops ? 0 : range(v, -45, 75)), !cyclops);
            // One of the eye styles (see CreatureLook.eyeStyle): round, almond (wide), sleepy (short), beady (narrow).
            PartShape[] styles = {PartShape.DEFAULT, PartShape.DEFAULT.withWidth(1.3), PartShape.DEFAULT.withLength(0.7),
                    PartShape.DEFAULT.withWidth(0.7)};
            p = new PartPlacement(p.partId(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), styles[v.nextInt(styles.length)]);
            g = GenomeEdits.setPart(g, e, p);
        }
        // Ears (starter head shapes) give most species their own silhouette, set wide or close, upright or tilted.
        PartDefinition ears = pick(v, pool.stream().filter(d -> d.id().contains(":ears_")).toList(), PartSlot.DETAIL);
        if (ears != null && v.nextDouble() < 0.8) {
            g = GenomeEdits.addPart(g, ears);
            int e = g.parts().size() - 1;
            PartPlacement p = g.parts().get(e);
            g = GenomeEdits.setPart(g, e, GenomeEdits.withAngle(GenomeEdits.withSeg(p, range(v, 0.86, 0.93)), range(v, 25, 60)));
        }
        for (PartSlot extra : List.of(PartSlot.WING, PartSlot.DETAIL, PartSlot.ARM)) {
            PartDefinition d = pick(v, nativeParts, extra);
            if (d != null && v.nextDouble() < body.extraChance()) g = GenomeEdits.addPart(g, d);
        }
        // A cold species' winter coat: the fur native to its biome (only drawn for cold species, so the rest keep
        // their designs). Hot species never wear fur.
        if (climate == Climate.COLD) {
            PartDefinition fur = pick(v, nativeParts.stream().filter(d -> d.id().contains("fur")).toList(), PartSlot.BODY);
            if (fur != null && v.nextDouble() < Climate.FUR_CHANCE) g = GenomeEdits.addPart(g, fur);
        }

        List<PartPlacement> scaled = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            boolean isEyes = eyes != null && p.partId().equals(eyes.id());
            scaled.add(GenomeEdits.withScale(p, isEyes ? range(v, 0.75, 1.3) : range(v, body.minScale(), body.maxScale())));
        }
        g = g.withParts(scaled);
        // Too big for the limits: shrink the body and parts a few times before dropping extras.
        for (int i = 0; i < 4 && !valid(g, lookup); i++) g = shrunk(g);
        while (!valid(g, lookup) && g.parts().size() > 1) g = g.withParts(g.parts().subList(0, g.parts().size() - 1));
        return g;
    }

    private static Genome shrunk(Genome g) {
        List<SpineSegment> spine = new ArrayList<>();
        for (SpineSegment s : g.segments()) spine.add(new SpineSegment(s.t(), s.radius() * 0.85, s.pitchDeg() * 0.8));
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) parts.add(GenomeEdits.withScale(p, p.scale() * 0.9));
        return new Genome(g.format(), g.id(), g.name(), g.author(), spine, g.spineLength() * 0.9, parts,
                g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    private static double range(RandomGenerator rng, double lo, double hi) {
        return lo + rng.nextDouble() * (hi - lo);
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
        String start = NAME_START[rng.nextInt(NAME_START.length)];
        String end = NAME_END[rng.nextInt(NAME_END.length)];
        // The middle is drawn from the end's draw so a name still takes exactly two draws, which keeps every
        // species' body the same whatever its name.
        int pick = Math.floorMod(start.hashCode() * 31 + end.hashCode(), 1000);
        boolean consonants = !isVowel(start.charAt(start.length() - 1)) && !isVowel(end.charAt(0));
        if (consonants && pick < NAME_MIDDLE_CHANCE * 1000) return start + NAME_MIDDLE[pick % NAME_MIDDLE.length] + end;
        return start + end;
    }

    private static boolean isVowel(char c) {
        return "aeiouy".indexOf(Character.toLowerCase(c)) >= 0;
    }

    private static final String[] PATTERNS = {"solid", "belly", "spots", "gradient"};

    /** Earthy, natural colours: a muted base, a lighter accent and a dark detail. */
    /** A random natural paint, for colour mutations in breeding. */
    public static Paint randomPaint(RandomGenerator rng) {
        return paint(rng);
    }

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
