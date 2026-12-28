package dev.primordia.core.civ.war;

import dev.primordia.core.civ.vehicle.VehicleMesh.Piece;
import dev.primordia.core.civ.vehicle.VehicleMesh.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * A siege ladder as a thing of its own: its foot on the ground a few blocks before the wall, its top on the wall's edge. It is swung up from
 * lying on the ground, and tips back over its foot when it is pushed off. Pitches are in radians from upright, away from the wall.
 *
 * <p>Everything is measured from its foot: {@code out} away from the wall and {@code up}. The wall's face is {@code lean} + 0.5 before the foot.
 */
public final class LadderLean {
    private LadderLean() {}

    /** The farthest its foot stands from the block against the wall, and how many blocks it goes up for each of them. */
    public static final int LEAN_MOST = 5;
    public static final double STEEP = 3;
    /** Ticks it takes to be swung up, and flat on the ground. */
    public static final int RAISE = 50;
    public static final double FLAT = Math.PI / 2;
    /** How far past the wall's edge it reaches, and how far in front of it somebody on it is. */
    private static final double PAST = 1, BEFORE = 0.35;
    /** The start of a fall, and how it gains speed, a tick. */
    private static final double SHOVE = 0.012, FALLS = 0.0065;

    /** How far out the foot of one that goes up {@code rise} blocks is best. */
    public static int lean(int rise) {
        return Math.max(1, Math.min(LEAN_MOST, (int) Math.round(rise / STEEP)));
    }

    /** Its pitch against the wall: below 0, as its top is nearer to the wall than its foot. */
    public static double against(int rise, int lean) {
        return -Math.atan2(lean + 0.5, rise);
    }

    public static double length(int rise, int lean) {
        return Math.hypot(rise, lean + 0.5) + PAST;
    }

    /** One rung's block: how many blocks nearer to the wall than the foot's, how high, and how far into its block the ladder is, in quarters from the wall's side. */
    public record Rung(int in, int up, int depth) {}

    /** The rungs up to the wall's edge, the lowest first, and one over it with nothing to run into. */
    public static List<Rung> rungs(int rise, int lean) {
        List<Rung> out = new ArrayList<>();
        for (int i = 0; i < rise; i++) {
            double x = (lean + 0.5) * (1 - (i + 0.5) / rise);
            int cell = Math.min(lean, (int) x);
            out.add(new Rung(lean - cell, i, Math.max(0, Math.min(3, (int) Math.round((x - cell) * 4 - 0.5)))));
        }
        return out;
    }

    /** How far out from its foot, and how high, somebody is who has climbed {@code up} blocks of its height on one that stands at {@code pitch}. */
    public static double[] on(double up, int rise, int lean, double pitch) {
        double along = up / Math.cos(against(rise, lean));
        return new double[]{Math.sin(pitch) * along + BEFORE * Math.cos(pitch), Math.max(0, Math.cos(pitch) * along - BEFORE * Math.sin(Math.max(0, pitch)))};
    }

    /** Its pitch {@code ticks} after it was lying on the ground: slowly at first, and it comes to rest gently. */
    public static double rising(int ticks, double against) {
        double t = Math.max(0, Math.min(1, ticks / (double) RAISE)), ease = t * t * (3 - 2 * t);
        return FLAT + (against - FLAT) * ease;
    }

    /** Its pitch as a guard pushes: further and further from the wall, and back, until {@code share} is 1. */
    public static double pushed(double against, double share, long tick) {
        return against + Math.max(0, Math.min(1, share)) * (0.06 + 0.05 * Math.sin(tick * 0.45));
    }

    /** One tick of its fall: its new pitch and speed. It ends at {@link #FLAT}. */
    public static double[] fall(double pitch, double speed) {
        double v = Math.max(speed, SHOVE) + FALLS * Math.sin(Math.max(0, Math.min(FLAT, pitch)));
        return new double[]{Math.min(FLAT, pitch + v), v};
    }

    /** Its boxes along +y from its foot, with its climbers' side to +z. */
    public static List<Piece> pieces(double length) {
        List<Piece> p = new ArrayList<>();
        for (int s = -1; s <= 1; s += 2) p.add(new Piece(s * 0.42, length / 2, 0, 0.06, length / 2, 0.075, Role.DARK_WOOD));
        for (double y = 0.35; y < length - 0.1; y += 0.5) p.add(new Piece(0, y, 0, 0.42, 0.04, 0.04, Role.WOOD));
        // Ropes hold the ends together, and hooks go over the wall.
        for (double y : new double[]{0.6, length - 1.2}) for (int s = -1; s <= 1; s += 2) p.add(new Piece(s * 0.42, y, 0, 0.085, 0.07, 0.095, Role.ROPE));
        for (int s = -1; s <= 1; s += 2) p.add(new Piece(s * 0.42, length - 0.06, -0.12, 0.05, 0.05, 0.2, Role.IRON));
        return p;
    }
}
