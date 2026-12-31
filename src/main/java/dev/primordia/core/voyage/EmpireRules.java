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
    /** How close a player must be to a post's envoy to deal with it. */
    public static final int REACH = 8;
    /** A post wakes (is built, its envoy steps out) when a player comes this close. */
    public static final int WAKE_RANGE = 64;
    /** DNA for the first time a player breaks the Gloam's cordon at the Kiln. */
    public static final int CORDON_DNA = 150;

    /** What a gift of {@code lots} of a spice is worth to an empire, before the ledger's cap and same-day halving. */
    public static int giftWorth(Spice s, int lots, Empire e) {
        int per = e.craved().filter(c -> c == s).isPresent() ? GIFT_CRAVED : GIFT_LOT;
        return Math.max(1, (int) Math.round(per * Math.max(0, lots) * e.temperament().gifts()));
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
        if (stance != Stance.NEUTRAL || e.core()) return false;
        return meter <= e.temperament().declaresAt();
    }

    /** Whether an empire that has lost this many war parties to a town asks for peace. The Gloam never do. */
    public static boolean suesForPeace(Empire e, int partiesBeaten) {
        return !e.core() && partiesBeaten >= PARTIES_TO_PEACE;
    }

    /** What a town can ask of an empire's envoy. */
    public enum Ask { ALLY, END_ALLIANCE, WAR, PEACE }

    /** Why an ask is refused, or empty. The ledger checks the same things again when the stance is set. */
    public static Optional<String> refusal(Ask ask, Stance stance, int meter, boolean changedToday) {
        boolean ok = switch (ask) {
            case ALLY -> stance == Stance.NEUTRAL;
            case END_ALLIANCE -> stance == Stance.ALLIED;
            case WAR -> stance != Stance.WAR;
            case PEACE -> stance == Stance.WAR;
        };
        if (!ok) return Optional.of("not_now");
        if (changedToday) return Optional.of("too_soon");
        if (ask == Ask.ALLY && meter < RelationRules.ALLY_MIN) return Optional.of("not_friendly");
        if (ask == Ask.PEACE && meter < RelationRules.PEACE_MIN) return Optional.of("still_hostile");
        return Optional.empty();
    }

    /**
     * Whether the Gloam come for a pilot who has just landed. They hold the way to the Kiln and strike anyone who
     * comes near it: at the Kiln itself, and on the last ring before it. They live only in the dying Kiln's dusk, so
     * they never come for a town that has lit it, never onto Living land, and never for a town they are not at war with.
     */
    public static boolean gloamCome(Stance stance, int ring, boolean townLitKiln, boolean onLivingLand) {
        return stance == Stance.WAR && !townLitKiln && !onLivingLand && (ring == 0 || ring == 3);
    }

    /**
     * Whether the Gloam's cordon bars the Kiln's hearth: while any of its guard still stands by it. A town at peace
     * or allied with them is let through, and so is one that has lit the Kiln before.
     */
    public static boolean cordonBars(Stance stance, boolean townLitKiln, int guardsStanding) {
        return stance == Stance.WAR && !townLitKiln && guardsStanding > 0;
    }

    // ---- pacts, embassies, demands and stars -------------------------------------------------------------------

    /** The meter a trade pact needs, and what its posts pay on top. */
    public static final int PACT_MIN = 20;
    public static final double PACT_PAYS = 1.1;
    /** Lots sold along a pact before the empire will sell a star, and what it asks: this and this much for each planet there. */
    public static final int LOTS_FOR_STAR = 30, STAR_PRICE = 4_800, STAR_PER_PLANET = 800;
    /** An embassy's price, and what it adds to the meter each dawn. */
    public static final int EMBASSY_PRICE = 1_600, EMBASSY_A_DAY = 1;
    /** Days between one demand and the next, the lots of spice a met one brings, and what each answer does to the meter. */
    public static final int DEMAND_DAYS = 7, DEMAND_LOTS = 2, DEMAND_MET = -15, DEMAND_REFUSED = -10;
    /** Days an alliance lasts before the ally may give a border star, once. */
    public static final int GIFT_STAR_DAYS = 10;
    /** Raiders in a Gloam raid on a pilot at a star by their border. */
    public static final int GLOAM_RAID = 2;

    /** Why a trade pact is refused, or empty. */
    public static Optional<String> pactRefusal(Empire e, Stance stance, int meter, boolean had) {
        if (had || e.core() || stance == Stance.WAR) return Optional.of("not_now");
        return meter < PACT_MIN ? Optional.of("no_pact") : Optional.empty();
    }

    /** Why an embassy is refused, or empty. */
    public static Optional<String> embassyRefusal(Empire e, Stance stance, boolean had, boolean badges, int money) {
        if (had || e.core() || stance == Stance.WAR) return Optional.of("not_now");
        if (!badges) return Optional.of("no_badge");
        return money < EMBASSY_PRICE ? Optional.of("no_money") : Optional.empty();
    }

    /** Credits for a Monolith: a few good loads of spice. */
    public static final int MONOLITH_PRICE = 12_000;

    /** How many of Spore's sporebucks one of our credits stands for: its Embassy cost 500,000 and ours {@link #EMBASSY_PRICE}. */
    public static final double SPOREBUCKS = 500_000.0 / EMBASSY_PRICE;

    /** Our price for something Spore sold for this many sporebucks: the same for every tool and thing bought since. */
    public static int fromSpore(int sporebucks) {
        return (int) Math.max(1, Math.round(sporebucks / SPOREBUCKS));
    }

    /** What an Uber Turret costs (Spore: 750,000). */
    public static final int UBER_TURRET = fromSpore(750_000);

    /** Whether an empire of this temperament raids the colonies of a town it is at war with: in Spore Traders and Diplomats never do. */
    public static boolean raidsColonies(String trait) {
        return !trait.equals("trader") && !trait.equals("envoy");
    }

    /** Whether an empire of this temperament sells Monoliths: those who collect and those who build. */
    public static boolean sellsMonoliths(String trait) {
        return trait.equals("scholar") || trait.equals("builder");
    }

    /** Why a Monolith isn't sold, or empty. */
    public static Optional<String> monolithRefusal(Empire e, Stance stance, int money) {
        if (!sellsMonoliths(e.trait()) || stance == Stance.WAR) return Optional.of("not_now");
        return money < MONOLITH_PRICE ? Optional.of("no_money") : Optional.empty();
    }

    /** Why nothing can be demanded, or empty. {@code sinceLast} is in days, or negative if nothing ever was. */
    public static Optional<String> demandRefusal(Empire e, Stance stance, long sinceLast) {
        if (e.core() || stance != Stance.NEUTRAL) return Optional.of("not_now");
        return sinceLast >= 0 && sinceLast < DEMAND_DAYS ? Optional.of("demanded") : Optional.empty();
    }

    /**
     * Whether an empire gives in to a demand: when the town is the stronger. A town counts its stars, its allies and
     * the war parties it has ever beaten; an empire its stars, and three more if it is one that fights.
     */
    public static boolean givesIn(Empire e, int empireStars, int townStars, int allies, int partiesBeaten) {
        return townStars + 2 * allies + partiesBeaten > empireStars + (e.temperament().fights() ? 3 : 0);
    }

    /** Why a star can't be bought, or empty. */
    public static Optional<String> buyRefusal(boolean pact, int lots, boolean home, int money, int price) {
        if (!pact || lots < LOTS_FOR_STAR) return Optional.of("not_offered");
        if (home) return Optional.of("home_star");
        return money < price ? Optional.of("no_money") : Optional.empty();
    }

    public static int starPrice(int planets) {
        return STAR_PRICE + STAR_PER_PLANET * planets;
    }

    /** Whether a warm meter cools for want of a visit: never into the cold, and only for those who mind. */
    public static boolean bored(Empire e, int meter, long daysSince) {
        int after = e.temperament().boredAfter();
        return after > 0 && meter > 0 && daysSince > after;
    }
}
