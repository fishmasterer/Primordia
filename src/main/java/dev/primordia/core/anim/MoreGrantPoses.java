package dev.primordia.core.anim;

import dev.primordia.core.anim.ApexMotion.Beat;
import dev.primordia.core.anim.ApexMotion.Clip;
import dev.primordia.core.moment.GrantBeats;

import java.util.HashMap;
import java.util.Map;

import static dev.primordia.core.anim.ApexMotion.beat;
import static dev.primordia.core.anim.FightPose.Ch.*;

/** The clips of {@link GrantPoses} for the nine apexes that came after the first four. */
final class MoreGrantPoses {
    private MoreGrantPoses() {}

    static Map<String, Clip> with(Map<String, Clip> more, Map<String, Clip> first) {
        Map<String, Clip> all = new HashMap<>(first);
        all.putAll(more);
        return all;
    }

    private static Clip clip(Beat... b) { return new Clip(false, b); }

    /** What a player does before the power lands: looks up at it, is filled; or stays wary, swells and cries out. */
    private static Clip gift(Beat... b) {
        double flows = (GrantBeats.FLOWS - GrantBeats.LANDS) * 20, start = -GrantBeats.LANDS * 20;
        return joined(new Beat[]{beat(start, HEAD, -0.1), beat(start + 34, HEAD, -0.05), beat(flows, HEAD, -0.25), beat(flows + 22, HEAD, -0.3, LEAN, 0.06), beat(-10, HEAD, -0.35, LEAN, 0.1, JAW, 0.2)}, b);
    }

    private static Clip prize(Beat... b) {
        double flows = (GrantBeats.FLOWS - GrantBeats.LANDS) * 20, start = -GrantBeats.LANDS * 20;
        return joined(new Beat[]{beat(start, SINK, 0.12, HEAD, 0.1, JAW, 0.2), beat(flows - 4, SINK, 0.1, HEAD, 0.08, JAW, 0.15), beat(flows + 20, LEAN, 0.06, HEAD, -0.2, JAW, 0.3, TAIL, 0.2), beat(-14, LEAN, 0.14, HEAD, -0.4, JAW, 0.6, TAIL, 0.4)}, b);
    }

    private static Clip joined(Beat[] a, Beat[] b) {
        Beat[] all = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return new Clip(false, all);
    }

    /** Head thrown up, proud, for the rest of it. */
    private static final Beat PROUD = beat(48, LEAN, 0.12, HEAD, -0.32, JAW, 0.5, TAIL, 0.4), FIERCE = beat(48, LEAN, 0.16, HEAD, -0.38, JAW, 0.75, TAIL, 0.5);

    static final Map<String, Clip> SHOWS = new HashMap<>(), SPIRITS = new HashMap<>(), HELPED = new HashMap<>(), FOUGHT = new HashMap<>();

