package dev.primordia.core.civ;

import java.util.Optional;

/**
 * Whether a building a player put up by hand on a free plot counts as one of the town's buildings, beside those its
 * citizens raise from blueprints (Minecraft feel audit, finding 3). A simple check, as a villager's house is: enough
 * built blocks, the kind's work block (block tag {@code primordia:town_work/<kind>}), and for anything but a civic
 * object a door and a roof over a room to stand in.
 *
 * <p>It adds a way in and takes nothing away: a hand-built building pays the kind's money as any other does, keeps
 * every rule of the kind (one Spire, the Shaper's Hall waits for Town size), and builders mend it from a copy of
 * itself. Its materials are the blocks it is made of, so the stockpile pays none.
 */
public final class HandBuilt {
    private HandBuilt() {}

    /** What one block of the plot is, for the check. */
    public enum Cell { OPEN, SOLID, DOOR, WORK }

    /** What a spot holds, from the plot's lowest corner at its floor height; below y 0 is the ground. */
    @FunctionalInterface
    public interface Look {
        Cell at(int x, int y, int z);
    }

    /** Why a hand-built building doesn't count yet, checked in this order. */
    public enum Missing { SPIRE, WORK, SMALL, DOOR, ROOF }

    /** Columns that must have a room under a roof: two blocks to stand in with something over them. */
    public static final int ROOFED = 4;

    /** Whether the kind may be built by hand at all. The Unity Spire keeps its own shape, a Bone Arch needs its Great Bone, and a World Garden its minerals. */
    public static boolean may(TownBuilding kind) {
        return kind != TownBuilding.SPIRE && kind != TownBuilding.BONE_ARCH && kind != TownBuilding.WORLD_GARDEN && !kind.colonyOnly();
    }

    /**
     * What it lacks, or empty if it counts.
     *
     * @param size   the plot's width
     * @param height how high to look
     * @param built  how many built blocks the plot has (as {@link OwnPlan} copies them)
     */
    public static Optional<Missing> missing(TownBuilding kind, int size, int height, int built, Look look) {
        if (!may(kind)) return Optional.of(Missing.SPIRE);
        boolean work = false, door = false;
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) for (int y = 0; y < height; y++) {
            Cell c = look.at(x, y, z);
            work |= c == Cell.WORK;
            door |= c == Cell.DOOR;
        }
        if (!work) return Optional.of(Missing.WORK);
        if (built < OwnPlan.least(kind)) return Optional.of(Missing.SMALL);
        if (kind.civic()) return Optional.empty();
        if (!door) return Optional.of(Missing.DOOR);
        if (roofed(size, height, look) < ROOFED) return Optional.of(Missing.ROOF);
        return Optional.empty();
    }

    /** How many columns have a room under a roof: a floor (or the ground), two open blocks on it, and a solid block higher up. */
    public static int roofed(int size, int height, Look look) {
        int n = 0;
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) {
            boolean room = false;
            for (int y = 0; y + 2 < height && !room; y++) {
                if (look.at(x, y, z) != Cell.OPEN || look.at(x, y + 1, z) != Cell.OPEN) continue;
                if (y > 0 && look.at(x, y - 1, z) == Cell.OPEN) continue;
                for (int up = y + 2; up < height; up++) {
                    Cell c = look.at(x, up, z);
                    if (c == Cell.SOLID || c == Cell.WORK) { room = true; break; }
                }
            }
            if (room) n++;
        }
        return n;
    }
}
