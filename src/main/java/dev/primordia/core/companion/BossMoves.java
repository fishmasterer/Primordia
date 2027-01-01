package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Zone;

import java.util.List;
import java.util.function.Predicate;

/**
 * Which move a wild alpha, giant or apex makes when it is free to act. It looks at the fight in a fixed order and takes
 * the first that applies: a target out of reach (a quake if it is on a narrow column, else left to {@link BossStuck}), someone shooting it, a
 * crowd round it, and otherwise its target. Pure rules; {@code neoforge.entity.BossBrain} looks and carries it out.
 */
public final class BossMoves {
    private BossMoves() {}

    /** This many shots landed within this long (6 s), from further off than this, and it answers the shooter... */
    public static final int SHOTS = 2, SHOTS_WITHIN_TICKS = 120;
    public static final double SHOT_FROM = 8;
    /** ...but not again for this long (8 s). */
    public static final int ANSWER_EVERY_TICKS = 160;
    /** The furthest it answers with a shot; past that a shot falls short, so it charges. */
    public static final double ANSWER_SHOT_MAX = 20;
    /** A charge at a shooter runs on until it gets there, for at most this long: about 20 blocks. */
    public static final int ANSWER_RUN_MAX_TICKS = 36;
    /** This many foes this close are a crowd. */
    public static final int CROWD = 3;
    public static final double CROWD_RANGE = 5;
    /** Projectiles from one shooter this close together (a fan of quills) are one shot. */
    public static final int SAME_SHOT_TICKS = 5;
    /** After this many light moves running a giant or apex makes one with a long rest, so one with little but its jaws doesn't only snap. */
    public static final int LIGHTS = 3;
    /** Its breather between two moves (1 s). */
    public static final int REST_TICKS = 20;
    /** Slow wears off it this many times faster. */
    public static final int SLOW_DIVISOR = 2;

    /** What it answers a crowd with, best first. */
    private static final List<Kind> AREA = List.of(Kind.WHIRL, Kind.ANCHOR, Kind.SLATES, Kind.LEAF_FALL, Kind.QUENCH, Kind.GALE, Kind.AVALANCHE, Kind.SNARE, Kind.SHELL_DROP, Kind.HEAVY_STOMP, Kind.TIDE_RING, Kind.TAIL_WAVE, Kind.STOMP, Kind.ROAR, Kind.GORE_SWEEP, Kind.TAIL_SLAM);
    /** What it closes in with or throws from a distance, best first. */
    private static final List<Kind> FROM_AFAR = List.of(Kind.DUST_KICK, Kind.CHARGE, Kind.DROP, Kind.POUNCE, Kind.FURROW, Kind.BOULDER, Kind.GRASP, Kind.AVALANCHE,
            Kind.DUST_STEP, Kind.LANTERN, Kind.EMBERS, Kind.STILTS, Kind.PLOUGH, Kind.LAVA_TRAIL, Kind.BLAST, Kind.HEAVY_STOMP,
            Kind.SAND_SWIM, Kind.UPHEAVAL, Kind.STING, Kind.SAND_SCYTHE, Kind.ROOT_ROWS, Kind.LEAF_FALL, Kind.FLOP, Kind.TONGUE, Kind.BUBBLES, Kind.HUSK, Kind.CROWN_DIVE, Kind.RIPTIDE, Kind.TIDE_RING, Kind.TAIL_WAVE, Kind.PRIDE, Kind.GRASS_FIRE, Kind.ROLL_UP, Kind.BROADSIDE, Kind.SLATES, Kind.ANCHOR, Kind.LURE, Kind.SPORES, Kind.HOOD, Kind.FEATHERS, Kind.GALE, Kind.FORGE_LINE, Kind.SPIT, Kind.QUILL_FAN, Kind.ACID_LOB, Kind.RAIL, Kind.BEAM, Kind.STUN_BOLT, Kind.STUN_FAN, Kind.LUNGE);

    /** What carries it to someone, best first. */
    private static final List<Kind> CLOSERS = List.of(Kind.CHARGE, Kind.POUNCE, Kind.LUNGE);

    /** Which of its checks led to a move. */
    public enum Why { PHASE, HEALER, PERCH, TURTLE, SHOOTER, SIGNATURE, CROWD, TARGET }

    public record Choice(Why why, Kind move) {}

    /**
     * One look at the fight.
     *
     * @param moves    what the body has, with the charge for an apex
     * @param shooter  how far off a shooter is who is due an answer, or negative for none
     * @param crowd    how many foes are within {@link #CROWD_RANGE}
     * @param inReach  its target is in melee reach
     * @param zone     where its target stands relative to its facing
     * @param behind   any foe stands where a tail slam would catch it
     * @param distance to its target, blocks
     * @param last     the move it made last, or null
     * @param owes     it has given no opening for a while ({@link BossHide#owesOpening}) or made {@link #LIGHTS} light moves running, so a move with a long rest comes first
     * @param perched  its target is out of reach on a column its quake can throw them off
     * @param turtle   its target is in reach and has braced too many of its hits
     */
    public record Fight(List<Kind> moves, double shooter, int crowd, boolean inReach, Zone zone, boolean behind, double distance, Kind last, boolean owes, boolean perched, boolean turtle) {}

