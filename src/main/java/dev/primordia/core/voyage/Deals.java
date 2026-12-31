package dev.primordia.core.voyage;

import dev.primordia.core.faction.RelationRules;

import java.util.Optional;
import java.util.SplittableRandom;

/**
 * The deals of an empire's comm screen (brief H, after Spore's comm actions): gifts of credits in three sizes, an
 * alliance asked for and rolled, a star bought by an offer once a pact's bar has filled, and peace bought with an
 * offer. Every price comes from one table by the empire's wealth tier, so it can be retuned in one place. Pure.
 */
public final class Deals {
    private Deals() {}

    // ---- wealth ------------------------------------------------------------------------------------------------

    /** An empire's wealth tier, 1 to 4, from the stars it holds (1, 2 to 3, 4 to 6, 7 and up). Core empires are 4. */
    public static int tier(int starsHeld, boolean core) {
        if (core || starsHeld >= 7) return 4;
        if (starsHeld >= 4) return 3;
        return starsHeld >= 2 ? 2 : 1;
    }

    /**
     * Prices by tier, in credits. A gift's three sizes; a star's base, per planet and per level of its best planet;
     * and the base an empire's sum for peace and its tribute are worked from.
     */
    public record Prices(int giftSmall, int giftFair, int giftGenerous, int starBase, int starPerPlanet, int starPerLevel, int peaceBase) {
        public int gift(int size) {
            return switch (size) {
                case 0 -> giftSmall;
                case 1 -> giftFair;
                default -> giftGenerous;
            };
        }
    }

    /** A row of prices written at Spore's size, in credits. */
    private static Prices prices(int small, int fair, int generous, int star, int planet, int level, int peace) {
        return new Prices(SpaceTuning.price(small), SpaceTuning.price(fair), SpaceTuning.price(generous), SpaceTuning.price(star),
                SpaceTuning.price(planet), SpaceTuning.price(level), SpaceTuning.small(peace));
    }

    /** One row a tier, index 0 for tier 1. */
    public static final Prices[] PRICES = {
            prices(150_000, 375_000, 900_000, 1_250_000, 200_000, 125_000, 40_000),
            prices(225_000, 562_500, 1_350_000, 1_700_000, 250_000, 150_000, 60_000),
            prices(300_000, 750_000, 1_800_000, 2_200_000, 300_000, 200_000, 80_000),
            prices(450_000, 1_125_000, 2_700_000, 2_800_000, 375_000, 250_000, 120_000),
    };

    public static Prices prices(int tier) {
        return PRICES[Math.max(1, Math.min(PRICES.length, tier)) - 1];
    }

    // ---- gifts -------------------------------------------------------------------------------------------------

    /** What breaking an alliance is worth to each of that empire's own allies, as a size of {@code deal_broken}. */
    public static final double HEARD_BROKEN = 0.5;

    /** The three gift sizes, as names for the buttons and the size each gift event carries. */
    public static final String[] GIFTS = {"small", "fair", "generous"};
    public static final double[] GIFT_SIZE = {1, 2.5, 6};

    /** How many more gifts of this worth would still be taken to heart before a cap: rounded down, never negative. */
    public static int giftsLeft(double room, double worth) {
        if (worth <= 0 || room <= 0) return 0;
        return (int) Math.floor(room / worth + 1e-9);
    }

    // ---- alliance ----------------------------------------------------------------------------------------------

    /** Below this standing an empire never agrees to an alliance. */
    public static final int ALLY_FLOOR = 40;

    /** The chance an empire says yes to an alliance: 0 below 40, 60% at 70, 95% at 90 and up, evenly between. */
    public static double allyChance(int meter) {
        if (meter < ALLY_FLOOR) return 0;
        if (meter < RelationRules.ALLY_MIN) return 0.6 * (meter - ALLY_FLOOR) / (RelationRules.ALLY_MIN - ALLY_FLOOR);
        if (meter < 90) return 0.6 + 0.35 * (meter - RelationRules.ALLY_MIN) / (90.0 - RelationRules.ALLY_MIN);
        return 0.95;
    }

