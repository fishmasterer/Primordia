package dev.primordia.core.civ.sheet;

import java.util.Locale;

/**
 * What a town's builders do on a day that dawns with nothing to build (docs/town-sheet.md), as the daily defaults of a
 * Bannerlord settlement: the town picks one, and every idle builder, five at most, adds a little of it.
 */
public enum StandingWork {
    /** Loyalty heads higher by this much. */
    FEAST(1),
    /** More citizens take up arms when the bell rings. */
    DRILL(1),
    /** Food into the store at dawn. */
    FIELDS(4),
    /** Credits into the fund at dawn. */
    COIN(20);

    /** The most builders who count. */
    public static final int HANDS = 5;

    /** What one builder adds. */
    public final int each;

    StandingWork(int each) {
        this.each = each;
    }

    /** What so many builders with nothing to build add. */
    public int gives(int idle) {
        return each * Math.max(0, Math.min(HANDS, idle));
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The work of this name; {@link #FIELDS}, what every town starts with, for any other. */
    public static StandingWork byId(String id) {
        for (StandingWork w : values()) if (w.id().equals(id)) return w;
        return FIELDS;
    }
}
