package dev.primordia.core.voyage.ship;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The line a player reads while looking at a piece of a ship's rooms: its name, and what Use does there. Only the pieces
 * that answer to Use have one; walls, decks, lamps and the like stay quiet. Pure, so the list and its words are tested.
 */
public final class PieceHints {
    private PieceHints() {}

    /** Every block of a ship's shell is named {@code ship_} and then its piece. */
    private static final String BLOCK = "ship_";

    /** The pieces that have a line. */
    private static final Set<Rooms.Piece> SPOKEN = EnumSet.of(Rooms.Piece.DOOR, Rooms.Piece.DISPLAY, Rooms.Piece.HELM, Rooms.Piece.DASH,
            Rooms.Piece.SEAT, Rooms.Piece.CONSOLE, Rooms.Piece.BAY, Rooms.Piece.HATCH, Rooms.Piece.NEST, Rooms.Piece.BUNK, Rooms.Piece.LARDER,
            Rooms.Piece.STOVE, Rooms.Piece.BENCH, Rooms.Piece.GUN_DESK,
            Rooms.Piece.MEDIC, Rooms.Piece.ENGINE_BOARD, Rooms.Piece.STUDY_BENCH, Rooms.Piece.CHART_TABLE, Rooms.Piece.PLANTER,
            Rooms.Piece.CABINET, Rooms.Piece.TABLE, Rooms.Piece.COUNTER, Rooms.Piece.COUCH);

    /** The pieces a Ship Seat can stand before: it does what they do, so it reads as they do. */
    private static final Set<Rooms.Piece> SEATED = EnumSet.of(Rooms.Piece.HELM, Rooms.Piece.DASH, Rooms.Piece.CONSOLE);

    public static Set<Rooms.Piece> spoken() {
        return SPOKEN;
    }

    public static boolean has(Rooms.Piece piece) {
        return piece != null && SPOKEN.contains(piece);
    }

    /** The piece a block is, by the path of its id ({@code ship_helm}), if it is one with a line. */
    public static Optional<Rooms.Piece> piece(String block) {
        if (block == null || !block.startsWith(BLOCK)) return Optional.empty();
        String name = block.substring(BLOCK.length()).toUpperCase(Locale.ROOT);
        for (Rooms.Piece p : SPOKEN) if (p.name().equals(name)) return Optional.of(p);
        return Optional.empty();
    }

    /** The path of the id of a piece's block. */
    public static String block(Rooms.Piece piece) {
        return BLOCK + piece.name().toLowerCase(Locale.ROOT);
    }

    /**
     * What a looked-at piece reads as: itself, but a Ship Seat reads as the dashboard it stands before, because using the seat
     * does what using that does.
     *
     * @param before the piece the seat faces, or null where there is none
     */
    public static Rooms.Piece reads(Rooms.Piece looked, Rooms.Piece before) {
        return looked == Rooms.Piece.SEAT && before != null && SEATED.contains(before) ? before : looked;
    }

    /** The key of what Use does at what is fixed to a wall, if it does anything. A ship of plain parts shows no lockers, so it has none. */
    public static Optional<String> use(Inside style, Inside.Detail fixed) {
        return switch (fixed) {
            case LOCKER -> style == Inside.PLAIN ? Optional.empty() : Optional.of("primordia.ui.voyage.look.cabinet");
            case CARGO -> Optional.of("primordia.ui.voyage.look.bay");
            case OUTSIDE -> Optional.of("primordia.ui.voyage.look.display");
            case BURST -> Optional.of("primordia.ui.voyage.look.burst");
            default -> Optional.empty();
        };
    }

    /** The key of what Use does at a piece. Its text takes one thing: the name of the Use key. */
    public static String use(Rooms.Piece piece) {
        return "primordia.ui.voyage.look." + piece.name().toLowerCase(Locale.ROOT);
    }
}
