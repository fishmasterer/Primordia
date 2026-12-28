package dev.primordia.core.lineage;

import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.TribeCard;

import java.util.Optional;

/**
 * The three ways through every stage (cohesion design, proposal A; docs/glossary.md). Each stage keeps its own names
 * for flavour, but a path always has the same colour and icon, the way Spore's trait cards were always green, blue
 * or red. Draw path colours and icons from here, never from a new constant.
 */
public enum Path {
    PEACEFUL(0xFF5FB04A, "path_peaceful"),
    MIDDLE(0xFF4A8FD0, "path_middle"),
    AGGRESSIVE(0xFFC8463C, "path_aggressive"),
    /** Outside the three: Landborn, Settler, or nothing earned yet. Grey, no icon. */
    NONE(0xFF9FA4A8, "");

    /** ARGB colour for text and bars. */
    public final int colour;
    /** The 9x9 icon's sprite name without the "icon_" prefix, or "" for none. */
    public final String icon;

    Path(int colour, String icon) {
        this.colour = colour;
        this.icon = icon;
    }

    public boolean hasIcon() {
        return !icon.isEmpty();
    }

    public static Path of(LineageRules.Mark mark) {
        return switch (mark) {
            case GRAZER, KINDRED, FRIENDLY, UNITER -> PEACEFUL;
            case FORAGER, ADAPTIVE, INDUSTRIOUS, BROKER -> MIDDLE;
            case STALKER, HUNTER, AGGRESSIVE, VICTOR -> AGGRESSIVE;
            case LANDBORN, SETTLER, KINDLER -> NONE;
        };
    }

    public static Path of(StageGoals.Style style) {
        return switch (style) {
            case KINDRED -> PEACEFUL;
            case ADAPTIVE -> MIDDLE;
            case HUNTER -> AGGRESSIVE;
            case NONE -> NONE;
        };
    }

    public static Path of(TribeCard card) {
        return switch (card) {
            case FRIENDLY -> PEACEFUL;
            case INDUSTRIOUS -> MIDDLE;
            case AGGRESSIVE -> AGGRESSIVE;
        };
    }

    public static Path of(TownStyle style) {
        return of(style.card);
    }

    public static Path of(HeldKind kind) {
        return switch (kind) {
            case KINDRED -> PEACEFUL;
            case PARTNER -> MIDDLE;
            case OCCUPIED -> AGGRESSIVE;
            case JOINED, CHARTERED -> NONE;
        };
    }

    /**
     * The path a display name belongs to, for screens that are sent only the name (the journal's Lineage rows, the
     * Totem's card, the Town Hall's held cities). Names are unique across the path tables, so this is exact.
     */
    public static Path ofName(String displayName) {
        return byName(displayName).orElse(NONE);
    }

    static Optional<Path> byName(String n) {
        for (var m : LineageRules.Mark.values()) if (m.displayName.equals(n)) return Optional.of(of(m));
        for (var s : StageGoals.Style.values()) if (s != StageGoals.Style.NONE && s.displayName.equals(n)) return Optional.of(of(s));
        for (var c : TribeCard.values()) if (c.displayName.equals(n)) return Optional.of(of(c));
        for (var t : TownStyle.values()) if (t.displayName.equals(n)) return Optional.of(of(t));
        for (var k : HeldKind.values()) if (k.displayName.equals(n)) return Optional.of(of(k));
        return Optional.empty();
    }
}
