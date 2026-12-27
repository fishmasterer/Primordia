package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/** What a vehicle's parts do for those who ride it (docs/vehicles.md, "Comfort"). Pure; {@code civ.vehicle.Aboard} does it. */
public enum Comfort {
    /** Its riders can sleep through the night aboard. */ BUNK,
    /** A furnace and a crafting table that work on the way. */ GALLEY,
    /** Mobs can't hit whoever sits in it. */ CABIN;

    /** How many sleep in one bunk. */
    public static final int SLEEPERS = 2;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Set<Comfort> of(ShipLayout l) {
        Set<Comfort> out = EnumSet.noneOf(Comfort.class);
        for (var p : l.modules()) VehicleParts.spec(p).map(VehiclePartSpec::comfort).ifPresent(out::add);
        return out;
    }
}
