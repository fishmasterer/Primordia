package dev.primordia.core.people;

import java.util.Locale;

/** What a people respects: the trial its way of life would put a stranger to ({@code docs/peoples.md}). Only shown so far. */
public enum Contest {
    FIGHT, STAND, LONG_BOUT, AIR_COURSE, HUNT, SEA_RACE, DIG,
    /** Nothing but a good price. */
    NONE;

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
