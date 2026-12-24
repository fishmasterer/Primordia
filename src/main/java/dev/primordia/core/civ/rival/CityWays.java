package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.sim.Resource;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A won city's ways: what its trait gives the town that holds it, and the rules for changing that trait. A city keeps
 * the ways it was won with until its holder pays to change them, so a town can shape what its cities are for: money,
 * materials, a steady peace, or walls that hold on their own. The streets stay as they were built
 * ({@link RivalCity#founded}); only the people change what they do.
 */
public final class CityWays {
    private CityWays() {}

    /** Money a change costs per city level, the loyalty it costs at once, and the online days before the next change. */
    public static final int COST_PER_LEVEL = 400, LOYALTY_DIP = 15, REST_DAYS = 6;
    /** A Devout city's own peace: extra loyalty a day on top of its guards or governor. */
    public static final int DEVOUT_PEACE = 2;
    /** Standing-progress keys, under the governor's route. */
    public static final String ROUTE = "gov", CHANGED = "waysDay";

    /** Online days since a town last changed a city's ways, if it never did. */
    public static final long NEVER = Integer.MAX_VALUE;

    /** Whether the change is the choice a town has on winning a city, as in Spore: to keep what it is or make it its own. It costs nothing and doesn't wait. */
    public static boolean first(long daysSince) {
        return daysSince >= NEVER;
    }

    /** The ways a holder may give a city, in menu order. No city can be made a Hermit: that is how a city is born. */
    public static final List<RivalTrait> CHOICES = List.of(RivalTrait.MERCHANT, RivalTrait.BUILDER, RivalTrait.DEVOUT, RivalTrait.MARTIAL);

    /** What a held city of this trait does for its holder, as the menu says it. */
    public static String gives(RivalTrait t) {
        return switch (t) {
            case MERCHANT -> "sends a quarter more money";
            case BUILDER -> "sends half again as many materials";
            case DEVOUT -> "keeps its own peace: +" + DEVOUT_PEACE + " loyalty a day";
            case MARTIAL -> "beats off raids without your guards";
            case HERMIT -> "sends its tribute and nothing more";
        };
    }

    public static int cost(int level) {
        return CivTuning.money(COST_PER_LEVEL * Math.max(1, level));
    }

    /** The day's tribute after the city's ways: a Builder city's materials, half again. What a Merchant city adds is money ({@code TownIncome.ways}). */
    public static Map<Resource, Long> tribute(Map<Resource, Long> pay, RivalTrait t) {
        Map<Resource, Long> out = new EnumMap<>(Resource.class);
        out.putAll(pay);
        if (t == RivalTrait.BUILDER) out.computeIfPresent(Resource.MATERIALS, (r, m) -> m + m / 2);
        return out;
    }

    /** Extra upkeep loyalty a day from the city's ways. */
    public static int peace(RivalTrait t) {
        return t == RivalTrait.DEVOUT ? DEVOUT_PEACE : 0;
    }

    /** Whether the city beats off rival raids on its own. */
    public static boolean defends(RivalTrait t) {
        return t == RivalTrait.MARTIAL; // null (no such city) is false
    }

    public enum Refusal { NOT_HELD, SEAT, ROLE, SAME, HERMIT, UNREST, SIEGE, REST, RESTLESS, MONEY }

    /**
     * Why {@code to} can't be given to the city now, if anything. {@code daysSince} is online days since its ways
     * last changed (a large number if never); {@code seat} whether this town holds the city's seat, where several do. An Occupied city may not be pushed into rebellion by the change.
     */
    public static Optional<Refusal> refusal(Optional<HeldKind> held, boolean seat, boolean mayLead, RivalTrait now, RivalTrait to, boolean governed,
                                            boolean besieged, long daysSince, int loyalty, long money, int level) {
        if (held.isEmpty()) return Optional.of(Refusal.NOT_HELD);
        if (!seat) return Optional.of(Refusal.SEAT);
        if (!mayLead) return Optional.of(Refusal.ROLE);
        if (to == RivalTrait.HERMIT || !CHOICES.contains(to)) return Optional.of(Refusal.HERMIT);
        if (now == to) return Optional.of(Refusal.SAME);
        if (first(daysSince)) return besieged ? Optional.of(Refusal.SIEGE) : Optional.empty();
        if (!governed) return Optional.of(Refusal.UNREST);
        if (besieged) return Optional.of(Refusal.SIEGE);
        if (daysSince < REST_DAYS) return Optional.of(Refusal.REST);
        if (held.get() == HeldKind.OCCUPIED && loyalty - LOYALTY_DIP < RivalCityRules.REBEL_BELOW) return Optional.of(Refusal.RESTLESS);
        if (money < cost(level)) return Optional.of(Refusal.MONEY);
        return Optional.empty();
    }

    /** The refusal in words for a disabled button. */
    public static String words(Refusal r, String city, long daysSince, int level) {
        return switch (r) {
            case NOT_HELD -> "Your town does not hold " + city + ".";
            case SEAT -> "Another town holds " + city + "'s seat. Only the town its governor answers to changes its ways.";
            case ROLE -> "Only your town's leader changes a city's ways.";
            case SAME -> city + " already lives this way.";
            case HERMIT -> "No city can be made to live that way.";
            case UNREST -> city + " is still in unrest. It needs its governor first.";
            case SIEGE -> "Not while " + city + " is under siege.";
            case REST -> city + " changed its ways " + daysSince + " day" + (daysSince == 1 ? "" : "s") + " ago. It needs "
                    + (REST_DAYS - daysSince) + " more to settle.";
            case RESTLESS -> city + " is too restless: the change costs " + LOYALTY_DIP + " loyalty and it would rebel.";
            case MONEY -> "It costs " + cost(level) + " money from your town's fund.";
        };
    }
}
