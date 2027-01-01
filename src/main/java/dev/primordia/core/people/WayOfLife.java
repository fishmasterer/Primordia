package dev.primordia.core.people;

import java.util.Locale;

/** How a species lives in the wild, and so how its cities are once it has grown up ({@code docs/peoples.md}). {@link People#way} works it out. */
public enum WayOfLife {
    HERD(Contest.STAND), PACK(Contest.FIGHT), STALKER(Contest.HUNT), TANK(Contest.LONG_BOUT), WING(Contest.AIR_COURSE),
    BURROWER(Contest.DIG), SCAVENGER(Contest.NONE), SCHOOL(Contest.SEA_RACE);

    public final Contest contest;

    WayOfLife(Contest contest) { this.contest = contest; }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
