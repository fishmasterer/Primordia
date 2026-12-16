package dev.primordia.core;

import dev.primordia.core.civ.vehicle.*;
import java.util.List;
import static dev.primordia.core.civ.vehicle.VehiclePart.*;

/** Dumps sample vehicles' boxes as lines for the offline preview: name, then x y z hx hy hz role turn. */
public final class VehicleMeshExport {
    public static void main(String[] a) {
        var teal = new VehicleLooks(0x3C8D93, 0xE9C46A, true, VehicleLooks.Trim.NONE);
        var red = new VehicleLooks(0x9B2F2F, 0xE8DCC0, true, VehicleLooks.Trim.LANTERN);
        var plum = new VehicleLooks(0x6A4C93, 0xF1E3C8, true, VehicleLooks.Trim.FIGUREHEAD);
        var moss = new VehicleLooks(0x5B7F3A, 0xD9A441, true, VehicleLooks.Trim.AWNING);
        var slate = new VehicleLooks(0x4A5866, 0xC0503A, true, VehicleLooks.Trim.NONE);
        List<Object[]> s = List.of(
                new Object[]{"cargo-wagon", new VehicleDesign("Cargo wagon", WAGON, List.of(WHEELS, CARGO_CRATE, CARGO_CRATE, SPRING_ENGINE), moss), 0.0},
                new Object[]{"war-wagon-ram", new VehicleDesign("War wagon", WAGON, List.of(WHEELS, RAM, IRON_PLATING, SPRING_ENGINE), red), 0.0},
                new Object[]{"catapult", new VehicleDesign("Catapult", CART, List.of(WHEELS, CATAPULT), slate), 0.0},
                new Object[]{"skiff", new VehicleDesign("Skiff", SKIFF, List.of(SAIL, CARGO_CRATE), plum), 0.0},
                new Object[]{"legged-walker", new VehicleDesign("Walker", WAGON, List.of(LEGS, BANNER_MAST, DIAMOND_PLATING, SPRING_ENGINE), teal), 6.0},
                new Object[]{"barge", new VehicleDesign("Barge", BARGE, List.of(SAIL, OARS, CARGO_CRATE, BANNER_MAST), teal), 4.0});
        for (Object[] o : s) {
            VehicleDesign d = (VehicleDesign) o[1];
            System.out.println("# " + o[0] + " " + Integer.toHexString(d.looks().paint()) + " " + Integer.toHexString(d.looks().accent()) + " " + d.chassis().domain);
            for (var p : VehicleMesh.pieces(d, (double) o[2], (double) o[2] > 0, 0))
                System.out.println(p.x() + " " + p.y() + " " + p.z() + " " + p.hx() + " " + p.hy() + " " + p.hz() + " " + p.role() + " " + p.turn());
        }
    }
}
