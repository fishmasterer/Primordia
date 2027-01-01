package dev.primordia.core.civ.rival;

/**
 * Whether one side goes to war with another, and when it makes peace: Bannerlord's sums, in our sizes (docs/wars.md). A side never
 * ranks its enemies. It weighs one neighbour at a time and says yes or no, by what there is to win, what it risks and how strong
 * each is. So the small are bold, the large are careful, and a second war needs far more strength than the first. Pure.
 */
public final class WarRules {
    private WarRules() {}

    /** A side goes to war when the score is this share of the other's land, and makes peace when it is this share of its own. */
    /** Weighing peace, an enemy's troops in garrisons count this much of what those in the field do. */
    public static final double BEHIND_WALLS = 0.7;
    /** The dawns of a war in which a side far ahead refuses peace. */
    public static final int EARLY = 37;
    public static final double ENOUGH = 1.0 / 6;
    /** The chance each dawn that a side weighs war with one neighbour, and peace with one enemy; and that a war it wants goes ahead. */
    public static final double WEIGHS = 0.8, GOES_AHEAD = 0.85;
    /** Dawns of peace before two sides may fight again, and dawns of a war before it can tire. */
    public static final int REST = 5, FRESH = 5;
    /** How much a side's other wars count when it weighs a new one, and when it weighs peace. */
    public static final double OTHER_WARS = 1.1, OTHER_WARS_AT_WAR = 0.6;
    /** What each step of a ruler's valour takes off a win that looks good, and each step of caution adds to a risk that looks bad. */
    public static final double CHARACTER = 0.05;
    /** What dislike is worth, in cities, for each point under 0: four times Bannerlord's, so that a player who was unkind notices. */
    public static final double GRUDGE = 0.0054;
    /** The most a side's war score is, and how close two scores are in a war that counts as even. */
    public static final double MOST = 750, EVEN = 75;
    /** A war tires when both sides' losses are under this share of the troops they began with, times the days to the power 1.5. */
    public static final double TIRES = 0.0025 * 8; // their 20 days are our 5, and 4 to the power 1.5 is 8

    // ---- what a side is worth and how strong it is --------------------------------------------------------------

    /** What a rival city is worth: 1 at level 1, up to 1.5 at level 5. */
    public static double city(int level) {
        return 1 + 0.125 * (Math.max(1, Math.min(5, level)) - 1);
    }

    /** What a player's town is worth, without the cities it holds; and a village. */
    public static final double TOWN = 2, VILLAGE = 0.3;

    /** How much of what is at stake counts, by {@code r}, the other's strength over one's own. */
    public static double pull(double r) {
        return Math.max(0.1, Math.min(0.9, 1 / (1 + r * r)));
    }

    /**
     * One side as another weighs it.
     *
     * @param land     what its cities are worth together ({@link #city})
     * @param strength its troops at home and with its lords, a lord away counting as a full party
     */
    public record Side(double land, double strength) {}

    // ---- war ----------------------------------------------------------------------------------------------------

    /**
     * What a war with them is worth to us. No shared border, no war.
     *
     * @param others  the strength of everyone else we are at war with already
     * @param border  of all foreign cities next to ours, the share that is theirs, 0 to 1
     * @param dislike how far under 0 our opinion of them is, 0 to 100
     * @param valour  steps of valour of our ruler, and {@code caution}: a Martial ruler has 1 of the first, a Builder 1 of the second
     */
    public static double war(Side us, Side them, double others, double border, double dislike, int valour, int caution) {
        return war(us, them, others, border, dislike, valour, caution, 1);
    }

    /** The same, with what there is to win counting {@code gain}: less for one we have a trade agreement with ({@link TradePacts#WAR_GAIN}). */
    public static double war(Side us, Side them, double others, double border, double dislike, int valour, int caution, double gain) {
        if (border <= 0 || us.strength() <= 0) return Double.NEGATIVE_INFINITY;
        double r = (them.strength() + OTHER_WARS * others) / us.strength();
        double benefit = them.land() * pull(r), risk = us.land() * pull(r <= 0 ? Double.MAX_VALUE : 1 / r);
        if (benefit > risk) benefit *= 1 - CHARACTER * valour;
        else risk *= 1 + CHARACTER * caution;
        return benefit * gain * (0.8 + Math.min(1, border)) - risk + grudge(us, them, dislike);
    }

