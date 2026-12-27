package dev.primordia.core.weapon;

import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.weapon.Piece.Kind;

/**
 * What a crafted tail makes of the tail slam. The body still decides how hard it hits. Two budgets keep it near the plain slam's: damage and
 * how soon it comes again share one, reach and arc the other, so a heavy tail hits harder but seldomer, and a long one sweeps a narrower arc.
 * Checked over every combination in WeaponTests.
 *
 * @param damage   what a plain slam's damage is multiplied by
 * @param recharge ticks until the next
 * @param reach    blocks past the body
 * @param arc      degrees behind it
 * @param push     how far it throws what it hits
 */
public record TailStats(Kind kind, double damage, int recharge, double reach, double arc, double push, double tier) {
    private static final MoveRules.Shape PLAIN = MoveRules.shape(MoveRules.Kind.TAIL_SLAM);
    /** The most damage over time and ground covered come to, over a plain slam's. */
    public static final double MOST = 1.15, MOST_GROUND = 1.3;
    public static final double MAX_REACH = .6;
    /** Ticks at the lightest and the heaviest. */
    public static final int SOONEST = 130, LATEST = 180;
    /** How long a piercing tail slows what it hits. */
    public static final int SLOW_TICKS = 30;
    private static final double PLAIN_SPEED = 1.08, FIRST_GAIN = 1.02, TIER_GAIN = .035;

    private static final Heft FIRST = Heft.of(Design.FIRST_TAIL);

    /** Only for a tail. */
    public static TailStats of(Design d, Quality q) {
        if (d.family() != Piece.Family.TAIL) throw new IllegalArgumentException("No tail: " + d.code());
        Heft r = Heft.of(d);
        Kind kind = d.blade().kind;
        double tier = d.tier(), collar = d.knuckle().size * d.knuckleSize() / 100.0;
        int recharge = (int) Math.round(clamp(HeavyMoves.COOLDOWN_TICKS / (PLAIN_SPEED * r.ease(FIRST, tier) * (1 + .12 * (collar - .5))), SOONEST, LATEST));
        double gain = Math.min(MOST, q.damage * kind.damage * (FIRST_GAIN + TIER_GAIN * (tier - 1)));
        double reach = PLAIN.reach() + clamp(r.length() - FIRST.length(), 0, MAX_REACH);
        double arc = Math.min(widest(kind), PLAIN.angle() * MOST_GROUND * PLAIN.reach() * PLAIN.reach() / (reach * reach));
        double push = PLAIN.knockback() * (kind == Kind.BLUNT ? 1.2 : .9) * (1 + .15 * d.spur().weight * d.spurSize() / 100.0);
        return new TailStats(kind, gain * recharge / HeavyMoves.COOLDOWN_TICKS, recharge, reach, arc, push, tier);
    }

    private static double widest(Kind kind) {
        return switch (kind) {
            case CUT -> 220;
            case PIERCE -> 90;
            case BLUNT -> 180;
        };
    }

    /** The slam as this tail makes it. */
    public MoveRules.Shape shape() {
        return new MoveRules.Shape(PLAIN.area(), arc, reach, PLAIN.damage() * damage, push, PLAIN.lift(), PLAIN.breaksShield(), PLAIN.blockable());
    }

    /** The slam against another player where weapons are held to tier II: nothing in it is more than the {@code held} tail's, over time either. */
    public MoveRules.Shape shapeHeld(TailStats held) {
        double most = held.damage * Math.min(1, recharge / (double) held.recharge);
        return new MoveRules.Shape(PLAIN.area(), Math.min(arc, held.arc), Math.min(reach, held.reach), PLAIN.damage() * Math.min(damage, most), Math.min(push, held.push),
                PLAIN.lift(), PLAIN.breaksShield(), PLAIN.blockable());
    }

    /** Damage one slam does with a body of this attack. */
    public double slam(double attack) { return attack * PLAIN.damage() * damage; }

    /** What a tail that isn't crafted does, as four numbers: damage a slam, seconds until the next, reach and arc. */
    public static double[] plain(double attack) { return new double[]{attack * PLAIN.damage(), HeavyMoves.COOLDOWN_TICKS / 20.0, PLAIN.reach(), PLAIN.angle()}; }

    public double[] numbers(double attack) { return new double[]{slam(attack), seconds(), reach, arc}; }

    public double seconds() { return recharge / 20.0; }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
