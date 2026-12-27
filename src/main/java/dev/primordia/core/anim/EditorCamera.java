package dev.primordia.core.anim;

/**
 * The camera of the creature editor. It turns with the mouse, runs on a little when let go and eases to a stop, turns by itself
 * to show a part that was put on out of sight, and sways slowly while nothing is touched. Angles are in degrees.
 */
public final class EditorCamera {
    public static final double YAW = 210, PITCH = 12;
    static final double LOWEST = -60, HIGHEST = 80, NEAREST = 3, FARTHEST = 0.4;
    /** How fast it may run on, in degrees a second, and how much of that is left after a second. */
    static final double FASTEST = 420, RUN_ON = 0.004;
    /** Untouched this long it starts to sway, this far to each side, once round in this many seconds. */
    static final double IDLE_AFTER = 7, SWAY = 11, SWAY_TIME = 22;
    /** A part it turns to show ends up this far or less from facing the viewer. */
    static final double IN_SIGHT = 50;

    private double yaw = YAW, pitch = PITCH, zoom = 1, zoomTo = 1;
    private Vec3 focus = Vec3.ZERO, focusTo = Vec3.ZERO;
    /** Where it is turning to by itself, or NaN. */
    private double yawTo = Double.NaN, pitchTo = Double.NaN;
    private double yawRun, pitchRun, yawMoved, pitchMoved;
    private double quiet, sway, swayAt;

    public double yaw() { return yaw + sway * Math.sin(swayAt * Math.PI * 2 / SWAY_TIME); }
    public double pitch() { return pitch; }
    public double zoom() { return zoom; }
    public Vec3 focus() { return focus; }

    /** Turned by hand. */
    public void turn(double dYaw, double dPitch) {
        stir();
        yawTo = pitchTo = Double.NaN;
        yaw += dYaw;
        pitch = tilt(pitch + dPitch);
        yawMoved += dYaw;
        pitchMoved += dPitch;
    }

    /** Eases to an angle, the short way round. */
    public void turnTo(double yaw, double pitch) {
        this.yaw = yaw();
        sway = 0;
        yawRun = pitchRun = 0;
        yawTo = this.yaw + Math.IEEEremainder(yaw - this.yaw, 360);
        pitchTo = tilt(pitch);
    }

    /** Turns until something on that side of the body is in sight; does nothing if it already is. */
    public void show(Vec3 outward) {
        if (Math.hypot(outward.x(), outward.z()) < 1e-3) return;
        double facing = Math.toDegrees(Math.atan2(-outward.x(), -outward.z())), off = Math.IEEEremainder(facing - yaw(), 360);
        if (Math.abs(off) <= IN_SIGHT) return;
        turnTo(facing - Math.signum(off) * (IN_SIGHT - 5), pitch);
    }

    /** Which way over the ground the viewer is, from the creature. */
    public Vec3 viewer() { return new Vec3(-Math.sin(Math.toRadians(yaw())), 0, -Math.cos(Math.toRadians(yaw()))); }

    public void zoomBy(double factor) {
        stir();
        zoomTo = Math.max(FARTHEST, Math.min(NEAREST, zoomTo * factor));
    }

    /** Centres on a spot (from the body's middle), no farther off than {@code least}. */
    public void frame(Vec3 spot, double least) {
        focusTo = spot;
        zoomTo = Math.max(zoomTo, least);
    }

    public boolean framing(Vec3 spot) { return spot.distanceTo(focusTo) < 0.05; }

    /** Centres on the whole body again. */
    public void whole() {
        focusTo = Vec3.ZERO;
        zoomTo = 1;
    }

    public void reset() {
        whole();
        turnTo(YAW, PITCH);
    }

    /** Stops turning at once: the mouse has taken hold of something. */
    public void stop() {
        stir();
        yawRun = pitchRun = 0;
        yawTo = pitchTo = Double.NaN;
    }

    /** The player did something. */
    public void stir() { quiet = 0; }

    /**
     * @param held   the mouse holds the view
     * @param steady it must not sway: something is being dragged or walked, or the mouse is on what it could take
     */
    public void update(double dt, boolean held, boolean steady) {
        if (dt <= 0) return;
        // Closes half the gap every twentieth of a second.
        double ease = 1 - Math.pow(0.5, dt * 20);
        zoom += (zoomTo - zoom) * ease;
        focus = focus.add(focusTo.sub(focus).scale(ease));
        if (held) {
            double k = 1 - Math.pow(0.5, dt / 0.03);
            yawRun += (Math.max(-FASTEST, Math.min(FASTEST, yawMoved / dt)) - yawRun) * k;
            pitchRun += (Math.max(-FASTEST, Math.min(FASTEST, pitchMoved / dt)) - pitchRun) * k;
        } else {
            double left = Math.pow(RUN_ON, dt), run = (1 - left) / -Math.log(RUN_ON); // the same way whatever the frame rate
            yaw += yawRun * run;
            pitch = tilt(pitch + pitchRun * run);
            yawRun = settle(yawRun * left);
            pitchRun = settle(pitchRun * left);
        }
        yawMoved = pitchMoved = 0;
        if (!Double.isNaN(yawTo)) {
            double turn = 1 - Math.pow(0.5, dt * 9);
            yaw += (yawTo - yaw) * turn;
            pitch += (pitchTo - pitch) * turn;
            if (Math.abs(yawTo - yaw) < 0.05 && Math.abs(pitchTo - pitch) < 0.05) yawTo = pitchTo = Double.NaN;
        }
        if (held || steady) quiet = 0;
        else quiet += dt;
        boolean idle = quiet > IDLE_AFTER;
        if (idle && sway < 0.01) swayAt = 0;
        sway += ((idle ? SWAY : 0) - sway) * (1 - Math.pow(0.5, dt * (idle ? 0.5 : 2.5)));
        if (idle) swayAt += dt;
    }

    private static double settle(double v) { return Math.abs(v) < 0.5 ? 0 : v; }

    private static double tilt(double v) { return Math.max(LOWEST, Math.min(HIGHEST, v)); }
}
