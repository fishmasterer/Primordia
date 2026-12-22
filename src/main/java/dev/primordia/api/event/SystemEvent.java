package dev.primordia.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * A player arrived in, or left, the space round a star: up from a planet, by a warp or through a black hole. Posted on
 * the server thread for each player, aboard a ship or not. Flying from one planet to another of the same star is
 * neither; landing on one leaves.
 */
public abstract class SystemEvent extends PlayerEvent {
    private final int star;

    protected SystemEvent(ServerPlayer player, int star) {
        super(player);
        this.star = star;
    }

    public ServerPlayer getServerPlayer() { return (ServerPlayer) getEntity(); }

    /** The star's address in the galaxy ({@code core.galaxy.Star}). */
    public int getStar() { return star; }

    public static final class Arrived extends SystemEvent {
        public Arrived(ServerPlayer player, int star) { super(player, star); }
    }

    /** They may have logged out, died, landed or gone to another star; ask the player where they are now. */
    public static final class Left extends SystemEvent {
        public Left(ServerPlayer player, int star) { super(player, star); }
    }
}
