package dev.primordia.api.event;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** A player's evolution: DNA, stages and migrations. */
public abstract class PlayerProgressEvent extends PlayerEvent {
    protected PlayerProgressEvent(ServerPlayer player) {
        super(player);
    }

    public ServerPlayer getServerPlayer() { return (ServerPlayer) getEntity(); }

    /**
     * A player is about to earn DNA, before any team sharing. Change the amount, or cancel to give none.
     * {@code reason} is the text shown to the player ("hunted a Cow", "migration").
     */
    public static final class DnaGain extends PlayerProgressEvent implements ICancellableEvent {
        private final String reason;
        private int amount;

        public DnaGain(ServerPlayer player, int amount, String reason) {
            super(player);
            this.amount = amount;
            this.reason = reason;
        }

        public int getAmount() { return amount; }

        public void setAmount(int amount) { this.amount = Math.max(0, amount); }

        public String getReason() { return reason; }
    }

    /** A player finished a stage. {@code next} is the stage they're in now (the same one if it isn't built yet). */
    public static final class StageCompleted extends PlayerProgressEvent {
        private final String stage, next;

        public StageCompleted(ServerPlayer player, String stage, String next) {
            super(player);
            this.stage = stage;
            this.next = next;
        }

        public String getStage() { return stage; }

        public String getNext() { return next; }

        public boolean advanced() { return !stage.equals(next); }
    }

    /** A player finished a Nest migration at {@code nest}. */
    public static final class MigrationCompleted extends PlayerProgressEvent {
        private final BlockPos nest;
        private final int scentLevel;

        public MigrationCompleted(ServerPlayer player, BlockPos nest, int scentLevel) {
            super(player);
            this.nest = nest;
            this.scentLevel = scentLevel;
        }

        public BlockPos getNest() { return nest; }

        public int getScentLevel() { return scentLevel; }
    }
}
