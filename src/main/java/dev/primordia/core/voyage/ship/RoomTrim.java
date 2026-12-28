package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.List;

/**
 * What dresses the shell of a ship's rooms beyond its blocks: panels by what the room is for, a trough of pipes over a thin light
 * along the top of every wall, posts where a wall ends, and a beam over each doorway that says what is through it. It is worked
 * out from the blocks round a place alone, so nothing of it is a state of a block or is saved, and the ships there are have it too.
 *
 * <p>Each part is a model, {@code ship_trim_<name>}, drawn for a wall that looks north, as {@code tools/art/make_ship_trim.py} makes them.
 */
public final class RoomTrim {
    private RoomTrim() {}

    /** What stands at a place, as far as this goes. */
    public enum What {
        /** Nothing at all. */
        AIR,
        /** A player's block or a piece of furniture: a wall beside it is seen. */
        OPEN,
        /** A dashboard: seen past, but nothing is put behind it to hold on to. */
        PANEL,
        LADDER, WALL, WINDOW, DECK,
        /** A door or a hatch. */
        SHUT;

        boolean open() {
            return this == AIR || this == OPEN || this == PANEL || this == LADDER;
        }
    }

    /** The blocks round a place, counted from the corner of the ship's plot. */
    public interface View {
        What at(int x, int y, int z);

        /** What the room over a deck is for. {@link Zone#NONE} for anything but a deck. */
        Zone zone(int x, int y, int z);

        /** Whether a wall shows something of its own to a side: a screen, or a panel that burst. */
        boolean shows(int x, int y, int z, Side side);

        /** Whether what a wall has to a side leaves no room for a niche: a screen, or a locker. A panel that burst is mended soon, so it doesn't count. */
        boolean taken(int x, int y, int z, Side side);

        /** Whether the block of a wall at eye height has a locker to a side, which is drawn over it and the one below. */
        default boolean locker(int x, int y, int z, Side side) {
            return false;
        }

        /** The Greenhouse's bed that the block at a place holds, or null. */
        default GrowBeds.Bed bed(int x, int y, int z) {
            return null;
        }
    }

    /**
     * One part.
     *
     * @param model its name
     * @param side  where what is drawn looking north looks
     * @param zone  whose colours it has
     * @param small whether it is a centrepiece drawn {@link #SMALL} as large, for want of room
     */
    public record Part(String model, Side side, Zone zone, boolean small) {
        public Part(String model, Side side, Zone zone) {
            this(model, side, zone, false);
        }

        /** Whether it hangs round a lamp, and so goes where that is drawn ({@link Lamps#OFF_X}). */
        public boolean centre() {
            return model.startsWith("centre_");
        }
    }

    /** How large a small centrepiece is: it reaches one block from the middle of the room and not one and a half. */
    public static final double SMALL = 2 / 3.0;

    /** The name of every part there is. */
    public static List<String> models() {
        List<String> all = new ArrayList<>(List.of("strip", "foot", "kerb", "post_left", "post_right", "beam", "beam_switches", "rail", "lintel", "panel_mid_bridge_switches", "photo", "notes", "jacket", "rug", "plant", "niche", "pennant", "plates", "locker_low_wood", "locker_mid_wood", "locker_low_steel", "locker_mid_steel", "locker_low_pale", "locker_mid_pale", "azalea", "grow_lamp", "grow_lamp_shifted"));
        for (int i = 0; i < Trophies.EACH; i++) all.add("plate_" + i);
        for (int i = 0; i < FindShelf.EACH; i++) all.add("niche_stand_" + i);
        for (Zone.Look k : Zone.Look.values()) all.addAll(List.of("panel_low_" + k.id, "panel_mid_" + k.id, "panel_high_" + k.id, "tray_" + k.id));
        for (Zone z : CENTRES) all.add("centre_" + z.id);
        for (Zone z : Zone.values()) if (!z.sign.isEmpty()) all.addAll(List.of("sign_" + z.id + "_left", "sign_" + z.id + "_right"));
        return List.copyOf(all);
    }

    /** The parts with leaves in them, whose pictures have holes. */
    public static final java.util.Set<String> LEAFY = java.util.Set.of("azalea", "centre_greenhouse");

