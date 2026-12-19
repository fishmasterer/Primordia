package dev.primordia.core.voyage;

import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Stance;

import java.util.Optional;

/**
 * How a town deals with an empire (voyage.md, "Empires and spice", layers 2 and 3): the same meter and the same
 * Neutral, Alliance and At war stances towns use with each other, moved by gifts of spice, by war and by whom you
 * befriend. Nothing here happens to a town with nobody on the planet (the anti-grind contract). Pure.
 */
public final class EmpireRules {
    private EmpireRules() {}

    /** What a lot of spice is worth as a gift: any spice, and the one the empire craves. */
    public static final int GIFT_LOT = 2, GIFT_CRAVED = 4;
    /** A war party is this many plus the planet's ring; the Gloam's is always {@link #GLOAM_PARTY}. */
    public static final int PARTY = 3, GLOAM_PARTY = 5;
    /** War parties a town beats before the empire asks for peace, and the lots of spice it pays to get it. */
    public static final int PARTIES_TO_PEACE = 3, TRIBUTE_LOTS = 4;
    /** Lots of its spice an empire gives a new ally, once. */
    public static final int ALLY_GIFT_LOTS = 4;
    /** Your meter with an empire when you ally with its enemy, or your ally goes to war with it. */
    public static final int ALLY_OF_ENEMY = -15;
    /** Your meter with every other empire when you ally with the Gloam. Their alliances with you end. */
    public static final int GLOAM_ALLY = -40;
    /** A Devout empire's meter with a town that declares a war on anyone but the Gloam. */
    public static final int DEVOUT_ON_WARMAKER = -10;
    /** An empire declares war on a town itself when the meter is this low: any empire, and a Warlike one. */
    public static final int EMPIRE_DECLARES = -60, WARLIKE_DECLARES = -35;
    /** How close a player must be to a post's envoy to deal with it. */
    public static final int REACH = 8;
    /** A post wakes (is built, its envoy steps out) when a player comes this close. */
    public static final int WAKE_RANGE = 64;
    /** DNA for the first time a player breaks the Gloam's cordon at the Kiln. */
    public static final int CORDON_DNA = 150;

    /** What a gift of {@code lots} of a spice is worth to an empire, before the ledger's cap and same-day halving. */
    public static int giftWorth(Spice s, int lots, Empire e) {
        int per = e.craved().filter(c -> c == s).isPresent() ? GIFT_CRAVED : GIFT_LOT;
        return Math.max(1, (int) Math.round(per * Math.max(0, lots) * e.traitOrTrader().gifts));
    }

    /** Whether an empire takes gifts in this stance. Only the Gloam take them from an enemy: it is the long road to them. */
    public static boolean takesGifts(Empire e, Stance stance) {
        return stance != Stance.WAR || e.core();
    }

    /** Whether an empire's post trades with a town in this stance. */
    public static boolean trades(Stance stance) {
        return stance != Stance.WAR;
    }

    public static int partySize(Empire e, int ring) {
        return e.core() ? GLOAM_PARTY : PARTY + Math.max(0, ring);
    }

    /** Whether an empire, meeting a town's player on a planet, declares war on that town itself. */
    public static boolean declares(Empire e, Stance stance, int meter) {
        return declares(e, stance, meter, false);
    }

    /** As above. An empire never declares war first on a town that has done its three favours ({@link FavourRules}). */
    public static boolean declares(Empire e, Stance stance, int meter, boolean friend) {
        if (friend) return false;
        if (stance != Stance.NEUTRAL || e.core()) return false;
        return meter <= (e.traitOrTrader() == Empire.Trait.WARLIKE ? WARLIKE_DECLARES : EMPIRE_DECLARES);
    }

    /** Whether an empire that has lost this many war parties to a town asks for peace. The Gloam never do. */
    public static boolean suesForPeace(Empire e, int partiesBeaten) {
        return !e.core() && partiesBeaten >= PARTIES_TO_PEACE;
    }

    /** What a town can ask of an empire's envoy. */
    public enum Ask { ALLY, END_ALLIANCE, WAR, PEACE }

    /** Why an ask is refused, or empty. The ledger checks the same things again when the stance is set. */
    public static Optional<String> refusal(Ask ask, Stance stance, int meter, boolean changedToday) {
        return refusal(ask, stance, meter, changedToday, false);
    }

    /** As above. A town that has done an empire's three favours allies at {@link FavourRules#FRIEND_ALLY_MIN}. */
    public static Optional<String> refusal(Ask ask, Stance stance, int meter, boolean changedToday, boolean friend) {
        boolean ok = switch (ask) {
            case ALLY -> stance == Stance.NEUTRAL;
            case END_ALLIANCE -> stance == Stance.ALLIED;
            case WAR -> stance != Stance.WAR;
            case PEACE -> stance == Stance.WAR;
        };
        if (!ok) return Optional.of("not_now");
        if (changedToday) return Optional.of("too_soon");
        if (ask == Ask.ALLY && meter < FavourRules.allyMin(friend)) return Optional.of("not_friendly");
        if (ask == Ask.PEACE && meter < RelationRules.PEACE_MIN) return Optional.of("still_hostile");
        return Optional.empty();
    }

    /**
     * Whether the Gloam come for a pilot who has just landed. They hold the way to the Kiln and strike anyone who
     * comes near it: at the Kiln itself, and on the last ring before it. They live only in the dying Kiln's dusk, so
     * they never come once it is rekindled, never onto Living land, and never for a town they are not at war with.
     */
    public static boolean gloamCome(Stance stance, int ring, boolean kilnLit, boolean onLivingLand) {
        return stance == Stance.WAR && !kilnLit && !onLivingLand && (ring == 0 || ring == 3);
    }

    /**
     * Whether the Gloam's cordon bars the Kiln's hearth: while any of its guard still stands by it. A town at peace
     * or allied with them is let through, and a rekindled Kiln has no cordon.
     */
    public static boolean cordonBars(Stance stance, boolean kilnLit, int guardsStanding) {
        return stance == Stance.WAR && !kilnLit && guardsStanding > 0;
    }
}
