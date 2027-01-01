package dev.primordia.core.civ.war;

import dev.primordia.core.people.WayOfLife;

import javax.annotation.Nullable;
import java.util.function.DoublePredicate;

/** How fliers get over a besieged city's wall and diggers under it, and what its people do about it (docs/sieges.md, "Over the wall and under it"). Pure. */
public final class WallCross {
    private WallCross() {}

    /** Which way one crosses. */
    public enum How {
        OVER, UNDER;

        /** What a line of troops does, or null for the many who do neither. */
        @Nullable
        public static How of(Troop.Role role) {
            return role.has(Troop.Trait.FLIES) ? OVER : role.has(Troop.Trait.DIGS) ? UNDER : null;
        }
    }

    /** What a city has against wings: its guards come up to meet them, its streets have roofs over them, or the guards on the wall throw nets. */
    public enum Answer { FLIERS, ROOFS, NETS }

    public static Answer answer(@Nullable WayOfLife way) {
        return way == WayOfLife.WING ? Answer.FLIERS : way == WayOfLife.BURROWER ? Answer.ROOFS : Answer.NETS;
    }

    /** Whether its people feel somebody dig under them, and wait where they come up. */
    public static boolean feels(@Nullable WayOfLife way) {
        return way == WayOfLife.BURROWER;
    }

    /** Blocks a flier goes in a tick, and a digger. */
    public static double pace(How how) {
        return how == How.OVER ? 0.5 : 0.16;
    }

    /** Ticks one takes before it starts: a flier to get up, and a digger to dig itself in. */
    public static int ready(How how) {
        return how == How.OVER ? 10 : SiegeTuning.now().digSeconds() * SiegeRules.SECOND;
    }

    /** How far between two looks at the ground. */
    private static final double STEP = 2;

    /** Whether there is earth all the way along so many blocks: {@code earth} says it of a spot that far from the start. A single stone doesn't stop anybody, a cellar or a seam of rock does. */
    public static boolean dug(double length, DoublePredicate earth) {
        int bad = 0;
        for (double at = 0; at <= length; at += STEP) {
            bad = earth.test(at) ? 0 : bad + 1;
            if (bad > 1) return false;
        }
        return true;
    }

    /** Whether a guard who threw a net then has another ready. */
    public static boolean throwsNet(long last, long now) {
        return now - last >= SiegeTuning.now().netSeconds() * (long) SiegeRules.SECOND;
    }
}
