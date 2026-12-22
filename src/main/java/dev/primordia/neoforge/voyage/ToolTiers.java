package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Ranks;
import net.minecraft.server.level.ServerPlayer;

/** Which ship tools a pilot's rank opens ({@link Ranks}). Ask before a tool is crafted or fitted, never before it is used. */
public final class ToolTiers {
    private ToolTiers() {}

    /** @param tool the ship part's id; one the ranks don't know is open to everyone */
    public static boolean allowed(ServerPlayer p, String tool) {
        return Ranks.allowsTool(Deeds.rank(p), tool);
    }
}
