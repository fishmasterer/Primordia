package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * What a ship's walls show of its owner's flights besides the {@link FindShelf}: a pennant in the colours of each empire their town is allied
 * with, and a brass plate for each ship they brought down. Only to look at. It is worked out from the rooms as they stand, so none of it is a
 * block, and it moves to another wall when something is put before it.
 */
public record Trophies(List<Hung> hung) {
    public static final Trophies NONE = new Trophies(List.of());

    /** Plates to a board, and the most of each there are. The newest plates stay. */
    public static final int EACH = 4, PLATES = 12, PENNANTS = 8, MOST = PENNANTS + PLATES / EACH;

    /**
     * One thing on a wall.
     *
     * @param ally   whether it is an ally's pennant, or else a beaten ship's plate
     * @param name   the empire's name, or the ship's
     * @param colour whose it is, 0xRRGGBB
     * @param day    the day of the world the ship was beaten on; 0 for a pennant
     */
    public record Thing(boolean ally, String name, int colour, int day) {}

    /** A block of wall, counted from the corner of the ship's plot, the side it is seen from, and one pennant or up to {@link #EACH} plates on it, from the top. */
    public record Hung(Rooms.Spot at, Side side, List<Thing> things) {
        public Hung {
            things = List.copyOf(things);
        }

        public boolean pennant() {
            return !things.isEmpty() && things.getFirst().ally;
        }
    }

    public Trophies {
        hung = List.copyOf(hung);
    }

    /** The rooms whose walls they hang on, the first that has one first: where everyone comes through before where some sleep. The Quarters have the shelf. */
    private static final List<Zone> ROOMS = List.of(Zone.HALL, Zone.DOCK, Zone.BRIDGE, Zone.GALLEY, Zone.BUNKS);

    /**
     * Hangs them up, always on the same walls: the boards of plates and then the pennants, as far as there are walls.
     *
     * @param walls the ship's blocks of wall at eye height
     */
    public static Trophies of(RoomTrim.View v, Collection<Rooms.Spot> walls, List<Thing> pennants, List<Thing> plates) {
        List<List<Thing>> all = new ArrayList<>();
        List<Thing> newest = plates.subList(Math.max(0, plates.size() - PLATES), plates.size());
        for (int i = 0; i < newest.size(); i += EACH) all.add(newest.subList(i, Math.min(newest.size(), i + EACH)));
        for (Thing p : pennants.subList(0, Math.min(PENNANTS, pennants.size()))) all.add(List.of(p));
        if (all.isEmpty()) return NONE;
        record Free(Rooms.Spot at, Side side, int room) {}
        List<Free> free = new ArrayList<>();
        for (Rooms.Spot s : walls) for (Side side : new Side[]{Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT}) {
            int room = ROOMS.indexOf(RoomTrim.room(v, s.x(), s.y(), s.z(), side, RoomTrim.MID));
            if (room >= 0 && open(v, s.x(), s.y(), s.z(), side) && !v.taken(s.x(), s.y(), s.z(), side)
                    && (open(v, s.x() + side.z, s.y(), s.z() + side.x, side) || open(v, s.x() - side.z, s.y(), s.z() - side.x, side))) free.add(new Free(s, side, room));
        }
        // One wall after the other, along it.
        free.sort(Comparator.comparingInt(Free::room).thenComparingInt(f -> f.at.y()).thenComparing(Free::side).thenComparingInt(f -> f.side.x == 0 ? f.at.z() : f.at.x())
                .thenComparingInt(f -> f.side.x == 0 ? f.at.x() : f.at.z()));
        List<Hung> out = new ArrayList<>();
        for (int i = 0; i < Math.min(all.size(), free.size()); i++) out.add(new Hung(free.get(i).at, free.get(i).side, all.get(i)));
        return new Trophies(out);
    }

    /** Whether a block is wall with nothing before it. One with none beside it that is too is only a doorway's edge. */
    private static boolean open(RoomTrim.View v, int x, int y, int z, Side side) {
        return v.at(x, y, z) == RoomTrim.What.WALL && v.at(x + side.x, y, z + side.z) == RoomTrim.What.AIR;
    }

    /** Which of the plates of a board is looked at, by how high on its block, 0 to 1. */
    public static int plate(double up) {
        return Math.clamp((int) ((1 - up) * EACH), 0, EACH - 1);
    }
}
