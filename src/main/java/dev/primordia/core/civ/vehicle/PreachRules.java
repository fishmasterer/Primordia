package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CitySafety;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.sim.Resource;

import java.util.List;

/**
 * Winning a city's people over with vehicles that preach, as Spore's cultural vehicles do. It is counted by citizen: the
 * town's Influence bar there is how near those it has swayed are to being as many as those who still keep to their city. Vehicles are stronger together than one by one, the
 * city's Mood says how hard its people are to win over, and those who were preached to drift back in time.
 */
public final class PreachRules {
    private PreachRules() {}

    /** The standing's own progress that preaching keeps: see the keys below. */
    public static final String ROUTE = "preach";
    /** Hundredths of a citizen won over and not yet lost again, and the online day a crowd drove the town's preachers off. */
    public static final String SWAYED = "swayed", DRIVEN = "drivenDay";

    /** How a crowd takes it, by its city's mood. */
    public enum Crowd {
        ANGRY, INDIFFERENT, DANCING,
        /** So happy with its city that few listen and many turn on the preachers. */
        PROUD
    }

    public static Crowd crowd(double mood) {
        FleetTuning t = FleetTuning.now();
        if (WayIn.influence(TownMood.lit(mood)) == WayIn.SHUT) return Crowd.PROUD;
        return mood < t.angryBelow() ? Crowd.ANGRY : mood >= t.dancingFrom() ? Crowd.DANCING : Crowd.INDIFFERENT;
    }

    /** A rival city's Mood, 0 to 100: food, homes, what entertains it, whether it was beaten lately, and its ways. How safe its roads are is told by its Defenders and its own line. */
    public static double mood(RivalCity c, long today) {
        return TownMood.target(rows(c, today));
    }

    /** What makes that Mood, line by line. */
    public static List<TownMood.Row> rows(RivalCity c, long today) {
        return rows(c, today, CivTuning.now().bars().crowd().ways().getOrDefault(c.trait(), 0));
    }

    private static List<TownMood.Row> rows(RivalCity c, long today, int ways) {
        boolean beaten = c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() < RivalCityRules.RECENT_DEFEAT;
        return TownMood.forCity((double) c.amount(Resource.FOOD) / Math.max(1, RivalCityRules.upkeep(c)), c.citizens(), c.housing(), beaten, entertainment(c), ways);
    }

    /** What a city ruled from another holds against its ruler or for them, 0 to 100: its Mood without its ways, and how safe it is kept ({@link CitySafety}). */
    public static double ruled(RivalCity c, long today, double safety) {
        return Math.max(0, Math.min(100, TownMood.target(rows(c, today, 0)) + CitySafety.mood(safety)));
    }

    /** Its buildings that entertain. */
    public static int entertainment(RivalCity c) {
        return c.count(TownBuilding.TEMPLE) + c.count(TownBuilding.PLAYHOUSE);
    }

    /**
     * Citizens won over in a minute with someone playing, before the city turns any back.
     *
     * @param voices the voice of each vehicle's fittings, 1 or 2; none counts for nothing, and no more than the best few do ({@link CrowdTuning#most})
     * @param raised whether a held city makes the town's preachers a step better
     */
    public static double strength(List<Integer> voices, boolean raised) {
        FleetTuning t = FleetTuning.now();
        double sum = 0;
        int n = 0;
        for (int v : voices.stream().sorted(java.util.Comparator.reverseOrder()).limit(people().most()).toList()) {
            if (v <= 0) continue;
            sum += 1 + t.tier() * (v - 1 + (raised ? 1 : 0));
            n++;
        }
        return n == 0 ? 0 : t.strength() * sum * (1 + t.together() * (n - 1));
    }

    private static CrowdTuning people() { return CivTuning.now().bars().crowd(); }

    /** How easily a city's people are won over, by its Mood. Nothing else about it counts. */
    public static double ease(double mood) { return people().wins().get(TownMood.lit(mood)); }

    /** The share of its strength a vehicle preaches with while nobody plays: none at a city that Influence isn't fully open to, which listens to a player only. */
    public static double unattended(double mood) { return WayIn.influence(TownMood.lit(mood)) == WayIn.OPEN ? FleetTuning.now().sets().unattended() : 0; }

    /** The share of the listeners who turn on the preachers. */
    public static double hostile(double mood) { return people().hostile().get(TownMood.lit(mood)); }

    /** The part of its hull each vehicle loses to them in so many seconds, 0 to 1. */
    public static double damage(double mood, int seconds) { return people().damage() * hostile(mood) * seconds / 60; }

    /** Citizens who go back to their own ways in a minute: more the happier their city is. */
    public static double turnedBack(double mood) {
        FleetTuning t = FleetTuning.now();
        return t.turnBack() + t.turnBackEach() * TownMood.lit(mood);
    }

    /** Hundredths of a citizen the town has after a tick of preaching this strong: never more than {@code room}, but no fewer for being over it already. */
    public static int after(int swayed, double strength, double ease, double mood, int room) {
        return after(swayed, (strength * ease - turnedBack(mood)) * FleetTuning.now().tickSeconds() / 60, room);
    }

    /** The same after so many citizens came over at once, or went back. */
    public static int after(int swayed, double citizens, int room) {
        return (int) Math.round(Math.max(0, Math.min(Math.max(room, swayed), swayed + 100 * citizens)));
    }

    /**
     * Hundredths of a citizen the town may have at a city after preaching: up to {@code cap} on its Influence bar, past the points
     * won by other means. While somebody else leads, their people have to be won back first.
     *
     * @param at    how far the town leads that bar, in hundredths of a point
     * @param rival how far somebody else does
     */
    public static int room(int at, int swayed, int cap, int citizens, int rival) {
        // Rounded up: a hair short of it would leave a bar that is all but full for ever.
        return (int) Math.ceilDiv((long) Math.max(0, cap * CityRace.POINT + rival - Math.max(0, at - exact(swayed, citizens))) * need(citizens), CityRace.FULL);
    }

    /** Hundredths of a citizen that are a full bar: those of as many as still keep to their city's ways, so half of them, as in Spore. */
    public static int need(int citizens) {
        return (int) Math.round(100 * citizens * CivTuning.now().bars().influenceShare());
    }

    /** What so many hundredths of a citizen are on the Influence bar, in hundredths of a point. */
    public static int exact(int hundredths, int citizens) {
        int need = need(citizens);
        return need <= 0 ? 0 : (int) Math.max(0, Math.min(CityRace.FULL, (long) hundredths * CityRace.FULL / need));
    }

    /** The most of the town's swayed that can still be its own while it leads by {@code at} hundredths of a point: the rest somebody else won back. */
    public static int left(int swayed, int at, int citizens) {
        return at <= 0 ? 0 : (int) Math.min(swayed, (at + 1L) * need(citizens) / CityRace.FULL);
    }

    /** The citizens a bar this full stands for. */
    public static int citizens(int bar, int citizens) {
        return (int) Math.min(citizens, Math.round(bar * citizens * CivTuning.now().bars().influenceShare() / 100.0));
    }
}
