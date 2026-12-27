package dev.primordia.core.diorama;

/** The hour the editor's stage is lit for. */
public enum Daylight {
    DAY, DUSK, NIGHT;

    public Daylight next() {
        return values()[(ordinal() + 1) % values().length];
    }

    /** The language key of its name, after {@code primordia.ui.}. */
    public String key() {
        return "editor.light." + name().toLowerCase(java.util.Locale.ROOT);
    }
}
