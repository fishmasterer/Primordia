package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;

import java.util.ArrayList;
import java.util.List;

/**
 * A design from the old Workshop, a chassis with parts on its mounts, as a vehicle of parts. The same design always comes out
 * the same, with the same hull, seats, hold and armour, and within half a block a second of its speed
 * (0.7 for a boat with both a sail and oars, which now weigh something).
 */
public final class LegacyVehicles {
    private LegacyVehicles() {}

    /** The middle column, and the ones beside it. */
    private static final int M = ShipLayout.MIDDLE, L = M - 1, R = M + 1;

    public static ShipLayout convert(VehicleDesign d) {
        VehiclePart c = d.chassis();
        List<Placed> out = new ArrayList<>(body(c));
        int front = 5; // every body ends at 4
        if (d.has(VehiclePart.WHEELS) || d.has(VehiclePart.LEGS)) {
            String id = d.has(VehiclePart.LEGS) ? "v_leg" : "v_wheel";
            for (int z : c.heavy() ? new int[]{1, 4} : new int[]{3}) pair(out, id, 0, z);
        }
        if (d.has(VehiclePart.OARS)) pair(out, "v_oars", c.heavy() ? 1 : 0, 3);
        if (d.has(VehiclePart.SAIL)) out.add(c.heavy() ? at("v_sail", M, 2, 3) : at("v_sail", M, 1, 3));
        if (d.has(VehiclePart.RAM)) out.add(at("v_ram", M, 0, front));
        if (d.has(VehiclePart.SIEGE_TOWER)) out.add(at("v_siege_tower", M, 0, front));
        // The deck and the rear: what stands on a bed goes first, and what is left over stands on top of it.
        List<int[]> free = new ArrayList<>(tops(c));
        for (VehiclePart p : d.parts()) switch (p) {
            case CARGO_CRATE, SPRING_ENGINE, BOLT_THROWER -> {
                int[] t = free.remove(0);
                out.add(at(p == VehiclePart.CARGO_CRATE ? "v_crate" : p == VehiclePart.SPRING_ENGINE ? "v_spring_engine" : "v_bolt_thrower", t[0], t[1], t[2]));
            }
            default -> {}
        }
        if (d.has(VehiclePart.CATAPULT)) put(out, "v_catapult", new int[][]{{M, 1, 2}, {M, 2, 1}});
        if (d.has(VehiclePart.BANNER_MAST)) put(out, "v_banner_mast", new int[][]{c.heavy() ? new int[]{M, 2, 3} : new int[]{M, 1, 3}, {M, 1, 2}, {M, 1, 1}, {M, 1, 3}, {M, 2, 1}, {M, 2, 2}, {M, 2, 3}});
        for (VehicleDesign.Fitted f : d.fitted()) if (f.part().plating()) {
            String id = f.part() == VehiclePart.DIAMOND_PLATING ? "v_diamond_plate" : "v_iron_plate";
            if (f.mount() == Mount.FRONT) {
                out.add(at(id, M, 0, front));
                out.add(at(id, M, 1, front));
            } else {
                int y = c == VehiclePart.CART || c == VehiclePart.WAGON ? 1 : c.heavy() ? 1 : 0;
                out.add(new Placed(id, R, y, 4, 1, false));
                out.add(new Placed(id, L, y, 4, 3, false));
            }
        }
        ShipLayout l = new ShipLayout(d.name(), out, List.of(), d.looks().paint(), d.looks().accent());
        for (VehicleLooks.Placed t : d.looks().trims()) l = trimmed(l, t);
        return l;
    }

    private static Placed at(String id, int x, int y, int z) {
        return new Placed(id, x, y, z);
    }

    /** One on each side of the middle: drawn for the right, so the left one is flipped. */
    private static void pair(List<Placed> out, String id, int y, int z) {
        out.add(at(id, R, y, z));
        out.add(new Placed(id, L, y, z, 0, true));
    }

    /** The chassis without what moves it. */
    private static List<Placed> body(VehiclePart c) {
        return switch (c) {
            case WAGON -> List.of(at("v_beam", M, 0, 0), at("v_bed", M, 0, 1), at("v_bed", M, 0, 2), at("v_bed", M, 0, 3), at("v_beam", M, 0, 4), at("v_bench", M, 1, 4), new Placed("v_bench", M, 1, 0, 2, false));
            case SKIFF -> List.of(at("v_bed", M, 0, 2), at("v_hull", M, 0, 3), at("v_hull", M, 0, 4), at("v_bench", M, 1, 4));
            case BARGE -> List.of(at("v_keel", M, 0, 1), at("v_keel", M, 0, 2), at("v_keel", M, 0, 3), at("v_hull", M, 0, 4), at("v_bed", M, 1, 2), at("v_bed", M, 1, 3), at("v_bed", L, 1, 2), at("v_bed", R, 1, 2),
                    at("v_bench", M, 1, 4), new Placed("v_bench", M, 1, 1, 2, false));
            default -> List.of(at("v_beam", M, 0, 2), at("v_bed", M, 0, 3), at("v_beam", M, 0, 4), at("v_bench", M, 1, 4));
        };
    }

    /** The cells over its beds, in the order they fill. */
    private static List<int[]> tops(VehiclePart c) {
        return switch (c) {
            case WAGON -> List.of(new int[]{M, 1, 1}, new int[]{M, 1, 2}, new int[]{M, 1, 3});
            case SKIFF -> List.of(new int[]{M, 1, 2});
            case BARGE -> List.of(new int[]{M, 2, 2}, new int[]{L, 2, 2}, new int[]{R, 2, 2});
            default -> List.of(new int[]{M, 1, 3});
        };
    }

    /** A part in the first of these cells that takes it. */
    private static void put(List<Placed> out, String id, int[][] cells) {
        ShipLayout l = new ShipLayout("", out, List.of(), ShipLayout.STOCK, ShipLayout.STOCK);
        for (int[] c : cells) {
            Placed p = at(id, c[0], c[1], c[2]);
            if (Snap.fits(l, p) && Snap.joins(l, p)) {
                out.add(p);
                return;
            }
        }
        throw new IllegalStateException("No place for " + id);
    }

    /** With a trim as near its old anchor as it goes without being in the way of anything, or without it where it has no place at all. */
    private static ShipLayout trimmed(ShipLayout l, VehicleLooks.Placed t) {
        String id = "v_" + t.trim().id;
        double[] near = switch (t.anchor()) {
            case FRONT -> new double[]{M, 0.5, 6};
            case BACK -> new double[]{M, 0.5, 0};
            case LEFT -> new double[]{L, 1, 2.5};
            case RIGHT -> new double[]{R, 1, 2.5};
            case TOP -> new double[]{M, 3, 2.5};
        };
        int turn = switch (t.anchor()) {
            case BACK -> 2;
            case RIGHT -> 1;
            case LEFT -> 3;
            default -> 0;
        };
        Placed best = null;
        double least = Double.MAX_VALUE;
        for (Placed p : Snap.points(l, id, turn, false)) {
            double far = Math.hypot(Math.hypot(p.x() - near[0], p.y() - near[1]), p.z() - near[2]) + (p.turn() == turn ? 0 : 3);
            if (far >= least || !FlightCheck.blocked(l.place(p)).isEmpty()) continue;
            best = p;
            least = far;
        }
        return best == null ? l : l.place(best);
    }
}
