package dev.primordia.neoforge.voyage;

import net.minecraft.server.level.ServerPlayer;

/**
 * Whether a player has earned a belt tool. Every use asks this ({@link ShipTools}).
 *
 * <p>HOOK for the ranks track (F): answer from the player's badges and rank here. Until then every tool is open.
 */
public final class ToolTiers {
    private ToolTiers() {}

    /** {@code toolId} is the {@code ShipPart}'s id. */
    public static boolean allowed(ServerPlayer player, String toolId) {
        return true;
    }
}
