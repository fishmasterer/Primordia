package dev.primordia.core.civ.folk;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.WardPlan;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Which Houses are comfortable to live in: those with something pleasant in their ward or beside them, and all of a complete Homes ward. */
public final class Comfort {
    private Comfort() {}

    /** What makes a House comfortable, in the order that names it. */
    public static final Set<TownBuilding> PLEASANT = EnumSet.of(TownBuilding.GARDEN, TownBuilding.FOUNTAIN, TownBuilding.MARKET, TownBuilding.PLAYHOUSE, TownBuilding.TEMPLE);

    /** Why a House on {@code plot} is comfortable: a building's id, "ward" for a Homes ward, or empty if it isn't. */
    public static Optional<String> of(List<TownBuilding.Placed> placed, CityPlan.Plot plot, WardPlan wards) {
        for (TownBuilding kind : PLEASANT)
            if (placed.stream().anyMatch(b -> b.kind() == kind && b.done() && near(b, plot))) return Optional.of(kind.id);
        return wards.helped(plot, WardPlan.Purpose.HOMES, placed) ? Optional.of("ward") : Optional.empty();
    }

    /** How many of these Houses are comfortable. */
    public static int count(List<TownBuilding.Placed> placed, WardPlan wards) {
        return (int) houses(placed).filter(h -> of(placed, h.plot(), wards).isPresent()).count();
    }

    /** Whether more than half of a town's finished Houses are comfortable. */
    public static boolean most(List<TownBuilding.Placed> placed, WardPlan wards) {
        return 2 * count(placed, wards) > houses(placed).count();
    }

    private static java.util.stream.Stream<TownBuilding.Placed> houses(List<TownBuilding.Placed> placed) {
        return placed.stream().filter(b -> b.done() && b.kind() == TownBuilding.HOUSE);
    }

    /** Whether a building stands in this plot's ward, on the plot or beside it. The lots round the square count as one ward in each quarter. */
    public static boolean near(TownBuilding.Placed b, CityPlan.Plot plot) {
        List<CityPlan.Plot> ward = plot.ward().orElse(List.of()), round = plot.neighbours(CityPlan.MAX_RINGS);
        return b.plots().stream().anyMatch(p -> p.equals(plot) || round.contains(p) || (ward.isEmpty() ? p.ward().isEmpty() && p.quarter() == plot.quarter() : ward.contains(p)));
    }
}
