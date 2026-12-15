package dev.primordia.core.genome;

/**
 * Per-part sculpting on top of placement, the editor's "Shape" controls.
 *
 * <p>For legs and arms, {@code length} scales the limb's reach (so the gait and stance follow), {@code width}
 * its bone thickness, and {@code bend} how its knee or elbow bends: 0 is the default, positive bends it further
 * the usual way, negative flips the joint (a bird's backward knee). For other parts, {@code length} stretches
 * the model along its main axis (outward for spikes and fins, the span for wings) and {@code width} across it.
 * {@code pitch}, {@code yaw} and {@code roll} turn the part on its socket in degrees: pitch tips it toward the
 * head or tail, yaw spins it about its outward axis, roll leans it sideways. A mirrored copy gets yaw and roll
 * reversed so the pair stays symmetrical.
 */
public record PartShape(double length, double width, double bend, double pitch, double yaw, double roll) {
    public static final PartShape DEFAULT = new PartShape(1, 1, 0, 0, 0, 0);

    public static final double MIN_LENGTH = 0.5, MAX_LENGTH = 1.8;
    public static final double MIN_WIDTH = 0.5, MAX_WIDTH = 2.0;
    public static final double MAX_BEND = 1.0;
    public static final double MAX_TURN = 90;

    public boolean isDefault() { return equals(DEFAULT); }

    public boolean turned() { return pitch != 0 || yaw != 0 || roll != 0; }

    /** Within the limits the server accepts. */
    public boolean valid() {
        return length >= MIN_LENGTH && length <= MAX_LENGTH && width >= MIN_WIDTH && width <= MAX_WIDTH
                && Math.abs(bend) <= MAX_BEND && Math.abs(pitch) <= MAX_TURN && Math.abs(yaw) <= MAX_TURN
                && Math.abs(roll) <= MAX_TURN;
    }

    /** The same values pulled inside the limits. */
    public PartShape clamped() {
        return new PartShape(clamp(length, MIN_LENGTH, MAX_LENGTH), clamp(width, MIN_WIDTH, MAX_WIDTH),
                clamp(bend, -MAX_BEND, MAX_BEND), clamp(pitch, -MAX_TURN, MAX_TURN), clamp(yaw, -MAX_TURN, MAX_TURN),
                clamp(roll, -MAX_TURN, MAX_TURN));
    }

    public PartShape withLength(double v) { return new PartShape(v, width, bend, pitch, yaw, roll).clamped(); }
    public PartShape withWidth(double v) { return new PartShape(length, v, bend, pitch, yaw, roll).clamped(); }
    public PartShape withBend(double v) { return new PartShape(length, width, v, pitch, yaw, roll).clamped(); }
    public PartShape withPitch(double v) { return new PartShape(length, width, bend, v, yaw, roll).clamped(); }
    public PartShape withYaw(double v) { return new PartShape(length, width, bend, pitch, v, roll).clamped(); }
    public PartShape withRoll(double v) { return new PartShape(length, width, bend, pitch, yaw, v).clamped(); }

    /** The mirrored copy's shape: yaw and roll reversed. */
    public PartShape mirrored() { return new PartShape(length, width, bend, pitch, -yaw, -roll); }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
