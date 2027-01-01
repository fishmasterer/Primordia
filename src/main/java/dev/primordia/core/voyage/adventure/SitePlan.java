package dev.primordia.core.voyage.adventure;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * How an adventure's site is laid out: a closed room with the thing in it, the heart, and three arms leading to it, each a {@link Way}.
 * The front one is always guarded. It is rolled once and written down with the adventure, so a later version never moves the walls of
 * one that stands. {@link SitePieces} builds it. Places are counted from the site's middle; y 0 is the first block above its floor. Pure.
 *
 * @param ways the front way, then the ones to its right and its left
 * @param turn quarter turns, 0 to 3
 */
public record SitePlan(List<Piece> ways, int turn) {
    /** How far the heart's walls and the arms' mouths lie from the middle, and half of how wide an arm is, walls and all. */
    public static final int HEART = 6, MOUTH = 17, WIDE = 4;
    /** All of it, steps and buttresses too, and how uneven its ground may be. */
    public static final int RADIUS = 21, LEVEL = 4;
    /** How deep the deepest piece goes, and how high a wanderer in the arms can be and still be in them. */
    static final int DEEP = 10, HIGH = 7;
    /** The quarter each arm points to before the site is turned. */
    private static final int[] SIDES = {0, 1, 3};
    public static final int ARMS = SIDES.length;
    /** In the heart. */
    public static final int INSIDE = -1;
    /** Neither in it nor in an arm. */
    public static final int OUTSIDE = -2;

    public record Piece(Way way, int piece) {
        public Piece {
            piece = Math.floorMod(piece, Way.PIECES);
        }

        public boolean easy(Way.Body b) {
            return way.easy(b, piece);
        }
    }

    public SitePlan {
        ways = List.copyOf(ways);
        turn = Math.floorMod(turn, 4);
        if (ways.size() != ARMS || ways.getFirst().way() != Way.GUARDED) throw new IllegalArgumentException("Three ways, and the first is guarded");
    }

    /** Rolls one: the guarded way and two different others. */
    public static SitePlan roll(long seed) {
        SplittableRandom r = new SplittableRandom(seed);
        List<Way> left = new ArrayList<>(List.of(Way.values()));
        left.remove(Way.GUARDED);
        List<Piece> ways = new ArrayList<>(List.of(new Piece(Way.GUARDED, r.nextInt(Way.PIECES))));
        while (ways.size() < ARMS) ways.add(new Piece(left.remove(r.nextInt(left.size())), r.nextInt(Way.PIECES)));
        return new SitePlan(ways, r.nextInt(4));
    }

    /** The ways into a ship that came down: its Bay door, a jammed hatch and a torn seam. */
    public static SitePlan ship(int turn) {
        return new SitePlan(List.of(new Piece(Way.GUARDED, 0), new Piece(Way.DOOR, 0), new Piece(Way.CRAWL, 0)), turn);
    }

    /** As it is saved: {@code guarded.0,flooded.2,gap.1/3}. */
    public String write() {
        StringBuilder s = new StringBuilder();
        for (Piece p : ways) s.append(s.isEmpty() ? "" : ",").append(p.way().id).append('.').append(p.piece());
        return s.append('/').append(turn).toString();
    }

    /** Reads {@link #write}; empty for an adventure from before there were ways, or a word nobody knows. */
    public static Optional<SitePlan> read(String s) {
        try {
            int slash = s.indexOf('/');
            List<Piece> ways = new ArrayList<>();
            for (String one : s.substring(0, slash).split(",")) {
                int dot = one.indexOf('.');
                ways.add(new Piece(Way.byId(one.substring(0, dot)).orElseThrow(), Integer.parseInt(one.substring(dot + 1))));
            }
            return Optional.of(new SitePlan(ways, Integer.parseInt(s.substring(slash + 1))));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The quarter an arm points to in the world. */
    public int quarter(int arm) {
        return (SIDES[arm] + turn) % 4;
    }

    /** A place turned by quarters: {@code along} the way out and {@code across} it become x and z. */
    static int[] turned(int along, int across, int quarter) {
        return switch (quarter) {
            case 0 -> new int[]{along, across};
            case 1 -> new int[]{-across, along};
            case 2 -> new int[]{-along, -across};
            default -> new int[]{across, -along};
        };
    }

    /** A place in an arm, from the site's middle as the world has it. */
    public int[] in(int arm, int along, int across) {
        return turned(along, across, quarter(arm));
    }

    /** Just outside an arm's mouth. */
    public int[] mouth(int arm) {
        return in(arm, MOUTH + 2, 0);
    }

    /** The two hollows in the heart's back wall, where what is kept can be hidden. */
    public int[] hollow(int n) {
        return turned(-HEART + 1, n == 0 ? -4 : 4, turn);
    }

    /** Which arm somebody is in, or {@link #INSIDE} or {@link #OUTSIDE}. {@code dx}, {@code dz} from the middle of the middle block, {@code dy} from its floor. */
    public int at(double dx, double dy, double dz) {
        if (dy < -DEEP || dy > HIGH + 1) return OUTSIDE;
        if (Math.abs(dx) < HEART && Math.abs(dz) < HEART) return dy >= -1 && dy < HIGH ? INSIDE : OUTSIDE;
        for (int a = 0; a < ARMS; a++) {
            double along = switch (quarter(a)) {
                case 0 -> dx;
                case 1 -> dz;
                case 2 -> -dx;
                default -> -dz;
            }, across = quarter(a) % 2 == 0 ? dz : dx;
            if (along >= HEART && along <= MOUTH + 0.5 && Math.abs(across) <= WIDE) return a;
        }
        return OUTSIDE;
    }
}
