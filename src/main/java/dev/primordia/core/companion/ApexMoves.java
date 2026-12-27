package dev.primordia.core.companion;

import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.MoveRules.Kind;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The moves an apex has that no part gives, so no two apexes fight alike. They take the place of the part moves another
 * apex is known for. Their shapes are in {@link MoveRules#shape} and when each is made is in {@link BossMoves}; {@code
 * neoforge.entity.ApexKit} runs them. Pure rules.
 *
 * <p>Redcrag Ravager: {@link Kind#FURROW}, {@link Kind#WHIRL} and {@link Kind#DUST_KICK}, and a pillar it charges into
 * drops {@link #rubble} to hide behind.
 *
 * <p>Vinefang Stalker: {@link Kind#DROP}, {@link Kind#SNARE} and {@link Kind#RAKE}, and {@link Kind#FADE} before it ambushes.
 *
 * <p>Frostmane Colossus: {@link Kind#AVALANCHE}, {@link Kind#BOULDER} and {@link Kind#HUG}, and {@link Kind#WHITEOUT} at the end.
 *
 * <p>Ashen Ribwalker: {@link Kind#REAP}, {@link Kind#GRASP} and {@link Kind#SHROUD}.
 */
public final class ApexMoves {
    private ApexMoves() {}

    /** How far a furrow runs past its tusks, and half its width, blocks. */
    public static final double FURROW_REACH = 9, FURROW_HALF_WIDTH = 0.8;
    /** Blocks a furrow runs a tick. */
    public static final double FURROW_SPEED = 0.9;
    /** How long a kicked-up cloud hangs: through the wind-up of the charge that follows it, ticks. */
    public static final int DUST_TICKS = 70;
    /** How far from its middle the cloud reaches, blocks. */
    public static final double DUST_RADIUS = 2.5;

    // ---- Vinefang Stalker -----------------------------------------------------------------------------------

    /** How far off its target may be for it to drop on them, blocks. */
    public static final double DROP_MIN = 3, DROP_MAX = 14;
    /** A drop, in ticks from the leap: out of sight, the spot chosen, and down it comes; it lands a few ticks later. */
    public static final int DROP_HIDDEN = 6, DROP_AIMED = 14, DROP_FALLS = 22, DROP_LASTS = 26;
    /** How high it leaps, and from how high it falls, blocks. */
    public static final double DROP_HEIGHT = 8;
    /** How long a snare holds, ticks. */
    public static final int SNARE_TICKS = 30;
    /** Its slashes, and the ticks between two of them: no fewer, or one still protects whoever it hit from the next. */
    public static final int RAKES = 3, RAKE_GAP_TICKS = 10;
    /** How far it may turn between two slashes, degrees. */
    public static final double RAKE_TURN = 70;
    /** How far off an ambush may start, how wide it goes round, blocks, and for how long, ticks. */
    public static final double AMBUSH_FROM = 12, AMBUSH_ROUND = 6;
    public static final int FADE_TICKS = 32;
    /** Found while hidden, it is stunned this long, ticks. */
    public static final int FOUND_TICKS = 50;

    // ---- Frostmane Colossus ---------------------------------------------------------------------------------

    /** How far the snow rolls past its body, blocks, and how far a tick. */
    public static final double AVALANCHE_REACH = 6, AVALANCHE_SPEED = 0.45;
    public static final double BOULDER_MIN = 5;
    /** A boulder that comes back stuns it this long, ticks. */
    public static final int BOULDER_STUN_TICKS = 40;
    /** How long it holds on, ticks; it squeezes every so many, each for this share of its attack. */
    public static final int HUG_TICKS = 34, SQUEEZE_TICKS = 10;
    public static final double SQUEEZE = 0.25;
    /** It lets go once it has lost this share of its health; blows from whoever it holds count half. */
    public static final double HUG_BREAKS = 0.03, HELD_SHARE = 0.5;
    /** Broken free of, it is stunned this long, ticks. */
    public static final int HUG_STUN_TICKS = 40;
    /** How long the blizzard blows: through both slams, ticks. How far it reaches, blocks. */
    public static final int BLIZZARD_TICKS = 190;
    public static final double BLIZZARD_RANGE = 24;

    // ---- Ashen Ribwalker ------------------------------------------------------------------------------------

    /** Closer to its body than this the long sweep passes over, blocks. */
    public static final double REAP_INSIDE = 1.2;
    /** How many hands come up, the ticks between two of them, and from the first glow to the grab. */
    public static final int HANDS = 4, HAND_EVERY_TICKS = 9, HAND_RISES_TICKS = 16;
    /** How wide one of them grabs, and how far off it calls them up, blocks. */
    public static final double GRASP_RADIUS = 1.1, GRASP_RANGE = 16;
    /** How long shots slide off it, ticks. */
    public static final int SHROUD_TICKS = 100;

    /** The part moves an apex goes without, because another is known for them or its own take their place. */
    private static final Set<Kind> NOT_RAVAGER = EnumSet.of(Kind.STOMP),
            NOT_STALKER = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.ROAR, Kind.STOMP, Kind.TAIL_SLAM),
            NOT_COLOSSUS = EnumSet.of(Kind.CHARGE, Kind.POUNCE, Kind.STOMP, Kind.TAIL_SLAM, Kind.GORE_SWEEP, Kind.ROAR),
            NOT_RIBWALKER = EnumSet.of(Kind.CHARGE, Kind.DOUBLE_SWIPE, Kind.STOMP, Kind.TAIL_SLAM);

    /** What an apex with this signature can do, given what its body can. */
    public static List<Kind> moves(Signature apex, List<Kind> body) {
        return switch (apex) {
            case CHARGES -> with(body, NOT_RAVAGER, Kind.WHIRL, Kind.FURROW, Kind.DUST_KICK);
            case AMBUSH -> with(body, NOT_STALKER, Kind.SNARE, Kind.RAKE, Kind.DROP);
            case WHITEOUT -> with(body, NOT_COLOSSUS, Kind.HUG, Kind.AVALANCHE, Kind.BOULDER);
            case DEATH_GLIDE -> with(body, NOT_RIBWALKER, Kind.REAP, Kind.GRASP, Kind.SHROUD);
            default -> body;
        };
    }

    private static List<Kind> with(List<Kind> body, Set<Kind> not, Kind... own) {
        List<Kind> all = new ArrayList<>(List.of(own));
        for (Kind k : body) if (!not.contains(k)) all.add(k);
        return all;
    }

    /** Whether an apex has the charge its rank gives it. */
    public static boolean charges(Signature apex) { return apex != Signature.AMBUSH && apex != Signature.WHITEOUT && apex != Signature.DEATH_GLIDE; }

    /** Whether one of these does nobody any harm by itself. */
    public static boolean harmless(Kind k) { return k == Kind.DUST_KICK || k == Kind.FADE || k == Kind.WHITEOUT || k == Kind.SHROUD; }

    /** About how long the strike of one of these goes on, ticks. */
    public static int lasts(Kind k) {
        return switch (k) {
            case FURROW -> (int) Math.ceil(FURROW_REACH / FURROW_SPEED);
            case DROP -> DROP_LASTS;
            case RAKE -> (RAKES - 1) * RAKE_GAP_TICKS;
            case FADE -> FADE_TICKS;
            case AVALANCHE -> (int) Math.ceil(AVALANCHE_REACH / AVALANCHE_SPEED);
            case HUG -> HUG_TICKS;
            default -> 1;
        };
    }

    /** Ticks before a part move or one of these can be made again. */
    public static int cooldown(Kind k) {
        return switch (k) {
            case WHIRL -> 200;
            case FURROW -> 160;
            case DUST_KICK -> 400;
            case DROP, BOULDER -> 200;
            case SNARE, AVALANCHE, GRASP -> 160;
            case REAP -> 120;
            case SHROUD -> 300;
            case HUG -> 260;
            default -> MoveRules.PART_MOVE_COOLDOWN;
        };
    }

    // ---- rockfall -------------------------------------------------------------------------------------------

    /** The sides of a pillar its top can fall on. */
    public static final int SIDES = 4;

    /**
     * Where the four blocks of a pillar's top layer come to lie beside it: a heap two wide and two high, which a charge
     * can't step over. The pillar still stands tall enough to crash into.
     *
     * @return {x, y, z} from the pillar's low corner at floor height
     */
    public static int[][] rubble(int side) {
        int[][] out = new int[4][];
        for (int i = 0; i < 4; i++) {
            int along = i % 2, up = i / 2;
            out[i] = switch (side) {
                case 0 -> new int[] {2, up, along};
                case 1 -> new int[] {-1, up, along};
                case 2 -> new int[] {along, up, 2};
                default -> new int[] {along, up, -1};
            };
        }
        return out;
    }
}
