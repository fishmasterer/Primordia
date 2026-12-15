package dev.primordia.api.event;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.ClaimRules;
import dev.primordia.core.claim.Claimant;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import javax.annotation.Nullable;
import java.util.UUID;

/** Land claims. */
public abstract class ClaimEvent extends Event {
    private final MinecraftServer server;
    private final ChunkRef chunk;

    protected ClaimEvent(MinecraftServer server, ChunkRef chunk) {
        this.server = server;
        this.chunk = chunk;
    }

    public MinecraftServer getServer() { return server; }

    public ChunkRef getChunk() { return chunk; }

    /** Before a free chunk is claimed. Cancel to refuse (a protection mod's area, a spawn zone). */
    public static final class Claim extends ClaimEvent implements ICancellableEvent {
        private final Claimant owner;
        @Nullable private final UUID by;

        public Claim(MinecraftServer server, ChunkRef chunk, Claimant owner, @Nullable UUID by) {
            super(server, chunk);
            this.owner = owner;
            this.by = by;
        }

        public Claimant getOwner() { return owner; }

        /** The player who made the claim, if a player did. */
        @Nullable public UUID getBy() { return by; }
    }

    /** After a chunk is released (one chunk, or every chunk of an owner that disbanded). */
    public static final class Unclaimed extends ClaimEvent {
        private final Claimant owner;

        public Unclaimed(MinecraftServer server, ChunkRef chunk, Claimant owner) {
            super(server, chunk);
            this.owner = owner;
        }

        public Claimant getOwner() { return owner; }
    }

    /**
     * Every "may this player do this here" check on claimed land, after Primordia's own answer. Call
     * {@link #setAllowed} to overrule it (a key item that opens a rival's gate, an admin tool).
     */
    public static final class Check extends ClaimEvent {
        private final UUID player;
        private final ClaimAction action;
        private final ClaimRules.Decision decision;
        private boolean allowed;

        public Check(MinecraftServer server, ChunkRef chunk, UUID player, ClaimAction action, ClaimRules.Decision decision) {
            super(server, chunk);
            this.player = player;
            this.action = action;
            this.decision = decision;
            this.allowed = decision.allowed();
        }

        public UUID getPlayer() { return player; }

        public ClaimAction getAction() { return action; }

        /** Primordia's own answer: the owner, the player's relation to them and whether the policy allows it. */
        public ClaimRules.Decision getDecision() { return decision; }

        public boolean isAllowed() { return allowed; }

        public void setAllowed(boolean allowed) { this.allowed = allowed; }
    }
}