    /** What somebody put up on a wall, by {@link #kept}. */
    public static final java.util.Set<String> KEPT = java.util.Set.of("photo", "notes", "jacket");

    /** How high up a wall a block of it is. */
    public static final int LOW = 1, MID = 2, HIGH = 3;
    private static final Side[] FLAT = {Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT};
    private static final String[] HEIGHT = {"", "low", "mid", "high"};

    /** The room on a side of a block of a wall or a window, or {@link Zone#NONE} where it is not seen from a room. */
    public static Zone room(View v, int x, int y, int z, Side side, int up) {
        int nx = x + side.x, nz = z + side.z, floor = y - up;
        if (!v.at(nx, y, nz).open()) return Zone.NONE;
        Zone own = v.zone(nx, floor, nz);
        if (own != Zone.NONE || v.at(nx, floor, nz) != What.LADDER) return own;
        for (Side s : FLAT) if (v.zone(nx + s.x, floor, nz + s.z) instanceof Zone beside && beside != Zone.NONE) return beside;
        return Zone.NONE;
    }

    /** The same for a wall, which is seen beside the glass of a window next to it too. */
    public static Zone seen(View v, int x, int y, int z, Side side, int up) {
        int nx = x + side.x, nz = z + side.z;
        if (v.at(nx, y, nz) != What.WINDOW) return room(v, x, y, z, side, up);
        for (int turn : new int[]{1, -1}) if (room(v, nx, y, nz, turned(side, turn), up) instanceof Zone in && in != Zone.NONE) return in;
        return Zone.NONE;
    }

    /** What is on a block of a wall, for every side a room sees. {@code plain} says which sides are the yard's own; a maker's keep what it put there. */
    public static List<Part> wall(View v, int x, int y, int z, int up, java.util.function.Predicate<Side> plain) {
        List<Part> out = new ArrayList<>();
        for (Side s : FLAT) {
            Zone zone = seen(v, x, y, z, s, up);
            if (zone == Zone.NONE) continue;
            boolean own = plain.test(s), flat = v.at(x + s.x, y, z + s.z) == What.LADDER || v.at(x + s.x, y, z + s.z) == What.WINDOW;
            if (own) out.add(new Part("panel_" + HEIGHT[up] + "_" + zone.look.id + (up == MID && zone.look == Zone.Look.BRIDGE && Math.floorMod(x + z, 2) == 0 ? "_switches" : ""), s, zone));
            if (flat) continue; // a ladder is climbed right against the wall, and glass fills its block
            boolean locker = own && up != HIGH && v.locker(x, up == LOW ? y + 1 : y, z, s);
            if (locker) out.add(new Part("locker_" + HEIGHT[up] + "_" + door(zone.look), s, zone));
            if (own && !locker && up == MID && !v.shows(x, y, z, s) && !out.getLast().model().endsWith("_switches") && kept(zone, x * 3 + z * 5 + s.ordinal() * 7) instanceof String thing) out.add(new Part(thing, s, zone));
            if (own && up == HIGH) out.add(new Part("tray_" + zone.look.id, s, zone));
            if (own && !locker && up == LOW) out.add(new Part(zone.look == Zone.Look.BRIDGE ? "kerb" : "foot", s, zone));
            if (up == HIGH) out.add(new Part("strip", s, zone));
            // As one looks at the wall: a post where it ends with the room going on round it.
            if (own) for (int turn : new int[]{1, -1}) {
                Side along = turned(s, turn);
                if (v.at(x + along.x, y, z + along.z).open() && v.at(x + s.x + along.x, y, z + s.z + along.z).open()) out.add(new Part(turn == 1 ? "post_left" : "post_right", s, zone));
            }
        }
        return out;
    }

    /** What a room's lockers are made of. */
    private static String door(Zone.Look look) {
        return switch (look) {
            case HALL, QUARTERS, BUNKS -> "wood";
            case GALLEY, CLEAN, LEAF -> "pale";
            case ENGINE, STORES, BRIDGE -> "steel";
        };
    }

