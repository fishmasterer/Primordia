package dev.primordia.core;

import dev.primordia.core.civ.vehicle.*;
import java.util.ArrayList;
import java.util.List;
import static dev.primordia.core.civ.vehicle.VehiclePart.*;

/**
 * Dumps vehicles' boxes as lines for the offline preview (tools/vehicle-preview/render.py): a header
 * {@code # name paint accent domain}, then {@code x y z hx hy hz role turn roll} per box. Sample vehicles first, then
 * each chassis bare and each part alone (the boxes it adds to a chassis).
 */
public final class VehicleMeshExport {
    static final VehicleLooks TEAL = new VehicleLooks(0x3C8D93, 0xE9C46A, true, VehicleLooks.Trim.NONE);
    static final VehicleLooks RED = new VehicleLooks(0x9B2F2F, 0xE8DCC0, true, VehicleLooks.Trim.LANTERN);
    static final VehicleLooks PLUM = new VehicleLooks(0x6A4C93, 0xF1E3C8, true, VehicleLooks.Trim.FIGUREHEAD);
    static final VehicleLooks MOSS = new VehicleLooks(0x5B7F3A, 0xEDE3C8, true, VehicleLooks.Trim.AWNING);
    static final VehicleLooks SLATE = new VehicleLooks(0x4A5866, 0xC0503A, true, VehicleLooks.Trim.NONE);
    static final VehicleLooks OCHRE = new VehicleLooks(0xC98B2B, 0x3B4A6B, true, VehicleLooks.Trim.FIGUREHEAD);
    static final VehicleLooks PLAIN = new VehicleLooks(0x8A6A48, 0xD8CBB0, false, VehicleLooks.Trim.NONE);

    public static void main(String[] a) {
        double t = 6.0;
        sample("cargo-wagon", new VehicleDesign("Cargo wagon", WAGON, List.of(WHEELS, CARGO_CRATE, CARGO_CRATE, SPRING_ENGINE), MOSS), 0, 0);
        sample("war-wagon-ram", new VehicleDesign("War wagon", WAGON, List.of(WHEELS, RAM, IRON_PLATING, SPRING_ENGINE), RED), 0, 0);
        sample("catapult", new VehicleDesign("Catapult", CART, List.of(WHEELS, CATAPULT), SLATE), 0, 0);
        sample("skiff", new VehicleDesign("Skiff", SKIFF, List.of(SAIL, CARGO_CRATE), PLUM), 0, 0);
        sample("legged-walker", new VehicleDesign("Walker", WAGON, List.of(LEGS, BANNER_MAST, DIAMOND_PLATING, SPRING_ENGINE), TEAL), t, 0);
        sample("barge", new VehicleDesign("Barge", BARGE, List.of(SAIL, OARS, CARGO_CRATE, BANNER_MAST), TEAL), t, 0);
        sample("trade-cart", new VehicleDesign("Trade cart", CART, List.of(WHEELS, CARGO_CRATE), OCHRE), 0, 0);
        sample("war-barge", new VehicleDesign("War barge", BARGE, List.of(OARS, BANNER_MAST, IRON_PLATING, SPRING_ENGINE), RED), t, 0);
        sample("catapult-thrown", new VehicleDesign("Catapult", CART, List.of(WHEELS, CATAPULT), SLATE), 0, 1);

        for (VehiclePart c : List.of(CART, WAGON, SKIFF, BARGE)) dump("chassis-" + c.id, VehicleMesh.pieces(new VehicleDesign(c.title, c, List.of(), PLAIN), 0, false, 0), PLAIN, c);
        part(WHEELS, CART, List.of());
        part(WHEELS, WAGON, List.of());
        part(LEGS, WAGON, List.of());
        part(SAIL, SKIFF, List.of());
        part(OARS, BARGE, List.of());
        part(CARGO_CRATE, CART, List.of(WHEELS));
        part(BANNER_MAST, CART, List.of(WHEELS));
        part(RAM, WAGON, List.of(WHEELS));
        part(CATAPULT, CART, List.of(WHEELS));
        part(SPRING_ENGINE, CART, List.of(WHEELS));
        part(IRON_PLATING, CART, List.of(WHEELS));
        part(DIAMOND_PLATING, CART, List.of(WHEELS));
    }

    static void sample(String name, VehicleDesign d, double t, double arm) {
        dump(name, VehicleMesh.pieces(d, t, t > 0, arm), d.looks(), d.chassis());
    }

    /** The boxes {@code p} adds to a chassis carrying {@code with}. */
    static void part(VehiclePart p, VehiclePart chassis, List<VehiclePart> with) {
        VehicleLooks looks = TEAL;
        var base = VehicleMesh.pieces(new VehicleDesign("", chassis, with, looks), 0, false, 0);
        List<VehiclePart> parts = new ArrayList<>(with);
        parts.add(p);
        var all = new ArrayList<>(VehicleMesh.pieces(new VehicleDesign("", chassis, parts, looks), 0, false, 0));
        all.removeAll(base);
        dump("part-" + p.id + "-" + chassis.id, all, looks, chassis);
    }

    static void dump(String name, List<VehicleMesh.Piece> ps, VehicleLooks l, VehiclePart chassis) {
        System.out.println("# " + name + " " + Integer.toHexString(l.paint()) + " " + Integer.toHexString(l.accent()) + " " + chassis.domain);
        for (var p : ps)
            System.out.println(p.x() + " " + p.y() + " " + p.z() + " " + p.hx() + " " + p.hy() + " " + p.hz() + " " + p.role() + " " + p.turn() + " " + p.roll() + " " + p.yaw());
    }
}
