package dev.primordia.core.voyage.ship;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The Greenhouse's beds: which of its blocks make up a bed, and how a plant in one grows. One plant put in a bed becomes
 * {@link #HARVEST} after a day of the world's own clock, wherever the ship is and whether or not anybody is near it, and then waits
 * there. One planting gives one harvest, so nothing is gained by leaving it.
 *
 * <p>A wall four blocks long has three beds, so the middle one stands over two blocks: the first of the two holds it and the other
 * only stands in for it.
 */
public final class GrowBeds {
    private GrowBeds() {}

    /** Ticks from planting until it is ripe: one day. */
    public static final int DAY = 24000;
    /** What one plant becomes: as many as a world's food web asks for of one kind ({@code FoodWeb.GROWING}). */
    public static final int HARVEST = 8;

    /** How much of a bed a block is. */
    public enum Half {
        /** A bed of its own. */
        WHOLE,
        /** The bed is half a block along from it, to the right as one looks at the wall. */
        SHIFTED,
        /** The bed to its left covers it too. */
        COVERED
    }

    /**
     * One bed.
     *
     * @param at   the block that holds what grows in it
     * @param wall the wall it has its back to
     */
    public record Bed(Rooms.Spot at, Side wall, boolean shifted) {
        /** The middle of its foot, on the floor. */
        public double[] middle() {
            Side r = right(wall);
            double by = shifted ? 0.5 : 0;
            return new double[]{at.x() + 0.5 + r.x * by, at.y(), at.z() + 0.5 + r.z * by};
        }
    }

    /** The side to the right of whoever looks at a wall. */
    public static Side right(Side wall) {
        return RoomTrim.turned(wall, 1);
    }

    /** How much of a bed the block at a place is, or empty if it is none. */
    public static Optional<Half> half(Rooms.Shell shell, Rooms.Spot s) {
        Side wall = wall(shell, s);
        if (wall == null) return Optional.empty();
        Side right = right(wall);
        int before = run(shell, s, wall, right.opposite()), after = run(shell, s, wall, right);
        if (before + after != 3) return Optional.of(Half.WHOLE);
        return Optional.of(before == 1 ? Half.SHIFTED : before == 2 ? Half.COVERED : Half.WHOLE);
    }

    private static Side wall(Rooms.Shell shell, Rooms.Spot s) {
        return shell.pieces().get(s) == Rooms.Piece.PLANTER ? shell.facing().get(s) : null;
    }

    private static int run(Rooms.Shell shell, Rooms.Spot s, Side wall, Side to) {
        int n = 0;
        while (wall(shell, new Rooms.Spot(s.x() + to.x * (n + 1), s.y(), s.z() + to.z * (n + 1))) == wall) n++;
        return n;
    }

    /** The bed a block is of. */
    public static Optional<Bed> bed(Rooms.Shell shell, Rooms.Spot s) {
        return half(shell, s).map(h -> {
            Side wall = wall(shell, s), left = right(wall).opposite();
            return h == Half.COVERED ? new Bed(new Rooms.Spot(s.x() + left.x, s.y(), s.z() + left.z), wall, true) : new Bed(s, wall, h == Half.SHIFTED);
        });
    }

    /** The beds against the same wall as one of them, from the left. */
    public static List<Bed> row(Rooms.Shell shell, Bed of) {
        List<Bed> out = new ArrayList<>();
        Side right = right(of.wall);
        for (Rooms.Spot s : shell.all(Rooms.Piece.PLANTER)) {
            Bed b = bed(shell, s).orElse(null);
            boolean beside = b != null && b.wall == of.wall && s.y() == of.at.y() && (s.x() - of.at.x()) * of.wall.x + (s.z() - of.at.z()) * of.wall.z == 0;
            if (beside && b.at.equals(s) && Math.abs(s.x() - of.at.x()) + Math.abs(s.z() - of.at.z()) < Rooms.ACROSS) out.add(b);
        }
        out.sort(Comparator.comparingInt(b -> b.at.x() * right.x + b.at.z() * right.z));
        return out;
    }

    /** How far a plant has grown, from 0 to 1. */
    public static double grown(long planted, long now) {
        return Math.clamp((now - planted) / (double) DAY, 0, 1);
    }

    public static boolean ripe(long planted, long now) {
        return now - planted >= DAY;
    }

    /** How long it takes yet, as the last part of a message's key. */
    public static String left(double grown) {
        return grown >= 1 ? "ripe" : grown > 0.9 ? "soon" : grown > 0.62 ? "hours" : grown > 0.3 ? "half" : "day";
    }
}
