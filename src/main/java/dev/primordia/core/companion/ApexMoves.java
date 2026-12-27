package dev.primordia.core.companion;

import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.MoveRules.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * The moves an apex has that no part gives, so no two apexes fight alike. They take the place of the part moves another
 * apex is known for. Their shapes are in {@link MoveRules#shape} and when each is made is in {@link BossMoves}; {@code
 * neoforge.entity.ApexKit} runs them. Pure rules.
 *
 * <p>Redcrag Ravager: {@link Kind#FURROW}, {@link Kind#WHIRL} and {@link Kind#DUST_KICK}, and a pillar it charges into
 * drops {@link #rubble} to hide behind.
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

    /** What an apex with this signature can do, given what its body can. */
    public static List<Kind> moves(Signature apex, List<Kind> body) {
        if (apex != Signature.CHARGES) return body;
        List<Kind> all = new ArrayList<>(List.of(Kind.WHIRL, Kind.FURROW, Kind.DUST_KICK));
        for (Kind k : body) if (k != Kind.STOMP) all.add(k); // the Colossus's
        return all;
    }

    /** Ticks before a part move or one of these can be made again. */
    public static int cooldown(Kind k) {
        return switch (k) {
            case WHIRL -> 200;
            case FURROW -> 160;
            case DUST_KICK -> 400;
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
