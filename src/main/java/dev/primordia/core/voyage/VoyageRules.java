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

    /** With nobody at the helm a ship sinks to the ground this fast (blocks a tick), and never falls hard. */
    public static final double SETTLE = 0.12;
    /** The ship stops climbing this far below the top of the world. The galaxy map opens on the way there. */
    public static final int CEILING_MARGIN = 8;

    /** The highest a ship climbs, given the top of the world. */
    public static int ceiling(int maxBuildHeight) {
        return maxBuildHeight - CEILING_MARGIN;
    }
}
