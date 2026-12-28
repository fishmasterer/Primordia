package dev.primordia.core.arena;

import java.util.Locale;

/**
 * What an apex at its lair does to the place round it, by its land: the colour of the mist it stands in and of the distance near it,
 * and what drifts in its air. Pure numbers; {@code neoforge.client.ground.LairPresence} draws them and {@code neoforge.entity.LairLife}
 * keeps the apex to them.
 */
public enum LairAura {
    BADLANDS(0xE0562E, Drift.EMBER, 0xFFB060), JUNGLE(0x58B848, Drift.SPORE, 0xC8FF70), SNOWY(0x7FC0FF, Drift.STREAK, 0xF0F8FF), DESERT(0xE8B45C, Drift.STREAK, 0xF0D8A0),
    FOREST(0x9CC83A, Drift.FIREFLY, 0xD8FF60), SWAMP(0x9AB02E, Drift.GLOWDUST, 0xE8E060), PLAINS(0xE0982C, Drift.SEED, 0xFFD878), SAVANNA(0xFF8A2A, Drift.EMBER, 0xFFC060),
    COAST(0x58CCC4, Drift.SPORE, 0xC8FFF8), HILLS(0xC88848, Drift.EMBER, 0xFFB050), REEF(0x48B8E0, Drift.BUBBLE, 0xD8F8FF), CAVES(0xB070C8, Drift.SPORE, 0xF0A8D0);

    /** What the air near it carries. */
    public enum Drift { EMBER, SPORE, STREAK, FIREFLY, GLOWDUST, SEED, BUBBLE }

    public final int mist, driftRgb;
    public final Drift drift;

    LairAura(int mist, Drift drift, int driftRgb) {
        this.mist = mist;
        this.drift = drift;
        this.driftRgb = driftRgb;
    }

    /** The aura of the land with this name ({@code ApexDesigns.Lair}). */
    public static LairAura of(String land) { return valueOf(land.toUpperCase(Locale.ROOT)); }

    // ---- how near ------------------------------------------------------------------------------------------------

    /** Its air is full this near and gone this far off, blocks. */
    public static final double FULL = 18, GONE = 60;
    /** Its eyes can be seen this far off at night, blocks. */
    public static final double EYES = 160;
    /** It looks at whoever comes this near, and roars at those it doesn't know. Past the second it lets them be again. */
    public static final double NOTICES = 30, FORGETS = 44;
    /** It roars at the same player again no sooner than this, ticks. */
    public static final int ROARS_EVERY = 20 * 90;
    /** Wild creatures keep this far from it, blocks. */
    public static final double SHUNNED = 34;

    /** How much of its air there is this far from it, 0 to 1. */
    public static double near(double distance) {
        double k = Math.max(0, Math.min(1, (GONE - distance) / (GONE - FULL)));
        return k * k * (3 - 2 * k);
    }

    // ---- mist ----------------------------------------------------------------------------------------------------

    /** Banks of mist that go round it. */
    public static final int BANKS = 18;

    /** One bank: where its middle is from the lair's, how wide it is and how thick, from 0 to 1. */
    public record Bank(double x, double y, double z, double size, double thick) {}

    /** Bank {@code i} at a time in seconds. It turns round the lair once in some four minutes, and comes and goes slowly. */
    public static Bank bank(int i, double seconds) {
        double a = i * 2.39996 + seconds * 0.026 * (i % 2 == 0 ? 1 : 0.6), out = 3.2 + 9.5 * Math.sqrt((i + 0.5) / BANKS);
        double swell = 0.5 + 0.5 * Math.sin(seconds * 0.35 + i * 1.7);
        return new Bank(Math.cos(a) * out, 0.7 + 0.5 * swell + i % 3 * 0.35, Math.sin(a) * out, 6.5 + i % 4 * 1.3 + swell, 0.55 + 0.45 * swell);
    }

    /** How bright the glow behind it is, from 0 to 1: it swells with its breath, once in four seconds. */
    public static double breath(double seconds) { return 0.82 + 0.18 * Math.sin(seconds * Math.PI / 2); }
}
