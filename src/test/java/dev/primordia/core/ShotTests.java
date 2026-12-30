package dev.primordia.core;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CreatureTactics;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.HeavyMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.Strain;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.SocialRules;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Ranged attacks: run with {@code ./gradlew shotTests}. */
public final class ShotTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) {
        // The weaker half: over its recharge a shot that lands whole is a quarter to a half of a bite every second.
        for (double attack : new double[] {3, 4, 6, 8, 12}) for (Shot s : Shot.values()) {
            double share = s.full(attack) / (s.cooldownTicks / 20.0) / attack;
            if (args.length > 0) System.out.printf("attack %.0f %s: %.1f a shot, %.0f%% of its bite%n", attack, s, s.full(attack), share * 100);
            check(s + " at attack " + attack + " is " + share + " of the bite", share > 0.15 && share <= 0.5);
        }
        check("nothing a creature looses takes more than half of a starter player", Shot.QUILLS.hit(4) * 3 < 10 && Shot.ACID.hit(4) < 10);
        check("full to 12 blocks, half at the end", Shot.falloff(0) == 1 && Shot.falloff(12) == 1 && Shot.falloff(18) == 0.75 && Shot.falloff(24) == 0.5 && Shot.falloff(60) == 0.5);

        // One shot to a body: the first in the list.
        Set<String> both = new LinkedHashSet<>();
        both.addAll(Shot.live(both, List.of(Shot.QUILLS.ability, "primordia:thorns")));
        both.addAll(Shot.live(both, List.of(Shot.ACID.ability, "primordia:bite")));
        check("one shot to a body, and the rest of the second part's gifts: " + both, both.equals(Set.of(Shot.QUILLS.ability, "primordia:thorns", "primordia:bite")));
        check("the Spit key is that shot", ActiveAbility.slot(3, both).map(a -> a.displayName.equals("Quill fan") && a.cooldownTicks == 160 && a.availableWith(both)).orElse(false));
        check("and Spit for a gland", ActiveAbility.slot(3, Set.of(Shot.SPIT.ability)).map(a -> a.cooldownTicks == 80).orElse(false));

        // Commitment.
        check("the big two have a heavy tell a hit can spoil", Shot.spoiledBy(MoveRules.Kind.QUILL_FAN, 1) && Shot.spoiledBy(MoveRules.Kind.ACID_LOB, 1));
        check("Spit's is too short to spoil, and a bite isn't a shot", !Shot.spoiledBy(MoveRules.Kind.SPIT, 1) && !Shot.spoiledBy(MoveRules.Kind.CRUNCH, 1));
        for (Shot s : Shot.values()) for (boolean tame : new boolean[] {true, false})
            check(s + " is told, tame " + tame, CreatureTactics.needsTell(CreatureTactics.Move.SPIT, tame) && s.tell() >= 8);
        check("one at a time", Shot.tokenFree(0) && !Shot.tokenFree(1));

        // A lob comes down where it was aimed.
        for (double flat : new double[] {0.5, 4, 9, 14}) for (double dy : new double[] {-3, 0, 2}) {
            int ticks = Shot.lobTicks(flat);
            double[] v = Shot.lob(flat, dy, ticks);
            double x = 0, y = 0, vx = v[0], vy = v[1], top = 0;
            for (int i = 0; i < ticks; i++) {
                x += vx;
                y += vy;
                top = Math.max(top, y);
                vx *= Shot.DRAG;
                vy = vy * Shot.DRAG - Shot.GRAVITY;
            }
            check("lob to " + flat + ", " + dy + " lands at " + x + ", " + y, Math.abs(x - flat) < 1e-6 && Math.abs(y - dy) < 1e-6);
            check("in time and in an arc: " + ticks + " ticks, " + top + " high", ticks < Shot.LIFE_TICKS && ticks >= 16 && top > dy + 0.5);
        }

