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
 * @param shape    limb joints, stretch and free rotation; {@link PartShape#DEFAULT} for none
 */
public record PartPlacement(String partId, double seg, double angleDeg, Vec3 offset, double scale, boolean mirror, PartShape shape) {
    public PartPlacement {
        if (shape == null) shape = PartShape.DEFAULT;
    }

    /** An unsculpted placement. */
    public PartPlacement(String partId, double seg, double angleDeg, Vec3 offset, double scale, boolean mirror) {
        this(partId, seg, angleDeg, offset, scale, mirror, PartShape.DEFAULT);
    }

    /** How many instances this placement puts on the body. */
    public int instances() { return mirror ? 2 : 1; }

    /** Reach multiplier for limbs: the part's reach is {@code def.reach() * scale * shape.length}. */
    public double reachScale() { return scale * shape.length(); }

    public PartPlacement withShape(PartShape s) {
        return new PartPlacement(partId, seg, angleDeg, offset, scale, mirror, s);
    }
}
