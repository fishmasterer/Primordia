package dev.primordia.core.voyage.mind;

import dev.primordia.core.content.ContentRegistry;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * How an empire weighs its choices, read from {@code data/<ns>/empire_minds/<id>.json}: {@code default}, and a file
 * for each temperament that thinks its own way (named by the temperament's id). As in Spore's growth sim, every act has
 * a row of weights for each of three size tiers, and a temperament's file replaces only the acts it names.
 *
 * @param turnChance the chance an awake empire takes a turn at a dawn (Spore's random gap between turns); below 0 in a
 *                   temperament's file to use the default's
 * @param floor      a choice is only made if it scores above this (Spore: 1)
 * @param jitter     the most a day's chance adds to any score, so two empires alike don't act alike
 * @param costs      credits from the treasury for settling, developing and raiding, by act; missing means free
 * @param acts       for each act, its rows for the small, middle and large tier
 */
public record MindWeights(double turnChance, double floor, double jitter, Map<EmpireMind.Act, Integer> costs, Map<EmpireMind.Act, List<Row>> acts) {
    public static final ContentRegistry<MindWeights> REGISTRY = new ContentRegistry<>("empire_minds");
    /** The file every temperament falls back on. */
    public static final String DEFAULT_ID = "primordia:default";
    /** Stars held at which an empire is in the middle tier, and in the large one. */
    public static final int MIDDLE = 4, LARGE = 8;

    /**
     * One act's weights in one tier: a base plus a weight for each of Spore's ten inputs ({@link EmpireMind.Inputs}).
     * The score is {@code base + sum(weight * input)}.
     */
    public record Row(double base, double own, double allies, double neutral, double enemies, double atWar, double ally,
                      double player, double opinion, double stars, double developed) {
        public static final Row NEVER = new Row(-100, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        public double score(EmpireMind.Inputs x) {
            return base + own * x.own() + allies * x.allies() + neutral * x.neutral() + enemies * x.enemies() + atWar * x.atWar()
                    + ally * x.ally() + player * x.player() + opinion * x.opinion() + stars * x.stars() + developed * x.developed();
        }
    }

    public MindWeights {
        costs = costs.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(costs));
        acts = acts.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(acts));
    }

    /** Weights that never choose anything: no file was loaded. */
    public static final MindWeights NONE = new MindWeights(0, 1, 0, Map.of(), Map.of());

    /** The tier of an empire holding this many stars: 0, 1 or 2. */
    public static int tier(int stars) {
        return stars >= LARGE ? 2 : stars >= MIDDLE ? 1 : 0;
    }

    /** The row for an act in a tier; a list shorter than three uses its last row for the larger tiers. */
    public Row row(EmpireMind.Act act, int tier) {
        List<Row> rows = acts.get(act);
        if (rows == null || rows.isEmpty()) return Row.NEVER;
        return rows.get(Math.min(tier, rows.size() - 1));
    }

    public int cost(EmpireMind.Act act) {
        return costs.getOrDefault(act, 0);
    }

    private record Merged(Map<String, MindWeights> from, Map<String, MindWeights> by) {}

    private static volatile Merged merged;

    /** The weights of a temperament: its own file over the default's, act by act. Worked out once for each load of the files. */
    public static MindWeights of(String temperament) {
        Map<String, MindWeights> all = REGISTRY.all();
        Merged m = merged;
        if (m == null || m.from != all) merged = m = new Merged(all, new java.util.concurrent.ConcurrentHashMap<>());
        return m.by.computeIfAbsent(temperament == null ? "" : temperament, t -> merge(all, t));
    }

    private static MindWeights merge(Map<String, MindWeights> all, String temperament) {
        MindWeights base = all.getOrDefault(DEFAULT_ID, all.getOrDefault("default", NONE));
        MindWeights own = all.get("primordia:" + temperament);
        if (own == null) own = all.get(temperament);
        return own == null || own == base ? base : base.under(own);
    }

    /** This file with another's acts, costs and chance on top. */
    MindWeights under(MindWeights top) {
        Map<EmpireMind.Act, List<Row>> a = new EnumMap<>(EmpireMind.Act.class);
        a.putAll(acts);
        a.putAll(top.acts);
        Map<EmpireMind.Act, Integer> c = new EnumMap<>(EmpireMind.Act.class);
        c.putAll(costs);
        c.putAll(top.costs);
        return new MindWeights(top.turnChance >= 0 ? top.turnChance : turnChance, top.floor > 0 ? top.floor : floor,
                top.jitter >= 0 ? top.jitter : jitter, c, a);
    }

    /** Problems with a file, for the loader. */
    public void problems(boolean isDefault, java.util.function.Consumer<String> problem) {
        if (turnChance > 1) problem.accept("turn_chance is past 1: " + turnChance);
        if (isDefault && turnChance < 0) problem.accept("the default needs a turn_chance");
        acts.forEach((act, rows) -> { if (rows.size() > 3) problem.accept(act.id + " has more than three tiers"); });
        if (isDefault) for (EmpireMind.Act act : EmpireMind.Act.values()) if (!acts.containsKey(act)) problem.accept("the default has no rows for " + act.id);
    }
}
