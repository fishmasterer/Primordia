package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Squads that are out together (docs/squads.md, "On the march"): who leads them, which squads they are, and where. Nobody
 * in it stands in the world but one banner bearer, and that one only while somebody is near. Immutable; its rules are {@link PartyRules}.
 *
 * @param town   whose squads they are
 * @param squads by their ids, never more than {@link PartyRules#MOST}
 * @param dim    the dimension it is in, which it never leaves by itself
 */
public record Party(UUID id, UUID town, Leader leader, List<UUID> squads, State state, String dim, double x, double z) {
    /** A player, or a befriended creature that commands in its own right. */
    public record Leader(Kind kind, UUID id) {
        public enum Kind { PLAYER, COMPANION }

        public static Leader player(UUID id) {
            return new Leader(Kind.PLAYER, id);
        }
    }

    public enum State {
        /** After its leader. */
        MARCH,
        /** Where it was told to stay. */
        CAMP,
        /** Back to its town, where its squads serve again. */
        HOME;

        /** The state a saved id names; one nobody knows goes home. */
        public static State byId(String id) {
            for (State s : values()) if (s.name().equalsIgnoreCase(id)) return s;
            return HOME;
        }
    }

    public Party {
        squads = List.copyOf(squads);
    }

    public Party with(State s) {
        return new Party(id, town, leader, squads, s, dim, x, z);
    }

    public Party at(double nx, double nz) {
        return nx == x && nz == z ? this : new Party(id, town, leader, squads, state, dim, nx, nz);
    }

    public Party with(UUID squad) {
        if (squads.contains(squad)) return this;
        List<UUID> all = new ArrayList<>(squads);
        all.add(squad);
        return new Party(id, town, leader, all, state, dim, x, z);
    }

    public Party without(UUID squad) {
        return new Party(id, town, leader, squads.stream().filter(s -> !s.equals(squad)).toList(), state, dim, x, z);
    }

    public double from(double ox, double oz) {
        return Math.hypot(ox - x, oz - z);
    }
}
