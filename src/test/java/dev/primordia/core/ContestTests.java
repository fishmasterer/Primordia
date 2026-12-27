package dev.primordia.core;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Contests;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.core.weapon.WeaponStats;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for championships (docs/championships.md). Run with {@code ./gradlew contestTests}. */
public final class ContestTests {
    private static int passed, failed;
    private static final List<ContestRules.Guest> GUESTS = List.of(new ContestRules.Guest("Redcrag", new UUID(1, 1), "Kerrak"), new ContestRules.Guest("Mossback", new UUID(1, 2), "Ooli"),
            new ContestRules.Guest("Saltfin", new UUID(1, 3), "Shai"));

    public static void main(String[] args) {
        draws();
        prizes();
        days();
        bouts();
        balance();
        System.out.println("Contest tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Contest contest(long seed) { return ContestRules.tribe(GUESTS, Set.of(), WeaponBook.EMPTY.known(), seed); }

    private static void draws() {
        int[] wins = new int[ContestRules.GRADES + 1];
        for (long seed = 0; seed < 500; seed++) {
            Contest c = contest(seed);
            check(c.whole() && c.rivals().size() == 7 && c.rounds() == 3, "eight fighters, three rounds");
            check(c.equals(contest(seed)), "the same seed gives the same contest");
            Set<String> names = new HashSet<>();
            c.rivals().forEach(f -> names.add(f.name()));
            check(names.size() == 7, "no two of one name: " + names);
            check(c.rivals().stream().map(Fighter::from).distinct().count() == 3, "every tribe sends some");
            check(c.opponent(0).equals(c.at(1)) && c.opponent(0).grade() == 1, "a beginner first");
            check(c.opponent(1).grade() == 2 && c.opponent(2).grade() <= 4, "then someone better");
            for (int round = 0; round < 3; round++) {
                List<Integer> left = c.left(round);
                check(left.size() == 8 >> round && left.getFirst() == Contest.YOU, "half go home each round");
                for (int i = 0; round > 0 && i < left.size(); i++) check(left.get(i) / (1 << round) == i, "each half of the draw sends its own");
                check(left.get(1) == c.rivals().indexOf(c.opponent(round)) + 1, "neighbours meet");
                Fighter winner = c.winnerWithout(round);
                check(c.rivals().contains(winner), "somebody wins it without you");
            }
            check(c.winnerWithout(2).equals(c.opponent(2)), "whoever beats you in the last bout is the champion");
            wins[c.opponent(2).grade()]++;
        }
        check(wins[4] > wins[3] / 2 && wins[4] > wins[1] * 3 && wins[1] > 0, "the best mostly come through, though not always: " + java.util.Arrays.toString(wins));
        check(ContestRules.draw(List.of(), 1).isEmpty() && !new Contest(Design.FIRST, Quality.PLAIN, List.of(), 1).whole(), "with nobody there is no contest");
        check(ContestRules.draw(GUESTS.subList(0, 1), 5).size() == 7, "one tribe can send all seven");
        check(new Fighter("a", "b", new UUID(0, 0), 99).grade() == ContestRules.GRADES, "a grade there is");
    }

    private static void prizes() {
        int lesser = 0;
        Set<Piece> known = EnumSet.copyOf(WeaponBook.EMPTY.known());
        for (long seed = 0; seed < 400; seed++) {
            Contest c = contest(seed);
            int tier = c.prize().topTier();
            check(tier == 1 || tier == 2, "a tribe's prize is of tier I or II");
            if (tier == 1) lesser++;
            check(c.quality().compareTo(tier == 1 ? Quality.FINE : Quality.PLAIN) >= 0, "and never a bad one");
            check(tier == 1 || !known.containsAll(c.prize().pieces()), "one of tier II teaches something");
        }
        check(lesser > 60 && lesser < 140, "one in four is of tier I: " + lesser);
    }

    private static void days() {
        UUID me = new UUID(5, 5);
        Contests none = Contests.EMPTY;
        check(!none.due(me, 10, 10) && none.due(me, 10, 11), "the first comes a day after the founding");
        Contests open = none.announced(me, contest(3));
        check(open.open(me).orElseThrow().equals(contest(3)) && !open.due(me, 10, 500), "it waits for its chief, and no other comes meanwhile");
        Contests ended = open.ended(me, 20);
        check(ended.open(me).isEmpty() && !ended.due(me, 10, 22) && ended.due(me, 10, 23), "the next is three days on");
        check(ended.open(new UUID(5, 6)).isEmpty() && ended.due(new UUID(5, 6), 0, 1), "each chief has their own");
    }

    private static void bouts() {
        check(ContestRules.yields(100, 70, 100) && !ContestRules.yields(100, 69, 100) && ContestRules.yields(31, 500, 100), "a blow that leaves 30% ends it");
        check(ContestRules.onPoints(.6, .5) && !ContestRules.onPoints(.5, .5) && !ContestRules.onPoints(1, .98), "on points one must be ahead and have fought");
        for (int g = 2; g <= ContestRules.GRADES; g++) {
            var a = ContestRules.strength(g - 1);
            var b = ContestRules.strength(g);
            check(b.health() > a.health() && b.attack() > a.attack() && b.armour() > a.armour(), "each grade beats the last");
        }
    }

    // ---- how hard it is -----------------------------------------------------------------------------------------

    /** Someone who fights: health, attack over a bare hand, armour points, what they wear on their arms, and the shares of blows that land and that they don't avoid. */
    private record Someone(double health, double raw, double armour, WeaponStats weapon, double lands, double hit) {
        boolean beats(int grade, Random r) {
            var foe = ContestRules.strength(grade);
            double rate = weapon == null ? 2 : weapon.rate();
            double blow = weapon == null ? StageGoals.afterArmour(1 + CombatRules.playerBodyAttack(raw), foe.armour(), 0) : weapon.through(weapon.blow(raw), foe.armour());
            double back = StageGoals.afterArmour(foe.attack(), armour, 0);
            double mine = health, theirs = foe.health();
            for (double t = 0, next = r.nextDouble() / rate, bite = 1; t < 90; t += .05) {
                if (t >= next) {
                    next += 1 / rate;
                    if (r.nextDouble() < lands) {
                        if (ContestRules.yields(theirs, blow, foe.health())) return true;
                        theirs -= blow;
                    }
                }
                if (t >= bite) {
                    bite += 1;
                    if (r.nextDouble() < hit) {
                        if (ContestRules.yields(mine, back, health)) return false;
                        mine -= back;
                    }
                }
            }
            return ContestRules.onPoints(mine / health, theirs / foe.health());
        }

        /** Share of championships won, of many. */
        double wins() {
            Random r = new Random(9);
            int won = 0, all = 4000;
            for (int i = 0; i < all; i++) {
                Contest c = contest(i % 500);
                boolean in = true;
                for (int round = 0; in && round < c.rounds(); round++) in = beats(c.opponent(round).grade(), r);
                if (in) won++;
            }
            return (double) won / all;
        }
    }

    /** The shares are guesses at how people fight, so these are wide bounds: they catch a change that makes it hopeless or a gift. */
    private static void balance() {
        WeaponStats bone = WeaponStats.of(Design.FIRST, Quality.PLAIN), iron = WeaponStats.of(new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.STOUT_BONE, Piece.THORN_SPUR), Quality.PLAIN);
        double bare = new Someone(24, 4, 3, null, .55, .55).wins(), some = new Someone(24, 4, 3, bone, .6, .5).wins(), good = new Someone(24, 5, 12, iron, .65, .45).wins(),
                worst = new Someone(20, 2, 0, null, .5, .65).wins(), best = new Someone(30, 7, 15, iron, .75, .35).wins();
        System.out.printf("Championships won: weak body %.2f, bare hands %.2f, bone weapon %.2f, iron weapon and armour %.2f, strong and skilled %.2f%n", worst, bare, some, good, best);
        check(worst < .15, "a weak body mostly fails: " + worst);
        check(bare > .1 && bare < .6, "bare hands can do it: " + bare);
        check(good > .55 && good > bare + .15, "iron makes it likely: " + good);
        check(best > .85, "and a good fighter wins nearly always: " + best);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
