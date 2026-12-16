package dev.primordia.core.tribe;

import java.util.UUID;

/**
 * One member of a tribe. Kin are the chief's own species and hatched at the Totem; companions joined from the pack or
 * Nest herd and keep their own bodies.
 *
 * @param id     the creature's entity UUID
 * @param kind   kin or companion
 * @param role   role id ({@code dev.primordia.core.sim.Roles}); "idle" until roles ship
 * @param joined order of joining, so "the newest kin" is well defined
 */
public record TribeMember(UUID id, Kind kind, String role, long joined) {
    public enum Kind { KIN, COMPANION }

    public TribeMember {
        if (role == null || role.isBlank()) role = "idle";
    }

    public boolean kin() {
        return kind == Kind.KIN;
    }

    public TribeMember withRole(String r) {
        return new TribeMember(id, kind, r, joined);
    }
}
