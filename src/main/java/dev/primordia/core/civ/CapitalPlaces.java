package dev.primordia.core.civ;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The places of a Capital ({@link CitySize#CAPITAL}): a big market, a temple square and a park with a pond, each
 * {@link #SIDE} blocks square in the outer corner of a quarter. They are the big rival cities' own
 * ({@link BigCityBuilder#place}), and take the ground of four wards, so nothing else can be built there.
 */
public enum CapitalPlaces {
    MARKET(CityPlan.Quarter.SOUTH_WEST, 0), PARK(CityPlan.Quarter.SOUTH_EAST, 0), TEMPLE(CityPlan.Quarter.NORTH_WEST, 2);

    public static final int SIDE = CityPlan.PLACE1 - CityPlan.PLACE0 + 1;
    public static final List<CapitalPlaces> ALL = List.of(values());

    /** Its name in a save. */
    public final String id = name().toLowerCase(java.util.Locale.ROOT);
    public final CityPlan.Quarter quarter;
    /** Quarter turns, so that it opens toward the Hall. */
    private final int turn;

    CapitalPlaces(CityPlan.Quarter quarter, int turn) {
        this.quarter = quarter;
        this.turn = turn;
    }

    /** The place in the corner of a quarter, if it has one. */
    public static Optional<CapitalPlaces> in(CityPlan.Quarter q) {
        for (CapitalPlaces p : values()) if (p.quarter == q) return Optional.of(p);
        return Optional.empty();
    }

    /** Its corner nearest north-west, as an offset from the Hall. */
    public int minX() {
        return quarter == CityPlan.Quarter.NORTH_EAST || quarter == CityPlan.Quarter.SOUTH_EAST ? CityPlan.PLACE0 : -CityPlan.PLACE1;
    }

    public int minZ() {
        return quarter == CityPlan.Quarter.SOUTH_EAST || quarter == CityPlan.Quarter.SOUTH_WEST ? CityPlan.PLACE0 : -CityPlan.PLACE1;
    }

    private static final Map<String, List<TownWall.Spot>> SPOTS = new ConcurrentHashMap<>();

    /** Its blocks in a palette, offsets from the Hall with y 0 the ground, from the ground up. */
    public List<TownWall.Spot> spots(String palette) {
        return SPOTS.computeIfAbsent(this + "/" + palette, key -> {
            CityBuilder.Plan at = new CityBuilder.Plan(CityPlan.PLACE1 + 1);
            BigCityBuilder.place(this, TownWall.kit(palette)).forEach((x, y, z, b) -> {
                if (x < 0 || z < 0 || x >= SIDE || z >= SIDE) return;
                int wx = minX() + (turn == 2 ? SIDE - 1 - x : x), wz = minZ() + (turn == 2 ? SIDE - 1 - z : z);
                at.set(wx, y, wz, CityBuilder.turn(b, turn));
            });
            return TownDress.hallSpots(at);
        });
    }
}
