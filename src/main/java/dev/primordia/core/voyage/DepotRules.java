package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;

/**
 * A colony's Depot: it fills a ship's tank and mends its hull from orbit, without a landing, once a dawn for each ship, and burns
 * spice from the colony's store to do it. It takes a building's place, needs a Sheltered world, and a colony has one.
 * Any colony still refuels a ship that lands. Pure.
 */
public final class DepotRules {
    private DepotRules() {}

    /** Spice it takes from the colony's store each dawn. */
    public static final int SPICE = 2;
    /** The level its planet needs. */
    public static final TerraRules.Stage LEAST = TerraRules.Stage.SHELTERED;
    /** How far over the planet's ball a ship may hang to be served, and how near an enemy keeps it from serving, in blocks. */
    public static final double REACH = 96, ENEMIES = 160;
    /** Seconds a ship holds still before it is served, and how far it may drift in one of them. */
    public static final int STILL_SECONDS = 3;
    public static final double STILL = 1;

    /** How a colony's Depot stands, the first that is so. */
    public enum State {
        /** None, or not finished. */
        NONE,
        /** Its planet has slipped under {@link #LEAST}, or the colony sleeps. */
        IDLE,
        /** The town switched it off. */
        OFF,
        /** A lost raid closed it until the next dawn. */
        SHUT,
        /** The store couldn't pay at the last dawn. */
        EMPTY,
        OPEN
    }

    /**
     * @param off   whether the town switched it off
     * @param empty whether the store couldn't pay at the last dawn
     * @param shut  the last day it is closed, or a day gone by
     */
    public static State state(Outpost o, TerraRules.Stage stage, boolean awake, boolean off, boolean empty, long shut, long today) {
        if (!o.has(TownBuilding.DEPOT)) return State.NONE;
        if (!awake || stage.compareTo(LEAST) < 0) return State.IDLE;
        if (off) return State.OFF;
        if (shut >= today) return State.SHUT;
        return empty ? State.EMPTY : State.OPEN;
    }

    /** Whether it burns spice at a dawn: only while it could serve. */
    public static boolean burns(State s) {
        return s == State.OPEN || s == State.EMPTY || s == State.SHUT;
    }

    /** Whether a colony may plan one: on good enough land, and none there or planned. */
    public static boolean may(Outpost o, TerraRules.Stage stage) {
        return stage.compareTo(LEAST) >= 0 && o.buildings().stream().noneMatch(b -> b.kind() == TownBuilding.DEPOT);
    }

    /** What it does about a ship over its planet, the first that is so. */
    public enum Service { NOTHING_TO_DO, SERVED_TODAY, ENEMIES, HOLD_STILL, SERVE }

    /**
     * @param needs  whether the tank or the hull lacks anything
     * @param served whether this ship was served since the last dawn
     * @param still  seconds it has held still
     */
    public static Service service(boolean needs, boolean served, boolean enemies, int still) {
        if (!needs) return Service.NOTHING_TO_DO;
        if (served) return Service.SERVED_TODAY;
        if (enemies) return Service.ENEMIES;
        return still < STILL_SECONDS ? Service.HOLD_STILL : Service.SERVE;
    }
}
