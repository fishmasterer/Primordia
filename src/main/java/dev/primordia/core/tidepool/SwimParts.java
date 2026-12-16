package dev.primordia.core.tidepool;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The parts a Spawnling can use in the Swim Editor, and the growth step that unlocks each. They are ordinary
 * creature parts, so they keep working on land and stay unlocked after crawling out: finishing the Tide Pool is a
 * head start of a few parts, not a separate part set.
 */
public final class SwimParts {
    private SwimParts() {}

    /** Part id to the growth step that unlocks it (0 = from hatching). Order is the Swim Editor's palette order. */
    public static final Map<String, Integer> UNLOCK_STEP;
    static {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("primordia:fin_tail", 0);
        m.put("primordia:mouth_basic", 0);
        m.put("primordia:eyes_basic", 0);
        m.put("primordia:fin_side", 1);
        m.put("primordia:mouth_filter", 1);
        m.put("primordia:eyes_stalk", 2);
        m.put("primordia:fin_dorsal", 3);
        m.put("primordia:eyes_compound", 4);
        UNLOCK_STEP = java.util.Collections.unmodifiableMap(m);
    }

    /** The attack part: a bony barb on the snout that adds to a Spawnling's bite. */
    public static final String BARB = "primordia:snout_barb";
    /** The speed part: a jet fin that makes a Spawnling swim faster. */
    public static final String JET = "primordia:fin_jet";

    /**
     * Swim parts that are found, not grown into: each comes only from a micro-swimmer that wears it, as 9 of Spore's 12
     * cell parts come from the cells that carry them (research/spore-density-check.md, gap 2). Part id to the kind
     * that wears it; the kind's designs always carry the part.
     */
    public static final Map<String, MicroSwimmers.Kind> FOUND_ON;
    static {
        Map<String, MicroSwimmers.Kind> m = new LinkedHashMap<>();
        m.put(JET, MicroSwimmers.Kind.GRAZER);
        m.put("primordia:mouth_fangs", MicroSwimmers.Kind.HUNTER);
        m.put("primordia:detail_quills", MicroSwimmers.Kind.STINGBELL);
        m.put("primordia:spikes_back", MicroSwimmers.Kind.SHELLMITE);
        m.put(BARB, MicroSwimmers.Kind.LURKJAW);
        FOUND_ON = java.util.Collections.unmodifiableMap(m);
    }

    /** Chance that a micro-swimmer you kill leaves one of its found parts you lack. */
    public static final double FIND_CHANCE = 0.4;
    /** Bite added per snout barb, in half-hearts, and the most barbs can add. */
    public static final float BARB_BITE = 0.75f, BARB_MAX = 1.5f;
    /** Swim speed added per jet fin, as a share of base speed, and the most. */
    public static final double JET_SPEED = 0.12, JET_MAX = 0.24;

    /** Whether the Swim Editor offers this part at all. */
    public static boolean isSwimPart(String partId) {
        return UNLOCK_STEP.containsKey(partId) || FOUND_ON.containsKey(partId);
    }

    /** Whether a Spawnling at {@code step} with these unlocks may use the part: grown into, or found. */
    public static boolean usable(String partId, int step, java.util.Collection<String> unlocked) {
        Integer s = UNLOCK_STEP.get(partId);
        if (s != null) return s <= step;
        return FOUND_ON.containsKey(partId) && unlocked.contains(partId);
    }

    /** Swim parts unlocked at or before {@code step}. */
    public static Set<String> unlockedAt(int step) {
        Set<String> out = new TreeSet<>();
        UNLOCK_STEP.forEach((id, s) -> { if (s <= step) out.add(id); });
        return out;
    }

    /** Swim parts that {@code step} newly unlocks. */
    public static Set<String> newAt(int step) {
        Set<String> out = new TreeSet<>();
        UNLOCK_STEP.forEach((id, s) -> { if (s == step) out.add(id); });
        return out;
    }

    /** Whether every part of a body is a swim part this Spawnling may use: what the Swim Editor may save. */
    public static boolean allowed(Genome g, int step, java.util.Collection<String> unlocked) {
        for (PartPlacement p : g.parts()) if (!usable(p.partId(), step, unlocked)) return false;
        return true;
    }

    /**
     * What a killed micro-swimmer leaves: one found part it wears that the Spawnling lacks, picked with {@code roll}
     * in [0, 1) against {@link #FIND_CHANCE}. Empty when the roll misses or it wears nothing new.
     */
    public static java.util.Optional<String> dropFrom(Genome victim, java.util.Collection<String> unlocked, double roll, double pick) {
        if (roll >= FIND_CHANCE) return java.util.Optional.empty();
        List<String> wears = new java.util.ArrayList<>();
        for (PartPlacement p : victim.parts())
            if (FOUND_ON.containsKey(p.partId()) && !unlocked.contains(p.partId()) && !wears.contains(p.partId())) wears.add(p.partId());
        if (wears.isEmpty()) return java.util.Optional.empty();
        return java.util.Optional.of(wears.get(Math.min(wears.size() - 1, (int) (pick * wears.size()))));
    }

