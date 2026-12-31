package dev.primordia.core.civ.rival;

import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.GatePoses;
import dev.primordia.core.moment.Ease;

import java.util.ArrayList;
import java.util.List;

/**
 * What one sees of a rival's move against a place, of a rival who hates a town, and of a neighbour who digs in (docs/city-moments.md): who
 * stands where at each second. {@link dev.primordia.core.fx.GateFx} draws their things. Places are the {@link Frame}'s own, x to the right of
 * one who looks at it from outside and z towards them, in blocks.
 */
public final class RivalShow {
    private RivalShow() {}

    /** Where it is seen: before the great gate, round the bell stone, or on a hill off the wall, whose z leads away from the town. */
    public enum Frame { GATE, SQUARE, HILL }

    public enum What {
        /** Somebody looks the town over. It says who, and neither at what nor how. */
        EYES(0),
        /** Somebody came near them. {@code amount} is 1 where the rival is afraid of the town. */
        FLEES(RivalShow.RUNS),
        /** Its banner before the gate of the place it goes for, with what it will come with. */
        CHOSEN(0),
        /** Its things in the place, fewer with each quarter won back. */
        LEADING(0),
        /** All of them, and a ring that lies still round the place. */
        LAST_PUSH(0),
        /** It turns round. */
        BEATEN(14),
        /** What is left of that until the next dawn. */
        BROKEN(0),
        /** Its ruler comes to say what it thinks. */
        NEMESIS(21),
        /** What is left of that: one banner broken, another planted. */
        SCORNED(0),
        /** A neighbour digs in against one way to win it. */
        SHORED(0),
        /** A ruler lays its banner down before the Hall. The ruler is really there, to be spoken to, and only its people are shown. */
        GIVES_IN(0);

        /** Seconds it takes, or 0 for what stands there until told otherwise. */
        public final double seconds;

        What(double seconds) { this.seconds = seconds; }

        public Frame frame(Bar way) {
            return switch (this) {
                case EYES, FLEES -> Frame.HILL;
                case GIVES_IN -> Frame.SQUARE;
                case LEADING, LAST_PUSH -> way == Bar.FORCE ? Frame.GATE : Frame.SQUARE;
                default -> Frame.GATE;
            };
        }
    }

    /** Where a ruler plants its banner before the gate of a town it scorns. */
    public static final double[] PLANTED = {2.8, 4.6};

    /** Most pieces of a move that has settled in, and most times a neighbour digs in at once. */
    public static final int PIECES = 4, STACKS = 2;

    /** Pieces left when so much of the bar is the rival's, against what it was when it settled. Each quarter won back takes one. */
    public static int pieces(double left) { return left <= 0 ? 0 : (int) Math.clamp(Math.ceil(left * PIECES - 1e-9), 1, PIECES); }

    /** One of them at a second: {@code ours} is of the place's own people, and not of those who come to it. */
    public record Actor(int nth, boolean ours, boolean ruler, double x, double z, double turn, double size, FightPose pose) {}

    /** A cart, and what kind of one. */
    public record Cart(RoadParties.Kind kind, double x, double z, double turn) {}

    // ---- where things may stand ------------------------------------------------------------------------------------------------

    /** The height one stands at, or NaN. */
    public interface Tops {
        double at(double x, double z);
    }

    /** Where the camp's fires burn. */
    public static final double[][] CAMP = {{-7, 9}, {7.5, 9}, {-12, 12.5}, {12.5, 12.5}};

    /** Up to four level spots round a bell stone with room for a stall or a few singers, nearest first. A full square has fewer. */
    public static List<double[]> spots(Tops tops) {
        List<double[]> out = new ArrayList<>();
        for (double r = 5.5; r <= 11.5; r += 2) for (int i = 0; i < 12 && out.size() < PIECES; i++) {
            double a = (i * 5 % 12 + 0.5) * Math.PI / 6, x = Math.round(Math.cos(a) * r), z = Math.round(Math.sin(a) * r), y = tops.at(x, z);
            boolean level = !Double.isNaN(y);
            for (int j = 0; level && j < 9; j++) level = Math.abs(tops.at(x + (j % 3 - 1) * 1.4, z + (j / 3 - 1) * 1.4 + 0.4) - y) < 0.6; // never true of NaN
            if (level && out.stream().allMatch(o -> Math.hypot(o[0] - x, o[1] - z) >= 5)) out.add(new double[]{x, z});
        }
        return out;
    }

