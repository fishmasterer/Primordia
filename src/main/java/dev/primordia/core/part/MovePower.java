package dev.primordia.core.part;

import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * What the part that gives a player's Heavy move or mob power adds to it: its tier, and for arms whether there is one or a
 * pair (docs/move-power.md). Nothing here knows of a skill: what skills add is multiplied on top. Wild creatures,
 * companions and crafted tails don't use this. Lunge, Roar, Dash and shots have {@link PartTiers#power} instead.
 */
public final class MovePower {
    private MovePower() {}

    /** More damage, and a shorter recharge, per tier above I. */
    public static final double DAMAGE_STEP = 0.10, REST_STEP = 0.10;
    /** Blocks further it reaches per tier above I. */
    public static final double REACH_STEP = 0.15;
    /** How much longer a charge runs per tier above I. */
    public static final double RUN_STEP = 0.10;
    /** A pair of arms hits this many times as hard as one, in a move of a single blow. */
    public static final double PAIR = 1.25;
    /** The same steps for mob powers: damage, the wait, and how long Whirl lasts. */
    public static final double MOB_DAMAGE_STEP = 0.10, MOB_REST_STEP = 0.10, MOB_LASTS_STEP = 0.10;

    // ---- which parts give it -------------------------------------------------------------------------------------------

    /**
     * The parts of a body that give one move. A mirrored part counts as two of the same tier.
     *
     * @param tier   the best one's tier, 1 to {@link PartTiers#MAX}; 0 with none
     * @param second the second best one's tier, or 0 with only one
     * @param count  how many there are
     */
    public record Grade(int tier, int second, int count) {
        /** No part gives it. It works like tier I. */
        public static final Grade NONE = new Grade(0, 0, 0);
        /** A pair of tier I: for a move whose part isn't known. */
        public static final Grade ONE = new Grade(1, 1, 2);

        /** With {@code n} more of this tier. */
        private Grade with(int t, int n) {
            if (t > tier) return new Grade(t, n > 1 ? t : tier, count + n);
            return new Grade(tier, Math.max(second, t), count + n);
        }

        /** Every part one tier better. */
        private Grade better() { return new Grade(clamp(tier) + 1, second > 0 ? clamp(second + 1) : 0, count); }
    }

    public static Grade grade(Genome g, PartLookup parts, Kind k) { return grade(g, gives(parts, k)); }

    public static Grade grade(Genome g, PartLookup parts, MobPower m) { return grade(g, gives(m)); }

    private static Grade grade(Genome g, Predicate<PartPlacement> gives) {
        Grade out = Grade.NONE;
        for (PartPlacement p : g.parts()) if (gives.test(p)) out = out.with(PartTiers.tierOf(p.partId()), p.instances());
        return out;
    }

    private static Predicate<PartPlacement> gives(PartLookup parts, Kind k) {
        return p -> parts.get(p.partId()).filter(d -> d.moves().contains(k.id())).isPresent();
    }

    private static Predicate<PartPlacement> gives(MobPower m) { return p -> PartTiers.baseOf(p.partId()).equals(m.part); }

    /** Whether arms make this move, so that a pair does more than one. */
    public static boolean arms(Kind k) { return k == Kind.DOUBLE_SWIPE || k == Kind.CLEAVE || k == Kind.HAMMER || k == Kind.STUN_JAB; }

    // ---- what a tier does ----------------------------------------------------------------------------------------------

    private static int clamp(int tier) { return Math.max(1, Math.min(PartTiers.MAX, tier)); }

    /** Times the damage: 1, 1.1, 1.2, 1.3. */
    public static double tierDamage(int tier) { return 1 + DAMAGE_STEP * (clamp(tier) - 1); }

    /** Share of the usual recharge: 1, 0.9, 0.8, 0.7. */
    public static double restShare(int tier) { return 1 - REST_STEP * (clamp(tier) - 1); }

    /** Blocks added to the shape's reach: 0, 0.15, 0.3, 0.45. */
    public static double reach(int tier) { return REACH_STEP * (clamp(tier) - 1); }

    /** Times {@link HeavyMoves#CHARGE_TICKS} that a charge runs: 1, 1.1, 1.2, 1.3. */
    public static double run(int tier) { return 1 + RUN_STEP * (clamp(tier) - 1); }

    // ---- Heavy moves ---------------------------------------------------------------------------------------------------

    /** How often a double swipe strikes: once with one arm, twice with a pair. */
    public static int swipes(Grade g) { return g.count < 2 ? 1 : 2; }

    /** Times the player's attack that swipe 0 or 1 does, each by its own arm's tier. */
    public static double swipe(Grade g, int which) {
        return MoveRules.shape(Kind.DOUBLE_SWIPE).damage() * tierDamage(which == 0 ? g.tier : g.second);
    }

