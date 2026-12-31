package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Clip;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing.Light;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the bodies hold themselves while a city becomes a town's ({@link CityBeats}). Seconds from its start. */
public final class CityPoses {
    private CityPoses() {}

    /** Watches the old banner fall, plants the new one and roars. */
    private static final Clip PLANTS = new Clip(false, beat(0, HEAD, -0.3), beat(26, HEAD, -0.3), beat(34, LEAN, 0.18, HEAD, -0.2), beat(CityBeats.PLANTED * 20, LEAN, -0.14, SINK, 0.18, HEAD, 0.3),
            beat(50, LEAN, 0.2, HEAD, -0.36, JAW, 1, TAIL, 0.5), beat(72, LEAN, 0.18, HEAD, -0.34, JAW, 0.9, TAIL, 0.5), beat(84, LEAN, 0.06, HEAD, -0.15, JAW, 0.2, TAIL, 0.3));
    /** One bows over the table and comes up again. */
    private static final Clip NODS = new Clip(false, beat(0, HEAD, -0.05), beat(6, HEAD, -0.05), beat(18, LEAN, -0.12, SINK, 0.08, HEAD, 0.45, TAIL, -0.1), beat(28, LEAN, -0.12, SINK, 0.08, HEAD, 0.45, TAIL, -0.1), beat(40, HEAD, -0.1, TAIL, 0.2));

    public static FightPose hero(Light way, double t) {
        return switch (way) {
            case INFLUENCE -> sings(0, t);
            case TRADE -> NODS.at((t - CityBeats.BOWS - 0.9) * 20);
            default -> PLANTS.at(t * 20);
        };
    }

    public static FightPose ruler(double t) { return NODS.at((t - CityBeats.BOWS) * 20); }

    /** One of the town's own: glad, each in its own way. */
    public static FightPose ours(Light way, int i, double t) { return way == Light.TRADE ? FightPose.of(ON, 1, HEAD, -0.1 + 0.03 * Math.sin(t * 2 + i), TAIL, 0.2) : cheers(i, t); }

    /** One of the city's own, {@code late} 0 to 1 of the way through its crowd. */
    public static FightPose theirs(Light way, int i, double late, double t) {
        if (way == Light.INFLUENCE) {
            double k = Ease.soft(joins(late), joins(late) + 0.4, t);
            return k < 0.01 ? FightPose.of(ON, 1, HEAD, -0.1) : t > CityBeats.PULLED ? cheers(i, t) : sings(i, t);
        }
        if (way == Light.TRADE) return t > CityBeats.SEALED ? cheers(i, t) : FightPose.of(ON, 1, HEAD, -0.05 + 0.03 * Math.sin(t * 1.7 + i));
        double k = Ease.soft(2.2 + late, 2.9 + late, t); // once it has come out
        return FightPose.of(ON, 1, LEAN, -0.28 * k, SINK, 0.34 * k, HEAD, 0.15 + 0.4 * k, TAIL, -0.2 * k);
    }

    /** When one of a crowd takes up the song. */
    public static double joins(double late) { return 0.4 + 2.6 * late; }

    private static FightPose sings(int i, double t) {
        double beat = Math.sin(t * 5 + i * 0.9);
        return FightPose.of(ON, 1, LEAN, 0.05 + 0.03 * beat, HEAD, -0.3 + 0.06 * beat, JAW, 0.35 + 0.3 * Math.abs(beat), TWIST, 0.14 * Math.sin(t * 2.5 + i * 0.9), TAIL, 0.4);
    }

    private static FightPose cheers(int i, double t) {
        double hop = Math.abs(Math.sin(t * 4.4 + i * 1.3));
        return i % 3 == 1 ? FightPose.of(ON, 1, HOP, 0.25 * hop, HEAD, -0.35, JAW, 0.3 + 0.3 * hop, TAIL, 0.5)
                : FightPose.of(ON, 1, LEAN, 0.1 + 0.08 * hop, HEAD, -0.32, TWIST, i % 3 == 0 ? 0 : 0.25 * Math.sin(t * 3 + i), JAW, 0.3 + 0.35 * hop, TAIL, 0.5);
    }
}
