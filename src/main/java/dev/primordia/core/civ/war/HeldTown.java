package dev.primordia.core.civ.war;

import java.util.UUID;

/**
 * A town of players that a rival ruler took in a siege and holds ({@link HeldTownRules}, {@code docs/held-towns.md}).
 *
 * @param town   the town
 * @param holder the side that holds it
 * @param city   the ruler's city, whose lord took it and whose chief sells it back
 * @param day    the town's own day played on which it fell
 * @param troops how many of the holder's stand in it
 */
public record HeldTown(UUID town, UUID holder, UUID city, long day, int troops) {
    public HeldTown {
        troops = Math.max(0, troops);
    }

    public HeldTown fewer(int fell) {
        return new HeldTown(town, holder, city, day, troops - fell);
    }
}
