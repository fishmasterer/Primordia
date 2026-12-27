package dev.primordia.core.field;

import java.util.ArrayList;
import java.util.List;

/** The numbers of a trip to a battlefield (docs/battlefields.md). Spots are in blocks from the field's middle, times in ticks. */
public final class FieldRules {
    private FieldRules() {}

    /** Each square of the map this wide has one battlefield of its own. */
    public static final int SQUARE = 256;
    /** How far apart battlefields lie in their world, middle to middle. */
    public static final int APART = 2048;
    /** How long armies have to form up before the horn. */
    public static final int DEPLOY = 1200;
    /** How long someone in mid-air gets to land before they are brought all the same. */
    public static final int LANDING = 60;
    /** How long someone may stay past the edge before they have left. */
    public static final int OUTSIDE = 600;
    /** How long an empty battle world stays open. */
    public static final int GRACE = 600;
    /** How many battle worlds may be open at once. */
    public static final int WORLDS = 2;
    /** Past this far from the middle there is nothing to see, and whoever gets there has left. */
    public static final int FAR = 480;
    /** How long a battlefield may take to make before it is given up, in milliseconds: it is made on other threads, which don't keep to ticks. */
    public static final long PATIENCE = 120_000;
    /** How far apart the banners along the edge stand. */
    public static final int BANNERS = 16;
    /** The same for those round a zone. */
    public static final int RIM = 8;

    /** The square of the map a block is in, along either way. */
    public static int square(int block) {
        return Math.floorDiv(block, SQUARE);
    }

    /** Which battlefield of its world a block belongs to: {@code -1} for none. They lie in a row along x. */
    public static int slot(int blockX, int blockZ) {
        int slot = Math.floorDiv(blockX + APART / 2, APART);
        return slot < 0 || blockZ < -APART / 2 || blockZ >= APART / 2 ? -1 : slot;
    }

    /** The middle of a battlefield, along x. Along z it is 0. */
    public static int middle(int slot) {
        return slot * APART;
    }

    /** Whether a spot is inside a side's deployment zone, or within {@code spare} of it. */
    public static boolean inZone(FieldSide side, FieldSize size, double x, double z, double spare) {
        double out = x * side.x + z * side.z - size.between / 2.0, along = x * side.z + z * side.x;
        return out >= -spare && out <= FieldSize.ZONE_DEEP + spare && Math.abs(along) <= FieldSize.ZONE_HALF + spare;
    }

    /** The nearest spot inside a side's zone, a block in from its rim. */
    public static double[] intoZone(FieldSide side, FieldSize size, double x, double z) {
        double from = size.between / 2.0, out = clamp(x * side.x + z * side.z, from + 1, from + FieldSize.ZONE_DEEP - 1);
        double along = clamp(x * side.z + z * side.x, 1 - FieldSize.ZONE_HALF, FieldSize.ZONE_HALF - 1);
        return new double[]{side.x * out + side.z * along, side.z * out + side.x * along};
    }

    /** Where banners round a side's zone stand: at its corners and evenly along its rim between them, {@link #RIM} blocks apart or a little less. */
    public static List<double[]> rim(FieldSide side, FieldSize size) {
        double near = size.between / 2.0, far = near + FieldSize.ZONE_DEEP;
        double[][] corners = {{near, -FieldSize.ZONE_HALF}, {near, FieldSize.ZONE_HALF}, {far, FieldSize.ZONE_HALF}, {far, -FieldSize.ZONE_HALF}};
        List<double[]> spots = new ArrayList<>();
        for (int c = 0; c < 4; c++) {
            double[] a = corners[c], b = corners[(c + 1) % 4];
            int n = (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / RIM);
            for (int i = 0; i < n; i++) {
                double out = a[0] + (b[0] - a[0]) * i / n, along = a[1] + (b[1] - a[1]) * i / n;
                spots.add(new double[]{Math.round(side.x * out + side.z * along), Math.round(side.z * out + side.x * along)});
            }
        }
        return spots;
    }

    /** Where the {@code n}th to arrive at a side stands: side by side along the middle of the zone. */
    public static double[] arrival(FieldSide side, FieldSize size, int n) {
        double out = size.between / 2.0 + FieldSize.ZONE_DEEP / 2.0 + 3 * (n / 9), along = (n % 9 + 1) / 2 * 3 * (n % 2 == 0 ? 1 : -1);
        return intoZone(side, size, side.x * out + side.z * along, side.z * out + side.x * along);
    }

    /** Which way someone on a side looks to face the other, as the game counts turns: 0 is south, 90 west. */
    public static float facing(FieldSide side) {
        return switch (side) {
            case NORTH -> 0;
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> -90;
        };
    }

    private static double clamp(double v, double least, double most) {
        return Math.max(least, Math.min(most, v));
    }
}
