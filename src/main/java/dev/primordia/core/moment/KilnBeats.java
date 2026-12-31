package dev.primordia.core.moment;

import java.util.ArrayList;
import java.util.List;

/**
 * When and where everything is as a town lights the Kiln ({@link VoyageBeats.Kind#KILN}): a hand on the cold hearth, eight fires and the column
 * they lean into, and then the galaxy from above, where the light runs out over the way the pilot came. Places are blocks from the hearth's foot,
 * with the viewer towards +z.
 */
public final class KilnBeats {
    private KilnBeats() {}

    /** A small flame comes up under the hand. The first of the eight fires, and how long after it each next one. The fires lean together. The view goes up over the galaxy, and the light sets out there. */
    public static final double FLAME = 1.1, FIRES = 4, NEXT = 0.2, LEANS = 5.7, ABOVE = 8, OUT = 8.6;
    /** Where the fires meet, over the hearth. */
    public static final double MEET = 31;
    /** The ground the forge stands on, below the hearth's foot. */
    public static final double FLOOR = -1;

    /** The forge's eight pillars' tops: x, y and z in blocks from the hearth. */
    public static final List<int[]> CAPS = caps();

    private static List<int[]> caps() {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            out.add(new int[]{(int) Math.round(Math.cos(a) * 9), i % 2 == 0 ? 9 : 6, (int) Math.round(Math.sin(a) * 9)});
        }
        return List.copyOf(out);
    }

    /** The second a fire lights. They go round, one after another. */
    public static double lights(int cap) { return FIRES + NEXT * cap; }

    /**
     * How high a fire stands, 1 being as it burns for good.
     *
     * @param burnt whether it burnt before: then it sinks as the hand goes down, and leaps up again
     */
    public static double fire(int cap, boolean burnt, double t) {
        double at = lights(cap), leap = Ease.out(at, at + 0.35, t), over = 0.6 * leap * (1 - Ease.soft(at + 0.35, at + 1.6, t));
        double low = burnt ? 1 - 0.85 * Ease.soft(0.3, 2.4, t) : 0;
        return low + (1 - low) * leap + over;
    }

    /** Whether the player's game shows a pillar's top as cold coal, whatever really burns there. */
    public static boolean cold(int cap, boolean burnt, double t) { return t < lights(cap) && (!burnt || t >= 1.6); }

    /** How strong the column is. */
    public static double column(double t) { return Ease.soft(LEANS, LEANS + 0.5, t); }

    // ---- who stands there -------------------------------------------------------------------------------------------

    /** Someone who stands there, and the way they face in degrees as a body turns. */
    public record Spot(double x, double z) {
        public double yaw() { return Math.toDegrees(Math.atan2(x, -z)); }
    }

    public static final Spot HERO = new Spot(-0.9, 2.1);
    /** Others of the town who came. */
    public static final List<Spot> OURS = List.of(new Spot(-3.4, 1.9), new Spot(-2.9, -1.2), new Spot(2.9, -1.7));
    /** One of each ally whose ship came all the way. */
    public static final List<Spot> ALLIES = List.of(new Spot(-6.4, -2), new Spot(4.2, -5.2), new Spot(-3.4, -6.2), new Spot(6.4, -2.2), new Spot(0.6, -6.6), new Spot(-6.4, 2.2));

    /** Where an ally's ship hangs over the forge, and, further off, the Gloam's where there is peace: x, y, z and its turn in degrees. */
    public static final double[][] SHIPS = {{-24, 27, -30, 60}, {31, 29, -38, -65}, {-6, 38, -58, 20}, {44, 40, -66, -40}},
            GLOAM = {{-62, 24, -92, 40}, {-8, 30, -118, 0}, {58, 22, -100, -35}};

    /** The eye and what it looks at, at a second before {@link #ABOVE}. */
    public static double[][] eye(double t) {
        if (t < FIRES - 0.2) {
            double k = Ease.line(0, FIRES, t);
            return new double[][]{{3.9 - 0.7 * k, 1.7, 7.9 - 1.0 * k}, {-1.2, 1.9 + 0.2 * k, -3.5}};
        }
        double k = Ease.line(FIRES - 0.2, ABOVE, t);
        return new double[][]{{-15.5 - 2 * k, 6.4 + 0.8 * k, 28 + 3 * k}, {0.6, 9 + 5 * Ease.soft(0, 1, k), -4}};
    }

    // ---- over the galaxy --------------------------------------------------------------------------------------------

    /** The light over the galaxy, in the galaxy's own lengths. It is past every star the view shows by the time the card is read. */
    public static LightRing galaxy(double radius) { return new LightRing(0, 0, 0, radius * 1.3, OUT, 3.6); }

    /** The second the light reaches a star so far from the Kiln. */
    public static double reaches(LightRing ring, double away) {
        if (away >= ring.far()) return ring.starts() + ring.lasts();
        // The way out is far * u * (1.35 - 0.35 u): solved for u.
        double u = (1.35 - Math.sqrt(1.35 * 1.35 - 1.4 * away / ring.far())) / 0.7;
        return ring.starts() + ring.lasts() * u;
    }
}
