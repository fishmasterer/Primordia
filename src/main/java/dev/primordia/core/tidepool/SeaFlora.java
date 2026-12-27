package dev.primordia.core.tidepool;

import java.util.ArrayList;
import java.util.List;

/**
 * The micro-flora of the seabed at Spawnling scale: algae that tower over a hatchling, anemones, corals, fans, tube
 * sponges, stones, shells and the odd bubbling vent, growing on the top of seabed blocks under water. They are drawn only for Spawnlings (to anything
 * bigger they would be dust), are never blocks, and come from the block position alone, so every player sees the
 * same garden and it never changes as you swim past. Cell-stage research, point 4: the world should look worth
 * exploring at your own size.
 */
public final class SeaFlora {
    private SeaFlora() {}

    public enum Kind {
        /** A few long green or red blades that sway. */
        FROND(0.24, 1.0),
        /** A soft cup with short tentacles, in pink, orange or violet. */
        ANEMONE(0.08, 0.20),
        /** A branching coral twig. */
        CORAL(0.12, 0.42),
        /** A cluster of upright tubes. */
        SPONGE(0.10, 0.32),
        /** A flat lattice of branches. */
        FAN(0.20, 0.50),
        /** A stone, bare or mossy. */
        ROCK(0.04, 0.20),
        /** A little spiral shell. */
        SHELL(0.04, 0.07);

        /** The kinds that grow in patches of their own; the others lie among them. */
        static final Kind[] PATCHES = {FROND, FROND, FROND, CORAL, SPONGE, ANEMONE};

        /** Height range in blocks. */
        public final double minHeight, maxHeight;

        Kind(double minHeight, double maxHeight) {
            this.minHeight = minHeight;
            this.maxHeight = maxHeight;
        }
    }

    /** One tuft: its kind, offset from the block's top-face corner (0 to 1 on x and z), height, colour and sway phase. */
    public record Tuft(Kind kind, double dx, double dz, double height, int rgb, double phase) {}

    /** Chance a seabed block grows anything, the most tufts on one block, and the chance a bare block bubbles. */
    public static final double GROW_CHANCE = 0.75, VENT_CHANCE = 0.025;
    public static final int MAX_PER_BLOCK = 6;
    /** How far around a Spawnling the garden is drawn, in blocks across and up or down. */
    public static final int RANGE = 10, RANGE_Y = 6;

    static final int[] FROND_COLORS = {0x8FC65A, 0xB8D468, 0xD8705A, 0x5FC6A0, 0x7FB85A};
    static final int[] ANEMONE_COLORS = {0xE07A9A, 0xF09A50, 0xB070D8, 0xF2C14E, 0x5FD0C0};
    static final int[] CORAL_COLORS = {0xD8607A, 0x9A62D0, 0xF08A5D, 0xE8D8C0};
    static final int[] SPONGE_COLORS = {0xE8C04A, 0xD9893A, 0x8FB84A, 0xC8A0E0};
    static final int[] FAN_COLORS = {0xC04878, 0xE0A040, 0x7A58C8};
    static final int[] ROCK_COLORS = {0x8A8578, 0x7C8288, 0x6F9A55, 0xA89878};
    static final int[] SHELL_COLORS = {0xE8C8A8, 0xF0E0D0, 0xD89880};

    /** A stable hash of a block position and a salt. */
    static long hash(int x, int y, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0x27D4EB2F165667C5L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    /** A number from 0 (inclusive) to 1 (exclusive) for a block position and salt. */
    static double unit(int x, int y, int z, int salt) {
        return (hash(x, y, z, salt) >>> 11) * 0x1.0p-53;
    }

    /**
     * The tufts on top of the seabed block at (x, y, z), assuming that block is seabed under water. Fronds grow in
     * meadows, anemones and coral in patches, so the floor has places, not noise.
     */
    public static List<Tuft> tufts(int x, int y, int z) {
        List<Tuft> out = new ArrayList<>();
        if (unit(x, y, z, 1) >= GROW_CHANCE) return out;
        // Patches four blocks wide pick the main kind, so neighbours match.
        Kind main = Kind.PATCHES[(int) (unit(Math.floorDiv(x, 4), 0, Math.floorDiv(z, 4), 2) * Kind.PATCHES.length)];
        int n = 1 + (int) (unit(x, y, z, 3) * MAX_PER_BLOCK);
        for (int i = 0; i < n; i++) {
            // Algae stand among everything else, so no patch is bare of something taller than a hatchling.
            double which = unit(x, y, z, 10 + i);
            Kind k = which < 0.5 ? main : which < 0.75 ? Kind.FROND : Kind.values()[(int) (unit(x, y, z, 20 + i) * Kind.values().length)];
            // Most stay low; a few stand tall.
            double h = k.minHeight + Math.pow(unit(x, y, z, 30 + i), k == Kind.FROND ? 1.4 : 2) * (k.maxHeight - k.minHeight);
            int[] palette = switch (k) {
                case FROND -> FROND_COLORS;
                case ANEMONE -> ANEMONE_COLORS;
                case CORAL -> CORAL_COLORS;
                case SPONGE -> SPONGE_COLORS;
                case FAN -> FAN_COLORS;
                case ROCK -> ROCK_COLORS;
                case SHELL -> SHELL_COLORS;
            };
            int rgb = palette[(int) (unit(x, y, z, 40 + i) * palette.length)];
            out.add(new Tuft(k, 0.1 + unit(x, y, z, 50 + i) * 0.8, 0.1 + unit(x, y, z, 60 + i) * 0.8, h, rgb, unit(x, y, z, 70 + i) * Math.PI * 2));
        }
        return out;
    }

    /** Whether the seabed block at (x, y, z) has a little vent that streams bubbles. Only bare blocks do. */
    public static boolean vent(int x, int y, int z) {
        return unit(x, y, z, 1) >= GROW_CHANCE && unit(x, y, z, 90) < VENT_CHANCE / (1 - GROW_CHANCE);
    }

    /** Colours of drifting plankton specks: pale greens, teals and golds, with the odd pink. */
    public static final int[] PLANKTON_COLORS = {0xBFEFC0, 0x9FE3D6, 0xE8E6A0, 0xD0F0E8, 0xF2B8C8, 0xA8D8F0};
    /** Plankton specks spawned per tick around a Spawnling's eyes, and how far out, in blocks. */
    public static final int PLANKTON_PER_TICK = 3;
    public static final double PLANKTON_RANGE = 2.5;
}
