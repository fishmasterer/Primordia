package dev.primordia.core.civ.vehicle;

import java.util.Optional;
import java.util.UUID;

/**
 * A saved vehicle design: one card in a player's garage or on a town's shelf. It is kept as the line it was saved with,
 * so one that this version of the game can't read stays as it is and can be read again by a version that knows it.
 *
 * @param name    what it is called, also where the line can't be read
 * @param code    {@link VehicleDesign#encode()}
 * @param author  the name of who saved it first, or "" for the town
 * @param by      the player who saved it first, if one did
 * @param created the world's day it was saved on, and {@code updated} the day it was last changed; 0 where nobody knows
 * @param locked  whether it can only be built, not changed or deleted
 */
public record DesignEntry(UUID id, String name, String code, String author, Optional<UUID> by, long created, long updated, boolean locked) {

    /** The design, or empty if this version of the game can't read it. */
    public Optional<VehicleDesign> design() {
        return VehicleDesign.decode(code);
    }

    /** Whether this is the same vehicle, whatever either is called. */
    public boolean same(String line) {
        return nameless(code).equals(nameless(line));
    }

    DesignEntry with(VehicleDesign d, long day) {
        return new DesignEntry(id, d.name(), d.encode(), author, by, created, day, locked);
    }

    DesignEntry locked(boolean on) {
        return new DesignEntry(id, name, code, author, by, created, updated, on);
    }

    /** Where the name stands in a line: after the layout's own mark in one built from parts, else after the first. */
    private static int nameAt(String[] line) {
        return line[0].equals("v3") ? 2 : 1;
    }

    /** The name in a design's line, which is there to read even if the rest isn't; or "" without one. */
    public static String nameIn(String line) {
        String[] f = line.split("\\|", 4);
        return f.length <= nameAt(f) ? "" : f[nameAt(f)];
    }

    private static String nameless(String line) {
        String[] f = line.split("\\|", 4);
        if (f.length > nameAt(f)) f[nameAt(f)] = "";
        return String.join("|", f);
    }
}
