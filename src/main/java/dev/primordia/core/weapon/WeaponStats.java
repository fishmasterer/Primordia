package dev.primordia.core.weapon;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.weapon.Piece.Kind;

/**
 * How a design fights. The body still decides how hard it hits: a weapon says how often, from how far, with what kind of damage and how
 * soon after a blow the wearer can dodge. Damage is worked out last, from the speed and reach, so a heavy weapon lands harder blows and a
 * light one more of them, and both come to nearly the same over time. Better material carries its weight better, so every tier
 * beats the last. The numbers are the design's (docs/weapon-parts.md), checked over every combination in WeaponTests.
 *
 * @param rate     blows a second
 * @param reach    blocks past a bare hand's
 * @param damage   what a bare blow of the same body is multiplied by, with {@link #BLOW}
 * @param handling 0 to 1, how soon the wearer is ready again
 * @param tier     1 to 4, with fractions
 */
public record WeaponStats(Kind kind, double rate, double speed, double reach, double damage, double handling, double weight, double tier) {
    /** Blows a second of a weapon of plain speed. A bare hand lands 2 at most, since nothing can be hurt more often. */
    public static final double RATE = 1.6;
    /** How much harder each blow of a weapon is, to make up for landing fewer. */
    public static final double BLOW = 1.25;
    /** The most a blow is worth over a bare one, all told. */
    private static final double MOST = 1.15;
    public static final double MAX_REACH = .6;
    private static final double MIN_SPEED = .8, MAX_SPEED = 1.25, PLAIN_SPEED = 1.18;
    /** The most a body adds to a bare hand grows by this for each tier of its weapon above the first. */
    private static final double CAP_STEP = .5;
    /** Between players, unless the server is at war, no weapon counts for more than this. */
    public static final int PLAYER_TIER = 2;

    private record Raw(double swing, double length, double weight) {
        static Raw of(Design d) {
            double blade = d.bladeSize() / 100.0, knuckle = d.knuckleSize() / 100.0, bone = d.boneSize() / 100.0, spur = d.spurSize() / 100.0;
            double lb = d.blade().size * blade, lo = d.bone().size * bone;
            double wb = d.blade().weight * blade, wk = d.knuckle().weight * knuckle, wo = d.bone().weight * bone, ws = d.spur().weight * spur;
            // How hard it is to swing round the elbow; a spur behind it balances the blade.
            double swing = wb * sq(lo + lb / 2) + wk * sq(lo) + wo * sq(lo / 2);
            return new Raw(swing * (1 - .25 * ws / 1.1), lb + lo, wb + wk + wo + ws);
        }
    }

    private static final Raw FIRST = Raw.of(Design.FIRST);

    public static WeaponStats of(Design d, Quality q) {
        Raw r = Raw.of(d);
        Kind kind = d.blade().kind;
        double tier = d.tier();
        double reach = clamp(r.length - FIRST.length, 0, MAX_REACH);
        double speed = clamp(PLAIN_SPEED * Math.pow(FIRST.swing * (1 + .6 * (tier - 1)) / r.swing, .22), MIN_SPEED, MAX_SPEED);
        double damage = Math.min(MOST / BLOW, q.damage * kind.damage / (speed * (1 + .15 * reach)));
        double handling = clamp(.55 * speed + .25 * d.knuckle().size * d.knuckleSize() / 100.0 - .05 * (r.weight - FIRST.weight), 0, 1);
        return new WeaponStats(kind, RATE * speed, speed, reach, damage, handling, r.weight, tier);
    }

    /** What one blow of a player's body does with it. {@code raw} is the body's attack over a bare hand's 1. */
    public double blow(double raw) { return (1 + bodyAttack(raw, tier)) * BLOW * damage; }

    /** What a blow of a player's body is multiplied by with it on. */
    public double over(double raw) { return blow(raw) / (1 + CombatRules.playerBodyAttack(raw)); }

    /**
     * The share of a blow that counts against another player where weapons are held to {@link #PLAYER_TIER}. {@code held} is the weapon with its
     * pieces held to that ({@link Weapon#heldStats}). Neither one blow nor a second of them does more than that weapon's.
     */
    public double playerShare(double raw, WeaponStats held) { return Math.min(1, held.blow(raw) / blow(raw) * Math.min(1, held.rate / rate)); }

    /** {@link CombatRules#playerBodyAttack}, with a cap that rises with the weapon's tier. */
    private static double bodyAttack(double raw, double tier) {
        double full = CombatRules.BODY_ATTACK_FULL, r = Math.max(0, raw);
        return r <= full ? r : Math.min(CombatRules.BODY_ATTACK_CAP + CAP_STEP * (tier - 1), full + (r - full) * CombatRules.BODY_ATTACK_FALLOFF);
    }

    /**
     * What a companion's blows are multiplied by. Its body isn't held to a player's cap and it bites at its own pace, so the weapon's speed and
     * tier go into the damage.
     */
    public double companionDamage() { return damage * speed * (1 + CAP_STEP * (tier - 1) / (1 + CombatRules.BODY_ATTACK_CAP)); }

    /** {@link #playerShare} of a companion's blow. */
    public double companionPlayerShare(WeaponStats held) { return Math.min(1, held.companionDamage() / companionDamage()); }

    /** Seconds after a blow before the wearer can dodge. */
    public double dodgeAfter() { return .7 - .5 * handling; }

    /** Damage left after {@code armour} points, as the game works it out, with what this kind ignores taken off first. */
    public double through(double damage, double armour) {
        double a = armour * (1 - kind.ignoresArmour);
        return damage * (1 - Math.min(20, Math.max(a / 5, a - damage / 2)) / 25);
    }

    private static double sq(double v) { return v * v; }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
