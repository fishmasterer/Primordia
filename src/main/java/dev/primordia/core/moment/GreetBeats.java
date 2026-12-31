package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.List;

/**
 * An empire meets a town for the first time, and has heard how it won Civilization: its ships come in ahead of the pilot and stand as it feels
 * ({@link dev.primordia.core.voyage.StarMemory#firstMeeting}). Nobody loses the controls. Places are in blocks from where the pilot was: right,
 * up, and on ahead.
 */
public final class GreetBeats {
    private GreetBeats() {}

    /** What they have heard. A new one goes last: its place is what is sent. */
    public enum Heard { FORCE, INFLUENCE, TRADE, UNION }

    /** How they stand, by what the first memory is worth. */
    public enum Stand {
        /** They greet in the way the town won. */
        FULL(30, false),
        /** One comes forward and dips its nose. */
        COMES(60, false),
        WAITS(60, false),
        /** They turn side on, with shields up. */
        SIDE(80, true),
        /** They keep between the pilot and their world. */
        WARY(100, true);

        /** Blocks off, and whether their shields are up. */
        public final double off;
        public final boolean shields;

        Stand(double off, boolean shields) {
            this.off = off;
            this.shields = shields;
        }

        public static Stand of(double worth) { return worth >= 12 ? FULL : worth >= 3 ? COMES : worth > -3 ? WAITS : worth > -12 ? SIDE : WARY; }
    }

    /** Seconds in all, by when they have come, and when they leave again. */
    public static final double LENGTH = 11, COME = 2.4, LEAVE = 9;

    /**
     * One of their ships.
     *
     * @param turn  degrees its nose is turned to the right from straight ahead, so 180 faces the pilot
     * @param dip   degrees its nose is down
     */
    public record Ship(double right, double up, double ahead, double turn, double dip) {}

    /** Where they are at a second. {@code few} is for a machine with less to give. */
    public static List<Ship> ships(Stand stand, Heard heard, double t, boolean few) {
        List<Ship> out = new ArrayList<>();
        double here = Ease.out(0, COME, t), gone = Ease.in(LEAVE, LENGTH, t), far = 70 * (1 - here) + 80 * gone, up = 4 + 45 * gone;
        boolean full = stand == Stand.FULL, lane = full && heard == Heard.TRADE;
        if (lane) { // two lines, with the way between them left open
            int rows = few ? 2 : 3;
            for (int i = 0; i < rows; i++) for (int s = -1; s <= 1; s += 2) out.add(new Ship(s * 12, up, 22 + 15 * i + far, 180 - 14 * s * Ease.soft(COME, COME + 1, t), 0));
            return out;
        }
        int n = full && heard == Heard.UNION ? few ? 3 : 5 : few ? 2 : 3;
        for (int i = 0; i < n; i++) {
            double side = i - (n - 1) / 2.0, right = side * 15, ahead = stand.off + 4 * Math.abs(side) + far, turn = 180, dip = 0;
            boolean front = i == n / 2;
            switch (stand) {
                case FULL -> dip = 14 * nod(t, COME + 0.4);
                case COMES -> {
                    if (front) {
                        ahead -= 24 * Ease.soft(COME, COME + 1.6, t);
                        dip = 22 * nod(t, COME + 1.8);
                    }
                }
                case SIDE -> turn = 180 - 90 * Ease.soft(COME, COME + 1.5, t);
                case WARY -> right += 6 * Math.sin((t - COME) * 0.9) * Ease.soft(COME, COME + 1, t); // it doesn't leave the way open
                default -> {}
            }
            out.add(new Ship(right, up + (front ? 0 : 2), ahead, turn + (stand == Stand.SIDE ? 0 : 180 * Ease.soft(LEAVE - 1, LEAVE, t)), dip));
        }
        return out;
    }

    /** Down and up again, over two seconds. */
    private static double nod(double t, double from) { return Ease.soft(from, from + 0.7, t) * (1 - Ease.soft(from + 1.3, from + 2, t)); }

    /** How much of the greeting's light there is: after they have come, and gone before they leave. */
    public static double light(double t) { return Ease.soft(COME, COME + 0.6, t) * (1 - Ease.soft(LEAVE - 1.2, LEAVE - 0.2, t)); }

    /** Over a planet, one ship crosses the sky: right, up and ahead. */
    public static double[] crosses(double t) { return new double[]{-90 + 180 * t / LENGTH, 34 + 4 * Math.sin(Math.PI * t / LENGTH), 38}; }
}
