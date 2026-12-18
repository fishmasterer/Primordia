package dev.primordia.core.genome;

/**
 * One control point on the creature's spine.
 *
 * @param t        position along the spine, 0 = tail, 1 = head
 * @param radius   body radius at this point, in blocks
 * @param pitchDeg bend of the spine at this point, in degrees (positive = up)
 * @param depth    the body's height over its width here, against the body's overall build: below 1 flat and
 *                 wide, above 1 tall and narrow, for the same girth. 1 changes nothing, so older saves look as
 *                 they did.
 */
public record SpineSegment(double t, double radius, double pitchDeg, double depth) {
    public static final double MIN_DEPTH = 0.6, MAX_DEPTH = 1.6;

    public SpineSegment {
        depth = Double.isFinite(depth) ? Math.max(MIN_DEPTH, Math.min(MAX_DEPTH, depth)) : 1;
    }

    /** A vertebra with the body's overall build. */
    public SpineSegment(double t, double radius, double pitchDeg) {
        this(t, radius, pitchDeg, 1);
    }

    public SpineSegment withT(double v) { return new SpineSegment(v, radius, pitchDeg, depth); }
    public SpineSegment withRadius(double v) { return new SpineSegment(t, v, pitchDeg, depth); }
    public SpineSegment withPitch(double v) { return new SpineSegment(t, radius, v, depth); }
    public SpineSegment withDepth(double v) { return new SpineSegment(t, radius, pitchDeg, v); }
}
