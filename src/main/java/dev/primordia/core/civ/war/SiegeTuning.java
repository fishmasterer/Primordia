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
 * @param laddersCost      materials an order of ladders costs
 * @param laddersMade      ladders in one order
 * @param laddersSeconds   seconds nine troops take over them; the next three are the engines'
 * @param campRange        blocks from the War Banner within which a member keeps the camp at work
 * @param hitLoses         the share of an engine's whole build time that a hit on it costs
 * @param onFootSeconds    seconds the camp has to stand before the town may attack with no engine at all
 * @param assaultMinutes   how long an assault lasts
 * @param pushSeconds      how long a guard needs to push a ladder off
 * @param pushReach        how near its top the guard must be, in blocks
 * @param captainHealth    a captain's health, times a guard's
 * @param largeBody        a large body's blows on a captain, times this
 * @param awaySeconds      seconds the square may be empty of besiegers before the wave's beaten guards get up
 * @param awayBack         the share of them that does
 * @param wallPalisade     what a palisade takes from the camp's catapults before it breaks open
 * @param wallStone        the same of a stone wall
 * @param bombardSeconds   seconds between two stones of each catapult in the camp
 * @param dead             the share of a city's own troops who fell in a siege that is dead; the others are hurt
 * @param sally            how many times as strong as the besiegers in the camp a garrison has to be to come out; less will do while friends fight them
 */
public record SiegeTuning(double gatePalisade, double gateStone, double ramBlow, int ramEvery, double catapultBlow, double blowShare,
                          int laddersCost, int laddersMade, int laddersSeconds, int ramSeconds, int towerSeconds, int catapultSeconds,
                          int campRange, double hitLoses, int onFootSeconds, int assaultMinutes, int pushSeconds, int pushReach,
                          double captainHealth, double largeBody, int awaySeconds, double awayBack,
                          double wallPalisade, double wallStone, int bombardSeconds, double dead, double sally) {
    public static final SiegeTuning USUAL = new SiegeTuning(200, 400, 20, 2, 40, 0.25, 10, 2, 60, 180, 240, 240, 32, 0.25, 120, 15, 8, 3, 1.5, 1.5, 30, 0.5, 400, 800, 60, 0.25, 2);
    private static volatile SiegeTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static SiegeTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        SiegeTuning u = USUAL;
        SiegeTuning t = new SiegeTuning(of(left, "gate_palisade", u.gatePalisade, 1, 1e6), of(left, "gate_stone", u.gateStone, 1, 1e6),
                of(left, "ram_blow", u.ramBlow, 0, 1e6), (int) of(left, "ram_every", u.ramEvery, 1, 60), of(left, "catapult_blow", u.catapultBlow, 0, 1e6),
                of(left, "blow_share", u.blowShare, 0, 10), (int) of(left, "ladders_cost", u.laddersCost, 0, 1e6), (int) of(left, "ladders_made", u.laddersMade, 1, 16),
                (int) of(left, "ladders_seconds", u.laddersSeconds, 1, 3600), (int) of(left, "ram_seconds", u.ramSeconds, 1, 3600),
                (int) of(left, "tower_seconds", u.towerSeconds, 1, 3600), (int) of(left, "catapult_seconds", u.catapultSeconds, 1, 3600),
                (int) of(left, "camp_range", u.campRange, 8, 128), of(left, "hit_loses", u.hitLoses, 0, 1), (int) of(left, "on_foot_seconds", u.onFootSeconds, 0, 3600),
                (int) of(left, "assault_minutes", u.assaultMinutes, 1, 120), (int) of(left, "push_seconds", u.pushSeconds, 1, 600), (int) of(left, "push_reach", u.pushReach, 1, 16),
                of(left, "captain_health", u.captainHealth, 0.1, 10), of(left, "large_body", u.largeBody, 1, 10), (int) of(left, "away_seconds", u.awaySeconds, 1, 3600),
                of(left, "away_back", u.awayBack, 0, 1),
                of(left, "wall_palisade", u.wallPalisade, 1, 1e6), of(left, "wall_stone", u.wallStone, 1, 1e6), (int) of(left, "bombard_seconds", u.bombardSeconds, 1, 3600),
                of(left, "dead", u.dead, 0, 1), of(left, "sally", u.sally, 1, 10));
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