    /** The move to make now, or null to wait. {@code ready} says whether a move is recharged and could be made here. */
    public static Choice next(Fight f, Predicate<Kind> ready) {
        if (f.perched() && ready.test(Kind.QUAKE)) return new Choice(Why.PERCH, Kind.QUAKE);
        if (f.turtle()) return new Choice(Why.TURTLE, f.moves().contains(Kind.CRUNCH) ? Kind.BREAK_CRUNCH : Kind.SHOVE);
        if (f.shooter() >= 0) return new Choice(Why.SHOOTER, answer(f.moves(), f.shooter(), ready));
        // Never the same move twice running.
        Predicate<Kind> can = k -> k != f.last() && f.moves().contains(k) && ready.test(k);
        if (f.crowd() >= CROWD) for (Kind k : AREA) if (can.test(k)) return new Choice(Why.CROWD, k);
        if (f.owes()) {
            Kind heavy = onTarget(f, can.and(BossHide::opens), ready.and(BossHide::opens));
            if (heavy != null && BossHide.opens(heavy)) return new Choice(Why.TARGET, heavy);
            // Any body can shove, so one with no big move ready for close up still gives its opening.
            if (f.inReach() && f.last() != Kind.SHOVE && ready.test(Kind.SHOVE)) return new Choice(Why.TARGET, Kind.SHOVE);
        }
        Kind k = onTarget(f, can, ready);
        return k == null ? null : new Choice(Why.TARGET, k);
    }

    /** The move that follows {@code first} in a chain, or null if none is ready that fits where its target is now. */
    public static Choice chain(Fight f, Kind first, Predicate<Kind> ready) {
        Choice c = next(f, k -> BossPhases.follows(first, k) && ready.test(k));
        return c == null || !BossPhases.follows(first, c.move()) ? null : c;
    }

    /** How it gets at a healer: a blow if they are in reach, else a leap or a charge, horns or not. */
    public static Kind closeIn(List<Kind> moves, boolean inReach, double distance, Predicate<Kind> ready) {
        if (inReach) return MoveRules.chooseMelee(moves, Zone.FRONT, Kind.SNAP, ready);
        return CLOSERS.stream().filter(k -> moves.contains(k) && fits(k, distance) && ready.test(k)).findFirst().orElse(Kind.CHARGE);
    }

    /** Something shots slide off, or its own shot if it has one that is ready and carries that far, else a charge: every boss is heavy enough for that, horns or not. */
    public static Kind answer(List<Kind> moves, double distance, Predicate<Kind> ready) {
        if (moves.contains(Kind.SHROUD) && ready.test(Kind.SHROUD)) return Kind.SHROUD;
        return moves.stream().filter(k -> distance <= answers(k) && ready.test(k)).findFirst().orElse(Kind.CHARGE);
    }

    /** How far off a shooter may be for {@code k} to answer them, blocks; 0 for a move that doesn't. */
    private static double answers(Kind k) {
        return switch (k) {
            case BOULDER, GRASP, UPHEAVAL -> ANSWER_SHOT_MAX;
            case EMBERS, DUST_STEP -> ApexMoves.EMBER_RANGE;
            case SPORES -> ApexMoves.CAP_RANGE;
            case FORGE_LINE -> ApexMoves.CRACK_REACH;
            case SAND_SWIM -> ApexMoves.SWIM_MAX;
            case SAND_SCYTHE -> ApexMoves.SCYTHE_REACH;
            case ROOT_ROWS -> ApexMoves.ROOT_REACH;
            case FLOP -> ApexMoves.FLOP_MAX;
            case RIPTIDE -> ApexMoves.RIP_REACH;
            case CROWN_DIVE -> ApexMoves.DIVE_MAX;
            case TIDE_RING -> ApexMoves.RING_REACH;
            case BUBBLES -> ApexMoves.BUBBLE_RANGE;
            case HUSK -> ApexMoves.HOP_MAX;
            case PRIDE -> ApexMoves.PRIDE_MAX;
            case BROADSIDE -> ApexMoves.BARREL_RANGE;
            case ROLL_UP -> ApexMoves.BALL_SPEED * ApexMoves.BALL_TICKS;
            default -> Shot.isShot(k) ? ANSWER_SHOT_MAX : 0;
        };
    }

