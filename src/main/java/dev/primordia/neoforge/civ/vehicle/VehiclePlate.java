package dev.primordia.neoforge.civ.vehicle;

import net.minecraft.nbt.CompoundTag;

/**
 * A vehicle's maker's plate: what is remembered of the vehicle itself, which goes on when a lost one is built again.
 *
 * @param built   the world's day it was first built, or 0 where nobody knows
 * @param rebuilt how many times it was built again after a wreck
 */
public record VehiclePlate(long built, int rebuilt) {
    public static final VehiclePlate NONE = new VehiclePlate(0, 0);

    VehiclePlate again() {
        return new VehiclePlate(built, rebuilt + 1);
    }

    CompoundTag save() {
        CompoundTag c = new CompoundTag();
        c.putLong("Built", built);
        c.putInt("Rebuilt", rebuilt);
        return c;
    }

    static VehiclePlate load(CompoundTag c) {
        return new VehiclePlate(c.getLong("Built"), c.getInt("Rebuilt"));
    }
}
