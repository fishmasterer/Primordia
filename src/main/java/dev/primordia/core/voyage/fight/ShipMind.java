package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.PowerSystem;

/**
 * What a ship that isn't a player's does next (boarding design 4.3): every {@link #THINK_SECONDS} it picks one stance
 * from its hull, its shield, its systems and its kind, and where its pips go. A table and a few comparisons. Pure.
 */
public final class ShipMind {
    private ShipMind() {}

    /** It thinks this often. */
    public static final int THINK_SECONDS = 2;
    /** It mends when its shield pool is under this share. */
    public static final double MEND_UNDER = 1.0 / 3;
    /** A mending ship breaks off to this far. */
    public static final double MEND_RANGE = 40;
    /** It may strike its colours at or under this hull share, with its shield down and nobody of its own side near. */
    public static final double STRIKE_UNDER = 0.4;
    /** An empire ship hit first in its own space calls for help, which comes this many seconds later (brief W-b). */
    public static final int HELP_SECONDS = 90;
    /** A ship that runs spools this long before it jumps away; a hit sets the spool back by half (P3). */
    public static final int SPOOL_SECONDS = 8;
    /** An AI ship's hit that gets past a player's shield knocks a pip out of its Weapons or Shield this often: a third
     * of the rate a player's aimed fire does (always). Never its Engines or Drive, so a player can always run. */
    public static final double AIM_CHANCE = 1.0 / 3;

    public enum Stance {
        /** Close and fire. */
        PRESS,
        /** A fighter's strafing run: fast passes, nose and tail. */
        PASS,
        /** Stay by the ship it guards (a merchant or a gunship). */
        GUARD,
        /** Pips to the shield; break off to {@link #MEND_RANGE}. */
        MEND,
        /** Spool and get away; needs its Drive. */
        RUN,
        /** Beaten: it stops firing and will hear terms (B1 step 4). */
        STRIKE
    }

    /**
     * What it knows.
     *
     * @param hull      its hull share, 0 to 1
     * @param shield    its shield pool share, 0 to 1 (1 for a ship with no shield, which never mends for it)
     * @param hasShield it has a pool at all
     * @param weaponsOut its Weapons system is at 0 pips
     * @param driveOut  its Drive system is at 0 pips
     * @param foe       a foe is in reach
     * @param friends   another ship of its side is near (it isn't alone)
     * @param guards    a ship it guards is near
     */
    public record Seen(double hull, double shield, boolean hasShield, boolean weaponsOut, boolean driveOut, boolean foe, boolean friends, boolean guards) {}

    /** Its stance. Order matters: the first row that fits wins. */
    public static Stance stance(NpcShip kind, Seen s) {
        if (kind.strikes() && !s.friends() && s.hull() <= STRIKE_UNDER && (!s.hasShield() || s.shield() <= 0)) return Stance.STRIKE;
        if (kind.runAt() > 0 && s.hull() <= kind.runAt() && !s.driveOut()) return Stance.RUN;
        if (!s.foe()) return s.guards() ? Stance.GUARD : Stance.PRESS;
        if (s.hasShield() && s.shield() < MEND_UNDER || s.weaponsOut()) return Stance.MEND;
        if (s.guards() && kind.kind() != ShipKind.FIGHTER) return Stance.GUARD;
        return kind.kind() == ShipKind.FIGHTER ? Stance.PASS : Stance.PRESS;
    }

    /** The system it gives its spare pips to in a stance. */
    public static PowerSystem favours(Stance s) {
        return switch (s) {
            case PRESS, PASS -> PowerSystem.WEAPONS;
            case RUN -> PowerSystem.DRIVE;
            case GUARD, MEND, STRIKE -> PowerSystem.SHIELD;
        };
    }

    /** Whether it fires in a stance. */
    public static boolean fires(Stance s) {
        return s == Stance.PRESS || s == Stance.PASS || s == Stance.GUARD;
    }

    /** Whether an AI ship's hit may knock this system out of a player's ship: only Weapons or Shield. */
    public static boolean aims(PowerSystem sys) {
        return sys == PowerSystem.WEAPONS || sys == PowerSystem.SHIELD;
    }

    /** The system an AI ship's aimed hit takes a pip from: the Weapons or the Shield, by chance. */
    public static PowerSystem aimAt(java.util.Random r) {
        return r.nextBoolean() ? PowerSystem.WEAPONS : PowerSystem.SHIELD;
    }

    /** The spool left after a hit: set back by half. */
    public static int spoolAfterHit(int spooled) {
        return Math.max(0, spooled / 2);
    }
}
