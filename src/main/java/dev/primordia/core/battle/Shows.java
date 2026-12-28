package dev.primordia.core.battle;

import dev.primordia.core.companion.MoveRules.Phase;

import javax.annotation.Nullable;

/**
 * What a fighter in a {@link Bout} is seen to do: the phase of its move, for how many ticks, and the blow and the side of it. Asked once a
 * tick of each; a phase lasts for as long as nothing else is said.
 */
public final class Shows {
    /** Ticks a bite is seen to land for. */
    public static final int BITE = 4;

    /** @param ticks how long it takes, where that is known; for a guard, what {@code FightMoves.JOLT} says of it */
    public record Move(Phase phase, int ticks, @Nullable BlowKind blow, @Nullable Side side) {
        public static final Move NONE = new Move(Phase.NONE, 0, null, null);
    }

    private Move is = Move.NONE;
    private int bitesUntil, joltedUntil, jolts;

    /** It has just taken a blow on its guard, which stays up a moment longer. */
    public void jolted(int now) {
        joltedUntil = now + BITE;
        jolts++;
    }

    /** What it does now. The same one as a tick before if nothing has changed. */
    public Move of(Fighter f, int now) {
        if (f.lands) bitesUntil = now + BITE;
        int in = f.landsIn(now);
        boolean jolt = now < joltedUntil;
        Phase p = now < f.downUntil ? Phase.NONE : in >= 0 ? Phase.TELL : f.lands || now < bitesUntil ? Phase.STRIKE : f.guards(now) || f.fooled(now) || f.braces(now) || jolt ? Phase.GUARD : f.open(now) ? Phase.RECOVERY : Phase.NONE;
        Side side = p == Phase.TELL || p == Phase.STRIKE ? f.side : p == Phase.GUARD ? f.guardSide : null;
        BlowKind blow = p == Phase.TELL || p == Phase.STRIKE ? f.blow : null;
        int ticks = p == Phase.TELL ? in : p == Phase.GUARD && jolt ? 1 + jolts % 2 : p == Phase.NONE ? 0 : BITE;
        if (p != is.phase || side != is.side || blow != is.blow || p == Phase.GUARD && ticks != is.ticks) is = new Move(p, ticks, blow, side);
        return is;
    }
}