    // ---- who -------------------------------------------------------------------------------------------------------------------

    /** When a ruler who comes in scorn breaks a banner, throws it down, plants its own, says so, and turns to go. */
    public static final double SNAPS = 6.4, THROWS = 7.2, PLANTS = 9.4, ROARS = 11, GOES = 14.4;
    /** When a beaten rival's cart turns. */
    public static final double TURNS = 2;

    /**
     * @param kind   the rival's own kind, for how its ruler shows its scorn
     * @param amount pieces of what has settled in, or how many times a neighbour digs in
     * @param spots  {@link #spots} of the square it is on
     * @param t      seconds since it began for what takes a while, and any that run on for the rest
     */
    public static List<Actor> people(What what, Bar way, CityFront.Kind kind, int amount, boolean night, boolean few, List<double[]> spots, double t) {
        List<Actor> out = new ArrayList<>();
        switch (what) {
            case EYES -> {
                out.add(new Actor(0, false, false, -0.6, 0, 180, 1.15, GatePoses.watches(t)));
                out.add(new Actor(1, false, false, 1.6, 1.4, 165, 1, GatePoses.crouches(t)));
            }
            case FLEES -> out.addAll(flee(amount > 0, t));
            case LEADING -> settled(out, way, amount, night, spots, t);
            case LAST_PUSH -> {
                if (way != Bar.FORCE || !night) settled(out, way, amount, night, spots, t);
                else for (int i = 0; i < 12; i++) out.add(new Actor(100 + i, false, false, -6.6 + i % 6 * 2.6 + i / 6 * 0.9, 8 + i / 6 * 3, 180, 1.05, GatePoses.threatens(i, t)));
            }
            case BEATEN -> {
                for (int i = 0; i < 6; i++) out.add(new Actor(i, true, false, -4.8 + i * 1.9, 2.4 + i * 37 % 5 * 0.5, -15 + i * 6, i == 0 ? 1.2 : 1, GatePoses.cheers(i, t)));
                for (int i = 0; i < 4; i++) {
                    double go = Math.max(0, t - TURNS - i * 0.3) * 2.3;
                    out.add(new Actor(10 + i, false, false, -2.4 + i * 1.5, 11 + i % 2 * 2 + go, go > 0 ? 0 : 180, 1, GatePoses.slinks(t)));
                }
            }
            case NEMESIS -> {
                double z = 26 - 20.6 * Ease.line(0, 6, t) + 26 * Ease.line(GOES, What.NEMESIS.seconds, t);
                boolean goes = t > GOES;
                out.add(new Actor(0, false, true, 0.6, z, goes ? 0 : 180 + 28 * Ease.soft(5, 6, t) - 28 * Ease.soft(8, 9, t), 1.5, GatePoses.scorns(kind, t)));
                for (int i = 0; i < 6; i++) out.add(new Actor(1 + i, false, false, (i % 2 == 0 ? -1 : 1) * (3.4 + i / 2 * 1.5) + 0.6, z + 2.4 + i / 2 * 1.6, goes ? 0 : 180, 1.05, GatePoses.stands(i, t)));
            }
            case SHORED -> {
                for (int k = 0; k < Math.min(STACKS, amount); k++) switch (way) {
                    case FORCE -> { for (int s = -1; s <= 1; s += 2) out.add(new Actor(k * 10 + (s + 1) / 2, true, false, s * (3.4 + k * 3), 4.4 + k * 1.4, s * 8, 1.1, GatePoses.stands(s + k, t))); }
                    case SWAY -> {
                        if (!night) for (int i = 0; i < 4; i++) {
                            double a = i * Math.PI / 2 + t * 0.5 * (k == 0 ? 1 : -1), cx = k == 0 ? -7 : 7.5;
                            out.add(new Actor(k * 10 + i, true, false, cx + Math.cos(a) * 1.9, 6.4 + Math.sin(a) * 1.9, Math.toDegrees(k == 0 ? -a : Math.PI - a), 1, GatePoses.dances(i, t)));
                        }
                    }
                    case TRADE -> { if (!night) for (int i = 0; i < 2; i++) out.add(new Actor(k * 10 + i, true, false, (k == 0 ? -1 : 1) * (4.6 + i * 1.6), 8.2 + i * 0.7, i == 0 ? 70 : -80, 1, GatePoses.carries(i, t))); }
                }
            }
            case GIVES_IN -> {
                for (int i = 0; i < 4; i++) out.add(new Actor(1 + i, false, false, -2.4 + i * 1.6, 8 + i % 2 * 1.4, 180, 1, GatePoses.slinks(t + i)));
                for (int i = 0; i < 6; i++) out.add(new Actor(10 + i, true, false, (i % 2 == 0 ? -1 : 1) * (5 + i % 3 * 0.4), 3.4 + i / 2 * 1.9, i % 2 == 0 ? 90 : -90, 1, GatePoses.stands(i, t)));
            }
            default -> {}
        }
        int most = few ? CityFront.MOST / 2 : CityFront.MOST;
        return out.size() <= most ? out : thin(out, most);
    }