    static {
        SHOWS.put("mantis", clip(beat(-1, ARMS, 1.5, SWAY, -0.8, TWIST, 0.25), beat(0, LEAN, 0.04, ARMS, 1.1, SWAY, 0.5, TWIST, -0.12, JAW, 0.4), beat(6, LEAN, 0.06, ARMS, 1.2, SWAY, 0.8, TWIST, -0.24), beat(16, LEAN, 0.1, ARMS, 1.5, SWAY, -0.8, TWIST, 0.24), beat(34, LEAN, 0.12, ARMS, 1.7, ELBOW, -0.6, HEAD, -0.2, JAW, 0.5)));
        SPIRITS.put("mantis", clip(beat(-4, ARMS, 1.9, ELBOW, -1.4, LEAN, 0.2), beat(0, LEAN, -0.1, REACH, 0.2, ARMS, 1.3, ELBOW, 0.2, SWAY, 0.7, JAW, 0.8), beat(6, LEAN, 0.1, ARMS, 1.4, SWAY, -0.9, JAW, 0.8), beat(12, LEAN, 0.06, ARMS, 1.2, SWAY, 0.8, JAW, 0.8), beat(26, LEAN, 0.22, ARMS, 2.2, WIDE, 0.6, ELBOW, -0.4, HEAD, -0.3, JAW, 1)));
        HELPED.put("mantis", gift(beat(-1, SPIN, 60, TWIST, 0.3, SINK, 0.12), beat(0, SPIN, 80, TWIST, 0.35, SINK, 0.14, HEAD, 0.1), beat(5, SPIN, -40, TWIST, -0.3, SINK, 0.08), beat(14, SPIN, -300, TWIST, -0.2, SINK, 0.06, TAIL, 0.4), beat(20, SPIN, -360), new Beat(48, FightPose.of(SPIN, -360, LEAN, 0.12, HEAD, -0.3, JAW, 0.4, TAIL, 0.4))));
        FOUGHT.put("mantis", prize(beat(-1, SPIN, 70, TWIST, 0.35, SINK, 0.2), beat(0, SPIN, 60, TWIST, 0.3, SINK, 0.18), beat(4, SPIN, -50, TWIST, -0.35, REACH, 0.14, JAW, 0.7), beat(9, SPIN, 50, TWIST, 0.35, REACH, 0.14, JAW, 0.7), beat(14, SPIN, -40, TWIST, -0.3, REACH, 0.16, JAW, 0.9), beat(24, LEAN, 0.1, HEAD, -0.2, JAW, 0.6), FIERCE));

        SHOWS.put("hart", clip(beat(-1, HEAD, 0.8, SINK, 0.1), beat(0, LEAN, 0.2, HEAD, -0.4, FEET, 0.6, JAW, 0.4), beat(10, LEAN, 0.26, HEAD, -0.42, FEET, 0.6, JAW, 0.4), beat(24, HEAD, -0.1), beat(48, LEAN, 0.04, HEAD, -0.25, JAW, 0.3, TAIL, 0.3)));
        SPIRITS.put("hart", clip(beat(-4, SINK, 0.2, HEAD, 0.95), beat(0, REACH, 0.18, HEAD, 0.4), beat(4, LEAN, 0.42, REACH, 0.14, HEAD, -0.5, FEET, 0.7, JAW, 0.6), beat(20, LEAN, 0.36, HEAD, -0.45, FEET, 0.6, JAW, 0.8), beat(40, LEAN, 0.2, HEAD, -0.35, FEET, 0.4, JAW, 0.9)));
        HELPED.put("hart", gift(beat(-1, SINK, 0.2, HEAD, 0.6), beat(0, REACH, 0.2, LEAN, -0.1, HEAD, 0.5), beat(6, REACH, 0.14, LEAN, -0.06, HEAD, 0.4), beat(18, HEAD, -0.2, LEAN, 0.06), beat(30, HEAD, 0.15, JAW, 0.2), PROUD));
        FOUGHT.put("hart", prize(beat(-1, SINK, 0.26, HEAD, 0.9), beat(0, SINK, 0.16, REACH, 0.16, HEAD, 0.6), beat(4, LEAN, 0.36, REACH, 0.14, HEAD, -0.7, JAW, 0.6, TAIL, -0.2), beat(18, LEAN, 0.28, HEAD, -0.65, JAW, 0.6), FIERCE));

        SHOWS.put("sun", clip(beat(-1, SINK, 0.1, HEAD, 0.2), beat(0, LEAN, 0.12, HEAD, -0.3, JAW, 1, FLARE, 1, TAIL, 0.5), beat(24, LEAN, 0.14, HEAD, -0.35, JAW, 1, FLARE, 1, TAIL, 0.6), beat(48, HEAD, -0.15, JAW, 0.1, FLARE, 0.8, TAIL, 0.3)));
        SPIRITS.put("sun", clip(beat(-4, LEAN, 0.24, FEET, 1, TWIST, 0.3, SPIN, 24), beat(0, LEAN, 0.04, REACH, 0.14, TWIST, -0.3, SPIN, -24, FEET, 0.4, JAW, 0.8, FLARE, 1), beat(14, LEAN, 0.2, HEAD, -0.3, JAW, 1, FLARE, 1, FEET, 0.3), beat(48, LEAN, 0.24, HEAD, -0.35, JAW, 1, FLARE, 1, TAIL, 0.6)));
        HELPED.put("sun", gift(beat(-1, SINK, 0.12, HEAD, 0.3), beat(0, LEAN, 0.16, HEAD, -0.5, JAW, 0.95, TAIL, 0.5), beat(24, LEAN, 0.18, HEAD, -0.52, JAW, 0.95, TAIL, 0.5), beat(34, HEAD, 0, JAW, 0.1), beat(56, LEAN, 0.05, HEAD, -0.15, JAW, 0.2, TAIL, 0.4)));
        FOUGHT.put("sun", prize(beat(-1, SPIN, 50, LEAN, 0.2, FEET, 1), beat(0, SPIN, 40, LEAN, 0.16, FEET, 1), beat(4, SPIN, -46, LEAN, -0.04, REACH, 0.14, JAW, 0.8, TWIST, -0.3), beat(12, SPIN, -30, REACH, 0.1, JAW, 0.9), beat(24, LEAN, 0.14, HEAD, -0.3, JAW, 1), FIERCE));

        SHOWS.put("dune", clip(beat(-1, SINK, 0.12, HEAD, 0.2, WORK, -1), beat(0, LEAN, 0.06, REACH, 0.1, WORK, 0.8, OVER, 0.4, JAW, 0.3), beat(16, LEAN, 0.1, HEAD, -0.2, WORK, 1, OVER, 0.3, JAW, 0.4), beat(48, LEAN, 0.08, HEAD, -0.2, WORK, -0.8, OVER, 0.4, JAW, 0.4)));
        SPIRITS.put("dune", clip(beat(-4, SINK, 0.2, OVER, 0.7, HEAD, 0.2), beat(0, LEAN, -0.2, REACH, 0.16, OVER, 1, WORK, -1, JAW, 0.8), beat(18, LEAN, -0.1, OVER, 0.95, WORK, -1, JAW, 0.8), beat(44, LEAN, 0.14, OVER, 0.5, HEAD, -0.3, WORK, -1, JAW, 1)));
        HELPED.put("dune", gift(beat(-1, SINK, 0.2, HEAD, 0.5, JAW, 0.7), beat(0, SINK, 0.22, HEAD, 0.55, JAW, 0.8), beat(5, SINK, 0.18, HEAD, 0.4, JAW, 0), beat(13, LEAN, 0.16, HEAD, -0.5, JAW, 0.2, TAIL, 0.4), beat(24, SINK, 0.08, HEAD, -0.35), beat(48, LEAN, 0.1, HEAD, -0.42, JAW, 0.3, TAIL, 0.4)));
        FOUGHT.put("dune", prize(beat(-1, SINK, 0.24, LEAN, 0.1, HEAD, 0.2), beat(0, SINK, 0.1, LEAN, -0.24, REACH, 0.18, HEAD, 0.4, TAIL, 1.2, JAW, 0.6), beat(16, LEAN, -0.2, REACH, 0.14, HEAD, 0.35, TAIL, 1.2, JAW, 0.6), FIERCE));

        SHOWS.put("colossus", clip(beat(-1, ARMS, 2.8, ELBOW, -0.5, LEAN, 0.1), beat(0, SINK, 0.16, ARMS, 0.8, ELBOW, -0.8, HEAD, 0.3, JAW, 0.4), beat(14, SINK, 0.12, ARMS, 0.8, ELBOW, -0.7, HEAD, 0.2), beat(34, LEAN, 0.04, ARMS, 1.9, WIDE, 0.8, HEAD, -0.3, JAW, 0.6), beat(56, ARMS, 0.5, WIDE, 0.3, HEAD, -0.15)));
        SPIRITS.put("colossus", clip(beat(-4, LEAN, 0.26, ARMS, 2.8, ELBOW, 0.1), beat(0, LEAN, -0.08, REACH, 0.14, ARMS, 1.6, ELBOW, -0.8, JAW, 0.8), beat(8, LEAN, -0.16, ARMS, 0.8, ELBOW, -0.6, JAW, 0.8), beat(26, LEAN, 0.2, ARMS, 2.3, WIDE, 0.8, ELBOW, 0.3, HEAD, -0.35, JAW, 1)));
        HELPED.put("colossus", gift(beat(-1, LEAN, 0.26, FEET, 1, HEAD, -0.3), beat(0, SINK, 0.22, LEAN, -0.14, HEAD, 0.5), beat(10, SINK, 0.16, LEAN, -0.1, HEAD, 0.35), beat(26, LEAN, 0.1, HEAD, -0.35, JAW, 0.3), PROUD));
        FOUGHT.put("colossus", prize(beat(-1, LEAN, 0.3, SPIN, 24, FEET, 0.8), beat(0, LEAN, 0.26, SPIN, 20, FEET, 0.8, HEAD, -0.3), beat(3, LEAN, -0.16, SPIN, -20, REACH, 0.16, HEAD, 0.3, JAW, 0.8), beat(14, LEAN, -0.06, REACH, 0.1, HEAD, 0.1, JAW, 0.5), FIERCE));

        SHOWS.put("stalker", clip(beat(-1, SINK, 0.3, HEAD, 0.2), beat(0, SINK, 0.28, TWIST, -0.3, CURL, -1.3, TAIL, 0.6), beat(8, SINK, 0.24, TWIST, 0.25, CURL, 1.2, TAIL, 0.6), beat(28, LEAN, 0.16, HEAD, -0.35, TAIL, 0.6, CURL, 0.4, JAW, 0.3), beat(52, SINK, 0.1, HEAD, -0.1, TAIL, 0.4, CURL, -0.5)));
        SPIRITS.put("stalker", clip(beat(-4, SINK, 0.34, HEAD, -0.4), beat(0, LEAN, -0.3, REACH, 0.16, HEAD, 0.2, TAIL, 0.9, JAW, 0.9, FEET, 0.6), beat(10, SINK, 0.24, HEAD, 0.1, TAIL, 0.8, JAW, 1), beat(34, LEAN, 0.2, HEAD, -0.35, TAIL, 0.8, JAW, 1)));
        HELPED.put("stalker", gift(beat(-1, SINK, 0.2, HEAD, 0.2, TWIST, 0.3), beat(0, LEAN, 0.2, HEAD, -0.5, TWIST, -0.2, TAIL, 0.7, JAW, 0.3), beat(14, LEAN, 0.22, HEAD, -0.6, TAIL, 0.6), beat(34, LEAN, 0.2, HEAD, -0.55, TAIL, 0.5, JAW, 0.2), PROUD));
        FOUGHT.put("stalker", prize(beat(-1, HOP, 2.6, FEET, 1, LEAN, 0.2), beat(0, HOP, 2.5, LEAN, -0.2, FEET, 1, HEAD, 0.4, TAIL, 0.9, JAW, 0.8), beat(3, HOP, 1.2, LEAN, -0.3, FEET, 0.8, HEAD, 0.4, TAIL, 1, JAW, 0.9), beat(5, SINK, 0.4, HEAD, 0.4, TAIL, 0.8, JAW, 0.6), beat(16, SINK, 0.3, HEAD, 0.2, TAIL, 0.5, JAW, 0.5), FIERCE));

        SHOWS.put("bellow", clip(beat(-1, SINK, 0.2, HEAD, 0.5, FLARE, 1), beat(0, LEAN, 0.14, HEAD, -0.35, JAW, 0.9, FLARE, 1), beat(20, LEAN, 0.14, HEAD, -0.3, JAW, 0.8, FLARE, 1), beat(48, LEAN, 0.04, HEAD, -0.1, JAW, 0.2, FLARE, 0.6)));
        SPIRITS.put("bellow", clip(beat(-4, SINK, 0.26, HEAD, 0.6, FLARE, 1), beat(0, LEAN, 0.2, REACH, 0.1, HEAD, -0.5, JAW, 1.1, FEET, 0.4), beat(30, LEAN, 0.22, REACH, 0.1, HEAD, -0.55, JAW, 1.15, FEET, 0.4), beat(56, LEAN, 0.1, HEAD, -0.2, JAW, 0.5)));
        HELPED.put("bellow", gift(beat(-1, SINK, 0.14, HEAD, 0.4), beat(0, LEAN, 0.08, HEAD, -0.2, JAW, 0.7), beat(4, HEAD, -0.05, JAW, 0.1), beat(8, LEAN, 0.08, HEAD, -0.2, JAW, 0.7), beat(12, HEAD, -0.05, JAW, 0.1), beat(24, HEAD, -0.2, YAW, 0.4), beat(38, HEAD, -0.2, YAW, -0.3), PROUD));
        FOUGHT.put("bellow", prize(beat(-1, SINK, 0.24, HEAD, 0.6), beat(0, LEAN, 0.16, HEAD, -0.5, JAW, 1), beat(16, LEAN, 0.16, HEAD, -0.5, JAW, 1), beat(26, SINK, 0.3, HEAD, 0.25, JAW, 0.2), beat(60, SINK, 0.26, HEAD, 0.15, JAW, 0.35, TAIL, 0.2)));

        SHOWS.put("elder", clip(beat(-1, SINK, 0.1, HEAD, 0.2), beat(0, LEAN, 0.1, HEAD, -0.3, JAW, 0.8, TAIL, 0.4), beat(18, LEAN, 0.12, HEAD, -0.35, JAW, 0.7, TAIL, 0.5, CURL, 0.5), beat(48, LEAN, 0.05, HEAD, -0.15, JAW, 0.2, TAIL, 0.3, CURL, -0.5)));
        SPIRITS.put("elder", clip(beat(-4, SINK, 0.16, TWIST, 0.4, CURL, 1.2, HEAD, 0.3), beat(0, LEAN, 0.1, REACH, 0.16, TWIST, -0.2, CURL, -0.8, HEAD, -0.2, JAW, 1), beat(20, LEAN, 0.2, HEAD, -0.35, JAW, 1, TAIL, 0.6), beat(48, LEAN, 0.22, HEAD, -0.35, JAW, 1, TAIL, 0.6, CURL, 0.5)));
        HELPED.put("elder", gift(beat(-1, SINK, 0.16, HEAD, 0.3), beat(0, HEAD, -0.2, JAW, 0.5), beat(10, HOP, 0.35, FEET, 0.6, HEAD, -0.2, TAIL, 0.3), beat(26, HOP, 0.7, FEET, 0.8, KICK, 0.4, HEAD, -0.25, TAIL, 0.5), beat(44, HOP, 0.6, FEET, 0.6, HEAD, -0.2, TAIL, 0.3), beat(64, HOP, 0.75, FEET, 0.8, KICK, 0.3, HEAD, -0.25, TAIL, 0.5)));
        FOUGHT.put("elder", prize(beat(-1, SPIN, 100, TWIST, 0.35, SINK, 0.2), beat(0, SPIN, 80, TWIST, 0.3, SINK, 0.2, CURL, 1), beat(6, SPIN, -200, TWIST, -0.3, CURL, -0.8, SINK, 0.12, JAW, 0.6), beat(12, SPIN, -360, JAW, 0.8), new Beat(48, FightPose.of(SPIN, -360, LEAN, 0.16, HEAD, -0.38, JAW, 0.8, TAIL, 0.5))));

        SHOWS.put("ribwalker", clip(beat(-1, SINK, 0.12, ARMS, 0.5, HEAD, 0.3), beat(0, LEAN, 0.06, ARMS, 1.6, ELBOW, 0.3, WIDE, 0.9, HEAD, -0.3, JAW, 0.5), beat(24, LEAN, 0.08, ARMS, 2.1, ELBOW, 0.4, WIDE, 0.8, HEAD, -0.35, JAW, 0.6), beat(52, ARMS, 0.8, WIDE, 0.5, HEAD, -0.15, JAW, 0.2)));
        SPIRITS.put("ribwalker", clip(beat(-4, SINK, 0.2, LEAN, -0.2, ARMS, 0.5, HEAD, 0.4), beat(0, LEAN, 0.12, ARMS, 1.6, ELBOW, 0.3, WIDE, 0.9, HEAD, -0.4, JAW, 0.8), beat(24, LEAN, 0.18, ARMS, 2.2, ELBOW, 0.4, WIDE, 1, HEAD, -0.45, JAW, 1), beat(50, LEAN, 0.2, ARMS, 2.4, ELBOW, 0.3, WIDE, 1.1, HEAD, -0.4, JAW, 1)));
        HELPED.put("ribwalker", gift(beat(-1, SINK, 0.18, HEAD, 0.4), beat(0, LEAN, 0.12, HEAD, -0.2, FEET, 0.6), beat(12, LEAN, 0.16, HEAD, -0.35, FEET, 0.6, YAW, 0.2), beat(26, LEAN, 0.1, HEAD, -0.3, YAW, -0.2), PROUD));
        FOUGHT.put("ribwalker", prize(beat(-1, SINK, 0.3, HEAD, 0.7), beat(0, SINK, 0.34, LEAN, -0.1, HEAD, 0.8), beat(6, LEAN, 0.2, HEAD, -0.5, JAW, 0.8, FEET, 0.4), beat(28, LEAN, 0.22, HEAD, -0.5, JAW, 0.9, FEET, 0.4), FIERCE));
    }
}
