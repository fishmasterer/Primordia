package dev.primordia.core;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.arena.ColosseumLand;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.battle.Arms;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.BoutSim;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.RaceCourse;
import dev.primordia.core.contest.RaceRules;
import dev.primordia.core.contest.RaceRules.Medium;
import dev.primordia.core.contest.RaceRules.Pass;
import dev.primordia.core.contest.RaceRules.Run;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.contest.TrialRules.Answer;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.core.wild.WildPool;
import dev.primordia.core.weapon.WeaponBook;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The contest of each people ({@link TrialRules}, {@link RaceRules}, docs/championships.md). Run with {@code ./gradlew contestTests}. */
final class TrialTests {
    private TrialTests() {}

    private static void check(boolean ok, String what) { ContestTests.check(ok, what); }

    static void run() {
        which();
        stand();
        gates();
        order();
        courses();
        unwatched();
        lords();
        tuning();
        shares();
    }

    private static void which() {
        check(TrialRules.held(Contest.HUNT) == Contest.FIGHT && TrialRules.held(Contest.DIG) == Contest.FIGHT, "the hunt and the dig aren't made yet");
        for (Contest c : List.of(Contest.FIGHT, Contest.STAND, Contest.LONG_BOUT, Contest.AIR_COURSE, Contest.SEA_RACE)) check(TrialRules.held(c) == c && TrialRules.holds(c, List::of) == c, c + " is held as it is");
        check(TrialRules.holds(Contest.NONE, List::of) == Contest.FIGHT, "with nobody near it is a fight");
        check(TrialRules.holds(Contest.NONE, () -> List.of(Contest.NONE, Contest.STAND, Contest.AIR_COURSE)) == Contest.STAND, "else what the nearest have who have one");
        check(TrialRules.holds(Contest.NONE, () -> List.of(Contest.DIG)) == Contest.FIGHT, "as it is held there");
        check(TrialRules.yields(Contest.FIGHT, 100, 70, 100) && !TrialRules.yields(Contest.LONG_BOUT, 100, 70, 100) && !TrialRules.yields(Contest.LONG_BOUT, 100, 89, 100) && TrialRules.yields(Contest.LONG_BOUT, 100, 90, 100)
                && TrialRules.yields(Contest.STAND, 100, 70, 100), "only a long bout goes on below 30%, down to 10%");
        check(TrialRules.ticks(Contest.FIGHT) == 120 * 20 && TrialRules.ticks(Contest.LONG_BOUT) == 240 * 20 && TrialRules.ticks(Contest.STAND) == 90 * 20 && TrialRules.ticks(Contest.AIR_COURSE) == 180 * 20, "each has its time");
        for (Contest c : Contest.values()) check(Contest.byId(c.id()).orElseThrow() == c, c + " is told by its name");
        String lang = ContestTests.lang();
        for (Contest c : Contest.values()) if (TrialRules.held(c) == c && c != Contest.NONE)
            for (String k : List.of("primordia.msg.contest.trial.", "primordia.msg.contest.tests.")) check(lang.contains("\"" + k + c.id() + "\""), "there are words for " + k + c.id());
    }

    private static void stand() {
        check(TrialRules.inRing(6, 0) && !TrialRules.inRing(4.5, 4.5), "the ring is 6 blocks wide from its middle");
        check(TrialRules.pushed(1.45, false) == 1 && TrialRules.pushed(.5, false) == 1.5 && TrialRules.pushed(5, false) == .6 && TrialRules.pushed(2, false) < 1 && TrialRules.pushed(1.45, true) == .5, "the small fly, and the big and the grazers stay");
        check(TrialRules.harmed(false) == 1 && TrialRules.harmed(true) == .7, "a grazer stands more, too");
        check(TrialRules.settled(new int[] {9, 4}, Set.of(0), 1) && !TrialRules.settled(new int[] {4, 9}, Set.of(0), 1), "the last side up still has to have more points than those who are out");
        check(!TrialRules.settled(new int[] {9, 4}, Set.of(0, 1), 1) && TrialRules.settled(new int[] {1, 1}, Set.of(), 1) && TrialRules.settled(new int[] {9, 9, 1, 2}, Set.of(0, 1), 2), "and nothing is settled while too many stand");
        double[] in = TrialRules.holds(20, 0, new double[] {0, 1}), out = TrialRules.holds(4, 0, new double[] {1, 0}), free = TrialRules.holds(1, 0, new double[] {1, 0});
        check(in[0] == -1 && in[1] == 0 && Math.abs(out[0]) < 1e-9 && free[0] == 1, "they go in, and don't follow a foe out");
    }

