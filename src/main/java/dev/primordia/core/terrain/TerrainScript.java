package dev.primordia.core.terrain;

import java.util.List;

/**
 * A planet's terrain recipe (docs/planet-terrain-plan.md, layer 2): which shapes ("stamps") stand on its ground, how
 * many, how big and where, plus the spots that must stay flat. The same recipe and the same world seed always make
 * the same ground. Lengths and heights are in blocks.
 *
 * <p>The story planets' scripts are written by {@code tools/worldgen/planets.py}; a generated planet's script is
 * made from its star's seed (layer 6).
 *
 * @param layers the stamps, laid one over another; where two layers overlap their heights add
 * @param pads   spots levelled for landing: a Landing Beacon or a Waymark always has ground to stand on
 */
public record TerrainScript(List<Layer> layers, List<Pad> pads) {
    public TerrainScript {
        layers = List.copyOf(layers);
        pads = List.copyOf(pads);
    }

    /** The shape a stamp presses into, or raises from, the ground. */
    public enum Kind {
        /** A round bowl with a raised rim and a thin blanket of thrown rock round it; a big one has a central peak. */
        CRATER(1.6),
        /** A tall thin needle on a flared foot. */
        SPIRE(1.0),
        /** A flat-topped table with steep sides. */
        MESA(1.0),
        /** A smooth rounded hill. */
        DOME(1.0),
        /** A steep-walled hole with a flat floor. */
        PIT(1.0),
        /** A cone with a bowl in its summit. */
        CONE(1.0),
        /** A winding channel: a dry river bed, a crevasse, a lava rille. Its radius is half its length. */
        RILLE(1.0),
        /** A winding raised line: a dune crest, a wrinkle ridge, a wall of rock. Its radius is half its length. */
        RIDGE(1.0);

        /** How far a stamp reaches past its radius, as a multiple of it. */
        public final double reach;

        Kind(double reach) {
            this.reach = reach;
        }

        public boolean line() {
            return this == RILLE || this == RIDGE;
        }

        public static Kind byName(String name) {
            for (Kind k : values()) if (k.name().equalsIgnoreCase(name)) return k;
            throw new IllegalArgumentException("No stamp kind called " + name);
        }
    }

    /**
     * One kind of stamp scattered over the planet. The planet is cut into square cells; each cell holds one stamp or
     * none, placed anywhere inside it.
     *
     * @param name       what it is, for people reading the script ("basins")
     * @param kind       the shape
     * @param cell       the width of a cell; at least the largest stamp's reach, so a stamp only ever touches the cells next to its own
     * @param chance     how likely a cell is to hold a stamp, 0 to 1
     * @param minRadius  the smallest stamp
     * @param maxRadius  the largest stamp
     * @param bias       above 1 makes small stamps common and large ones rare, as impacts are; 1 is even
     * @param relief     a stamp's height or depth as a share of its radius
     * @param maxRelief  the most a stamp may rise or sink, however wide
     * @param wobble     how far its outline strays from a true circle or a straight line, 0 to about 0.3
     * @param width      for a rille or ridge, its half-width as a share of its half-length
     * @param field      the share of the planet where this stamp is found, 0 to 1; 1 is everywhere. Below 1 the stamps gather in fields
     * @param fieldScale how wide those fields are
     */
    public record Layer(String name, Kind kind, int cell, double chance, double minRadius, double maxRadius, double bias,
                        double relief, double maxRelief, double wobble, double width, double field, int fieldScale) {
        public Layer {
            if (minRadius <= 0 || maxRadius < minRadius) throw new IllegalArgumentException(name + ": radius " + minRadius + " to " + maxRadius);
            if (wobble < 0 || wobble > 0.45) throw new IllegalArgumentException(name + ": wobble " + wobble);
            double reach = maxRadius * kind.reach * (kind.line() ? 1 : 1 + wobble);
            if (cell < reach) throw new IllegalArgumentException(name + ": a cell of " + cell + " is smaller than its largest stamp's reach, " + reach);
            if (chance < 0 || chance > 1 || field < 0 || field > 1) throw new IllegalArgumentException(name + ": chance and field are shares, 0 to 1");
            if (field < 1 && fieldScale <= 0) throw new IllegalArgumentException(name + ": a field needs a scale");
            if (kind.line() && width <= 0) throw new IllegalArgumentException(name + ": a line needs a width");
        }

        /** The highest a stamp of this layer can raise the ground. */
        public double maxRise() {
            return switch (kind) {
                case CRATER -> maxRelief * StampShapes.CRATER_RIM;
                case PIT, RILLE -> 0;
                default -> maxRelief;
            };
        }

        /** The deepest a stamp of this layer can sink the ground. */
        public double maxDrop() {
            return switch (kind) {
                case CRATER, PIT, RILLE -> maxRelief;
                default -> 0;
            };
        }
    }

    /**
     * A levelled spot. Inside {@code radius} the ground is flat, at the height the planet's plain ground has at the
     * centre (never below {@code minY}); over the next {@code ease} blocks it blends back into the land, and no
     * stamp shows inside it.
     */
    public record Pad(int x, int z, int radius, int ease, int minY) {
        public Pad {
            if (radius <= 0 || ease <= 0) throw new IllegalArgumentException("A pad needs a radius and an ease");
        }
    }

    /** The most the stamps can raise the ground anywhere: every layer's largest stamp on one spot. */
    public double maxRise() {
        return layers.stream().mapToDouble(Layer::maxRise).sum();
    }

    /** The most the stamps can sink the ground anywhere. */
    public double maxDrop() {
        return layers.stream().mapToDouble(Layer::maxDrop).sum();
    }
}
