package dev.primordia.core.moment;

import dev.primordia.core.moment.GreetBeats.Ship;

import java.util.ArrayList;
import java.util.List;

/**
 * The way to the Kiln (docs/space-moments.md): allies come up beside a pilot whose drive charges for the Gloam's space, or turn back one by one where
 * there is peace, and at each stop there the Gloam's ships stand on both sides and look on. Nobody loses the controls. Places are in blocks from the
 * pilot, but for the lane's, which are from where they came in: right, up, and on ahead.
 */
public final class CrossBeats {
    private CrossBeats() {}

    /** A part of the way. A new one goes last: its place is what is sent. */
    public enum Part {
        /** At war, with allies: each comes up beside the pilot while the drive charges. */
        FLEET,
        /** At peace: they set out with the pilot, and turn back. */
        BACK,
        /** At peace, at a stop: the Gloam's ships on both sides, still. */
        LANE,
        /** Someone fired on the Gloam: every eye there goes bright, and then they are gone. */
        BROKEN
    }

    /** Seconds the ships beside a pilot are there at most; a jump ends it sooner. */
    public static final double LENGTH = 12;
    /** The second each ally comes up, on its own note of the sound. */
    private static final double[] COMES = {0.4, 0.9, 1.7, 2.5, 3.2};
    /** At peace, the second the first turns back, and how long after it the next. */
    private static final double TURNS = 1.6, NEXT = 1.1;

    /** Where ally {@code i} keeps: right, up, ahead. By turns to the right and to the left, each pair farther out and on. */
    private static double[] place(int i) {
        int side = i % 2 == 0 ? 1 : -1, row = i / 2;
        return new double[]{side * (13 + 6 * row), 1 + 2 * row, 14 + 9 * row};
    }

    /** The allies beside a pilot at a second, those who have come. */
    public static List<Ship> fleet(int allies, double t) {
        List<Ship> out = new ArrayList<>();
        for (int i = 0; i < Math.min(allies, COMES.length); i++) {
            if (t < COMES[i]) break;
            double[] at = place(i);
            double here = Ease.out(COMES[i], COMES[i] + 1.8, t), gone = Ease.in(LENGTH - 1.5, LENGTH, t);
            out.add(new Ship(at[0], at[1] - 5 * (1 - here), at[2] - 70 * (1 - here) + 110 * gone, 0, 0));
        }
        return out;
    }

    /** The allies who have not gone yet, at peace: the last to come is the first to turn. */
    public static List<Ship> back(int allies, double t) {
        List<Ship> out = new ArrayList<>();
        int n = Math.min(allies, COMES.length);
        for (int i = 0; i < n; i++) {
            double from = TURNS + NEXT * (n - 1 - i), side = i % 2 == 0 ? 1 : -1;
            if (t > from + 3) continue;
            double[] at = place(i);
            double turn = Ease.soft(from, from + 1.4, t), gone = Ease.in(from + 0.5, from + 3, t);
            out.add(new Ship(at[0] + side * (10 * turn + 14 * gone), at[1] + 3 * turn + 10 * gone, at[2] - 90 * gone, side * 165 * turn, 0));
        }
        return out;
    }

    /** Seconds until the last of so many has turned back. */
    public static double backLength(int allies) { return TURNS + NEXT * (Math.max(1, Math.min(allies, COMES.length)) - 1) + 3; }

    /** Where the Gloam's ships stand at a stop: right, up and ahead of where the pilot came in, with the way between them open. */
    public static List<double[]> lane(boolean few) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < (few ? 2 : 4); i++) for (int s = -1; s <= 1; s += 2) out.add(new double[]{s * (20 + 3 * (i % 2)), 3 * Math.sin(i * 2.1 + s), 46 + 26 * i});
        return out;
    }

    /** They look on until the pilot is past the last of them, this far off, or this many seconds. */
    public static final double LANE_FAR = 260, LANE_LENGTH = 90, LANE_GOES = 2.5, WARNING = 2;

    /** Whether the lane is done: the pilot, so far ahead of where they came in and so far off it in all, after this long. */
    public static boolean laneOver(double ahead, double off, double t, boolean few) {
        List<double[]> all = lane(few);
        return t > LANE_LENGTH || off > LANE_FAR || ahead > all.get(all.size() - 1)[2] + 30;
    }

    /** How bright their eyes are: dim, and at once full when somebody fired. */
    public static double eyes(double t, boolean broken) { return broken ? 1 : 0.28 + 0.06 * Math.sin(t * 1.3); }
}