    /** Every so many of them, so that both sides are still there. */
    private static List<Actor> thin(List<Actor> all, int most) {
        List<Actor> out = new ArrayList<>();
        for (int i = 0; i < most; i++) out.add(all.get(i * all.size() / most));
        return out;
    }

    private static void settled(List<Actor> out, Bar way, int amount, boolean night, List<double[]> spots, double t) {
        for (int i = 0; i < Math.min(PIECES, amount); i++) {
            if (way == Bar.FORCE) {
                double[] c = CAMP[i];
                out.add(new Actor(i * 3, false, false, c[0] - 1.6, c[1] + 0.4, 90, 1.05, GatePoses.rests(i, t)));
                out.add(new Actor(i * 3 + 1, false, false, c[0] + 0.9, c[1] - 1.8, 185, 1.05, GatePoses.threatens(i, t)));
            } else if (!night && i < spots.size()) {
                double[] c = spots.get(i);
                boolean sings = way == Bar.SWAY;
                out.add(new Actor(i * 3, false, false, c[0], c[1] - 0.6, 0, 1.15, sings ? GatePoses.sings(i, t) : GatePoses.welcomes(t + i)));
                for (int s = 0; s < 2; s++) out.add(new Actor(i * 3 + 1 + s, true, false, c[0] - 0.8 + s * 1.7, c[1] + 2.1 + s * 0.4, 180 - 12 + 24 * s, 1, GatePoses.listens(i + s, t)));
            }
        }
    }

    /** The cart that goes with it, or null. */
    public static Cart cart(What what, Bar way, int nth, int amount, boolean night, double t) {
        RoadParties.Kind kind = way == Bar.FORCE ? RoadParties.Kind.RAID : way == Bar.TRADE ? RoadParties.Kind.TRADE : RoadParties.Kind.PREACH;
        if (what == What.BEATEN && nth == 0) { // round on the spot, and off
            double k = Ease.soft(TURNS - 1.6, TURNS, t);
            return new Cart(kind, 4.8, 11 + Math.max(0, t - TURNS) * 2.6, 180 - 180 * k);
        }
        if (what == What.LAST_PUSH && way == Bar.FORCE && night && nth == 0) return new Cart(kind, 0.4, 14.5, 180);
        if (what == What.SHORED && way == Bar.TRADE && nth < Math.min(STACKS, amount)) return new Cart(kind, nth == 0 ? -7.4 : 7.8, 6, nth == 0 ? 25 : -25);
        return null;
    }

    // ---- the still ring --------------------------------------------------------------------------------------------------------

    /** How bright the ring of a last push is: one slow breath, and never as bright as one that runs. */
    public static double breath(double t) { return 0.35 + 0.1 * Math.sin(t * Math.PI / 2); }

    // ---- scouts ----------------------------------------------------------------------------------------------------------------

    /** How near one has to come for them to go, and the seconds they are seen to run. */
    public static final double SHY = 18, RUNS = 5;

    /** The scouts {@code t} seconds after they were seen. One who is afraid of the town bows first. */
    private static List<Actor> flee(boolean afraid, double t) {
        double bows = afraid ? 1.6 : 0;
        List<Actor> out = new ArrayList<>();
        for (Actor a : people(What.EYES, Bar.FORCE, CityFront.Kind.RAIDER, 0, false, false, List.of(), t)) {
            double go = Math.max(0, t - bows - 0.15 * a.nth) * 6;
            out.add(new Actor(a.nth, false, false, a.x + go * 0.2 * (a.nth == 0 ? -1 : 1), a.z + go, go > 0 ? 0 : a.turn, a.size, go > 0 ? GatePoses.runs() : GatePoses.kneels(t)));
        }
        return out;
    }
}
