package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;

import java.util.List;

/** How a vehicle goes up on its pad: its frame, what moves it, what it is for, and last its looks and its paint. */
public final class VehicleStages {
    private VehicleStages() {}

    /** The stages, counted from 1. */
    public static final int FRAME = 1, MOTION = 2, JOB = 3, LOOKS = 4;

    /** The stage a list's parts go on in. */
    public static int of(VehiclePartSpec.Group g) {
        return switch (g) {
            case BODY, SEATS, ARMOUR -> FRAME;
            case WHEELS, BOAT, AIR, ENGINES -> MOTION;
            case FIGHT, TRADE, SWAY, HARVEST -> JOB;
            case LIGHTS, LOOKS -> LOOKS;
        };
    }

    private static int of(Placed p) {
        return VehicleParts.spec(p).map(s -> of(s.group())).orElse(FRAME);
    }

    /** The stage a build is at with this much of its time left. */
    public static int at(long left, long whole) {
        return whole <= 0 ? LOOKS : (int) Math.clamp(1 + 4 * (whole - left) / whole, FRAME, LOOKS);
    }

    /** As much of a vehicle as stands at a stage, unpainted until the last. */
    public static ShipLayout shown(ShipLayout whole, int stage) {
        ShipLayout out = whole;
        for (Placed p : whole.modules()) if (of(p) > stage) out = out.remove(p);
        return stage >= LOOKS ? out : out.withoutCoats().withPaint(ShipLayout.STOCK, ShipLayout.STOCK, ShipLayout.STOCK);
    }

    /** The parts that go on at a stage, for the arm to swing between. */
    public static List<Placed> parts(ShipLayout whole, int stage) {
        return whole.modules().stream().filter(p -> of(p) == stage).toList();
    }
}
