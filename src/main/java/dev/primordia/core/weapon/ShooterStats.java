package dev.primordia.core.weapon;

import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.weapon.Piece.Kind;

/**
 * What a crafted shooter makes of the body's shot. The body still decides how hard it hits. The dart is its kind and how hard and how often it
 * fires, the muzzle how straight, the barrel how far and the sac how many shots it has before it overheats. Three limits keep it near the
 * plain quills' and acid's, whatever it is made of: damage a second while it fires, damage in one burst, and damage over a burst and the
 * cooling after it. So a big sac is one huge burst and a long wait. Checked over every combination in ShooterTests.
 *
 * <ul>
 *   <li><b>Cut</b> scatters 3 to 5 splinters, which all land only up close.</li>
 *   <li><b>Pierce</b> is one dart that flies far and ignores some armour, for less damage.</li>
 *   <li><b>Blunt</b> is a lump lobbed onto where you look, with a splash, which knocks a troop out up close.</li>
 * </ul>
 *
 * @param rule   how it fires in a player's hands; its damage is one projectile's
 * @param count  projectiles a shot
 * @param fan    degrees between them
 * @param splash how far round a lump the rest are hit, blocks; 0 for the others
 */
public record ShooterStats(Kind kind, FireRule rule, int count, double fan, double splash, double tier) {
    /** The most over the best shot of a body without one: attacks a second while firing, attacks in a burst, and attacks a second with the cooling. */
    public static final double MOST_FIRING = 1.73, MOST_BURST = 8.3, MOST_CYCLE = .56;
    /** What those of a first shooter of plain make are. */
    private static final double FIRING = 1.5, CYCLE = .485, SMALL_BURST = 5, BIG_BURST = 8.3;
    private static final double MOST = 1.15, FIRST_GAIN = 1.02, TIER_GAIN = .035;
    /** What each kind pays: reach and armour ignored for pierce, a splash for blunt. */
    private static final double PIERCE_SHARE = .78, BLUNT_SHARE = .94;
    /** What those around a lump take of it. */
    public static final double SPLASH = .4;
    /** A lump that flew no further than this knocks out the troop it would have killed. */
    public static final double KNOCKS_OUT = 8;
    /** What the longest barrel costs in damage. */
    private static final double FAR_COSTS = .08;

    private static final Heft FIRST = Heft.of(Design.FIRST_SHOOTER);
    private static final double SHORTEST = .35 * .9, LONGEST = .75 * 1.1, WIDEST = 1.1 * 1.1, HEAVIEST = 1.6 * 1.1;

    /** Only for a shooter. */
    public static ShooterStats of(Design d, Quality q) {
        if (d.family() != Piece.Family.SHOOTER) throw new IllegalArgumentException("No shooter: " + d.code());
        Kind kind = d.blade().kind;
        double tier = d.tier(), far = (d.bone().size * d.boneSize() / 100.0 - SHORTEST) / (LONGEST - SHORTEST);
        double straight = d.knuckle().size * d.knuckleSize() / 100.0 / WIDEST, sac = d.spur().weight * d.spurSize() / 100.0 / HEAVIEST;
        int usual = switch (kind) { case CUT -> 16; case PIERCE -> 13; case BLUNT -> 21; };
        int every = (int) Math.round(usual / clamp(Heft.of(d).ease(FIRST, tier), .75, 1.25));
        double gain = Math.min(MOST, q.damage * (FIRST_GAIN + TIER_GAIN * (tier - 1))) * (1 - FAR_COSTS * far)
                * switch (kind) { case CUT -> 1; case PIERCE -> PIERCE_SHARE; case BLUNT -> BLUNT_SHARE; };
        double shot = FIRING * gain * every / 20, burst = Math.min(MOST_BURST, (SMALL_BURST + (BIG_BURST - SMALL_BURST) * sac) * gain);
        int shots = Math.max(2, (int) Math.floor(burst / shot + 1e-9));
        shot = Math.min(shot, MOST_BURST / shots);
        // What it did is worked off afterwards, so every sac comes to the same over a burst and its cooling.
        int cool = (int) Math.ceil(20 * shots * shot / (CYCLE * gain) - shots * every);
        int count = kind == Kind.CUT ? 3 + (d.blade().tier >= 4 ? 2 : d.blade().tier >= 2 ? 1 : 0) : 1;
        double reach = switch (kind) { case CUT -> 20 + 8 * far; case PIERCE -> 30 + 10 * far; case BLUNT -> 20 + 6 * far; };
        double speed = switch (kind) { case CUT -> 2.4; case PIERCE -> 3; case BLUNT -> 0; };
        FireRule.Mode mode = switch (kind) { case CUT -> FireRule.Mode.SCATTER; case PIERCE -> FireRule.Mode.SEMI; case BLUNT -> FireRule.Mode.LOB; };
        return new ShooterStats(kind, new FireRule(mode, every, 0, shot / count, 0, shots, cool, reach, speed, 2.2 - 1.7 * straight), count,
                count == 1 ? 0 : (7 - 3.5 * straight) * 3 / count, kind == Kind.BLUNT ? 1.5 + .5 * (d.blade().tier - 1) / 3 : 0, tier);
    }

    /** What one shot does if all of it lands, in attacks. */
    public double worth() { return count * rule.damage(); }

    /** Attacks a second while firing without a pause. */
    public double firing() { return 20 * worth() / rule.every(); }

    /** The most a whole burst does, in attacks. */
    public double burst() { return rule.shots() * worth(); }

    /** Attacks a second over a burst and the cooling after it. */
    public double cycle() { return 20 * burst() / (rule.shots() * rule.every() + rule.coolTicks()); }

    /** What is left of a hit after flying {@code blocks}: full for half its reach, half at the end of it. */
    public double left(double blocks) { return rule.left(blocks); }

    /** The share of a hit that counts against another player where weapons are held to tier II. {@code held} is the weapon with its pieces held to that. */
    public double playerShare(ShooterStats held) { return Math.min(1, held.firing() / firing()) * Math.min(1, held.burst() / burst()); }

    /** What one projectile of a creature's does, in attacks: it keeps the pace of its own part, so what it does is that shot's with this one's gain. An
     * acid sac's is long because of its pool, which no dart leaves, so one hit doesn't make up for all of it. */
    public double creature(Shot part) { return CREATURE * Math.min(Shot.QUILLS.cooldownTicks, part.cooldownTicks) * firing() / FIRING / count; }

    /** What a creature's fan of quills does for each tick of its recharge. */
    private static final double CREATURE = Shot.QUILLS.count * Shot.QUILLS.damage / Shot.QUILLS.cooldownTicks;

    /** Four numbers to show: damage a shot, shots in a row before it overheats, reach, and how far off it may go from the hip, in degrees. */
    public double[] numbers(double attack) { return new double[]{attack * worth(), rule.shots(), rule.reach(), rule.spread()}; }

    /** The same for a body's own shot. */
    public static double[] plain(Shot s, double attack) {
        FireRule r = FireRule.of(s);
        return new double[]{attack * r.worth(s), r.shots(), r.reach(), r.spread()};
    }

    public double seconds() { return rule.every() / 20.0; }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
