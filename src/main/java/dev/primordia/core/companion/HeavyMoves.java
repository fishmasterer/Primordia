package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;

import java.util.List;

/**
 * Your body's heavy move (combat-allies-reputation plan, C3): one key makes the part move your own body has, with
 * the same shape it has on a wild creature or an ally, after a short wind-up in which you can't turn. A tail slam
 * when the target is behind you, otherwise the first heavy part move on the body. Pure rules.
 */
public final class HeavyMoves {
    private HeavyMoves() {}

    /** Wind-up before the strike, ticks: you can't turn while it runs. */
    public static final int WINDUP_TICKS = 12;
    /** Recharge, ticks (8 s). */
    public static final int COOLDOWN_TICKS = 160;
    /** The player's charge runs this many ticks. */
    public static final int CHARGE_TICKS = 10;
    /** Part moves a player can make with the key, in the order a body with several picks them. */
    public static final List<Kind> ORDER = List.of(Kind.CLEAVE, Kind.HAMMER, Kind.STUN_JAB, Kind.STUN_SWEEP, Kind.GORE_SWEEP, Kind.DOUBLE_SWIPE, Kind.STOMP, Kind.TAIL_SLAM, Kind.CHARGE);

    /** The heavy move for this body, or null when it has none (and the key hint is hidden). */
    public static Kind of(MoveRules.Body body, boolean targetBehind) {
        if (targetBehind && body.has(Kind.TAIL_SLAM)) return Kind.TAIL_SLAM;
        for (Kind k : ORDER) if (body.has(k)) return k;
        return null;
    }

    /** As above, for a player who holds back ({@link WeaponRules#HELD_BACK}): a stunning move first, if the body has one. */
    public static Kind of(MoveRules.Body body, boolean targetBehind, boolean holdsBack) {
        if (holdsBack) for (Kind k : ORDER) if (k.stuns() && body.has(k)) return k;
        return of(body, targetBehind);
    }

    /**
     * As above, for a player who may know how to slam out of a charge ({@code Talent.SKID_SLAM}). A body with a tail slam would never charge, for
     * that comes last: whoever knows this does so before a slam or a stomp, while nothing is behind them.
     */
    public static Kind of(MoveRules.Body body, boolean targetBehind, boolean holdsBack, boolean skidSlam) {
        Kind k = of(body, targetBehind, holdsBack);
        return skidSlam && !targetBehind && (k == Kind.TAIL_SLAM || k == Kind.STOMP) && body.has(Kind.TAIL_SLAM) && body.has(Kind.CHARGE) ? Kind.CHARGE : k;
    }

    /** Whether this body has a heavy move at all. */
    public static boolean has(MoveRules.Body body) {
        return of(body, false) != null;
    }
}
