package dev.primordia.core.weapon;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.weapon.Piece.Kind;

/**
 * How claws and jaws fight. Jaws bite slower and harder, and reach no further than a bare hand. The body still decides how hard it hits: a weapon says how often, from how far, with what kind of damage and how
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

    /** Jaws bite at this much of a claw's speed, one bite is worth this much over a bare blow at most, and holding on costs them the rest of this. */
    private static final double BITE_SPEED = .8, MOST_BITE = 1.38, BITE = .965;
    /** How long a full bite holds what it hits, in ticks, and another player, who is held only in a war. */
    public static final int HOLD_TICKS = 10, HOLD_PLAYER_TICKS = 5;

    private static final Heft FIRST = Heft.of(Design.FIRST), FIRST_JAW = Heft.of(Design.FIRST_JAW);

    /** Only for claws and jaws. */
    public static WeaponStats of(Design d, Quality q) {
        if (d.family().way != Piece.Way.BLOW) throw new IllegalArgumentException("Not for a plain blow: " + d.code());
        boolean jaws = d.family() == Piece.Family.JAW;
        Heft r = Heft.of(d), first = jaws ? FIRST_JAW : FIRST;
        Kind kind = d.blade().kind;
        double tier = d.tier();
        double reach = jaws ? 0 : clamp(r.length() - first.length(), 0, MAX_REACH), pace = jaws ? BITE_SPEED : 1;
        double speed = pace * clamp(PLAIN_SPEED * r.ease(first, tier), MIN_SPEED, MAX_SPEED);
        double damage = Math.min((jaws ? MOST_BITE : MOST) / BLOW, q.damage * kind.damage * (jaws ? BITE : 1) / (speed * (1 + .15 * reach)));
        double handling = clamp(.55 * speed / pace + .25 * d.knuckle().size * d.knuckleSize() / 100.0 - .05 * (r.weight() - first.weight()), 0, 1);
        return new WeaponStats(kind, RATE * speed, speed, reach, damage, handling, r.weight(), tier);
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

    /** {@link Kind#through} for its kind. */
    public double through(double damage, double armour) { return kind.through(damage, armour); }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
