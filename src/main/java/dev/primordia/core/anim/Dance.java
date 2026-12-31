package dev.primordia.core.anim;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.companion.MoveRules;

import java.util.ArrayList;
import java.util.List;

/**
 * How a body dances in the editor's test pen, as Spore's creatures do in its test drive. The body picks the steps: legs, arms,
 * wings and a tail each add one, and every body can sway and turn about. A step lasts {@link #BEATS} beats of the tune that
 * plays, and starts and ends at rest, so any can follow any. No Minecraft imports.
 */
public final class Dance {
    private Dance() {}

    /** Beats a step lasts, and the steps of a tune ({@link Anthem#STEPS}) to a beat. */
    public static final int BEATS = 8, PER_BEAT = 2;
    /** What the rig's own hop and sway take for one beat, in seconds: it hops 1.8 times in one. */
    static final double HOP = 1 / 1.8;

    /** What a body dances to. */
    public enum Tune {
        LIVELY("m-qmt-qmv-tqo-q-|quick|xylophone|dance|crowd"),
        SLOW("m-p-r-p-t-r-p-m-|slow|flute|heart|water"),
        MARCH("mmtmmmtmootoqtqm|steady|cow_bell|march|crowd"),
        WILD("aammaaddhhffmmhh|quick|didgeridoo|dance|wind");

        public final Anthem anthem;

        Tune(String line) { anthem = Anthem.decode(line).orElseThrow(); }

        public Tune next() { return values()[(ordinal() + 1) % values().length]; }

        /** How long a beat is, and the whole tune before it starts again, in seconds. */
        public double beat() { return PER_BEAT * anthem.tempo().ticks / 20.0; }

        public double length() { return Anthem.STEPS * Anthem.TIMES * anthem.tempo().ticks / 20.0; }

        /** The sounds that fall after {@code from} seconds of dancing and up to {@code to}, over and over for as long as it lasts. */
        public List<Anthem.Hit> between(double from, double to) {
            List<Anthem.Hit> out = new ArrayList<>();
            for (long round = (long) Math.floor(Math.max(0, from) / length()); round * length() <= to; round++)
                for (Anthem.Hit h : anthem.hits()) {
                    double at = round * length() + h.tick() / 20.0;
                    if (at > from && at <= to) out.add(h);
                }
            return out;
        }
    }

    public enum Step {
        /** From side to side. Every body can. */
        SWAY,
        /** On the spot, a foot to each beat. */
        STEP,
        HOP,
        /** Up with its front, arms and all. */
        REACH,
        /** Off the ground, wings beating. */
        FLUTTER,
        /** The tail and all shake. */
        SHAKE,
        /** Once about. Every body can. */
        TWIRL
    }

    /** The steps this body has, in the order it dances them. */
    public static List<Step> steps(boolean legs, boolean arms, boolean wings, boolean tail) {
        List<Step> out = new ArrayList<>(List.of(Step.SWAY));
        if (legs) out.add(Step.STEP);
        if (arms) out.add(Step.REACH);
        out.add(Step.HOP);
        if (tail) out.add(Step.SHAKE);
        if (wings) out.add(Step.FLUTTER);
        out.add(Step.TWIRL);
        return List.copyOf(out);
    }

    /**
     * A body at one moment of its dance.
     *
     * @param motion how it moves, with what plays on top of it
     * @param turn   how far it has turned about, in radians
     * @param lift   how far it is off the ground, in body heights
     */
    public record Frame(CreatureRig.Motion motion, double turn, double lift) {}

    public static Step stepAt(double seconds, Tune tune, List<Step> steps) {
        return steps.get((int) Math.floorMod((long) Math.floor(seconds / tune.beat() / BEATS), (long) steps.size()));
    }

    public static Frame at(double seconds, Tune tune, List<Step> steps, long seed) {
        double beats = Math.max(0, seconds) / tune.beat(), into = beats % BEATS;
        Step step = stepAt(seconds, tune, steps);
        double in = ease(Math.min(into, BEATS - into)); // still as one step gives way to the next
        double side = Math.sin(Math.PI * beats), half = Math.abs(side);
        double bend = 0.12 * side * in, moving = 0, airborne = 0, crouch = 0.25 * (1 - half) * in, cheer = 0, shake = 0, rear = 0, turn = 0, lift = 0;
        switch (step) {
            case SWAY -> bend = 0.55 * side * in;
            case STEP -> moving = in;
            case HOP -> cheer = in;
            case REACH -> {
                rear = in * (0.55 + 0.45 * Math.sin(Math.PI * beats / 2));
                crouch = 0;
            }
            case SHAKE -> shake = in;
            case FLUTTER -> {
                airborne = in;
                crouch = 0;
                lift = 0.35 * in * (1 + 0.3 * side);
            }
            case TWIRL -> {
                moving = in;
                turn = 2 * Math.PI * ease(into / BEATS);
            }
        }
        Life life = new Life(0, 0, 0, cheer, 0, shake, 1, 1, false, rear, MoveRules.Pose.REAR_BACK, 0, 0, Personality.Act.NONE, 0, 0, seed);
        return new Frame(new CreatureRig.Motion(beats / 2, beats * HOP, bend, moving, 1, airborne, 0, crouch, 0, 0).withLife(life), turn, lift);
    }

    private static double ease(double k) {
        k = Math.max(0, Math.min(1, k));
        return k * k * (3 - 2 * k);
    }
}
