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
    /** The zap part: a spark gland ({@link TidePoolLife}), found on Ringfins. */
    public static final String SPARK = "primordia:spark_gland";
    /** The poison-cloud part: an ink sac ({@link TidePoolLife}), found on Bloatfins. */
    public static final String INK = "primordia:ink_sac";
    /** The drain part: a sucker mouth ({@link TidePoolLife}), found on Leechlings. */
    public static final String SUCKER = "primordia:mouth_sucker";
    /** The turning part: cilia (Spore's cilia), found on Nippers. Much sharper turning, a slower top speed. */
    public static final String CILIA = "primordia:cilia";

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
        m.put(SPARK, MicroSwimmers.Kind.RINGFIN);
        m.put(INK, MicroSwimmers.Kind.BLOATFIN);
        m.put(SUCKER, MicroSwimmers.Kind.LEECHLING);
        m.put(CILIA, MicroSwimmers.Kind.NIPPER);
        m.put(OldOneRules.CREST, MicroSwimmers.Kind.OLD_ONE);
        FOUND_ON = java.util.Collections.unmodifiableMap(m);
    }

    /**
     * The choice at each growth step from 1 to 4: a hunter's part, then a grazer's. You pick one, unlocked free, and the
     * other can still be found on the swimmer that wears it. So both ways of living get a tool of their own at every size.
     */
    public static final List<List<String>> OFFERS = List.of(
            List.of("primordia:mouth_fangs", "primordia:spikes_back"),
            List.of(JET, "primordia:detail_quills"),
            List.of(BARB, SPARK),
            List.of(SUCKER, INK));

    /** The two parts to choose from on reaching this step; empty if it has no choice. */
    public static List<String> offerAt(int step) {
        return step >= 1 && step <= OFFERS.size() ? OFFERS.get(step - 1) : List.of();
    }

    /** Open choices are kept as one bit a step. */
    public static int withOffer(int offers, int step) {
        return offerAt(step).isEmpty() ? offers : offers | 1 << step;
    }

    public static int withoutOffer(int offers, int step) {
        return offers & ~(1 << step);
    }

    /** The lowest step with an open choice, or 0. */
    public static int firstOffer(int offers) {
        for (int s = 1; s <= OFFERS.size(); s++) if ((offers & 1 << s) != 0) return s;
        return 0;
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

    /** Cilia: swim speed they take off, as a share of base speed, and the extra chance a bite misses (sharp turns). */
    public static final double CILIA_SLOW = 0.15, CILIA_DODGE = 0.10;

    /** Swim speed this body's jet fins add and its cilia take off, as a share of base speed. */
    public static double swimSpeed(Genome g) {
        return jetSpeed(g) - (count(g, CILIA) > 0 ? CILIA_SLOW : 0);
    }

    /** Swim speed this body's jet fins add, as a share of base speed. */
    public static double jetSpeed(Genome g) {
        return Math.min(JET_MAX, count(g, JET) * JET_SPEED);
    }

    // ---- what the grown parts do in the water ---------------------------------------------------------------
    /*
     * Every swim part does one thing in the water, as each of Spore's cell parts has one job (cell-stage research,
     * point 5): a part you can't feel is a part you won't choose. Before this, side fins, the dorsal fin and the filter
     * mouth only changed the look (and side fins the legs on land).
     */
    public static final String SIDE_FIN = "primordia:fin_side", DORSAL_FIN = "primordia:fin_dorsal", FILTER_MOUTH = "primordia:mouth_filter";

    /** Chance per pair of side fins that a bite misses (they twist the body aside), and the most. */
    public static final double FIN_DODGE = 0.15, FIN_DODGE_MAX = 0.30;

    /** Chance this body's side fins dodge a bite. */
    public static double dodge(Genome g) {
        return Math.min(FIN_DODGE_MAX, count(g, SIDE_FIN) * FIN_DODGE) + (count(g, CILIA) > 0 ? CILIA_DODGE : 0);
    }

    /** Whether a bite misses, for a roll in [0, 1). */
    public static boolean dodges(Genome g, double roll) {
        return roll < dodge(g);
    }

    /**
     * The growth step hunters and big fish judge a Spawnling by. A dorsal fin raises the outline the way a fish
     * spreads its fins at a rival, so they treat it as one step bigger: Needlemaws and snapping fish give up a step
     * early, Lurkjaws at step 4. The Gulper is never fooled, and nothing too big for its own step starts chasing.
     */
    public static int apparentStep(Genome g, int step) {
        return count(g, DORSAL_FIN) > 0 ? Math.min(TidePoolRules.STEPS, step + 1) : step;
    }

    /**
     * Filter feeding, the third way to eat besides grazing bits and hunting (Thrive's filter feeders,
     * research/similar-games-routes-and-stage-links.md): a filter mouth held still in open deep water strains
     * plankton, {@link #FILTER_GROWTH} growth every {@link #FILTER_TICKS} ticks. That is about 30 growth a minute
     * against about 45 for chasing plant bits, and it only works out of cover, where hunters can see you: safe from
     * the chase, not from being found.
     */
    public static final int FILTER_TICKS = 40, FILTER_GROWTH = 1;
    /** Below this speed, in blocks a tick, a Spawnling counts as holding still. */
    public static final double STILL_SPEED = 0.03;

    /** Whether this body is filter feeding this tick. */
    public static boolean filters(Genome g, boolean deepWater, boolean inCover, double speed, boolean fullSize) {
        return !fullSize && deepWater && !inCover && speed < STILL_SPEED && count(g, FILTER_MOUTH) > 0;
    }

    /** Growth filtered so far that counts as one plant in the food log (a plant morsel's worth). */
    public static final int FILTER_PER_PLANT = TidePoolRules.PLANT_GROWTH;

    /**
     * The UI key for what a swim part does in the water, for the Swim Editor's tooltip (its land stats mean
     * nothing to a Spawnling). Null for a part that isn't a swim part.
     */
    public static String waterTipKey(String partId) {
        if (!isSwimPart(partId)) return null;
        return "editor.water." + partId.substring(partId.indexOf(':') + 1);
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
                newborn(seaPaint(rng, false)), 1, 0);
    }

    /** A newborn player has only a pattern that everybody has. */
    private static Paint newborn(Paint p) {
        return dev.primordia.core.genome.CoatPatterns.free(p.pattern()) ? p : new Paint(p.base(), p.accent(), p.detail(), "solid");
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
