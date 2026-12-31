package dev.primordia.core.civ.rival;

import com.google.gson.JsonObject;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.vehicle.PreachRules;

import java.util.Collections;

/**
 * What a rival nation's move does to a bar of a place a town holds: the {@code moves} of the {@code bars} section of
 * {@code data/primordia/civ_tuning.json}. All of it is ours, from the balance of rivals.
 *
 * @param raidFrom      a raid gets through from this many times the place's Defenders, and a nation is half open to Force from there
 * @param raid          points of Force a raid that got through is worth; a storm fills the bar
 * @param forceFalls    points a rival's Force falls each dawn
 * @param delivery      points of Trade for each delivery, before what the nation and the town think of each other
 * @param visitMinutes  how long preachers stay
 * @param visitShare    the part of its strength a rival's vehicle preaches with
 * @param after         where a bar goes once its nation was refused, or had filled it at a town that can't be taken
 * @param refusedLoyalty  what refusing to sell changes in the city's loyalty, and {@code refusedStanding} in what the buyer thinks of the town
 * @param sellsItself   under this loyalty a city sells itself
 */
public record MoveTuning(double raidFrom, int raid, int forceFalls, double delivery, double visitMinutes, double visitShare, int after,
                         int refusedLoyalty, int refusedStanding, int sellsItself) {
    public static final MoveTuning USUAL = new MoveTuning(1, 30, 40, 6, 20, 0.5, 50, -20, -10, 25);

    public MoveTuning {
        if (!(raidFrom > 0) || raid < 0 || raid > 100 || forceFalls < 0 || !(delivery >= 0) || !(visitMinutes >= 0) || !(visitShare >= 0) || visitShare > 1 || after < 0 || after >= 100
                || refusedLoyalty > 0 || refusedStanding > 0) throw new IllegalArgumentException("a number of the rivals' moves is out of range");
    }

    public static MoveTuning now() { return CivTuning.now().bars().moves(); }

    /** Reads it from a file, what it leaves out from {@code u}. */
    public static MoveTuning read(JsonObject o, MoveTuning u) {
        return new MoveTuning(of(o, "raid_from", u.raidFrom), (int) of(o, "raid_force", u.raid), (int) of(o, "force_falls", u.forceFalls), of(o, "delivery", u.delivery),
                of(o, "visit_minutes", u.visitMinutes), of(o, "visit_share", u.visitShare), (int) of(o, "after", u.after), (int) of(o, "refused_loyalty", u.refusedLoyalty),
                (int) of(o, "refused_standing", u.refusedStanding), (int) of(o, "sells_itself_under", u.sellsItself));
    }

    private static double of(JsonObject o, String key, double usual) { return o.has(key) ? o.get(key).getAsDouble() : usual; }

    /** How open a place a town holds is to a nation that can send so much: Force is shut to one that thinks no ill of the town. */
    public WayIn force(double sent, int defenders, int standing) {
        if (sent <= 0 || standing >= 0 || sent < raidFrom * defenders) return WayIn.SHUT;
        return stormed(sent, defenders) ? WayIn.OPEN : WayIn.HALF;
    }

    /** Whether raiders this strong get through. */
    public boolean raided(double sent, int defenders) { return sent > 0 && sent >= raidFrom * defenders; }

    /** Whether they take the place: what a town needs to storm a city by itself. */
    public static boolean stormed(double sent, int defenders) { return WayIn.force(sent, defenders) == WayIn.OPEN; }

    /** Hundredths of a point so many deliveries are worth: more the better the two get on, and none under 0. */
    public int trade(int deliveries, int standing) {
        CivTuning.Trade t = CivTuning.now().bars().trade();
        return standing < t.from() ? 0 : (int) Math.round(CityRace.POINT * delivery * Math.max(0, deliveries) * (1 + t.liked() * Math.max(0, standing)));
    }

    /** Hundredths of a point a visit of so many stage vehicles wins over, before any drift back: none where Influence is shut. */
    public int visit(int vehicles, double mood, int citizens) {
        if (vehicles <= 0 || PreachRules.crowd(mood) == PreachRules.Crowd.PROUD) return 0;
        double each = PreachRules.strength(Collections.nCopies(vehicles, 1), false) * visitShare * PreachRules.ease(mood);
        return PreachRules.exact((int) Math.round(100 * each * visitMinutes), citizens);
    }

    /** Hundredths of a point that drift back in a day, as those a town's preachers won do. */
    public int drift(double mood, int citizens) {
        return PreachRules.exact((int) Math.round(100 * PreachRules.turnedBack(mood) * visitMinutes), citizens);
    }
}
