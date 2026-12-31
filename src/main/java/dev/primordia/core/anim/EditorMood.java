package dev.primordia.core.anim;

import dev.primordia.core.companion.MoveRules;

/**
 * How the draft creature in the editor reacts to being edited, and the moves it can be asked to try in the test
 * pen. It turns edits into the same {@link Life} layer the game's creatures use, so a reaction in the editor is
 * the reaction the body will show in the world: a cheer for a new part, a flinch when one is taken off, a chomp
 * for a new mouth, a few steps on new legs, a shake after a repaint, and idle fidgets when left alone. It also
 * steadies where the head looks, so the creature can watch the cursor.
 *
 * <p>Timed in seconds from the screen's frame clock, not in game ticks: the editor runs while the game is
 * paused. No Minecraft imports.
 */
public final class EditorMood {
    /** Something the player just did to the body. */
    public enum Cue { ADDED, REMOVED, NEW_MOUTH, NEW_LEGS, PAINTED }

    /** A move asked for in the test pen. */
    public enum Move { BITE, EAT, CHEER, REST, SHAKE }

    static final double HURT = 0.5, CHEER = 1.4, CHEER_SHORT = 0.9, EAT = 1.6, SHAKE = 1.2, HAPPY = 4, STEPS = 1.6;
    /** A bite: the coil, the snap, and getting the breath back. */
    static final double BITE_TELL = 0.45, BITE_SNAP = 0.25, BITE_SPENT = 0.4;
    /** Left alone this long, the creature starts to fidget; then again after {@link #IDLE_GAP} to twice that. */
    static final double IDLE_FIRST = 5, IDLE_GAP = 6;
    /** The most the head turns to follow the cursor, radians. */
    public static final double MAX_LOOK_YAW = 0.7, MAX_LOOK_PITCH = 0.4;
    /** The cursor this many screen pixels from the head turns it all the way. */
    static final double LOOK_REACH = 90;

    private static final Personality.Act[] FIDGETS = {Personality.Act.LOOK_AROUND, Personality.Act.STRETCH,
            Personality.Act.YAWN, Personality.Act.SCRATCH, Personality.Act.HOP, Personality.Act.SHAKE};

    /** A reaction that plays once: how long it lasts and how far in it is. */
    private static final class Pulse {
        double length, at = -1;

        void start(double seconds) { length = seconds; at = 0; }
        void stop() { at = -1; }
        boolean playing() { return at >= 0; }
        void step(double dt) { if (at >= 0 && (at += dt) >= length) at = -1; }
        /** Rises over {@code in} seconds, holds, falls over {@code out}. */
        double hold(double in, double out) {
            if (at < 0) return 0;
            return smooth(Math.min(1, Math.min(at / in, (length - at) / out)));
        }
        /** One hump over the whole length. */
        double hump() { return at < 0 ? 0 : Math.sin(Math.PI * at / length); }
    }

    private final Pulse hurt = new Pulse(), cheer = new Pulse(), eat = new Pulse(), shake = new Pulse(), happy = new Pulse(),
            steps = new Pulse(), bite = new Pulse();
    private boolean resting;
    private double rest;
    private Personality.Act act = Personality.Act.NONE;
    private double actAt, actBlend, quiet, nextFidget = IDLE_FIRST;
    private int fidgets;
    private double lookYaw, lookPitch;

    /** The body was just edited. */
    public void react(Cue cue) {
        wake();
        switch (cue) {
            case ADDED -> { cheer.start(CHEER_SHORT); happy.start(HAPPY); }
            case REMOVED -> { hurt.start(HURT); cheer.stop(); happy.stop(); }
            case NEW_MOUTH -> { eat.start(EAT); happy.start(HAPPY); }
            case NEW_LEGS -> { steps.start(STEPS); happy.start(HAPPY); }
            case PAINTED -> shake.start(SHAKE);
        }
    }

    /** The player asked for a move. Asking a resting creature to rest again gets it up. */
    public void play(Move move) {
        boolean wasResting = resting;
        wake();
        switch (move) {
            case BITE -> bite.start(BITE_TELL + BITE_SNAP + BITE_SPENT);
            case EAT -> eat.start(EAT);
            case CHEER -> { cheer.start(CHEER); happy.start(HAPPY); }
            case REST -> resting = !wasResting;
            case SHAKE -> shake.start(SHAKE);
        }
    }

    /** Anything that should get the creature up and stop its fidgeting: an edit, a move, walking off. */
    public void wake() {
        resting = false;
        quiet = 0;
    }

