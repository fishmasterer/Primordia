package dev.primordia.core.diorama;

import java.util.Locale;

/**
 * The kinds of country the creature editor stands a creature in, named as {@code NestFrame.land} names them, plus the
 * places below ground and water. Each has the colours of its air by day, dusk and night and what stands on its skyline.
 */
public enum Setting {
    PLAINS(Skyline.HILLS, 0x5E93D8, 0xCFE4EC, 0x6E8F4E),
    FOREST(Skyline.TREES, 0x5C8FCB, 0xCBDDD8, 0x3F6238),
    JUNGLE(Skyline.TREES, 0x4F97C8, 0xC8E4CE, 0x2F6E2E),
    SAVANNA(Skyline.HILLS, 0x6AA0D6, 0xEFE2BC, 0x9C8E4C),
    DESERT(Skyline.DUNES, 0x6FA9DA, 0xF3E3BE, 0xD2BA84),
    BADLANDS(Skyline.MESAS, 0x6CA0D2, 0xF2D4B0, 0xB0623A),
    SNOW(Skyline.TREES, 0x84AEDA, 0xE4EEF4, 0x9DB4BE),
    PEAKS(Skyline.PEAKS, 0x5B8FD6, 0xD8E6F0, 0x8C9AA6),
    SWAMP(Skyline.TREES, 0x7D9A9C, 0xBFCDB2, 0x4C5C3A),
    SEA(Skyline.HILLS, 0x5E9EDD, 0xD2EAF0, 0x5F9C9A),
    SEABED(Skyline.KELP, 0x2F86A8, 0x1D5F7E, 0x174C58),
    CAVES(Skyline.CAVE, 0x20242C, 0x3A4048, 0x262A30),
    NETHER(Skyline.PILLARS, 0x3A0D0A, 0x8E2C16, 0x3C1210),
    END(Skyline.ISLES, 0x120E1C, 0x2C2340, 0x8A8C62);

    public enum Skyline { HILLS, TREES, DUNES, MESAS, PEAKS, KELP, CAVE, PILLARS, ISLES }

    final Skyline skyline;
    /** Sky overhead and at the horizon by day, and the nearest hills. */
    final int top, horizon, hills;

    Setting(Skyline skyline, int top, int horizon, int hills) {
        this.skyline = skyline;
        this.top = top;
        this.horizon = horizon;
        this.hills = hills;
    }

    public int top() { return top; }

    public int horizon() { return horizon; }

    public int hills() { return hills; }

    /** Whether there is a sky with a sun, clouds and stars over it. */
    public boolean open() {
        return this != SEABED && this != CAVES && this != NETHER && this != END;
    }

    /** The game's biome whose grass, leaves and water it is coloured like, without the namespace. */
    public String biome() {
        return switch (this) {
            case PLAINS -> "plains";
            case FOREST -> "forest";
            case JUNGLE -> "jungle";
            case SAVANNA -> "savanna";
            case DESERT -> "desert";
            case BADLANDS -> "badlands";
            case SNOW -> "snowy_taiga";
            case PEAKS -> "stony_peaks";
            case SWAMP -> "swamp";
            case SEA -> "beach";
            case SEABED -> "ocean";
            case CAVES -> "dripstone_caves";
            case NETHER -> "nether_wastes";
            case END -> "the_end";
        };
    }

    /** The setting for a {@code NestFrame.land} name; plains for a name nobody knows. */
    public static Setting of(String land) {
        try {
            return valueOf(land.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return PLAINS;
        }
    }
}
