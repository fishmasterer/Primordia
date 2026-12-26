package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.WellspringRules;

import java.util.UUID;

/**
 * What a town may do to rival cities that they already do to it (docs/city-dealings.md, "What a town can do back"): demand tribute of
 * a weaker one, ask one to stop trading with the town's enemy, and name an enemy of its own. Pure; the numbers are
 * {@link DemandTuning}. Kept as progress under {@link CityDealings#ROUTE}, with the city that speaks for its civilization, but for an
 * embargo, which is a city's own.
 */
public final class CityDemands {
    private CityDemands() {}

    /** The day the town last demanded tribute of this city, plus one. */
    public static final String ASKED = "askedTribute";
    /** The online day until which the town leaves a city that paid be, and until which it is the town's named enemy. */
    public static final String LEFT_BE = "leftBe", ENEMY = "enemy";
    /** 1 from a refusal until the city next chooses its nemesis. */
    public static final String GRUDGE = "grudge";
    /** Progress by the city that speaks for the other side: the online day until which this city doesn't trade with it. */
    public static final String EMBARGO = "embargo";
    /** The day a city named its price for that, plus one. */
    public static final String QUOTED = "embargoQuoted";

    private static DemandTuning t() {
        return DemandTuning.now();
    }

    // ---- tribute ------------------------------------------------------------------------------------------------

    /** Whether a side is weak enough for the town's side to demand tribute of it. */
    public static boolean weaker(int strength, int ours) {
        return strength < ours * RivalActRules.WEAKER;
    }

    private static double aGood() {
        return Math.max(0.01, WellspringRules.MONEY_A_GOOD * CivTuning.now().moneyScale());
    }

    /** What a city of this level pays: the price of its own demand, and never more than a share of its stock, all goods counted together. */
    public static int tribute(int level, long stock) {
        return (int) Math.min(CityDealings.tribute(level), Math.floor(Math.max(0, stock) * t().stockShare()) * aGood());
    }

    /** How many goods it gives up to pay that. */
    public static long goods(int sum, long stock) {
        return Math.min(Math.max(0, stock), (long) Math.ceil(sum / aGood()));
    }

    /** How likely a city is to pay: the weaker beside the town's side, the likelier. Hermits never do. */
    public static double pays(RivalTrait trait, int strength, int ours) {
        if (trait == RivalTrait.HERMIT || !weaker(strength, ours)) return 0;
        double share = (RivalActRules.WEAKER - strength / (double) ours) / (RivalActRules.WEAKER - t().tributeSure());
        double chance = t().tributeLeast() + (t().tributeMost() - t().tributeLeast()) * Math.min(1, share);
        return trait == RivalTrait.MARTIAL ? chance * t().martial() : chance;
    }

    /** The chance in a word, for a button: never a number. */
    public static String word(double chance) {
        return chance < 0.35 ? "It will likely refuse." : chance < 0.65 ? "It may pay." : "It will likely pay.";
    }

    /** Its answer on this day of the town's, however often it is asked. */
    public static boolean answers(UUID town, UUID city, long onlineDay, double chance) {
        return RivalAims.roll(town, city, -2 * onlineDay - 1, 10000) < chance * 10000;
    }

    /** Whether a city that was asked on the day kept can be asked again. */
    public static boolean rested(int kept, long onlineDay) {
        return kept <= 0 || onlineDay >= kept - 1 + t().restDays();
    }

    public static int restDays() {
        return t().restDays();
    }

    public static int sparedDays() {
        return t().sparedDays();
    }

    public static int thinks() {
        return t().tributeSteps() * CivTuning.now().bars().opinionStep();
    }

    public static int friends() {
        return t().friends();
    }

    // ---- an embargo ---------------------------------------------------------------------------------------------

    /** The day whose price holds on this one: the day it was named, for as long as an embargo lasts, and then a new one. */
    public static long quoteDay(int kept, long onlineDay) {
        return kept > 0 && onlineDay < kept - 1 + t().embargoDays() ? kept - 1 : onlineDay;
    }

    /** What a city that named its price on this day asks to stop its trade with the town's enemy: nothing one time in two. */
    public static int embargo(UUID town, UUID city, long onlineDay) {
        return RivalAims.roll(town, city, -2 * onlineDay - 2, 10000) < t().embargoFree() * 10000 ? 0 : CivTuning.money(t().embargoPays());
    }

    public static int embargoDays() {
        return t().embargoDays();
    }

    // ---- an enemy of the town's own -----------------------------------------------------------------------------

    public static int enemyDays() {
        return t().enemyDays();
    }

    /** On the relation with the named enemy. */
    public static RivalCityRules.Modifier named() {
        return new RivalCityRules.Modifier("You named it your enemy", t().enemyThinks());
    }

    /** On the relation with each of its enemies. */
    public static RivalCityRules.Modifier against(String enemy) {
        return new RivalCityRules.Modifier("You named its enemy " + enemy, t().enemysFoes());
    }

    /** How likely a city is to stand with the town against its named enemy, which is this city's enemy as well. One that thinks ill of the town never does. */
    public static double stands(int relation) {
        return relation < 0 ? 0 : Math.max(t().stand(), CityDealings.pactChance(relation));
    }

    /** Whether something kept until an online day still holds on this one, and what to keep. */
    public static boolean holds(int until, long onlineDay) {
        return until > onlineDay;
    }

    public static int until(long onlineDay, int days) {
        return (int) onlineDay + days;
    }
}
