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
 * @param home   the plot of the town's House it lives in ({@code CityPlan.Plot#key}), or "" with none of its own
 * @param newcomer whether it came to live in the town by itself, and was neither hatched by the chief nor befriended
 */
public record TribeMember(UUID id, Kind kind, String role, long joined, String home, boolean newcomer) {
    public enum Kind { KIN, COMPANION }

    public TribeMember {
        if (role == null || role.isBlank()) role = "idle";
        if (home == null) home = "";
    }

    public TribeMember(UUID id, Kind kind, String role, long joined) {
        this(id, kind, role, joined, "", false);
    }

    /** Whether the player knows this one by name: hatched by them or befriended. Only these are given a job. */
    public boolean known() {
        return !newcomer;
    }

    public TribeMember withHome(String plot) {
        return new TribeMember(id, kind, role, joined, plot, newcomer);
    }

    public TribeMember withKind(Kind k) {
        return new TribeMember(id, k, role, joined, home, newcomer);
    }

    public boolean kin() {
        return kind == Kind.KIN;
    }

    public TribeMember withRole(String r) {
        return new TribeMember(id, kind, r, joined, home, newcomer);
    }
}
