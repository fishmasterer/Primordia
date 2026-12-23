package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.List;

import static dev.primordia.core.civ.vehicle.VehiclePart.*;

/** The vehicles the editor has to start from, each one that can be built as it is. */
public enum VehicleStarter {
    CART_STARTER("Cart", "Light, with one crate", CART, WHEELS, CARGO_CRATE),
    WAGON_STARTER("Wagon", "Heavy, with two crates", WAGON, WHEELS, CARGO_CRATE, CARGO_CRATE),
    SKIFF_STARTER("Skiff", "A light boat with a sail", SKIFF, SAIL),
    BARGE_STARTER("Barge", "A heavy boat with oars", BARGE, OARS, CARGO_CRATE),
    RAM_WAGON("Ram wagon", "Opens gates", WAGON, WHEELS, RAM, IRON_PLATING),
    BANNER_CART("Banner cart", "Brings loyalty", CART, WHEELS, VehiclePart.BANNER_MAST),
    TAP_WAGON("Tap wagon", "Works a Claim Post", WAGON, WHEELS),
    CREW_WAGON("Crew wagon", "Seats six", WAGON, WHEELS);

    public final String title, about;
    private final VehiclePart chassis;
    private final List<VehiclePart> parts;

    VehicleStarter(String title, String about, VehiclePart chassis, VehiclePart... parts) {
        this.title = title;
        this.about = about;
        this.chassis = chassis;
        this.parts = List.of(parts);
    }

    /** The parts of it, in these colours. */
    public ShipLayout layout(VehicleLooks looks) {
        ShipLayout l = LegacyVehicles.convert(VehicleDesign.of(title, chassis, parts, new VehicleLooks(looks.paint(), looks.accent(), false, List.of())));
        return switch (this) {
            case TAP_WAGON -> l.place(new Placed("v_tap_rig", ShipLayout.MIDDLE, 1, 2));
            case CREW_WAGON -> l.place(new Placed("v_bench", ShipLayout.MIDDLE, 1, 2));
            default -> l;
        };
    }
}
