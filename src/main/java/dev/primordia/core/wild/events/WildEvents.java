package dev.primordia.core.wild.events;

import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;

import java.util.SplittableRandom;

/**
 * The director's rules (brief L), pure. Events belong to a place, not a player: the world is cut into areas of
 * {@value #AREA_CHUNKS} by {@value #AREA_CHUNKS} chunks, an area runs at most one event at a time and one of each kind
 * a day ({@link EventLedger}), and everyone in the area sees the same event. This is the multiplayer form of the
 * decomp's one-of-each-kind mask.
 */
public final class WildEvents {
    private WildEvents() {}

    /** An area's side in chunks. */
    public static final int AREA_CHUNKS = 8;
    public static final int AREA_BLOCKS = AREA_CHUNKS * 16;
    /** Every event shows and sounds itself this long before it starts, as Nest raids warn. */
    public static final int LEAD_IN_TICKS = 200;
    /** The world setting "Relaxed fights" lengthens every lead-in and telegraph by this much, as it does for wild wind-ups. */
    public static final double RELAXED = 1.25;
    /** A player who has not moved for this long is away: an area of only such players gets no event. */
    public static final int IDLE_TICKS = 2400;
    /** No event starts within this many blocks of a boss fight or a Nest raid. */
    public static final int FIGHT_CLEARANCE = 64;

    /** The area holding a block column, as one number. */
    public static long area(int blockX, int blockZ) {
        return pack(Math.floorDiv(blockX, AREA_BLOCKS), Math.floorDiv(blockZ, AREA_BLOCKS));
    }

    public static long pack(int ax, int az) {
        return ((long) ax << 32) | (az & 0xFFFFFFFFL);
    }

    /**
     * The key a player's own events (summoned help) use in place of an area: no real area has {@code Integer.MIN_VALUE}
     * for its x (the world ends at 30 million blocks), so it never meets one.
     */
    public static long personal(java.util.UUID player) {
        return pack(Integer.MIN_VALUE, player.hashCode());
    }

    public static boolean isPersonal(long key) {
        return areaX(key) == Integer.MIN_VALUE;
    }

    public static int areaX(long area) { return (int) (area >> 32); }

    public static int areaZ(long area) { return (int) area; }

    /** "ax,az": an area as saved text. */
    public static String key(long area) {
        return areaX(area) + "," + areaZ(area);
    }

    /** The area named by {@link #key}, or null if the text isn't one. */
    public static Long parse(String key) {
        int comma = key.indexOf(',');
        if (comma < 0) return null;
        try {
            return pack(Integer.parseInt(key.substring(0, comma)), Integer.parseInt(key.substring(comma + 1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A lead-in or telegraph of {@code ticks}, longer with relaxed fights. */
    public static int stretched(int ticks, boolean relaxed) {
        return relaxed ? (int) Math.ceil(ticks * RELAXED) : ticks;
    }

    public static int leadIn(boolean relaxed) {
        return stretched(LEAD_IN_TICKS, relaxed);
    }

    /**
     * Whether a check passes its roll. Seeded by the world, the area, the kind and which check this is, so logging out
     * and in, or two players in one area, never roll again: there are no rerolls.
     */
    public static boolean rolls(long worldSeed, long area, WildEventKind kind, long checkIndex, double chance) {
        if (chance <= 0) return false;
        long seed = worldSeed * 0x9E3779B97F4A7C15L ^ area * 0xC2B2AE3D27D4EB4FL ^ (kind.ordinal() + 1L) * 0x165667B19E3779F9L ^ checkIndex * 0x27D4EB2F165667C5L;
        return new SplittableRandom(seed).nextDouble() < chance;
    }

    /** The chance of one check now: the Tidemaw's {@code dusk_factor} doubles it at dusk. */
    public static double chanceNow(WildEvent e, TimeOfDay time) {
        double c = e.chance();
        if (time == TimeOfDay.DUSK) c *= e.number("dusk_factor", 1);
        return Math.min(1, c);
    }

    /**
     * What the director knows of an area when an event asks to start. The game side fills it in; the kind's own
     * terrain test (deep water, a herd in reach, a Nest far enough off) comes as {@code terrainBlocked}.
     *
     * @param time            null where the dimension has no day: events with a time never start there
     * @param whereBlocked    why the {@code where} field failed at every eligible player's feet, or null if it fit one
     * @param anyAwake        an eligible player who is not idle, asleep, in a pausing screen or in a boss fight
     * @param fightNear       a boss fight or a Nest raid within {@link #FIGHT_CLEARANCE}
     * @param claimed         the place the event would happen is claimed land
     * @param siteDistance    blocks to the nearest Nest, Totem or Town Hall ({@link Integer#MAX_VALUE} for none)
     * @param terrainBlocked  why the kind's own place test failed, or null
     */
    public record Situation(TimeOfDay time, Weather weather, String whereBlocked, boolean anyAwake, boolean fightNear,
                            boolean claimed, int siteDistance, String terrainBlocked) {}

    /** How far from a Nest, a Totem or a Town Hall each kind keeps by default ({@code site_distance}). */
    public static int siteDistance(WildEvent e) {
        int d = switch (e.kind()) {
            case NIGHT_LURKER, CREATURE_ATTACK -> EventCreatureRules.NEST_DISTANCE;
            case TIDEMAW, VISITORS -> 16;
            case STARFALL -> StarfallRules.SITE_KEEP_OUT;
            case RAIN_STORM, SUMMON_HELP, TRIBE_RAID, NIGHT_PROWLERS, FOOD_THIEF -> 0; // weather and a player's or a camp's own moments
        };
        return (int) e.number("site_distance", d);
    }

    /** Why a {@code where} field fails at one spot, or null: the same test as a habitat's niche. */
    public static String whereBlocked(dev.primordia.core.wild.spawn.Niche.Where where, dev.primordia.core.wild.spawn.SpawnPoint at) {
        return dev.primordia.core.wild.spawn.SpawnRules.blocked(where, at);
    }

    /** Why {@code e} can't start in this situation, or null if it can (the roll and the ledger come after). */
    public static String blocked(WildEvent e, Situation s) {
        if (!s.anyAwake()) return "nobody here is about";
        if (!e.times().isEmpty()) {
            if (s.time() == null) return "no day and night here";
            if (!e.times().contains(s.time())) return "wrong time";
        }
        if (!e.weather().isEmpty()) {
            boolean ok = false;
            for (Weather w : e.weather()) ok |= s.weather().satisfies(w);
            if (!ok) return "wrong weather";
        }
        if (s.whereBlocked() != null) return s.whereBlocked();
        if (s.claimed()) return "claimed land";
        if (s.siteDistance() < siteDistance(e)) return "too near a Nest, Totem or Town Hall";
        if (s.fightNear()) return "a fight is on nearby";
        return s.terrainBlocked();
    }

    /** Clear weather for an event that wants a clear sky: no rain, no storm. */
    public static boolean clear(Weather w) {
        return w == Weather.CLEAR;
    }
}
