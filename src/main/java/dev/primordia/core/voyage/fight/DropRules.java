package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.ShipClass;

import java.util.Random;

/**
 * Spore's money drop: a ship shot down sometimes drops a little money, the chance set by its kind and the size by
 * how strong its owners are (Spore looks the size up by the owning empire's weapon level). Pure.
 *
 * <p>Strength is a step from 0 to {@link #MAX_STEP}: for an empire's ship its strength, for Corsairs the ring they
 * were met on, for the Gloam the top step. It never reads the player who fired, their ship, rank or party, so the
 * drop can't grow by bringing more or better guns.
 *
 * <p>The size is a third of what the same ship's strongbox holds when it is taken whole (boarding design 6.1), so
 * shooting a ship to pieces always pays less than taking it.
 */
public final class DropRules {
    private DropRules() {}

    /** The top strength step. Each step adds an eighth to a strongbox, so the top step holds half again. */
    public static final int MAX_STEP = 4;
    /** What each strength step adds to a strongbox, as a share. */
    public static final double PER_STEP = 0.125;
    /** A destroyed ship drops this share of its strongbox. */
    public static final double DROP_SHARE = 1.0 / 3;
    /** The reason a downed ship's money is paid with, in the purse's log. */
    public static final String REASON = "ship_drop";

    /** The chance, from 0 to 1, that a ship of this kind drops money when destroyed. A merchant drops cargo instead. */
    public static double chance(ShipKind kind) {
        return switch (kind) {
            case FIGHTER -> 0.25;
            case BOMBER -> 0.40;
            case RAIDER -> 0.60;
            case INTERCEPTOR -> 0.30;
            case GUNSHIP -> 0.50;
            case FLAGSHIP -> 1.0;
            case MERCHANT -> 0.0;
        };
    }

    /** The least a strongbox holds for a ship of this class at strength step 0. */
    public static int strongboxMin(ShipClass c) {
        return switch (c) {
            case A -> 6;
            case B -> 12;
            case C -> 24;
        };
    }

    /** The most a strongbox holds for a ship of this class at strength step 0. */
    public static int strongboxMax(ShipClass c) {
        return switch (c) {
            case A -> 10;
            case B -> 20;
            case C -> 40;
        };
    }

    /** A strength step brought into range. */
    public static int step(int step) {
        return Math.max(0, Math.min(MAX_STEP, step));
    }

    /** What a strength step multiplies a strongbox by: 1 at step 0, 1.5 at the top. */
    public static double strength(int step) {
        return 1 + PER_STEP * step(step);
    }

    /** What a strongbox holds, before it is rounded: a roll between the class's least and most, times strength. */
    public static int strongbox(ShipKind kind, int step, Random r) {
        ShipClass c = kind.shipClass;
        int base = strongboxMin(c) + r.nextInt(strongboxMax(c) - strongboxMin(c) + 1);
        return (int) Math.round(base * strength(step));
    }

    /** The money a destroyed ship's strongbox drops: a third of it, a whole number, at least 1. */
    public static int size(int strongbox) {
        return Math.max(1, (int) Math.round(strongbox * DROP_SHARE));
    }

    /** The least and most a drop can be, for this kind and step. */
    public static int least(ShipKind kind, int step) {
        return size((int) Math.round(strongboxMin(kind.shipClass) * strength(step)));
    }

    public static int most(ShipKind kind, int step) {
        return size((int) Math.round(strongboxMax(kind.shipClass) * strength(step)));
    }

    /** What a destroyed ship drops: 0 most times, else a third of a rolled strongbox. */
    public static int roll(ShipKind kind, int step, Random r) {
        return roll(kind, step, chance(kind), r);
    }

    /** As above with a chance given in place of the kind's (tests use it). */
    public static int roll(ShipKind kind, int step, double chance, Random r) {
        if (chance <= 0 || r.nextDouble() >= chance) return 0;
        return size(strongbox(kind, step, r));
    }
}
