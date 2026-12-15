package dev.primordia.core.genome;

import dev.primordia.core.anim.Vec3;

/**
 * A part attached to the spine.
 *
 * @param partId   id of a {@link dev.primordia.core.part.PartDefinition}, e.g. "primordia:leg_stout"
 * @param seg      position along the spine, 0 = tail, 1 = head
 * @param angleDeg angle around the spine in degrees: 0 = top, 90 = right side, 180 = underside, 270 = left side
 * @param offset   extra offset from the attachment point, in blocks
 * @param scale    uniform scale, validated to [0.5, 1.5]
 * @param mirror   if true, a copy is placed on the opposite side (angle -> 360 - angle)
 */
public record PartPlacement(String partId, double seg, double angleDeg, Vec3 offset, double scale, boolean mirror) {
    /** How many instances this placement puts on the body. */
    public int instances() { return mirror ? 2 : 1; }
}
