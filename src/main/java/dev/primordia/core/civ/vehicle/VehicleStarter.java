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
    CREW_WAGON("Crew wagon", "Seats six", WAGON, WHEELS),
    BALLOON("Balloon", "Hovers, and goes anywhere", null),
    PLANE("Plane", "Fast, and needs a road to take off", null);

    public final String title, about;
    private final VehiclePart chassis;
    private final List<VehiclePart> parts;

    VehicleStarter(String title, String about, VehiclePart chassis, VehiclePart... parts) {
        this.title = title;
        this.about = about;
        this.chassis = chassis;
        this.parts = List.of(parts);
    }

    /** Whether it flies, which a town has to earn. */
    public boolean flies() {
        return chassis == null;
    }

    /** The gas bag hangs over the back of the deck and the bench is out in front of it, so no head reaches into it. */
    private static final List<Placed> BALLOON_PARTS = List.of(new Placed("v_deck", 2, 0, 3), new Placed("v_deck", 2, 0, 2), new Placed("v_deck", 2, 0, 4),
            new Placed("v_bench", 2, 0, 5), new Placed("v_burner", 2, 1, 3), new Placed("v_horn", 2, 1, 2), new Placed("v_gas_bag", 2, 2, 2));
    private static final List<Placed> PLANE_PARTS = List.of(new Placed("v_beam", 2, 0, 3), new Placed("v_beam", 2, 0, 4), new Placed("v_bench", 2, 1, 4),
            new Placed("v_boiler", 2, 1, 3), new Placed("v_wheel", 3, 0, 3), new Placed("v_wheel", 1, 0, 3, 0, true), new Placed("v_tail", 2, 0, 2),
            new Placed("v_propeller", 2, 0, 5), new Placed("v_wing", 3, 1, 4), new Placed("v_wing", 1, 1, 4, 0, true));

    /** The parts of it, in these colours. */
    public ShipLayout layout(VehicleLooks looks) {
        if (flies()) return new ShipLayout(title, this == PLANE ? PLANE_PARTS : BALLOON_PARTS, List.of(), looks.paint(), looks.accent());
        ShipLayout l = LegacyVehicles.convert(VehicleDesign.of(title, chassis, parts, new VehicleLooks(looks.paint(), looks.accent(), false, List.of())));
        return switch (this) {
            case TAP_WAGON -> l.place(new Placed("v_tap_rig", ShipLayout.MIDDLE, 1, 2));
            case CREW_WAGON -> l.place(new Placed("v_bench", ShipLayout.MIDDLE, 1, 2));
            default -> l;
        };
    }
}
