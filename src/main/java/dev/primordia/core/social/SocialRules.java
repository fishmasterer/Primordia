package dev.primordia.core.social;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.progress.DnaRewards;

import java.util.EnumMap;
import java.util.Map;

/**
 * The Impress encounter: a wild creature wishes for a display, you answer with one your parts can perform,
 * and a rapport meter fills to befriend it. All numbers live here so they are testable and tuned in one place.
 */
public final class SocialRules {
    private SocialRules() {}

    public static final int MAX_POWER = 6;
    public static final int RAPPORT_GOAL = 100;
    public static final int WRONG = -10, DISLIKED = -20, NO_ANSWER = -5, FOOD_ANSWER = 15;
    public static final int MAX_MISSES = 3;
    /** A wish lasts this long; a display key then rests this long. */
    public static final int WISH_TICKS = 80, DISPLAY_COOLDOWN_TICKS = 40;
    public static final double FOOD_WISH_CHANCE = 0.1, LIKED_WISH_CHANCE = 0.7;
    /** Players in social stance this close start an encounter. */
    public static final double RANGE = 8;
    /** After walking away unimpressed, a creature ignores that player for one in-game day. */
    public static final int SNUB_TICKS = 24000;
    /** Alphas are harder to impress. */
    public static final double ALPHA_GAIN = 0.75;
    /** A befriend is worth this many kills of the same creature (it takes about that much longer). */
    public static final int IMPRESS_DNA_MULTIPLIER = 3;
    /** DNA the first time you befriend or defeat any member of a new species. */
    public static final int NEW_SPECIES_DNA = 20;
    /** After this many impresses (or kills) of one species in a day, its DNA halves. */
    public static final int DAILY_IMPRESS_LIMIT = 5, DAILY_KILL_LIMIT = 10;

    /** A body's power in each display: the sum over its parts, capped at 6. Every body can call a little. */
    public static Map<Display, Integer> powers(Genome g, PartLookup parts) {
        Map<Display, Integer> out = new EnumMap<>(Display.class);
        for (Display d : Display.values()) out.put(d, 0);
        for (PartPlacement p : g.parts()) {
            parts.get(p.partId()).ifPresent(def -> {
                if (def.display().isNone()) return;
                Display.of(def.display().type()).ifPresent(d -> out.merge(d, def.display().power() * p.instances(), Integer::sum));
            });
        }
        out.replaceAll((d, v) -> Math.min(MAX_POWER, d == Display.CALL ? Math.max(1, v) : v));
        return out;
    }

    /** Total social power of a body: how hard it is to impress. */
    public static int totalPower(Map<Display, Integer> powers) {
        return Math.max(1, Math.min(MAX_POWER, powers.values().stream().mapToInt(Integer::intValue).sum()));
    }

    /** How well your display lands: 1.0 at equal power, 0.1 per point of difference, between 0.5 and 1.5. */
    public static double quality(int yourPower, int theirPower) {
        return Math.max(0.5, Math.min(1.5, 1.0 + 0.1 * (yourPower - theirPower)));
    }

    /** Rapport for a correct display. */
    public static int match(double quality, boolean liked, boolean alpha) {
        double v = 25 * quality * (liked ? 1.5 : 1.0);
        if (alpha) v *= ALPHA_GAIN;
        return (int) Math.round(v);
    }

    /** Rapport for a wrong display. */
    public static int wrong(boolean disliked) {
        return disliked ? DISLIKED : WRONG;
    }

    /** DNA for befriending or impressing a creature, by its max health; halves past the daily limit. */
    public static int impressDna(double maxHealth, int impressedTodayBefore) {
        int dna = IMPRESS_DNA_MULTIPLIER * DnaRewards.kill(maxHealth, false, true);
        return impressedTodayBefore >= DAILY_IMPRESS_LIMIT ? dna / 2 : dna;
    }

    /** Kill DNA after the daily limit for one species. */
    public static int killDna(int baseDna, int killedTodayBefore) {
        return killedTodayBefore >= DAILY_KILL_LIMIT ? Math.max(1, baseDna / 2) : baseDna;
    }
}
