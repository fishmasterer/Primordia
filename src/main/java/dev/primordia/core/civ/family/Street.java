package dev.primordia.core.civ.family;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a family has round its House.
 *
 * @param near   finished buildings in its ward or beside it; the lots round the square count as one ward in each quarter
 * @param beside finished buildings that share a side with it
 */
public record Street(Set<TownBuilding> near, Set<TownBuilding> beside, boolean friend, boolean sameTrade) {
    /**
     * @param trades the trade of the family on each plot, by the plot's key
     * @param trade  the trade of the family that lives here, or would
     */
    public static Street of(List<TownBuilding.Placed> placed, CityPlan.Plot plot, boolean friend, Map<String, Trade> trades, Trade trade) {
        Set<TownBuilding> beside = EnumSet.noneOf(TownBuilding.class), near = EnumSet.noneOf(TownBuilding.class);
        for (TownBuilding.Placed b : new TownEffects.Links(placed, CityPlan.MAX_RINGS).beside(List.of(plot))) beside.add(b.kind());
        near.addAll(beside);
        for (TownBuilding.Placed b : placed) if (b.done() && !b.plot().equals(plot) && sameWard(b, plot)) near.add(b.kind());
        boolean same = plot.neighbours(CityPlan.MAX_RINGS).stream().anyMatch(n -> trades.get(n.key()) == trade);
        return new Street(near, beside, friend, same);
    }

    private static boolean sameWard(TownBuilding.Placed b, CityPlan.Plot plot) {
        List<CityPlan.Plot> ward = plot.ward().orElse(List.of());
        return b.plots().stream().anyMatch(p -> ward.isEmpty() ? p.ward().isEmpty() && p.quarter() == plot.quarter() : ward.contains(p));
    }

    /** Whether a building is on this plot's ward or beside it, for a family that looks after its street. */
    public static boolean near(TownBuilding.Placed b, CityPlan.Plot plot) {
        List<CityPlan.Plot> round = new ArrayList<>(plot.neighbours(CityPlan.MAX_RINGS));
        round.add(plot);
        return sameWard(b, plot) || b.plots().stream().anyMatch(round::contains);
    }
}