    /** The chance as the screen says it: never a number. */
    public static String allyWord(double chance) {
        if (chance <= 0) return "none";
        if (chance < 0.3) return "unlikely";
        if (chance < 0.6) return "even";
        if (chance < 0.9) return "likely";
        return "near_certain";
    }

    /**
     * The day's answer to an alliance: one roll for a town, an empire and a day, so asking again or reopening the
     * screen gives the same answer.
     */
    public static boolean allyYes(int meter, long seed) {
        return roll(seed) < allyChance(meter);
    }

    // ---- a pact's bar ------------------------------------------------------------------------------------------

    /** A pact's bar is full at this. */
    public static final double BAR_FULL = 100;
    /** What a day of trade adds to the bar, before the route's length, and how much one jump slows it. */
    public static final double BAR_BASE = 10, BAR_PER_JUMP = 0.15;

    /** What a day along a route adds to the bar: a near route fills it in 10 days, a far one in up to 60. */
    public static double barRate(double jumps) {
        double rate = BAR_BASE / (1 + BAR_PER_JUMP * Math.max(0, jumps));
        return Math.max(BAR_FULL / 60, Math.min(BAR_FULL / 10, rate));
    }

    // ---- buying a star -----------------------------------------------------------------------------------------

    /** The five sums offered for a star, whatever it is worth: fixed, as Spore's are, 1 : 2 : 6 : 10 : 20. */
    public static final int[] STAR_OFFERS = SpaceTuning.prices("star_offers");

    /** What a star is worth on the screen: the tier's base, and more for each planet and its best planet's level. */
    public static int starWorth(int tier, int planets, int bestLevel) {
        Prices p = prices(tier);
        return p.starBase + p.starPerPlanet * Math.max(0, planets) + p.starPerLevel * Math.max(0, bestLevel);
    }

    /** How an offer for a star is taken. */
    public enum StarAnswer {
        /** Sold, and remembered as a good offer. */
        SOLD_GLADLY(true),
        SOLD(true),
        /** Refused politely; the pact's bar goes back to {@link StarBars#AFTER_REFUSAL}. */
        REFUSED(false),
        /** Refused, remembered as a bad offer; the bar goes back as far. */
        INSULTED(false);

        public final boolean sold;

        StarAnswer(boolean sold) { this.sold = sold; }
    }

    /**
     * The empire's own price for a star: its worth, give or take a fifth, the same every time for that empire and
     * star. The player sees the worth, never the price.
     */
    public static int starPrice(int worth, long seed) {
        return (int) Math.round(worth * (0.85 + 0.35 * roll(seed)));
    }

    /** The answer to an offer of {@code sum} against the empire's own price. The top offer is always sold. */
    public static StarAnswer starAnswer(int sum, int price, boolean top) {
        if (sum >= price * 1.2) return StarAnswer.SOLD_GLADLY;
        if (sum >= price || top) return StarAnswer.SOLD;
        if (sum >= price * 0.8) return StarAnswer.REFUSED;
        return StarAnswer.INSULTED;
    }

    // ---- peace -------------------------------------------------------------------------------------------------

    /** The five sums offered for peace, before the rank factor: fixed and in even steps, as Spore's are, whatever the war is worth. */
    public static final int[] PEACE_OFFERS = SpaceTuning.sums("peace_offers");

    /** How much more a war costs for each rank: rank 1 pays the base, rank 10 nearly three times it. */
    public static double rankFactor(int rank) {
        return 1 + 0.2 * (Math.max(1, Math.min(Ranks.MAX, rank)) - 1);
    }

    /** One of the five offers at a rank. */
    public static int peaceOffer(int index, int rank) {
        return (int) Math.round(PEACE_OFFERS[Math.max(0, Math.min(PEACE_OFFERS.length - 1, index))] * rankFactor(rank));
    }

    /** What each part of a war adds to its price, at Spore's size: a day of it, a star of the town's, a star of theirs, a point of standing, and a star the town took from them in it. */
    static final double PER_DAY = -2_000, PER_OWN_STAR = 4_000, PER_THEIR_STAR = 8_000, PER_STANDING = -600, PER_CAPTURE = -10_000;
    /** No peace costs less than this, at Spore's size and before the rank factor. */
    public static final int PEACE_LEAST = 10_000;

