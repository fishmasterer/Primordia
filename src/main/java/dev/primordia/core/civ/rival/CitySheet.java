package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.social.Reputation;

import java.util.ArrayList;
import java.util.List;

/**
 * The four numbers every city runs on, yours, held or rival (Bannerlord plan, "one sheet for every city"): the food it
 * has, how content its people are, its trained guards and the citizens who arm beside them. Worked out from what each
 * kind of city already keeps, never saved by itself. See docs/city-sheet.md.
 *
 * @param foodDays days its food store lasts
 * @param order    its people's mood, 0 to 100, or {@link #NONE} where moods are off
 * @param garrison guards fit to fight now
 * @param hurt     guards laid up
 * @param militia  citizens who arm when the bell rings, or {@link #NONE} where nobody does
 * @param squads   the garrison in words, a line for each squad; empty where guards stand by themselves
 */
public record CitySheet(double foodDays, int order, int garrison, int hurt, int militia, List<String> squads) {
    /** No such number for this city. */
    public static final int NONE = -1;
    /** The relation from which a city tells you its true numbers. */
    public static final int TOLD = Reputation.Band.FRIENDLY.floor();
    /** Online days a visit's numbers are remembered. */
    public static final int SEEN_DAYS = 3;
    /** Garrisons from these sizes on read as fair and as strong: a town's, and a city's. */
    public static final int FAIR = 7, STRONG = 10;
    /** A store that lasts longer than this is not counted further. */
    static final int MOST_DAYS = 99;

    public CitySheet {
        squads = List.copyOf(squads);
    }

    /** A rival city's sheet, held or not. */
    public static CitySheet of(RivalCity c, long today) {
        int fit = c.guards(today);
        return new CitySheet((double) c.amount(Resource.FOOD) / Math.max(1, RivalCityRules.upkeep(c)), (int) Math.round(PreachRules.mood(c, today)),
                fit, c.guardsAtMost() - fit, GuardRules.militia(fit), List.of());
    }

    /** Whether a town knows a city's true numbers: it holds it, the city is Friendly, or a member was there lately. */
    public static boolean known(CityStanding s, int relation, long online) {
        return s.holds() || relation >= TOLD || s.lastVisitDay() >= 0 && online - s.lastVisitDay() <= SEEN_DAYS;
    }

    /** The numbers, a line each; one that starts with two spaces is a detail of the one above. */
    public List<String> lines() {
        List<String> out = new ArrayList<>();
        int days = (int) Math.max(0, Math.min(MOST_DAYS, Math.floor(foodDays)));
        out.add("Food: " + (foodDays <= 0 ? "none left" : days == 0 ? "less than a day" : (foodDays >= MOST_DAYS ? "over " : "") + days + (days == 1 ? " day" : " days")));
        if (order >= 0) out.add("Order: " + order + ", " + TownMood.band(order).displayName);
        out.add("Garrison: " + garrison + (garrison == 1 ? " guard" : " guards") + (hurt > 0 ? ", " + hurt + " hurt" : ""));
        for (String s : squads) out.add("  " + s);
        if (militia >= 0) out.add("Militia: " + militia + (militia == 1 ? " citizen" : " citizens"));
        return out;
    }

    /** What anyone can tell from outside, and how to learn more. */
    public List<String> rough() {
        return List.of("Looks " + food() + " and " + TownMood.band(order).displayName.toLowerCase(java.util.Locale.ROOT) + ", with a " + strength() + " garrison",
                "  Go there, or become Friendly, to learn its numbers");
    }

    String food() {
        if (foodDays <= 0) return "starving";
        return foodDays < MoodValue.FOOD_LOW_DAYS.get() ? "hungry" : foodDays >= MoodValue.FOOD_GOOD_DAYS.get() ? "well fed" : "fed";
    }

    String strength() {
        return garrison >= STRONG ? "strong" : garrison >= FAIR ? "fair" : "weak";
    }
}
