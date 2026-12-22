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
 * @param set    stamps set at a place of their own, on top of the scattered ones: the landmark in sight of a pad
 * @param land   a rolled planet's plain ground, or {@code null} where the game's own noises draw it
 * @param dressing its ground's blocks, its rocks and its plants, or {@code null} for none
 * @param regions its parts with ground and air of their own, the first that holds a spot winning; {@code dressing} is
 *                everywhere else
 */
public record TerrainScript(List<Layer> layers, List<Pad> pads, List<Set> set, Land land, Dressing dressing, List<Region> regions) {
    public TerrainScript {
        layers = List.copyOf(layers);
        pads = List.copyOf(pads);
        set = List.copyOf(set);
        regions = List.copyOf(regions);
        if (dressing == null && !regions.isEmpty()) throw new IllegalArgumentException("Regions need ground to be regions of");
        for (Set s : set) if (s.layer() < 0 || s.layer() >= layers.size()) throw new IllegalArgumentException("A stamp is set from layer " + s.layer() + " of " + layers.size());
    }

    /** The same all over. */
    public TerrainScript(List<Layer> layers, List<Pad> pads, List<Set> set, Land land, Dressing dressing) {
        this(layers, pads, set, land, dressing, List.of());
    }

    /** Every block the ground of a planet with a dressing may show, by id: its own ground's, its regions' and its stamps'. */
    public java.util.Set<String> groundBlocks() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        if (dressing == null) return out;
        for (Dressing d : Region.dressings(this)) {
            out.addAll(List.of(d.top(), d.under(), d.bed(), d.steep()));
            d.patches().forEach(p -> out.add(p.block()));
            d.bands().forEach(b -> out.add(b.block()));
        }
        regions.forEach(r -> out.addAll(r.swaps().values()));
        for (Layer l : layers) l.paints().forEach(p -> out.add(p.block()));
        out.removeAll(List.of("", Dressing.BANDS));
        return out;
    }

    /** Stamps and pads alone. */
    public TerrainScript(List<Layer> layers, List<Pad> pads) {
        this(layers, pads, List.of(), null, null);
    }

    /**
     * One stamp set at a chosen spot.
     *
     * @param layer  the layer it belongs to: its kind, its outline, its blocks
     * @param radius its radius
     * @param relief its height or depth, in blocks
     */
    public record Set(int layer, int x, int z, double radius, double relief) {
        public Set {
            if (radius <= 0 || relief <= 0) throw new IllegalArgumentException("A set stamp needs a radius and a relief");
        }
    }

    /** The shape a stamp presses into, or raises from, the ground. */
    public enum Kind {
        /** A round bowl with a raised rim and a thin blanket of thrown rock round it; a big one has a central peak. */
        CRATER(1.6),
        /** A tall thin needle on a flared foot. */
        SPIRE(1.0),
        /** A stout column of rock with a rounded head: a sea stack, a hoodoo, a horn. */
        STACK(1.0),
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

        /** Whether it has a bowl that can hold lava or water. */
        public boolean bowl() {
            return this == CRATER || this == CONE || this == PIT;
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
     * @param paints     the blocks its stamps are made of, zone by zone; where it has none the planet's own ground shows
     * @param fill       what stands in its stamps' bowls (lava in a volcano, water in a sinkhole), or {@code null}
     */
    public record Layer(String name, Kind kind, int cell, double chance, double minRadius, double maxRadius, double bias,
                        double relief, double maxRelief, double wobble, double width, double field, int fieldScale,
                        List<Paint> paints, Fill fill) {
        /** A layer that leaves the planet's own ground on its stamps. */
        public Layer(String name, Kind kind, int cell, double chance, double minRadius, double maxRadius, double bias,
                     double relief, double maxRelief, double wobble, double width, double field, int fieldScale) {
            this(name, kind, cell, chance, minRadius, maxRadius, bias, relief, maxRelief, wobble, width, field, fieldScale, List.of(), null);
        }

        public Layer {
            paints = List.copyOf(paints);
            if (fill != null && !kind.bowl()) throw new IllegalArgumentException(name + ": only a crater, a cone or a pit holds a fill");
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

    /** A part of a stamp, as far as its blocks go. */
    public enum Zone {
        /** The bottom of a crater, a pit, a channel, or a cone's summit bowl. */
        FLOOR,
        /** The slope up out of a crater, a pit or a channel. */
        WALL,
        /** The crest round a crater or round a cone's bowl. */
        RIM,
        /** The ground just outside: a crater's thrown rock, a spire's foot, a dome's hem. It thins outward. */
        SKIRT,
        /** The top of a mesa, a dome or a ridge, and the body of a spire. */
        TOP,
        /** The flank of a mesa, a cone or a ridge. */
        SIDE;

        public static Zone byName(String name) {
            for (Zone z : values()) if (z.name().equalsIgnoreCase(name)) return z;
            throw new IllegalArgumentException("No stamp zone called " + name);
        }
    }

    /**
     * The block one zone of a stamp is made of. A zone may have several; the first whose chance comes up is used, so
     * a floor can be mostly one rock flecked with another.
     *
     * @param zone  the part of the stamp
     * @param block the block's id ("minecraft:calcite")
     * @param depth how many blocks down from the surface it goes; a spire painted as deep as it is tall is solid rock
     * @param cover the share of the zone it covers, 0 to 1; below 1 the ground beneath shows through in specks
     */
    public record Paint(Zone zone, String block, int depth, double cover) {
        public Paint {
            if (depth < 1 || cover <= 0 || cover > 1) throw new IllegalArgumentException("Paint " + block + ": depth " + depth + ", cover " + cover);
        }
    }

    /**
     * What stands in a stamp's bowl.
     *
     * @param block the fluid's block id ("minecraft:lava")
     * @param share how full the bowl is, 0 to 1 of its depth; well under 1, so it never runs over the rim
     */
    public record Fill(String block, double share) {
        public Fill {
            if (share <= 0 || share > 0.8) throw new IllegalArgumentException("A fill of " + share + " would run over");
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
        return layers.stream().mapToDouble(Layer::maxRise).sum() + set.stream().mapToDouble(Set::relief).max().orElse(0);
    }

    /** The most the stamps can sink the ground anywhere. */
    public double maxDrop() {
        return layers.stream().mapToDouble(Layer::maxDrop).sum() + set.stream().mapToDouble(Set::relief).max().orElse(0);
    }
}