    /** Dislike counts whole only for a side twice as strong as the one it dislikes. */
    static double grudge(Side us, Side them, double dislike) {
        if (dislike <= 0) return 0;
        double odds = them.strength() <= 0 ? 1 : Math.min(1, us.strength() / (2 * them.strength()));
        return GRUDGE * Math.min(100, dislike) * odds * odds;
    }

    public static boolean declares(Side them, double score) {
        return declares(them, score, 1);
    }

    /** The same for a side that is content with {@code of} what others want. */
    public static boolean declares(Side them, double score, double of) {
        return score >= ENOUGH * of * them.land();
    }

    // ---- the tally of a war -------------------------------------------------------------------------------------

    /**
     * A side's score in a war, 0 to {@link #MOST}: only what it is ahead by counts.
     *
     * @param killedMore how many more of theirs fell than of ours, and {@code theirTroops} all they have
     * @param tookMore   how many more cities we took from them than they from us, and {@code theirCities} what they hold now
     * @param raidedMore the same for raids on their villages and cities
     */
    public static double tally(int killedMore, int theirTroops, int tookMore, int theirCities, int raidedMore) {
        double n = 0;
        if (killedMore > 0) n += 500.0 * killedMore / (4.0 * Math.max(1, theirTroops));
        if (tookMore > 0) n += 1000.0 * tookMore / (theirCities + tookMore);
        if (raidedMore > 0) n += 250.0 * raidedMore / Math.max(1, theirCities + Math.max(0, tookMore));
        return Math.max(0, Math.min(MOST, n));
    }

    /** How risky going on feels: half in an even war, so it drags on; more and more to the one who is losing; 1 to the one who wins. */
    public static double going(double ours, double theirs) {
        double d = theirs - ours;
        if (Math.abs(d) <= EVEN) return 0.5 + 0.5 * Math.abs(d) / EVEN;
        return d > 0 ? (d + 650) / 650 : 1;
    }

    /** How much there still is to win, 1 to 0: a war in which little happens tires after {@link #FRESH} dawns. */
    public static double tired(long days, int losses, int troopsAtStart) {
        if (days <= FRESH) return 1;
        return Math.min(1, losses / (TIRES * Math.max(1, troopsAtStart) * Math.pow(days, 1.5)));
    }

    // ---- peace --------------------------------------------------------------------------------------------------

    /**
     * What peace with them is worth to us: the sum for war turned round.
     *
     * @param border the lesser of 1.4 x (0.8 + our share of their border) and 0.8 + their share of ours
     */
    public static double peace(Side us, Side them, double others, double border, double dislike, double tired, double going) {
        double r = us.strength() <= 0 ? Double.MAX_VALUE : (them.strength() + OTHER_WARS_AT_WAR * others) / us.strength();
        double benefit = Math.min(them.land() * pull(r), 1.5 * us.land()), risk = Math.min(us.land() * pull(r <= 0 ? Double.MAX_VALUE : 1 / r), 0.75 * them.land());
        return -(benefit * tired * border - risk * going + grudge(us, them, dislike));
    }

    public static boolean wantsPeace(Side us, double score) {
        return score >= ENOUGH * us.land();
    }

    /**
     * Whether the other side lets us have the peace we ask for. One that is crushing a small side refuses in the first {@link #EARLY} dawns: it
     * refuses when what peace would cost it is more than all our land.
     *
     * @param theirScore what peace is worth to them, by the same sum
     */
    public static boolean granted(Side us, Side them, double ourScore, double theirScore, long days) {
        double gap = theirScore > 0 ? theirScore - ourScore : ENOUGH * them.land() - theirScore;
        return days > EARLY || gap <= us.land();
    }
}