    /**
     * The empire's own price for peace, as Spore works it out: how long the war has gone on, how many stars each side
     * holds, how many the town has taken in it and how it feels about the town, times a factor for the player's rank. Spore's code has the sum but not
     * its numbers: those, and which way each pulls, are ours.
     */
    public static int peacePrice(long days, int ownStars, int theirStars, int captures, int meter, int rank) {
        double p = PER_DAY * Math.max(0, days) + PER_OWN_STAR * Math.max(0, ownStars) + PER_THEIR_STAR * Math.max(0, theirStars) + PER_CAPTURE * captures + PER_STANDING * meter;
        return SpaceTuning.small(Math.max(PEACE_LEAST, p) * rankFactor(rank));
    }

    /** What the Gloam ask for peace, what each lot of spice given to them first takes off, and the least it comes to. No rank changes it. */
    public static final int GLOAM_PEACE = 60_000, GLOAM_LOT = 1_000, GLOAM_LEAST = 30_000;

    /** What the Gloam ask of a town that has given them this many lots in this war. */
    public static int gloamPeace(long lots) {
        return (int) Math.max(GLOAM_LEAST, GLOAM_PEACE - GLOAM_LOT * Math.max(0, Math.min(lots, GLOAM_PEACE / GLOAM_LOT)));
    }

    /** How an offer of peace is taken. Whichever it is, the money is theirs. */
    public enum PeaceAnswer {
        /** Accepted with thanks, remembered as a good offer. */
        HONOURED(true),
        /** Accepted, and remembered as a poor one. */
        ACCEPTED(true),
        /** Refused, and remembered as a poor one. */
        UNMOVED(false),
        /** The same, with an insult for an answer. */
        INSULTED(false);

        public final boolean peace;

        PeaceAnswer(boolean peace) { this.peace = peace; }
    }

    /** How far over their price an offer must be to be a good one, how far under it is a poor one, and how far under an insult, at rank 1. */
    static final int GOOD_OVER = SpaceTuning.sum("peace_good_over"), POOR_UNDER = SpaceTuning.sum("peace_poor_under"), INSULT_UNDER = SpaceTuning.sum("peace_insult_under");

    /** The answer to an offer of peace, by how far it is from their price: a little under will do. The top offer is always taken. */
    public static PeaceAnswer peaceAnswer(int sum, int price, boolean top, int rank) {
        double over = (sum - price) / rankFactor(rank);
        if (over >= GOOD_OVER) return PeaceAnswer.HONOURED;
        if (over > -POOR_UNDER || top) return PeaceAnswer.ACCEPTED;
        return over > -INSULT_UNDER ? PeaceAnswer.UNMOVED : PeaceAnswer.INSULTED;
    }

    /** What an empire offers when it sues for peace, and its chance of suing after each war party past the second. */
    public record Sue(int sum, double chance) {}

    /** Each empire's own sum and chance, from its seed, and a lower chance for one that fights. */
    public static Sue sue(int tier, boolean fights, long seed) {
        double r = roll(seed), s = roll(seed * 31 + 7);
        int sum = (int) Math.round(prices(tier).peaceBase * (0.5 + r) / 500.0) * 500;
        double chance = (fights ? 0.3 : 0.5) + 0.4 * s;
        return new Sue(sum, chance);
    }

    /** Whether an empire that has lost {@code beaten} parties sues this time. From the fifth it always does. */
    public static boolean sues(Sue sue, int beaten, long seed) {
        if (beaten < EmpireRules.PARTIES_TO_PEACE) return false;
        return beaten >= EmpireRules.PARTIES_TO_PEACE + 2 || roll(seed) < sue.chance();
    }

    // ---- pacts -------------------------------------------------------------------------------------------------

    /** How many pacts a town may hold in all: one more for every two ranks of the player who asks, 1 to 6. */
    public static int pactCap(int rank) {
        return 1 + Math.max(1, Math.min(Ranks.MAX, rank)) / 2;
    }