        // The Space stage's four, and stunning (WeaponRules).
        check("a hit spoils a rail spike but not a beam", Shot.spoiledBy(MoveRules.Kind.RAIL, 1) && !Shot.spoiledBy(MoveRules.Kind.BEAM, 1));
        check("a rail spike loses nothing on the way, a beam does", Shot.RAIL.left(28) == 1 && Shot.BEAM.left(18) == 0.75);
        for (Shot s : Shot.values()) check(s + " stuns as its move does", s.stuns == s.kind.stuns() && Shot.byKind(s.kind).orElseThrow() == s);
        check("a stun leaves one point", WeaponRules.takes(50, 20, 0) == 19 && WeaponRules.fells(50, 20, 0) && WeaponRules.takes(5, 20, 0) == 5 && !WeaponRules.fells(5, 20, 0));
        check("and takes absorption first", WeaponRules.takes(50, 20, 4) == 23 && !WeaponRules.fells(20, 20, 4));
        check("even at one point it fells and takes nothing", WeaponRules.takes(5, 1, 0) == 0 && WeaponRules.fells(5, 1, 0));
        for (Shot s : Shot.values()) if (s.fromSpace()) {
            var f = dev.primordia.core.companion.ShotFeel.of(s);
            check(s + " kicks up and settles", f.kickAt(0) == 0 && f.kickAt(1) == f.kick() && f.kickAt(3) < f.kick() && f.kickAt(f.settle()) == 0 && f.settle() < s.cooldownTicks);
            check(s + "'s streak starts where it left", f.tailAt(0.5) == 0.5 && f.tailAt(100) == f.tail() && f.zoom() > 1);
        }
        // In a player's hands (FireRule): no wind-up but the rail's, a long burst, a short rest.
        for (Shot s : Shot.values()) {
            FireRule r = FireRule.of(s);
            check(s + " fires at once unless it is the rail", (r.charge() == 0) == (s != Shot.RAIL) && r.speed() < 3.9 && r.every() >= 4);
            check(s + " flies further than a creature's", r.reach() >= 1.8 * s.range && r.left(r.reach() / 2) == 1 && r.left(r.reach()) == (s == Shot.RAIL ? 1 : 0.5));
            check(s + " gets there before it fades", r.speed() == 0 || r.reach() / r.speed() < FireRule.LIFE_TICKS * 0.8);
            Strain h = Strain.COLD;
            long now = 1000;
            int n = 0;
            while (!h.overheated()) {
                h = h.wind(now).shot(s, now + r.charge(), 1);
                now += r.pace();
                n++;
            }
            now -= r.every();
            check(s + " overheats after " + n + " in a row", n == Strain.shots(s) && h.spent(now) && h.left(now) == Strain.coolTicks(s));
            check(s + " fires again once cold", h.spent(now + Strain.coolTicks(s) - 1) && !h.spent(now + Strain.coolTicks(s)));
            double seconds = n * r.pace() / 20.0, rate = Strain.rate(s, n);
            if (args.length > 0) System.out.printf("%s: %.1f s of fire at %.2f, a burst of %.1f, %.2f over a cycle%n", s, seconds, Strain.firing(s), Strain.burst(s), rate);
            check(s + " fires for " + seconds + " s before it overheats", seconds >= 4);
            check(s + " and rests no longer than 11", Strain.coolTicks(s) <= 220);
            check(s + " while it fires is about a bite a second: " + Strain.firing(s), Strain.firing(s) >= 0.6 && Strain.firing(s) <= 1.6);
            check(s + " over a cycle is well under biting: " + rate, rate <= 0.56);
            check(s + "'s burst: " + Strain.burst(s), Strain.burst(s) <= 10);
            for (int k = 1; k < n; k++) check(s + " stopped after " + k + " gives no more than overheating", Strain.rate(s, k) <= rate);
            Strain one = Strain.COLD.wind(0).shot(s, 0, 1);
            check(s + " cools after a breath, not while wound up", one.at(Strain.BREATH_TICKS) == one.heat() && one.at(Strain.BREATH_TICKS + 20) < one.heat()
                    && one.wind(0).at(100000) == one.heat() && Strain.COLD.shot(s, 0, 0.7).coolTicks() < Strain.coolTicks(s));
        }
        int usual = WeaponRules.goal(Reputation.Band.NEUTRAL, false);
        check("half as much again for a kind that hates you, and twice for an alpha whatever its kind thinks", usual == SocialRules.RAPPORT_GOAL
                && WeaponRules.goal(Reputation.Band.HOSTILE, false) == usual * 3 / 2 && WeaponRules.goal(Reputation.Band.HOSTILE, true) == usual * 2 && WeaponRules.goal(Reputation.Band.NEUTRAL, true) == usual * 2);
        var twoBlows = new MoveRules.Body(List.of(MoveRules.Kind.CLEAVE, MoveRules.Kind.STUN_SWEEP), MoveRules.Sides.PLAIN);
        check("holding back picks the blow that stuns", HeavyMoves.of(twoBlows, false, true) == MoveRules.Kind.STUN_SWEEP && HeavyMoves.of(twoBlows, false, false) == MoveRules.Kind.CLEAVE);

        // Where a shooter stands.
        check("backs off, holds, closes in", Shot.step(3) == -1 && Shot.step(7) == 0 && Shot.step(12) == 1);
        check("a friend in the line is in the way", Shot.blocks(0, 0, 0, 8, 0.4, 4, 0.8) && !Shot.blocks(0, 0, 0, 8, 2, 4, 0.8) && !Shot.blocks(0, 0, 0, 8, 0, 9, 0.8));

        System.out.println("Shot tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
