package dev.primordia.core.voyage.ship;

import dev.primordia.core.galaxy.deep.Globe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * The shelf of finds: niches in a wall of the Quarters, with a small solid globe in them for each world the ship's owner has landed on,
 * home first. It is worked out from the room as it stands, so nothing of it is built or saved, and the ships there are have it too.
 *
 * @param niches the blocks of wall it is in, in the order they are filled
 * @param worlds what stands in them, {@link #EACH} to a niche: from the left, the upper board first
 */
public record FindShelf(List<Niche> niches, List<World> worlds) {
    public static final FindShelf EMPTY = new FindShelf(List.of(), List.of());

    /** Globes to a niche, and the most niches of a shelf. */
    public static final int EACH = 4, NICHES = 3, MOST = EACH * NICHES;
    /** What the player's own home is called here; every other world goes by its planet's id. */
    public static final String HOME = "home";

    /** A block of wall, counted from the corner of the ship's plot, and the side its niche opens to. */
    public record Niche(Rooms.Spot at, Side side) {}

    /**
     * One globe.
     *
     * @param name   the world's name; empty for home
     * @param paint  a colour for each of {@link #SPECKS}, 0xRRGGBB
     */
    public record World(String id, String name, List<Integer> paint) {
        public World {
            paint = List.copyOf(paint);
        }
    }

    public FindShelf {
        niches = List.copyOf(niches);
        worlds = List.copyOf(worlds);
    }

    // ---- where it is ----------------------------------------------------------------------------------------------------

    /**
     * The walls for a shelf of this many globes, the same ones each time: at eye height where there is the longest row of wall with the
     * Quarters before it and nothing in the way, then the blocks under those, and then on the next longest row.
     *
     * @param walls the ship's blocks of wall at eye height
     */
    public static List<Niche> niches(RoomTrim.View v, Collection<Rooms.Spot> walls, int globes) {
        List<Rooms.Spot> all = walls.stream().sorted(Comparator.comparingInt(Rooms.Spot::y).thenComparingInt(Rooms.Spot::z).thenComparingInt(Rooms.Spot::x)).toList();
        List<List<Niche>> rows = new ArrayList<>();
        for (Rooms.Spot s : all) for (Side side : new Side[]{Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT}) {
            Side left = RoomTrim.turned(side, 1), right = left.opposite();
            if (!fits(v, s, side, RoomTrim.MID) || fits(v, step(s, left), side, RoomTrim.MID)) continue; // rows are counted from their left end
            List<Niche> row = new ArrayList<>();
            for (Rooms.Spot at = s; row.size() < NICHES && fits(v, at, side, RoomTrim.MID); at = step(at, right)) row.add(new Niche(at, side));
            rows.add(row);
        }
        // Of rows as long as each other, one with nothing standing under it; then they stay as they were found.
        rows.sort(Comparator.comparingInt((List<Niche> r) -> r.size() * 10 + (int) r.stream().filter(n -> fits(v, under(n.at), n.side, RoomTrim.LOW)).count()).reversed());
        List<Niche> out = new ArrayList<>();
        for (List<Niche> row : rows) {
            out.addAll(row);
            for (Niche n : row) if (fits(v, under(n.at), n.side, RoomTrim.LOW)) out.add(new Niche(under(n.at), n.side));
        }
        return out.subList(0, Math.min(out.size(), (Math.min(globes, MOST) + EACH - 1) / EACH));
    }

    private static Rooms.Spot under(Rooms.Spot s) {
        return new Rooms.Spot(s.x(), s.y() - 1, s.z());
    }

    private static Rooms.Spot step(Rooms.Spot s, Side to) {
        return new Rooms.Spot(s.x() + to.x, s.y(), s.z() + to.z);
    }

    private static boolean fits(RoomTrim.View v, Rooms.Spot s, Side side, int up) {
        return v.at(s.x(), s.y(), s.z()) == RoomTrim.What.WALL && v.at(s.x() + side.x, s.y(), s.z() + side.z) == RoomTrim.What.AIR
                && RoomTrim.room(v, s.x(), s.y(), s.z(), side, up) == Zone.QUARTERS && !v.taken(s.x(), s.y(), s.z(), side);
    }

    /** Which globe of its niche a place on the niche's face is at: {@code left} from its left edge and {@code up} from its foot, both 0 to 1. */
    public static int slot(double left, double up) {
        return (up < 0.5 ? 2 : 0) + (left < 0.5 ? 0 : 1);
    }

    /** Where in a niche that opens north the middle of a globe is, in sixteenths of a block. Left is high x. */
    public static double[] middle(int slot) {
        return new double[]{slot % 2 == 0 ? 11.4 : 4.6, slot < 2 ? 11.8 : 4.8, 4};
    }

    // ---- a globe --------------------------------------------------------------------------------------------------------

    /** Specks across a globe, and the width of one in sixteenths of a block. */
    public static final int ACROSS = 11;
    public static final double SPECK = 0.5;

    /** A cube of a globe that is seen, counted from its middle, and which of its faces are: north, east, west, up, down. Its back is to the wall. */
    public record Speck(int x, int y, int z, boolean north, boolean east, boolean west, boolean up, boolean down) {}

    public static final List<Speck> SPECKS = specks();

    private static boolean in(int x, int y, int z) {
        double r = ACROSS / 2.0;
        return x * x + y * y + z * z <= r * r;
    }

    private static List<Speck> specks() {
        List<Speck> out = new ArrayList<>();
        int r = ACROSS / 2;
        for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) for (int x = -r; x <= r; x++) {
            if (!in(x, y, z)) continue;
            Speck s = new Speck(x, y, z, !in(x, y, z - 1), !in(x + 1, y, z), !in(x - 1, y, z), !in(x, y + 1, z), !in(x, y - 1, z));
            if (z <= 1 && (s.north || s.east || s.west || s.up || s.down)) out.add(s);
        }
        return List.copyOf(out);
    }

    private static final double LIGHTER = 1.3;

    /** A world's own ground on a globe, with the middle of its land to the front. */
    public static List<Integer> paint(Globe ground) {
        List<Integer> out = new ArrayList<>(SPECKS.size());
        for (Speck s : SPECKS) {
            // What most of a speck is: the mean of nine places on it, and lighter than from space, where a sun shines on it.
            double[] sum = new double[3];
            for (int i = 0; i < 9; i++) {
                double x = s.x + (i % 3 - 1) * 0.33, y = s.y + (i / 3 - 1) * 0.33, len = Math.max(1e-9, Math.sqrt(x * x + y * y + s.z * s.z));
                int rgb = ground.at(new double[]{-s.z / len, y / len, x / len}).rgb();
                for (int c = 0; c < 3; c++) sum[c] += rgb >> 16 - 8 * c & 255;
            }
            int rgb = 0;
            for (double c : sum) rgb = rgb << 8 | (int) Math.min(255, c / 9 * LIGHTER + 10);
            out.add(rgb);
        }
        return out;
    }
}