    private static void gates() {
        check(RaceRules.medium(Contest.SEA_RACE, true) == Medium.WATER && RaceRules.medium(Contest.SEA_RACE, false) == Medium.GROUND && RaceRules.medium(Contest.AIR_COURSE, false) == Medium.AIR, "a sea race needs a sea");
        check(RaceRules.pass(Medium.AIR, 1, 1, 9, true) == Pass.THROUGH && RaceRules.pass(Medium.AIR, 1, -9, 1, true) == Pass.NO && RaceRules.pass(Medium.AIR, 1, -9, 0, false) == Pass.UNDER
                && RaceRules.pass(Medium.AIR, 1, 9, 0, false) == Pass.NO && RaceRules.pass(Medium.AIR, 5, -9, 0, false) == Pass.NO, "through it on wings, or under it on foot");
        check(RaceRules.pass(Medium.GROUND, 2, 0, 0, false) == Pass.THROUGH && RaceRules.pass(Medium.WATER, 2, 6, 6, false) == Pass.NO && RaceRules.pass(Medium.WATER, 2, 1, 6, false) == Pass.THROUGH, "on the ground and in the water there is only through");
        for (long s = 0; s < 500; s++) check(Math.abs(RaceRules.spread(s) - 1) <= .08, "nobody is further from their pace than 8%");
    }

    private static void order() {
        Run a = new Run(1, 0, 0, 0), b = new Run(2, 0, 0, 0);
        for (int i = 0; i < RaceRules.ALL; i++) {
            a = a.passed(20 * i, Pass.UNDER);
            b = b.passed(30 * i, Pass.THROUGH);
        }
        check(a.gates() == 24 && a.passed(9999, Pass.THROUGH).equals(a) && a.counts() == 20 * 23 + 24 * 60 && b.counts() == 30 * 23, "every gate passed under costs three seconds");
        check(RaceRules.place(List.of(a, b), 2) == 1 && RaceRules.place(List.of(a, b), 1) == 2, "so the faster one may come in later");
        check(b.home(700) && !a.home(700) && a.home(2000), "and isn't home before that has gone by");
        check(RaceRules.over(List.of(a, b), 1, 700) && !RaceRules.over(List.of(a, b), 2, 700) && RaceRules.over(List.of(a, b), 2, RaceRules.limit()), "it is over when as many are home as go on, or when time is up");
        Run slow = new Run(3, 7, 3000, 7), ahead = new Run(4, 8, 3500, 8), late = new Run(5, 8, 3550, 0);
        check(RaceRules.order(List.of(slow, ahead, late)).stream().map(Run::racer).toList().equals(List.of(5, 4, 3)), "more gates first, then the time at the last of them");
        check(new Run(1, 9, 0, 0).next() == 1, "the gates come round again");
    }

