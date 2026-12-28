package dev.primordia.core.civ.rival;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.EyeSight;
import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.List;

/**
 * How two who talk stand and where the viewer is: the player at the left and whoever speaks at the right, with both faces in the picture
 * whatever their bodies are. Many views are tried, and the one with the fewest walls and bodies in it is taken. No game classes.
 */
public final class TalkShots {
    private TalkShots() {}

    /** The shares of the picture's height that are kept for a name over a head, and for the words along the bottom. */
    public static final double TOP = 0.13, BOTTOM = 0.34;
    /** How tall the player is drawn at least and at most, against whoever speaks: neither hides the other, and both can be seen. */
    static final double LEAST = 0.35, MOST = 1.1;
    /** The smallest somebody is drawn for a low roof. */
    static final double LOWEST = 0.35;

    /** How far they turn from each other to the viewer: 0 is not at all. */
    private static final double SPEAKER_TURNS = 0.75, PLAYER_TURNS = 0.35;
    /** Where the player stands, seen from the speaker: how far to the viewer and to the side, and how much worse that is than the first. */
    private static final double[][] STANDS = {{0.3, 0.95, 0}, {0.75, 0.66, 0.12}};
    /** How far down each body has to be in the picture, as a share of its height; the last is no further than the chin. */
    private static final double[] SHOWN = {0.3, 0.6, 1};
    private static final double[] FOV = {42, 55, 70}, DOWN = {8, 0, 18, -10, 30};
    private static final int[] TURNS = {0, 1, -1, 2, -2, 3, -3, 4};
    /** A head smaller than this in the picture, as a share of half its height, is hard to make out. */
    private static final double CLEAR = 0.1;
    /** How much worse a view is in which the eyes of whoever speaks can't be seen. */
    private static final double EYES = 0.7;

    /**
     * A body at rest, in blocks as it is drawn.
     *
     * @param top    how high it reaches
     * @param face   how high the middle of its head is, and {@code head} how far that reaches each way
     * @param ahead  how far before its feet the head is, and {@code behind} how far back the tail reaches
     * @param wide   half its width
     * @param scale  how large it is drawn against its design, and {@code eyes} how well its eyes are seen past the rest of it, or null where that isn't known
     */
    public record Body(double top, double face, double ahead, double behind, double head, double wide, double scale, EyeSight eyes) {
        public Body(double top, double face, double ahead, double behind, double head, double wide) { this(top, face, ahead, behind, head, wide, 1, null); }

        public Body times(double by) { return new Body(top * by, face * by, ahead * by, behind * by, head * by, wide * by, scale * by, eyes); }

        public Body with(EyeSight eyes) { return new Body(top, face, ahead, behind, head, wide, scale, eyes); }

        /** A design at rest, a long neck and all, drawn at this scale. */
        public static Body of(Genome g, CreatureRig rig, double scale) {
            Vec3 head = rig.headPoint(false), tail = rig.spinePoint(0);
            double r = 0.1 + 1.4 * rig.radiusAt(1); // with a snout before it, and horns or ears over it
            return new Body(Math.max(rig.highest(), head.y() + r) + 0.2, head.y(), Math.max(0, head.z() + 0.4 * r), Math.max(0, -tail.z()) + rig.radiusAt(0), r, 1.3 * g.maxRadius()).times(scale);
        }

        /** Somebody without a design of ours. */
        public static Body plain(double high, double wide) { return new Body(high, high * 0.85, 0, wide / 2, Math.max(0.15, high * 0.13), wide / 2); }
    }

    /** What the world says about a view. */
    public interface Place {
        /** Whether nothing is between two spots. */
        boolean open(double[] a, double[] b);

        /** The nearest spot to this one where somebody can stand. {@code dir} is the way to the viewer. */
        double[] stand(double[] at, double[] dir);

        /** How full of leaves, walls and the like it is right before the viewer, 0 to 1. */
        double near(CampShots.Shot shot);
    }

    /** Somebody as they stand: their feet, the way they look (flat, one block long), and their body. */
    public record Stood(double[] feet, double[] way, Body body) {
        public double[] face() { return new double[]{feet[0] + way[0] * body.ahead, feet[1] + body.face, feet[2] + way[1] * body.ahead}; }

