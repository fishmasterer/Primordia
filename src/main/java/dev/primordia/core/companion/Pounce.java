package dev.primordia.core.companion;

import dev.primordia.core.anim.GaitPlanner;

/**
 * Sneak while sprinting slides, and Jump out of a slide or a crouch pounces, with the speed the body had. A pounce hurts nobody and dodges
 * nothing: a Lunge does that. Told once a tick before the body moves, on the game of whoever moves it; the numbers are {@link MoveTuning}'s.
 */
public final class Pounce {
    /** A slide slower than this, blocks a tick, is over, and nothing slower than {@code FROM} slides. */
    static final double ENDS = 0.12, FROM = 0.2;

    /**
     * @param slides the share of its speed it keeps as it slides
     * @param springs how far it pounces against others: four legs are made for it
     * @param after   and how many times as far as that out of a slide
     */
    public record Body(double slides, double springs, double after) {
        public Body(double slides, double springs) { this(slides, springs, 1); }

        /** The same for somebody whose slides go {@code further} times as far and whose pounces out of one {@code after} times ({@code Talent.LONG_SLIDE}, {@code Talent.SLIDE_SPRING}). */
        public Body knows(double further, double after) { return new Body(1 - (1 - slides) / further, springs, after); }

        public static Body of(GaitPlanner.GaitPlan plan, double length, double girth) {
            MoveTuning t = MoveTuning.now();
            double heavy = Momentum.Body.heavy(length, girth);
            return new Body(plan.gait() == GaitPlanner.Gait.CRAWL ? t.slideBelly() : t.slideKeep(), (plan.gait() == GaitPlanner.Gait.TROT ? 1.15 : 1) * (1 - 0.15 * heavy));
        }
    }

    /**
     * What happens to it this tick.
     *
     * @param able    whether it stands on its feet and nothing else moves it
     * @param ground  whether it stands on something
     * @param sneak   whether Sneak is held, {@code jump} Jump, and {@code ahead} forward
     * @param x       where it stands, and {@code z}: how fast it goes is told from these, tick by tick
     * @param look    which way it looks, radians; 0 is +z and a quarter turn +x
     * @param up      how far up it looks, -1 to 1
     * @param builds  whether it holds a block: at the edge of what it builds a crouch and a jump stay what they were
     */
    public record Tick(boolean able, boolean ground, boolean sneak, boolean jump, boolean ahead, boolean sprints, double x, double z, double look, double up, boolean builds) {}

    /** What it does: its speed along x and z, and up if it leaves the ground. */
    public record Does(double x, double z, double up, boolean leaps) {}

    private final Pace pace = new Pace();
    private double slide, way, carry;
    private int crouched, slideRest, pounceRest;
    private boolean sneaked, jumped;

    public boolean slides() { return slide > 0; }

    /** @return null to leave it be */
    public Does tick(Body body, Tick t) {
        MoveTuning n = MoveTuning.now();
        pace.tick(t.x, t.z);
        double speed = pace.speed();
        boolean down = t.sneak && !sneaked, press = t.jump && !jumped;
        sneaked = t.sneak;
        jumped = t.jump;
        slideRest = Math.max(0, slideRest - 1);
        pounceRest = Math.max(0, pounceRest - 1);
        if (!t.able) {
            slide = carry = crouched = 0;
            return null;
        }
        if (carry > 0) { // the ground took hold of it once more as it left, which would eat half the leap
            double v = carry * Momentum.AIR;
            carry = 0;
            if (!t.ground) return new Does(v * Math.sin(way), v * Math.cos(way), 0, false);
        }
        crouched = t.sneak && t.ground ? crouched + 1 : 0;
        if (slide > 0 && (!t.sneak || !t.ground || speed < 0.4 * slide)) ends(n); // let go, off an edge, or against something
        if (slide == 0 && down && t.ground && t.sprints && t.ahead && speed > FROM && slideRest == 0) {
            slide = Math.max(speed, Math.min(n.slideMost(), speed * n.slidePush()));
            way = pace.way();
        } else if (slide > 0) {
            slide *= body.slides;
            double off = Math.IEEEremainder(t.look - way, 2 * Math.PI), most = Math.toRadians(n.slideTurn());
            way += Math.max(-most, Math.min(most, off));
            if (slide < ENDS) ends(n);
        }
        if (press && t.ground && pounceRest == 0 && (slide > 0 || crouched >= n.pounceReady() && t.ahead && !t.builds)) {
            double v = Math.min(n.pounceMost(), slide > 0 ? Math.max(n.pounce(), slide + n.pounceAdds()) : n.pounce()) * body.springs * (slide > 0 ? body.after : 1);
            if (slide == 0) way = t.look;
            ends(n);
            pounceRest = (int) n.pounceRest();
            carry = v;
            return new Does(v * Math.sin(way), v * Math.cos(way), n.pounceLift() * (1 + 0.25 * Math.max(-0.5, Math.min(1, t.up))), true);
        }
        return slide > 0 ? new Does(slide * Math.sin(way), slide * Math.cos(way), 0, false) : null;
    }

    private void ends(MoveTuning n) {
        if (slide > 0) slideRest = (int) n.slideRest();
        slide = 0;
    }
}
