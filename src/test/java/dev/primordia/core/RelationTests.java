package dev.primordia.core;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.RelationLedger.StanceResult;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.social.Reputation;

import java.util.Map;
import java.util.UUID;

/** Dependency-free checks for the relations ledger and team loyalty. Run with {@code ./gradlew relationTests}. */
public final class RelationTests {
    private static int passed, failed;

    public static void main(String[] args) {
        sidesRoundTrip();
        pairsAreUnordered();
        meterClampsAndBands();
        stancesFollowTheRules();
        allianceBreaksWhenHostile();
        giftsFallOffInADay();
        adoptNeverOverwrites();
        loyaltyBars();
        forgetDropsASide();
        severalBecomeOne();
        System.out.println("Relation tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static final Side P = Side.player(UUID.randomUUID()), T = Side.team(UUID.randomUUID()),
            S = Side.species("wolfish"), TR = Side.tribe(UUID.randomUUID());
    static final long DAY = RelationRules.STANCE_COOLDOWN_TICKS;

    static void sidesRoundTrip() {
        check("key round-trips", Side.parse(S.key()).equals(java.util.Optional.of(S)));
        check("ids may contain colons", Side.parse("town:a:b").map(Side::id).orElse("").equals("a:b"));
        String[] kinds = {"town", "town2", "tow", "to-n", "empire", "a", "é"}, ids = {"a", "b", "a:b", "ab", "0"};
        boolean ordered = true;
        for (String k : kinds) for (String i : ids) for (String l : kinds) for (String j : ids) {
            Side x = new Side(k, i), y = new Side(l, j);
            ordered &= Integer.signum(x.compareTo(y)) == Integer.signum(x.key().compareTo(y.key()));
        }
        check("sides are in the order of their keys", ordered);
        check("junk doesn't parse", Side.parse("nokind").isEmpty() && Side.parse(":x").isEmpty() && Side.parse("x:").isEmpty());
        boolean threw = false;
        try { new Side("a:b", "c"); } catch (IllegalArgumentException e) { threw = true; }
        check("kind can't hold a colon", threw);
    }

    static void pairsAreUnordered() {
        RelationLedger l = new RelationLedger();
        l.change(P, S, 12, 1);
        check("a→b is b→a", l.meter(S, P) == 12 && l.meter(P, S) == 12);
        check("only one pair stored", l.all().size() == 1);
        check("a side has no relation with itself", l.get(P, P) == Relation.NEUTRAL && !l.known(P, P));
        check("relationsOf finds the other side", l.relationsOf(S).keySet().equals(java.util.Set.of(P)));
        check("metersOf filters by kind", l.metersOf(P, Side.SPECIES).equals(Map.of("wolfish", 12)) && l.metersOf(P, Side.TEAM).isEmpty());
        check("unknown pairs are neutral and unknown", l.get(P, TR) == Relation.NEUTRAL && !l.known(P, TR));
        check("meet marks known without change", l.meet(P, TR) && l.known(P, TR) && l.meter(P, TR) == 0 && !l.meet(P, TR));
    }

    static void meterClampsAndBands() {
        RelationLedger l = new RelationLedger();
        var c = l.change(P, S, 500, 1);
        check("clamped to max", c.after().meter() == RelationRules.MAX);
        check("band changed is reported", c.bandChanged() && c.before().band() == Reputation.Band.NEUTRAL && c.after().band() == Reputation.Band.ALLIED);
        check("clamped to min", l.change(P, S, -1000, 2).after().meter() == RelationRules.MIN);
        check("creature-stage numbers are unchanged", RelationRules.MIN == Reputation.MIN && RelationRules.MAX == Reputation.MAX);
    }

    static void stancesFollowTheRules() {
        RelationLedger l = new RelationLedger();
        check("an alliance needs Allied standing", l.setStance(T, TR, Stance.ALLIED, 10) == StanceResult.NOT_FRIENDLY_ENOUGH);
        l.change(T, TR, RelationRules.ALLY_MIN, 10);
        check("then it forms", l.setStance(T, TR, Stance.ALLIED, 10) == StanceResult.CHANGED && l.stance(T, TR) == Stance.ALLIED);
        check("forming costs nothing, adds a little", l.meter(T, TR) == RelationRules.ALLY_MIN + RelationRules.FORM_ALLIANCE);
        check("same stance is a no-op", l.setStance(TR, T, Stance.ALLIED, 10) == StanceResult.ALREADY);
        check("can't flip within a day", l.setStance(T, TR, Stance.WAR, 10 + DAY - 1) == StanceResult.TOO_SOON);
        check("war from an alliance", l.setStance(T, TR, Stance.WAR, 10 + DAY) == StanceResult.CHANGED);
        check("betrayal costs both penalties", l.meter(T, TR) == RelationRules.ALLY_MIN + RelationRules.FORM_ALLIANCE
                + RelationRules.DECLARE_WAR + RelationRules.BREAK_ALLIANCE);
        check("no alliance straight out of war", l.setStance(T, TR, Stance.ALLIED, 10 + 3 * DAY) == StanceResult.STILL_HOSTILE);
        l.change(T, TR, -100, 10 + 3 * DAY);
        check("no peace while hostile", l.setStance(T, TR, Stance.NEUTRAL, 10 + 3 * DAY) == StanceResult.STILL_HOSTILE);
        l.change(T, TR, RelationRules.PEACE_MIN - l.meter(T, TR), 10 + 3 * DAY);
        check("peace once the meter recovers", l.setStance(T, TR, Stance.NEUTRAL, 10 + 3 * DAY) == StanceResult.CHANGED
                && l.meter(T, TR) == RelationRules.PEACE_MIN + RelationRules.MAKE_PEACE);
        RelationLedger fresh = new RelationLedger();
        check("war on a stranger, at time 0 too", fresh.setStance(P, TR, Stance.WAR, 0) == StanceResult.CHANGED
                && fresh.meter(P, TR) == RelationRules.DECLARE_WAR && fresh.get(P, TR).stanceSince() > 0);
        check("and the cooldown still holds", fresh.setStance(P, TR, Stance.NEUTRAL, 5) == StanceResult.TOO_SOON);
        check("self stance refused", fresh.setStance(P, P, Stance.WAR, 0) == StanceResult.SAME_SIDE);
    }

    static void allianceBreaksWhenHostile() {
        RelationLedger l = new RelationLedger();
        l.change(T, S, 90, 1);
        l.setStance(T, S, Stance.ALLIED, 1);
        l.change(T, S, -100, 5);
        check("still allied while above the line", l.stance(T, S) == Stance.ALLIED);
        var c = l.change(T, S, -50, 6);
        check("alliance breaks at Hostile", c.stanceChanged() && l.stance(T, S) == Stance.NEUTRAL && l.get(T, S).stanceSince() == 6);
    }

    static void giftsFallOffInADay() {
        RelationLedger l = new RelationLedger();
        var a = l.gift(P, S, 8, 3, 100);
        var b = l.gift(P, S, 8, 3, 101);
        var c = l.gift(P, S, 8, 3, 102);
        check("first gift counts in full", a.delta() == 8);
        check("then halves", b.delta() == 4 && c.delta() == 2);
        check("gift count saved", l.get(P, S).giftsToday() == 3 && l.get(P, S).giftDay() == 3);
        check("a new day resets", l.gift(P, S, 8, 4, 200).delta() == 8 && l.get(P, S).giftsToday() == 1);
        check("worth is capped", RelationRules.giftDelta(1000, 0) == RelationRules.GIFT_MAX);
        check("token gifts still count once", RelationRules.giftDelta(0, 0) == 1 && RelationRules.giftDelta(1, 1) == 0);
        check("many repeats don't go negative", RelationRules.giftDelta(10, 500) == 0);
    }

    static void adoptNeverOverwrites() {
        RelationLedger l = new RelationLedger();
        check("adopts into an empty pair", l.adopt(P, S, -40) && l.meter(P, S) == -40 && l.known(P, S));
        l.change(P, S, 15, 1);
        check("second adopt changes nothing", !l.adopt(P, S, 99) && l.meter(P, S) == -25);
        check("adopted values are clamped", l.adopt(P, TR, 400) && l.meter(P, TR) == RelationRules.MAX);
    }

    static void loyaltyBars() {
        RelationLedger l = new RelationLedger();
        check("unknown member reads as start", l.loyalty(T, "a") == RelationRules.LOYALTY_START && l.loyaltyIfKnown(T, "a").isEmpty());
        check("join adds a bar once", l.join(T, "a") && !l.join(T, "a"));
        check("changes clamp", l.changeLoyalty(T, "a", 500) == RelationRules.LOYALTY_MAX && l.changeLoyalty(T, "a", -500) == RelationRules.LOYALTY_MIN);
        check("bands", RelationRules.loyaltyBand(0) == RelationRules.Loyalty.DEFECTING && RelationRules.loyaltyBand(50) == RelationRules.Loyalty.CONTENT
                && RelationRules.loyaltyBand(90) == RelationRules.Loyalty.DEVOTED && RelationRules.loyaltyBand(20) == RelationRules.Loyalty.RESTLESS);
        l.join(T, "b");
        check("kept in join order", l.loyaltyOf(T).keySet().stream().toList().equals(java.util.List.of("a", "b")));
        check("leaving removes the bar", l.leave(T, "a") && !l.leave(T, "a") && l.loyaltyOf(T).keySet().equals(java.util.Set.of("b")));
        l.leave(T, "b");
        check("an empty team has no bars", l.teamsWithLoyalty().isEmpty());
    }

    static void forgetDropsASide() {
        RelationLedger l = new RelationLedger();
        l.change(T, S, 5, 1);
        l.change(T, TR, 5, 1);
        l.change(P, S, 5, 1);
        l.join(T, "a");
        check("forget reports a change", l.forget(T));
        check("only that side's pairs go", l.all().size() == 1 && l.known(P, S) && l.loyaltyOf(T).isEmpty());
        check("forgetting again is a no-op", !l.forget(T));
    }

    /** Old worlds: the cities of a nation had a meter each. */
    static void severalBecomeOne() {
        RelationLedger l = new RelationLedger();
        Side a = Side.city(new java.util.UUID(1, 1)), b = Side.city(new java.util.UUID(1, 2)), n = Side.nation(new java.util.UUID(2, 1));
        l.change(T, a, -60, 1);
        l.change(T, b, 25, 1);
        l.change(P, b, 40, 1);
        check("gather reports a change", l.gather(n, java.util.List.of(a, b), false));
        check("the average, rounded", l.meter(T, n) == -17);
        check("those who never met it are left out", l.meter(P, n) == 40);
        l.change(T, n, 7, 1);
        check("what it has stays", !l.gather(n, java.util.List.of(a, b), false) && l.meter(T, n) == -10);
        check("unless it is to be replaced", l.gather(n, java.util.List.of(b), true) && l.meter(T, n) == 25 && l.meter(T, b) == 25);
        check("nothing from itself or from nobody", !l.gather(n, java.util.List.of(n), true) && !l.gather(n, java.util.List.of(), true));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++; else { failed++; System.out.println("FAIL: " + name); }
    }
}
