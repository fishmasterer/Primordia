package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Sides;
import dev.primordia.core.companion.MoveRules.Weight;
import dev.primordia.core.companion.MoveRules.Zone;

/**
 * The hide of a wild giant or apex: it shrugs off most hits, and each has a moment when it is open, so the way to win
 * is to dodge its move and then punish. Its parts protect the same sides as on any body ({@link Sides}), only better,
 * and a few bosses have a hide of their own ({@link Body}). Alphas keep the ordinary numbers. Pure rules;
 * {@code neoforge.entity.BossWeakness} applies them.
 */
public final class BossHide {
    private BossHide() {}

    /** A hit on an armoured side does this much (70% on any other creature) and fills no stagger bar. */
    public static final double GUARDED = 0.3;
    /** A shot does this much on a plain side. On an armoured one it bounces off. */
    public static final double SHOT_PLAIN = 0.5;
    /** The same through the Frostmane Colossus's fur. */
    public static final double SHOT_FUR = 0.25;
    /** A shot on the soft side does what it always did before sides counted. */
    public static final double SHOT_SOFT = 1;
    /** A shot fills the stagger bar this much as fast as a bite of the same damage. */
    public static final double SHOT_STAGGER = 0.5;
    /** A giant's head stays down this long after a stomp (2 s), and it is open. */
    public static final int GIANT_STOMP_REST_TICKS = 40;
    /** With no opening for this long in a fight (12 s), its next move is one with a long rest. */
    public static final int NO_OPENING_TICKS = 240;

    /** Whose hide it is. */
    public enum Body {
        /** Protected by its parts and nothing else. */
        PARTS,
        /** Legs armoured all round, and the rest of it is too high to reach. */
        GIANT,
        /** Redcrag Ravager: plates front and back, and flanks that are plain, not soft. */
        RAVAGER,
        /** Frostmane Colossus: plates in front, thick fur everywhere else. Its belly shows from behind as it rears up to stomp. */
        COLOSSUS,
        /** Ashen Ribwalker: light bones, no armour whatever its parts, and easily knocked out of the air. */
        RIBWALKER
    }

    /**
     * How a hit lands.
     *
     * @param parts       the sides its parts protect
     * @param zone        where it was hit
     * @param open        it is spent or stunned
     * @param rearExposed it has just slammed its tail
     * @param rearingUp   it is winding up a stomp
     */
    public static HitKind hit(Body body, Sides parts, Zone zone, boolean open, boolean rearExposed, boolean rearingUp) {
        if (open) return HitKind.OPEN;
        if (zone == Zone.REAR && rearExposed) return HitKind.SOFT;
        return switch (body) {
            case PARTS -> parts.hit(zone, false, false);
            case GIANT -> HitKind.GUARDED;
            case RAVAGER -> zone == Zone.SIDE ? HitKind.PLAIN : HitKind.GUARDED;
            case COLOSSUS -> zone == Zone.FRONT ? HitKind.GUARDED : zone == Zone.REAR && rearingUp ? HitKind.SOFT : HitKind.PLAIN;
            case RIBWALKER -> Sides.PLAIN.hit(zone, false, false);
        };
    }

    /** Times the damage of a bite, a blow or anything else that isn't a shot. */
    public static double blow(HitKind hit) { return hit == HitKind.GUARDED ? GUARDED : hit.multiplier; }

    /** Times the damage of a shot; 0 means it bounces off, with everything it carries. */
    public static double shot(Body body, HitKind hit, boolean gliding) {
        if (hit == HitKind.OPEN) return hit.multiplier;
        if (body == Body.RIBWALKER && gliding) return 1;
        return switch (hit) {
            case GUARDED -> 0;
            case SOFT -> SHOT_SOFT;
            default -> body == Body.COLOSSUS ? SHOT_FUR : SHOT_PLAIN;
        };
    }

    /**
     * Times the damage of an arrow, or whatever else Minecraft shoots or throws, at a boss with this hide, or at a rival chief, who has none
     * ({@code null}). An opening is for those who are near enough to be hit back, so an arrow gets no more from it than from a plain side.
     * It fills no stagger bar. One that glides is brought down by an arrow as by any shot.
     */
    public static double arrow(Body body, HitKind hit, boolean gliding) {
        HitKind h = hit == HitKind.OPEN ? HitKind.PLAIN : hit;
        return body == null ? h.multiplier * SHOT_PLAIN : shot(body, h, gliding);
    }

    /** How much a hit of {@code damage} fills the stagger bar. */
    public static double stagger(double damage, HitKind hit, boolean shot) {
        return hit == HitKind.GUARDED ? 0 : StaggerRules.fill(damage, hit) * (shot ? SHOT_STAGGER : 1);
    }

    /** Ticks it is spent after a move. A giant's stomp, or the sweep one of the sea makes in its place, takes the most out of it. */
    public static int rest(Body body, Kind k) {
        return body == Body.GIANT && (BossReach.stomps(k) || k == Kind.TAIL_WAVE) ? Math.max(GIANT_STOMP_REST_TICKS, k.weight.recovery) : k.weight.recovery;
    }

    /** Whether a hit knocks it out of the air. */
    public static boolean dropsFrom(Body body, boolean gliding) { return gliding && body == Body.RIBWALKER; }

    /** Whether it owes an opening, {@code sinceOpen} ticks after its last one. */
    public static boolean owesOpening(long sinceOpen) { return sinceOpen >= NO_OPENING_TICKS; }

    /** Whether a move ends in a rest long enough to be an opening. */
    public static boolean opens(Kind k) { return k.weight != Weight.LIGHT; }
}
