package dev.primordia.core.companion;

import java.util.Set;
import java.util.function.Predicate;

/**
 * How a creature (wild, pack member or tribe kin) picks one of the moves its parts give it in a fight: the same
 * Spit, Roar, Lunge and Dash a player fires with keys, plus taking off to glide down on a target. Pure rules; the
 * entity runs the chosen move.
 *
 * <p>Grounded in Spore's creature stage, where wild creatures use their parts' abilities on you: spitters spit from
 * range (4 s recharge, one target per glob), chargers rush, hurt creatures run, and winged creatures leap and glide.
 * Wild creatures always give the {@link CombatRules#WINDUP_TICKS} tell first (the 0.12.0 "no frustration" rule);
 * pack members act at once, as with melee.
 */
public final class CreatureTactics {
    private CreatureTactics() {}

    public enum Move { NONE, /** The body's {@link Shot}, whichever it is. */ SPIT, ROAR, LUNGE, DASH_IN, DASH_AWAY, TAKE_OFF }

    /** Shoot from this far; {@link Shot#range} is the furthest. */
    public static final double SPIT_MIN = 4;
    /** Roars when the target is this close, and either outnumbered or hurt. */
    public static final double ROAR_RANGE = 5, ROAR_HEALTH = 0.5;
    public static final int ROAR_CROWD = 2;
    /** Lunges at a target this far off (pouncers use their pounce instead). */
    public static final double LUNGE_MIN = 2.5, LUNGE_MAX = 6;
    /** Pack members dash in to close this gap. */
    public static final double DASH_IN_MIN = 6, DASH_IN_MAX = 12;
    /** Wild creatures this hurt bolt away from a target this close. */
    public static final double FLEE_HEALTH = 0.3, FLEE_RANGE = 4;
    /** Takes off toward a target this far off that stands at least TAKE_OFF_DROP blocks lower, over a drop. */
    public static final double TAKE_OFF_MIN = 6, TAKE_OFF_MAX = 20, TAKE_OFF_DROP = 2;
    /** Recharge of the take-off leap, ticks. */
    public static final int TAKE_OFF_COOLDOWN = 100;
    /** Pack members glide down to an owner this far below and this far off. */
    public static final double FOLLOW_GLIDE_DROP = 4, FOLLOW_GLIDE_MIN = 6;
    /** Stealthy creatures stay faded until this close to their target. */
    public static final double STALK_REVEAL = 5;
    /** The longest a creature stays faded in one stalk (15 s): one that can't close in shows itself. */
    public static final int STALK_MAX_TICKS = 300;
    /** The first strike this soon after leaving stealth is an ambush. */
    public static final int AMBUSH_WINDOW_TICKS = 60;

    /**
     * One look at the fight.
     *
     * @param abilities the creature's passive abilities (from its parts)
     * @param tame      a pack member or tribe kin (no tell, may dash in)
     * @param distance  to the target, blocks
     * @param sees      line of sight to the target
     * @param onGround  standing on something
     * @param health    health as a fraction of max
     * @param enemies   hostile things close by (the target counts)
     * @param drop      how far below the creature the target stands, blocks (negative when above)
     * @param dropAhead there is open air to glide over between them (a ledge, not a hill)
     */
    public record Situation(Set<String> abilities, boolean tame, double distance, boolean sees, boolean onGround,
                            double health, int enemies, double drop, boolean dropAhead) {}

