package dev.primordia.core.weapon;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Area;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Shape;

/**
 * What a blade of a giant's bone does (docs/giant-bone.md). It sleeps until its wearer fights well: a parry, a sidestep that a blow missed
 * and a big foe knocked down wake it, plain blows never do. Awake, it makes the next Heavy move a giant's: all the way round, or straight
 * through, and then it sleeps again. It adds no damage against whatever fights as a boss, and nothing at all against a player.
 */
public final class GiantBone {
    private GiantBone() {}

    /** What it takes to wake it, and what each good deed is worth. */
    public static final int WAKES = 3, PARRY = 1, SIDESTEP = 1, KNOCKDOWN = 2;
    /** With no such deed for this long it sleeps again, ticks (60 s). */
    public static final int FORGETS = 1200;
    /** A giant move over the plain one: damage, how far it throws, how high, and blocks further. */
    public static final double DAMAGE = 1.5, PUSH = 1.6, LIFT = .25, REACH = 1;
    /** The share of a big foe's stagger bar one fills besides: as much as a Roar. */
    public static final double STAGGER = .15;
    /** How long whatever has no stagger bar is knocked down, ticks. */
    public static final int DOWN_TICKS = 20;
    /** A giant charge runs this many times as long. */
    public static final double RUN = 1.5;
    /** A companion's bone wakes for each so many of its own part moves. */
    public static final int COMPANION_EVERY = 3;

    /** How far a bone has woken: deeds since it last slept, and when the last was. */
    public record Wake(int deeds, long at) {
        public static final Wake ASLEEP = new Wake(0, 0);

        public Wake after(int worth, long now) { return new Wake(Math.min(WAKES, now(now) + worth), now); }

        /** Deeds that still count. */
        public int now(long now) { return deeds > 0 && now - at > FORGETS ? 0 : deeds; }

        public boolean awake(long now) { return now(now) >= WAKES; }
    }

    /** A move as a giant makes it. The slam and every sweep go all the way round; only what already ran along the ground still does. */
    public static Shape giant(Shape s) {
        boolean round = s.area() == Area.CONE || s.area() == Area.REAR_ARC;
        return new Shape(s.area(), round ? 360 : s.angle(), s.reach() + REACH, s.damage() * DAMAGE, s.knockback() * PUSH, s.lift() + LIFT, s.breaksShield(), s.blockable());
    }

    /** The same against a boss: it reaches and pushes as far, and hits no harder. */
    public static Shape boss(Shape s) {
        Shape g = giant(s);
        return new Shape(g.area(), g.angle(), g.reach(), s.damage(), g.knockback(), g.lift(), g.breaksShield(), g.blockable());
    }

    /** Whether a body's Heavy move can be a giant's: every one a player has. */
    public static boolean carries(Kind k) { return k != null && dev.primordia.core.companion.HeavyMoves.ORDER.contains(k) && MoveRules.shape(k) != null; }
}
