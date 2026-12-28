package dev.primordia.core.civ.war;

import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.List;

/**
 * How a siege camp lies (docs/sieges.md): its plots in a row before the War Banner, on the side of the gate, and the troops and the
 * player behind it. The viewer looks over all of them at the gate. A place is {how far to the viewer, how far to their right}, from the
 * banner. No game classes.
 */
public final class CampGround {
    private CampGround() {}

    /** How far before the banner the plots are, how far apart, and half the side of one, in blocks. */
    public static final double BEFORE = 4, APART = 5, HALF = 2.1;
    /** The fire the troops stand round, how far round it, the player, and a tent. */
    public static final double[] FIRE = {1, 5.6}, YOU = {1.4, 1.5}, TENT = {1.2, -5.6};
    private static final double ROUND = 1.9;
    /** How high a wall and its battlements are taken to be, and the names over them. */
    public static final double WALL = 7;
    /** Where on the screen the near side of the plots and the top of the gate go at the furthest, and where it may go before the viewer steps back, from -1 at the bottom to 1 at the top. */
    private static final double LOW = -0.26, HIGH = 0.7, HIGHEST = 0.85;

    /** The way from the gate to the viewer. */
    public static double[] dir(double[] banner, double[] gate) { return CampShots.dir(gate[0], gate[2], banner[0], banner[2], 0); }

    /** The middle of a plot, of so many. */
    public static double[] plot(double[] banner, double[] dir, int i, int of) { return CampShots.spot(banner, dir, -BEFORE, (i - (of - 1) / 2.0) * APART); }

    /** Where {@code n} troops stand round the fire, the side to the viewer left open. */
    public static List<double[]> round(int n, double size) {
        double r = ROUND + 0.35 * Math.clamp(size - 1, 0, 1.5);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = n == 1 ? 0 : Math.toRadians(-125 + 250.0 * i / (n - 1));
            out.add(new double[]{FIRE[0] - Math.cos(a) * r, FIRE[1] + Math.sin(a) * r});
        }
        return out;
    }

    /** The view over the camp to the gate. */
    public static CampShots.Shot shot(double[] banner, double[] gate, int plots, double aspect) {
        double[] dir = dir(banner, gate);
        double away = Math.hypot(gate[0] - banner[0], gate[2] - banner[2]), top = gate[1] + WALL - banner[1], half = plots * APART / 2 + 0.2;
        double fov = 50, over = 0; // wider, and then from further off and higher up, where the gate stands close by or over the camp
        while (true) {
            double tall = Math.tan(Math.toRadians(fov / 2)), far = Math.max(8, half / (tall * aspect) - BEFORE + HALF) + over, high = 1.8 + 0.42 * far + over * 0.4;
            double low = Math.atan2(high, far + BEFORE - HALF), pitch = low - Math.atan(-LOW * tall), up = Math.atan2(high - top, far + away);
            if (Math.tan(pitch - up) > (fov < 62 ? HIGH : HIGHEST) * tall && over < 24) {
                if (fov < 62) fov += 2;
                else over++;
                continue;
            }
            double[] eye = CampShots.spot(banner, dir, far, 0), at = CampShots.spot(banner, dir, far - 10, 0);
            return new CampShots.Shot(new double[]{eye[0], eye[1] + high, eye[2]}, new double[]{at[0], at[1] + high - 10 * Math.tan(pitch), at[2]}, fov);
        }
    }

    /** One plot from nearer by, for what to build there. */
    public static CampShots.Shot plot(double[] middle, double[] dir, double aspect) {
        double far = Math.max(7.5, 9.5 / aspect);
        double[] eye = CampShots.spot(middle, dir, far, 1.5);
        return new CampShots.Shot(new double[]{eye[0], eye[1] + 4.2, eye[2]}, new double[]{middle[0], middle[1] + 0.3, middle[2]}, 50);
    }
}
