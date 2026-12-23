package dev.primordia.core.voyage.talk;

import dev.primordia.core.faction.Bands;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Temperament;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules of a talk with an empire: the speaker's mood, which occasion an act is, what the town is told stands
 * between it and the next step, and what the speaker's people remember of the town. Pure.
 */
public final class TalkRules {
    private TalkRules() {}

    /** The meter from which a speaker is warm, and at or under which one is hostile whatever its temperament. */
    public static final int WARM_AT = EmpireRules.PACT_MIN, HOSTILE_AT = -40;
    /** An empire warns a town this far above the meter at which it declares war, and declares no sooner than a day after. */
    public static final int WARN_MARGIN = 15;
    /** What a town's first words move the meter by is in the temperament's deeds; a plea answered moves it by this. */
    public static final int SIDED = 8, SIDED_AGAINST = -8;
    /** The meter a town needs with an empire before it is asked for help. */
    public static final int PLEA_MIN = 10;

    /**
     * How the speaker feels.
     *
     * @param delta how far the meter moved in the act just done, or 0
     * @param fears whether the town is the stronger ({@link EmpireRules#givesIn})
     */
    public static Mood mood(Empire e, Stance stance, int meter, int delta, boolean fears) {
        if (fears && !e.core() && (stance == Stance.WAR || meter < 0)) return Mood.AFRAID;
        if (delta > 0 && stance != Stance.WAR) return Mood.PLEASED;
        if (stance == Stance.WAR) return Mood.HOSTILE;
        if (delta < 0) return meter < 0 ? Mood.HOSTILE : Mood.COLD;
        if (stance == Stance.ALLIED || meter >= WARM_AT) return Mood.WARM;
        if (meter <= HOSTILE_AT || warns(e, stance, meter) || EmpireRules.declares(e, stance, meter)) return Mood.HOSTILE;
        return meter < 0 ? Mood.COLD : Mood.WARY;
    }

    /** Whether an empire that is not yet at war with a town is close enough to it to say so. */
    public static boolean warns(Empire e, Stance stance, int meter) {
        return stance == Stance.NEUTRAL && !e.core() && meter <= e.temperament().declaresAt() + WARN_MARGIN;
    }

    /**
     * Whether an empire declares war on a town now: as {@link EmpireRules#declares}, and only if it warned the town
     * on an earlier day, so that no war comes without a call first.
     *
     * @param warnedDaysAgo days since its warning, or negative if it never gave one
     */
    public static boolean declaresNow(Empire e, Stance stance, int meter, long warnedDaysAgo) {
        return EmpireRules.declares(e, stance, meter) && warnedDaysAgo >= 1;
    }

    /** How a speaker's temperament takes a pilot's philosophy: "liked", "disliked" or "". */
    public static String regard(Empire e, Philosophy p) {
        if (p == null) return "";
        return p.likes.contains(e.trait()) ? "liked" : p.dislikes.contains(e.trait()) ? "disliked" : "";
    }

    /**
     * The occasion an act at a hail is.
     *
     * @param done   whether the server did it
     * @param delta  how far the meter moved
     * @param craved for a gift, whether it was the spice the empire craves
     * @param yes    for a demand, whether they gave in; for a ship, whether one was lent (not sent home)
     */
    public static Say reply(String act, boolean done, int delta, boolean craved, boolean yes) {
        if (!done) return Say.REFUSED;
        Say say = switch (act) {
            case "sell", "sellall" -> Say.SOLD;
            case "buy" -> Say.BOUGHT;
            case "gift" -> craved ? Say.GIFT_CRAVED : Say.GIFT;
            case "pact" -> Say.PACT;
            case "embassy" -> Say.EMBASSY;
            case "ally" -> Say.ALLIED;
            case "end" -> Say.ALLIANCE_ENDED;
            case "war" -> Say.WAR;
            case "peace" -> Say.PEACE;
            case "demand" -> yes ? Say.DEMAND_MET : Say.DEMAND_REFUSED;
            case "ship" -> yes ? Say.SHIP_LENT : Say.SHIP_HOME;
            case "star" -> Say.STAR_SOLD;
            case "job" -> Say.JOB_DONE;
            case "drop" -> Say.JOB_FAILED;
            case "licence", "buyship" -> Say.YARD_SOLD;
            case "tone_warm" -> Say.OPENING_WARM;
            case "tone_proud" -> Say.OPENING_PROUD;
            case "tone_plain" -> Say.OPENING_PLAIN;
            case "plea_yes" -> Say.PLEA_YES;
            case "plea_no" -> Say.PLEA_NO;
            case "sue_yes" -> Say.SUE_YES;
            case "sue_no" -> Say.SUE_NO;
            case "tribute_pay" -> Say.TRIBUTE_PAID;
            case "tribute_no" -> Say.TRIBUTE_WITHHELD;
            case "purse_yes" -> Say.PURSE_TAKEN;
            case "purse_no" -> Say.PURSE_DECLINED;
            case "giftmoney" -> Say.GIFT;
            case "ally_no" -> Say.ALLY_NO;
            case "star_refused" -> Say.STAR_REFUSED;
            case "star_insulted" -> Say.STAR_INSULTED;
            case "peace_honoured" -> Say.PEACE_HONOURED;
            case "peace_accepted" -> Say.PEACE_ACCEPTED;
            case "peace_unmoved" -> Say.PEACE_UNMOVED;
            case "peace_insulted" -> Say.PEACE_INSULTED;
            case "compliment" -> Say.COMPLIMENT;
            case "insult" -> Say.INSULT;
            default -> Say.DONE;
        };
        return honest(say, delta);
    }

