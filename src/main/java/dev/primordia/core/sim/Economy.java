package dev.primordia.core.sim;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The daily income rules every group follows. One shared set today; later stages (and datapacks) add their own
 * lines, e.g. fuel from refineries in Civilization.
 */
public record Economy(List<IncomeRule> rules) {
    public Economy {
        rules = List.copyOf(rules);
    }

    /**
     * Tribe-stage defaults. Every member eats 1 food a day; the land round a camp gives 2. Gatherers bring 2 food,
     * hunters 3, builders 2 materials, traders 1 wealth. Nothing makes fuel yet.
     */
    public static final Economy TRIBE = new Economy(List.of(
            new IncomeRule(Resource.FOOD, "", 2, 0, -1),
            new IncomeRule(Resource.FOOD, Roles.GATHERER, 0, 2, 0),
            new IncomeRule(Resource.FOOD, Roles.HUNTER, 0, 3, 0),
            new IncomeRule(Resource.MATERIALS, "", 1, 0, 0),
            new IncomeRule(Resource.MATERIALS, Roles.BUILDER, 0, 2, 0),
            new IncomeRule(Resource.WEALTH, Roles.TRADER, 0, 1, 0)));

    /** One day's net change per resource for this group, rounded toward zero. Can be negative (food upkeep). */
    public Map<Resource, Long> daily(SimGroup g) {
        Map<Resource, Double> sum = new EnumMap<>(Resource.class);
        for (IncomeRule r : rules) {
            int workers = r.role().isEmpty() ? 0 : g.count(r.role());
            sum.merge(r.resource(), r.amount(workers, g.population()), Double::sum);
        }
        Map<Resource, Long> out = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) out.put(r, (long) (double) sum.getOrDefault(r, 0.0));
        return out;
    }
}
