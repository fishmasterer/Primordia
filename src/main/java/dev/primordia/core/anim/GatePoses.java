package dev.primordia.core.anim;

import dev.primordia.core.civ.rival.CityFront.Kind;
import dev.primordia.core.civ.rival.RivalShow;
import dev.primordia.core.moment.Ease;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** How the people before a rival's gate hold themselves ({@link dev.primordia.core.civ.rival.CityFront}). Seconds from any time on. */
public final class GatePoses {
    private GatePoses() {}

    /** Seconds from one step of a drill to the next, which is the drum's beat too. */
    public static final double STEP = 2;

    /** @param nth which of them: 0 is the one who leads */
    public static FightPose of(Kind kind, int nth, double t) {
        return switch (kind) {
            case RAIDER -> nth == 10 ? drums(t) : nth == 0 ? calls(t) : drills(t);
            case PREACHER -> nth == 0 ? welcomes(t) : sings(nth, t);
            case TRADER -> nth == 0 ? welcomes(t) : FightPose.of(ON, 1, HEAD, 0.12 + 0.12 * Math.sin(t * 0.9 + nth * 2), YAW, 0.25 * Math.sin(t * 0.6 + nth), TAIL, 0.15 + 0.1 * Math.sin(t * 2 + nth));
            case BUILDER -> nth == 0 ? FightPose.of(ON, 1, LEAN, -0.1, REACH, 0.1, HEAD, -0.35 + 0.06 * Math.sin(t), JAW, Math.max(0, 0.3 * Math.sin(t * 3)), TAIL, 0.3) : works(nth, t);
            case HERMIT -> FightPose.of(ON, 1, HEAD, 0.35);
        };
    }

    /** All of them at once: down, lunge, and back. */
    private static FightPose drills(double t) {
        double u = t % STEP / STEP, out = bump(u, 0.12, 0.42), down = bump(u, 0, 0.2);
        return FightPose.of(ON, 1, LEAN, 0.06 + 0.3 * out, REACH, 0.4 * out, STEP_, 0.35 * out, SINK, 0.16 * down, HEAD, -0.15 * out, JAW, 0.5 * out, TAIL, 0.1 + 0.2 * out);
    }

    private static final FightPose.Ch STEP_ = FightPose.Ch.STEP;

    private static FightPose calls(double t) {
        double u = t % STEP / STEP, k = bump(u, 0, 0.3);
        return FightPose.of(ON, 1, LEAN, 0.12 * k, HEAD, -0.1 - 0.3 * k, JAW, 0.9 * k, TAIL, 0.3);
    }

    private static FightPose drums(double t) {
        double k = bump(t % (STEP / 2) / (STEP / 2), 0, 0.5);
        return FightPose.of(ON, 1, LEAN, 0.2 * k, HEAD, 0.35 - 0.3 * k, TAIL, 0.2);
    }

    public static FightPose welcomes(double t) {
        double k = 0.5 + 0.5 * Math.sin(t * 1.4);
        return FightPose.of(ON, 1, LEAN, 0.1 + 0.12 * k, HEAD, -0.25, ROLL, 0.12 * Math.sin(t * 1.4), JAW, 0.15 + 0.3 * k, TAIL, 0.45);
    }

    public static FightPose sings(int i, double t) {
        double beat = Math.sin(t * 2.6 + i * 0.3);
        return FightPose.of(ON, 1, LEAN, 0.05 + 0.03 * beat, HEAD, -0.32 + 0.05 * beat, JAW, 0.3 + 0.25 * Math.abs(beat), TWIST, 0.1 * Math.sin(t * 1.3), TAIL, 0.35);
    }

    private static FightPose works(int i, double t) {
        double k = bump((t * 0.8 + i * 0.37) % 1, 0.2, 0.7);
        return FightPose.of(ON, 1, LEAN, 0.16 * (1 - k), REACH, 0.12 * k, HEAD, -0.1 + 0.5 * k, TAIL, 0.1);
    }

