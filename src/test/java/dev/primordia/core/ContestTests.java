package dev.primordia.core;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.anim.FightAccent;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.battle.Arms;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.BoutSim;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.Contest;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Contests;
import dev.primordia.core.contest.RingSide;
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
        championships();
        rounds();
        sides();
        bets();
        cityBalance();
        TrialTests.run();
        EntrantTests.run();
        System.out.println("Contest tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static String lang() {
        try {
            return java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check(false, "the texts can't be read: " + e);
            return "";
        }
    }

    private static Contest contest(long seed) { return ContestRules.tribe(GUESTS, Set.of(), WeaponBook.EMPTY.known(), seed); }

    /** Which side somebody is on can be told by one look: the player's is always the same, and no two in a match are alike. */
    private static void sides() {
        for (int sides : new int[]{2, 4}) for (int mine = 0; mine < sides; mine++) {
            Set<RingSide> seen = new HashSet<>();
            for (int side = 0; side < sides; side++) {
                RingSide is = RingSide.of(side, mine);
                check(is.ours() == (side == mine) && is != RingSide.NONE && is != RingSide.ALONE && seen.add(is), "side " + side + " of " + sides + " for " + mine + ": " + is);
            }
        }
        String lang = "";
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check(false, "the texts can't be read: " + e);
        }
        for (RingSide r : RingSide.values()) {
            check(RingSide.of(r.number()) == r, r + " is told by its number");
            check(r == RingSide.NONE || lang.contains("\"primordia.look.ring." + r.key() + "\""), "a label can say " + r);
        }
        check(RingSide.of(-1) == RingSide.NONE && RingSide.of(99) == RingSide.NONE, "and by no other");
    }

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
        Contests open = Contests.EMPTY.announced(me, contest(3));
        check(open.open(me).orElseThrow().equals(contest(3)) && open.open(new UUID(5, 6)).isEmpty(), "an old one waits for its chief");
        check(open.ended(me, 20).open(me).isEmpty(), "and is over once it is fought");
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
            BoutSim sim = new BoutSim(14, r.nextLong());
            dev.primordia.core.battle.Fighter you = plays(sim, 0, -4, 0), it = comes(sim, 1, grade, r, 4, 0);
            while (!sim.over() && sim.bout.now() < ContestRules.BOUT) sim.tick();
            if (sim.over()) return you.up();
            return ContestRules.onPoints(you.health / health, it.health / foe.health());
        }

        /** Into a bout, as somebody at the keys. */
        dev.primordia.core.battle.Fighter plays(BoutSim sim, int side, double x, double z) {
            dev.primordia.core.battle.Fighter f = sim.play(side, health, new BoutSim.Hands(weapon == null ? 2 : weapon.rate(), lands, hit, foe -> {
                double points = ContestRules.strength(foe.tier).armour();
                return weapon == null ? StageGoals.afterArmour(1 + CombatRules.playerBodyAttack(raw), points, 0) : weapon.through(weapon.blow(raw), points);
            }), x, z);
            sim.armour.put(f, d -> StageGoals.afterArmour(d, armour, 0));
            return f;
        }

        /** Share of championships won, of many. */
        double wins() {
            Random r = new Random(9);
            int won = 0, all = 400;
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

    // ---- in a city's colosseum --------------------------------------------------------------------------------------

    private static final UUID CITY = new UUID(8, 8);

    private static Championship open(int lords, long seed) {
        List<ContestRules.Guest> from = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < lords; i++) {
            from.add(GUESTS.get(i % GUESTS.size()));
            names.add("Lord " + i);
        }
        return ColosseumRules.open(CITY, 40, from, names, GUESTS.subList(0, 1), Set.of(), WeaponBook.EMPTY.known(), seed);
    }

    private static void championships() {
        check(ColosseumRules.chance(0) == 0 && ColosseumRules.chance(1) > 0 && ColosseumRules.chance(3) > ColosseumRules.chance(1) && ColosseumRules.chance(40) <= .6, "more lords, more often");
        for (int lords = 0; lords <= 9; lords++) {
            Championship c = open(lords, 100 + lords);
            int in = Math.min(lords, ColosseumRules.MOST_LORDS);
            check(c.whole() && c.lords() == in && c.rivals().stream().map(Fighter::name).distinct().count() == 15, "fifteen others, each with a name of their own");
            check(c.rivals().stream().filter(f -> f.grade() >= 5).count() == in, "the lords are the best of them");
            check(in >= ColosseumRules.GRAND_LORDS ? c.prize().design().tier() > 3 : c.prize().design().tier() > 2 && c.prize().design().tier() <= 3, "tier III, and IV with enough lords: " + c.prize().design().tier());
            check(c.equals(open(lords, 100 + lords)), "the same again from the same seed");
        }
        Championship c = open(2, 5), mine = c.with(List.of(new Fighter("Ash", "Home", new UUID(1, 9), 4), new Fighter("Bry", "Home", new UUID(1, 8), 3)));
        check(mine.whole() && mine.rivals().getLast().name().equals("Ash") && mine.rivals().get(13).name().equals("Bry") && mine.rivals().subList(0, 13).equals(c.rivals().subList(0, 13)), "heroes come in for the last soldiers");
        check(!ColosseumRules.over(c, 54) && ColosseumRules.over(c, 55), "open for fifteen days");
    }

    private static void rounds() {
        Set<String> shapes = new java.util.HashSet<>();
        for (int seed = 0; seed < 200; seed++) {
            Championship c = open(seed % 5, seed);
            List<Integer> in = Championship.everybody();
            for (int r = 0; r < Championship.ROUNDS; r++) {
                List<Championship.Match> all = c.round(r, in);
                List<Integer> met = all.stream().flatMap(m -> m.sides().stream()).flatMap(List::stream).sorted().toList(), on = new java.util.ArrayList<>();
                if (!met.equals(in)) check(false, "everybody left is drawn once");
                for (var m : all) {
                    shapes.add(r + ":" + m.sides().size() + "x" + m.sides().getFirst().size());
                    if (m.sides().size() > 4 || m.sides().getFirst().size() > 4 || m.sides().stream().anyMatch(s -> s.size() != m.sides().getFirst().size())) check(false, "even sides, four of four at most");
                    List<Integer> through = c.settle(r, m);
                    if (through.size() * 2 != m.size() || m.sides().stream().anyMatch(s -> through.contains(s.getFirst()) != through.containsAll(s))) check(false, "whole sides go on, half of them");
                    on.addAll(through);
                }
                check(all.equals(c.round(r, in)), "drawn the same each time it is asked");
                in = on.stream().sorted().toList();
            }
            check(in.size() == 1, "one is left");
        }
        check(shapes.contains("0:2x4") && shapes.contains("0:4x2") && shapes.contains("0:2x2") && shapes.contains("2:2x1") && shapes.contains("2:2x2") && shapes.stream().filter(s -> s.startsWith("3:")).toList().equals(List.of("3:2x1")), "sides of all sizes, and one against one at the end: " + shapes);
        int lords = 0;
        for (int seed = 0; seed < 400; seed++) if (open(3, seed).champion(0, Championship.everybody()).grade() >= 5) lords++;
        check(lords > 150 && lords < 400, "lords mostly win what nobody enters, not always: " + lords);
    }

    private static void bets() {
        check(ColosseumRules.odds(0, 0) == 4 && ColosseumRules.odds(3, 0) < ColosseumRules.odds(2, 0) && ColosseumRules.odds(0, 3) < 4 && ColosseumRules.odds(3, 99) == 1.1, "late bets and known champions pay less");
        check(ColosseumRules.pays(150, 0, 0) == 600 && ColosseumRules.pays(0, 0, 0) == 0, "four for one at the start");
        int was = 0;
        for (int n = 0; n <= ColosseumRules.PRACTICE; n++) {
            check(ColosseumRules.pay(n) >= was && ColosseumRules.next(n) <= ColosseumRules.next(Math.max(0, n - 1)), "beat more, be paid more, and wait less");
            was = ColosseumRules.pay(n);
        }
        check(was == 250 && ColosseumRules.pay(2) == 0, "250 for all thirty");
    }

    /** The ways of fighting that species bring, and a body's own. */
    private static final List<FightStyle> WAYS = List.of(FightStyle.BITE, FightStyle.JAWS, FightStyle.BLADE, FightStyle.HORN, FightStyle.CLUB);

    /** A fighter of a grade, with something or other to fight with. */
    private static dev.primordia.core.battle.Fighter comes(BoutSim sim, int side, int grade, Random r, double x, double z) {
        FightStyle with = WAYS.get(r.nextInt(WAYS.size()));
        FightStyle.Kit kit = new FightStyle.Kit(with, List.of(with), List.of(), 1, false, FightAccent.NONE);
        var is = ContestRules.strength(grade);
        dev.primordia.core.battle.Fighter f = sim.add(side, grade, new Battle.Body(is.health(), is.attack(), 0.13, 1.5, 0.9, 1.6), kit.kinds(), Arms.of(kit), x, z);
        sim.armour.put(f, d -> StageGoals.afterArmour(d, is.armour(), 0));
        return f;
    }

    private static List<Integer> fought(Championship c, Championship.Match m, Someone you, Random r) {
        BoutSim sim = new BoutSim(34, r.nextLong());
        java.util.Map<Integer, List<dev.primordia.core.battle.Fighter>> on = new java.util.HashMap<>();
        for (int s = 0; s < m.sides().size(); s++) for (int i = 0; i < m.sides().get(s).size(); i++) {
            int f = m.sides().get(s).get(i);
            double a = 2 * Math.PI * s / m.sides().size(), off = (i - (m.sides().get(s).size() - 1) / 2.0) * 2.5, x = 12 * Math.cos(a) - off * Math.sin(a), z = 12 * Math.sin(a) + off * Math.cos(a);
            on.computeIfAbsent(s, k -> new java.util.ArrayList<>()).add(f == Championship.YOU ? you.plays(sim, s, x, z) : comes(sim, s, c.at(f).grade(), r, x, z));
        }
        while (sim.bout.now() < ColosseumRules.MATCH && on.values().stream().filter(l -> l.stream().anyMatch(dev.primordia.core.battle.Fighter::up)).count() > m.through()) sim.tick();
        return java.util.stream.IntStream.range(0, m.sides().size()).boxed()
                .sorted(java.util.Comparator.comparingDouble(s -> -on.get(s).stream().filter(dev.primordia.core.battle.Fighter::up).mapToDouble(x -> x.health / x.whole).sum())).limit(m.through()).flatMap(s -> m.sides().get(s).stream()).toList();
    }

    private static double cityWins(Someone you, int lords) {
        Random r = new Random(4);
        int won = 0, all = 200;
        for (int i = 0; i < all; i++) {
            Championship c = open(lords, i);
            List<Integer> in = Championship.everybody();
            for (int round = 0; round < Championship.ROUNDS && in.contains(Championship.YOU); round++) {
                List<Integer> on = new java.util.ArrayList<>();
                for (var m : c.round(round, in)) on.addAll(m.side(Championship.YOU) >= 0 ? fought(c, m, you, r) : c.settle(round, m));
                in = on.stream().sorted().toList();
            }
            if (in.contains(Championship.YOU)) won++;
        }
        return (double) won / all;
    }

    private static void cityBalance() {
        Design hook = new Design(Piece.LONG_HOOK, Piece.RIDGE_CUFF, Piece.STOUT_BONE, Piece.THORN_SPUR);
        WeaponStats iron = WeaponStats.of(hook, Quality.PLAIN), fine = WeaponStats.of(hook, Quality.FINE);
        Someone some = new Someone(24, 4, 12, iron, .6, .5), good = new Someone(26, 6, 18, fine, .65, .4), best = new Someone(30, 8, 20, fine, .75, .3);
        double[] few = {cityWins(some, 1), cityWins(good, 1), cityWins(best, 1)}, many = {cityWins(some, 4), cityWins(good, 4), cityWins(best, 4)};
        System.out.printf("City championships won, one lord: iron %.2f, diamond %.2f, netherite %.2f; four lords: %.2f, %.2f, %.2f%n", few[0], few[1], few[2], many[0], many[1], many[2]);
        check(few[0] > .04 && few[0] < .5, "iron has a chance: " + few[0]);
        check(few[1] > few[0] + .1, "better gear helps: " + few[1]);
        check(many[1] < few[1] && many[2] < few[2], "more lords are harder");
        check(few[2] > .6, "the best mostly win: " + few[2]);
    }

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
