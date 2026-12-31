package dev.primordia.core.civ.war;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of war vehicles in a siege: the {@code siege_machines} section of {@code civ_tuning.json}. Machines break what is built,
 * people take what is held, and each is weak without the other. All of them are ours, and all are starting points.
 *
 * @param first          the share the first machine at work adds to the soldiers it goes with, then the second, third and fourth
 * @param aside          blocks ahead of a moving vehicle that people clear
 * @param pinnedSeconds  how long somebody a machine aims at stays in cover
 * @param escort         so many of its own on foot by a vehicle keep boarders off it, within {@code escortRange} blocks
 * @param boarders       the most who climb on one vehicle
 * @param boardFrom      how far off, in blocks, somebody sets out for one
 * @param crewSeconds    how long {@code boarders} of them need for each of its crew
 * @param wreckSeconds   how long they work at it then until it is knocked out
 * @param cabin          a closed cabin makes them need so many times as long for its crew, and plates {@code plates} times
 * @param unloadAt       how far before a way in a crew stops to let its squad out, and {@code squad} the most it lets ride beside the driver
 * @param heldInside     so many of its own on foot inside, {@code heldGate} of them in the gateway, and fewer than {@code heldGuards} guards about it: that way in is held, and crews roll in
 * @param hallDoors      health of the doors of a Hall
 * @param forceAtWalls   where Force stands once the last defender is beaten; the doors are the rest
 * @param thrown         the share of its health that each of a squad loses as its vehicle is knocked out
 * @param home           Defenders that a crewed war vehicle at home counts for, {@code homeMost} of them at most
 * @param plotMends      seconds one that was pulled back needs in the camp until it is whole
 */
public record MachineTuning(double first, double second, double third, double fourth, double aside, int pinnedSeconds, int escort, double escortRange,
                            int boarders, double boardFrom, int crewSeconds, int wreckSeconds, double cabin, double plates,
                            double unloadAt, int squad, int heldInside, int heldGate, int heldGuards, double hallDoors, int forceAtWalls, double thrown, double home, int homeMost, int plotMends) {
    public static final MachineTuning USUAL = new MachineTuning(0.20, 0.15, 0.10, 0.05, 3, 8, 4, 6, 3, 16, 6, 10, 2, 1.25, 4, 5, 8, 4, 4, 400, 60, 0.25, 4, 3, 60);
    private static volatile MachineTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static MachineTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        MachineTuning u = USUAL;
        MachineTuning t = new MachineTuning(of(left, "first", u.first, 0, 2), of(left, "second", u.second, 0, 2), of(left, "third", u.third, 0, 2), of(left, "fourth", u.fourth, 0, 2),
                of(left, "aside", u.aside, 0, 16), (int) of(left, "pinned_seconds", u.pinnedSeconds, 1, 120), (int) of(left, "escort", u.escort, 1, 40), of(left, "escort_range", u.escortRange, 1, 32),
                (int) of(left, "boarders", u.boarders, 1, 8), of(left, "board_from", u.boardFrom, 2, 48), (int) of(left, "crew_seconds", u.crewSeconds, 1, 600), (int) of(left, "wreck_seconds", u.wreckSeconds, 1, 600),
                of(left, "cabin", u.cabin, 1, 10), of(left, "plates", u.plates, 1, 10), of(left, "unload_at", u.unloadAt, 1, 32), (int) of(left, "squad", u.squad, 1, 16),
                (int) of(left, "held_inside", u.heldInside, 1, 75), (int) of(left, "held_gate", u.heldGate, 0, 75), (int) of(left, "held_guards", u.heldGuards, 1, 100),
                of(left, "hall_doors", u.hallDoors, 1, 1e6), (int) of(left, "force_at_walls", u.forceAtWalls, 0, 100), of(left, "thrown", u.thrown, 0, 1),
                of(left, "home", u.home, 0, 100), (int) of(left, "home_most", u.homeMost, 0, 100), (int) of(left, "plot_mends", u.plotMends, 1, 3600));
        for (String id : left.keySet()) problems.add("unknown siege_machines number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static MachineTuning now() {
        return now;
    }

    public static void use(MachineTuning t) {
        now = t;
    }
}
