package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;

/**
 * An empire's headquarters that is a city: one of the cities on its home world, grown over the ground of a capital.
 *
 * @param city which of the world's cities it is
 * @param at   the middle of its square; null where that city stays as it was, for want of room or because somebody has
 *             built round it
 * @param turn quarter turns clockwise from the way its plan is drawn
 * @param room what it keeps, counted from its middle as it stands
 */
public record Capital(String empire, HqKind kind, int city, @Nullable BlockPos at, int turn, HqPlan.Box room) {
    public static Capital kept(String empire, HqKind kind, int city) {
        return new Capital(empire, kind, city, null, 0, HqPlan.CITY);
    }

    /** Whether it has its own ground and plan. */
    public boolean grown() {
        return at != null;
    }

    /** Whether a spot is on its ground, from the bottom of the world to the top. */
    public boolean holds(double x, double z) {
        return at != null && x >= at.getX() + room.x0() && x < at.getX() + room.x1() + 1 && z >= at.getZ() + room.z0() && z < at.getZ() + room.z1() + 1;
    }

    /** How far a spot is from its ground, 0 on it. */
    public double out(double x, double z) {
        double dx = Math.max(0, Math.max(at.getX() + room.x0() - x, x - at.getX() - room.x1() - 1)), dz = Math.max(0, Math.max(at.getZ() + room.z0() - z, z - at.getZ() - room.z1() - 1));
        return Math.hypot(dx, dz);
    }
}
