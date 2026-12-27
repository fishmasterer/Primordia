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
        /** Air, a player's block or a piece of furniture: a wall beside it is seen. */
        OPEN,
        /** A dashboard: seen past, but nothing is put behind it to hold on to. */
        PANEL,
        LADDER, WALL, WINDOW, DECK,
        /** A door or a hatch. */
        SHUT;

        boolean open() {
            return this == OPEN || this == PANEL || this == LADDER;
        }
    }

    /** The blocks round a place. */
    public interface View {
        What at(int x, int y, int z);

        /** What the room over a deck is for. {@link Zone#NONE} for anything but a deck. */
        Zone zone(int x, int y, int z);
    }

    /**
     * One part.
     *
     * @param model its name
     * @param side  where what is drawn looking north looks
     * @param zone  whose colours it has
     */
    public record Part(String model, Side side, Zone zone) {}

    /** The name of every part there is. */
    public static List<String> models() {
        List<String> all = new ArrayList<>(List.of("strip", "foot", "kerb", "post_left", "post_right", "beam", "beam_switches", "rail", "lintel", "panel_mid_bridge_switches"));
        for (Zone.Look k : Zone.Look.values()) all.addAll(List.of("panel_low_" + k.id, "panel_mid_" + k.id, "panel_high_" + k.id, "tray_" + k.id));
        for (Zone z : Zone.values()) if (!z.sign.isEmpty()) all.addAll(List.of("sign_" + z.id + "_left", "sign_" + z.id + "_right"));
        return List.copyOf(all);
    }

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
            if (own && up == HIGH) out.add(new Part("tray_" + zone.look.id, s, zone));
            if (own && up == LOW) out.add(new Part(zone.look == Zone.Look.BRIDGE ? "kerb" : "foot", s, zone));
            if (up == HIGH) out.add(new Part("strip", s, zone));
            // As one looks at the wall: a post where it ends with the room going on round it.
            if (own) for (int turn : new int[]{1, -1}) {
                Side along = turned(s, turn);
                if (v.at(x + along.x, y, z + along.z).open() && v.at(x + s.x + along.x, y, z + s.z + along.z).open()) out.add(new Part(turn == 1 ? "post_left" : "post_right", s, zone));
            }
        }
        return out;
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

    /** What hangs from a deck: half the beam over a doorway two wide, with the name of the room that is through it. */
    public static List<Part> under(View v, int x, int y, int z) {
        List<Part> out = new ArrayList<>();
        int below = y - 1, floor = y - Rooms.UP;
        if (v.at(x, below, z) != What.OPEN) return out;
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
