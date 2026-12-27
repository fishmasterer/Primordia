package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.UUID;

/**
 * Squads of a rival city that are out together, on their way to raid a town or on their way home (docs/squads.md, "Rival
 * armies"). A city has one at most, and keeps it itself ({@link CityRoster}): its squads never leave the city's own list. It is
 * in its city's dimension. Immutable.
 *
 * @param town   whom it sets out against
 * @param squads by their ids
 * @param home   whether it is on its way back
 */
public record CityArmy(UUID id, UUID town, List<UUID> squads, boolean home, double x, double z) {
    public CityArmy {
        squads = List.copyOf(squads);
    }

    public CityArmy at(double nx, double nz) {
        return new CityArmy(id, town, squads, home, nx, nz);
    }

    public CityArmy homeward(boolean back) {
        return new CityArmy(id, town, squads, back, x, z);
    }

    public double from(double ox, double oz) {
        return Math.hypot(ox - x, oz - z);
    }
}
