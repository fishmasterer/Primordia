package dev.primordia.core.voyage.ship;

import java.util.Locale;
import java.util.Optional;

/**
 * How a maker fits out the inside of what it builds ({@code "inside"} in a module's file): its walls, floors, lights, windows and
 * furniture. What names none is fitted as the ship's cockpit is, so that a ship of one maker is of one piece.
 */
public enum Inside {
    /** The yard's own cream and charcoal. */
    PLAIN,
    /** Steel floors, pale equipment walls, bundled pipes overhead, dark red. */
    IRON,
    /** White quilted walls, many small lockers, a navy floor, round hatches. */
    DOME,
    /** The rooms of Iron on a white floor, with tan seats and windows like a lattice. */
    PARLOUR,
    /** White floors with dark grilles between dark ribs, pale smooth cockpits, red chairs. */
    LANTERN,
    /** The rooms of Lantern in grey and black, with amber posts and orange seats. */
    WORKS;

    public final String id = name().toLowerCase(Locale.ROOT);

    public static Optional<Inside> byId(String id) {
        for (Inside i : values()) if (i.id.equals(id)) return Optional.of(i);
        return Optional.empty();
    }

    /** What is fixed to a wall or hangs from a ceiling. It takes no room: what players place goes before it as before a bare wall. */
    public enum Detail {
        NONE,
        /** A door to the ship's hold, but in a ship of plain parts, which shows none. */
        LOCKER,
        PIPES,
        /** A shelf of the crew's things, and a framed picture: where a room has nothing to tell. For looks. */
        SHELF, PICTURE,
        /** The wall screens, two blocks wide, each once in a ship and in the room it is about ({@link #live}). */
        OUTSIDE, CARGO, JOURNEY,
        /** A panel that burst as a hit knocked power out of a system. No room is drawn with one: it comes and goes ({@link Bursts}). */
        BURST,
        /** The rim of a hatch on the block beside it: on its right as one looks at the wall from its room, or on its left. */
        RIM_RIGHT, RIM_LEFT;

        public final String id = name().toLowerCase(Locale.ROOT);

        /** Whether it is a screen that shows something. */
        public boolean live() {
            return this == OUTSIDE || this == CARGO || this == JOURNEY;
        }
    }

    /**
     * How one block of the shell looks.
     *
     * @param style  a wall's side to the room it was drawn for, a deck's top
     * @param other  a wall's other side, a deck's underside
     * @param facing where the first side of a wall or a window looks, or along what a ceiling's pipes run
     * @param pane   which part of a window it is: from the right as seen from the room, 0 to 2, and 3 more for each block up
     * @param zone   what the room over a deck is for; {@link Zone#NONE} for all else, and for a roof
     */
    public record Look(Inside style, Inside other, Detail detail, Side facing, int pane, Zone zone) {
        Look(Inside style, Inside other, Detail detail, Side facing, int pane) {
            this(style, other, detail, facing, pane, Zone.NONE);
        }

        Look with(Inside other) {
            return new Look(style, other, detail, facing, pane, zone);
        }
    }
}
