package dev.primordia.core.civ;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * What a town's finished buildings do (civilization-stage-research.md section 9.4) and which districts they name
 * (section 12). Only finished buildings count; one in progress does nothing yet.
 */
public final class TownEffects {
    private TownEffects() {}

    /** Citizens each finished House adds above the tribe's 14. */
    public static final int CITIZENS_PER_HOUSE = 4;
    /** A finished Granary multiplies the food store's cap by this (more Granaries don't stack). */
    public static final int GRANARY_FOOD_FACTOR = 2;
    /** Guard posts per finished Barracks. */
    public static final int GUARDS_PER_BARRACKS = 4;

    public static int count(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        int n = 0;
        for (TownBuilding.Placed b : placed) if (b.done() && b.kind() == kind) n++;
        return n;
    }

    public static boolean has(Collection<TownBuilding.Placed> placed, TownBuilding kind) {
        return count(placed, kind) > 0;
    }

    /** Citizens the town's Houses add to the tribe's population cap. */
    public static int extraCitizens(Collection<TownBuilding.Placed> placed) {
        return CITIZENS_PER_HOUSE * count(placed, TownBuilding.HOUSE);
    }

    /** The food store's cap with the town's Granary. */
    public static int foodCap(int tribeCap, Collection<TownBuilding.Placed> placed) {
        return has(placed, TownBuilding.GRANARY) ? tribeCap * GRANARY_FOOD_FACTOR : tribeCap;
    }

    public static int guardPosts(Collection<TownBuilding.Placed> placed) {
        return GUARDS_PER_BARRACKS * count(placed, TownBuilding.BARRACKS);
    }

    /** Raids are warned of one dusk earlier with a Watchtower. */
    public static int raidWarningDusks(Collection<TownBuilding.Placed> placed) {
        return has(placed, TownBuilding.WATCHTOWER) ? 1 : 0;
    }

    /**
     * Each quarter's district: named by the first building placed in it (finished or not, so the name shows as soon as
     * the plan is down). A quarter with no building has no district.
     */
    public static Map<CityPlan.Quarter, TownBuilding.District> districts(Iterable<TownBuilding.Placed> placedInOrder) {
        Map<CityPlan.Quarter, TownBuilding.District> out = new EnumMap<>(CityPlan.Quarter.class);
        for (TownBuilding.Placed b : placedInOrder) out.putIfAbsent(b.plot().quarter(), b.kind().district);
        return out;
    }

    /** Districts with at least one finished building, for the size gate. */
    public static int namedDistricts(java.util.List<TownBuilding.Placed> placedInOrder) {
        Map<CityPlan.Quarter, TownBuilding.District> d = districts(placedInOrder);
        int n = 0;
        for (var e : d.entrySet()) {
            boolean built = false;
            for (TownBuilding.Placed b : placedInOrder) built |= b.done() && b.plot().quarter() == e.getKey();
            if (built) n++;
        }
        return n;
    }

    /** The district a quarter has, or would get from a building of {@code kind} placed now. */
    public static TownBuilding.District districtFor(Iterable<TownBuilding.Placed> placedInOrder, CityPlan.Quarter quarter,
                                                    TownBuilding kind) {
        return Optional.ofNullable(districts(placedInOrder).get(quarter)).orElse(kind.district);
    }

    /** One + or - a plot gets from a neighbour or its district (section 12's links), in cheer. */
    public record Link(String text, int cheer) {}

    /**
     * The links a building of {@code kind} on {@code plot} would have with the buildings already placed: a House next
     * to a Temple +1, a House next to a Barracks or Workshop -1 (noise), a Workshop next to a Barracks +1, a Market next
     * to a House +1, and a House in a Works district -1. Shown on the ghost before placing.
     */
    public static java.util.List<Link> links(java.util.List<TownBuilding.Placed> placedInOrder, CityPlan.Plot plot,
                                             TownBuilding kind, int rings) {
        java.util.List<Link> out = new java.util.ArrayList<>();
        java.util.Set<TownBuilding> near = java.util.EnumSet.noneOf(TownBuilding.class);
        for (CityPlan.Plot n : plot.neighbours(rings))
            for (TownBuilding.Placed b : placedInOrder) if (b.plots().contains(n)) near.add(b.kind());
        switch (kind) {
            case HOUSE -> {
                if (near.contains(TownBuilding.TEMPLE)) out.add(new Link("Next to the Temple", 1));
                if (near.contains(TownBuilding.BARRACKS) || near.contains(TownBuilding.WORKSHOP)) out.add(new Link("Noise from the Works", -1));
                if (districtFor(placedInOrder, plot.quarter(), kind) == TownBuilding.District.WORKS) out.add(new Link("In the Works district", -1));
            }
            case MARKET -> { if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Customers next door", 1)); }
            case WORKSHOP -> { if (near.contains(TownBuilding.BARRACKS)) out.add(new Link("Next to the forge", 1)); }
            case TEMPLE -> { if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Homes next door", 1)); }
            case BARRACKS -> { if (near.contains(TownBuilding.HOUSE)) out.add(new Link("Noise for the homes", -1)); }
            default -> {}
        }
        return out;
    }

    /** The town's cheer: the sum of every finished building's links, counted against what stood before it. */
    public static int cheer(java.util.List<TownBuilding.Placed> placedInOrder, int rings) {
        int total = 0;
        for (int i = 0; i < placedInOrder.size(); i++) {
            TownBuilding.Placed b = placedInOrder.get(i);
            if (!b.done()) continue;
            for (Link l : links(placedInOrder.subList(0, i), b.plot(), b.kind(), rings)) total += l.cheer();
        }
        return total;
    }
}
