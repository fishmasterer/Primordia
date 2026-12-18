package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * Voyage's first rules (space-stage-plan.md sections 6, 9 and 11): who may place a Launch Pad and so enter the stage,
 * and how a ship flies. Pure; the game side is {@code neoforge.voyage}.
 */
public final class VoyageRules {
    private VoyageRules() {}

    /** Why a Launch Pad can't be placed here. */
    public enum PadRefusal {
        /** A pad belongs to a town: found or join one. */
        NO_TOWN,
        /** Your town's star hasn't fallen yet (the Unity Spire's last banner brings it). */
        NO_STAR,
        /** It goes inside your own town's land. */
        NOT_TOWN_LAND,
        /** The town has a pad already. Break that one first. */
        HAS_PAD
    }

    /**
     * Whether a player may place their town's Launch Pad.
     *
     * @param inTown      they belong to a town
     * @param starFell    their town's star has fallen (Civilization is done for it)
     * @param townLand    the spot is on their town's claimed land
     * @param townHasPad  their town already has a pad somewhere else
     */
    public static Optional<PadRefusal> padRefusal(boolean inTown, boolean starFell, boolean townLand, boolean townHasPad) {
        if (!inTown) return Optional.of(PadRefusal.NO_TOWN);
        if (!starFell) return Optional.of(PadRefusal.NO_STAR);
        if (!townLand) return Optional.of(PadRefusal.NOT_TOWN_LAND);
        if (townHasPad) return Optional.of(PadRefusal.HAS_PAD);
        return Optional.empty();
    }

    // ---- flight ---------------------------------------------------------------------------------------------

    /** How quickly the ship reaches the speed asked for: this share of the gap each tick. */
    public static final double ACCEL = 0.08;
    /** Backing up is this share of full speed. */
    public static final double REVERSE = 0.3;
    /** Holding jump climbs at this share of full speed on top of where you are looking. */
    public static final double CLIMB = 0.5;
    /** With nobody at the helm a ship sinks to the ground this fast (blocks a tick), and never falls hard. */
    public static final double SETTLE = 0.12;
    /** The ship stops climbing this far below the top of the world. In the next release the star chart opens here. */
    public static final int CEILING_MARGIN = 8;

    /**
     * The velocity the pilot asks for, in blocks a tick: forward goes where they look (pitch included), back drifts
     * backwards on the level, jump climbs, nothing at all hovers. Like an aircraft that can stop in the air.
     *
     * @param forward  the pilot's forward input: above 0 forward, below 0 back
     * @param climb    whether they hold jump
     * @param yawDeg   their look yaw, Minecraft degrees (0 is south, +z)
     * @param pitchDeg their look pitch, Minecraft degrees (positive looks down)
     * @param perTick  the hull's full speed in blocks a tick
     */
    public static double[] wanted(double forward, boolean climb, float yawDeg, float pitchDeg, double perTick) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        double x = 0, y = 0, z = 0;
        if (forward > 0) {
            double flat = Math.cos(pitch);
            x = -Math.sin(yaw) * flat * perTick;
            z = Math.cos(yaw) * flat * perTick;
            y = -Math.sin(pitch) * perTick;
        } else if (forward < 0) {
            x = Math.sin(yaw) * perTick * REVERSE;
            z = -Math.cos(yaw) * perTick * REVERSE;
        }
        if (climb) y = Math.max(y, 0) + perTick * CLIMB;
        return new double[]{x, y, z};
    }

    /** One tick of easing from the current velocity toward the wanted one. */
    public static double[] ease(double[] now, double[] wanted) {
        return new double[]{now[0] + (wanted[0] - now[0]) * ACCEL, now[1] + (wanted[1] - now[1]) * ACCEL, now[2] + (wanted[2] - now[2]) * ACCEL};
    }

    /** The highest a ship climbs, given the top of the world. */
    public static int ceiling(int maxBuildHeight) {
        return maxBuildHeight - CEILING_MARGIN;
    }

    /** Blocks a tick from blocks a second. */
    public static double perTick(Hull h) {
        return h.speed / 20.0;
    }

    /** A design's full speed in blocks a tick, with its parts. */
    public static double perTick(ShipDesign d) {
        return ShipRules.stats(d).perTick();
    }
}
