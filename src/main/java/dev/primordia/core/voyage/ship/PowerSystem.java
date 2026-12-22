package dev.primordia.core.voyage.ship;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The five things a reactor's power is shared between, in the order the crew sees them. */
public enum PowerSystem {
    ENGINES, SHIELD, WEAPONS, TOOLS, DRIVE;

    /** Who is served first when there isn't enough for everything. */
    public static final List<PowerSystem> FIRST = List.of(ENGINES, DRIVE, SHIELD, TOOLS, WEAPONS);

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The system a module's draw counts toward, or empty for one that draws nothing. */
    public static Optional<PowerSystem> of(ModuleVariant v) {
        if (v.power() <= 0) return Optional.empty();
        return Optional.of(switch (v.kind()) {
            case ENGINE -> ENGINES;
            case SHIELD -> SHIELD;
            case HARDPOINT -> WEAPONS;
            case DRIVE -> DRIVE;
            default -> v.gives().thrust() > 0 ? ENGINES : TOOLS;
        });
    }
}
