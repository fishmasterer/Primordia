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
    // 0.15.3, lighter Impress (Sky found it too hard): like Spore's social mini-game, three copied displays win a
    // creature at equal power (two it likes), a slip costs little, and an unanswered wish is just a miss.
    public static final int WRONG = -5, DISLIKED = -10, NO_ANSWER = 0;
    /** Its favourite food, offered at any point in the encounter (more when it is asking for food), twice at most. */
    public static final int FOOD_ANSWER = 25, FOOD_WISHED = 40, MAX_FOOD_GIFTS = 2;
    /**
     * The calm way, after Minecraft's ocelot trust and ARK's passive taming: crouch near it in social stance and it
     * warms to you a little every second, ignoring its wishes; sprinting at it spooks it.
     */
    public static final int CALM_PER_SECOND = 3, SPRINT_SPOOK = -10;
    /** Base rapport for a copied display. */
    public static final int MATCH = 34;
    public static final int MAX_MISSES = 3;
    /** A wish lasts this long; a display key then rests this long. */
    public static final int WISH_TICKS = 120, DISPLAY_COOLDOWN_TICKS = 40;
    /** After a wish is copied, the next comes this much later: time for a teammate to copy it too, and add to it. */
    public static final int TEAM_PAUSE_TICKS = 30;
    /** It looks you over this long before it shows a mood, and each time you move about meanwhile it takes a little longer, up to the second of these. */
    public static final int WATCH_TICKS = 30, WATCH_MOST = 70;
    /** The right answer at the wrong moment (into its song, or as its light sinks) is worth this share. */
    public static final double OUT_OF_TIME = 0.6;
    /** How often it is shy when it might wish for something, what it is worth to keep low and still for it, and for how many seconds. A wrong answer always makes it shy. */
    public static final double SHY_CHANCE = 0.15;
    public static final int SETTLED = 20, SHY_SECONDS = 2;
    /** Once answered wrongly it draws back, and this much later shows how it feels about that. */
    public static final int HURT_PAUSE_TICKS = 40;
    /** Moving less than this in half a second is keeping still. */
    public static final double STILL = 0.25;

    /** How far from you it stands, from edge to edge, by its rapport from 0 to 1: far off at first, and within reach at the end. */
    public static double stands(double share) { return 5 - 4 * Math.max(0, Math.min(1, share)); }

    /** Other wild creatures this near someone who is befriending one keep back and look on. */
    public static final double HANGS_BACK = 10;

    /** How far from the player those keep, with the chosen one this far from them: always well behind it. */
    public static double hangsBack(double chosen) { return Math.max(5, Math.min(HANGS_BACK, chosen + 3)); }

    /** Ticks before another creature takes an interest by itself: after one lost interest, and after one was won, while you name it. */
    public static final int NEXT_AFTER_LOST = 60, NEXT_AFTER_WON = 20 * 12;

    /** Which of several takes an interest in you: the lowest is the nearest, and one you look at counts as much nearer. {@code ahead}: 1 straight ahead, -1 behind. */
    public static double notice(double distance, double ahead) { return distance * (2.2 - 1.2 * ahead); }

    public static final double FOOD_WISH_CHANCE = 0.1, LIKED_WISH_CHANCE = 0.7;
    /** Players in social stance this close start an encounter. */
    public static final double RANGE = 8;
    /** After walking away unimpressed, a creature ignores that player for a quarter of an in-game day. */
    public static final int SNUB_TICKS = 6000;
    /** An alpha takes this many times the rapport (Sky, 30 Dec 2026: "twice the right answers"). */
    public static final int ALPHA_GOAL = 2;
    /** At this share of it an alpha is hungry, and warms no further until someone feeds it what its kind eats. It says so, and this much later looks through what they carry. */
    public static final double ALPHA_HUNGERS = 0.5;
    public static final int ALPHA_SNIFFS = 40;

    /** The rapport that wins one over. */
    public static int goal(boolean alpha) { return alpha ? RAPPORT_GOAL * ALPHA_GOAL : RAPPORT_GOAL; }

    /** What it comes to: a hungry alpha stops where it gets hungry. */
    public static int held(int rapport, int goal, boolean hungry) { return hungry ? Math.min(rapport, (int) (goal * ALPHA_HUNGERS)) : rapport; }
    /**
     * A repeat impress pays this share of the creature's {@link DnaRewards#killBase} (0.18: pocket change, like
     * kills; the first impress of a species pays its study-ladder rung).
     */
    public static final double IMPRESS_DNA_SHARE = 0.8;
    /** DNA the first time you meet a new species: the study ladder's first rung. */
    public static final int NEW_SPECIES_DNA = dev.primordia.core.progress.StudyLadder.Rung.MEET.dna;
    /** After this many impresses of one species in a day, its DNA halves. (Kills use DnaRewards' recent-kill falloff.) */
    public static final int DAILY_IMPRESS_LIMIT = 5;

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

    /** How well your display lands: 1.0 at equal power, 0.1 per point of difference, between 0.75 and 1.5. */
    public static double quality(int yourPower, int theirPower) {
        return Math.max(0.75, Math.min(1.5, 1.0 + 0.1 * (yourPower - theirPower)));
    }

    /** Rapport for a correct display. */
    public static int match(double quality, boolean liked) {
        return match(quality, liked, 1.0);
    }

    /** Rapport for a correct display, scaled by the creature's rank (apexes 0.5). */
    public static int match(double quality, boolean liked, double rankGain) {
        return (int) Math.round(MATCH * quality * (liked ? 1.5 : 1.0) * rankGain);
    }

    /** Rapport for a wrong display. */
    public static int wrong(boolean disliked) {
        return disliked ? DISLIKED : WRONG;
    }

    /** DNA for befriending or impressing a creature, by its max health; halves past the daily limit. */
    public static int impressDna(double maxHealth, int impressedTodayBefore) {
        int dna = (int) Math.max(1, Math.round(IMPRESS_DNA_SHARE * DnaRewards.killBase(maxHealth, false, true)));
        return impressedTodayBefore >= DAILY_IMPRESS_LIMIT ? dna / 2 : dna;
    }

    // ---- the pack helps you impress (combat-allies-reputation plan, A5) -----------------------------------

    /** A pack creature this close that can make the same display joins in, adding this share, up to two of them. */
    public static final double PACK_DISPLAY_RANGE = 8, PACK_DISPLAY_SHARE = 0.25;
    public static final int PACK_DISPLAY_HELPERS = 2;

    /** Your display power with {@code helpers} pack creatures joining in. */
    public static int withPack(int power, int helpers) {
        if (power <= 0) return power;
        return (int) Math.round(power * (1 + PACK_DISPLAY_SHARE * Math.min(PACK_DISPLAY_HELPERS, Math.max(0, helpers))));
    }
}