    static int count(Genome g, String part) {
        int n = 0;
        for (PartPlacement p : g.parts()) if (p.partId().equals(part)) n++;
        return n;
    }

    /** Bite this body's snout barbs add, in half-hearts. */
    public static float barbBite(Genome g) {
        return Math.min(BARB_MAX, count(g, BARB) * BARB_BITE);
    }

    /** Swim speed this body's jet fins add, as a share of base speed. */
    public static double jetSpeed(Genome g) {
        return Math.min(JET_MAX, count(g, JET) * JET_SPEED);
    }

    /**
     * The body shapes a Spawnling can hatch with. Every one uses only the step 0 parts, so they all play the same;
     * they only look different, the way cell-stage creatures share a few starting parts but never a silhouette.
     * Each row is segment radii from tail to head and the spine length.
     */
    public static final List<double[]> STARTER_SHAPES = List.of(
            new double[]{0.15, 0.24, 0.20, 0.8},          // tadpole
            new double[]{0.14, 0.28, 0.22, 0.6},          // round blob
            new double[]{0.10, 0.16, 0.18, 0.15, 1.1},    // eel
            new double[]{0.12, 0.20, 0.27, 0.75},         // big head
            new double[]{0.09, 0.22, 0.13, 0.9});         // dart

    /** The shape names, in the order of {@link #STARTER_SHAPES}. */
    public static final List<String> STARTER_SHAPE_NAMES = List.of("tadpole", "blob", "eel", "big head", "dart");

    /**
     * The body a Spawnling hatches with: a small swimmer with a tail fin, a small mouth and two eyes. Its shape,
     * proportions, eye set and colours come from the player, so every player hatches as their own creature, and
     * the same player always hatches looking like themselves.
     */
    public static Genome starter(UUID author, String name) {
        java.util.Random rng = new java.util.Random(author.getMostSignificantBits() * 31 + author.getLeastSignificantBits());
        double[] shape = STARTER_SHAPES.get(rng.nextInt(STARTER_SHAPES.size()));
        int n = shape.length - 1;
        List<SpineSegment> segs = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            double r = shape[i] * (0.9 + rng.nextDouble() * 0.2);
            segs.add(new SpineSegment((double) i / (n - 1), Math.round(r * 1000) / 1000.0, 0));
        }
        double length = shape[n] * (0.92 + rng.nextDouble() * 0.16);
        double eyeSeg = 0.82 + rng.nextDouble() * 0.12, eyeAngle = 25 + rng.nextDouble() * 35;
        return new Genome(Genome.CURRENT_FORMAT, UUID.randomUUID(), name, author, segs, length,
                List.of(new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.85 + rng.nextDouble() * 0.45, false),
                        new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.25, false),
                        new PartPlacement("primordia:eyes_basic", eyeSeg, eyeAngle, Vec3.ZERO, 0.85 + rng.nextDouble() * 0.4, true)),
                seaPaint(rng, false), 1, 0);
    }

    private static final String[] SEA_PATTERNS = {"belly", "spots", "stripes", "gradient", "solid"};

    /**
     * A bright sea colouring: any hue, fairly saturated, with a pale accent and a dark detail. Small sea life is
     * vivid (think reef fish and cell-stage creatures), unlike the earthy colours of wild land creatures.
     * {@code fierce} keeps to warm or murky hues, so hunters read as danger at a glance.
     */
    public static Paint seaPaint(java.util.random.RandomGenerator rng, boolean fierce) {
        float hue = fierce ? (rng.nextBoolean() ? rng.nextFloat() * 0.1f : 0.9f + rng.nextFloat() * 0.1f) : rng.nextFloat();
        int base = hsb(hue, 0.45f + rng.nextFloat() * 0.3f, fierce ? 0.35f + rng.nextFloat() * 0.2f : 0.5f + rng.nextFloat() * 0.3f);
        int accent = hsb((hue + 0.05f + rng.nextFloat() * 0.25f) % 1f, 0.2f + rng.nextFloat() * 0.4f, 0.85f + rng.nextFloat() * 0.15f);
        int detail = hsb(hue, 0.4f, 0.1f + rng.nextFloat() * 0.12f);
        return new Paint(base, accent, detail, SEA_PATTERNS[rng.nextInt(SEA_PATTERNS.length)]);
    }

    static int hsb(float h, float s, float b) {
        float hh = (h % 1f + 1f) % 1f * 6;
        int i = (int) Math.floor(hh) % 6;
        float f = hh - (float) Math.floor(hh), p = b * (1 - s), q = b * (1 - f * s), t = b * (1 - (1 - f) * s);
        float[] c = switch (i) {
            case 0 -> new float[]{b, t, p};
            case 1 -> new float[]{q, b, p};
            case 2 -> new float[]{p, b, t};
            case 3 -> new float[]{p, q, b};
            case 4 -> new float[]{t, p, b};
            default -> new float[]{b, p, q};
        };
        return (Math.round(c[0] * 255) << 16) | (Math.round(c[1] * 255) << 8) | Math.round(c[2] * 255);
    }
}
