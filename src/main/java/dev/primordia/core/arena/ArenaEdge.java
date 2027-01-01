package dev.primordia.core.arena;

import java.util.ArrayList;
import java.util.List;

/**
 * Where an arena's fight ends, made plain before anyone crosses it (docs/arenas.md): whoever comes near {@link ArenaPlan#RADIUS} sees
 * a curtain of light along it, at their own height, so it shows on a slope and under water as well. Pure; {@code Arenas} draws it.
 */
public final class ArenaEdge {
    private ArenaEdge() {}

    /** From how far inside the edge its curtain shows, and how far past it still. */
    public static final double SHOWS = 12, PAST = 10;
    /** From how far inside they are told what it is, once each time they come. */
    public static final double TOLD = 6;
    /** How far to each side of them it is drawn, along the edge, and how far below and above their feet. */
    public static final double WIDE = 14, BELOW = 2, ABOVE = 5;
    /** Blocks between its motes along the edge, and up. */
    public static final double STEP = 1.75, RISE = 1.4;
    /** It is drawn this often, ticks. */
    public static final int EVERY_TICKS = 10;

    /** How far inside the edge somebody here is; negative once they are past it. Places as the plan counts them. */
    public static double inside(double x, double z) {
        return ArenaPlan.RADIUS - Math.hypot(x, z);
    }

    /** Whether the curtain is drawn for somebody here. */
    public static boolean shows(double x, double z) {
        double in = inside(x, z);
        return in <= SHOWS && in >= -PAST;
    }

    /** Whether somebody here is near enough to be told what it is. */
    public static boolean told(double x, double z) {
        double in = inside(x, z);
        return in <= TOLD && in >= 0;
    }

    /**
     * The motes of the curtain for somebody here: x, y and z of each, all on the edge. {@code turn} shifts them a little from one
     * drawing to the next, so that it shimmers and is no row of posts.
     */
    public static List<double[]> motes(double x, double y, double z, int turn) {
        List<double[]> out = new ArrayList<>();
        if (!shows(x, z)) return out;
        double bearing = Math.atan2(z, x), arc = STEP / ArenaPlan.RADIUS, shift = (turn % 3) / 3.0;
        int each = (int) Math.floor(WIDE / STEP);
        for (int i = -each; i <= each; i++) {
            double a = bearing + (i + shift) * arc;
            for (double up = -BELOW + shift * RISE; up <= ABOVE; up += RISE) out.add(new double[]{Math.cos(a) * ArenaPlan.RADIUS, y + up, Math.sin(a) * ArenaPlan.RADIUS});
        }
        return out;
    }
}