    /** In every land the gates hang where they should, with a way between them that nothing stands in. */
    private static void courses() {
        for (ColosseumLand land : ColosseumLand.values()) for (long seed = 1; seed <= 4; seed++) {
            ColosseumPlan p = ColosseumPlan.of(land, seed);
            check(p.drowned() == (land == ColosseumLand.SEA), land + " is under water only in the sea");
            for (Medium in : p.drowned() ? List.of(Medium.WATER) : List.of(Medium.AIR, Medium.GROUND)) {
                String at = land + " " + seed + " " + in + ": ";
                RaceCourse c = new RaceCourse(p, in, seed);
                for (int g = 0; g < RaceRules.GATES; g++) {
                    double[] to = c.gate(g), next = c.gate((g + 1) % RaceRules.GATES);
                    double high = to[1] - p.floor((int) Math.floor(to[0]), (int) Math.floor(to[2]));
                    check(ColosseumPlan.onSand(to[0], to[2], 2) && Math.hypot(to[0] - next[0], to[2] - next[2]) > 8, at + "gate " + g + " is over the sand and not on top of the next");
                    check(in == Medium.AIR ? high >= 6 && high <= 15 : in == Medium.WATER ? high >= 3 && high < 10 : high == 1.5, at + "gate " + g + " hangs at " + high);
                }
                for (Medium by : in == Medium.AIR ? List.of(Medium.AIR, Medium.GROUND) : List.of(in)) {
                    RaceCourse.Way way = c.way(by);
                    check(way.round > 120 && way.round < 240, at + by + " once round is " + way.round);
                    int passed = 0, blocked = 0, jumps = 0;
                    double[] was = way.at(0);
                    for (double d = 0; d <= way.to(RaceRules.ALL - 1) + .5; d += .25) {
                        double[] is = way.at(d), to = c.gate(passed % RaceRules.GATES);
                        int x = (int) Math.floor(is[0]), y = (int) Math.floor(is[1] + 1e-6), z = (int) Math.floor(is[2]);
                        if (!p.through(x, y, z)) blocked++;
                        if (Math.abs(is[1] - was[1]) > 1.01 || Math.hypot(is[0] - was[0], is[2] - was[2]) > .3) jumps++;
                        was = is;
                        if (passed < RaceRules.ALL && RaceRules.pass(in, Math.hypot(is[0] - to[0], is[2] - to[2]), is[1] + .5 - to[1], is[1] - p.floor(x, z), by == Medium.AIR) != Pass.NO) passed++;
                    }
                    check(passed == RaceRules.ALL && blocked == 0 && jumps == 0, at + by + " leads through " + passed + " gates, " + blocked + " blocks in the way, " + jumps + " leaps");
                }
                Set<String> starts = new java.util.HashSet<>();
                for (int i = 0; i < 4; i++) starts.add(c.start(i, 4)[0] + " " + c.start(i, 4)[2]);
                check(starts.size() == 4, at + "everybody has a place at the start");
            }
        }
    }

    // ---- what nobody watches ----------------------------------------------------------------------------------------------

    private static final UUID CITY = new UUID(8, 8);

    private static Championship open(Contest how, long seed) {
        return ColosseumRules.open(CITY, 40, List.of(), List.of(), List.of(new ContestRules.Guest("Redcrag", new UUID(1, 1), "Kerrak")), Set.of(), WeaponBook.EMPTY.known(), seed, how);
    }

    private static Build build(double size, double defence, double ground) { return new Build(20, 4, defence, size, ground, 0, .2, false); }

    private static void unwatched() {
        for (Contest how : List.of(Contest.AIR_COURSE, Contest.SEA_RACE, Contest.STAND, Contest.LONG_BOUT)) {
            int quick = 0, big = 0, n = 0;
            for (long seed = 0; seed < 300; seed++) {
                Championship c = open(how, seed);
                Championship.Field field = new Championship.Field(Medium.GROUND, f -> f % 2 == 0 ? build(2, 8, .4) : build(1, 2, .3));
                List<Integer> in = Championship.everybody();
                for (int r = 0; r < Championship.ROUNDS; r++) {
                    List<Integer> on = new ArrayList<>();
                    for (Championship.Match m : c.round(r, in)) {
                        if (TrialRules.race(how) && m.sides().stream().anyMatch(s -> s.size() != 1)) check(false, "everybody runs for themselves");
                        List<Integer> through = c.settle(r, m, field);
                        if (through.size() * 2 != m.size()) check(false, "half go on");
                        on.addAll(through);
                    }
                    in = on.stream().sorted().toList();
                }
                check(in.size() == 1 && c.champion(0, Championship.everybody(), field) != null, "one is left");
                if (in.getFirst() % 2 == 0) quick++;
                n++;
            }
            check(TrialRules.race(how) ? quick == n : how != Contest.STAND || quick > n * .8, how + ": " + quick + " of " + n + " went to the quick and big");
            if (how == Contest.LONG_BOUT) check(quick > n * .3 && quick < n * .8, "which count for nothing in a fight: " + quick);
        }
    }

