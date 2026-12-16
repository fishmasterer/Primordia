package dev.primordia.core.civ;

import java.util.UUID;

/**
 * A player's town. It is the same settlement as the tribe it grew from: {@link #id} is the tribe's id, so the land,
 * the members (now citizens) and their owner records carry over without being copied. Placing the Town Hall is the
 * tier-up from camp to town ({@code Simulation.TIER_NAMES}). Immutable; saved in the world (TownSavedData).
 *
 * @param id               the tribe's id, which is also the settlement's
 * @param leader           the player who founded it (the tribe's chief)
 * @param citizensAtFounding members when the Town Hall went down, for the journal and the founding toast
 * @param foundedDay       world day of founding
 * @param level            town level, 0 at founding to {@link TownLevel#MAX}, raised by ringing the Hall's bell
 */
public record Town(UUID id, UUID leader, String name, Hall hall, TownStyle style, int citizensAtFounding, long foundedDay, int level) {
    /** Where the Town Hall stands. */
    public record Hall(String dim, int x, int y, int z) {}

    public Town {
        if (name == null || name.isBlank()) name = "Town";
        if (style == null) style = TownStyle.MERCANTILE;
        level = Math.max(0, Math.min(TownLevel.MAX, level));
    }

    /** A town at level 0, as founded. */
    public Town(UUID id, UUID leader, String name, Hall hall, TownStyle style, int citizensAtFounding, long foundedDay) {
        this(id, leader, name, hall, style, citizensAtFounding, foundedDay, 0);
    }

    public Town withHall(Hall h) {
        return new Town(id, leader, name, h, style, citizensAtFounding, foundedDay, level);
    }

    public Town withName(String n) {
        return new Town(id, leader, n, hall, style, citizensAtFounding, foundedDay, level);
    }

    public Town withLevel(int l) {
        return new Town(id, leader, name, hall, style, citizensAtFounding, foundedDay, l);
    }
}
