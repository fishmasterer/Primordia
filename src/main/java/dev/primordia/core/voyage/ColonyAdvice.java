package dev.primordia.core.voyage;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What a colony needs next, and where on its plan a building does the most. Pure. */
public final class ColonyAdvice {
    private ColonyAdvice() {}

    /** The four steps that a colony goes round in: spice pays for its world, a better world has room to build, and what is built keeps it quiet. */
    public enum Step { SPICE, WORLD, BUILD, QUIET }

    /** Defence at which an ordinary raid settles itself. */
    public static final int QUIET_AT = 2;
    /** How full a store asks to be emptied. */
    private static final double FULL = 0.75;

    /**
     * The step that needs the player most.
     *
     * @param room     what its store of spice holds, or 0 where none grows
     * @param slipping whether the planet is losing its level
     * @param free     how many more buildings its level has room for
     */
    public static Step most(int stored, int room, boolean slipping, int defence, int free, TerraRules.Stage stage) {
        if (slipping) return Step.WORLD;
        if (room > 0 && stored >= room * FULL) return Step.SPICE;
        if (free > 0) return Step.BUILD;
        if (defence < QUIET_AT) return Step.QUIET;
        return stage == TerraRules.Stage.LIVING ? Step.SPICE : Step.WORLD;
    }

    /** The free plots for a building, the one where it does the most first: a Works by a vent and Houses, a Hall by Houses and away from Works, and all others where they take no such place. */
    public static List<CityPlan.Plot> spots(Outpost o, TownBuilding kind, List<int[]> vents) {
        List<CityPlan.Plot> free = new ArrayList<>(CityPlan.plots(ColonyRules.RINGS));
        for (TownBuilding.Placed b : o.buildings()) free.removeAll(b.plots());
        free.sort(Comparator.comparingInt((CityPlan.Plot p) -> -worth(o, kind, p, vents)).thenComparingInt(p -> Math.abs(2 * p.minX() + CityPlan.PLOT) + Math.abs(2 * p.minZ() + CityPlan.PLOT)));
        return free;
    }

    private static int worth(Outpost o, TownBuilding kind, CityPlan.Plot p, List<int[]> vents) {
        int houses = 0, works = 0, halls = 0;
        var next = p.neighbours(ColonyRules.RINGS);
        for (TownBuilding.Placed b : o.buildings()) if (next.contains(b.plot())) {
            if (b.kind() == TownBuilding.HOUSE) houses++;
            else if (b.kind() == TownBuilding.WORKSHOP) works++;
            else if (b.kind() == TownBuilding.TEMPLE) halls++;
        }
        int half = CityPlan.PLOT / 2;
        boolean fed = Vents.reaches(vents, o.x(), o.z()) || Vents.reaches(vents, o.x() + p.minX() + half, o.z() + p.minZ() + half);
        return switch (kind) {
            case WORKSHOP -> (fed ? 10 : 0) + 2 * houses - 3 * halls;
            case HOUSE -> 2 * works + 2 * halls;
            case TEMPLE -> 2 * houses - 3 * works;
            default -> -houses - works - halls;
        };
    }
}
