package dev.primordia.core.dwell;

import java.util.List;
import java.util.Set;

/**
 * The light of a body that glows, as it is drawn ({@code docs/elements.md}). It is only a picture: whether it is Dark
 * goes by {@link Elements.Body#sense}, and what spawns or grows by the world's own light. The two agree at
 * {@link Elements#GLOW_RANGE}, where this light has fallen to the least that isn't Dark. Pure.
 */
public final class GlowLight {
    private GlowLight() {}

    /** Light at the body itself. A torch has 14. */
    public static final double AT_BODY = 11;
    /** Light lost with each block away. */
    private static final double FALLS = (AT_BODY - Elements.DARK_BELOW) / Elements.GLOW_RANGE;
    /** Blocks to where there is none of it left. */
    public static final double REACH = AT_BODY / FALLS;

    /** At most this many bodies give light at once, with so many lights between them, and none further than this from the eye. */
    public static final int MOST = 8, MOST_LIGHTS = 12;
    public static final double SEEN = 32;
    /** A body's light moves when the body is this far from where it was last lit. */
    public static final double STEP = 1;
    /** One that is lit already counts as this much nearer than it is, so that a school doesn't take turns. */
    public static final double KEEPS = 4;

    /** Where a body gives light, and how strong it is there. */
    public record Spot(double x, double y, double z, double power) {
        public Spot(double x, double y, double z) { this(x, y, z, AT_BODY); }

        public double distance(double ox, double oy, double oz) {
            double dx = ox - x, dy = oy - y, dz = oz - z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Where its light belongs now that the body is at {@code now}: here still, until it has gone a whole step. */
        public Spot follow(Spot now) { return now.power == power && distance(now.x, now.y, now.z) < STEP ? this : now; }
    }

    public static double at(double distance) { return at(AT_BODY, distance); }

    /** The light so far from one that is {@code power} strong: a weaker one falls off as fast, and so ends sooner. */
    public static double at(double power, double distance) { return Math.max(0, power - FALLS * distance); }

    /** The strongest light at a point, 0 to {@link #AT_BODY}. Lights don't add up, as the world's own don't. */
    public static double at(List<Spot> spots, double x, double y, double z) {
        double most = 0;
        for (int i = 0; i < spots.size(); i++) most = Math.max(most, at(spots.get(i).power, spots.get(i).distance(x, y, z)));
        return most;
    }

    /** One chunk section, by its place in the grid of sections. */
    public record Section(int x, int y, int z) {}

    /** Adds every section with a block the spot lights. Smooth light looks at the next block over, so one more counts. */
    public static void touched(Spot s, Set<Section> into) {
        double r = s.power / FALLS + 1;
        for (int x = section(s.x - r); x <= section(s.x + r); x++)
            for (int y = section(s.y - r); y <= section(s.y + r); y++)
                for (int z = section(s.z - r); z <= section(s.z + r); z++) {
                    // The nearest point of the section to the light.
                    double nx = nearest(s.x, x), ny = nearest(s.y, y), nz = nearest(s.z, z);
                    Section at = new Section(x, y, z);
                    if (s.distance(nx, ny, nz) < r) into.add(at);
                }
    }

    private static int section(double block) { return (int) Math.floor(block / 16); }

    private static double nearest(double at, int section) { return Math.clamp(at, section * 16.0, section * 16.0 + 16); }
}