    // ---- a rival's move ({@link dev.primordia.core.civ.rival.RivalShow}) -------------------------------------------------------

    public static FightPose watches(double t) { return FightPose.of(ON, 1, LEAN, 0.08, HEAD, -0.12, YAW, 0.3 * Math.sin(t * 0.7), TAIL, 0.1); }

    public static FightPose crouches(double t) { return FightPose.of(ON, 1, SINK, 0.32, HEAD, -0.1 + 0.04 * Math.sin(t), TAIL, -0.1); }

    public static FightPose runs() { return FightPose.of(ON, 1, LEAN, -0.06, HEAD, 0.05, TAIL, 0.4); }

    public static FightPose rests(int i, double t) { return FightPose.of(ON, 1, SINK, 0.4, HEAD, 0.1 + 0.05 * Math.sin(t * 0.8 + i), CURL, 0.4); }

    public static FightPose stands(int i, double t) { return FightPose.of(ON, 1, HEAD, -0.1 + 0.03 * Math.sin(t * 1.3 + i), YAW, 0.12 * Math.sin(t * 0.5 + i * 2), TAIL, 0.1); }

    /** Now and then it leans in and shouts at the wall. */
    public static FightPose threatens(int i, double t) {
        double k = bump((t * 0.22 + i * 0.29) % 1, 0, 0.3);
        return FightPose.of(ON, 1, LEAN, 0.05 + 0.1 * k, REACH, 0.15 * k, HEAD, -0.08 - 0.25 * k, JAW, 0.8 * k, TAIL, 0.1 + 0.3 * k);
    }

    public static FightPose listens(int i, double t) { return FightPose.of(ON, 1, HEAD, -0.16 + 0.06 * Math.sin(t * 1.6 + i), TWIST, 0.06 * Math.sin(t * 1.2 + i), TAIL, 0.2 + 0.1 * Math.sin(t * 2 + i)); }

    public static FightPose dances(int i, double t) {
        double hop = Math.abs(Math.sin(t * 3 + i));
        return FightPose.of(ON, 1, HOP, 0.16 * hop, TWIST, 0.2 * Math.sin(t * 3 + i), HEAD, -0.25, JAW, 0.2 * hop, TAIL, 0.45);
    }

    public static FightPose carries(int i, double t) {
        double k = bump((t * 0.3 + i * 0.5) % 1, 0, 0.6);
        return FightPose.of(ON, 1, LEAN, -0.14 * k, HEAD, 0.4 * k - 0.05, TAIL, 0.1);
    }

    public static FightPose cheers(int i, double t) {
        double hop = Math.abs(Math.sin(t * 4.4 + i * 1.3));
        return i % 3 == 1 ? FightPose.of(ON, 1, HOP, 0.25 * hop, HEAD, -0.35, JAW, 0.3 + 0.3 * hop, TAIL, 0.5) : FightPose.of(ON, 1, LEAN, 0.1 + 0.08 * hop, HEAD, -0.32, JAW, 0.3 + 0.35 * hop, TAIL, 0.5);
    }

    /** Head down, tail down. */
    public static FightPose slinks(double t) { return FightPose.of(ON, 1, HEAD, 0.42 + 0.03 * Math.sin(t * 2), LEAN, -0.05, TAIL, -0.35); }

    public static FightPose kneels(double t) { return FightPose.of(ON, 1, LEAN, -0.3, SINK, 0.34, HEAD, 0.5 + 0.02 * Math.sin(t), TAIL, -0.2); }

