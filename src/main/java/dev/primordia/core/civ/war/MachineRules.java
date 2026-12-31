package dev.primordia.core.civ.war;

import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleRules;

/**
 * War vehicles in a siege (docs/sieges.md, "Machines and people"): they break what is built and people take what is held. Machines multiply
 * soldiers and never stand in for them; people on foot step aside from a vehicle, take cover from one that aims at them, and climb on one that
 * nobody walks beside. The numbers are {@link MachineTuning}. Pure; times are in ticks.
 */
public final class MachineRules {
    private MachineRules() {}

    /** So many machines take part in one assault, an ally's among them: the camp's plots. */
    public static final int MOST = AssaultRules.PLOTS;

    // ---- what they are worth ---------------------------------------------------------------------------------------

    /** How many of a town's machines have something to break at a place behind such a wall. */
    public static int working(int machines, RivalCityLayout.Wall wall) {
        int most = switch (wall) { // a palisade has a gate and two engines on it, stone has a full gatehouse
            case NONE -> 0;
            case PALISADE -> 2;
            case STONE -> MOST;
        };
        return Math.max(0, Math.min(machines, most));
    }

    /** What soldiers with so many working machines count for: with nobody on foot, nothing. */
    public static double strength(double soldiers, int working) {
        MachineTuning t = MachineTuning.now();
        double[] adds = {t.first(), t.second(), t.third(), t.fourth()};
        double times = 1;
        for (int i = 0; i < Math.min(working, adds.length); i++) times += adds[i];
        return Math.max(0, soldiers) * times;
    }

    /** What the crewed war vehicles that stand at home add to a town's Defenders. */
    public static double atHome(int crewed) {
        MachineTuning t = MachineTuning.now();
        return Math.max(0, Math.min(crewed, t.homeMost())) * t.home();
    }

    /** The fewest soldiers who, with so many working machines, count for {@code times} the Defenders. */
    public static int bring(int defenders, int working, double times) {
        return (int) Math.ceil(Math.max(0, defenders) * times / strength(1, working) - 1e-9);
    }

    // ---- the camp's own ram ----------------------------------------------------------------------------------------

    /** Whether a ram that the camp builds is knocked out at a gate before the gate falls: at stone with no plates, nothing that pins the gatehouse and no breach. */
    public static boolean fallsShort(boolean stone, boolean plated, int pinning, boolean breach) {
        return stone && !plated && pinning == 0 && !breach;
    }

    // ---- on foot ---------------------------------------------------------------------------------------------------

    /**
     * Where somebody goes who stands in a moving vehicle's way, as a step in x and z, or null if they are out of it.
     *
     * @param dx   from the middle of the vehicle to them, as {@code dz}
     * @param yaw  which way it goes, in degrees
     * @param half half its width and theirs
     */
    public static double[] aside(double dx, double dz, double yaw, double half) {
        double r = Math.toRadians(yaw), fx = -Math.sin(r), fz = Math.cos(r);
        double ahead = dx * fx + dz * fz, side = dx * -fz + dz * fx;
        if (ahead < 0 || ahead > half + MachineTuning.now().aside() || Math.abs(side) >= half) return null;
        double by = (half + 0.5 - Math.abs(side)) * (side < 0 ? -1 : 1);
        return new double[]{by * -fz, by * fx};
    }

    /** Whether so many of its own on foot beside a vehicle keep boarders off it. */
    public static boolean escorted(int beside) {
        return beside >= MachineTuning.now().escort();
    }

    /** How many more climb on, with so many on it and so many of its own beside it. */
    public static int climbOn(int beside, int on) {
        return escorted(beside) ? 0 : Math.max(0, MachineTuning.now().boarders() - on);
    }

    /** The share of a crew member's whole health that a second of so many boarders takes. */
    public static double onCrew(int boarders, boolean cabin, boolean plated) {
        MachineTuning t = MachineTuning.now();
        return Math.min(boarders, t.boarders()) / (double) t.boarders() / t.crewSeconds() / (cabin ? t.cabin() : 1) / (plated ? t.plates() : 1);
    }

    /** Seconds from the first boarder on it until a vehicle is knocked out, with all of them on it. */
    public static double boarding(int crew, boolean cabin, boolean plated) {
        return crew / (onCrew(MachineTuning.now().boarders(), cabin, plated)) + MachineTuning.now().wreckSeconds();
    }

    public static boolean plated(VehicleDesign d) {
        return d.parts().stream().anyMatch(dev.primordia.core.civ.vehicle.VehiclePart::plating);
    }

    /** Whether it is built for war at all: only such a one is worth climbing on for a city, or counts for anything. */
    public static boolean machine(VehicleDesign d) {
        return VehicleRules.warVehicle(d);
    }

    /** Whether those on foot hold a way in, so that crews drive through it: so many of them inside and in the gateway, and few guards about. With no guard left anywhere, whoever is inside does. */
    public static boolean held(int inside, int atGate, int guards, int standing) {
        MachineTuning t = MachineTuning.now();
        return standing == 0 ? inside > 0 : inside >= t.heldInside() && atGate >= t.heldGate() && guards < t.heldGuards();
    }

    // ---- the Hall --------------------------------------------------------------------------------------------------

    /** How much of the doors is gone after a blow, 0 to 1. */
    public static double struckDoors(double lost, double blow) {
        return Math.min(1, lost + Math.max(0, blow) / MachineTuning.now().hallDoors());
    }

    /** What is left of them. */
    public static int doorsLeft(double lost) {
        return (int) Math.ceil(MachineTuning.now().hallDoors() * (1 - lost) - 1e-9);
    }

    /** The most who strike at the doors with their own blows at once: as many as stand abreast before them. */
    public static final int ABREAST = 8;

    /** Where Force stands in a storm: the beaten defenders are the first part of it and the Hall's doors the rest. */
    public static int force(double beaten, double doors) {
        int walls = MachineTuning.now().forceAtWalls();
        return beaten < 1 ? (int) (walls * Math.max(0, beaten)) : walls + (int) ((100 - walls) * Math.max(0, Math.min(1, doors)));
    }
}
