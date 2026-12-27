package dev.primordia.neoforge.client;

import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.network.WeaponBookPayload;

import java.util.Optional;
import java.util.UUID;

/** This player's own weapons and what they know, as the server last told. */
public final class ClientWeapons {
    private ClientWeapons() {}

    private static WeaponBook book = WeaponBook.EMPTY;
    private static int openTier;
    /** What the server last answered to something asked of it, and about which weapon. {@link #answers} counts those and {@link #changes} every update, so a screen can tell a new one. */
    private static String event = "";
    private static Optional<UUID> about = Optional.empty();
    private static int changes, answers;

    static void set(WeaponBookPayload msg) {
        book = msg.book();
        openTier = msg.openTier();
        changes++;
        if (msg.event().isEmpty() || msg.event().equals("won")) return;
        event = msg.event();
        about = msg.about();
        answers++;
    }

    static void clear() {
        book = WeaponBook.EMPTY;
        openTier = 0;
        event = "";
        about = Optional.empty();
    }

    public static WeaponBook book() { return book; }

    /** The best tier they may make; 0 before a tribe, when the Shape view isn't there. */
    public static int openTier() { return openTier; }

    public static String event() { return event; }

    public static Optional<UUID> about() { return about; }

    public static int changes() { return changes; }

    public static int answers() { return answers; }
}
