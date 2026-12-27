package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

/**
 * The meat-eater's way through the sea, so hunting is a game of its own and not just swimming into things and
 * biting. Three rules, each with a part that answers it, and three that keep a fight winnable ({@link #AIM},
 * {@link #maxChasers}, {@link #FLINCH_TICKS}):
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

    /** Blocks added on every side of a swimmer when aiming at it: it is drawn tiny, but isn't a pinprick to hit. */
    public static final float AIM = 0.25f;
    /** Ticks a bitten swimmer can't bite back (never an apex). */
    public static final int FLINCH_TICKS = 10;
    /** Ticks nothing new takes a Spawnling after a chaser died, was shaken off or gave up: 6 seconds. */
    public static final int REST_TICKS = 120;

    /** The most swimmers (apexes aside) that may chase one Spawnling at this growth step at once. */
    public static int maxChasers(int step) {
        return step < 2 ? 1 : 2;
    }

    /** Whether one more swimmer may take a Spawnling at this step, with this many on it and this long since one let go. */
    public static boolean mayChase(int step, int chasers, long ticksSinceLetGo) {
        return chasers < maxChasers(step) && ticksSinceLetGo >= REST_TICKS;
    }

    /** Mouth-first biting: how far off the look a Spawnling's front reaches, in degrees, how close counts as touching, and ticks between bites. */
    public static final double MOUTH_ANGLE = 50, MOUTH_TOUCH = 0.15;
    public static final int MOUTH_TICKS = 10;

    /**
     * Whether something touching a Spawnling is at its front.
     *
     * @param ahead    how far it lies along the look direction, in blocks
     * @param distance how far away it is, middle to middle
     */
    public static boolean mouthMeets(double ahead, double distance) {
        return distance < 1e-6 || ahead / distance >= Math.cos(Math.toRadians(MOUTH_ANGLE));
    }

    /** Whether the crowd rules, the flinch and the easy aim leave this kind out: the apexes play by their own rules. */
    public static boolean apex(MicroSwimmers.Kind kind) {
        return kind.role == MicroSwimmers.Role.APEX;
    }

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
