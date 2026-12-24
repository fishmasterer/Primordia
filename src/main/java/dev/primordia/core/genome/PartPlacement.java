package dev.primordia.core.genome;

import dev.primordia.core.anim.Vec3;

/**
 * A part attached to the spine.
 *
 * @param partId   id of a {@link dev.primordia.core.part.PartDefinition}, e.g. "primordia:leg_stout"
 * @param seg      position along the spine, 0 = tail, 1 = head
 * @param angleDeg angle around the spine in degrees: 0 = top, 90 = right side, 180 = underside, 270 = left side
 * @param offset   extra offset from the attachment point, in blocks. Eyes, mouths and arms that a head or a sculpted body
 *                 gives a place are moved from it by this (x out to the side, y up, z forward); any offset at all marks
 *                 the part as {@link #inHand set by a player}
 * @param scale    uniform scale, validated to [0.5, 1.5]
 * @param mirror   if true, a copy is placed on the opposite side (angle -> 360 - angle)
 * @param shape    limb joints, stretch and free rotation; {@link PartShape#DEFAULT} for none
 */
public record PartPlacement(String partId, double seg, double angleDeg, Vec3 offset, double scale, boolean mirror, PartShape shape) {
    public PartPlacement {
        if (offset == null) offset = Vec3.ZERO;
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

    /** The offset that marks a part as set by hand without moving it. */
    public static final Vec3 IN_HAND = new Vec3(0, 1e-4, 0);

    /**
     * Whether a player has moved or sized this part from the place a head gives it. A sculpted head sizes the eyes and
     * mouth of a species to its skull; one in hand is drawn at its own size.
     */
    public boolean inHand() { return offset != null && offset.length() > 0; }

    /** Whether the offset is enough to see. */
    public boolean moved() { return offset != null && offset.length() > 1e-3; }

    public PartPlacement withOffset(Vec3 o) {
        return new PartPlacement(partId, seg, angleDeg, o, scale, mirror, shape);
    }

    public PartPlacement withShape(PartShape s) {
        return new PartPlacement(partId, seg, angleDeg, offset, scale, mirror, s);
    }
}
