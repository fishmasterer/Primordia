package dev.primordia.core.genome;

import dev.primordia.core.wild.spawn.Niche.Bucket;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How rare each coat pattern is and who may wear it. Three are anybody's from the start ({@link #OPEN}). The rest, common ones
 * too, a player learns from a creature that wears it, by befriending one or by bonding with its species, and then keeps for good.
 * What is learnt goes with the parts a player has unlocked, under a name of its own ({@link #unlockId}), so it is saved
 * and sent as they are.
 */
public final class CoatPatterns {
    private CoatPatterns() {}

    /** What a pattern's unlock starts with; no part's id does. */
    public static final String PREFIX = "pattern:";

    /** What everybody may wear from the start. */
    public static final List<String> OPEN = List.of("solid", "stripes", "spots");

    private static final Map<String, Bucket> TIERS = new LinkedHashMap<>();

    static {
        tier(Bucket.COMMON, "solid", "gradient", "belly", "stripes", "spots", "saddle", "ridge", "mottled", "banded_tail", "speckles", "brindle", "streaks",
                "chevrons", "blots", "cape", "dipped", "socks", "points", "blaze", "collar", "dorsal", "flank", "okapi", "frosted");
        tier(Bucket.UNCOMMON, "bands", "lines", "dapple", "patches", "belt", "marbled", "diamonds");
        tier(Bucket.RARE, "rosettes", "net", "scales", "mask", "cheetah");
        tier(Bucket.VERY_RARE, "warning", "eyespots", "glow_spots");
    }

    private static void tier(Bucket tier, String... kinds) {
        for (String k : kinds) TIERS.put(k, tier);
    }

    /** Every pattern, commonest first. */
    public static List<String> all() {
        return List.copyOf(TIERS.keySet());
    }

    public static List<String> of(Bucket tier) {
        List<String> out = new ArrayList<>();
        TIERS.forEach((k, t) -> { if (t == tier) out.add(k); });
        return out;
    }

    /** A paint's pattern by its own name: "calm_spots" (a wild coat) is spots, and one no painter knows is plain. */
    public static String kind(String pattern) {
        if (pattern == null) return "solid";
        int one = pattern.indexOf('~');
        if (one >= 0) pattern = pattern.substring(0, one);
        String kind = pattern.startsWith("calm_") ? pattern.substring(5) : pattern;
        return TIERS.containsKey(kind) ? kind : "solid";
    }

    /** How many different looks the animals of one wild species have. */
    public static final int INDIVIDUALS = 4;

    /** Which of its species' looks an animal has ("calm_spots~2"); 0 is the species' own, and a player's design has only that. */
    public static int individual(String pattern) {
        int at = pattern == null ? -1 : pattern.indexOf('~');
        return at < 0 || at + 2 != pattern.length() ? 0 : Math.floorMod(pattern.charAt(at + 1) - '0', INDIVIDUALS);
    }

    /** One animal of a wild species: its marks sit elsewhere than on the next one, and its coat is a little lighter, darker or warmer. */
    public static Genome individual(Genome species, long roll) {
        Paint p = species.paint();
        int n = (int) Math.floorMod(roll, (long) INDIVIDUALS);
        if (n == 0 || p == null || p.pattern() == null || !p.pattern().startsWith("calm") || p.pattern().indexOf('~') >= 0) return species;
        double[] hsv = PaintColours.toHsv(p.base());
        int base = PaintColours.fromHsv(hsv[0] + (n == 3 ? 0.03 : n == 1 ? -0.02 : 0.008), Math.min(1, hsv[1] * (n == 2 ? 0.66 : n == 1 ? 1.1 : 0.95)),
                Math.min(1, hsv[2] * (n == 1 ? 0.68 : n == 2 ? 1.28 : 0.86)));
        return GenomeEdits.withPaint(species, new Paint(base, p.accent(), p.detail(), p.pattern() + "~" + n));
    }

    public static Bucket tier(String pattern) {
        return TIERS.get(kind(pattern));
    }

    /** Whether anybody may wear it. */
    public static boolean free(String pattern) {
        return OPEN.contains(kind(pattern));
    }

    /** Whether a player with these unlocks may put it on. */
    public static boolean known(String pattern, Set<String> unlocked) {
        return free(pattern) || unlocked.contains(unlockId(pattern));
    }

    /** Every pattern a player with these unlocks may put on. */
    public static List<String> known(Set<String> unlocked) {
        return TIERS.keySet().stream().filter(p -> known(p, unlocked)).toList();
    }

    /** {@code to}, but still with the pattern of {@code from} where a player with these unlocks may not put on its own. */
    public static Paint allowed(Paint from, Paint to, Set<String> unlocked) {
        return known(to.pattern(), unlocked) || kind(to.pattern()).equals(kind(from.pattern())) ? to : new Paint(to.base(), to.accent(), to.detail(), from.pattern());
    }

    public static String unlockId(String pattern) {
        return PREFIX + kind(pattern);
    }

    public static boolean isUnlock(String id) {
        return id.startsWith(PREFIX);
    }

    /** How many of a player's unlocks are parts of a body and not patterns. */
    public static int parts(java.util.Collection<String> unlocked) {
        return (int) unlocked.stream().filter(id -> !isUnlock(id)).count();
    }
}