    /** As {@link #reply}, saying "no effect" when the deed's kind could move them no further. */
    public static Say reply(String act, boolean done, int delta, boolean craved, boolean yes, boolean noEffect) {
        if (done && noEffect && delta == 0) return act.equals("gift") ? Say.GIFT_SHRUG : Say.NO_EFFECT;
        return reply(act, done, delta, craved, yes);
    }

    /** The occasion that may be spoken with this change of standing: itself, or a plain one if its claim would be false. */
    public static Say honest(Say say, int delta, boolean noEffect) {
        if (noEffect && delta == 0 && say.claim != Say.Claim.NONE) return say == Say.GIFT || say == Say.GIFT_CRAVED ? Say.GIFT_SHRUG : Say.NO_EFFECT;
        return honest(say, delta);
    }

    public static Say honest(Say say, int delta) {
        boolean ok = switch (say.claim) {
            case NONE -> true;
            case UP -> delta > 0;
            case DOWN -> delta < 0;
        };
        if (ok) return say;
        return say == Say.GIFT || say == Say.GIFT_CRAVED ? Say.GIFT_SHRUG : Say.DONE;
    }

    /**
     * Something a town can reach, or should fear, as its standing moves.
     *
     * @param id   pact, alliance, peace, parties, declares or breaks
     * @param at   the meter (or the count of war parties) it happens at
     * @param away how far off it is, always positive
     */
    public record Step(String id, int at, int away) {}

    /** What stands next on the meter for a town, nearest first; at most two. */
    public static List<Step> next(Empire e, Stance stance, int meter, boolean pact, int partiesBeaten) {
        List<Step> out = new ArrayList<>();
        switch (stance) {
            case NEUTRAL -> {
                if (e.core()) break;
                int declares = e.temperament().declaresAt();
                if (meter <= declares + 2 * WARN_MARGIN && meter > declares) out.add(new Step("declares", declares, meter - declares));
                if (!pact && meter < EmpireRules.PACT_MIN) out.add(new Step("pact", EmpireRules.PACT_MIN, EmpireRules.PACT_MIN - meter));
                if (meter < RelationRules.ALLY_MIN) out.add(new Step("alliance", RelationRules.ALLY_MIN, RelationRules.ALLY_MIN - meter));
            }
            case ALLIED -> {
                if (meter < 0) out.add(new Step("breaks", RelationRules.ALLIANCE_BREAKS, meter - RelationRules.ALLIANCE_BREAKS));
            }
            case WAR -> {
                if (meter < RelationRules.PEACE_MIN) out.add(new Step("peace", RelationRules.PEACE_MIN, RelationRules.PEACE_MIN - meter));
                if (!e.core() && partiesBeaten < EmpireRules.PARTIES_TO_PEACE) out.add(new Step("parties", EmpireRules.PARTIES_TO_PEACE, EmpireRules.PARTIES_TO_PEACE - partiesBeaten));
            }
        }
        out.sort(java.util.Comparator.comparingInt(Step::away));
        return out.size() > 2 ? new ArrayList<>(out.subList(0, 2)) : out;
    }

    // ---- standing -------------------------------------------------------------------------------------------

    /** The furthest the fit of a philosophy moves standing, either way. */
    public static final int FIT_MOST = 10;

    /** The band a standing is read in, for the label on the bar: the same five as every meter ({@link Bands}). */
    public static Reputation.Band band(int meter) {
        return Bands.current().band(meter);
    }

    /**
     * How a town's philosophy sits with an empire's temperament (Spore's personality term): what the philosophy likes
     * or dislikes ({@link Philosophy#standing}), and what the temperament itself likes of it, between -10 and 10.
     */
    public static int fit(Philosophy p, String trait, Temperament t) {
        if (p == null) return 0;
        int by = p.standing(trait) + t.likes().getOrDefault(p.id(), 0);
        return Math.max(-FIT_MOST, Math.min(FIT_MOST, by));
    }
}
