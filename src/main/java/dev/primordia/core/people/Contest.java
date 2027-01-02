package dev.primordia.core.people;

import java.util.Locale;
import java.util.Optional;

/**
 * What a people respects: the trial its way of life would put a stranger to ({@code docs/peoples.md}).
 * Its cities hold it in their colosseum, and its lords can be challenged to it ({@code core.contest.TrialRules}).
 */
public enum Contest {
    FIGHT, STAND, LONG_BOUT, AIR_COURSE, HUNT, SEA_RACE, DIG,
    /** Nothing but a good price. */
    NONE;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<Contest> byId(String id) {
        for (Contest c : values()) if (c.id().equals(id)) return Optional.of(c);
        return Optional.empty();
    }
}