    /** The move to make now, or NONE. {@code ready} says whether a move's recharge is over. */
    public static Move choose(Situation s, Predicate<Move> ready) {
        if (!s.onGround()) return Move.NONE;
        Set<String> a = s.abilities();
        double d = s.distance();
        if (!s.tame() && a.contains(Abilities.SPRINT) && s.health() < FLEE_HEALTH && d < FLEE_RANGE && ready.test(Move.DASH_AWAY))
            return Move.DASH_AWAY;
        if (a.contains(Abilities.INTIMIDATE) && d <= ROAR_RANGE && (s.enemies() >= ROAR_CROWD || s.health() < ROAR_HEALTH)
                && ready.test(Move.ROAR)) return Move.ROAR;
        if (!s.sees()) return Move.NONE;
        if (a.contains(Abilities.GLIDE) && s.dropAhead() && s.drop() >= TAKE_OFF_DROP && d >= TAKE_OFF_MIN && d <= TAKE_OFF_MAX
                && ready.test(Move.TAKE_OFF)) return Move.TAKE_OFF;
        if (d >= SPIT_MIN && ready.test(Move.SPIT) && Shot.of(a).filter(shot -> d <= shot.range).isPresent()) return Move.SPIT;
        boolean shooter = Shot.isRanged(a); // keeps its distance: it leaps at nothing it would rather shoot
        if (a.contains(Abilities.BITE) && !a.contains(Abilities.POUNCE) && (!shooter || d < Shot.BACK_OFF) && d >= LUNGE_MIN && d <= LUNGE_MAX && Math.abs(s.drop()) < 2
                && ready.test(Move.LUNGE)) return Move.LUNGE;
        if (s.tame() && !shooter && a.contains(Abilities.SPRINT) && d >= DASH_IN_MIN && d <= DASH_IN_MAX && ready.test(Move.DASH_IN))
            return Move.DASH_IN;
        return Move.NONE;
    }

    /** Whether a winged pack member should leap off a ledge and glide down to its owner instead of walking round. */
    public static boolean glideToOwner(Set<String> abilities, boolean onGround, double horizontal, double drop, boolean dropAhead) {
        return abilities.contains(Abilities.GLIDE) && onGround && dropAhead && drop >= FOLLOW_GLIDE_DROP && horizontal >= FOLLOW_GLIDE_MIN;
    }

    /**
     * Whether a stealthy creature stays faded while closing in. Stealth is an opener: once it has shown itself to
     * this target (came close, took a hit, or stalked for {@link #STALK_MAX_TICKS}) it stays in view until the fight
     * ends, so a wounded creature backing off, fleeing, or one that can't reach you never vanishes mid-fight.
     *
     * @param revealed     it has already come out of hiding against this target
     * @param stalkedTicks how long the current stalk has lasted (0 if not stalking yet)
     */
    public static boolean stalks(Set<String> abilities, boolean hasTarget, double distance, boolean recentlyHurt,
                                 boolean revealed, long stalkedTicks) {
        return abilities.contains(Abilities.STEALTH) && hasTarget && !revealed && distance > STALK_REVEAL && !recentlyHurt
                && stalkedTicks < STALK_MAX_TICKS;
    }

    /** A move's recharge, ticks: the player's ability cooldown (possibly retuned by a datapack), or the take-off's. */
    public static int cooldown(Move m) {
        return switch (m) {
            case SPIT -> ActiveAbility.SPIT.live().cooldownTicks;
            case ROAR -> ActiveAbility.ROAR.live().cooldownTicks;
            case LUNGE -> ActiveAbility.LUNGE.live().cooldownTicks;
            case DASH_IN, DASH_AWAY -> ActiveAbility.DASH.live().cooldownTicks;
            case TAKE_OFF -> TAKE_OFF_COOLDOWN;
            case NONE -> 0;
        };
    }

    /** The recharge on this body: a shot's own, the rest as {@link #cooldown(Move)}. */
    public static int cooldown(Move m, Set<String> abilities) {
        return m == Move.SPIT ? ActiveAbility.SPIT.live().on(abilities).cooldownTicks : cooldown(m);
    }

    /** Which recharge a move shares (both dashes use one). */
    public static Move cooldownGroup(Move m) {
        return m == Move.DASH_AWAY ? Move.DASH_IN : m;
    }

    /** The tell, strike and recovery a move runs with ({@link MoveRules}); only the moves that need a tell have one. */
    public static MoveRules.Kind kind(Move m) {
        return switch (m) {
            case SPIT -> MoveRules.Kind.SPIT;
            case ROAR -> MoveRules.Kind.ROAR;
            default -> MoveRules.Kind.LUNGE;
        };
    }

    /** Whether a creature shows the wind-up tell before this move: wild ones for every attack, and everyone for a shot. */
    public static boolean needsTell(Move m, boolean tame) {
        return m == Move.SPIT || !tame && (m == Move.ROAR || m == Move.LUNGE);
    }
}
