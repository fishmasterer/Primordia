package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

/**
 * The meat-eater's way through the sea, so hunting is a game of its own and not just swimming into things and
 * biting. Three rules, each with a part that answers it:
 * <ul>
 *   <li><b>Strike.</b> A bite while sprint-swimming lands {@link #STRIKE} times as hard, so speed is a weapon and
 *       the jet fin pays off for hunters, like Spore's cell-stage charge parts.</li>
 *   <li><b>Shells.</b> A Shellmite's shell halves a bite unless the Spawnling has fangs or a snout barb to crack it,
 *       so those found parts do something beyond setting the diet.</li>
 *   <li><b>Escape.</b> A bitten Glimmerfry that survives darts away {@link #DART} blocks a tick for a moment, so a
 *       school is chased down, not nibbled where it stands.</li>
 * </ul>
 */
public final class SwimHunting {
    private SwimHunting() {}

    /** Bite multiplier for a strike (a bite while sprint-swimming). */
    public static final float STRIKE = 1.5f;
    /** Share of a bite a Shellmite's shell lets through without fangs or a barb. */
    public static final float SHELL = 0.5f;
    /** A bitten Glimmerfry's escape speed in blocks a tick. */
    public static final double DART = 0.45;

    /** A Spawnling bite after the strike and shell rules. */
    public static float bite(float base, boolean sprinting, MicroSwimmers.Kind target, Genome body) {
        float out = sprinting ? base * STRIKE : base;
        if (target == MicroSwimmers.Kind.SHELLMITE && !cracksShells(body)) out *= SHELL;
        return out;
    }

    /** Whether this body cracks shells: fangs (any tier) or a snout barb. */
    public static boolean cracksShells(Genome body) {
        if (body == null) return false;
        for (PartPlacement p : body.parts())
            if (p.partId().startsWith("primordia:mouth_fangs") || p.partId().equals(SwimParts.BARB)) return true;
        return false;
    }

    /** Whether a micro-swimmer of this kind darts away when bitten. */
    public static boolean darts(MicroSwimmers.Kind kind) {
        return kind == MicroSwimmers.Kind.GRAZER;
    }
}
