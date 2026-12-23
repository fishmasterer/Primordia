package dev.primordia.core.voyage.ship;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dart, the Hauler and the Ark as modules, and how a design from before modules becomes one of them. Saved ships are
 * converted with these, so moving a module here changes what an old save turns into: keep them as they are.
 */
final class Starters {
    private Starters() {}

    /** Where the parts a design could choose go: its drive, tank and bay, its two fittings and its Ward shield. */
    private record Plan(List<Placed> fixed, int[] drive, int[] tank, int[] bay, int[] fittingA, int[] fittingB, int[] ward) {}

    private static Placed m(String id, int x, int y, int z) {
        return new Placed(id, x, y, z);
    }

    /** A pair of wings on either side of column {@code left + 1} to {@code right - 1}. */
    private static List<Placed> wings(int left, int right, int y, int z) {
        return List.of(new Placed("wing", left, y, z, 0, true), m("wing", right, y, z));
    }

    private static final Plan DART = plan(List.of(
            m("ember_engine", 1, 1, 1), m("ember_engine", 3, 1, 1), m("reactor", 2, 1, 2), m("hardpoint", 1, 1, 3), m("bay_door", 3, 1, 3),
            m("cockpit", 2, 1, 4), m("fin", 2, 2, 1), m("tool_mount", 2, 0, 2), m("landing_gear", 2, 0, 1), m("landing_gear", 2, 0, 3)),
            wings(1, 3, 1, 2), at(2, 1, 1), at(2, 2, 2), at(2, 1, 3), at(2, 2, 3), at(2, 0, 4), at(3, 2, 3));

    private static final Plan HAULER = plan(List.of(
            m("ember_engine", 1, 1, 0), m("ember_engine", 3, 1, 0), m("ember_engine", 2, 2, 0), m("light_tank", 1, 1, 1), m("reactor", 2, 1, 1),
            m("hold", 1, 1, 2), m("bay_door", 3, 1, 2), m("hold", 2, 2, 2), m("hardpoint", 1, 1, 3), m("hardpoint", 3, 1, 3), m("cab", 2, 1, 3),
            m("plate", 1, 2, 1), m("plate", 3, 2, 1), m("plate", 1, 2, 2), m("plate", 3, 2, 2), m("fin", 2, 2, 1),
            m("tool_mount", 2, 0, 1), m("tool_mount", 2, 0, 2), m("landing_gear", 1, 0, 1), m("landing_gear", 3, 0, 1), m("landing_gear", 2, 0, 3)),
            wings(0, 4, 1, 1), at(2, 1, 0), at(3, 1, 1), at(2, 1, 2), at(1, 0, 2), at(3, 0, 2), at(2, 2, 3));

    private static final Plan ARK = plan(List.of(
            m("ember_engine", 1, 1, 0), m("ember_engine", 3, 1, 0), m("ember_engine", 1, 2, 0), m("ember_engine", 3, 2, 0),
            m("light_tank", 3, 1, 1), m("reactor", 2, 1, 1), m("fin", 1, 2, 1), m("fin", 3, 2, 1), m("hold", 1, 1, 2), m("bay_door", 3, 1, 2),
            m("cabin", 2, 2, 2), m("cabin", 2, 1, 3), m("hardpoint", 1, 1, 3), m("hardpoint", 3, 1, 3), m("hardpoint", 2, 2, 3), m("bridge", 2, 1, 4),
            m("tool_mount", 2, 0, 1), m("tool_mount", 2, 0, 2), m("tool_mount", 2, 0, 3),
            m("landing_gear", 1, 0, 1), m("landing_gear", 3, 0, 1), m("landing_gear", 2, 0, 4)),
            wings(0, 4, 1, 1), at(2, 1, 0), at(1, 1, 1), at(2, 1, 2), at(1, 2, 2), at(3, 2, 2), at(2, 2, 1));

    private static int[] at(int x, int y, int z) {
        return new int[]{x, y, z};
    }

    private static Plan plan(List<Placed> fixed, List<Placed> wings, int[] drive, int[] tank, int[] bay, int[] a, int[] b, int[] ward) {
        List<Placed> all = new ArrayList<>(fixed);
        all.addAll(wings);
        return new Plan(List.copyOf(all), drive, tank, bay, a, b, ward);
    }

    /** The ship as it is built now: with the docking collar that every new ship needs, right of the Dart's cockpit or left of the others' hold. */
    static ShipLayout of(Hull h) {
        return from(ShipDesign.starter(h)).place(h == Hull.DART ? m("docking_collar", 3, 1, 4) : new Placed("docking_collar", 0, 1, 2, 0, true));
    }

    /** The ship a design from before modules becomes. It has no docking collar, as it had none: it flies on, and its next refit asks for one. */
    static ShipLayout from(ShipDesign d) {
        Plan p = switch (d.hull()) {
            case DART -> DART;
            case HAULER -> HAULER;
            case ARK -> ARK;
        };
        List<Placed> out = new ArrayList<>(p.fixed);
        put(out, d.drive().id, p.drive);
        put(out, d.tank().id, p.tank);
        put(out, d.bay().id, p.bay);
        if (!d.tools().isEmpty()) put(out, d.tools().get(0).id, p.fittingA);
        if (d.tools().size() > 1) put(out, d.tools().get(1).id, p.fittingB);
        if (d.belt().contains(ShipPart.WARD_SHIELD)) put(out, ShipPart.WARD_SHIELD.id, p.ward);
        return new ShipLayout(d.name(), out, d.belt(), d.hullPaint(), d.trimPaint());
    }

    private static void put(List<Placed> out, String id, int[] cell) {
        out.add(m(id, cell[0], cell[1], cell[2]));
    }
}
