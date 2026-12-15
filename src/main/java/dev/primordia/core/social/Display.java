package dev.primordia.core.social;

import java.util.Optional;

/** The four social displays a creature can perform to impress another. */
public enum Display {
    CALL("primordia:call", "Call"),
    DANCE("primordia:dance", "Dance"),
    FLARE("primordia:flare", "Flare"),
    GLOW("primordia:glow", "Glow");

    public final String id;
    public final String displayName;

    Display(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public static Optional<Display> of(String id) {
        for (Display d : values()) if (d.id.equals(id)) return Optional.of(d);
        return Optional.empty();
    }

    public static Optional<Display> slot(int i) {
        return i >= 0 && i < values().length ? Optional.of(values()[i]) : Optional.empty();
    }
}
