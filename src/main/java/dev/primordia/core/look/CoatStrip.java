package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Paint;

import java.util.List;

/**
 * A creature's own coat laid along one long level body seen from the side, as the bar over the hotbar is ({@link dev.primordia.core.body.BodyBar}):
 * the same marking it wears in the world ({@link CoatPattern}), with its marks in the same places on every bar of its.
 */
public final class CoatStrip {
    private static final double THICK = 0.27;
    private final CoatPattern marks;
    private final double length, scale;
    private double shade;

    /**
     * @param length how long the body is from the tail's tip to the neck, in dots
     * @param tall   how tall it is there, in dots
     */
    public CoatStrip(Paint paint, long seed, double length, double tall) {
        this.length = length;
        scale = 2 * THICK / tall;
        marks = CoatPattern.of(paint.pattern(), List.of(new Vec3(0, 1, 0), new Vec3(0, 1, length * scale)), THICK, 1, List.of(), seed);
    }

    /**
     * Which of the coat's colours a place takes: 0 base, 1 accent, 2 detail.
     *
     * @param from how far it is from the tail's tip, in dots
     * @param down 0 on the back's line to 1 at the belly
     */
    public int at(double from, double down) {
        double h = 1 - 2 * Math.clamp(down, 0, 1);
        shade = 0;
        boolean under = down > 0.8 && (marks == null || !marks.round()); // the pale belly most coats have
        if (marks == null) return under ? CoatPattern.ACCENT : CoatPattern.BASE;
        int kind = marks.at(new Vec3(Math.sqrt(Math.max(0, 1 - h * h)) * THICK, 1 + h * THICK, Math.clamp(from, 0, length) * scale), false);
        shade = marks.shade;
        return under ? CoatPattern.ACCENT : kind;
    }

    /** Set by {@link #at}: steps of shade on top, below 0 darker. */
    public double shade() { return shade; }
}