    /**
     * Times the shape's damage that a Heavy move of one blow does. A pair of arms hits as hard as its weaker arm allows, and
     * never less than the better arm alone. A double swipe has {@link #swipe} instead.
     */
    public static double damage(Kind k, Grade g) {
        double alone = tierDamage(g.tier);
        return arms(k) && g.count >= 2 ? Math.max(alone, PAIR * tierDamage(g.second)) : alone;
    }

    /** Ticks a Heavy move recharges, before the Tail skill makes it quicker. */
    public static int rest(Kind k, Grade g) { return (int) Math.round(HeavyMoves.COOLDOWN_TICKS * restShare(g.tier)); }

    // ---- mob powers ----------------------------------------------------------------------------------------------------

    /** Times a power's damage, and times the most one use does to one foe. */
    public static double mobDamage(int tier) { return 1 + MOB_DAMAGE_STEP * (clamp(tier) - 1); }

    /** Share of a power's usual wait. */
    public static double mobRest(int tier) { return 1 - MOB_REST_STEP * (clamp(tier) - 1); }

    /** Ticks a power's wait lasts after a proper use. */
    public static int mobRest(MobPower m, int tier) { return (int) Math.round(m.rests * mobRest(tier)); }

    /** Times as long that Whirl lasts. */
    public static double mobLasts(int tier) { return 1 + MOB_LASTS_STEP * (clamp(tier) - 1); }

    // ---- for the Moves page --------------------------------------------------------------------------------------------

    /**
     * A Heavy move as the body makes it, to be shown.
     *
     * @param tier        of the best part that gives it
     * @param count       how many parts give it
     * @param pairMissing whether a second arm would make it stronger
     * @param damage      times the player's attack, both swipes together
     * @param restTicks   the recharge, before the Tail skill
     * @param reach       blocks past the edge of the body. A charge doesn't use it: a tier makes it {@link #run} further instead
     * @param swipes      how often it strikes
     */
    public record Sheet(int tier, int count, boolean pairMissing, double damage, int restTicks, double reach, int swipes) {}

    public static Sheet sheet(Kind k, Grade g) {
        var shape = MoveRules.shape(k);
        int swipes = k == Kind.DOUBLE_SWIPE ? swipes(g) : 1;
        double damage = k == Kind.DOUBLE_SWIPE ? swipe(g, 0) + (swipes > 1 ? swipe(g, 1) : 0) : shape.damage() * damage(k, g);
        return new Sheet(clamp(g.tier), g.count, arms(k) && g.count < 2, damage, rest(k, g), shape.reach() + reach(g.tier), swipes);
    }

    /** The same with every part that gives it one tier better; empty at the last tier. */
    public static Optional<Sheet> next(Kind k, Grade g) {
        return g.tier >= PartTiers.MAX ? Optional.empty() : Optional.of(sheet(k, g.better()));
    }

    /** As above for this body: empty too when its best part for the move has no better tier, or it has none. */
    public static Optional<Sheet> next(Genome g, PartLookup parts, Kind k) {
        Grade now = grade(g, parts, k);
        return improves(g, parts, gives(parts, k), now) ? next(k, now) : Optional.empty();
    }

    /**
     * A mob power as the body has it, to be shown.
     *
     * @param damage    times the damage its description gives
     * @param restTicks the wait after it
     * @param lasts     times as long that it lasts. Only Whirl uses it
     */
    public record MobSheet(int tier, double damage, int restTicks, double lasts) {}

    public static MobSheet mobSheet(MobPower m, Grade g) {
        return new MobSheet(clamp(g.tier), mobDamage(g.tier), mobRest(m, g.tier), mobLasts(g.tier));
    }

    /** The same with its part one tier better; empty when there is none. */
    public static Optional<MobSheet> mobNext(Genome g, PartLookup parts, MobPower m) {
        Grade now = grade(g, parts, m);
        return improves(g, parts, gives(m), now) ? Optional.of(mobSheet(m, now.better())) : Optional.empty();
    }

    /** Whether the line of a best part among those that give it has a tier above {@code now}'s. */
    private static boolean improves(Genome g, PartLookup parts, Predicate<PartPlacement> gives, Grade now) {
        if (now.tier < 1 || now.tier >= PartTiers.MAX) return false;
        return g.parts().stream().filter(gives).map(PartPlacement::partId).filter(id -> PartTiers.tierOf(id) == now.tier)
                .anyMatch(id -> parts.get(PartTiers.id(PartTiers.baseOf(id), now.tier + 1)).isPresent());
    }
}
