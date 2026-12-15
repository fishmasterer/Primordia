package dev.primordia.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.UUID;

/** Nest raids. */
public abstract class RaidEvent extends Event {
    private final UUID owner;
    private final BlockPos nest;
    private final String species;

    protected RaidEvent(UUID owner, BlockPos nest, String species) {
        this.owner = owner;
        this.nest = nest;
        this.species = species;
    }

    /** The player whose Nest is raided. */
    public UUID getOwner() { return owner; }

    public BlockPos getNest() { return nest; }

    /** The raiding species' id (as the species registry and reputation use it). */
    public String getSpecies() { return species; }

    /** A raid is about to be announced. Cancel to stop it (it doesn't count as tonight's raid either way). */
    public static final class Start extends RaidEvent implements ICancellableEvent {
        private final ServerPlayer player;

        public Start(ServerPlayer player, BlockPos nest, String species) {
            super(player.getUUID(), nest, species);
            this.player = player;
        }

        public ServerPlayer getPlayer() { return player; }
    }

    /** A raid is over. {@code outcome} is one of DEFENDED, CALMED, FOOD_TAKEN, GAVE_UP, CALLED_OFF. */
    public static final class End extends RaidEvent {
        private final String outcome;

        public End(UUID owner, BlockPos nest, String species, String outcome) {
            super(owner, nest, species);
            this.outcome = outcome;
        }

        public String getOutcome() { return outcome; }
    }
}
