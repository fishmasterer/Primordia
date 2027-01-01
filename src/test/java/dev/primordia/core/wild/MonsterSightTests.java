package dev.primordia.core.wild;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.MonsterSight.Eyes;
import dev.primordia.core.wild.MonsterSight.Meeting;

import java.util.Set;

/** What monsters make of a body: how far they notice it, when they hold back and for how long, and who never does (docs/monsters.md). */
public final class MonsterSightTests {
    private MonsterSightTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        noticed();
        prey();
        meetings();
        exempt();
        fear();
        words();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static boolean is(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static double any(double height, String... abilities) { return MonsterSight.noticed(height, Set.of(abilities), false, Eyes.ANY); }

    private static void noticed() {
        check(is(any(1.8), 1), "a human's height is noticed from as far as ever");
        check(is(any(1.35), 0.75), "a smaller body from nearer, by its height");
        check(is(any(2.25), 1.25), "a bigger one from further");
        check(is(any(0.5), 0.6) && is(any(0.01), 0.6), "never from nearer than 0.6");
        check(is(any(9), 1.6), "never from further than 1.6");
        check(is(any(1.8, Abilities.STEALTH), 0.8), "quiet feet take a fifth off");
        check(is(any(1.35, Abilities.GLOW), 1.5), "a glow doubles it, as it does for everything else");
        check(is(any(1.8, Abilities.GLOW), 1.6), "but no further than the most");
        check(is(any(1.35, Abilities.GLOW, Abilities.STEALTH), 1.2), "the two count together");
        check(is(any(0.5, Abilities.STEALTH), 0.6), "small and quiet is still the least");
        for (double h = 0.4; h < 3; h += 0.1)
            for (Eyes eyes : Eyes.values())
                for (Set<String> a : java.util.List.of(Set.<String>of(), Set.of(Abilities.STEALTH, Abilities.GILLS), Set.of(Abilities.GLOW, Abilities.SWIM))) {
                    double v = MonsterSight.noticed(h, a, true, eyes);
                    check(v >= 0.6 - 1e-9 && v <= 1.6 + 1e-9, "between 0.6 and 1.6 for " + h + " " + a + " " + eyes + ": " + v);
                }
        check(is(MonsterSight.noticed(0.9, Set.of(), false, Eyes.SPIDER), 0.75), "a spider sees a small body from a quarter further than others do");
        check(is(MonsterSight.noticed(1.0, Set.of(), false, Eyes.SPIDER), 0.6), "a body of one block is not small");
        check(is(MonsterSight.LEAP_TO, 5), "and leaps at it from five blocks");
        check(is(MonsterSight.noticed(1.8, Set.of(Abilities.GILLS), true, Eyes.DROWNED), 0.6), "a drowned notices gills in the water from 0.6 of the distance");
        check(is(MonsterSight.noticed(1.8, Set.of(Abilities.SWIM), true, Eyes.DROWNED), 0.6), "and fins");
        check(is(MonsterSight.noticed(1.8, Set.of(Abilities.SWIM), false, Eyes.DROWNED), 1), "not on land");
        check(is(MonsterSight.noticed(1.8, Set.of(), true, Eyes.DROWNED), 1), "nor a body with neither");
        check(is(MonsterSight.noticed(1.8, Set.of(Abilities.SWIM), true, Eyes.ANY), 1), "nor does any other monster");
    }

    private static void prey() {
        check(!MonsterSight.tooBigAlone(20, 30) && MonsterSight.tooBigAlone(20, 30.5), "a zombie alone takes on up to one and a half times its health");
        for (double monster : new double[]{8, 12, 16, 20, 40}) for (double player = 8; player <= 60; player++)
            check(MonsterSight.tooBigAlone(monster, player) == !FoodChain.takesOn(monster, 1, player), "the food chain's own test: " + monster + " against " + player);
        check(MonsterSight.PACK == FoodChain.MAX_PACK && MonsterSight.PACK == 3, "the food chain's pack of three");
        check(MonsterSight.holdsBack(20, 1, 50) && MonsterSight.holdsBack(20, 2, 50), "one or two hold back");
        check(!MonsterSight.holdsBack(20, 3, 50), "three go in");
        check(!MonsterSight.holdsBack(20, 1, 20), "one alone goes for a human's health");
    }

    private static boolean holds(Meeting m, long now, int pack, double distance, boolean hard) { return m.holds(now, 20, pack, 50, distance, hard); }

    private static void meetings() {
        check(MonsterSight.holdTicks(false) == 400 && MonsterSight.holdTicks(true) == 100, "20 seconds, and 5 on hard");
        Meeting m = new Meeting(1000);
        check(holds(m, 1000, 1, 7, false) && holds(m, 1399, 1, 7, false), "it holds back for 20 seconds");
        check(!holds(m, 1400, 1, 7, false) && !holds(m, 1401, 1, 7, false) && m.in(), "and no longer");
        Meeting hard = new Meeting(0);
        check(holds(hard, 0, 1, 7, true) && holds(hard, 99, 1, 7, true) && !holds(hard, 100, 1, 7, true), "5 seconds on hard");
        Meeting away = new Meeting(0);
        holds(away, 0, 1, 7, false);
        check(!holds(away, 400, 1, 7, false), "time out of sight counts too, so it can't be drawn out");
        Meeting pack = new Meeting(0);
        check(holds(pack, 0, 2, 7, false) && !holds(pack, 2, 3, 7, false), "it goes in when the third comes");
        check(!holds(pack, 4, 1, 7, false), "and stays in, whoever falls");
        Meeting close = new Meeting(0);
        check(holds(close, 0, 1, 3, false) && !holds(close, 2, 1, 2.9, false) && !holds(close, 4, 1, 8, false), "crowded, it fights");
        Meeting hurt = new Meeting(0);
        check(holds(hurt, 0, 1, 7, false), "it holds back");
        hurt.hurt();
        check(!holds(hurt, 2, 1, 7, false), "hurt, it fights");
        Meeting small = new Meeting(0);
        check(!small.holds(0, 20, 1, 30, 7, false) && !small.in(), "a body it takes on alone is no question");
        Meeting over = new Meeting(0);
        over.seen(50);
        check(!over.over(650) && over.over(651), "30 seconds without the player end an encounter");
    }

    private static void exempt() {
        for (String id : new String[]{"ender_dragon", "wither", "warden", "elder_guardian", "piglin", "piglin_brute", "zombified_piglin", "hoglin", "zoglin"})
            check(!MonsterSight.reads("minecraft:" + id, false, false), id + " is as it was");
        check(!MonsterSight.reads("other:lich", true, false), "whatever is tagged a boss");
        check(!MonsterSight.reads("minecraft:vindicator", false, true) && MonsterSight.reads("minecraft:vindicator", false, false), "raiders while they raid");
        check(!MonsterSight.reads("primordia:creature", false, false), "Primordia's own");
        for (String id : new String[]{"minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider", "minecraft:drowned", "other:ghoul"})
            check(MonsterSight.reads(id, false, false), id + " reads bodies");
        check(MonsterSight.vanilla("minecraft:zombie") && !MonsterSight.vanilla("other:ghoul"), "another mod's monster has no more than the two rules for all");
    }

    private static void fear() {
        Set<String> scary = Set.of(Abilities.INTIMIDATE);
        check(MonsterSight.backsAway(false, true, scary), "a living monster backs away from Intimidate");
        check(!MonsterSight.backsAway(true, true, scary), "the undead don't");
        check(!MonsterSight.backsAway(false, true, Set.of()), "nor from a body without it");
        check(!MonsterSight.backsAway(false, false, scary), "nor does another mod's");
        check(MonsterSight.flinches(false, true, 16, 16) && !MonsterSight.flinches(false, true, 16, 15), "a Flare works with at least its health");
        check(!MonsterSight.flinches(true, true, 20, 60), "never on the undead");
        check(!MonsterSight.flinches(false, false, 16, 60), "nor on another mod's");
        check(MonsterSight.FLARE_TICKS == 100 && MonsterSight.FLARE_REST == 600 && MonsterSight.FLARE_RANGE == 8, "5 seconds, every 30, within 8 blocks");
    }

    private static void words() {
        check(MonsterSight.seen(1.8, Set.of()).equals("human") && MonsterSight.seen(1, Set.of()).equals("near") && MonsterSight.seen(2.5, Set.of()).equals("far"), "how far off it is seen, in words");
        check(MonsterSight.seen(1.8, Set.of(Abilities.GLOW)).equals("far"), "a glow shows from far");
        check(MonsterSight.prey(30).equals("hunted") && MonsterSight.prey(31).equals("left"), "and whether a lone zombie comes");
    }
}