        /** How well their eyes are seen from a spot, 0 to 1, with nothing but their own body in the way. */
        public double eyes(double[] from) {
            if (body.eyes == null) return 1;
            double x = from[0] - feet[0], z = from[2] - feet[2];
            // The rig's +z is the way they look and its +x their right.
            return body.eyes.seen(new Vec3(z * way[0] - x * way[1], from[1] - feet[1], x * way[0] + z * way[1]).scale(1 / body.scale));
        }

        /** A spot they look at. */
        public double[] to() { return new double[]{feet[0] + way[0] * 8, feet[1], feet[2] + way[1] * 8}; }
    }

    /**
     * @param size     how much of its own size the player's body is drawn at
     * @param speaking the same for whoever speaks: less than 1 only under a roof that is too low for them
     */
    public record Talk(CampShots.Shot shot, Stood speaker, Stood you, double size, double speaking) {}

    /**
     * The best view of two who talk.
     *
     * @param feet  where the speaker stands
     * @param first the way from there to the viewer that is tried first
     * @param fixed whether the speaker can't be drawn smaller
     */
    public static Talk of(double[] feet, double[] first, Body speaker, Body you, double aspect, boolean fixed, Place place) {
        Talk best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int eighths : TURNS) for (double[] stands : STANDS) {
            double cost = CampShots.trouble(eighths, 0, 0) + stands[2];
            if (1 - cost <= most) continue;
            double[] dir = CampShots.turned(first, eighths);
            Talk t = stand(feet, dir, stands, speaker, you, fixed, place);
            if (!place.open(t.speaker.face(), t.you.face())) cost += 0.4; // a wall between them
            for (double shown : SHOWN) for (double fov : FOV) for (double down : DOWN) {
                CampShots.Shot s = shot(t.speaker, t.you, dir, shown, fov, down, aspect);
                double good = 1 - cost - cost(s, t.speaker, t.you, shown, fov, down);
                if (good <= most) continue;
                good -= hidden(s, t.speaker, t.you, place);
                if (good <= most) continue;
                most = good;
                best = new Talk(s, t.speaker, t.you, t.size, t.speaking);
            }
        }
        return best;
    }

    private static Talk stand(double[] feet, double[] dir, double[] stands, Body speaker, Body you, boolean fixed, Place place) {
        double[] toYou = way(dir, stands[0], -stands[1]), looks = way(dir, stands[0] + SPEAKER_TURNS, -stands[1]);
        double low = fixed ? 1 : roof(new Stood(feet, looks, speaker), place);
        Body s = speaker.times(low);
        double size = Math.clamp(1, LEAST * s.top / you.top, MOST * s.top / you.top);
        size = Math.min(size, 1.6 * Math.max(1, s.top) / Math.max(0.1, you.ahead + you.behind));
        double apart = 0.5 + s.ahead + s.head + (you.ahead + you.head) * size;
        double[] at = place.stand(new double[]{feet[0] + toYou[0] * apart, feet[1], feet[2] + toYou[1] * apart}, dir);
        double[] back = CampShots.dir(at[0], at[2], feet[0], feet[2], 0);
        double[] turned = {back[0] + dir[0] * PLAYER_TURNS, back[1] + dir[1] * PLAYER_TURNS};
        double len = Math.hypot(turned[0], turned[1]);
        Stood p = new Stood(at, new double[]{turned[0] / len, turned[1] / len}, you.times(size));
        double under = roof(p, place);
        return new Talk(null, new Stood(feet, looks, s), under < 1 ? new Stood(at, p.way, p.body.times(under)) : p, size * under, low);
    }

    private static double[] way(double[] dir, double out, double side) {
        double[] to = CampShots.spot(new double[3], dir, out, side);
        double len = Math.hypot(to[0], to[2]);
        return new double[]{to[0] / len, to[2] / len};
    }

    /** How much of its size a body can have there without its head in the roof. */
    private static double roof(Stood who, Place place) {
        for (double by = 1; by > LOWEST; by -= 0.05) {
            Stood q = new Stood(who.feet, who.way, who.body.times(by));
            double[] face = q.face(), knee = up(who.feet, Math.min(0.6, q.body.top / 2));
            if (place.open(knee, up(who.feet, q.body.top)) && place.open(knee, new double[]{face[0], who.feet[1] + q.body.top, face[2]})) return by;
        }
        // It isn't the roof: they stand in something at any size.
        return place.open(up(who.feet, 0.3), up(who.feet, 1)) ? LOWEST : 1;
    }

    /** The nearest view that has both heads in it, clear of the words, and as much more of the bodies as is asked for. */
    static CampShots.Shot shot(Stood speaker, Stood you, double[] dir, double shown, double fov, double down, double aspect) {
        List<double[]> spots = new ArrayList<>();
        for (Stood q : List.of(speaker, you)) {
            double[] f = q.face();
            double r = q.body.head;
            for (double side : new double[]{-r, r}) for (double by : new double[]{-r, r}) spots.add(up(CampShots.spot(f, dir, 0, side), by));
            spots.add(new double[]{f[0], q.feet[1] + q.body.top, f[2]});
            if (shown < 1) for (double side : new double[]{-q.body.wide, q.body.wide}) spots.add(up(CampShots.spot(q.feet, dir, 0, side), q.body.top * shown));
        }
        return CampShots.whole(spots, dir, down, fov, aspect, TOP, BOTTOM);
    }

    private static double cost(CampShots.Shot s, Stood speaker, Stood you, double shown, double fov, double down) {
        double cost = 0.12 * (shown - SHOWN[0]) + 0.005 * (fov - FOV[0]) + 0.004 * Math.abs(down - DOWN[0]);
        for (Stood q : List.of(speaker, you)) {
            double seen = q.body.head / (Math.max(0.5, far(s.eye(), q.face())) * Math.tan(Math.toRadians(fov / 2)));
            cost += 0.2 * Math.max(0, 1 - seen / CLEAR);
        }
        return cost;
    }

    /** How much is in the way of a view: walls before the faces or the bodies, one body before the other's face, and the viewer in either. */
    private static double hidden(CampShots.Shot s, Stood speaker, Stood you, Place place) {
        double[] eye = s.eye();
        double bad = 1.2 * place.near(s);
        for (Stood q : List.of(speaker, you)) {
            double[] f = q.face();
            if (!place.open(eye, f)) bad += 0.8;
            if (!place.open(eye, up(f, q.body.head))) bad += 0.2;
            if (!place.open(eye, up(q.feet, q.body.top * 0.5))) bad += 0.15;
            if (covers(q == speaker ? you : speaker, eye, f)) bad += 0.8;
            if (within(q, eye, 0.6)) bad += 1.5;
        }
        // Their own snout, collar or staff may be before their eyes as well.
        return bad + EYES * (1 - speaker.eyes(eye)) + 0.25 * EYES * (1 - you.eyes(eye));
    }

    /** Whether a body is in the way from the viewer to a face. */
    public static boolean covers(Stood who, double[] eye, double[] face) {
        for (int i = 0; i <= 24; i++) {
            double k = i / 24.0;
            if (within(who, new double[]{eye[0] + (face[0] - eye[0]) * k, eye[1] + (face[1] - eye[1]) * k, eye[2] + (face[2] - eye[2]) * k}, 0)) return true;
        }
        return false;
    }

    /** Whether a spot is in a body, or no further than {@code by} from it: its trunk up to the back, and its neck and head. */
    public static boolean within(Stood who, double[] at, double by) {
        Body b = who.body;
        double x = at[0] - who.feet[0], z = at[2] - who.feet[2], y = at[1] - who.feet[1];
        double ahead = x * who.way[0] + z * who.way[1], aside = Math.abs(x * who.way[1] - z * who.way[0]);
        double back = Math.min(b.top, Math.max(b.top * 0.5, b.top - 2 * b.ahead)); // a neck that reaches out begins lower than it ends
        boolean trunk = ahead > -b.behind - by && ahead < b.ahead * 0.6 + by && aside < b.wide + by && y > -by && y < back + by;
        double k = b.ahead < 0.01 ? 1 : Math.clamp(ahead / b.ahead, 0, 1), middle = back + (b.face - back) * k;
        boolean neck = ahead > -by && ahead < b.ahead + b.head + by && aside < b.head + by && y > middle - b.head - by && y < Math.max(middle + b.head, k == 1 ? b.top : 0) + by;
        return trunk || neck;
    }

    private static double[] up(double[] at, double by) { return new double[]{at[0], at[1] + by, at[2]}; }

    private static double far(double[] a, double[] b) { return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2])); }
}