    // ---- a lord on the road -----------------------------------------------------------------------------------------------

    private static void lords() {
        check(TrialRules.answers(false, -1, 0, false) == Answer.WILL && TrialRules.answers(false, -1, -1, false) == Answer.WONT && TrialRules.answers(false, -1, -60, true) == Answer.MARTIAL
                && TrialRules.answers(true, -1, -60, false) == Answer.CHAMPION, "a friend of theirs, a Martial one, or anybody for a champion");
        check(TrialRules.answers(true, 4, 50, true) == Answer.RESTS && TrialRules.answers(true, 5, 50, true).yes() && TrialRules.answers(false, 0, 50, true) == Answer.RESTS, "once in five days");
        String lang = ContestTests.lang();
        for (Answer a : Answer.values()) check(a.yes() == (a != Answer.RESTS && a != Answer.WONT) && lang.contains("\"primordia.msg.civ.lord_talk.duel.says." + a.id() + "\""), "there are words for " + a);
    }

    private static void tuning() {
        try {
            var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/primordia/civ_tuning.json"))).getAsJsonObject().getAsJsonObject("contests");
            Map<String, Double> section = new HashMap<>();
            json.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            List<String> problems = new ArrayList<>();
            TrialTuning is = TrialTuning.read(section, problems);
            check(problems.isEmpty() && section.size() == TrialTuning.Key.values().length, "the file has every number: " + problems);
            for (TrialTuning.Key k : TrialTuning.Key.values()) check(is.of(k) == TrialTuning.USUAL.of(k), k.id() + " in the file is the usual one");
            TrialTuning.read(Map.of("no_such", 1.0), problems);
            check(problems.size() == 1, "and a name nobody knows is told");
        } catch (java.io.IOException e) {
            check(false, "civ_tuning.json can't be read: " + e);
        }
    }

    // ---- who wins what ----------------------------------------------------------------------------------------------------

    /** Somebody of a people, in a body of its species. */
    private record Somebody(WayOfLife way, Genome body, Build build, Battle.Body fights, FightStyle.Kit kit) {
        static Somebody of(Genome g, Dwelling home) {
            Build b = Build.of(g, RealParts.PARTS);
            CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
            double[] stands = BodyFit.stands(g, rig);
            double k = BodyFit.of(g, rig).scale(), wide = Math.clamp(stands[0] * k, .6, 2);
            // As FightBodies has a player's body and a creature's alike: health within 8 and 60, and a walk within 0.09 and 0.17.
            double walk = Math.clamp(.13 * b.ground() / .33, .09, .17);
            return new Somebody(People.of(g, RealParts.PARTS, home).way(), g, b, new Battle.Body(Math.clamp(b.health(), 8, 60), 1 + CombatRules.playerBodyAttack(b.attack() - 1), walk, Math.max(1.4, wide / 2 + .9), wide, Math.clamp(stands[1] * k, wide, 3.5)),
                    FightStyle.of(g, 3, null));
        }
    }