    /** Why a pact is refused for want of room, or empty. Pacts already held beyond the cap stay. */
    public static Optional<String> pactRoom(int held, int rank) {
        return held >= pactCap(rank) ? Optional.of("pacts_full") : Optional.empty();
    }

    // ---- seeds -------------------------------------------------------------------------------------------------

    /** A number in [0, 1) for a seed: the same seed gives the same number. */
    public static double roll(long seed) {
        return new SplittableRandom(seed).nextDouble();
    }

    /** A seed from words and a number, stable across runs (no {@code hashCode} of a record or enum). */
    public static long seed(String a, String b, long n) {
        long h = 1125899906842597L;
        for (char c : (a + "|" + b).toCharArray()) h = 31 * h + c;
        return h * 1000003L + n;
    }

    // ---- tribute (they demand) ---------------------------------------------------------------------------------

    /** Days a town has to answer a demand, counting only days someone of it was on. */
    public static final int TRIBUTE_DAYS = 3;

    /** What an empire demands of a town: twice its tier's peace base. */
    public static int tribute(int tier) {
        return 2 * prices(tier).peaceBase();
    }

    /**
     * Whether an empire makes its demand now, instead of the plain warning: its temperament demands, the town is under
     * its warning line (the caller has checked that), and it has not demanded of this town since their last peace.
     */
    public static boolean demands(Temperament t, boolean demandedSincePeace) {
        return t.demands() && !demandedSincePeace;
    }

    /** Days left on a demand after a dawn: one fewer only if someone of the town was on that day. */
    public static int tributeLeft(int left, boolean someoneOn) {
        return someoneOn ? Math.max(0, left - 1) : left;
    }

    // ---- an ally's strike (paid for) ---------------------------------------------------------------------------

    /** The most targets an ally offers, and the share of the price that each turret level and each post adds. */
    public static final int STRIKE_TARGETS = 4;
    public static final int STRIKE_PER_TURRET = SpaceTuning.small(10_000), STRIKE_PER_BUILDING = SpaceTuning.small(2_000), STRIKE_FLAT = SpaceTuning.sum("strike_flat");
    /** What a paid strike leaves the victim against the town that paid, as a size of {@code raided}: half a raid of its own. */
    public static final double STRIKE_PAID_GRUDGE = 0.5;

    /** How much dearer each strike of an ally's that failed makes its next, until one is won. */
    public static final double STRIKE_FAILED = 0.25;
    /** The most failures that count. */
    public static final int STRIKE_FAILS = 8;

    /** An ally's price after this many of its strikes for the town have failed since the last it won. */
    public static int strikeAfter(int price, int failed) {
        return (int) Math.round(price * (1 + STRIKE_FAILED * Math.max(0, Math.min(STRIKE_FAILS, failed))));
    }

    /** What an ally asks to strike a post: so much for each turret there and each building, and a flat sum. As in Spore, whose it is doesn't matter. */
    public static int strikePrice(int turrets, int buildings) {
        return STRIKE_PER_TURRET * Math.max(0, turrets) + STRIKE_PER_BUILDING * Math.max(0, buildings) + STRIKE_FLAT;
    }

    // ---- an empire's gift of money (they give) -----------------------------------------------------------------

    /** The meter from which an empire may send a town money, and the days between two such gifts. */
    public static final int PURSE_FLOOR = 50, PURSE_DAYS = 10;
    /** Days played an offer of money waits before it is taken back. */
    public static final int PURSE_WAITS = 7;

    /**
     * The chance at a dawn that an empire sends a town money: a generous empire one in four, any other one in ten once
     * the town is well liked (70 and up); none under {@link #PURSE_FLOOR} or at war.
     */
    public static double purseChance(boolean generous, int meter, boolean atWar) {
        if (atWar || meter < PURSE_FLOOR) return 0;
        if (generous) return 0.25;
        return meter >= 70 ? 0.1 : 0;
    }

    /** What they send: their tier's fair gift, times how much their quirk gives, rounded to 250s. */
    public static int purse(int tier, double quirkGifts) {
        return Math.max(250, (int) Math.round(prices(tier).giftFair() * quirkGifts / 250) * 250);
    }
}
