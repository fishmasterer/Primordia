package dev.primordia.core.galaxy;

import dev.primordia.core.galaxy.PlanetCharacter.Weather;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.voyage.WaterRules;

import java.util.ArrayList;
import java.util.List;

/**
 * A planet's weather (docs/planet-sky.md, "Weather"): what falls or blows there now, and where its storms are. Spore
 * starts a storm at a place with a size ({@code cWeatherManager.StartLocalThunderStorm}); so here a planet has zero to
 * two storm cells at a time, each a circle 150 to 300 blocks across that drifts, worked out from the planet's seed and
 * the world's game time, so everyone stands in the same storm and nothing is saved. Inside a cell it storms; outside it
 * is clear. Pure, tested in {@code PlanetSkyTests}.
 */
public final class PlanetWeather {
    private PlanetWeather() {}

    /** How many cells a planet has room for at once. */
    public static final int SLOTS = 2;
    /** How long a cell lives, in game ticks, and how long it takes to come and to go. */
    public static final int SPELL = 8_000, FADE = 800;
    /** A cell's radius, smallest and largest. */
    public static final double LEAST = 75, MOST = 150;
    /** The soft rim of a cell, in blocks, where its storm fades out. */
    public static final double RIM = 24;
    /** How much of the time a planet whose weather colonies have changed has a storm, if it was dealt none. */
    public static final double MOVED_SHARE = 0.3;

    /**
     * One storm.
     *
     * @param x        its middle
     * @param radius   in blocks
     * @param strength 0 to 1: it comes in and goes out over {@link #FADE} ticks
     */
    public record Cell(int slot, double x, double z, double radius, double strength) {
        /** How hard it storms at a place: its strength, fading out over the rim. */
        public double at(double px, double pz) {
            double d = Math.hypot(px - x, pz - z);
            if (d >= radius) return 0;
            return strength * Math.min(1, (radius - d) / RIM);
        }
    }

    private static long mix(long a) {
        a *= 0x9E3779B97F4A7C15L;
        a ^= a >>> 31;
        a *= 0xBF58476D1CE4E5B9L;
        return a ^ a >>> 29;
    }

    private static double unit(long m) {
        return (m >>> 11) / (double) (1L << 53);
    }

    /** The chance each slot has a cell in a spell, so that a cell is somewhere on the map {@code share} of the time. */
    public static double slotChance(double share) {
        return 1 - Math.sqrt(1 - Math.max(0, Math.min(0.99, share)));
    }

    /**
     * The planet's storm cells at a game time. Each slot's spells are offset by half a spell, so the two never change
     * together.
     *
     * @param edge half the width of the charted area: cells start inside it
     */
    public static List<Cell> cells(long seed, double share, long gameTime, double edge) {
        List<Cell> out = new ArrayList<>(SLOTS);
        if (share <= 0) return out;
        double chance = slotChance(share);
        for (int slot = 0; slot < SLOTS; slot++) {
            long t = gameTime + (long) slot * SPELL / 2, spell = Math.floorDiv(t, SPELL), into = t - spell * SPELL;
            long m = mix(seed ^ mix(spell * 31 + slot + 1));
            if (unit(m) >= chance) continue;
            long a = mix(m + 1), b = mix(m + 2), c = mix(m + 3);
            double radius = LEAST + unit(a) * (MOST - LEAST);
            double x0 = (unit(b) * 2 - 1) * edge * 0.8, z0 = (unit(b >>> 7 ^ c) * 2 - 1) * edge * 0.8;
            double heading = unit(c) * 2 * Math.PI, speed = 0.025 + unit(a ^ c) * 0.05; // a block every 13 to 40 ticks
            double strength = Math.min(1, Math.min(into, SPELL - into) / (double) FADE);
            out.add(new Cell(slot, x0 + Math.cos(heading) * speed * into, z0 + Math.sin(heading) * speed * into, radius, strength));
        }
        return out;
    }

    /** How hard it storms at a place, 0 for clear. */
    public static double at(List<Cell> cells, double x, double z) {
        double most = 0;
        for (Cell c : cells) most = Math.max(most, c.at(x, z));
        return most;
    }

    /**
     * What falls on a planet, from Spore's grid of air by heat ({@code cWeatherManager}), by its gauges (0 to 100, best
     * at 50) and whether it has a sea. Thin air carries nothing; cold gives snow; hot and dry gives dust, hotter still
     * ash; mild and wet gives rain, with thick air thunder; mild and dry, fog. A Living planet is never ash or dust.
     */
    public static WeatherKind kind(int air, int heat, boolean sea, boolean living) {
        if (air < 15) return WeatherKind.CLEAR;
        if (heat < 30) return WeatherKind.SNOW;
        if (heat > 90) return living ? WeatherKind.THUNDER : WeatherKind.ASH;
        if (heat > 65) return sea || living ? WeatherKind.THUNDER : WeatherKind.DUST;
        if (sea) return air > 70 ? WeatherKind.THUNDER : WeatherKind.RAIN;
        return air > 70 ? WeatherKind.THUNDER : WeatherKind.FOG;
    }

    /**
     * The weather a planet has now: what it was dealt, until a team has moved its air, heat or water, when it
     * follows the grid. A planet made wet ({@link WaterRules#RAINS}) has weather as if it had a sea, and more of it; one made
     * dry ({@link WaterRules#NO_RAIN}) never has rain or thunder. None with weather turned off or without air.
     *
     * @param gauges the planet's air, heat and water now, then where the three started, or null if nobody has worked on it
     */
    public static Weather now(Weather dealt, int[] gauges, boolean sea, boolean living, boolean airless, boolean enabled) {
        if (!enabled || airless) return new Weather(PlanetCharacter.WeatherKind.CLEAR, 0, dealt.aurora());
        if (gauges == null || gauges[0] == gauges[3] && gauges[1] == gauges[4] && gauges[2] == gauges[5]) return dealt;
        int water = gauges[2];
        boolean soaked = water > WaterRules.RAINS, parched = water < WaterRules.NO_RAIN;
        WeatherKind k = kind(gauges[0], gauges[1], (sea || soaked) && !parched, living);
        if (parched && (k == WeatherKind.RAIN || k == WeatherKind.THUNDER)) k = WeatherKind.CLEAR;
        double share = k == WeatherKind.CLEAR ? 0 : dealt.share() > 0 ? dealt.share() : MOVED_SHARE;
        if (soaked && k != WeatherKind.CLEAR) share = Math.max(share, Math.min(Weather.MOST, WaterRules.often(water) / 100.0));
        return new Weather(k, share, dealt.aurora() && gauges[1] < 30);
    }
}
