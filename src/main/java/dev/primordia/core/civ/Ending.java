package dev.primordia.core.civ;

import java.util.Arrays;
import java.util.Optional;

/** How a town's Civilization stage came to its end. The ids are saved. */
public enum Ending {
    /** Every city was won one by one, and the leader raised the last banner. */
    EVERY_CITY("every_city"),
    /** A last act took every city that was left. */
    LAST_ACT("last_act"),
    /** Every city left was an ally, and they stand together. */
    UNION("union");

    /** Cities from which a town is shown all three side by side, itself counted: where a last act opens. */
    public static final int CHOICE = 6;

    public final String id;

    Ending(String id) { this.id = id; }

    public static Optional<Ending> byId(String id) { return Arrays.stream(values()).filter(e -> e.id.equals(id)).findFirst(); }
}
