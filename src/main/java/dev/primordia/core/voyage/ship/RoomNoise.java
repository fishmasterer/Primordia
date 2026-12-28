package dev.primordia.core.voyage.ship;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * The small sounds of a ship's rooms ({@code docs/ambience.md}): now and then something in the room you are in makes one, from
 * where it stands. Quiet and rare, as Sky wants every place to sound.
 */
public enum RoomNoise {
    PIPES(List.of(Rooms.Piece.CORE, Rooms.Piece.ENGINE_BOARD, Rooms.Piece.CONSOLE), Zone.ENGINE),
    BLIPS(List.of(Rooms.Piece.HELM, Rooms.Piece.DASH), Zone.BRIDGE),
    CHART(List.of(Rooms.Piece.CHART_TABLE), Zone.CHARTS),
    SERVO(List.of(Rooms.Piece.GUN_DESK), Zone.GUNS),
    SIMMER(List.of(Rooms.Piece.STOVE), Zone.GALLEY),
    PULSE(List.of(Rooms.Piece.MEDIC), Zone.SICK_BAY),
    GLASS(List.of(Rooms.Piece.STUDY_BENCH), Zone.LAB),
    LEAVES(List.of(Rooms.Piece.PLANTER), Zone.GREENHOUSE),
    BOARDS(List.of(Rooms.Piece.BUNK, Rooms.Piece.NEST, Rooms.Piece.COUCH), Zone.QUARTERS, Zone.BUNKS),
    /** Behind the wall of any room, and all there is to hear in a passage or a hold. */
    HULL(List.of(), Zone.values());

    /** Ticks between two of them, and how soon one comes after stepping into another room. */
    public static final int GAP_MIN = 20 * 20, GAP_MAX = 50 * 20, SOON_MIN = 3 * 20, SOON_MAX = 7 * 20;
    /** How often, of this many, it is the hull and not the room. */
    private static final int HULL_OF = 5;

    /** What makes it. It is heard from the nearest of these, and with none in reach from somewhere in the room. */
    public final List<Rooms.Piece> from;
    private final List<Zone> zones;

    RoomNoise(List<Rooms.Piece> from, Zone... zones) {
        this.from = from;
        this.zones = List.of(zones);
    }

    public String sound() {
        return "room." + name().toLowerCase(Locale.ROOT);
    }

    /** What is heard next in a room, or null for a turn of silence. The hull is never heard twice running. */
    @Nullable
    public static RoomNoise next(Zone zone, @Nullable RoomNoise last, RandomGenerator r) {
        if (zone == Zone.NONE) return null;
        RoomNoise own = Arrays.stream(values()).filter(n -> n != HULL && n.zones.contains(zone)).findFirst().orElse(null);
        if (own == null) return last == HULL ? null : HULL;
        return last != HULL && r.nextInt(HULL_OF) == 0 ? HULL : own;
    }
}
