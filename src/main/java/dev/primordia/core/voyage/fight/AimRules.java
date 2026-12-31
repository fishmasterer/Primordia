package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.ship.PowerSystem;

import java.util.Optional;

/**
 * Aimed fire (boarding design 4.2): with a ship marked, the mark key steps the aim through its hull and its four systems.
 * Aimed at a system, a hit that gets past the shield always takes a pip from it and does half the hull damage, and the
 * weapon fires at 70% of its rate: slower at killing, good at stopping. Only ships that aren't players' can be aimed
 * at; a player's ship takes hits exactly as P4 says. Pure.
 */
public final class AimRules {
    private AimRules() {}

    /** What an aimed hit does to the hull, as a share. */
    public static final double HULL_SHARE = 0.5;
    /** How fast a weapon fires while aiming at a system, as a share of its rate. */
    public static final double RATE = 0.7;
    /** An AI ship mends a knocked pip only after this many quiet seconds (the shield's own wait). */
    public static final int QUIET_SECONDS = 6;
    /**
     * The engines are a ship's toughest system: stopping it takes hits worth this many times its hull, shared evenly between
     * its engine pips ({@link AdriftRules#stopPips}). So stopping a ship takes about half again as long as sinking it, whatever
     * its size ({@link FightModel#STOPS_LEAST}). Every other system loses a pip to each aimed hit.
     */
    public static final double ENGINE_TOUGHNESS = 1.35;
    /** What one Static lance's bolt counts for against the engines, as damage to a hull. */
    public static final float LANCE_STRAIN = 10;
    /** How far a mark holds, in blocks. */
    public static final double MARK_RANGE = 96;

    /** How far off an enemy ship's hull a shot may go and still hit it, in blocks: a little more the farther off it is. */
    public static double miss(double far) {
        return 0.8 + 0.04 * Math.max(0, far);
    }

    public enum Aim {
        HULL(null), ENGINES(PowerSystem.ENGINES), WEAPONS(PowerSystem.WEAPONS), SHIELD(PowerSystem.SHIELD), DRIVE(PowerSystem.DRIVE);

        private final PowerSystem system;

        Aim(PowerSystem system) {
            this.system = system;
        }

        /** The system it aims at, or none for the hull. */
        public Optional<PowerSystem> system() {
            return Optional.ofNullable(system);
        }

        /** The next step of the mark key, back round to the hull after the drive. */
        public Aim next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** The aim after a press: a player's ship is only ever marked, never aimed at in a system. */
    public static Aim step(Aim now, boolean playerShip) {
        return playerShip ? Aim.HULL : now.next();
    }

    /** What reaches the hull from a hit with this aim. */
    public static float hull(float amount, Aim aim) {
        return aim == Aim.HULL ? amount : (float) (amount * HULL_SHARE);
    }

    /** What wears one engine pip out, as damage to the hull, on a ship of this hull that stops at {@code pips}. */
    public static float pipStrain(float maxHull, int pips) {
        return (float) (maxHull * ENGINE_TOUGHNESS / Math.max(1, pips));
    }

    /** The share of a pip's wear that engines take once they stopped and were started again under cover, so a ship can be stopped again and not only sunk. */
    public static final double PATCHED = 0.2;

    /** A weapon's cooldown with this aim, in ticks. */
    public static int cooldown(int ticks, Aim aim) {
        return aim == Aim.HULL ? ticks : (int) Math.ceil(ticks / RATE);
    }
}
