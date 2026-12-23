package dev.primordia.core.voyage.ship;

import java.util.Locale;
import java.util.Optional;

/** What a ship module is for. Every module file names one ({@code data/<namespace>/ship_modules/*.json}, {@link ModuleVariant}). */
public enum ModuleKind {
    COCKPIT("Cockpit", true, true), CABIN("Cabin", false, false), BAY_DOOR("Bay door", true, false), HOLD("Hold", false, false),
    PEN("Specimen pen", false, false), REACTOR("Reactor", true, true), DRIVE("Star drive", true, true), ENGINE("Engine", true, false),
    CELL("Energy cell", true, false), SHIELD("Ward shield", false, true), HARDPOINT("Hardpoint", false, false),
    TOOL_MOUNT("Tool mount", false, false),
    /** A seat at the ship's power, for a friend to share it out while the pilot flies ({@link PowerRules}). */
    STATION("Engine station", false, true), GEAR("Landing gear", false, false),
    /** Joins two ships so that crews can cross. Ships from before every ship needed one still fly: only a refit asks for it. */
    COLLAR("Docking collar", true, false),
    STRUCTURE("Structure", false, false), FITTING("Fitting", false, false);

    public final String title;
    /** A ship without one doesn't fly. Landing gear is asked for by the mass it carries instead. */
    public final boolean needed;
    /** A ship has at most one. */
    public final boolean single;

    ModuleKind(String title, boolean needed, boolean single) {
        this.title = title;
        this.needed = needed;
        this.single = single;
    }

    /** Whether it has an inside: what the hull is drawn round. */
    public boolean room() {
        return switch (this) {
            case COCKPIT, CABIN, BAY_DOOR, HOLD, PEN, STATION, COLLAR -> true;
            default -> false;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ModuleKind> byId(String id) {
        for (ModuleKind k : values()) if (k.id().equals(id)) return Optional.of(k);
        return Optional.empty();
    }
}
