package dev.primordia.core.genome;

/**
 * One control point on the creature's spine.
 *
 * @param t        position along the spine, 0 = tail, 1 = head
 * @param radius   body radius at this point, in blocks
 * @param pitchDeg bend of the spine at this point, in degrees (positive = up)
 */
public record SpineSegment(double t, double radius, double pitchDeg) {}
