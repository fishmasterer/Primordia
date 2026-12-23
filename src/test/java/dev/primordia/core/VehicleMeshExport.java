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

    static VehicleDesign.Fitted f(VehiclePart p, Mount m) {
        return new VehicleDesign.Fitted(p, m);
    }

    static VehicleLooks trims(VehicleLooks base, Object... at) {
        VehicleLooks l = base;
        for (int i = 0; i < at.length; i += 2) l = l.with((VehicleLooks.Anchor) at[i], (VehicleLooks.Trim) at[i + 1]);
        return l;
    }

    static VehicleDesign v(String name, VehiclePart c, VehicleLooks l, VehicleDesign.Fitted... fs) {
        return new VehicleDesign(name, c, List.of(fs), l);
    }

    /** The Workshop mockup's design. */
    static VehicleDesign mock() {
        return v("Cargo wagon", WAGON, trims(MOSS, VehicleLooks.Anchor.TOP, VehicleLooks.Trim.AWNING, VehicleLooks.Anchor.FRONT, VehicleLooks.Trim.LANTERN,
                VehicleLooks.Anchor.BACK, VehicleLooks.Trim.BELL), f(WHEELS, Mount.UNDER), f(CARGO_CRATE, Mount.DECK), f(CARGO_CRATE, Mount.DECK), f(SPRING_ENGINE, Mount.REAR));
    }

    public static void main(String[] a) {
        if (a.length > 0 && a[0].equals("marks")) { // mount and anchor markers for the mockup: kind letter x y z
            VehicleDesign d = mock();
            for (Mount m : Mount.values())
                for (int i = 0; i < m.room(d.chassis()); i++) {
                    double[] p = VehicleMesh.mountPoint(d, m, i);
                    System.out.println("mount " + m.title.charAt(0) + " " + p[0] + " " + p[1] + " " + p[2]);
                }
            for (VehicleLooks.Anchor an : VehicleLooks.Anchor.values()) {
                double[] p = VehicleMesh.anchorPoint(d, an);
                System.out.println("anchor " + an.title.charAt(0) + " " + p[0] + " " + p[1] + " " + p[2]);
            }
            return;
        }
        double t = 6.0;
        var F = VehicleLooks.Anchor.FRONT;
        var B = VehicleLooks.Anchor.BACK;
        var L = VehicleLooks.Anchor.LEFT;
        var R = VehicleLooks.Anchor.RIGHT;
        var T = VehicleLooks.Anchor.TOP;
        sample("cargo-wagon", v("Cargo wagon", WAGON, trims(MOSS, T, VehicleLooks.Trim.AWNING, F, VehicleLooks.Trim.LANTERN, B, VehicleLooks.Trim.BELL),
                f(WHEELS, Mount.UNDER), f(CARGO_CRATE, Mount.DECK), f(CARGO_CRATE, Mount.DECK), f(SPRING_ENGINE, Mount.REAR)), 0, 0);
        sample("war-wagon-ram", v("War wagon", WAGON, trims(RED, L, VehicleLooks.Trim.SHIELDS, R, VehicleLooks.Trim.SHIELDS, B, VehicleLooks.Trim.LANTERN),
                f(WHEELS, Mount.UNDER), f(RAM, Mount.FRONT), f(IRON_PLATING, Mount.SIDES), f(SPRING_ENGINE, Mount.DECK)), 0, 0);
        sample("catapult", v("Catapult", CART, trims(SLATE, R, VehicleLooks.Trim.BUNTING), f(WHEELS, Mount.UNDER), f(CATAPULT, Mount.DECK)), 0, 0);
        sample("skiff", v("Skiff", SKIFF, trims(PLUM, F, VehicleLooks.Trim.FIGUREHEAD, B, VehicleLooks.Trim.LANTERN, L, VehicleLooks.Trim.SHIELDS),
                f(SAIL, Mount.MAST), f(CARGO_CRATE, Mount.DECK)), 0, 0);
        sample("legged-walker", v("Walker", WAGON, trims(TEAL, F, VehicleLooks.Trim.FIGUREHEAD, T, VehicleLooks.Trim.BUNTING),
                f(LEGS, Mount.UNDER), f(BANNER_MAST, Mount.MAST), f(DIAMOND_PLATING, Mount.FRONT), f(SPRING_ENGINE, Mount.DECK)), t, 0);
        sample("barge", v("Trade barge", BARGE, trims(TEAL, T, VehicleLooks.Trim.AWNING, F, VehicleLooks.Trim.FIGUREHEAD, B, VehicleLooks.Trim.LANTERN),
                f(SAIL, Mount.MAST), f(OARS, Mount.SIDES), f(CARGO_CRATE, Mount.DECK), f(CARGO_CRATE, Mount.DECK)), t, 0);
        sample("trade-cart", v("Trade cart", CART, trims(OCHRE, F, VehicleLooks.Trim.FIGUREHEAD, R, VehicleLooks.Trim.LANTERN, T, VehicleLooks.Trim.BUNTING),
                f(WHEELS, Mount.UNDER), f(CARGO_CRATE, Mount.DECK)), 0, 0);
        sample("war-barge", v("War barge", BARGE, trims(RED, F, VehicleLooks.Trim.FIGUREHEAD, R, VehicleLooks.Trim.SHIELDS, B, VehicleLooks.Trim.LANTERN),
                f(OARS, Mount.SIDES), f(BANNER_MAST, Mount.MAST), f(IRON_PLATING, Mount.FRONT), f(SPRING_ENGINE, Mount.DECK)), t, 0);
        sample("catapult-thrown", v("Catapult", CART, trims(SLATE, R, VehicleLooks.Trim.BUNTING), f(WHEELS, Mount.UNDER), f(CATAPULT, Mount.DECK)), 0, 1);
        for (var k : dev.primordia.core.civ.war.EngineRules.Kind.values()) { // the city's engines: loaded, thrown, knocked out
            dump("engine-" + k.id, dev.primordia.core.civ.war.EngineMesh.pieces(k, 0, false), PLAIN, CART);
            dump("engine-" + k.id + "-thrown", dev.primordia.core.civ.war.EngineMesh.pieces(k, 1, false), PLAIN, CART);
            dump("engine-" + k.id + "-out", dev.primordia.core.civ.war.EngineMesh.pieces(k, 0, true), PLAIN, CART);
        }
        for (double arm : new double[]{0.0, 0.7, 1.0})
            sample("ram-strike-" + (int) (arm * 10), v("War wagon", WAGON, RED, f(WHEELS, Mount.UNDER), f(RAM, Mount.FRONT), f(IRON_PLATING, Mount.SIDES),
                    f(SPRING_ENGINE, Mount.DECK)), 0, arm);
        // The same four parts on different mounts.
        sample("ram-skiff", v("Ram skiff", SKIFF, SLATE, f(OARS, Mount.SIDES), f(RAM, Mount.FRONT)), 0, 0);
        sample("ram-barge", v("Ram barge", BARGE, SLATE, f(OARS, Mount.SIDES), f(RAM, Mount.FRONT), f(SPRING_ENGINE, Mount.DECK)), 0, 0);
        sample("siege-wagon-a", v("Siege wagon A", WAGON, SLATE, f(WHEELS, Mount.UNDER), f(CATAPULT, Mount.DECK), f(CARGO_CRATE, Mount.REAR), f(IRON_PLATING, Mount.SIDES)), 0, 0);
        sample("siege-wagon-b", v("Siege wagon B", WAGON, SLATE, f(WHEELS, Mount.UNDER), f(CATAPULT, Mount.DECK), f(CARGO_CRATE, Mount.DECK), f(IRON_PLATING, Mount.FRONT)), 0, 0);

        for (VehiclePart c : List.of(CART, WAGON, SKIFF, BARGE)) dump("chassis-" + c.id, VehicleMesh.pieces(VehicleDesign.of(c.title, c, List.of(), PLAIN), 0, false, 0), PLAIN, c);
        part(WHEELS, Mount.UNDER, CART, List.of());
        part(WHEELS, Mount.UNDER, WAGON, List.of());
        part(LEGS, Mount.UNDER, WAGON, List.of());
        part(SAIL, Mount.MAST, SKIFF, List.of());
        part(OARS, Mount.SIDES, BARGE, List.of());
        part(CARGO_CRATE, Mount.DECK, CART, List.of(WHEELS));
        part(CARGO_CRATE, Mount.REAR, CART, List.of(WHEELS));
        part(BANNER_MAST, Mount.MAST, CART, List.of(WHEELS));
        part(RAM, Mount.FRONT, WAGON, List.of(WHEELS));
        part(CATAPULT, Mount.DECK, CART, List.of(WHEELS));
        part(BOLT_THROWER, Mount.DECK, CART, List.of(WHEELS));
        part(SIEGE_TOWER, Mount.FRONT, WAGON, List.of(WHEELS));
        part(SPRING_ENGINE, Mount.DECK, WAGON, List.of(WHEELS));
        part(SPRING_ENGINE, Mount.REAR, WAGON, List.of(WHEELS));
        part(IRON_PLATING, Mount.SIDES, CART, List.of(WHEELS));
        part(IRON_PLATING, Mount.FRONT, CART, List.of(WHEELS));
        part(DIAMOND_PLATING, Mount.SIDES, CART, List.of(WHEELS));
        part(DIAMOND_PLATING, Mount.FRONT, SKIFF, List.of(OARS));
        for (VehicleLooks.Trim tr : VehicleLooks.Trim.values()) {
            if (tr == VehicleLooks.Trim.NONE) continue;
            VehicleDesign base = VehicleDesign.of("", WAGON, List.of(WHEELS), TEAL);
            var withT = new ArrayList<>(VehicleMesh.pieces(base.withLooks(TEAL.with(tr.anchors.get(0), tr)), 0, false, 0));
            withT.removeAll(VehicleMesh.pieces(base, 0, false, 0));
            dump("trim-" + tr.id, withT, TEAL, WAGON);
        }
    }

    static void sample(String name, VehicleDesign d, double t, double arm) {
        dump(name, VehicleMesh.pieces(d, t, t > 0, arm), d.looks(), d.chassis());
    }

    /** The boxes {@code p} adds on mount {@code m} to a chassis carrying {@code with}. */
    static void part(VehiclePart p, Mount m, VehiclePart chassis, List<VehiclePart> with) {
        VehicleLooks looks = TEAL;
        VehicleDesign base = VehicleDesign.of("", chassis, with, looks);
        var before = VehicleMesh.pieces(base, 0, false, 0);
        var all = new ArrayList<>(VehicleMesh.pieces(base.withMount(m, 0, p), 0, false, 0));
        all.removeAll(before);
        dump("part-" + p.id + "-" + m.id + "-" + chassis.id, all, looks, chassis);
    }

    static void dump(String name, List<VehicleMesh.Piece> ps, VehicleLooks l, VehiclePart chassis) {
        System.out.println("# " + name + " " + Integer.toHexString(l.paint()) + " " + Integer.toHexString(l.accent()) + " " + chassis.domain);
        for (var p : ps)
            System.out.println(p.x() + " " + p.y() + " " + p.z() + " " + p.hx() + " " + p.hy() + " " + p.hz() + " " + p.role() + " " + p.turn() + " " + p.roll() + " " + p.yaw());
    }
}
