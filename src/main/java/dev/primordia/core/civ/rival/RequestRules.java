package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Citizens' requests (living-won-cities-design.md part 3; after Stardew Valley's help-wanted board): each online day,
 * one working citizen in each city asks a town for a few of one thing from their own trade. Filling it in person
 * gives loyalty (standing, in a city the town doesn't hold) and one lot of the city's speciality.
 */
public final class RequestRules {
    private RequestRules() {}

    /** Loyalty a filled request gives. */
    public static final int LOYALTY = 3;
    /** What a city the town doesn't hold thinks better of it for one. */
    public static final int STANDING = 3;

    /** What each trade asks for, and how many. */
    public record Ask(String item, int count) {}

    public static final Map<String, Ask> ASKS = Map.of(
            "Smith", new Ask("minecraft:iron_ingot", 4),
            "Farmer", new Ask("minecraft:bone_meal", 8),
            "Shrine keeper", new Ask("minecraft:candle", 2),
            "Soldier", new Ask("minecraft:arrow", 16),
            "Porter", new Ask("minecraft:barrel", 2),
            "Stall-holder", new Ask("minecraft:leather", 4),
            "Mason", new Ask("minecraft:stone_bricks", 16));

    /** Today's request: which of the city's working citizens (by index) asks, and for what. */
    public record Request(int worker, String job, Ask ask) {}

    /** Today's request in a city whose working citizens have these trades, in ward order; empty if nobody works there. */
    public static Optional<Request> today(long citySeed, long day, List<String> jobs) {
        if (jobs.isEmpty()) return Optional.empty();
        long h = citySeed * 0x9E3779B97F4A7C15L + day * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        int i = (int) Math.floorMod(h, (long) jobs.size());
        Ask ask = ASKS.get(jobs.get(i));
        return ask == null ? Optional.empty() : Optional.of(new Request(i, jobs.get(i), ask));
    }

    /** Whether today's request is still open. {@code filledMark} is the day it was last filled plus one (0: never). */
    public static boolean open(long filledMark, long today) {
        return filledMark != today + 1;
    }
}
