package dev.primordia.neoforge.client;

import dev.primordia.core.skill.Sheet;

/** What this player has learnt, as the server last told. */
public final class ClientSkills {
    private ClientSkills() {}

    private static Sheet sheet = Sheet.NONE;

    public static Sheet sheet() { return sheet; }

    static void set(Sheet now) { sheet = now; }

    static void clear() { sheet = Sheet.NONE; }
}
