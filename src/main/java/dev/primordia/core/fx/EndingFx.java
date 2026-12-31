package dev.primordia.core.fx;

import dev.primordia.core.civ.Ending;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.EndingBeats;

import java.util.List;

/** The flags of an ending ({@link EndingBeats}), cut from the game's own blocks and only drawn: the last banner as it climbs, one over each city in sight, and each ally's own behind its ruler. */
public final class EndingFx {
    private EndingFx() {}

    /**
     * One city's flag.
     * @param x    where its light is seen, from the middle, and {@code y} the height of what stands there
     * @param from the second it goes up
     */
    public record Flag(double x, double y, double z, double from) {}

    /**
     * @param x      the middle, less the view's place
     * @param dye    the town's
     * @param rulers where they stand, and {@code dyes} what each one flies
     */
    public static void draw(FxPen pen, double x, double y, double z, Ending ending, String dye, double top, List<Flag> cities, List<CityBeats.Spot> rulers, List<String> dyes, double t) {
        if (ending != Ending.UNION) {
            double up = Ease.soft(EndingBeats.CLIMBS, EndingBeats.OPENS - 0.2, t);
            CityFx.planted(pen, x, y + Ease.mix(top * 0.35, top - 1, up), z, 5.6, 4.6, 2.8, dye, t);
            for (Flag f : cities) {
                double k = Ease.out(0, 0.6, t - f.from);
                if (k > 0.02) CityFx.planted(pen, x + f.x, y + f.y - 5 * (1 - k), z + f.z, 13, 10, 6, dye, t + f.x);
            }
            return;
        }
        for (int i = 0; i < rulers.size(); i++) {
            CityBeats.Spot s = rulers.get(i);
            if (s != null) CityFx.planted(pen, x + s.x() * 1.17, y + s.y(), z + s.z() * 1.17, 4.4, 1.8, 1.1, dyes.get(i), t + i);
        }
    }
}
