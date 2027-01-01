package dev.primordia.core.wild;

import dev.primordia.core.anim.Vec3;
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
        return generate(rng, plan, climate, null, common, nativeParts, lookup);
    }

    /**
     * @param land the country the species lives in, which weights the kind of animal it is and gives it a coat of that
     *             country ({@link Land}); null for none, which makes the species exactly as before lands. Every draw
     *             is the same either way, so a species has the same id and name with a land or without.
     */
    public static Genome generate(RandomGenerator rng, int plan, Climate climate, Land land, List<PartDefinition> common,
                                  List<PartDefinition> nativeParts, PartLookup lookup) {
        return generate(rng, plan, climate, land, WildPool.FIRST, common, nativeParts, lookup);
    }

    /** @param era which parts the world's species are drawn from */
    public static Genome generate(RandomGenerator rng, int plan, Climate climate, Land land, WildPool era, List<PartDefinition> common,
                                  List<PartDefinition> nativeParts, PartLookup lookup) {
        common = era.of(common);
        nativeParts = era.of(nativeParts);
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
        BodyPlan body = BodyPlan.ALL.get(plan >= 0 ? plan % BodyPlan.ALL.size() : v.nextInt(era.plans()));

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
        if (fin != null) g = WildPool.add(g, fin);
        if (leg != null && !swimmer) {
            int pairs = body.minPairs() + v.nextInt(body.maxPairs() - body.minPairs() + 1);
            // Armoured legs stack health and defence per pair (two pairs took 11 to 15 iron-sword hits, far past the
            // 3 to 6 target), so an armoured-legged creature wears as few pairs as its body plan allows.
            if (leg.stats().defence() >= ARMOURED_LEG_DEFENCE) pairs = Math.max(1, body.minPairs());
            for (int i = 0; i < pairs; i++) g = WildPool.add(g, leg);
        }
        PartDefinition mouth = prefer(v, nativeParts, pool, PartSlot.MOUTH);
        if (mouth != null) g = WildPool.add(g, mouth);
        PartDefinition eyes = prefer(v, nativeParts, pool, PartSlot.EYES);
        // Heavy grazers keep the classic eyes; hunters and crawlers often wear their plan's own eye set.
        if (HEAVY.contains(body.name())) eyes = lookup.get("primordia:eyes_basic").orElse(eyes);
        else if (v.nextDouble() < 0.5) eyes = lookup.get(PLAN_EYES.getOrDefault(body.name(), "primordia:eyes_basic")).orElse(eyes);
        if (eyes != null) {
            // Eyes set high or low, big or small, and now and then a single eye in the middle of the face.
            boolean cyclops = v.nextDouble() < 0.12;
            g = WildPool.add(g, eyes);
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
            g = WildPool.add(g, ears);
            int e = g.parts().size() - 1;
            PartPlacement p = g.parts().get(e);
            g = GenomeEdits.setPart(g, e, GenomeEdits.withAngle(GenomeEdits.withSeg(p, range(v, 0.86, 0.93)), range(v, 25, 60)));
        }
        for (PartSlot extra : List.of(PartSlot.WING, PartSlot.DETAIL, PartSlot.ARM)) {
            PartDefinition d = pick(v, nativeParts, extra);
            if (d != null && v.nextDouble() < body.extraChance()) g = WildPool.add(g, d);
        }
        g = dress(g, v, body, nativeParts, lookup);
        // A cold species' winter coat: the fur native to its biome (only drawn for cold species, so the rest keep
        // their designs). Hot species never wear fur.
        if (climate == Climate.COLD) {
            PartDefinition fur = pick(v, nativeParts.stream().filter(d -> d.id().contains("fur")).toList(), PartSlot.BODY);
            if (fur != null && v.nextDouble() < Climate.FUR_CHANCE) g = WildPool.add(g, fur);
        }

        List<PartPlacement> scaled = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            boolean isEyes = eyes != null && p.partId().equals(eyes.id());
            PartPlacement q = GenomeEdits.withScale(p, isEyes ? range(v, 0.75, 1.3) : range(v, body.minScale(), body.maxScale()));
            // Legs a little longer than drawn, so bodies stand clear of the ground (stumpy legs read as young).
            if (leg != null && p.partId().equals(leg.id())) q = q.withShape(q.shape().withLength(range(v, 1.0, 1.12)));
            scaled.add(q);
        }
        g = g.withParts(scaled);
        g = g.withBuild(build(v, body));
        // Too big for the limits: shrink the body and parts a few times before dropping extras.
        // A plan of 0.50.0 is its pose: it shrinks only when it is too big, and keeps its arch when it does.
        if (CAST.containsKey(body.name())) {
            for (int i = 0; i < 6 && problems(g, lookup).stream().anyMatch(p -> p.code().equals(GenomeValidator.TOO_BIG)); i++) g = sized(g, 0.9, 0.9, 1);
        } else {
            for (int i = 0; i < 4 && !valid(g, lookup); i++) g = shrunk(g);
        }
        while (!valid(g, lookup) && g.parts().size() > 1) g = g.withParts(g.parts().subList(0, g.parts().size() - 1));
        Genome out = WildPool.placed(sculpted(g, body, climate, land, era, lookup, pool), lookup);
        return land == null ? out : small(out, land, lookup);
    }

    /** A small species is this much of the size it was drawn at: {smallest, largest}. */
    static final double[] SMALL = {0.55, 0.8};

    /**
     * Some species of a land are small ones ({@link Land#small()}): the whole animal shrunk, its proportions kept.
     * None is made bigger than the draw gave it, which already reaches the size limit: the big animals of a world are
     * its giants and apexes, and a wild species as big as they are would take the menace out of them (Sky, 30 Dec 2026).
     */
    static Genome small(Genome g, Land land, PartLookup lookup) {
        long seed = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
        if (own(seed, 9) >= land.small()) return g;
        double by = SMALL[0] + (SMALL[1] - SMALL[0]) * own(seed, 10);
        Genome out = sized(g, by, by, 1);
        return valid(out, lookup) ? out : g;
    }

    /** The second body of each plan: a mammal, bird, amphibian or insect beside the plan's first, so one plan is two kinds of animal. */
    private static final java.util.Map<String, String> SECOND_BODY = java.util.Map.ofEntries(
            java.util.Map.entry("grazer", "woolly"), java.util.Map.entry("stalker", "sabrecat"), java.util.Map.entry("brute", "ape"),
            java.util.Map.entry("tank", "glypto"), java.util.Map.entry("crawler", "newt"), java.util.Map.entry("runner", "walker"),
            java.util.Map.entry("hopper", "bounder"), java.util.Map.entry("longneck", "tallneck"), java.util.Map.entry("swimmer", "otter"),
            java.util.Map.entry("critter", "beetle"), java.util.Map.entry("skitter", "ant"), java.util.Map.entry("strider", "moa"));

    /**
     * The bodies of the plans new in 0.50.0 ({@link BodyPlan#FIRST}): none was sculpted for them. Each wears bodies the older plans
     * have, on a spine of another shape, so a beetle's shell rides a scorpion's back and a newt stands up on its hind legs.
     */
    private static final java.util.Map<String, List<String>> CAST = java.util.Map.of(
            "stinger", List.of("beetle", "ant", "crawler"), "rearer", List.of("newt", "stalker", "ant"),
            "humpback", List.of("woolly", "grazer", "tallneck"),
            "tyrant", List.of("stalker", "sabrecat", "brute"));

    /** The ids of the sculpted bodies drawn for a plan's species: the plan's own, then its second; for a plan of 0.50.0, the older bodies it wears. */
    public static List<String> kitsOf(BodyPlan body) {
        String prefix = "primordia:" + dev.primordia.core.look.BodyKit.PREFIX + "home_";
        List<String> out = new ArrayList<>();
        List<String> cast = CAST.get(body.name());
        if (cast != null) {
            for (String name : cast) out.add(prefix + name);
            return List.copyOf(out);
        }
        out.add(prefix + body.name());
        String second = SECOND_BODY.get(body.name());
        if (second != null) out.add(prefix + second);
        return List.copyOf(out);
    }

    /** As {@link #kitsOf(BodyPlan)}: the bodies of a plan are the same whichever list a world draws from. */
    public static List<String> kitsOf(BodyPlan body, WildPool era) {
        return kitsOf(body);
    }

    private static final java.util.Set<String> LONG_NECKS = java.util.Set.copyOf(kitsOf(
            BodyPlan.ALL.stream().filter(b -> b.name().equals("longneck")).findFirst().orElseThrow()));

    /**
     * Whether a creature is a wild longneck, which holds its neck up as its plan says. It is read from the design, so
     * creatures saved before necks stood up have theirs too. A player's own design in the same body keeps the neck it
     * was drawn with.
     */
    public static boolean longNecked(Genome g) {
        return WILD.equals(g.author()) && g.parts().stream().anyMatch(p -> LONG_NECKS.contains(p.partId()));
    }

    /** What kind of animal each home body is: it sets which coats suit it and which parts it suits. */
    private static final java.util.Map<String, String> KIND = java.util.Map.ofEntries(
            java.util.Map.entry("grazer", "reptile"), java.util.Map.entry("stalker", "reptile"), java.util.Map.entry("brute", "reptile"),
            java.util.Map.entry("tank", "reptile"), java.util.Map.entry("crawler", "reptile"), java.util.Map.entry("longneck", "reptile"),
            java.util.Map.entry("runner", "bird"), java.util.Map.entry("hopper", "amphibian"), java.util.Map.entry("swimmer", "amphibian"),
            java.util.Map.entry("critter", "mammal"), java.util.Map.entry("skitter", "insect"), java.util.Map.entry("strider", "mammal"),
            java.util.Map.entry("woolly", "mammal"), java.util.Map.entry("sabrecat", "mammal"), java.util.Map.entry("ape", "mammal"),
            java.util.Map.entry("glypto", "mammal"), java.util.Map.entry("newt", "amphibian"), java.util.Map.entry("walker", "mammal"),
            java.util.Map.entry("bounder", "mammal"), java.util.Map.entry("tallneck", "mammal"), java.util.Map.entry("otter", "mammal"),
            java.util.Map.entry("beetle", "insect"), java.util.Map.entry("ant", "insect"), java.util.Map.entry("moa", "bird"));

    /** The mouths and legs that belong on each kind of animal: a beak on a bird, mandibles on an insect, a muzzle on a mammal. */
    private static final java.util.Map<String, java.util.Set<String>> SUITS = java.util.Map.of(
            "mammal", java.util.Set.of("mouth_basic", "mouth_grazer", "mouth_tusks", "mammoth_tusks", "mouth_fangs", "mouth_crusher",
                    "leg_padded", "leg_fast", "leg_stout", "leg_jumper", "leg_strider", "mammoth_pillars"),
            "reptile", java.util.Set.of("abyssal_jaws", "lithic_maw", "mouth_fangs", "mouth_crusher", "mouth_spitter", "scoria_grinder", "mouth_river_jaws", "mouth_gape",
                    "leg_armored", "leg_talon", "lithic_stilts", "magma_treads", "scoria_striders", "leg_stout"),
            "bird", java.util.Set.of("mouth_beak", "aerial_beak", "mouth_long_bill", "mouth_duck_bill", "mouth_horn_beak", "leg_talon", "aerial_talons", "leg_strider", "leg_fast"),
            "amphibian", java.util.Set.of("mouth_filter", "mouth_spitter", "mouth_sucker", "mouth_basic", "mouth_gape", "mouth_duck_bill", "leg_paddle", "abyssal_paddles",
                    "leg_jumper", "leg_padded"),
            "insect", java.util.Set.of("mouth_mandibles", "mouth_proboscis", "mouth_sucker", "mycel_snare", "fungal_maw", "mouth_stag_jaws", "mouth_tube", "leg_insect",
                    "mycel_creepers", "lithic_stilts"));

    /** The kind of animal (mammal, reptile, bird, amphibian, insect) a home body's id names. */
    public static String kindOf(String kitId) {
        return KIND.getOrDefault(kitId.substring(kitId.indexOf("home_") + 5), "reptile");
    }

    /** How well a species' own mouth and legs suit a body: its mouth counts double, for a face is what says what an animal is. */
    private static int suits(String kitId, Genome g, PartLookup lookup) {
        java.util.Set<String> fit = SUITS.get(kindOf(kitId));
        int score = 0;
        for (PartPlacement p : g.parts()) {
            PartDefinition d = lookup.get(p.partId()).orElse(null);
            if (d == null) continue;
            String name = p.partId().substring(p.partId().indexOf(':') + 1).replaceAll("_(ii|iii|iv|2|3|4)$", "");
            if (fit.contains(name)) score += d.slot().is(PartSlot.MOUTH) ? 2 : 1;
        }
        return score;
    }

    /** Whether a species' mouth belongs on the kind of animal its home body is. */
    public static boolean faceSuits(Genome g, PartLookup lookup) {
        String kit = g.parts().stream().map(PartPlacement::partId).filter(id -> id.contains(":" + dev.primordia.core.look.BodyKit.PREFIX + "home_")).findFirst().orElse(null);
        return kit != null && g.parts().stream().map(PartPlacement::partId).filter(id -> lookup.get(id).filter(d -> d.slot().is(PartSlot.MOUTH)).isPresent())
                .allMatch(id -> SUITS.get(kindOf(kit)).contains(bare(id)));
    }

    /** The sculpted body one species of a plan wears, its own for good: the one its mouth and legs suit best, and by its id when they suit both alike. */
    public static String kitOf(BodyPlan body, Genome g, PartLookup lookup) {
        return kitOf(body, g, WildPool.FIRST, lookup);
    }

    /** The same, of the bodies the plan has in a world whose species are drawn from {@code era}. */
    public static String kitOf(BodyPlan body, Genome g, WildPool era, PartLookup lookup) {
        List<String> kits = kitsOf(body, era);
        String best = kits.get(Math.floorMod(g.id().hashCode() >> 7, kits.size()));
        for (String kit : kits) if (suits(kit, g, lookup) > suits(best, g, lookup)) best = kit;
        return best;
    }

    /**
     * The sculpted body of a species in a land: of its plan's two, the one whose kind of animal the land likes better,
     * by the land's weights and the species' own number, so a snowfield's grazers are woolly and a desert's scaled, and
     * a forest has both. Where the land likes neither kind, the one its id gives.
     */
    public static String kitOf(BodyPlan body, Genome g, Land land) {
        return kitOf(body, g, land, WildPool.FIRST);
    }

    /** The same, of the bodies the plan has in a world whose species are drawn from {@code era}: of three, each as often as the land likes its kind. */
    public static String kitOf(BodyPlan body, Genome g, Land land, WildPool era) {
        List<String> kits = kitsOf(body, era);
        String byId = kits.get(Math.floorMod(g.id().hashCode() >> 7, kits.size()));
        if (kits.size() < 2) return byId;
        double all = 0;
        for (String kit : kits) all += land.likes(kindOf(kit));
        if (all <= 0) return byId;
        double at = own(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(), 7) * all;
        for (String kit : kits.subList(0, kits.size() - 1)) {
            at -= land.likes(kindOf(kit));
            if (at < 0) return kit;
        }
        return kits.get(kits.size() - 1);
    }

    /**
     * The species with a mouth and legs that belong on its kind of animal ({@link #SUITS}), taken from the parts its
     * biome has: a beak for a bird, a muzzle for a mammal. A part that already suits stays, and so does one the biome
     * has nothing better for. If the change would leave a body that cannot stand or breaks a limit, nothing changes.
     */
    static Genome suited(Genome g, String kind, List<PartDefinition> pool, PartLookup lookup) {
        java.util.Set<String> fit = SUITS.get(kind);
        if (fit == null) return g;
        List<PartPlacement> parts = new ArrayList<>();
        boolean changed = false;
        for (PartPlacement p : g.parts()) {
            PartDefinition d = lookup.get(p.partId()).orElse(null);
            boolean face = d != null && d.slot().is(PartSlot.MOUTH), leg = d != null && d.slot().is(PartSlot.LEG);
            if ((!face && !leg) || fit.contains(bare(p.partId()))) { parts.add(p); continue; }
            List<PartDefinition> better = pool.stream().filter(o -> o.slot() == d.slot() && fit.contains(bare(o.id())))
                    .sorted(Comparator.comparing(PartDefinition::id)).toList();
            if (better.isEmpty()) { parts.add(p); continue; }
            PartDefinition o = better.get(Math.floorMod(g.id().hashCode() >> (face ? 3 : 5), better.size()));
            parts.add(new PartPlacement(o.id(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape()));
            changed = true;
        }
        if (!changed) return g;
        Genome out = g.withParts(parts);
        return valid(out, lookup) ? out : g;
    }

    /** The eyes that belong on each kind of animal, none of them another planet's; those of a mammal that hunts and of one that grazes are apart. */
    private static final java.util.Map<String, List<String>> EYES = java.util.Map.of(
            "hunter", List.of("eyes_slit", "eyes_hawk", "eyes_masked", "eyes_basic"),
            "mammal", List.of("eyes_doe", "eyes_goat", "eyes_basic", "eyes_masked"),
            "reptile", List.of("eyes_lidded", "eyes_gecko", "eyes_slit", "eyes_turret"),
            "bird", List.of("eyes_owl", "eyes_hawk", "eyes_basic"),
            "amphibian", List.of("eyes_frog", "eyes_gecko", "eyes_basic", "eyes_stalk", "eyes_cuttle"),
            "insect", List.of("eyes_compound", "eyes_cluster"));

    /** The species with eyes of its kind of animal ({@link #EYES}), its own for good. If they would break a limit, it keeps those it had. */
    static Genome eyed(Genome g, String kind, PartLookup lookup) {
        boolean hunts = kind.equals("mammal") && g.parts().stream().map(p -> bare(p.partId())).anyMatch(n -> n.equals("mouth_fangs") || n.equals("mouth_crusher") || n.equals("mouth_tusks"));
        List<String> of = EYES.get(hunts ? "hunter" : kind);
        if (of == null) return g;
        long seed = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
        String id = "primordia:" + of.get((int) (own(seed, 9) * of.size()));
        if (lookup.get(id).isEmpty()) return g;
        return withEyes(g, id, lookup);
    }

    /** One wild animal in this many is born with the eyes of another kind of animal. */
    public static final int ODD_EYED = 150;

    /**
     * One animal of a wild species as it is born: nearly always with its species' own eyes, and very rarely with those of another kind, an
     * owl's on a lizard. Only that animal has them, and its species stays as it is.
     *
     * @param roll the animal's own number
     */
    public static Genome oddEyed(Genome g, long roll, PartLookup lookup) {
        if (own(roll, 11) >= 1.0 / ODD_EYED) return g;
        String kit = g.parts().stream().map(PartPlacement::partId).filter(id -> id.contains(":" + dev.primordia.core.look.BodyKit.PREFIX + "home_")).findFirst().orElse(null);
        if (kit == null) return g;
        String kind = kindOf(kit);
        java.util.Set<String> mine = new java.util.HashSet<>(EYES.get(kind));
        if (kind.equals("mammal")) mine.addAll(EYES.get("hunter"));
        List<String> odd = EYES.values().stream().flatMap(List::stream).distinct().filter(e -> !mine.contains(e)).sorted().toList();
        String id = "primordia:" + odd.get((int) (own(roll, 12) * odd.size()));
        return lookup.get(id).isEmpty() ? g : withEyes(g, id, lookup);
    }

    private static Genome withEyes(Genome g, String id, PartLookup lookup) {
        Genome out = g.withParts(g.parts().stream().map(p -> lookup.get(p.partId()).filter(d -> d.slot().is(PartSlot.EYES)).isEmpty() ? p
                : new PartPlacement(id, p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape())).toList());
        return valid(out, lookup) ? out : g;
    }

    /** A part's name without its namespace or tier. */
    private static String bare(String partId) {
        return partId.substring(partId.indexOf(':') + 1).replaceAll("_(ii|iii|iv|2|3|4)$", "");
    }

    /** How many extras (wings, arms, details) a whole sculpted design wears. */
    public static final int FULL_EXTRAS = 4;

    /**
     * The species in its plan's sculpted body, where one is drawn and it still fits: the body is only a look (it has
     * no stats and costs nothing), added last and without a draw, so a species keeps everything else it had.
     * It is drawn for the plan's middle length and girth, and sized to this species from there.
     */
    static Genome sculpted(Genome g, BodyPlan body, Climate climate, PartLookup lookup, List<PartDefinition> pool) {
        return sculpted(g, body, climate, null, WildPool.FIRST, lookup, pool);
    }

    static Genome sculpted(Genome g, BodyPlan body, Climate climate, Land land, WildPool era, PartLookup lookup, List<PartDefinition> pool) {
        PartDefinition kit = lookup.get(land == null ? kitOf(body, g, era, lookup) : kitOf(body, g, land, era)).orElse(null);
        if (kit == null) return g;
        if (land != null) g = suited(g, kindOf(kit.id()), pool, lookup);
        double length = (body.minLength() + body.maxLength()) / 2, radius = 0;
        for (double r : body.radii()) radius = Math.max(radius, r);
        double size = Math.max(0.5, Math.min(1.5, g.spineLength() / length));
        double wide = Math.max(PartShape.MIN_WIDTH, Math.min(PartShape.MAX_WIDTH, g.maxRadius() / radius / size));
        // A sculpted body keeps what it moves, eats and sees with, and up to four extras: wings, arms and two
        // details, since three crests or two pairs of wings on one back is the heap that hides a body.
        // Shapes for a box head or torso and ears have nothing to sit on.
        List<PartPlacement> parts = new ArrayList<>();
        java.util.Map<PartSlot, Integer> worn = new java.util.HashMap<>();
        int extras = 0;
        for (PartPlacement p : g.parts()) {
            PartDefinition d = lookup.get(p.partId()).orElse(null);
            if (d == null) continue;
            boolean needed = d.slot().isLocomotion() || d.slot().is(PartSlot.MOUTH) || d.slot().is(PartSlot.EYES);
            boolean extra = !needed && !d.slot().is(PartSlot.BODY) && !d.id().contains(":ears_");
            boolean room = extra && extras < FULL_EXTRAS && worn.getOrDefault(d.slot(), 0) < (d.slot().is(PartSlot.DETAIL) ? 2 : 1);
            if (room) { worn.merge(d.slot(), 1, Integer::sum); extras++; }
            if (needed || room) parts.add(p);
        }
        parts.add(new PartPlacement(kit.id(), 0.5, 0, Vec3.ZERO, size, false, PartShape.DEFAULT.withWidth(wide)));
        Genome dressed = g.withParts(parts);
        if (!valid(dressed, lookup)) return g;
        // A whole design has four extras, so that each generation of a species (Generations) has one more to show
        // than the last: where the draw gave it fewer, it takes details of its own land, set apart along the back.
        List<PartDefinition> spare = pool.stream().filter(d -> d.slot().is(PartSlot.DETAIL) && !d.id().contains(":ears_")
                && parts.stream().noneMatch(p -> p.partId().equals(d.id()))).sorted(Comparator.comparing(PartDefinition::id)).toList();
        double[] spots = {0.3, 0.62, 0.9, 0.45};
        for (int i = 0, from = Math.floorMod(g.id().hashCode() >> 11, Math.max(1, spare.size())); i < spare.size() && extras < FULL_EXTRAS; i++) {
            Genome more = WildPool.add(dressed, spare.get((from + i) % spare.size()));
            int e = more.parts().size() - 1;
            more = GenomeEdits.setPart(more, e, GenomeEdits.withSeg(more.parts().get(e), spots[extras % spots.length]));
            if (!valid(more, lookup)) continue;
            dressed = more;
            extras++;
        }
        // And a coat picked for a sculpted hide, the species' own for good, which its climate then pales or sands.
        dressed = fitted(eyed(dressed, kindOf(kit.id()), lookup), kindOf(kit.id()), lookup);
        List<Paint> coats = Coats.HOME.get(kindOf(kit.id()));
        Paint coat = climate.coat(coats.get(Math.floorMod(g.id().hashCode(), coats.size())));
        // In a land, a coat of that land instead: the land has already said hot or cold, so the climate adds nothing.
        if (land != null) coat = land.coat(g.id().hashCode(), own(g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits(), 5), coat.pattern());
        return new Genome(dressed.format(), dressed.id(), dressed.name(), dressed.author(), dressed.segments(), dressed.spineLength(), dressed.parts(), coat,
                dressed.generation(), dressed.dnaSpent(), dressed.build());
    }

    /** A body thinner than this is a small animal's, and one thicker than {@link #HEAVY_GIRTH} is a heavy one's. */
    private static final double SMALL_GIRTH = 0.24, HEAVY_GIRTH = 0.5;
    /** The shortest spine that is not a small animal's, whatever its girth: a long thin body is an eel's or a hunter's. */
    private static final double SMALL_LENGTH = 1.6;

    /**
     * The species with its muzzle, legs and tail end sized to its body, each a little its own by the species' id: a mammal's
     * muzzle is short, a reptile's long, a small body has thin legs and a heavy one short ones. A cowl of
     * hair sits on the head and not along the back. Only looks change: if the new legs would give the body other
     * traits (BodyTraits) or break a limit, the old ones stay.
     */
    public static Genome fitted(Genome g, String kind, PartLookup lookup) {
        long seed = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
        boolean small = g.spineLength() < SMALL_LENGTH && g.maxRadius() < SMALL_GIRTH, heavy = g.maxRadius() > HEAVY_GIRTH;
        double wide = small ? 0.8 : switch (kind) { case "amphibian" -> 1.14; case "reptile" -> 1.0; case "bird" -> 0.8; default -> 0.92; };
        double far = small ? 0.72 : switch (kind) { case "amphibian" -> 0.8; case "reptile", "bird" -> 1.2; default -> 0.95; };
        wide *= 0.92 + 0.16 * own(seed, 1);
        far *= 0.88 + 0.24 * own(seed, 2);
        double tail = Math.max(PartShape.MIN_LENGTH, Math.min(1, g.spineLength() / 3.2)) * (small ? 0.8 : 1);
        double legLong = small ? 0.9 : heavy ? 0.85 : 1.35 + 0.25 * own(seed, 3), legWide = small ? 0.62 : heavy ? 0.85 : 1;
        List<PartPlacement> faces = new ArrayList<>(), all = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            PartDefinition d = lookup.get(p.partId()).orElse(null);
            PartPlacement q = p;
            if (d != null && d.slot().is(PartSlot.MOUTH)) q = p.withShape(p.shape().withLength(far).withWidth(wide));
            else if (p.partId().contains(":tail_")) q = p.withShape(p.shape().withLength(Math.max(PartShape.MIN_LENGTH, tail)));
            else if (p.partId().endsWith(":head_cowl")) q = GenomeEdits.withSeg(p, 0.94);
            faces.add(q);
            // Never so long that the body counts as long-legged, which is a trait.
            all.add(d == null || !d.slot().is(PartSlot.LEG) || heavy && g.spineLength() < SMALL_LENGTH ? q : p.withShape(p.shape().withWidth(legWide)
                    .withLength(Math.min(legLong, (dev.primordia.core.part.BodyTraits.LONG_LEGS - 0.01) / p.scale()))));
        }
        for (List<PartPlacement> parts : List.of(all, faces)) {
            Genome sized = g.withParts(parts);
            if (valid(sized, lookup) && dev.primordia.core.part.BodyTraits.of(sized, lookup).equals(dev.primordia.core.part.BodyTraits.of(g, lookup))) return sized;
        }
        return g;
    }

    /** A species' own number from 0 to 1, always the same. */
    private static double own(long seed, int k) { return new SplittableRandom(seed * 31 + k).nextDouble(); }

    private static Genome shrunk(Genome g) {
        return sized(g, 0.9, 0.85, 0.8);
    }

    /** A body grown or shrunk whole: its length and parts by {@code by}, its girth by {@code girth} and its arch by {@code arch}. */
    static Genome sized(Genome g, double by, double girth, double arch) {
        List<SpineSegment> spine = new ArrayList<>();
        for (SpineSegment s : g.segments()) spine.add(new SpineSegment(s.t(), s.radius() * girth, s.pitchDeg() * arch, s.depth()));
        List<PartPlacement> parts = new ArrayList<>();
        for (PartPlacement p : g.parts()) parts.add(GenomeEdits.withScale(p, p.scale() * by));
        return new Genome(g.format(), g.id(), g.name(), g.author(), spine, g.spineLength() * by, parts,
                g.paint(), g.generation(), g.dnaSpent(), g.build());
    }

    /** Plans whose heads stay heavy and broad, with the classic eyes. */
    private static final java.util.Set<String> HEAVY = java.util.Set.of("grazer", "tank", "longneck", "brute", "humpback");

    /** The eye set that suits each plan's head, worn by about half of its species. */
    private static final java.util.Map<String, String> PLAN_EYES = java.util.Map.ofEntries(
            java.util.Map.entry("swimmer", "primordia:eyes_slit"), java.util.Map.entry("runner", "primordia:eyes_slit"), java.util.Map.entry("stalker", "primordia:eyes_slit"),
            java.util.Map.entry("strider", "primordia:eyes_slit"), java.util.Map.entry("crawler", "primordia:eyes_cluster"), java.util.Map.entry("critter", "primordia:eyes_cluster"),
            java.util.Map.entry("skitter", "primordia:eyes_cluster"), java.util.Map.entry("hopper", "primordia:eyes_turret"), java.util.Map.entry("stinger", "primordia:eyes_cluster"),
            java.util.Map.entry("rearer", "primordia:eyes_slit"), java.util.Map.entry("tyrant", "primordia:eyes_slit"));

    /**
     * Body build per plan, {lowest, highest} for torso depth, head width and head height: low and flat crawlers and
     * swimmers, deep and heavy grazers and tanks.
     */
    private static final java.util.Map<String, double[][]> PLAN_BUILD = java.util.Map.ofEntries(
            java.util.Map.entry("crawler", new double[][]{{0.6, 0.8}, {1.0, 1.2}, {0.8, 0.95}}),
            java.util.Map.entry("runner", new double[][]{{0.85, 1.1}, {0.85, 1.0}, {0.9, 1.05}}),
            java.util.Map.entry("grazer", new double[][]{{1.1, 1.35}, {0.95, 1.1}, {1.0, 1.2}}),
            java.util.Map.entry("swimmer", new double[][]{{0.65, 0.85}, {1.0, 1.25}, {0.8, 0.9}}),
            java.util.Map.entry("hopper", new double[][]{{1.0, 1.2}, {1.0, 1.15}, {1.0, 1.1}}),
            java.util.Map.entry("tank", new double[][]{{1.1, 1.4}, {0.9, 1.1}, {1.0, 1.15}}),
            java.util.Map.entry("critter", new double[][]{{0.8, 1.0}, {0.9, 1.1}, {0.9, 1.0}}),
            java.util.Map.entry("stalker", new double[][]{{0.65, 0.85}, {1.05, 1.25}, {0.8, 0.9}}),
            java.util.Map.entry("longneck", new double[][]{{1.1, 1.3}, {0.9, 1.05}, {0.95, 1.1}}),
            java.util.Map.entry("brute", new double[][]{{1.2, 1.45}, {1.0, 1.2}, {1.05, 1.25}}),
            java.util.Map.entry("skitter", new double[][]{{0.7, 0.9}, {0.95, 1.1}, {0.85, 0.95}}),
            java.util.Map.entry("strider", new double[][]{{0.9, 1.1}, {0.85, 1.0}, {0.9, 1.05}}),
            java.util.Map.entry("stinger", new double[][]{{0.6, 0.78}, {1.0, 1.2}, {0.8, 0.95}}),
            java.util.Map.entry("rearer", new double[][]{{0.8, 1.0}, {0.9, 1.1}, {0.9, 1.05}}),
            java.util.Map.entry("humpback", new double[][]{{1.15, 1.4}, {0.85, 1.0}, {0.95, 1.1}}),
            java.util.Map.entry("tyrant", new double[][]{{1.0, 1.2}, {1.05, 1.25}, {1.1, 1.3}}));

    private static dev.primordia.core.genome.BodyBuild build(RandomGenerator v, BodyPlan body) {
        double[][] r = PLAN_BUILD.getOrDefault(body.name(), new double[][]{{1, 1}, {1, 1}, {1, 1}});
        return new dev.primordia.core.genome.BodyBuild(range(v, r[0][0], r[0][1]), range(v, r[1][0], r[1][1]), range(v, r[2][0], r[2][1]));
    }

    /**
     * Appendages for each plan, by where they go: head details, back and shoulders, the tail's end, and the head and
     * torso forms that change the body's outline. A species wears one or two head details, one or two back pieces,
     * usually a tail end and a form, so silhouettes break into many limbs instead of one box. Parts native to the
     * biome are taken first.
     */
    private static final java.util.Map<String, String[][]> PLAN_PARTS = java.util.Map.ofEntries(
            java.util.Map.entry("crawler", new String[][]{{"antennae", "cheek_spines", "head_casque", "brow_ridges"}, {"detail_quills", "shoulder_spurs", "spikes_back"},
                    {"tail_blade", "detail_tail_club"}, {"torso_segments", "torso_keel"}}),
            java.util.Map.entry("runner", new String[][]{{"detail_crest", "ear_plates", "brow_ridges", "cheek_spines", "detail_horns"}, {"back_ridge", "shoulder_spurs"},
                    {"tail_blade", "tail_fins"}, {"torso_ruff", "head_dome", "torso_belly"}}),
            java.util.Map.entry("grazer", new String[][]{{"horns_ram", "detail_horns", "detail_antlers", "horn_single", "detail_frill"}, {"back_ridge", "body_plates"},
                    {"detail_tail_club"}, {"torso_hump", "head_jowls", "torso_belly"}}),
            java.util.Map.entry("swimmer", new String[][]{{"ear_plates", "chin_barbels", "head_cowl", "brow_ridges"}, {"spikes_back", "back_ridge"},
                    {"tail_fins"}, {"torso_keel"}}),
            java.util.Map.entry("hopper", new String[][]{{"ear_plates", "antennae", "detail_crest", "chin_barbels"}, {"detail_quills", "shoulder_spurs"},
                    {"tail_fins", "tail_blade"}, {"torso_ruff", "head_dome", "torso_belly"}}),
            java.util.Map.entry("tank", new String[][]{{"horns_ram", "horn_single", "detail_frill", "brow_ridges"}, {"body_plates", "spikes_back", "back_ridge"},
                    {"detail_tail_club"}, {"torso_shell", "torso_hump", "head_jowls"}}),
            java.util.Map.entry("critter", new String[][]{{"antennae", "ear_plates", "cheek_spines"}, {"detail_quills", "spikes_back"},
                    {"tail_blade", "tail_fins"}, {"torso_segments", "torso_belly"}}),
            java.util.Map.entry("stalker", new String[][]{{"ear_plates", "brow_ridges", "cheek_spines"}, {"spikes_back", "shoulder_spurs", "back_ridge"},
                    {"tail_blade", "tail_fins"}, {"torso_keel", "head_cowl"}}),
            java.util.Map.entry("longneck", new String[][]{{"detail_antlers", "horn_single", "ear_plates", "detail_crest"}, {"back_ridge", "body_plates"},
                    {"detail_tail_club", "tail_fins"}, {"torso_hump", "torso_belly"}}),
            java.util.Map.entry("brute", new String[][]{{"horns_ram", "horn_single", "brow_ridges"}, {"shoulder_spurs", "back_ridge", "body_plates"},
                    {"detail_tail_club"}, {"torso_hump", "head_jowls", "torso_ruff"}}),
            java.util.Map.entry("skitter", new String[][]{{"antennae", "cheek_spines"}, {"detail_quills", "spikes_back"},
                    {"tail_blade"}, {"torso_segments", "torso_shell"}}),
            java.util.Map.entry("strider", new String[][]{{"detail_antlers", "ear_plates", "detail_crest"}, {"back_ridge"},
                    {"tail_fins"}, {"torso_ruff", "head_dome"}}),
            java.util.Map.entry("stinger", new String[][]{{"antennae", "cheek_spines", "brow_ridges"}, {"body_plates", "shoulder_spurs", "spikes_back"},
                    {"tail_blade", "detail_tail_spikes"}, {"arm_pincer", "torso_segments"}}),
            java.util.Map.entry("rearer", new String[][]{{"antennae", "detail_crest", "detail_frill", "brow_ridges"}, {"back_ridge", "shoulder_spurs", "detail_sail"},
                    {"tail_blade", "tail_fins"}, {"arm_scythe", "head_cowl", "torso_keel"}}),
            java.util.Map.entry("humpback", new String[][]{{"ear_plates", "horns_ram", "detail_horns", "detail_antlers"}, {"back_ridge", "body_plates"},
                    {"detail_tail_club"}, {"torso_hump"}}),
            java.util.Map.entry("tyrant", new String[][]{{"brow_ridges", "detail_horns", "cheek_spines", "horn_single"}, {"back_ridge", "spikes_back", "detail_sail"},
                    {"tail_blade", "detail_tail_spikes"}, {"arm_claw", "head_jowls", "head_casque"}}));

    /** The most defence and health that dressing may add to a wild species. */
    static final double DRESS_DEFENCE = 1, DRESS_HEALTH = 3;

    /** How many parts a species takes from each group of {@link #PLAN_PARTS}: {fewest, most}. */
    private static final int[][] GROUP_COUNTS = {{1, 2}, {1, 2}, {0, 1}, {1, 1}};

    private static Genome dress(Genome g, RandomGenerator v, BodyPlan body, List<PartDefinition> nativeParts, PartLookup lookup) {
        String[][] groups = PLAN_PARTS.get(body.name());
        if (groups == null) return g;
        // Dressing is for looks: it may add a little toughness, never enough to change how many hits a species takes.
        var base = StatCalculator.profile(g, lookup).stats();
        java.util.Set<String> worn = new java.util.HashSet<>();
        for (PartPlacement p : g.parts()) worn.add(p.partId());
        boolean tailEnd = g.parts().stream().anyMatch(p -> p.seg() <= 0.01 && !p.partId().contains("leg"));
        for (int gi = 0; gi < groups.length; gi++) {
            if (gi == 2 && tailEnd) continue; // one tail end only
            int want = GROUP_COUNTS[gi][0] + v.nextInt(GROUP_COUNTS[gi][1] - GROUP_COUNTS[gi][0] + 1);
            List<PartDefinition> options = new ArrayList<>();
            for (String id : groups[gi]) lookup.get("primordia:" + id).ifPresent(options::add);
            // Native parts of the group come first, so a biome's look still shows.
            List<PartDefinition> natives = options.stream().filter(nativeParts::contains).toList();
            for (int k = 0; k < want && !options.isEmpty(); k++) {
                List<PartDefinition> from = !natives.isEmpty() && v.nextDouble() < 0.6 ? natives : options;
                PartDefinition d = from.get(v.nextInt(from.size()));
                if (!worn.add(d.id())) continue;
                Genome dressed = WildPool.add(g, d);
                var st = StatCalculator.profile(dressed, lookup).stats();
                if (st.defence() > base.defence() + DRESS_DEFENCE || st.health() > base.health() + DRESS_HEALTH) continue;
                g = dressed;
            }
        }
        return g;
    }

    private static double range(RandomGenerator rng, double lo, double hi) {
        return lo + rng.nextDouble() * (hi - lo);
    }

    /** True if the design passes every validator rule except unlocks and DNA, which don't apply to wild life. */
    public static boolean valid(Genome g, PartLookup lookup) {
        return problems(g, lookup).isEmpty() && StatCalculator.profile(g, lookup).canMove();
    }

    /** As {@link #valid}, but free of the size limits, which count the reach of arms: for the tall bodies of other planets. */
    public static boolean sound(Genome g, PartLookup lookup) {
        return problems(g, lookup).stream().allMatch(v -> v.code().equals("too_big")) && StatCalculator.profile(g, lookup).canMove();
    }

    private static List<GenomeValidator.Violation> problems(Genome g, PartLookup lookup) {
        List<String> ids = g.parts().stream().map(PartPlacement::partId).distinct().toList();
        // Wild bodies stay inside the Creature stage's cap: only players grow past it (BodyGrowth).
        var ctx = new GenomeValidator.PlayerContext(java.util.Set.copyOf(ids), Integer.MAX_VALUE,
                dev.primordia.core.progress.CreatureGoals.complexityCap(dev.primordia.core.progress.DnaRewards.MAX_LEVEL));
        return GenomeValidator.validate(null, g, lookup, ctx);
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

    /**
     * Natural hide colours, {hue 0..1, saturation, brightness}: tawny, dun, umber, rust, sand, olive, moss, slate,
     * charcoal, storm blue, clay, ash, pine and plum grey. Wild species and breeding pick from these instead of a free
     * hue, which is what made them read as toys. Player-picked colours stay free.
     */
    static final float[][] HIDES = {
            {0.097f, 0.45f, 0.60f}, {0.083f, 0.30f, 0.50f}, {0.061f, 0.50f, 0.40f}, {0.039f, 0.58f, 0.50f},
            {0.117f, 0.32f, 0.70f}, {0.21f, 0.38f, 0.42f}, {0.28f, 0.36f, 0.40f}, {0.60f, 0.20f, 0.44f},
            {0.69f, 0.14f, 0.30f}, {0.57f, 0.32f, 0.46f}, {0.022f, 0.45f, 0.48f}, {0.11f, 0.12f, 0.56f},
            {0.42f, 0.30f, 0.36f}, {0.83f, 0.16f, 0.38f}};
    /**
     * The one loud colour a species may carry, on small markings only, at full strength so it adds life: orange,
     * gold, teal, crimson, sky blue, violet and lime.
     */
    static final float[][] SIGNALS = {{0.06f, 0.85f, 0.95f}, {0.13f, 0.85f, 0.95f}, {0.48f, 0.80f, 0.85f}, {0.985f, 0.82f, 0.88f},
            {0.56f, 0.75f, 0.95f}, {0.77f, 0.65f, 0.90f}, {0.25f, 0.80f, 0.85f}};
    /** Markings for a dark detail colour: large ones are fine. */
    static final String[] PATTERNS = {"solid", "stripes", "spots", "saddle", "mottled", "banded_tail", "ridge", "belly", "gradient"};
    /** Markings for a signal colour: small ones only, so it covers under a tenth of the creature. */
    static final String[] SIGNAL_PATTERNS = {"ridge", "banded_tail", "spots", "glow_spots"};

    /** A random natural paint, for colour mutations in breeding. */
    public static Paint randomPaint(RandomGenerator rng) {
        return paint(rng);
    }

    /**
     * A natural paint: a hide colour with a little jitter, a belly that is a paler, greyer cousin of it (never a
     * second hue), and a detail that is a dark shade of the hide for 7 species in 10 and one signal colour for the
     * rest. Takes exactly seven floats and one int from the generator, as the old free-hue paint did, so every
     * species keeps the body it had.
     */
    static Paint paint(RandomGenerator rng) {
        float pick = rng.nextFloat(), dh = rng.nextFloat(), ds = rng.nextFloat(), db = rng.nextFloat();
        float signalRoll = rng.nextFloat(), signalPick = rng.nextFloat(), dark = rng.nextFloat();
        int patternRoll = rng.nextInt(4);
        float[] hide = HIDES[Math.min(HIDES.length - 1, (int) (pick * HIDES.length))];
        float hue = (hide[0] + (dh - 0.5f) * 0.03f + 1f) % 1f;
        float s = hide[1] * (0.85f + ds * 0.3f), v = hide[2] * (0.88f + db * 0.24f);
        int base = hsb(hue, s, v);
        // Pulled toward cream: warm hides keep their hue, cool ones only lean a little toward it.
        float ah = hue + (0.11f - hue) * (hue < 0.5f ? 0.5f : 0.15f);
        int accent = hsb(ah, s * 0.5f, Math.min(0.9f, v + 0.26f));
        boolean signal = signalRoll < 0.3f;
        int detail;
        String[] patterns;
        if (signal) {
            float[] sig = SIGNALS[Math.min(SIGNALS.length - 1, (int) (signalPick * SIGNALS.length))];
            detail = hsb(sig[0], sig[1], sig[2]);
            patterns = SIGNAL_PATTERNS;
        } else {
            detail = hsb(hue, 0.35f, 0.14f + dark * 0.08f);
            patterns = PATTERNS;
        }
        int which = (patternRoll + (int) (signalPick * 997)) % patterns.length;
        return new Paint(base, accent, detail, patterns[which]);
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
