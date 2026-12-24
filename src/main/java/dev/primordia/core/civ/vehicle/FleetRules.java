package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.FrameStats.Purpose;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** What a vehicle is for, how many a town may have, and what its cities are best at. Pure. */
public final class FleetRules {
    private FleetRules() {}

    /** What a design is for, one from before the vehicle editor as well. */
    public static Purpose purpose(VehicleDesign d) {
        return (d.frame() != null ? d.frame().stats() : FrameStats.of(d.layout())).purpose();
    }

    /**
     * The vehicles a town may have, or the harvesters, which are counted apart. As in Spore each city makes room for some, its
     * hall for more and each house for more again; ours gives less a house, and a most.
     *
     * @param held   the cities it holds besides itself
     * @param houses the finished houses in all of them, its own too
     */
    public static int most(boolean harvester, int held, int houses) {
        FleetTuning t = FleetTuning.now();
        int cities = 1 + Math.max(0, held);
        return harvester ? t.harvesters() * cities : Math.min(t.most(), (t.perCity() + t.perHall()) * cities + t.perHouse() * Math.max(0, houses));
    }

    /** Whether one more of this kind may be started with {@code have} of it built or being built. A town over its limit keeps what it has. */
    public static boolean room(boolean harvester, int have, int held, int houses) {
        return have < most(harvester, held, houses);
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
}
