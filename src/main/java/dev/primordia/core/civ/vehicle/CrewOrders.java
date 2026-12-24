package dev.primordia.core.civ.vehicle;

/**
 * Guards crewing a vehicle you are not driving. A whistle on the vehicle cycles the order: board and follow me, then
 * park and work it (a catapult lobs at walls in range, a ram rolls ahead and batters what it meets), then climb down.
 * Pure Java: the entity asks {@link #follow} and {@link #work} for a heading and a throttle each tick.
 */
public final class CrewOrders {
    private CrewOrders() {}

    /** How far guards are called from to board. */
    public static final double CALL_RANGE = 16;
    /** A following vehicle stops this close to its leader. */
    public static final double FOLLOW_GAP = 6;
    /** Beyond this the crew loses sight of the leader and stops. */
    public static final double LOST_RANGE = 48;
    /** Degrees a crew turns the vehicle per tick at most. */
    public static final float TURN_PER_TICK = 4f;
    /** Throttle of a ram rolling to the gate under a work order. */
    public static final double RAM_CREEP = 0.5;

    public enum Mode {
        NONE("none"), FOLLOW("follow"), WORK("work"),
        /** A city's war wagon on its sortie: no whistle gives this order. */
        SORTIE("sortie"),
        /** Sent somewhere, or parked where it was sent ({@link Errand}). */
        ERRAND("errand");

        public final String id;

        Mode(String id) {
            this.id = id;
        }

        /** The whistle's next order: board and follow, park and work, climb down. */
        public Mode next() {
            return switch (this) {
                case NONE -> FOLLOW;
                case FOLLOW -> WORK;
                case WORK, SORTIE, ERRAND -> NONE;
            };
        }

        public static Mode byId(String id) {
            for (Mode m : values()) if (m.id.equals(id)) return m;
            return NONE;
        }

        public String describe() {
            return switch (this) {
                case NONE -> "crew climbs down";
                case FOLLOW -> "crew boards and follows you";
                case WORK -> "crew parks and works it";
                case SORTIE -> "crew charges";
                case ERRAND -> "crew sets out";
            };
        }
    }

    /** A heading in degrees (Minecraft yaw) and a throttle from 0 to 1. */
    public record Steer(float yaw, double throttle) {}

    /** The yaw that faces along (dx, dz), Minecraft style (0 is +z, 90 is -x). */
    public static float yawTowards(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Signed difference to - from, in (-180, 180]. */
    public static float wrap(float deg) {
        float d = deg % 360f;
        if (d > 180f) d -= 360f;
        if (d <= -180f) d += 360f;
        return d;
    }

    /**
     * Following a leader at (dx, dz) from the vehicle: turn toward them a little each tick; drive while farther than
     * {@link #FOLLOW_GAP}, slowly while still facing away; stop when close or when the leader is lost.
     */
    public static Steer follow(double dx, double dz, float yaw) {
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist <= FOLLOW_GAP || dist > LOST_RANGE) return new Steer(yaw, 0);
        float off = wrap(yawTowards(dx, dz) - yaw);
        float turn = Math.max(-TURN_PER_TICK, Math.min(TURN_PER_TICK, off));
        double throttle = Math.abs(off) < 60 ? 1.0 : 0.3;
        return new Steer(yaw + turn, throttle);
    }

    /** Driving at a point {@code (dx, dz)} away without stopping short: turn a little each tick, slowly while facing away. */
    public static Steer charge(double dx, double dz, float yaw) {
        if (dx * dx + dz * dz < 1) return new Steer(yaw, 0);
        float off = wrap(yawTowards(dx, dz) - yaw);
        return new Steer(yaw + Math.max(-TURN_PER_TICK, Math.min(TURN_PER_TICK, off)), Math.abs(off) < 60 ? 1.0 : 0.3);
    }

    /** A work order: a ram creeps ahead until it is blocked; anything else stays parked. */
    public static Steer work(boolean ram, boolean blocked, float yaw) {
        return new Steer(yaw, ram && !blocked ? RAM_CREEP : 0);
    }
}
