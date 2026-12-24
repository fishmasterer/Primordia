package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;

import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Winning a city's people over with vehicles that preach, as Spore's cultural vehicles do. It is counted by citizen: the
 * town's Influence bar there is the share of them it has swayed. Vehicles are stronger together than one by one, the
 * city's mood and ways say how hard its people are to sway, and those who were preached to drift back in time.
 */
public final class PreachRules {
    private PreachRules() {}

    /** The standing's own progress that preaching keeps: see the keys below. */
    public static final String ROUTE = "preach";
    /** Hundredths of a citizen won over and not yet lost again; the online day a crowd drove the town's preachers off, and the seconds an angry one has listened on {@link #HEARD_DAY}. */
    public static final String SWAYED = "swayed", DRIVEN = "drivenDay", HEARD = "heard", HEARD_DAY = "heardDay";

    /** How a crowd takes it, by its city's mood. */
    public enum Crowd {
        ANGRY, INDIFFERENT, DANCING
    }

    public static Crowd crowd(double mood) {
        FleetTuning t = FleetTuning.now();
        return mood < t.angryBelow() ? Crowd.ANGRY : mood >= t.dancingFrom() ? Crowd.DANCING : Crowd.INDIFFERENT;
    }

    /** A rival city's mood, 0 to 100, from what it has: food, homes, what entertains it, and whether it was beaten lately. */
    public static double mood(RivalCity c, long today) {
        return TownMood.target(rows(c, today));
    }

    /** What makes that mood, line by line. */
    public static List<TownMood.Row> rows(RivalCity c, long today) {
        boolean beaten = c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() < RivalCityRules.RECENT_DEFEAT;
        return TownMood.forCity((double) c.amount(Resource.FOOD) / Math.max(1, RivalCityRules.upkeep(c)), c.citizens(), c.housing(), beaten, entertainment(c));
    }

    /** Its buildings that entertain. */
    public static int entertainment(RivalCity c) {
        return c.count(TownBuilding.TEMPLE) + c.count(TownBuilding.PLAYHOUSE);
    }

    /**
     * Citizens won over in a tick, before the city turns any back.
     *
     * @param voices the voice of each vehicle's fittings, 1 or 2; none counts for nothing
     * @param raised whether a held city makes the town's preachers a step better
     */
    public static double strength(List<Integer> voices, boolean raised) {
        FleetTuning t = FleetTuning.now();
        double sum = 0;
        int n = 0;
        for (int v : voices) {
            if (v <= 0) continue;
            sum += 1 + t.tier() * (v - 1 + (raised ? 1 : 0));
            n++;
        }
        return n == 0 ? 0 : t.strength() * sum * Math.pow(t.together(), n - 1);
    }

    /** How easily this city's people are swayed: its mood, and what its ways make of preaching. */
    public static double ease(double mood, RivalTrait trait, boolean lessRenowned) {
        return TownMood.sway(mood) * trait.multiplier(LoyaltySource.PREACHING, lessRenowned);
    }

    /** Citizens who go back to their own ways in a tick. */
    public static double turnedBack(int entertainment) {
        FleetTuning t = FleetTuning.now();
        return t.turnBack() + t.turnBackEach() * Math.max(0, entertainment);
    }

    /** Hundredths of a citizen the town has after a tick: never more than {@code room}, but no fewer for being over it already. */
    public static int after(int swayed, double strength, double ease, int entertainment, int room) {
        double next = swayed + 100 * (strength * ease - turnedBack(entertainment));
        return (int) Math.round(Math.max(0, Math.min(Math.max(room, swayed), next)));
    }

    /** Hundredths of a citizen preaching may win at a city: what the Influence bar has left under {@code cap}, past the points won by other means. */
    public static int room(int bar, int swayed, int cap, int citizens) {
        return Math.max(0, cap - Math.max(0, bar - points(swayed, citizens))) * citizens;
    }

    /** The points of the Influence bar that so many hundredths of a citizen are. Every one of them is all of it. */
    public static int points(int hundredths, int citizens) {
        if (citizens <= 0) return 0;
        return (int) Math.max(0, Math.min(RivalCityRules.JOIN, (long) hundredths / citizens));
    }

    /** The citizens a bar this full stands for. */
    public static int citizens(int bar, int citizens) {
        return (int) Math.min(citizens, Math.round(bar * citizens / 100.0));
    }

    /** Whether an angry crowd will drive this town's preachers off today, the same however often it is asked. */
    public static boolean drivesOff(UUID town, UUID city, long day) {
        long seed = (town.getLeastSignificantBits() ^ Long.rotateLeft(city.getLeastSignificantBits(), 17)) + day * 0x9E3779B97F4A7C15L;
        return new Random(seed).nextDouble() < FleetTuning.now().driveOff();
    }
}
