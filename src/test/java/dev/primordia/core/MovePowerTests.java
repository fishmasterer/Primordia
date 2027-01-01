package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.MovePower;
import dev.primordia.core.part.MovePower.Grade;
import dev.primordia.core.part.PartLookup;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static dev.primordia.core.CoreTests.check;

/** What a part's tier and a pair of arms add to a Heavy move or mob power (docs/move-power.md), and that it stays small beside plain blows. */
final class MovePowerTests {
    private MovePowerTests() {}

    private static final PartLookup PARTS = RealParts.PARTS;

    static void run() {
        ladders();
        swipes();
        blows();
        grades();
        sheets();
        mobs();
        balance();
    }

    private static boolean is(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static Grade pair(int tier) { return new Grade(tier, tier, 2); }

    private static Grade one(int tier) { return new Grade(tier, 0, 1); }

    private static PartPlacement part(String id, boolean mirror) { return new PartPlacement("primordia:" + id, 0.7, 90, Vec3.ZERO, 1, mirror); }

    private static Genome body(PartPlacement... parts) { return RealParts.species(1, 0, 0).withParts(Arrays.asList(parts)); }

    private static void ladders() {
        double[] damage = {1, 1.1, 1.2, 1.3}, reach = {0, .15, .3, .45};
        int[] rest = {160, 144, 128, 112};
        for (int t = 1; t <= 4; t++) {
            check("tier " + t + "'s damage and run", is(MovePower.tierDamage(t), damage[t - 1]) && is(MovePower.run(t), damage[t - 1]));
            check("tier " + t + "'s reach", is(MovePower.reach(t), reach[t - 1]));
            for (Kind k : HeavyMoves.ORDER) check("tier " + t + "'s recharge of " + k, MovePower.rest(k, one(t)) == rest[t - 1] && MovePower.rest(k, pair(t)) == rest[t - 1]);
        }
        check("tiers stay within I to IV", is(MovePower.tierDamage(0), 1) && is(MovePower.tierDamage(9), 1.3) && is(MovePower.restShare(9), .7));
        check("no part works like one of tier I", MovePower.swipes(Grade.NONE) == 1 && is(MovePower.swipe(Grade.NONE, 0), .55)
                && is(MovePower.damage(Kind.CLEAVE, Grade.NONE), 1) && MovePower.rest(Kind.CLEAVE, Grade.NONE) == 160);
    }

    private static double swiped(Grade g) { return MovePower.sheet(Kind.DOUBLE_SWIPE, g).damage(); }

    private static void swipes() {
        check("one claw swipes once", MovePower.swipes(one(1)) == 1 && is(swiped(one(1)), .55));
        check("a pair swipes twice", MovePower.swipes(pair(1)) == 2 && is(swiped(pair(1)), 1.1));
        check("a pair of tier III", is(swiped(pair(3)), 1.32));
        Grade odd = new Grade(3, 1, 2);
        check("each swipe goes by its own arm", is(MovePower.swipe(odd, 0), .66) && is(MovePower.swipe(odd, 1), .55) && is(swiped(odd), 1.21));
    }

    private static void blows() {
        for (Kind k : new Kind[]{Kind.CLEAVE, Kind.HAMMER, Kind.STUN_JAB}) {
            check(k + " with one arm", is(MovePower.damage(k, one(1)), 1));
            check(k + " with a pair", is(MovePower.damage(k, pair(1)), 1.25) && is(MovePower.damage(k, pair(2)), 1.375) && is(MovePower.damage(k, pair(4)), 1.625));
            check(k + " with an odd pair is no less than the better arm alone", is(MovePower.damage(k, new Grade(4, 1, 2)), 1.3));
        }
        for (Kind k : HeavyMoves.ORDER) if (!MovePower.arms(k)) for (int t = 1; t <= 4; t++)
            check(k + " doesn't count its parts", is(MovePower.damage(k, one(t)), MovePower.tierDamage(t)) && is(MovePower.damage(k, pair(t)), MovePower.tierDamage(t)));
    }

    private static void grades() {
        check("a mirrored part is two", MovePower.grade(body(part("arm_claw", true)), PARTS, Kind.DOUBLE_SWIPE).equals(Grade.ONE));
        check("one that isn't is one", MovePower.grade(body(part("arm_claw", false)), PARTS, Kind.DOUBLE_SWIPE).equals(one(1)));
        Genome odd = body(part("arm_claw", false), part("arm_claw_3", false), part("mouth_tusks_2", false));
        check("the best tier first, then the second", MovePower.grade(odd, PARTS, Kind.DOUBLE_SWIPE).equals(new Grade(3, 1, 2)));
        check("whichever comes first", MovePower.grade(body(part("arm_claw_3", false), part("arm_claw", true)), PARTS, Kind.DOUBLE_SWIPE).equals(new Grade(3, 1, 3))
                && MovePower.grade(body(part("arm_claw", true), part("arm_claw_3", true)), PARTS, Kind.DOUBLE_SWIPE).equals(new Grade(3, 3, 4)));
        check("each move by its own parts", MovePower.grade(odd, PARTS, Kind.GORE_SWEEP).equals(one(2)) && MovePower.grade(odd, PARTS, Kind.CLEAVE).equals(Grade.NONE));
        for (Kind k : HeavyMoves.ORDER) check("arms, and only arms, give " + k + " when a pair counts", RealParts.ALL.values().stream().filter(d -> d.moves().contains(k.id()))
                .allMatch(d -> MovePower.arms(k) == (d.slot() == dev.primordia.core.part.PartSlot.ARM)));
    }

    private static void sheets() {
        var s = MovePower.sheet(Kind.CLEAVE, one(1));
        check("the sheet of one edge arm", s.tier() == 1 && s.count() == 1 && s.pairMissing() && is(s.damage(), 1.75) && s.restTicks() == 160 && is(s.reach(), 2.4) && s.swipes() == 1);
        s = MovePower.next(Kind.DOUBLE_SWIPE, new Grade(3, 1, 2)).orElseThrow();
        check("the next has both a tier better", s.tier() == 4 && !s.pairMissing() && is(s.damage(), .55 * 1.3 + .55 * 1.1) && s.restTicks() == 112 && s.swipes() == 2);
        check("no pair is missing where none counts", !MovePower.sheet(Kind.GORE_SWEEP, one(1)).pairMissing());
        check("nothing after tier IV", MovePower.next(Kind.CLEAVE, pair(4)).isEmpty() && MovePower.next(body(part("arm_claw_4", true)), PARTS, Kind.DOUBLE_SWIPE).isEmpty());
        check("tier III goes on to IV", MovePower.next(body(part("arm_claw_3", true)), PARTS, Kind.DOUBLE_SWIPE).orElseThrow().tier() == 4);
        Map<String, dev.primordia.core.part.PartDefinition> short_ = new HashMap<>(RealParts.ALL);
        short_.remove("primordia:arm_claw_3");
        short_.remove("primordia:arm_claw_4");
        check("nothing after the last of a shorter line", MovePower.next(body(part("arm_claw_2", true)), PartLookup.of(short_), Kind.DOUBLE_SWIPE).isEmpty()
                && MovePower.next(body(part("arm_claw", true)), PartLookup.of(short_), Kind.DOUBLE_SWIPE).isPresent());
        check("nor without a part for it", MovePower.next(body(), PARTS, Kind.DOUBLE_SWIPE).isEmpty());
    }

    private static void mobs() {
        Genome g = body(part("creeper_pods_3", false), part("ender_arms", true));
        check("a better part keeps its power", MobPower.of(g.parts().stream().map(PartPlacement::partId).toList()).equals(java.util.List.of(MobPower.FUSE, MobPower.SWAP)));
        var s = MovePower.mobSheet(MobPower.FUSE, MovePower.grade(g, PARTS, MobPower.FUSE));
        check("and does more by its tier", s.tier() == 3 && is(s.damage(), 1.2) && s.restTicks() == 640 && is(s.lasts(), 1.2));
        check("with more to come", MovePower.mobNext(g, PARTS, MobPower.FUSE).orElseThrow().restTicks() == 560);
        check("none for a part without tiers", MovePower.mobNext(g, PARTS, MobPower.SWAP).isEmpty() && MovePower.mobSheet(MobPower.SWAP, MovePower.grade(g, PARTS, MobPower.SWAP)).restTicks() == 900);
        check("the most to one foe grows with it", is(MobPower.under(8, 5, MovePower.mobDamage(1)), 0) && Math.abs(MobPower.under(8, 5, MovePower.mobDamage(3)) - 1.6) < 1e-5);
    }

    /**
     * Fights with the apexes were set when a tier added nothing, so what it adds has to stay small beside a grown creature's plain
     * blows. No method of {@link MovePower} takes a skill, so these numbers are the same whatever somebody has learnt.
     */
    private static void balance() {
        var side = FightModel.grown();
        double plain = side.hit() / side.interval(), attack = 1 + CombatRules.playerBodyAttack(10);
        for (int tier : new int[]{3, 4}) {
            double most = 0;
            Kind which = null;
            for (Kind k : HeavyMoves.ORDER) {
                double old = attack * (k == Kind.DOUBLE_SWIPE ? 1 : MoveRules.shape(k).damage()) / (HeavyMoves.COOLDOWN_TICKS / 20.0);
                double share = (second(attack, k, pair(tier)) - old) / plain;
                if (share > most) { most = share; which = k; }
            }
            System.out.printf("Heavy moves: a pair of tier %d adds %.1f%% of plain blows at most (%s)%n", tier, most * 100, which);
            double limit = tier == 3 ? .10 : .15;
            check(String.format("a pair of tier %d adds at most %.0f%% of plain blows; %s adds %.1f%%", tier, limit * 100, which, most * 100), most <= limit);
        }
        double share = second(attack, Kind.DOUBLE_SWIPE, one(1)) / second(attack, Kind.DOUBLE_SWIPE, pair(3));
        check("one cheap claw does at most 40% of a good pair: " + share, share <= .4);
    }

    /** Damage a second of this move, used whenever it is ready. */
    private static double second(double attack, Kind k, Grade g) {
        var s = MovePower.sheet(k, g);
        return attack * s.damage() / (s.restTicks() / 20.0);
    }
}
