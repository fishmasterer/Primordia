package dev.primordia.core.civ.war;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of a siege on a rival city no other town holds: the {@code sieges} section of {@code civ_tuning.json}. Spore has no camp,
 * gate or ladder, so all of them are ours, and all are starting points. Raids and wars between towns don't read them.
 *
 * @param gatePalisade     health of a gate in a palisade
 * @param gateStone        health of a gate in a stone wall, a Builder city's inner gates included
 * @param ramBlow          what one blow of a ram takes from a gate
 * @param ramEvery         seconds between its blows
 * @param catapultBlow     what a catapult's stone takes from a gate it lands on
 * @param blowShare        the share of a besieger's own blow that a gate takes
 * @param towerSeconds     seconds forty troops take over a siege tower, and {@code catapultSeconds} over a catapult
 * @param campRange        blocks from the War Banner within which a member keeps the camp at work
 * @param hitLoses         the share of an engine's whole build time that a hit on it costs
 * @param onFootSeconds    seconds the camp has to stand before the town may attack with no engine at all
 * @param pushSeconds      how long a guard at the top of a climb needs to throw down whoever is on it
 * @param pushReach        how near its top the guard must be, in blocks
 * @param captainHealth    a captain's health, times a guard's
 * @param largeBody        a large body's blows on a captain, times this
 * @param wallPalisade     what a palisade takes from the camp's catapults before it breaks open
 * @param wallStone        the same of a stone wall
 * @param bombardSeconds   seconds between two stones of each catapult in the camp
 * @param sally            how many times as strong as the besiegers in the camp a garrison has to be to come out; less will do while friends fight them
 * @param climbSpeed       blocks a second a body climbs a wall, {@code climbLevel} more for each level above the first, and {@code climbHeavy} times that if it is heavy
 * @param climbsMost       the most places at the wall where a side's troops climb, one and another for each {@code climbsPer} of them who can
 * @param ramBodyBlow      what a charge takes from a gate at the first level, {@code ramBoth} times that from a heavy body with horns or the like
 * @param ramCharge        seconds from one charge of a body to its next
 * @param ramAbreast       how many charge a gate at once, and {@code footAbreast} how many strike at it in all
 * @param ramLeast         so many who ram, and troops leave a shut gate to them first
 * @param ramFlinch        seconds after a blow in which a body doesn't get its charge home
 * @param bodiesSeconds    seconds the camp has to stand before those who climb or ram may attack with no engine
 * @param digSeconds       seconds diggers take to get down into the earth before a wall
 * @param netSeconds       seconds a guard takes to have another net ready, or to fly up again, and {@code netReach} how far one throws it, in blocks
 */
public record SiegeTuning(double gatePalisade, double gateStone, double ramBlow, int ramEvery, double catapultBlow, double blowShare,
                          int towerSeconds, int catapultSeconds,
                          int campRange, double hitLoses, int onFootSeconds, int pushSeconds, int pushReach,
                          double captainHealth, double largeBody,
                          double wallPalisade, double wallStone, int bombardSeconds, double sally,
                          double climbSpeed, double climbLevel, double climbHeavy, int climbsMost, int climbsPer,
                          double ramBodyBlow, double ramBoth, int ramCharge, int ramAbreast, int footAbreast, int ramLeast, int ramFlinch, int bodiesSeconds,
                          int digSeconds, int netSeconds, int netReach) {
    /** Numbers of what a camp no longer makes: a file that still has them is no mistake. */
    private static final List<String> OLD = List.of("ladders_cost", "ladders_made", "ladders_seconds", "ram_seconds");
    public static final SiegeTuning USUAL = new SiegeTuning(200, 400, 20, 2, 40, 0.25, 240, 240, 32, 0.25, 120, 6, 3, 1.5, 1.5, 400, 800, 60, 2,
            2, 0.5, 0.6, 4, 8, 16, 1.5, 4, 4, 4, 2, 2, 60, 12, 6, 10);
    private static volatile SiegeTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static SiegeTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        SiegeTuning u = USUAL;
        SiegeTuning t = new SiegeTuning(of(left, "gate_palisade", u.gatePalisade, 1, 1e6), of(left, "gate_stone", u.gateStone, 1, 1e6),
                of(left, "ram_blow", u.ramBlow, 0, 1e6), (int) of(left, "ram_every", u.ramEvery, 1, 60), of(left, "catapult_blow", u.catapultBlow, 0, 1e6),
                of(left, "blow_share", u.blowShare, 0, 10),
                (int) of(left, "tower_seconds", u.towerSeconds, 1, 3600), (int) of(left, "catapult_seconds", u.catapultSeconds, 1, 3600),
                (int) of(left, "camp_range", u.campRange, 8, 128), of(left, "hit_loses", u.hitLoses, 0, 1), (int) of(left, "on_foot_seconds", u.onFootSeconds, 0, 3600),
                (int) of(left, "push_seconds", u.pushSeconds, 1, 600), (int) of(left, "push_reach", u.pushReach, 1, 16),
                of(left, "captain_health", u.captainHealth, 0.1, 10), of(left, "large_body", u.largeBody, 1, 10),
                of(left, "wall_palisade", u.wallPalisade, 1, 1e6), of(left, "wall_stone", u.wallStone, 1, 1e6), (int) of(left, "bombard_seconds", u.bombardSeconds, 1, 3600),
                of(left, "sally", u.sally, 1, 10),
                of(left, "climb_speed", u.climbSpeed, 0.5, 6), of(left, "climb_speed_level", u.climbLevel, 0, 2), of(left, "heavy_climb", u.climbHeavy, 0.1, 1),
                (int) of(left, "climb_lines_most", u.climbsMost, 1, 8), (int) of(left, "climb_per_line", u.climbsPer, 1, 64),
                of(left, "ram_body_blow", u.ramBodyBlow, 0, 1e6), of(left, "ram_both", u.ramBoth, 1, 10), (int) of(left, "ram_charge_seconds", u.ramCharge, 1, 60),
                (int) of(left, "ram_abreast", u.ramAbreast, 1, 16), (int) of(left, "foot_abreast", u.footAbreast, 0, 32), (int) of(left, "ram_least", u.ramLeast, 1, 16),
                (int) of(left, "ram_flinch_seconds", u.ramFlinch, 0, 60), (int) of(left, "bodies_seconds", u.bodiesSeconds, 0, 3600),
                (int) of(left, "dig_seconds", u.digSeconds, 0, 600), (int) of(left, "net_seconds", u.netSeconds, 1, 600), (int) of(left, "net_reach", u.netReach, 1, 32));
        OLD.forEach(left::remove);
        for (String id : left.keySet()) problems.add("unknown sieges number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static SiegeTuning now() {
        return now;
    }

    public static void use(SiegeTuning t) {
        now = t;
    }
}