    /** A ruler before the gate of a town it hates: it takes hold, snaps, throws down, plants, and says what it came to say in its own way. */
    public static FightPose scorns(Kind kind, double t) {
        double grabs = Ease.soft(5.4, 6.1, t) * (1 - Ease.soft(RivalShow.SNAPS, RivalShow.SNAPS + 0.2, t)), throwsIt = bump(t, RivalShow.SNAPS + 0.2, RivalShow.THROWS + 0.6), plants = bump(t, RivalShow.PLANTS - 0.6, RivalShow.PLANTS + 0.4),
                says = Ease.soft(RivalShow.ROARS - 0.2, RivalShow.ROARS + 0.2, t) * (1 - Ease.soft(RivalShow.GOES - 1, RivalShow.GOES - 0.3, t));
        FightPose base = FightPose.of(ON, 1, LEAN, 0.14 * grabs - 0.2 * throwsIt - 0.12 * plants, SINK, 0.16 * plants, REACH, 0.2 * grabs, HEAD, -0.1 - 0.25 * grabs + 0.5 * throwsIt + 0.3 * plants, JAW, 0.6 * grabs, TAIL, 0.2);
        if (kind == Kind.PREACHER) return base.plus(sings(0, t), says);
        if (kind == Kind.TRADER) return base.plus(FightPose.of(LEAN, -0.1, HEAD, 0.35, REACH, 0.1, ROLL, 0.15), says);
        return base.plus(FightPose.of(LEAN, 0.28, HEAD, -0.35, JAW, 1, FLARE, 1, TAIL, 0.35), says);
    }

    /**
     * How a ruler bears itself to one who has come to talk: what its kind does as they come, and then how it stands. One who can't bear their
     * town shows that instead.
     */
    public static FightPose rules(Kind kind, boolean angry, double t) {
        double comes = bump(t, 0.3, 1.7), wild = angry ? bump(t, 0.3, 2.1) : 0, sulks = angry ? Ease.soft(0.3, 1.5, t) : 0, breath = 0.02 * Math.sin(t * 1.4);
        return switch (kind) {
            // Wide, low, the head forward. It stamps once and looks one over, or roars.
            case RAIDER -> FightPose.of(ON, 1, SINK, 0.14, LEAN, -0.04 + 0.26 * wild, REACH, 0.1, HEAD, 0.08 + breath - 0.4 * wild, JAW, wild, PAW, angry ? 0 : comes, YAW, angry ? 0 : 0.3 * bump(t, 1.8, 4) - 0.3 * bump(t, 4, 6), TAIL, 0.15 + 0.3 * wild);
            // Tall, its neck long. It opens up to one, or turns its back.
            case PREACHER -> FightPose.of(ON, 1, LEAN, 0.12 + 0.1 * comes * (1 - sulks), HEAD, -0.2 + breath + 0.3 * sulks, WIDE, 0.9 * comes * (1 - sulks), FLARE, comes * (1 - sulks), SPIN, 150 * sulks, TAIL, 0.3);
            // Leans over its table. It nods, and counts while it talks, or sweeps the lot aside.
            case TRADER -> FightPose.of(ON, 1, LEAN, -0.1, REACH, 0.08, HEAD, 0.12 + 0.3 * (angry ? 0 : bump(t, 0.3, 0.9) + bump(t, 0.9, 1.5)) + 0.05 * Math.max(0, Math.sin(t * 2.6)), TWIST, 0.6 * wild, ROLL, 0.08, TAIL, 0.1);
            // Looks up at its city. It points at what goes up, or goes back to its work.
            case BUILDER -> FightPose.of(ON, 1, LEAN, 0.06 - 0.12 * sulks, REACH, 0.14 * comes * (1 - sulks), HEAD, -0.36 + breath + 0.6 * sulks, YAW, 0.45 * (1 - sulks), SPIN, 70 * sulks, TAIL, 0.2);
            // Half turned away. It takes its time to look at one, or doesn't.
            case HERMIT -> FightPose.of(ON, 1, SPIN, 55 + 45 * sulks - 25 * Ease.soft(1.6, 2.6, t) * (1 - sulks), SINK, 0.06, HEAD, 0.14 + breath, YAW, -0.5 * Ease.soft(1.6, 2.6, t) * (1 - sulks), TAIL, -0.1);
        };
    }

    /** Up from the first and down again by the second, 0 to 1. */
    private static double bump(double u, double a, double b) { return u <= a || u >= b ? 0 : Math.sin(Math.PI * (u - a) / (b - a)); }
}
