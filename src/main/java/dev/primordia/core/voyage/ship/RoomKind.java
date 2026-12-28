package dev.primordia.core.voyage.ship;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What a room aboard is for: a cabin whose module file names a {@code room} ({@code docs/ship-interiors.md}). A room
 * informs, carries, mends or seats; it never acts at a distance, and it works only when it can be walked to from the bay
 * door ({@link Rooms#walked}). Each kind is capped for each ship, so stacking rooms gives nothing.
 *
 * @param title  what it is called
 * @param cap    the most of it a ship may have
 * @param least  the smallest class of ship it goes in
 * @param bunks  the bunks it has, for crew
 * @param pieces its fixed pieces, set against its back wall from the left
 * @param does   what it does for whoever is aboard, in a few words
 */
public enum RoomKind {
    QUARTERS("Quarters", 1, ShipClass.A, 2, List.of(Rooms.Piece.NEST, Rooms.Piece.BUNK, Rooms.Piece.BUNK), "2 bunks, and you wake up here if you die near the ship"),
    BUNKS("Bunk room", 2, ShipClass.A, 2, List.of(Rooms.Piece.BUNK, Rooms.Piece.BUNK), "2 bunks for crew"),
    GALLEY("Galley", 1, ShipClass.A, 0, List.of(Rooms.Piece.LARDER, Rooms.Piece.STOVE), "food eaten aboard fills 20% more"),
    WORKSHOP("Workshop", 1, ShipClass.A, 0, List.of(Rooms.Piece.BENCH), "a crafting bench that takes from the hold, and mends the hull from its iron"),
    /** The Gunner station (parts-and-flight.md, habs): a seat at the guns, reached from inside. */
    GUNNERY("Gunnery", 1, ShipClass.A, 0, List.of(Rooms.Piece.GUN_DESK), "the gunner's seat: fires the weapons and points the turrets"),
    /** Healing aboard, out of a fight ({@link SickBay}). Never mends the hull. */
    SICK_BAY("Sick bay", 1, ShipClass.A, 0, List.of(Rooms.Piece.MEDIC), "everyone aboard mends 1 health every 2 seconds out of a fight"),
    /** Knocked-out systems mend faster, and the drive's spool and the energy are read here. Never makes energy or reach. */
    ENGINE_ROOM("Engine room", 1, ShipClass.A, 0, List.of(Rooms.Piece.ENGINE_BOARD), "knocked-out systems mend twice as fast"),
    /** Better DNA from this ship's surveys, and the study bench that reads the creatures aboard. Never surveys for you. */
    LAB("Lab", 1, ShipClass.A, 0, List.of(Rooms.Piece.STUDY_BENCH), "surveys made from this ship pay 25% more DNA"),
    /** The galaxy map on a table that everyone aboard can read. Only the pilot, at the helm, sets a course. */
    CHART_ROOM("Chart room", 1, ShipClass.A, 0, List.of(Rooms.Piece.CHART_TABLE), "the galaxy map, for everyone aboard to read"),
    /** Beds for plants from the hold, that grow by the world's own clock ({@link GrowBeds}). Four blocks of bed are three beds. */
    GREENHOUSE("Greenhouse", 1, ShipClass.A, 0, List.of(Rooms.Piece.PLANTER, Rooms.Piece.PLANTER, Rooms.Piece.PLANTER, Rooms.Piece.PLANTER), "three beds, where one plant becomes 8 in a day");

    public final String title;
    public final int cap;
    public final ShipClass least;
    public final int bunks;
    public final List<Rooms.Piece> pieces;
    public final String does;

    RoomKind(String title, int cap, ShipClass least, int bunks, List<Rooms.Piece> pieces, String does) {
        this.title = title;
        this.cap = cap;
        this.least = least;
        this.bunks = bunks;
        this.pieces = pieces;
        this.does = does;
    }

    /** Food eaten aboard a ship with a working Galley fills this share more. */
    public static final double GALLEY_FILLS = 0.20;
    /** Knocked-out pips come back this many times as fast with a working Engine room; with crew at the engine station too, the two add. */
    public static final int ENGINE_ROOM_MENDS = 2;
    /** And this many times with a Coolant Tank ({@link AddOn#COOLANT_TANK}). */
    public static final int COOLED_MENDS = 3;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<RoomKind> byId(String id) {
        for (RoomKind k : values()) if (k.id().equals(id)) return Optional.of(k);
        return Optional.empty();
    }
}
