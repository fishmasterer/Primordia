package dev.primordia.core.terrain;

/**
 * The cross-sections of the stamps ({@link TerrainScript.Kind}): how high the ground stands at a distance from a
 * stamp's centre. {@code r} is that distance as a share of the stamp's radius (0 at the centre, 1 at its edge) and
 * {@code relief} its height or depth in blocks. Every shape is 0 at and beyond its reach, so stamps join the land
 * without a seam.
 */
public final class StampShapes {
    private StampShapes() {}

    /** A crater's rim stands this share of its depth above the land. */
    public static final double CRATER_RIM = 0.28;
    /** Craters wider than this have a central peak. */
    public static final double PEAK_RADIUS = 48;

    public static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** 0 below {@code from}, 1 above {@code to}, eased between. */
    public static double step(double from, double to, double v) {
        return smooth((v - from) / (to - from));
    }

    /** The height a round stamp adds at {@code r}. */
    public static double round(TerrainScript.Kind kind, double r, double relief, double radius) {
        if (r >= kind.reach) return 0;
        return switch (kind) {
            case CRATER -> crater(r, relief, radius);
            case SPIRE -> {
                // A needle: most of the height is in the middle third, on a low flared foot.
                double core = 1 - step(0.0, 0.55, r);
                double foot = (1 - r) * (1 - r);
                yield relief * (0.82 * core * core + 0.18 * foot);
            }
            case STACK -> {
                // A stout column: a rounded head about half its radius wide, sheer sides, a low flared foot.
                double head = (1 - step(0.3, 0.72, r)) * (1 - 0.35 * r * r);
                yield relief * (0.9 * head + 0.1 * (1 - r) * (1 - r));
            }
            case MESA -> relief * (1 - step(0.78, 1.0, r));
            case DOME -> {
                double k = 1 - r * r;
                yield relief * k * k;
            }
            case PIT -> -relief * (1 - step(0.62, 1.0, r));
            case CONE -> {
                double slope = relief * (1 - r);
                // The summit bowl: a third of the cone's height deep, a fifth of its radius wide.
                double bowl = r < 0.2 ? relief * 0.34 * (1 - (r / 0.2) * (r / 0.2)) : 0;
                yield Math.min(slope, relief * 0.8) - bowl;
            }
            default -> 0;
        };
    }

    private static double crater(double r, double depth, double radius) {
        double rim = depth * CRATER_RIM;
        if (r >= 1) {
            double k = 1 - (r - 1) / (TerrainScript.Kind.CRATER.reach - 1);
            return rim * k * k;
        }
        // A flat floor that curves up ever more steeply into the wall.
        double bowl = -depth + (depth + rim) * r * r * r;
        if (radius >= PEAK_RADIUS && r < 0.2) {
            double k = 1 - r / 0.2;
            bowl += depth * 0.4 * k * k;
        }
        return bowl;
    }

    /** A zone of a stamp and how strongly a spot belongs to it: 1 in its heart, toward 0 where it thins out. */
    public record Spot(TerrainScript.Zone zone, double strength) {}

    private static Spot spot(TerrainScript.Zone zone) {
        return new Spot(zone, 1);
    }

    /** Which zone of a round stamp a spot at {@code r} is in, or {@code null} outside it. */
    public static Spot zone(TerrainScript.Kind kind, double r) {
        if (r >= kind.reach) return null;
        return switch (kind) {
            case CRATER -> r < 0.55 ? spot(TerrainScript.Zone.FLOOR) : r < 0.9 ? spot(TerrainScript.Zone.WALL) : r < 1.12 ? spot(TerrainScript.Zone.RIM)
                    : new Spot(TerrainScript.Zone.SKIRT, 1 - (r - 1.12) / (kind.reach - 1.12));
            case SPIRE -> r < 0.5 ? spot(TerrainScript.Zone.TOP) : new Spot(TerrainScript.Zone.SKIRT, 1 - (r - 0.5) / 0.5);
            case STACK -> r < 0.74 ? spot(TerrainScript.Zone.TOP) : new Spot(TerrainScript.Zone.SKIRT, 1 - (r - 0.74) / 0.26);
            case MESA -> r < 0.76 ? spot(TerrainScript.Zone.TOP) : spot(TerrainScript.Zone.SIDE);
            case DOME -> r < 0.6 ? spot(TerrainScript.Zone.TOP) : new Spot(TerrainScript.Zone.SKIRT, 1 - (r - 0.6) / 0.4);
            case PIT -> r < 0.62 ? spot(TerrainScript.Zone.FLOOR) : spot(TerrainScript.Zone.WALL);
            case CONE -> r < 0.17 ? spot(TerrainScript.Zone.FLOOR) : r < 0.3 ? spot(TerrainScript.Zone.RIM) : new Spot(TerrainScript.Zone.SIDE, 1 - (r - 0.3) / 0.7);
            default -> null;
        };
    }

    /** Which zone of a line stamp a spot is in, or {@code null} outside it. */
    public static Spot lineZone(TerrainScript.Kind kind, double across, double along) {
        if (across >= 1 || along >= 1) return null;
        double ends = 1 - step(0.7, 1.0, along);
        if (ends <= 0.15) return null;
        return switch (kind) {
            case RILLE -> across < 0.5 ? spot(TerrainScript.Zone.FLOOR) : spot(TerrainScript.Zone.WALL);
            case RIDGE -> across < 0.4 ? spot(TerrainScript.Zone.TOP) : new Spot(TerrainScript.Zone.SIDE, 1 - (across - 0.4) / 0.6);
            default -> null;
        };
    }

    /**
     * Where a bowl's fluid stands, in blocks above the land the stamp sits on (negative for below it): the bowl's
     * floor plus {@code share} of its depth.
     */
    public static double fillLevel(TerrainScript.Kind kind, double relief, double share) {
        return switch (kind) {
            case CRATER, PIT -> -relief + share * relief;
            case CONE -> relief * (0.8 - 0.34) + share * relief * 0.34;
            default -> throw new IllegalArgumentException(kind + " holds no fill");
        };
    }

    /** How far out from its centre a bowl's fluid may stand, as a share of the stamp's radius. */
    public static double fillReach(TerrainScript.Kind kind) {
        return kind == TerrainScript.Kind.CONE ? 0.24 : 1.0;
    }

    /**
     * The height a line stamp adds. {@code across} is the distance from its centre line as a share of its half-width,
     * {@code along} the distance from its middle as a share of its half-length; it thins out toward its ends.
     */
    public static double line(TerrainScript.Kind kind, double across, double along, double relief) {
        if (across >= 1 || along >= 1) return 0;
        double ends = 1 - step(0.7, 1.0, along);
        return switch (kind) {
            case RILLE -> -relief * ends * (1 - step(0.45, 1.0, across));
            case RIDGE -> {
                double k = 1 - across;
                yield relief * ends * k * k;
            }
            default -> 0;
        };
    }
}