    /**
     * @param held the player is holding the body (dragging a part or a handle): it gets up and stops fidgeting
     */
    public void update(double dt, boolean held) {
        dt = Math.max(0, Math.min(dt, 0.1));
        if (held) wake();
        for (Pulse p : new Pulse[]{hurt, cheer, eat, shake, happy, steps, bite}) p.step(dt);
        rest += ((resting ? 1 : 0) - rest) * (1 - Math.pow(resting ? 0.25 : 0.002, dt));

        boolean busy = held || resting || rest > 0.2 || hurt.playing() || cheer.playing() || eat.playing() || shake.playing()
                || steps.playing() || bite.playing();
        if (act != Personality.Act.NONE) {
            actAt += dt;
            actBlend += ((busy ? 0 : 1) - actBlend) * (1 - Math.pow(0.001, dt));
            if (actAt >= act.seconds || busy && actBlend < 0.05) {
                act = Personality.Act.NONE;
                actBlend = 0;
                quiet = 0;
                // Deterministic, so the wait differs from fidget to fidget without a random source.
                nextFidget = IDLE_GAP * (1 + ((fidgets * 7) % 5) / 4.0);
            }
        } else if (busy) {
            quiet = 0;
        } else if ((quiet += dt) >= nextFidget) {
            act = FIDGETS[(fidgets * 5 + 2) % FIDGETS.length];
            fidgets++;
            actAt = 0;
            actBlend = 0.2;
        }
    }

    /** The life layer for this frame. */
    public Life life(long seed) {
        double b = bite.playing() ? bite.at : -1;
        double windup = b < 0 || b >= BITE_TELL ? 0 : smooth(0.35 + 0.65 * b / BITE_TELL);
        double spent = b < BITE_TELL + BITE_SNAP ? 0 : 1 - (b - BITE_TELL - BITE_SNAP) / BITE_SPENT;
        double shaking = shake.hump();
        if (act == Personality.Act.SHAKE) shaking = Math.max(shaking, Math.sin(Math.PI * Math.min(1, actAt / act.seconds)) * actBlend);
        return new Life(hurt.hold(0.06, HURT - 0.06), eat.hold(0.25, 0.3), 0, cheer.hold(0.2, 0.35), rest, shaking, 1,
                happy.hold(0.5, 1.5), true, windup, MoveRules.Pose.REAR_BACK, Math.max(0, spent) * 0.6, 0,
                act, act == Personality.Act.NONE ? 0 : Math.min(1, actAt / act.seconds), actBlend, seed);
    }

    /** How a creature can be asked to hold itself for a picture. It doesn't hold still while it dances ({@link Dance}). */
    public enum Posed { STAND, STRIDE, CHEER, REAR, REST, DANCE }

    /** The life layer of a held pose: no grazing or other idles of its own, which would move it out of the pose. */
    public static Life posed(Posed p, long seed) {
        return new Life(0, 0, 0, p == Posed.CHEER ? 1 : 0, p == Posed.REST ? 1 : 0, 0, 1, 1, false, p == Posed.REAR ? 1 : 0,
                MoveRules.Pose.REAR_BACK, 0, 0, Personality.Act.NONE, 0, 0, seed);
    }

    /** The bite's swing, 0..1 while the jaws snap (the mesher's attack progress), else 0. */
    public double attack() {
        if (!bite.playing() || bite.at < BITE_TELL || bite.at >= BITE_TELL + BITE_SNAP) return 0;
        return (bite.at - BITE_TELL) / BITE_SNAP;
    }

    /** How much the body is trying out new legs, 0..1: the preview walks on the spot by this much. */
    public double stepping() {
        return steps.hold(0.25, 0.4);
    }

    public boolean resting() { return resting; }

    /** The idle fidget playing now, NONE between them. */
    public Personality.Act fidget() { return act; }

    /**
     * Where the head should turn to face the cursor.
     *
     * @param dx,dy the cursor's offset from the head on screen, pixels (y down)
     * @param rx,ry how one block to the creature's right looks on screen
     * @param ux,uy how one block up looks on screen
     * @return {yaw, pitch} in radians: yaw positive toward the creature's right, pitch positive down
     */
    public static double[] gaze(double dx, double dy, double rx, double ry, double ux, double uy) {
        double rl = Math.hypot(rx, ry), ul = Math.hypot(ux, uy);
        if (ul < 1e-6) return new double[]{0, 0};
        // Seen from the side, right and left fall on one screen line: the head turns less the flatter that gets.
        double side = Math.min(1, rl / ul);
        double yaw = rl < 1e-6 ? 0 : clamp((dx * rx + dy * ry) / rl / LOOK_REACH, -1, 1) * side * MAX_LOOK_YAW;
        double pitch = -clamp((dx * ux + dy * uy) / ul / LOOK_REACH, -1, 1) * MAX_LOOK_PITCH;
        return new double[]{yaw, pitch};
    }

    /** Eases the head toward {@code yaw} and {@code pitch}; a resting or busy creature looks straight ahead. */
    public void look(double yaw, double pitch, double dt) {
        boolean away = resting || rest > 0.2 || act != Personality.Act.NONE || eat.playing() || shake.playing() || bite.playing();
        double k = 1 - Math.pow(0.002, Math.max(0, Math.min(dt, 0.1)));
        lookYaw += ((away ? 0 : clamp(yaw, -MAX_LOOK_YAW, MAX_LOOK_YAW)) - lookYaw) * k;
        lookPitch += ((away ? 0 : clamp(pitch, -MAX_LOOK_PITCH, MAX_LOOK_PITCH)) - lookPitch) * k;
    }

    public double lookYaw() { return lookYaw; }
    public double lookPitch() { return lookPitch; }

    private static double smooth(double k) {
        k = clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
