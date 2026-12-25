package dev.primordia.core.tribe;

import dev.primordia.core.work.Blueprint;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A room the chief dug or built by hand that serves as one of the tribe's huts (docs/tribe-camps.md, "Rooms as huts"),
 * as {@link dev.primordia.core.civ.HandBuilt} does for a town. The kind's marker block set down in a big enough room
 * under a roof makes it that hut, for the hut's usual food.
 *
 * <p>Its work order is only the record of where the marker stands: builders never raise or mend it, so its blueprint is
 * the marker alone.
 */
public final class HutRoom {
    private HutRoom() {}

    /** Blueprint ids of rooms start with this. */
    public static final String PREFIX = "primordia:hut_room/";
    /** Floor spots under a roof a room needs [ours]: three by three, and room to dance for a Drum Circle. */
    public static final int LEAST = 9, LEAST_DRUMS = 20;
    /** The room is what can be walked to within this many blocks of the marker, so two corners of a great hall can be two huts [ours]. */
    public static final int RADIUS = 4;

    /** Whether a room may serve as this hut. Racks and stands are furniture: they stand in any room as they are. */
    public static boolean may(HutKind k) {
        return !k.small();
    }

    public static int least(HutKind k) {
        return k == HutKind.DRUM_CIRCLE ? LEAST_DRUMS : LEAST;
    }

    /** The kind's plain marker, for the record; the block tag {@code primordia:hut_room/<kind>} lists all that count. */
    static String marker(HutKind k) {
        return switch (k) {
            case DEN -> "primordia:straw_bed";
            case LARDER -> "minecraft:composter";
            case WATCH_POST -> "minecraft:fletching_table";
            case MENDER -> "minecraft:cauldron";
            default -> "minecraft:note_block";
        };
    }

    public static String id(HutKind k) {
        return PREFIX + k.id();
    }

    public static boolean isRoom(String blueprint) {
        return blueprint != null && blueprint.startsWith(PREFIX);
    }

    public static Optional<Blueprint> blueprint(String id) {
        if (!isRoom(id)) return Optional.empty();
        return HutKind.parse(id.substring(PREFIX.length())).filter(HutRoom::may)
                .map(k -> Blueprint.of(k.title(), Map.of("M", marker(k)), List.of(List.of("M")), new int[]{0, 0, 0}));
    }

    /** What keeps a room from being this hut. */
    public enum Missing { SMALL, NO_WAY, NO_FOOD }

    /**
     * @param roofed floor spots of the room with a roof over them
     * @param way    whether the room can be walked to from the Totem
     * @param food   what the tribe has, or more than any price when the hut is paid already
     */
    public static Optional<Missing> missing(HutKind k, int roofed, boolean way, int food, int price) {
        if (roofed < least(k)) return Optional.of(Missing.SMALL);
        if (!way) return Optional.of(Missing.NO_WAY);
        if (food < price) return Optional.of(Missing.NO_FOOD);
        return Optional.empty();
    }
}
