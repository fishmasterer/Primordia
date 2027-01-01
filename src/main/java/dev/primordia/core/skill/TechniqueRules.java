package dev.primordia.core.skill;

import dev.primordia.core.companion.MoveRules.Kind;

import java.util.Optional;
import java.util.Set;

/**
 * What techniques do, as far as it can be said without the game (docs/skills.md, "Techniques"). A technique changes what a move does and
 * never how hard it hits: no number here multiplies damage. Pure, ours, and none of it playtested.
 */
public final class TechniqueRules {
    private TechniqueRules() {}

    // ---- links ------------------------------------------------------------------------------------------------------

    /** How long after the first move of a link lands the second may still follow, in ticks. */
    public static final int LINK_TICKS = 25;
    /** The wind-up of a Heavy move that follows as a link, in ticks: it comes at once, with just enough of a tell to be seen. */
    public static final int LINK_WINDUP_TICKS = 3;

    /**
     * The Heavy move that follows another as a link, for a body that has learnt the link and has the part: the key makes it at once, though the
     * first is still recharging. No move comes twice in one chain, so a chain ends by itself.
     *
     * @param landed the move that just landed on something, or the charge still under way
     * @param has    the techniques they have
     * @param body   the Heavy moves the body can make
     * @param made   the moves of this chain so far, {@code landed} among them
     */
    public static Optional<Kind> follows(Kind landed, Set<Talent> has, Set<Kind> body, Set<Kind> made) {
        Kind next = switch (landed) {
            case TAIL_SLAM -> !has.contains(Talent.SWEEP_AND_GORE) ? null : body.contains(Kind.GORE_SWEEP) ? Kind.GORE_SWEEP : Kind.CHARGE;
            case CHARGE -> has.contains(Talent.SKID_SLAM) ? Kind.TAIL_SLAM : null;
            default -> null;
        };
        return next == null || !body.contains(next) || made.contains(next) ? Optional.empty() : Optional.of(next);
    }

    // ---- how big they are -------------------------------------------------------------------------------------------

    /** What a trip, a hold or a shove does to somebody: it goes by how big they are against whoever does it, as a charge does. */
    public enum Yields {
        /** Not bigger than the one who did it: down, or held. */
        FALLS,
        /** Big enough to have a stagger bar: it fills some of that. */
        STAGGERS,
        /** Too big, or a boss: nothing. */
        STANDS
    }

    /** How much bigger than oneself something may be and still go down: a body's size is its width squared times its height. */
    public static final double AS_BIG = 1.1;
    /** How long a trip keeps somebody down, in ticks, and the share of a stagger bar it fills instead. */
    public static final int TRIP_TICKS = 30;
    public static final double TRIP_STAGGER_SHARE = 0.15;

    /**
     * @param mine     the size of whoever does it
     * @param theirs   the size of whom it is done to
     * @param staggers whether they have a stagger bar
     * @param boss     whether they are a rival chief, a giant or an apex
     */
    public static Yields yields(double mine, double theirs, boolean staggers, boolean boss) {
        if (staggers) return Yields.STAGGERS; // bosses have one too: a trip is a push on their bar and no more
        if (boss) return Yields.STANDS;
        return theirs <= mine * AS_BIG ? Yields.FALLS : Yields.STANDS;
    }

    /** A body's size for {@link #yields}. */
    public static double size(double width, double height) { return width * width * height; }

    // ---- Tail and horns ---------------------------------------------------------------------------------------------

    /** The Heavy moves a {@link Talent#TRIP} trips with. A charge knocks down by itself. */
    public static final Set<Kind> TRIPS = Set.of(Kind.TAIL_SLAM, Kind.GORE_SWEEP);

    /** How far a charge may turn toward where its player looks each tick, in degrees ({@link Talent#TURNING_CHARGE}). */
    public static final float CHARGE_TURN = 6;

    /** The way a turning charge runs after one more tick. */
    public static float turned(float runs, float looks) {
        float d = ((looks - runs) % 360 + 540) % 360 - 180;
        return runs + Math.max(-CHARGE_TURN, Math.min(CHARGE_TURN, d));
    }

    /** How much of a push a propped brace stands up to, and a line that was taught to stand firm ({@link Talent#PROP}, {@link Talent#FIRM_LINE}): Minecraft's knockback resistance. */
    public static final double PROPPED = 0.6, FIRM = 0.4;

    /** How much further a slam or a stomp reaches with {@link Talent#GROUND_SHAKE}, in blocks, and how long it slows those it reaches only by that. */
    public static final double SHAKE_REACH = 1.5;
    public static final int SHAKE_SLOW_TICKS = 30;
    public static final Set<Kind> SHAKES = Set.of(Kind.TAIL_SLAM, Kind.STOMP);

    // ---- taught -----------------------------------------------------------------------------------------------------

    /** How near their own creatures have to be for what they were taught, in blocks, and how many of them do a thing at once. */
    public static final double TAUGHT_NEAR = 12;
    public static final int TAUGHT_MOST = 6;

    /** What a creature takes of a blow while its player braces and it was taught to ({@link Talent#BRACE_TOGETHER}): as a player's own brace against a heavy blow. It isn't moved either. */
    public static final double BRACED_TAKES = 0.7;

    /** {@link Talent#WEDGE}: how long those beside a charge run with it, in ticks, and what they do to whom they meet, in times their own blow. */
    public static final int WEDGE_TICKS = 10;
    public static final double WEDGE_BLOW = 1;

    /** {@link Talent#STOMP_WITH_ME}: how far the stomp of each of theirs reaches round it, in blocks, and what it does in times its own blow. */
    public static final double STOMP_REACH = 2.5, STOMP_BLOW = 0.5;
}
