package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.vehicle.FrameStats.Purpose;
import dev.primordia.core.civ.vehicle.VehiclePart.Domain;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** What a vehicle is for, how many a town may have, and what its cities are best at. Pure. */
public final class FleetRules {
    private FleetRules() {}

    /** The kinds a town's vehicles are counted by, each with a limit of its own. */
    public static final List<Domain> KINDS = List.of(Domain.LAND, Domain.SEA, Domain.AIR);

    /** How many of a kind there are, and the most there may be, or -1 for no limit. */
    public record Limit(int have, int most) {
        public boolean room() {
            return most < 0 || have < most;
        }
    }

    /** Whether a design goes on land, on water or in the air, one from before the vehicle editor as well. */
    public static Domain domain(VehicleDesign d) {
        return d.frame() != null ? d.frame().stats().domain() : d.chassis().domain;
    }

    /** What a design is for, one from before the vehicle editor as well. */
    public static Purpose purpose(VehicleDesign d) {
        return (d.frame() != null ? d.frame().stats() : FrameStats.of(d.layout())).purpose();
    }

    /**
     * The vehicles a town may have of each kind, land, sea and air, or the harvesters, which are counted apart whatever they go on. Each
     * city makes room for some, its hall for more and each house for more again. The three kinds together have a most too
     * ({@link FleetTuning#most}), which no one kind can pass either.
     *
     * @param held   the cities it holds besides itself
     * @param houses the finished houses in all of them, its own too
     */
    public static int most(boolean harvester, int held, int houses) {
        FleetTuning t = FleetTuning.now();
        int cities = 1 + Math.max(0, held);
        return harvester ? t.harvesters() * cities : Math.min(t.most(), (t.perCity() + t.perHall()) * cities + t.perHouse() * Math.max(0, houses));
    }

    /** What a held city is best at, by its ways. A Hermit city is best at nothing. */
    public static Optional<Purpose> speciality(RivalTrait t) {
        return switch (t) {
            case MARTIAL -> Optional.of(Purpose.MILITARY);
            case DEVOUT -> Optional.of(Purpose.MISSIONARY);
            case MERCHANT -> Optional.of(Purpose.TRADER);
            case BUILDER -> Optional.of(Purpose.HARVESTER);
            case HERMIT -> Optional.empty();
        };
    }

    /** What a new vehicle takes from a town whose cities are best at {@code best}: less if that is what it is for, never less than one of a thing. */
    public static Map<String, Integer> cost(VehicleDesign d, Collection<Purpose> best) {
        Map<String, Integer> all = VehicleRules.cost(d);
        if (best.isEmpty() || !best.contains(purpose(d))) return all;
        Map<String, Integer> out = new LinkedHashMap<>();
        all.forEach((k, n) -> out.put(k, Math.max(1, (int) Math.ceil(n * (1 - FleetTuning.now().cheaper()) - 1e-9))));
        return out;
    }

    /** The money a new vehicle takes on top of that, less by the same share. */
    public static int price(VehicleDesign d, Collection<Purpose> best) {
        double full = FleetTuning.now().price().of(domain(d));
        return CivTuning.money(best.contains(purpose(d)) ? full * (1 - FleetTuning.now().cheaper()) : full);
    }

    /** A text of the Journal with what vehicles cost here in place of {@code [cost:land]}, {@code [cost:sea]}, {@code [cost:air]} and {@code [cost:day]}, a day's upkeep. */
    public static String costs(String text) {
        if (!text.contains("[cost:")) return text;
        String out = text.replace("[cost:day]", digits(VehicleRules.UPKEEP_MONEY));
        for (VehiclePart.Domain d : KINDS) out = out.replace("[cost:" + d.name().toLowerCase(java.util.Locale.ROOT) + "]", digits(FleetTuning.now().price().of(d)));
        return out;
    }

    private static String digits(double sum) {
        return String.format(java.util.Locale.ROOT, "%,d", CivTuning.money(sum));
    }
}
