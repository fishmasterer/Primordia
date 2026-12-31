package dev.primordia.core.moment;

import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What happens when an empire is won at its headquarters, second by second ({@link VoyageBeats.Kind#HOME}): what decided it, in the leader's
 * hall; then from above its star, as any star that is won ({@link StarBeats}); then the headquarters from outside, as it stands from now on.
 * Every place comes from the plan's own spots, so it plays at any model.
 */
public final class HomeBeats {
    private HomeBeats() {}

    /** When the picture goes over the star, and when it goes to the headquarters from outside. */
    public static final double OVER = 4.5, OUTSIDE = 7.5;
    /** Taken from a second of this one, it gives the second of a star's own scene. */
    public static final double STAR = OVER - StarBeats.OVER;
    /** How far in front of the leader the view stands, to which side, and how high over their feet. */
    private static final double FRONT = 9, SIDE = 3, UP = 2.6;

    // ---- the hall -----------------------------------------------------------------------------------------------------

    /**
     * The leader's place in the world and the hall round it.
     *
     * @param yaw the way the leader looks, in the game's degrees
     * @param box the hall's lowest and highest corner
     */
    public record Seat(double x, double y, double z, double yaw, double[] box) {
        /** A place so far in front of the leader and so far to their left, east and south in the world. */
        public double[] at(double left, double front) {
            double a = Math.toRadians(yaw);
            return new double[]{x - Math.sin(a) * front + Math.cos(a) * left, z + Math.cos(a) * front + Math.sin(a) * left};
        }

        /** Where the view stands and what it looks at: inside the hall whatever its size. {@code side} is 1 or -1. */
        public double[][] eye(int side, double t) {
            double k = Ease.soft(0, OVER, t);
            double[] flat = at(side * (SIDE - 0.5 * k), FRONT - 1.2 * k), to = at(0, 1.2);
            return new double[][]{{Math.clamp(flat[0], box[0] + 0.8, box[3] - 0.8), Math.clamp(y + UP - 0.3 * k, box[1] + 0.8, Math.max(box[1] + 0.8, box[4] - 0.8)), Math.clamp(flat[1], box[2] + 0.8, box[5] - 0.8)},
                    {to[0], y + 1.5 + 0.3 * k, to[1]}};
        }
    }

    /** The leader's place in a plan whose middle block is at {@code x, y, z}. */
    public static Seat seat(HqPlan plan, int x, int y, int z) {
        HqPlan.Spot l = plan.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
        HqPlan.Box b = plan.box(HqPlace.SEAT).orElseThrow().moved(x, y, z);
        return new Seat(x + l.x(), y + l.y(), z + l.z(), l.yaw(), new double[]{b.x0(), b.y0(), b.z0(), b.x1() + 1, b.y1() + 1, b.z1() + 1});
    }

    /** Who one in the picture is. */
    public enum Who { HERO, OURS, LEADER, GUARD, THEIRS }

    /**
     * One in the picture: how far to the leader's left and in front of the leader's place, and what they face, counted the same way.
     *
     * @param late 0 to 1, to tell one of a crowd from the next
     */
    public record Actor(Who who, double left, double front, double toLeft, double toFront, double size, double late) {
        /** The way they look, in the game's degrees. */
        public double yaw(Seat s) {
            double[] at = s.at(left, front), to = s.at(toLeft, toFront);
            return CityBeats.facing(at[0], at[1], to[0], to[1]);
        }
    }

    /** Everyone in the hall. {@code ours} of the town stand behind whoever won it. */
    public static List<Actor> cast(Light way, int ours, boolean few) {
        List<Actor> out = new ArrayList<>();
        switch (way) {
            case TRADE -> { // over a table, with the star between them
                out.add(new Actor(Who.HERO, 0, 4.2, 0, 0, 1.05, 0));
                out.add(new Actor(Who.LEADER, 0, 0.2, 0, 4, 1.2, 0));
                for (int i = 0; i < ours; i++) out.add(new Actor(Who.OURS, i % 2 == 0 ? -1.9 : 1.6, 5.2 + 0.5 * i, 0, 1, 0.95, 0.3 * i));
                out.add(new Actor(Who.THEIRS, 2.4, 0.3, 0, 2.4, 0.95, 0.3));
                if (!few) out.add(new Actor(Who.THEIRS, -2.4, 0.3, 0, 2.4, 1, 0.7));
            }
            case FORCE -> { // from the leader's own place, and the guards before it
                out.add(new Actor(Who.HERO, 0, 0.2, 0, 8, 1.15, 0));
                for (int i = 0; i < ours; i++) out.add(new Actor(Who.OURS, -2.6 - 0.6 * i, 3 + 1.2 * i, 0, 0.5, 0.95, 0.3 * i));
                out.add(new Actor(Who.GUARD, 2.4, 2.6, 0, 0, 1.05, 0.2));
                out.add(new Actor(Who.GUARD, 3.4, 4.3, 0, 0, 1, 0.6));
            }
            default -> { // side by side, and both peoples before them
                out.add(new Actor(Who.HERO, 1.1, 0.3, 0.6, 8, 1.05, 0));
                out.add(new Actor(Who.LEADER, -1.1, 0.3, -0.6, 8, 1.2, 0.1));
                for (int i = 0; i < ours; i++) out.add(new Actor(Who.OURS, 2.9 + 0.5 * i, 2.6 + 1.3 * i, 0, 0, 0.95, 0.2 + 0.25 * i));
                for (int i = 0; i < (few ? 2 : 4); i++) out.add(new Actor(Who.THEIRS, -2.9 - 0.6 * (i % 2) - 0.3 * i, 2 + 1.2 * i, 0, 0, i == 1 ? 0.7 : 0.95, (i + 0.5) / 4));
            }
        }
        return out;
    }

    /** Whether a block can be stood in or seen through. */
    @FunctionalInterface
    public interface Open {
        boolean at(int x, int y, int z);
    }

    /** The floor somewhere near a height: the nearest that has room to stand, from a step up to a flight of stairs down; not a number for none. */
    public static double floor(Open open, double x, double y, double z) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        for (int up : new int[]{0, 1, -1, -2, -3, -4, -5, -6, -7, -8}) if (!open.at(bx, by + up - 1, bz) && open.at(bx, by + up, bz) && open.at(bx, by + up + 1, bz)) return by + up;
        return Double.NaN;
    }

    // ---- from outside -------------------------------------------------------------------------------------------------

    /**
     * The headquarters as a whole.
     *
     * @param half half its width over all that is used in it
     * @param side the way from its middle to where ships come in, in radians: x is its cosine
     */
    public record Whole(double x, double y, double z, double half, double side) {
        /** The view outside, so many half widths off; it drifts a little. */
        public double[][] eye(double off, double t) {
            double a = side + 0.6 - 0.02 * (t - OUTSIDE), far = off * half;
            return new double[][]{{x + Math.cos(a) * far * COS, y + far * 0.5, z + Math.sin(a) * far * COS}, {x, y - 0.1 * half, z}};
        }

        /** The ring that runs over it once more. */
        public LightRing ring() { return new LightRing(x, y, z, half * 1.15, OUTSIDE + 0.2, 2.2); }
    }

    private static final double COS = Math.cos(Math.toRadians(30));
    /** How many half widths off the view stands, the best first: closer where the land that far off isn't there. */
    public static final double[] OFF = {1.6, 1.3, 1};

    public static Whole whole(HqPlan plan, int x, int y, int z) {
        double half = 24;
        for (HqPlan.Spot s : plan.spots()) half = Math.max(half, Math.max(Math.abs(s.x()), Math.abs(s.z())));
        for (HqPlan.Room r : plan.places()) half = Math.max(half, Math.max(Math.max(-r.box().x0(), r.box().x1()), Math.max(-r.box().z0(), r.box().z1())));
        HqPlan.Spot in = plan.all(HqPlan.Use.BERTH).findFirst().or(() -> plan.all(HqPlan.Use.PAD).findFirst()).orElse(null);
        double high = plan.places().stream().mapToDouble(r -> (r.box().y0() + r.box().y1()) / 2.0).average().orElse(0);
        return new Whole(x + 0.5, y + high, z + 0.5, half, in == null ? Math.PI / 2 : Math.atan2(in.z(), in.x()));
    }

    /** The ships there, in half widths from its middle: right, away and up as the view looks. {@code s} is counted from {@link #OUTSIDE}. */
    public static List<StarBeats.Ship> ships(Light way, double s, boolean few) {
        List<StarBeats.Ship> out = new ArrayList<>();
        switch (way) {
            case TRADE -> { // two lines come in, theirs from the left and the town's from the right
                for (int i = 0; i < (few ? 6 : 12); i++) {
                    boolean ours = i % 2 == 0;
                    double from = ours ? 1 : -1, u = 0.62 + 0.07 * s - 0.17 * (i / 2);
                    out.add(new StarBeats.Ship(ours, from * (1.75 - 1.05 * u), -0.55 + 0.35 * u, 0.12 + 0.02 * (i / 2 % 2), -from, 0.33, 0, false, 1, 1));
                }
            }
            case FORCE -> { // the town's hang over it, and its own last ones leave
                int n = few ? 3 : 6, go = few ? 2 : 4;
                for (int i = 0; i < n; i++) {
                    double b = i - (n - 1) / 2.0;
                    out.add(new StarBeats.Ship(true, 0.36 * b + 0.02 * s, -0.35 + 0.1 * Math.abs(b), 0.62 + 0.06 * (i % 2), 0.4, -1, 0, false, 1, 1));
                }
                for (int i = 0; i < go; i++) out.add(new StarBeats.Ship(false, 0.55 + 0.16 * i + 0.09 * s, 0.4 + 0.3 * s + 0.22 * i, 0.5 + 0.07 * s + 0.05 * i, 0.3, 1, 0, false, 1, 1));
            }
            default -> { // theirs and the town's in turn, on one circle
                int n = few ? 6 : 10;
                for (int i = 0; i < n; i++) {
                    double a = 2 * Math.PI * i / n + 0.3 * s;
                    out.add(new StarBeats.Ship(i % 2 == 0, 0.8 * Math.cos(a), 0.8 * Math.sin(a), 0.68, -Math.sin(a), Math.cos(a), 10, false, 1, 1));
                }
            }
        }
        return out;
    }

    /** The great guns of a taken one, nearest first, that smoke. */
    public static List<HqPlan.Spot> guns(HqPlan plan) { return plan.all(HqPlan.Use.GUN).sorted(Comparator.comparingDouble(g -> Math.hypot(g.x(), g.z()))).limit(4).toList(); }
}
