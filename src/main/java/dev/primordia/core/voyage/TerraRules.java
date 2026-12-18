package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Terraforming (plan section 7). Emitters stood by an outpost change the land round it, a little every dawn, through
 * four stages from Barren to Living. Each stage shifts the air (the biome, chunk by chunk outward from the Outpost
 * block), greens the ground further out, and pays the colony back: more lots a day, and at Living the hazards stop
 * inside the green, so a pilot can walk there with no gear. It only ever goes forward, and being away costs nothing.
 * Pure.
 */
public final class TerraRules {
    private TerraRules() {}

    /** Emitters that count at one outpost. More can stand there; they add nothing. */
    public static final int MAX_EMITTERS = 3;
    /** An Emitter works this close to its outpost. */
    public static final int REACH = ColonyRules.NEAR;
    /** Chunks whose air shifts in one pass, and ground spots greened in one pass. */
    public static final int CELLS_A_PASS = 2, SPOTS_A_PASS = 12;

    public enum Stage {
        BARREN("Barren", 0, 0, 0, "minecraft:savanna", "Nothing grows. Stand an Emitter by the outpost."),
        STIRRING("Stirring", 3, 1, 0, "minecraft:savanna", "The ground by the outpost turns to soil."),
        GREEN("Green", 8, 2, 1, "minecraft:plains", "Grass spreads, and the colony makes 1 more lot a day."),
        LIVING("Living", 15, 3, 2, "minecraft:flower_forest",
                "Trees and flowers grow, the colony makes 2 more lots a day, and the planet's hazards stop inside the green.");

        public final String title;
        /** Points at which the stage begins. */
        public final int points;
        /** How far it reaches from the outpost's chunk, in chunks. */
        public final int chunks;
        /** Lots a day it adds to the colony. */
        public final int lots;
        /** The biome its air becomes. */
        public final String biome;
        public final String gives;

        Stage(String title, int points, int chunks, int lots, String biome, String gives) {
            this.title = title;
            this.points = points;
            this.chunks = chunks;
            this.lots = lots;
            this.biome = biome;
            this.gives = gives;
        }

        /** How far the stage reaches from the Outpost block, in blocks. */
        public int blocks() {
            return chunks == 0 ? 0 : chunks * 16 + 8;
        }

        /** Whether a pilot inside the green needs no gear. */
        public boolean shelters() {
            return this == LIVING;
        }

        public Stage next() {
            return this == LIVING ? LIVING : values()[ordinal() + 1];
        }
    }

    public static Stage stage(int points) {
        Stage at = Stage.BARREN;
        for (Stage s : Stage.values()) if (points >= s.points) at = s;
        return at;
    }

    /** Emitters that count. */
    public static int working(int emitters) {
        return Math.max(0, Math.min(MAX_EMITTERS, emitters));
    }

    /** Points after {@code days} dawns: one a day for each working Emitter. */
    public static int dawn(int points, int emitters, long days) {
        long next = points + Math.max(0, days) * working(emitters);
        return (int) Math.max(0, Math.min(Stage.LIVING.points, next));
    }

    /** Dawns until the next stage with these Emitters, or -1 if it will never come (no Emitters, or already Living). */
    public static int dawnsToNext(int points, int emitters) {
        Stage now = stage(points);
        int rate = working(emitters);
        if (now == Stage.LIVING || rate == 0) return -1;
        return (now.next().points - points + rate - 1) / rate;
    }

    /**
     * The chunks a stage reaches, as offsets from the outpost's chunk, nearest first. A later stage's list starts
     * with an earlier stage's, so the air always shifts outward from the middle.
     */
    public static List<int[]> cells(Stage stage) {
        List<int[]> out = new ArrayList<>();
        if (stage.chunks == 0) return out;
        int r = stage.chunks;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) out.add(new int[]{dx, dz});
        out.sort(Comparator.<int[]>comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1])))
                .thenComparingInt(c -> c[0] * c[0] + c[1] * c[1]).thenComparingInt(c -> c[0]).thenComparingInt(c -> c[1]));
        return out;
    }

    /** What a greened spot of ground becomes at a stage. {@code roll} is 0 to 99. */
    public enum Growth { NONE, SOIL, GRASS, GRASS_AND_BLADES, GRASS_AND_FLOWER, GRASS_AND_SAPLING }

    public static Growth growth(Stage stage, int roll) {
        return switch (stage) {
            case BARREN -> Growth.NONE;
            case STIRRING -> Growth.SOIL;
            case GREEN -> roll < 25 ? Growth.GRASS_AND_BLADES : Growth.GRASS;
            case LIVING -> roll < 4 ? Growth.GRASS_AND_SAPLING : roll < 20 ? Growth.GRASS_AND_FLOWER : roll < 50 ? Growth.GRASS_AND_BLADES : Growth.GRASS;
        };
    }

    /** Whether a spot this far from the Outpost block is inside a stage's green. */
    public static boolean inside(Stage stage, double distanceSq) {
        double r = stage.blocks();
        return r > 0 && distanceSq <= r * r;
    }
}
