package dev.primordia.core.voyage.ship;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Where the view stands for the Galley's cooking screen, and where the dishes stand on the stove and the Larder beside it. */
public final class MealShots {
    private MealShots() {}

    /**
     * Where the view stands, what it looks at and the dishes from the left to the right.
     *
     * @param toward the way from the stove to the viewer, flat and one block long
     * @param size   how wide a dish is, in blocks
     * @param fov    how wide the view is, up and down (degrees)
     */
    public record Look(double[] eye, double[] at, List<double[]> dishes, double[] toward, double size, double fov) {}

    private static final double EYE = 1.85, LARDER_TOP = 1.005, STOVE_TOP = 0.88;
    /** The Larder that stands right beside a stove, if one does. */
    public static Optional<Rooms.Spot> beside(Rooms.Spot stove, Collection<Rooms.Spot> larders) {
        return larders.stream().filter(l -> l.y() == stove.y() && Math.abs(l.x() - stove.x()) + Math.abs(l.z() - stove.z()) == 1).min(CrewPaths.ORDER);
    }

    /** The view of {@code n} dishes, from a floor somebody could stand on, or empty where the stove has no room before it. */
    public static Optional<Look> look(Collection<Rooms.Spot> floor, Rooms.Spot stove, @Nullable Rooms.Spot larder, int n, CrewShots.Sight sight) {
        double mx = stove.x() + 0.5, mz = stove.z() + 0.5;
        if (larder != null) {
            mx = (mx + larder.x() + 0.5) / 2;
            mz = (mz + larder.z() + 0.5) / 2;
        }
        // Alone, a stove has all the dishes on it, small and seen from nearer: it may stand in a corner.
        double size = larder == null ? 0.19 : 0.42, best = larder == null ? 2 : 3, fov = larder == null ? 44 : 54;
        Look found = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Side d : new Side[]{Side.FRONT, Side.RIGHT, Side.BACK, Side.LEFT}) {
            if (larder != null && (larder.x() - stove.x()) * d.x + (larder.z() - stove.z()) * d.z != 0) continue; // from the front of both, never along them
            for (int far = 1; far <= 4; far++) {
                if (!floor.contains(step(stove, d, far)) || larder != null && !floor.contains(step(larder, d, far))) break;
                double[] eye = {mx + d.x * far, stove.y() + EYE, mz + d.z * far};
                List<double[]> dishes = new ArrayList<>();
                int seen = 0;
                for (int i = 0; i < n; i++) {
                    double by = (i - (n - 1) / 2.0) * size; // to the viewer's right
                    double x = mx + d.x * 0.15 + d.z * by, z = mz + d.z * 0.15 - d.x * by;
                    // The one in the middle reaches over both, so it stands on the higher.
                    boolean on = larder != null && Math.hypot(x - larder.x() - 0.5, z - larder.z() - 0.5) < Math.hypot(x - stove.x() - 0.5, z - stove.z() - 0.5) + 0.05;
                    double[] at = {x, stove.y() + (on ? LARDER_TOP : STOVE_TOP), z};
                    dishes.add(at);
                    if (sight.clear(eye, new double[]{at[0], at[1] + 0.15, at[2]})) seen++;
                }
                double good = 10 * seen - Math.abs(far - best);
                if (seen == 0 || good <= most) continue;
                most = good;
                found = new Look(eye, new double[]{mx, stove.y() + 1.12, mz}, List.copyOf(dishes), new double[]{d.x, d.z}, size, fov);
            }
        }
        return Optional.ofNullable(found);
    }

    private static Rooms.Spot step(Rooms.Spot s, Side d, int by) {
        return new Rooms.Spot(s.x() + d.x * by, s.y(), s.z() + d.z * by);
    }
}
