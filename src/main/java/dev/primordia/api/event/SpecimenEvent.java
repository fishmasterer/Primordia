package dev.primordia.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;

import javax.annotation.Nullable;

import java.util.Optional;

/**
 * Creatures carried by ship. A specimen is a creature the Lift beam took aboard; it is part of the ship's record until
 * it is let out again. Posted on the server thread.
 */
public abstract class SpecimenEvent extends Event {
    private final Entity creature;
    @Nullable private final ServerPlayer player;
    @Nullable private final String planet;

    protected SpecimenEvent(Entity creature, @Nullable ServerPlayer player, @Nullable String planet) {
        this.creature = creature;
        this.player = player;
        this.planet = planet;
    }

    /** The creature: a {@code CreatureEntity}, or one of Minecraft's animals. */
    public Entity getCreature() { return creature; }

    /** Who worked the beam, or null when nobody did (a wreck, with its owner offline). */
    public Optional<ServerPlayer> getPlayer() { return Optional.ofNullable(player); }

    /** The planet this happens on, by its id, or empty at home. */
    public Optional<String> getPlanet() { return Optional.ofNullable(planet); }

    /** A creature was taken aboard. It is about to leave the world. */
    public static final class Lifted extends SpecimenEvent {
        public Lifted(Entity creature, @Nullable ServerPlayer player, @Nullable String planet) {
            super(creature, player, planet);
        }
    }

    /** A creature was let out and now lives where it stands. */
    public static final class Released extends SpecimenEvent {
        private final boolean wreck;

        public Released(Entity creature, @Nullable ServerPlayer player, @Nullable String planet, boolean wreck) {
            super(creature, player, planet);
            this.wreck = wreck;
        }

        /** Whether it got out because the ship was lost, not because someone set it down. */
        /** Always false now: ships are never destroyed, so nothing gets out of a wreck any more. */
        @Deprecated
        public boolean isWreck() { return wreck; }
    }
}
