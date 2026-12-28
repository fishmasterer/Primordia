package dev.primordia.core.voyage.ship;

import java.util.Locale;

/**
 * What a room aboard is for, as its floor tells: it gives the room its walls, the colour of its light and the word over its
 * doorways ({@link RoomTrim}). For looks only.
 */
public enum Zone {
    /** Nowhere: a roof, or a floor laid before rooms had this. What stands on it is drawn bare. */
    NONE("", Look.HALL),
    HALL("", Look.HALL), DOCK("DOCK", Look.STORES), BAY("BAY", Look.STORES), STORES("STORES", Look.STORES), PENS("PENS", Look.STORES),
    BRIDGE("BRIDGE", Look.BRIDGE), CHARTS("CHARTS", Look.BRIDGE), GUNS("GUNS", Look.BRIDGE),
    ENGINE("ENGINE", Look.ENGINE), WORKSHOP("WORKSHOP", Look.STORES),
    QUARTERS("QUARTERS", Look.QUARTERS), BUNKS("BUNKS", Look.BUNKS), GALLEY("GALLEY", Look.GALLEY),
    SICK_BAY("SICK BAY", Look.CLEAN), LAB("LAB", Look.CLEAN), GREENHOUSE("GREENHOUSE", Look.LEAF);

    /**
     * How rooms of one sort look. The colours are {@code 0xRRGGBB}.
     *
     * <p>{@code glow} is what its strips and lamps shine in, {@code tint} what its walls, floor and ceiling are multiplied by, so
     * that a room seen through a doorway has its own light.
     */
    public enum Look {
        HALL(0xFFE6B8, 0xFFF4E4), QUARTERS(0xFFCC80, 0xFFECD0), BUNKS(0xFFCC80, 0xFFF6E8), GALLEY(0xFFD08A, 0xFFEED6), ENGINE(0xFF6B33, 0xFFB094),
        STORES(0xFFE6B2, 0xE8F2FF), BRIDGE(0xA8E6EB, 0xE8F2FF), CLEAN(0xD8F6F0, 0xEEFFFC), LEAF(0xBFF09A, 0xE6F5D6);

        public final int glow, tint;
        public final String id = name().toLowerCase(Locale.ROOT);

        Look(int glow, int tint) {
            this.glow = glow;
            this.tint = tint;
        }
    }

    /** The word over a doorway that leads to it, or none. */
    public final String sign;
    public final Look look;
    public final String id = name().toLowerCase(Locale.ROOT);

    Zone(String sign, Look look) {
        this.sign = sign;
        this.look = look;
    }

    /** What a cell of a ship is, by its module's kind and the room that is. */
    static Zone of(ModuleKind kind, RoomKind room) {
        if (room != null) return switch (room) {
            case QUARTERS -> QUARTERS;
            case BUNKS -> BUNKS;
            case GALLEY -> GALLEY;
            case WORKSHOP -> WORKSHOP;
            case GUNNERY -> GUNS;
            case SICK_BAY -> SICK_BAY;
            case ENGINE_ROOM -> ENGINE;
            case LAB -> LAB;
            case CHART_ROOM -> CHARTS;
            case GREENHOUSE -> GREENHOUSE;
        };
        return switch (kind) {
            case COCKPIT -> BRIDGE;
            case HOLD -> STORES;
            case PEN -> PENS;
            case BAY_DOOR -> BAY;
            case COLLAR -> DOCK;
            case REACTOR, STATION -> ENGINE;
            default -> HALL;
        };
    }
}
