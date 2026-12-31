package dev.primordia.core.battle;

import dev.primordia.core.civ.war.SquadTuning;

/**
 * How hard a blow looks and sounds where it lands. Looks only: a shove is drawn, and the body it is drawn on never leaves its place, so
 * nothing here can change who wins.
 *
 * @param shove blocks the one it lands on is thrown back before its line pulls it in again
 * @param hold  ticks both bodies hold still as it lands
 * @param heavy whether it raises dust and sounds deep
 */
public record Impact(Kind kind, double shove, int hold, boolean heavy) {
    public enum Kind {
        /** It lands. */ HIT,
        /** A shot lands. */ SHOT,
        /** It is turned aside, and the striker reels. */ GUARDED,
        /** A charge knocks somebody down. */ CHARGED,
        /** It breaks off the blow or the guard of whom it hits. */ BROKEN,
        /** It meets nobody. */ MISSED,
        /** A charge runs onto spikes or shields: the one thrown back is the one who charged. */ STOPPED,
        /** Somebody beside one whom a charge hit. */ PUSHED
    }

    /** The most and least anyone is thrown back, and how far those beside a charge are. */
    static final double MOST = 0.5, LEAST = 0.06, BESIDE = 0.22;
    /** The share of its health from which a blow is a heavy one. */
    static final double HARD = 0.15;
    /** Those beside a charge stand no further off than this many blocks, and no more than so many are pushed. */
    public static final double NEAR = 2.2;
    public static final int PUSHED = 4;

    /** @param damage what it did, or would have done had it not been turned aside */
    public static Impact of(Fighter by, Fighter to, Kind kind, double damage) {
        if (kind == Kind.PUSHED) return new Impact(kind, BESIDE, 0, false);
        if (kind == Kind.CHARGED || kind == Kind.STOPPED) return new Impact(kind, MOST, 3, true);
        if (kind == Kind.MISSED) return new Impact(kind, 0, 0, false);
        double share = Math.min(1, damage * SquadTuning.now().fieldHealth() / to.whole), bigger = Math.max(0.5, Math.min(2, Math.sqrt(size(by) / size(to))));
        boolean heavy = share >= HARD;
        double shove = Math.max(LEAST, Math.min(MOST, bigger * (0.08 + 1.2 * share)));
        return switch (kind) {
            case SHOT -> new Impact(kind, shove / 2, 0, false);
            case GUARDED -> new Impact(kind, shove / 2, heavy ? 3 : 2, heavy);
            default -> new Impact(kind, shove, heavy ? 3 : 2, heavy);
        };
    }

    /**
     * The same outside a battle, for tribes in the open world.
     *
     * @param share  the share of its whole health it lost
     * @param bigger how many times as big as it the striker is
     */
    public static Impact of(Kind kind, double share, double bigger) {
        if (kind == Kind.CHARGED || kind == Kind.STOPPED) return new Impact(kind, MOST, 3, true);
        boolean heavy = share >= HARD;
        double shove = Math.max(LEAST, Math.min(MOST, Math.max(0.5, Math.min(2, Math.sqrt(bigger))) * (0.08 + 1.2 * Math.min(1, share))));
        return kind == Kind.SHOT ? new Impact(kind, shove / 2, 0, false) : new Impact(kind, shove, heavy ? 3 : 2, heavy);
    }

    /** Blocks a tick one who falls to this is thrown at. */
    public double throwsAt() {
        return 0.1 + 0.35 * shove;
    }

    private static double size(Fighter f) {
        return f.body * f.deep;
    }
}
