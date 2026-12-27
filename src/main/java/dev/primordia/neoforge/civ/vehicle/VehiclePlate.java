package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

/**
 * A vehicle's maker's plate: what is remembered of the vehicle itself, which goes on when a lost one is built again. It gives
 * nothing but the reading of it.
 *
 * @param built   the world's day it was first built, or 0 where nobody knows
 * @param rebuilt how many times it was built again after a wreck
 * @param far     the blocks it has gone
 * @param loads   how often it was emptied after it took its load some way
 * @param fights  how many fights it was struck in
 */
public record VehiclePlate(long built, int rebuilt, double far, int loads, int fights) {
    public static final VehiclePlate NONE = made(0);
    /** The fewest blocks a load goes to count, and the ticks without a blow that end a fight. */
    static final int LOAD_GOES = 32, FIGHT_ENDS = 5 * 60 * 20;

    public static VehiclePlate made(long day) {
        return new VehiclePlate(day, 0, 0, 0, 0);
    }

    VehiclePlate again() {
        return new VehiclePlate(built, rebuilt + 1, far, loads, fights);
    }

    VehiclePlate went(double blocks) {
        return new VehiclePlate(built, rebuilt, far + blocks, loads, fights);
    }

    VehiclePlate delivered() {
        return new VehiclePlate(built, rebuilt, far, loads + 1, fights);
    }

    VehiclePlate fought() {
        return new VehiclePlate(built, rebuilt, far, loads, fights + 1);
    }

    /** What is on it, in words, without the day it was built; "" for one that has done nothing yet. */
    String words() {
        List<String> out = new ArrayList<>();
        if (far >= 1) out.add(Notify.text("civ.vehicles.plate.far", (long) far).getString());
        if (loads > 0) out.add(Notify.text("civ.vehicles.plate.loads", loads).getString());
        if (fights > 0) out.add(Notify.text("civ.vehicles.plate.fights", fights).getString());
        if (rebuilt > 0) out.add(Notify.text("civ.vehicles.plate.rebuilt", rebuilt).getString());
        return out.isEmpty() ? "" : String.join(", ", out) + ".";
    }

    CompoundTag save() {
        CompoundTag c = new CompoundTag();
        c.putLong("Built", built);
        c.putInt("Rebuilt", rebuilt);
        c.putDouble("Far", far);
        c.putInt("Loads", loads);
        c.putInt("Fights", fights);
        return c;
    }

    static VehiclePlate load(CompoundTag c) {
        return new VehiclePlate(c.getLong("Built"), c.getInt("Rebuilt"), c.getDouble("Far"), c.getInt("Loads"), c.getInt("Fights"));
    }
}
