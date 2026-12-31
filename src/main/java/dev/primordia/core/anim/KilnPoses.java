package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Clip;
import dev.primordia.core.moment.KilnBeats;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the bodies hold themselves while the Kiln is lit ({@link KilnBeats}). Seconds from its start. */
public final class KilnPoses {
    private KilnPoses() {}

    /** Reaches for the hearth, starts back a little as the flame comes, and looks up as the fires go round. */
    private static final Clip LIGHTS = new Clip(false, beat(0, HEAD, -0.05, REACH, 0.05), beat(14, LEAN, 0.05, REACH, 0.4, HEAD, 0.1, TAIL, 0.2), beat(KilnBeats.FLAME * 20, LEAN, 0.05, REACH, 0.42, HEAD, 0.1, TAIL, 0.2),
            beat(34, REACH, 0.3, HEAD, -0.12, TAIL, 0.3), beat(76, REACH, 0.28, HEAD, -0.15, TAIL, 0.3), beat(96, HEAD, -0.4, JAW, 0.15, TAIL, 0.4), beat(118, LEAN, 0.14, HEAD, -0.42, JAW, 0.8, TAIL, 0.5), beat(150, LEAN, 0.12, HEAD, -0.42, JAW, 0.6, TAIL, 0.5));

    public static FightPose hero(double t) { return LIGHTS.at(t * 20); }

    /** Whoever came with them: still at the hearth, then their heads follow the fires up. */
    public static FightPose stands(int i, double t) {
        double up = dev.primordia.core.moment.Ease.soft(KilnBeats.FIRES + 0.2 + 0.15 * (i % 4), KilnBeats.FIRES + 1 + 0.15 * (i % 4), t), glad = dev.primordia.core.moment.Ease.soft(KilnBeats.LEANS, KilnBeats.LEANS + 0.6, t);
        return FightPose.of(ON, 1, HEAD, -0.02 - 0.36 * up + 0.02 * Math.sin(t * 1.6 + i), TAIL, 0.15 + 0.3 * up, JAW, 0.35 * glad * Math.abs(Math.sin(t * 3 + i)), LEAN, 0.06 * glad);
    }
}
