package dev.primordia.core.arena;

import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.List;

/**
 * How those who gather at a lair stand in the picture before a fight (docs/arenas.md): round a fire, each with their creatures on their own
 * side, before a gate of tusks with the apex behind it. A place is {how far to the viewer, how far to their right}, from the fire.
 */
public final class LairGround {
    private LairGround() {}

    /** The tusks at each side of the way in, the torches, and where the apex stands behind them. */
    public static final double[][] TUSKS = {{-5.5, 4.6}, {-8.5, 3.9}}, TORCHES = {{-4.2, 6.2}};
    public static final double[] APEX = {-13, 0};
    /** The largest a creature is drawn here, in blocks: giants stand smaller, so that all have room. */
    public static final double LARGEST = 2;

    /** Where a player stands, of so many: the first at the front on the left, then in front on the right, then behind them. */
    public static double[] player(int i, int of) {
        int side = i % 2 == 0 ? -1 : 1;
        if (of <= 2) return new double[]{0.3, side * 2.4};
        return new double[]{i < 2 ? 1.6 : -1.9, side * (i < 2 ? 2.5 : 2.9)};
    }

    /** Where the creatures of a player stand: beyond them, away from the fire. One who comes alone has them on both sides of it. */
    public static List<double[]> pack(int i, int of, int creatures) {
        double[] at = player(i, of);
        int side = i % 2 == 0 ? -1 : 1;
        List<double[]> out = new ArrayList<>();
        for (int k = 0; k < Math.min(creatures, ArenaPlan.PACK); k++)
            out.add(of == 1 ? new double[][]{{0.3, 2.6}, {-1.2, -5.2}, {-1.2, 5.4}}[k]
                    : of == 2 ? new double[][]{{1.2, side * 5.3}, {-2, side * 5}, {-0.8, side * 8}}[k]
                    : new double[]{at[0] - 0.4 + (k == 1 ? -1.8 : 0), at[1] + side * (2.9 + k * 1.2)});
        return out;
    }

    /** How far to each side somebody stands, at the most. */
    private static double half(int of) { return of == 1 ? 6.4 : of == 2 ? 6.6 : 7; }

    /** The view over the fire to the gate, from further off in a narrow window. */
    public static CampShots.Shot shot(double[] fire, double[] dir, int of, double aspect) {
        double fov = 50, tall = Math.tan(Math.toRadians(fov / 2)), far = Math.max(8.5, half(of) / (tall * aspect) - 1), high = 2.2 + 0.38 * far;
        double[] eye = CampShots.spot(fire, dir, far, 0), at = CampShots.spot(fire, dir, -3, 0);
        return new CampShots.Shot(new double[]{eye[0], eye[1] + high, eye[2]}, new double[]{at[0], at[1] + 1.1, at[2]}, fov);
    }
}
