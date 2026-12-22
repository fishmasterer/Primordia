package dev.primordia.core.terrain;

import java.util.List;

/**
 * What a planet's ground is made of and what stands on it: patches of other blocks on its flats, bare rock where it
 * is steep, bands of rock down its cliffs, and rocks and plants. A stamp's own blocks go over all of it.
 *
 * @param top     the ground's block, or "" to leave what the world generator laid
 * @param under   the three blocks beneath it, or ""
 * @param bed     the ground under the sea, or ""
 * @param sea     the sea's level; ground below it is bed, and holds only things that grow in water
 * @param patches other blocks on the ground, the first that covers a spot winning
 * @param steep   the block where the ground is steep, {@link #BANDS} for its bands, or ""
 * @param slope   how steep that is, in blocks of rise to a block along
 * @param bands   the layers of rock in its cliffs, repeating upward
 * @param things  the rocks and plants on it
 */
public record Dressing(String top, String under, String bed, int sea, List<Patch> patches, String steep, double slope, List<Band> bands, List<Thing> things) {
    /** As a block's name, in a dressing or a stamp's paint: the planet's rock bands, whichever lies at that height. */
    public static final String BANDS = "bands";
    /** For a planet with no sea. */
    public static final int NO_SEA = -64;

    public Dressing {
        patches = List.copyOf(patches);
        bands = List.copyOf(bands);
        things = List.copyOf(things);
        if (steep.equals(BANDS) && bands.isEmpty()) throw new IllegalArgumentException("Cliffs of bands need bands");
        if (!steep.isEmpty() && slope <= 0) throw new IllegalArgumentException("Steep ground needs a slope");
    }

    /**
     * A block lying in patches.
     *
     * @param layer the terrain script's layer whose stamps it lies on, or "" for patches of its own
     * @param share the share of the ground (or of those stamps) it covers, 0 to 1
     * @param scale how wide a patch is
     */
    public record Patch(String block, String layer, double share, int scale) {
        public Patch {
            if (share <= 0 || share > 1 || scale < 2) throw new IllegalArgumentException("Patch " + block + ": share " + share + ", scale " + scale);
        }
    }

    /** A layer of rock in a cliff. */
    public record Band(String block, int thick) {
        public Band {
            if (thick < 1) throw new IllegalArgumentException("Band " + block + ": " + thick + " thick");
        }
    }

    /** The shape of a rock or plant ({@link ThingShapes} builds them). */
    public enum Shape {
        /** A rounded, lumpy rock. */ BOULDER,
        /** A few columns standing together. */ PILLARS,
        /** A leaning crystal, tipped with its accent. */ SHARD,
        /** A stone arch you can walk under. */ ARCH,
        /** The ribs of something long dead. */ RIBS,
        /** A tree with a round crown. */ ROUND,
        /** A tall bare trunk under a flat wide crown. */ UMBRELLA,
        /** A tree of narrowing tiers. */ TIERS,
        /** A tree whose leaves hang to the ground. */ DROOP,
        /** A giant mushroom. */ CAP,
        /** A stalk with a ball on it. */ BULB,
        /** A bare branching thing, like coral or a dead tree. */ BRANCHES,
        /** Small plants scattered over the ground, a block each. */ COVER;

        public static Shape byName(String name) {
            for (Shape s : values()) if (s.name().equalsIgnoreCase(name)) return s;
            throw new IllegalArgumentException("No shape called " + name);
        }

        /** Whether it is rock or bone and not alive, so it may stand on a dead planet. */
        public boolean lifeless() {
            return this == BOULDER || this == PILLARS || this == SHARD || this == ARCH || this == RIBS;
        }
    }

    /**
     * One kind of rock or plant.
     *
     * @param body    its rock, trunk or stalk; for {@link Shape#COVER} the plant
     * @param accent  its leaves, cap or tip
     * @param count   how many a chunk holds on average, where it is found
     * @param min     the smallest, in blocks (a radius for a rock, a height for a tree)
     * @param max     the largest
     * @param field   the share of the planet it is found on; below 1 it gathers in groves
     * @param scale   how wide a grove is
     * @param wet     whether it grows under the sea and not on land
     */
    public record Thing(String name, Shape shape, String body, String accent, double count, int min, int max, double field, int scale, boolean wet) {
        /** The furthest any part of a thing may stand from its foot: it must stay inside the chunks next to its own. */
        public static final int REACH = 14;

        public Thing {
            if (min < 1 || max < min || max > 24) throw new IllegalArgumentException(name + ": size " + min + " to " + max);
            if (count <= 0 || count > 24 || field <= 0 || field > 1) throw new IllegalArgumentException(name + ": count " + count + ", field " + field);
            if (field < 1 && scale < 8) throw new IllegalArgumentException(name + ": a grove needs a scale");
        }
    }
}