    /** What is on a block of a plain window: a beam over it and, on the bridge, a kerb with small lamps and a rail to hold. */
    public static List<Part> window(View v, int x, int y, int z, int up) {
        List<Part> out = new ArrayList<>();
        for (Side s : FLAT) {
            Zone zone = room(v, x, y, z, s, up);
            if (zone == Zone.NONE) continue;
            boolean bridge = zone.look == Zone.Look.BRIDGE;
            if (up == HIGH) out.add(new Part(bridge ? "beam_switches" : "beam", s, zone));
            else if (bridge && up == LOW && v.at(x + s.x, y, z + s.z) != What.PANEL) out.add(new Part("kerb", s, zone));
            else if (bridge && up == MID && v.at(x + s.x, y - 1, z + s.z) != What.PANEL) out.add(new Part("rail", s, zone));
        }
        return out;
    }

    /**
     * What somebody put up on a wall of a room people live or sit in, or null for most of it. All of it lies flatter than a picture
     * or a frame, so what a player hangs there covers it.
     */
    private static String kept(Zone zone, int pick) {
        return switch (zone) {
            case QUARTERS -> switch (Math.floorMod(pick, 7)) {
                case 0 -> "photo";
                case 2 -> "notes";
                default -> null;
            };
            case BUNKS -> switch (Math.floorMod(pick, 7)) {
                case 2 -> "notes";
                case 5 -> "jacket";
                default -> null;
            };
            case BRIDGE -> Math.floorMod(pick, 11) == 0 ? "photo" : null;
            case GALLEY -> Math.floorMod(pick, 7) == 2 ? "notes" : null;
            default -> null;
        };
    }

    /** What lies or stands on a deck: a rug in the middle of the Quarters, and a plant in a corner of the rooms to be in. A block put there takes its place. */
    public static List<Part> over(View v, int x, int y, int z) {
        Zone zone = v.zone(x, y, z);
        int cx = Math.floorMod(x, Rooms.ACROSS), cz = Math.floorMod(z, Rooms.ACROSS);
        What on = v.at(x, y + 1, z);
        if (zone == Zone.QUARTERS && (cx == 2 || cx == 3) && (cz == 2 || cz == 3) && on.open() && on != What.LADDER) return List.of(new Part("rug", Side.BACK, zone));
        if (zone != Zone.QUARTERS && zone != Zone.BUNKS && zone != Zone.GALLEY && zone != Zone.BRIDGE && zone != Zone.GREENHOUSE || cx != 1 && cx != 4 || cz != 1 && cz != 4 || on != What.AIR || v.at(x, y + 2, z) != What.AIR) return List.of();
        // One to a room, in the first of its corners that is free and has walls or glass to both sides.
        for (int corner = 0; corner < 4; corner++) {
            int nx = x - cx + (corner % 2 == 0 ? 4 : 1), nz = z - cz + (corner < 2 ? 4 : 1), out = corner % 2 == 0 ? 1 : -1, ahead = corner < 2 ? 1 : -1;
            if (v.at(nx, y + 1, nz) != What.AIR || !side(v.at(nx + out, y + 1, nz)) || !side(v.at(nx, y + 1, nz + ahead))) continue;
            if (nx == x && nz == z) return List.of(new Part(zone == Zone.GREENHOUSE ? "azalea" : "plant", Side.BACK, zone));
            if (zone != Zone.GREENHOUSE) return List.of(); // which has one in every such corner
        }
        return List.of();
    }

    private static boolean side(What w) {
        return w == What.WALL || w == What.WINDOW;
    }