    /** A people of the sea, drawn from an ocean's own parts as WildSpawns.designForCity does. */
    private static Genome ofTheSea(long world, int i) {
        long city = new java.util.SplittableRandom(world * 7919 + i).nextLong(), seed = world * 31 + city * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL;
        Land land = Land.of("minecraft:ocean", Set.of("minecraft:is_ocean", "c:is_ocean")::contains).orElse(null);
        return WildDesigns.generate(new Random(seed), BodyPlan.forSpecies(world, "minecraft:ocean", (int) Math.floorMod(city, 1L << 20), Climate.TEMPERATE, land, WildPool.THIRD), Climate.TEMPERATE, land, WildPool.THIRD,
                RealParts.ALL.values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.STARTER).toList(), RealParts.natives("minecraft:is_ocean c:is_ocean"), RealParts.PARTS);
    }

    private static boolean wins(Somebody a, Somebody b, Contest how, long seed) {
        if (TrialRules.race(how)) {
            Medium in = how == Contest.SEA_RACE ? Medium.WATER : Medium.AIR;
            return RaceRules.takes(a.build, in, RaceCourse.ROUND, RaceRules.spread(seed)) < RaceRules.takes(b.build, in, RaceCourse.ROUND, RaceRules.spread(seed * 7 + 1));
        }
        BoutSim sim = new BoutSim(32, seed);
        if (how == Contest.LONG_BOUT) sim.yield = .1;
        if (how == Contest.STAND) sim.stand = new HashMap<>();
        List<Fighter> in = new ArrayList<>();
        for (Somebody s : List.of(a, b)) {
            Fighter f = sim.add(in.size(), 3, s.fights, s.kit.kinds(), Arms.of(s.kit), in.isEmpty() ? 25 : -25, 0);
            double armour = s.build.defence();
            sim.armour.put(f, d -> StageGoals.afterArmour(d, armour, 0));
            if (sim.stand != null) sim.stand.put(f, s.build);
            in.add(f);
        }
        Fighter x = in.get(0), y = in.get(1);
        while (sim.bout.now() < TrialRules.ticks(how)) {
            if (how == Contest.STAND) {
                Set<Integer> stand = new java.util.HashSet<>();
                for (int i = 0; i < 2; i++) if (in.get(i).up()) stand.add(i);
                if (TrialRules.settled(new int[] {sim.points.getOrDefault(x, 0), sim.points.getOrDefault(y, 0)}, stand, 1)) break;
            } else if (sim.over()) break;
            sim.tick();
        }
        int by = how == Contest.STAND ? sim.points.getOrDefault(x, 0) - sim.points.getOrDefault(y, 0) : 0;
        if (by != 0) return by > 0;
        if (x.up() != y.up()) return x.up();
        return x.health / x.whole > y.health / y.whole;
    }

    /** One against one between two ways of life, each in a body its cities could have, with that body's own numbers. */
    private static void shares() {
        Map<WayOfLife, List<Somebody>> by = new EnumMap<>(WayOfLife.class);
        for (long world = 1; world <= 40; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Somebody s = Somebody.of(PeopleTests.people(world, row, i, WildPool.THIRD), Dwelling.LAND);
            by.computeIfAbsent(s.way, k -> new ArrayList<>()).add(s);
        }
        for (long world = 1; world <= 40; world++) for (int i = 0; i < 10; i++) {
            Somebody s = Somebody.of(ofTheSea(world, i), Dwelling.WATER);
            if (s.way == WayOfLife.SCHOOL) by.computeIfAbsent(s.way, k -> new ArrayList<>()).add(s);
        }
        List<WayOfLife> ways = List.copyOf(by.keySet());
        int draws = 2000;
        System.out.println("Who wins what, one against one, of " + draws + " draws each:");
        for (Contest how : List.of(Contest.FIGHT, Contest.LONG_BOUT, Contest.STAND, Contest.AIR_COURSE, Contest.SEA_RACE)) {
            Map<WayOfLife, int[]> won = new EnumMap<>(WayOfLife.class);
            Random r = new Random(11);
            for (int i = 0; i < draws; i++) {
                WayOfLife a = ways.get(r.nextInt(ways.size())), b = ways.get(r.nextInt(ways.size()));
                while (b == a) b = ways.get(r.nextInt(ways.size()));
                boolean first = wins(by.get(a).get(r.nextInt(by.get(a).size())), by.get(b).get(r.nextInt(by.get(b).size())), how, r.nextLong());
                won.computeIfAbsent(a, k -> new int[2])[first ? 0 : 1]++;
                won.computeIfAbsent(b, k -> new int[2])[first ? 1 : 0]++;
            }
            StringBuilder line = new StringBuilder("  " + how.id() + ":");
            for (WayOfLife w : ways) {
                double share = won.get(w)[0] / (double) (won.get(w)[0] + won.get(w)[1]);
                line.append(String.format(Locale.ROOT, " %s %.0f%%", w.id(), 100 * share));
                // The fight is what it always was, and a pack is no better at it with a player's numbers: a player's blows are evened out (CombatRules.playerBodyAttack).
                check(w.contest == how ? share >= (how == Contest.FIGHT ? .4 : .55) : share <= .7, how.id() + " is for whom it fits: " + w.id() + " wins " + share);
            }
            System.out.println(line);
        }
    }
}
