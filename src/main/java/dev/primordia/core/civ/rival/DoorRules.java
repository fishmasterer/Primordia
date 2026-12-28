package dev.primordia.core.civ.rival;

import dev.primordia.core.dwell.Dwelling;

/**
 * The doors between the land and the cities below (docs/doors.md): a Sea Gate over the sea's, a Cave Gate over the caves'. Goods are traded there
 * without going down, for a toll, and a busy door grows.
 */
public final class DoorRules {
    private DoorRules() {}

    /** The holder's share of what a crate traded at a door is worth. */
    public static final double TOLL = 0.1;
    /** Land cities a low city trades with each day by itself: the nearest. */
    public static final int PARTNERS = 2;
    /** How near its keeper one has to be, over the ground and below it, to be trading at the door. */
    public static final int REACH = 24, UNDER = 6;

    /** What a door has grown to, by the crates that went through it. */
    public enum Stage {
        STALL(0), REST_STOP(20), DOOR_TOWN(60);

        public final int crates;

        Stage(int crates) {
            this.crates = crates;
        }

        /** Crates a day it adds to every route to its city. */
        public int more() {
            return ordinal();
        }

        public Stage next() {
            return values()[Math.min(values().length - 1, ordinal() + 1)];
        }
    }

    public static Stage stage(int crates) {
        Stage out = Stage.STALL;
        for (Stage s : Stage.values()) if (crates >= s.crates) out = s;
        return out;
    }

    /** What players call it. */
    public static String name(Dwelling home) {
        return home == Dwelling.WATER ? "Sea Gate" : "Cave Gate";
    }

    /** The toll in what changed hands at a door, where the keeper's cut and the toll together were {@code cut}: added to what was {@code paid} and taken off what was {@code got}. */
    public static int toll(double got, double paid, double cut) {
        return (int) Math.round(TOLL * (got + paid / (1 + cut)));
    }

    /** The toll on a load that a city sent by itself. */
    public static int toll(double worth) {
        return (int) Math.round(TOLL * worth);
    }
}