    private static Kind onTarget(Fight f, Predicate<Kind> can, Predicate<Kind> ready) {
        if (f.behind() && can.test(Kind.TAIL_SLAM)) return Kind.TAIL_SLAM;
        if (f.inReach()) {
            if (can.test(Kind.ROAR)) return Kind.ROAR;
            // A plain snap fills the gaps while everything else recharges, so only that can come twice.
            return MoveRules.chooseMelee(f.moves(), f.zone(), f.last() == null ? Kind.SNAP : f.last(), can);
        }
        List<Kind> fit = FROM_AFAR.stream().filter(k -> f.moves().contains(k) && fits(k, f.distance())).toList();
        for (Kind k : fit) if (can.test(k)) return k;
        // A body with just one thing to do from here may do it again.
        return fit.size() == 1 && ready.test(fit.get(0)) ? fit.get(0) : null;
    }

    private static boolean fits(Kind k, double d) {
        return switch (k) {
            case CHARGE, DUST_KICK -> d >= dev.primordia.core.progress.StageGoals.CHARGE_MIN && d <= dev.primordia.core.progress.StageGoals.CHARGE_MAX;
            case FURROW -> d <= ApexMoves.FURROW_REACH;
            case AVALANCHE -> d <= ApexMoves.AVALANCHE_REACH;
            case STILTS -> d <= ApexMoves.STILT_RANGE;
            case LANTERN -> d <= ApexMoves.BEAM_REACH;
            case DUST_STEP -> d >= ApexMoves.STEP_MIN && d <= ApexMoves.STEP_MAX;
            case TAIL_WAVE -> d <= ApexMoves.WAVE_REACH;
            case RIPTIDE -> d <= ApexMoves.RIP_REACH;
            case CROWN_DIVE -> d >= ApexMoves.DIVE_MIN && d <= ApexMoves.DIVE_MAX;
            case TIDE_RING -> d <= ApexMoves.RING_REACH;
            case EMBERS -> d <= ApexMoves.EMBER_RANGE;
            case LAVA_TRAIL -> d <= ApexMoves.TRAIL_SPEED * ApexMoves.TRAIL_TICKS;
            case PLOUGH -> d <= ApexMoves.PLOUGH_SPEED * ApexMoves.PLOUGH_TICKS;
            case BLAST -> d <= MoveRules.shape(Kind.BLAST).reach();
            case LURE -> d <= ApexMoves.LURE_REACH;
            case SPORES -> d <= ApexMoves.CAP_RANGE;
            case HOOD -> d <= ApexMoves.HOOD_REACH;
            case GALE -> d <= ApexMoves.GALE_REACH;
            case FEATHERS -> d <= ApexMoves.FEATHER_REACH;
            case FORGE_LINE -> d <= ApexMoves.CRACK_REACH;
            case SAND_SWIM -> d >= ApexMoves.SWIM_MIN && d <= ApexMoves.SWIM_MAX;
            case UPHEAVAL -> d >= ApexMoves.HEAVE_MIN && d <= ANSWER_SHOT_MAX;
            case STING -> d <= ApexMoves.STING_REACH;
            case SAND_SCYTHE -> d >= ApexMoves.SCYTHE_MIN && d <= ApexMoves.SCYTHE_REACH;
            case ROOT_ROWS -> d <= ApexMoves.ROOT_REACH;
            case LEAF_FALL -> d <= ApexMoves.LEAF_REACH;
            case TONGUE -> d <= ApexMoves.TONGUE_REACH;
            case HUSK -> d <= ApexMoves.HOP_MAX;
            case PRIDE -> d >= ApexMoves.PRIDE_MIN && d <= ApexMoves.PRIDE_MAX;
            case GRASS_FIRE -> d <= ApexMoves.FIRE_MAX + 4;
            case ROLL_UP -> d <= ApexMoves.BALL_SPEED * ApexMoves.BALL_TICKS;
            case BROADSIDE -> d <= ApexMoves.BARREL_RANGE;
            case SLATES -> d <= ApexMoves.SLATE_REACH;
            case ANCHOR -> d <= ApexMoves.ANCHOR_REACH;
            case FLOP -> d >= ApexMoves.FLOP_MIN && d <= ApexMoves.FLOP_MAX;
            case BUBBLES -> d <= ApexMoves.BUBBLE_RANGE;
            case HEAVY_STOMP -> d <= ApexMoves.HEAVY_REACH;
            case DROP -> d >= ApexMoves.DROP_MIN && d <= ApexMoves.DROP_MAX;
            case GRASP -> d <= ApexMoves.GRASP_RANGE;
            case BOULDER -> d >= ApexMoves.BOULDER_MIN && d <= ANSWER_SHOT_MAX;
            case POUNCE -> d >= CompanionRules.POUNCE_MIN && d <= CompanionRules.POUNCE_MAX;
            case SPIT, QUILL_FAN, ACID_LOB, BEAM, RAIL, STUN_BOLT, STUN_FAN ->
                    d >= CreatureTactics.SPIT_MIN && d <= Shot.byKind(k).orElseThrow().range;
            case LUNGE -> d >= CreatureTactics.LUNGE_MIN && d <= CreatureTactics.LUNGE_MAX;
            default -> false;
        };
    }
}
