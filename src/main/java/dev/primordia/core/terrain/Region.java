package dev.primordia.core.terrain;

import java.util.List;
import java.util.Map;

/**
 * A part of a planet with ground, rocks, plants and air of its own (docs/generated-planets.md, "Regions"). The shape
 * of the land runs on through it, and so do the planet's creatures.
 *
 * @param name     what it is, in a word or two
 * @param where    the spots it holds
 * @param dressing its ground, rocks and plants
 * @param swaps    blocks its stamps are painted with here in place of the planet's own
 * @param sky      its sky's colour
 * @param fog      its horizon's colour
 */
public record Region(String name, Where where, Dressing dressing, Map<String, String> swaps, int sky, int fog) {
    /** How many a planet may have beside its own ground: one for each {@code rolled_*} region biome of a family. */
    public static final int MOST = 2;

    public Region {
        swaps = Map.copyOf(swaps);
    }

    /**
     * Which spots: those all of these hold for.
     *
     * @param layer  the terrain script's layer it goes with, or ""
     * @param within how far out from that layer's stamps, 1 being their edge; 0 for the whole field they are found in
     * @param share  the share of the planet it may lie on, in patches; 1 for all of it
     * @param scale  how wide a patch is
     * @param above  the lowest ground it lies on
     * @param below  the highest
     */
    public record Where(String layer, double within, double share, int scale, double above, double below) {
        public static final double NO_FLOOR = -1000, NO_ROOF = 1000;

        public Where {
            if (within < 0 || share <= 0 || share > 1 || share < 1 && scale < 16) throw new IllegalArgumentException("A region within " + within + ", share " + share + ", scale " + scale);
        }

        /** Everywhere, to be narrowed down. */
        public static final Where ANY = new Where("", 0, 1, 0, NO_FLOOR, NO_ROOF);

        public Where patches(double share, int scale) {
            return new Where(layer, within, share, scale, above, below);
        }

        public Where near(String layer, double within) {
            return new Where(layer, within, share, scale, above, below);
        }

        public Where above(double y) {
            return new Where(layer, within, share, scale, y, below);
        }

        public Where below(double y) {
            return new Where(layer, within, share, scale, above, y);
        }
    }

    /** The dressings of a planet, its own first and then its regions'. */
    static List<Dressing> dressings(TerrainScript script) {
        List<Dressing> out = new java.util.ArrayList<>(List.of(script.dressing()));
        for (Region r : script.regions()) out.add(r.dressing());
        return out;
    }
}