    /** What hangs from a deck: half the beam over a doorway two wide, with the name of the room that is through it. */
    public static List<Part> under(View v, int x, int y, int z) {
        List<Part> out = new ArrayList<>();
        int below = y - 1, floor = y - Rooms.UP;
        if (!v.at(x, below, z).open() || v.at(x, below, z) == What.LADDER) return out;
        for (Side s : new Side[]{Side.FRONT, Side.RIGHT}) {
            Side along = turned(s, 1);
            int a = reach(v, x, below, z, along), b = reach(v, x, below, z, along.opposite());
            if (a + b != 3) continue;
            // The mouth of a way, not a place along it: to one side at least the room is wider.
            Zone[] ends = new Zone[2];
            boolean wide = false;
            for (int i = 0; i < 2; i++) {
                int d = i == 0 ? 1 : -1, nx = x + s.x * d, nz = z + s.z * d;
                ends[i] = v.at(nx, below, nz).open() ? v.zone(nx, floor, nz) : Zone.NONE;
                wide |= reach(v, nx, below, nz, along) + reach(v, nx, below, nz, along.opposite()) > 3;
            }
            if (!wide || ends[0] == Zone.NONE || ends[1] == Zone.NONE) continue;
            for (int i = 0; i < 2; i++) {
                Side looks = i == 0 ? s : s.opposite();
                Zone to = ends[1 - i];
                // Left and right as one reads it, from the side it looks to.
                boolean left = (i == 0 ? a : b) == 1;
                out.add(new Part("lintel", looks, to));
                if (!to.sign.isEmpty() && to != ends[i]) out.add(new Part("sign_" + to.id + (left ? "_left" : "_right"), looks, to));
            }
            return out;
        }
        return out;
    }

    /** The rooms with a centrepiece over their middle. The bridge has its windows, and the Quarters their shelf of finds. */
    public static final java.util.Set<Zone> CENTRES = java.util.Collections.unmodifiableSet(java.util.EnumSet.complementOf(java.util.EnumSet.of(Zone.NONE, Zone.BRIDGE, Zone.QUARTERS)));

    /**
     * What hangs round a lamp: the one thing its room is known by, over the first cell of the room only. It needs the four blocks
     * under the lamp free, so whatever a player builds there takes its place. With a ladder or anything else beside those it is small.
     */
    public static List<Part> centre(View v, int x, int y, int z) {
        int floor = y - Rooms.UP;
        Zone zone = v.zone(x, floor, z);
        if (!CENTRES.contains(zone) || v.zone(x - Rooms.ACROSS, floor, z) == zone || v.zone(x, floor, z - Rooms.ACROSS) == zone) return List.of();
        if (!middled(v, x, y, z)) return List.of();
        boolean small = false;
        for (int cx = 1; cx < Rooms.ACROSS; cx++) for (int cz = 1; cz < Rooms.ACROSS; cz++) {
            What there = v.at(x - Lamps.X + cx, y - 1, z - Lamps.Z + cz);
            if (there == What.AIR) continue;
            if (there == What.WALL || Lamps.lit(cx, cz)) return List.of(); // a passage, or something in its place
            small = true;
        }
        return List.of(new Part("centre_" + zone.id, Side.BACK, zone, small));
    }

    /** Whether a lamp is drawn over the middle of its room: all four blocks there are ceiling. By a stairwell it stays on its own. */
    public static boolean middled(View v, int x, int y, int z) {
        for (int cx = 2; cx <= 3; cx++) for (int cz = 2; cz <= 3; cz++) if (v.at(x - Lamps.X + cx, y, z - Lamps.Z + cz) != What.DECK) return false;
        return true;
    }

    /** The lamp that hangs over a bed, from the ceiling. A block put in its place takes it. */
    public static List<Part> lamp(View v, int x, int y, int z) {
        GrowBeds.Bed b = v.bed(x, y - Rooms.UP + 1, z);
        if (b == null || v.at(x, y - 1, z) != What.AIR) return List.of();
        Side right = GrowBeds.right(b.wall());
        if (b.shifted() && v.at(x + right.x, y - 1, z + right.z) != What.AIR) return List.of();
        return List.of(new Part(b.shifted() ? "grow_lamp_shifted" : "grow_lamp", b.wall(), v.zone(x, y - Rooms.UP, z)));
    }

    /** How far it is to a wall, 1 for the next block, and 3 for any farther. */
    private static int reach(View v, int x, int y, int z, Side to) {
        for (int i = 1; i < 3; i++) if (v.at(x + to.x * i, y, z + to.z * i) == What.WALL) return i;
        return 3;
    }

    /** The side to the left (1) or the right (-1) of one, as one looks at a wall that looks to it. */
    public static Side turned(Side s, int turn) {
        for (int i = 0; i < 4; i++) if (FLAT[i] == s) return FLAT[Math.floorMod(i - turn, 4)];
        throw new IllegalArgumentException("Not a wall: " + s);
    }
}
