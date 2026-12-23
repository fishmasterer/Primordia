package dev.primordia.core.terrain;

import java.util.List;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * What a rolled planet has that a height can't say (docs/planet-depth.md). Kept in its recipe with every number, so that
 * tuning how these are rolled never moves a cave somebody has been in. A planet saved without one has {@link #PLAIN},
 * and is the planet it was, to the block.
 *
 * @param rises the land that hangs over its land; most planets have none
 */
public record PlanetDepth(Caves caves, List<Rise> rises) {
    public static final PlanetDepth PLAIN = new PlanetDepth(Caves.WARRENS, List.of());

    public PlanetDepth {
        java.util.Objects.requireNonNull(caves);
        rises = List.copyOf(rises);
    }

    public PlanetDepth with(List<Rise> r) {
        return new PlanetDepth(caves, r);
    }

    /** How a planet's rock is hollowed. */
    public enum Style {
        /** The caves of home: some of everything. */
        WARRENS,
        /** Great round caverns, with little between them. */
        HALLS,
        /** No caverns: long wide passages, as lava leaves. */
        TUBES,
        /** Low, wide floors lying over one another. */
        GALLERIES,
        /** Tall narrow clefts. */
        CLEFTS,
        /** A web of crawlways that opens to the air all over. */
        BURROWS;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Style byId(String id) {
            return valueOf(id.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * The numbers the game's own cave noises are bent by. Each of the first four is added to a noise that hollows the
     * rock where it is below zero, so less is more open.
     *
     * @param halls   caverns
     * @param tunnels passages
     * @param mouths  openings to the air
     * @param threads crawlways
     * @param wide    how fast the caverns' noise runs across; over 1 is narrower
     * @param tall    how fast it runs up; over 1 is lower
     */
    public record Caves(Style style, double halls, double tunnels, double mouths, double threads, double wide, double tall) {
        /** Today's caves: every number does nothing. */
        public static final Caves WARRENS = new Caves(Style.WARRENS, 0, 0, 0, 0, 1, 1);

        public Caves {
            java.util.Objects.requireNonNull(style);
            for (double d : new double[]{halls, tunnels, mouths, threads}) if (!(Math.abs(d) <= 1)) throw new IllegalArgumentException("Cave number out of range: " + d);
            if (!(wide >= 0.25 && wide <= 4 && tall >= 0.25 && tall <= 4)) throw new IllegalArgumentException("Cave scale out of range: " + wide + ", " + tall);
        }

        static Caves of(Style style, double more) {
            return switch (style) {
                case WARRENS -> WARRENS;
                case HALLS -> new Caves(style, -0.13 - 0.05 * more, 0.05, 0.05, 0.05, 0.7, 0.75);
                case TUBES -> new Caves(style, 0.5, -0.055 - 0.02 * more, 0, 0.05, 1, 1);
                case GALLERIES -> new Caves(style, -0.07 - 0.05 * more, 0.03, 0, 0, 0.6, 2.4);
                case CLEFTS -> new Caves(style, -0.07 - 0.05 * more, 0.03, 0, 0, 2.2, 0.3);
                case BURROWS -> new Caves(style, 0.35, -0.01, -0.03 - 0.02 * more, -0.03 - 0.02 * more, 1, 1);
            };
        }
    }

    /** A planet's caves, from its seed alone, with no rises. */
    public static PlanetDepth roll(long seed) {
        SplittableRandom r = new SplittableRandom(seed ^ 0x428A2F98D728AE22L);
        return new PlanetDepth(Caves.of(Style.values()[r.nextInt(Style.values().length)], r.nextDouble()), List.of());
    }
}
