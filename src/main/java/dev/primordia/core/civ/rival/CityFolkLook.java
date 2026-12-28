package dev.primordia.core.civ.rival;

import java.util.Set;

/** What a label says a city's folk are. Each has its words at {@code primordia.look.city_role.}, which {@code CivTests} checks. */
public final class CityFolkLook {
    private CityFolkLook() {}

    public static final Set<String> ROLES = Set.of("chief", "ruler", "lord", "castellan", "court", "keeper", "colosseum_keeper", "guard", "citizen", "performer", "worker");

    /** A role as a label can say it: one that has no words of its own is a citizen, never a key. */
    public static String known(String role) { return ROLES.contains(role) ? role : "citizen"; }
}
