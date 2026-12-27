package dev.primordia.core.civ.war;

import java.util.UUID;

/**
 * Troops that are out with a leader (docs/squads.md, "On the march"): who leads them, who they are, and where. Nobody in it
 * stands in the world but one banner bearer, and that one only while somebody is near. Immutable; its rules are
 * {@link PartyRules} and {@link RosterRules}.
 *
 * @param town   the town that pays them, and where they go when they are sent home
 * @param dim    the dimension it is in, which it never leaves by itself
 * @param food   what it carries to eat
 * @param hungry dawns in a row it had too little
 * @param spirit what recent events did to its morale: fights, and dawns without pay or food; it wears off
 * @param captives beaten foes it takes along, who are none of its troops
 */
public record Party(UUID id, UUID town, Leader leader, Roster roster, State state, String dim, double x, double z, int food, int hungry, double spirit, Captives captives) {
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
        /** Back to its town, whose garrison takes them in. */
        HOME;

        /** The state a saved id names; one nobody knows goes home. */
        public static State byId(String id) {
            for (State s : values()) if (s.name().equalsIgnoreCase(id)) return s;
            return HOME;
        }
    }

    public Party {
        food = Math.max(0, food);
        hungry = Math.max(0, hungry);
    }

    public Party with(State s) {
        return new Party(id, town, leader, roster, s, dim, x, z, food, hungry, spirit, captives);
    }

    public Party at(double nx, double nz) {
        return nx == x && nz == z ? this : new Party(id, town, leader, roster, state, dim, nx, nz, food, hungry, spirit, captives);
    }

    public Party with(Roster r) {
        return new Party(id, town, leader, r, state, dim, x, z, food, hungry, spirit, captives);
    }

    public Party withFood(int points, int days) {
        return new Party(id, town, leader, roster, state, dim, x, z, points, days, spirit, captives);
    }

    public Party withSpirit(double n) {
        return new Party(id, town, leader, roster, state, dim, x, z, food, hungry, n, captives);
    }

    public Party with(Captives c) {
        return new Party(id, town, leader, roster, state, dim, x, z, food, hungry, spirit, c);
    }

    /** Everyone who eats of what it carries. */
    public int mouths() {
        return roster.size() + captives.size();
    }

    public double from(double ox, double oz) {
        return Math.hypot(ox - x, oz - z);
    }
}
