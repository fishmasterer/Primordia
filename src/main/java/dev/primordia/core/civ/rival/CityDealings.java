package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * What a town and a rival city's chief may agree on, short of winning the city (exact Civilization handoff, step 3):
 * gifts, a kind or a hard word, a pact against a third city, a paid raid, tribute demanded of a weaker town, trade
 * stopped by choice, and the surrender of the last cities. The numbers are {@link CivTuning.Dealings}. Pure rules.
 *
 * <p>What is kept from day to day is in the town's {@link CityStanding} with the city, as progress under
 * {@link #ROUTE}, {@link #PACT} and {@link #HIRED}. A day is a day of the town's own, and is kept plus one, so 0 is never.
 */
public final class CityDealings {
    private CityDealings() {}

    /** Progress kept for a town and a city. */
    public static final String ROUTE = "dealings";
    /** The day of the last gift, of the last word, and the last day a pact was asked for. */
    public static final String GIFT_DAY = "giftDay", WORD_DAY = "wordDay", PACT_DAY = "pactDay";
    /** The day the town stopped its trade, and the days without decay it has used since its last delivery. */
    public static final String PAUSED = "paused", PAUSE_USED = "pauseUsed";
    /** An open demand: its sum and the days left; a demand refused; the last day a paid city leaves the town be. */
    public static final String DEMAND = "demand", DEMAND_LEFT = "demandLeft", REFUSED = "refused", SPARED = "spared";
    /** The {@link Bar} whose banner a surrendered city flies, plus one. */
    public static final String BANNER = "banner";
    /** Progress by target city: the day a pact against it was made; what was paid for a raid on it at the next dawn. */
    public static final String PACT = "pact", HIRED = "hired";

    private static CivTuning.Dealings t() {
        return CivTuning.now().dealings();
    }

    private static int money(double sum) {
        return (int) Math.max(1, Math.round(sum * CivTuning.now().moneyScale()));
    }

    /** Whether something done once a day was done on this one. */
    public static boolean done(int kept, long onlineDay) {
        return kept == onlineDay + 1;
    }

    // ---- gifts and words ----------------------------------------------------------------------------------------

    /** The gifts a member may give, smallest first. */
    public static List<Integer> gifts() {
        List<Integer> out = new ArrayList<>();
        for (double g : t().gifts()) out.add(money(g));
        return out;
    }

    /** What the {@code size}-th gift does to the relation; a city already under treaty takes it for a third. */
    public static int giftRelation(int size, boolean treaty) {
        int points = (int) Math.floor(t().gifts().get(size) / t().giftPerPoint());
        return treaty ? points / t().treatyGiftShare() : points;
    }

    /** What a gift of any worth does to the relation: as the listed gifts, and never more than the largest of them. */
    public static int giftRelation(double worth, boolean treaty) {
        double most = t().gifts().stream().mapToDouble(Double::doubleValue).max().orElse(0), scale = CivTuning.now().moneyScale();
        int points = (int) Math.floor(Math.min(most, scale <= 0 ? 0 : Math.max(0, worth) / scale) / t().giftPerPoint());
        return treaty ? points / t().treatyGiftShare() : points;
    }

    /** What a kind word, or a hard one, does to the relation. */
    public static int word(boolean kind) {
        return (kind ? 1 : -1) * t().wordSteps() * CivTuning.now().bars().opinionStep();
    }

    // ---- a pact against a third city ----------------------------------------------------------------------------

    /** What the city pays the town's fund when it joins. */
    public static int pactPays() {
        return money(t().pactPays());
    }

    /** What the town pays to break the pact. */
    public static int breakCost() {
        return money(t().pactBreak());
    }

    /** How likely a city is to agree, by what it thinks of the town. */
    public static double pactChance(int relation) {
        double share = (relation - t().pactFrom()) / (double) (t().pactSure() - t().pactFrom());
        return t().pactMost() * Math.max(0, Math.min(1, share));
    }

    /** The chance in a word, for a button: never a number. */
    public static String pactWord(double chance) {
        if (chance <= 0) return "It would never agree.";
        if (chance < 0.3) return "It is unlikely to agree.";
        if (chance < 0.65) return "It may agree.";
        return "It is likely to agree.";
    }

    /** The city's answer on this day of the town's: the same whichever city the pact is against, and however often it is asked. */
    public static boolean agrees(UUID town, UUID city, long onlineDay, int relation) {
        return agrees(town, city, onlineDay, pactChance(relation));
    }

    /** The same, by how likely it is. */
    public static boolean agrees(UUID town, UUID city, long onlineDay, double chance) {
        long seed = town.getMostSignificantBits() * 31 + town.getLeastSignificantBits();
        seed = seed * 31 + city.getMostSignificantBits();
        seed = seed * 31 + city.getLeastSignificantBits();
        return new Random(seed * 37 + onlineDay * 0x9E3779B97F4A7C15L).nextDouble() < chance;
    }

    // ---- raids for a pact or for pay ----------------------------------------------------------------------------

    /** The tribute price: what a city of this level asks to raid another, and what it demands of a weaker town. */
    public static int tribute(int level) {
        return money(t().tributePerLevel() * level);
    }

    public static boolean canHire(int relation) {
        return relation >= t().hireFrom();
    }

    /** Whether a city can raid another for a pact or for pay: near enough, and weaker as {@link RivalActRules} asks of any raid. */
    public static boolean canRaid(int strength, int targetStrength, double distance) {
        return distance <= t().raidReach() && targetStrength < strength * RivalActRules.WEAKER;
    }

    // ---- tribute demanded of the town ---------------------------------------------------------------------------

    /** Whether a city demands tribute: it is hostile and the stronger, the town hasn't refused it since it turned hostile, nor paid it lately. */
    public static boolean demands(int relation, int strength, int townStrength, boolean refused, boolean spared) {
        return relation <= RivalCityRules.HOSTILE && strength > townStrength && !refused && !spared;
    }

    public static int demandDays() {
        return t().demandDays();
    }

    public static int refusal() {
        return t().refuseSteps() * CivTuning.now().bars().opinionStep();
    }

    /** What to keep under {@link #SPARED} when a town pays on this day. */
    public static int sparedUntil(long onlineDay) {
        return (int) onlineDay + t().spareDays() + 1;
    }

    public static boolean spared(int kept, long onlineDay) {
        return kept > onlineDay + 1;
    }

    // ---- trade stopped by choice --------------------------------------------------------------------------------

    /** Whether the town has stopped its trade with the city. A city it holds always trades with it. */
    public static boolean paused(CityStanding s) {
        return !s.holds() && s.progress(ROUTE, PAUSED) > 0;
    }

    public static int pauseDays() {
        return t().pauseDays();
    }

    /**
     * A new day of the town's with its trade stopped: for the first few days the count of days without a crate stands
     * still, so the Trade bar doesn't fall. Those days come back only with a delivery, not by stopping again.
     */
    public static CityStanding pausedDay(CityStanding s, long onlineDay) {
        int used = s.progress(ROUTE, PAUSE_USED);
        if (!paused(s) || onlineDay <= s.lastDecayDay() || used >= t().pauseDays()) return s;
        return s.gainedOn(Math.min(onlineDay, s.lastGainDay() + 1)).withProgress(ROUTE, PAUSE_USED, used + 1);
    }

    // ---- surrender ----------------------------------------------------------------------------------------------

    /** The route a town has used most, by how it won the cities it holds: the one a surrendered city is marked with. */
    public static Optional<Bar> mostUsed(List<HeldKind> held) {
        Bar best = null;
        int most = 0;
        for (Bar b : Bar.values()) {
            int n = 0;
            for (HeldKind k : held) if (k == b.wins) n++;
            if (n > most) { most = n; best = b; }
        }
        return Optional.ofNullable(best);
    }

    /** The banner a surrendered city flies. */
    public static Optional<Bar> banner(CityStanding s) {
        int i = s.progress(ROUTE, BANNER) - 1;
        return i >= 0 && i < Bar.values().length ? Optional.of(Bar.values()[i]) : Optional.empty();
    }
}
