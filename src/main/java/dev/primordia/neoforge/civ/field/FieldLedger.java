package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/** Where an army that is more than its battle is written down: a player's own ({@link Own}), or a rival city's. Each thing is written as it happens. */
public interface FieldLedger {
    /** A new creature that fights as one of a unit, with its troop's numbers on. Not in the world yet. Empty if there is none to make. */
    Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit, @Nullable UUID member);

    /** Whether they have someone to tend the fallen, more of whom live then. */
    boolean healer(MinecraftServer server);

    /** One of a unit has fallen: gone for good, or hurt. */
    void fell(MinecraftServer server, FieldForce.Unit unit, @Nullable UUID member, boolean killed);

    /** What a squad has learnt, and what its foes were worth against its own army. */
    void learnt(MinecraftServer server, UUID squad, double xp, double worth);

    void fought(MinecraftServer server, Armies.Outcome how);

    /** An army that marches with a player. */
    record Own(Party party) implements FieldLedger {
        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit, @Nullable UUID member) {
            return member == null ? Optional.empty() : Armies.fighter(level, party, member);
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return Armies.healer(server, party);
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, @Nullable UUID member, boolean killed) {
            if (member != null) Armies.fell(server, party, member, killed);
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {
            Armies.learnt(server, party, squad, xp * worth);
        }

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how) {
            Armies.fought(server, party, how);
        }
    }
}
