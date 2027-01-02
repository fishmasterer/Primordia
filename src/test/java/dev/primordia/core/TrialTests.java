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
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.contest.BodyClass;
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
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.Climate;
import dev.primordia.core.wild.Land;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.core.wild.WildPool;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Piece;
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
import java.util.function.ToDoubleFunction;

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
        bodies();
        classes();
        onlyBodies();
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
        check(TrialRules.pushed(1.45, 0, 14) == 1 && TrialRules.pushed(.5, 0, 14) == 1.5 && TrialRules.pushed(5, 0, 14) == .6 && TrialRules.pushed(2, 0, 14) < 1 && TrialRules.pushed(1.45, 1000, 14) == .5, "the small fly, and the big and the armoured stay");
        check(Math.abs(TrialRules.pushed(1.45, 0, 20) - .7) < 1e-9 && TrialRules.pushed(1.45, 0, 7) == 1.5 && TrialRules.pushed(1.45, 0, 200) == .6, "and so do the hale");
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

    private static Build build(double size, double defence, double ground) { return new Build(20, 4, defence, size, ground, 0, .2, 0); }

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
            if (how == Contest.LONG_BOUT) check(quick > n * .3 && quick < n * .8, "which count for little in a fight: " + quick);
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

    /** Somebody of a people, in a body of its species, with what a soldier of grade {@link #GRADE} has to fight with. */
    private record Somebody(WayOfLife way, Genome body, Build build, double walk, double wide, double deep, FightStyle.Kit kit) {
        static Somebody of(Genome g, Dwelling home) {
            Build b = Build.of(g, RealParts.PARTS);
            double[] stands = BodyFit.stands(g, new CreatureRig(g, RealParts.PARTS));
            double wide = Math.clamp(stands[0], .6, 2), speed = StatCalculator.profile(g, RealParts.PARTS).stats().speed();
            // A weapon of a kind its body can wear, as Championships.fighter gives it. What the body itself has is used only by one that can wear none.
            List<Piece.Family> fits = java.util.Arrays.stream(Piece.Family.values()).filter(f -> WeaponLook.place(g, f, RealParts.PARTS) >= 0).toList();
            Random random = new Random(g.id().getLeastSignificantBits());
            Piece.Family made = fits.isEmpty() ? null : CarvingRules.prize(fits.get(random.nextInt(fits.size())), 2, Set.of(), random).family();
            // The walk and the room it takes are as FightBodies has them.
            return new Somebody(People.of(g, RealParts.PARTS, home).way(), g, b, Math.clamp(.98 / (1 - .546) * speed * speed, .09, .17), wide, Math.clamp(stands[1], wide, 3.5), FightStyle.of(g, GRADE, made));
        }

        Battle.Body fights(ContestRules.Strength is) { return new Battle.Body(is.health(), is.attack(), walk, Math.max(1.4, wide / 2 + .9), wide, deep); }
    }

    private static final int GRADE = 3;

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
            ContestRules.Strength is = TrialRules.shaped(s.build, GRADE);
            Fighter f = sim.add(in.size(), GRADE, s.fights(is), s.kit.kinds(), Arms.of(s.kit), in.isEmpty() ? 25 : -25, 0);
            sim.armour.put(f, d -> StageGoals.afterArmour(d, is.armour(), 0));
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

    /** Bodies that the cities of each people could have. */
    private static Map<WayOfLife, List<Somebody>> peoples() {
        Map<WayOfLife, List<Somebody>> by = new EnumMap<>(WayOfLife.class);
        for (long world = 1; world <= 40; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            Somebody s = Somebody.of(PeopleTests.people(world, row, i, WildPool.THIRD), Dwelling.LAND);
            by.computeIfAbsent(s.way, k -> new ArrayList<>()).add(s);
        }
        for (long world = 1; world <= 40; world++) for (int i = 0; i < 10; i++) {
            Somebody s = Somebody.of(ofTheSea(world, i), Dwelling.WATER);
            if (s.way == WayOfLife.SCHOOL) by.computeIfAbsent(s.way, k -> new ArrayList<>()).add(s);
        }
        return by;
    }

    /** The share of its matches that each people wins, one against one against a random other people, both of one grade. Peoples with hardly any bodies are left out. */
    private static Map<WayOfLife, Double> won(Map<WayOfLife, List<Somebody>> by, Contest how, int draws) {
        List<WayOfLife> ways = by.keySet().stream().filter(w -> by.get(w).size() >= 10).toList();
        int[][] won = new int[WayOfLife.values().length][2];
        java.util.stream.IntStream.range(0, draws).parallel().forEach(i -> {
            Random r = new Random(i * 7919L + 13);
            r.nextInt();
            int x = r.nextInt(ways.size()), y = (x + 1 + r.nextInt(ways.size() - 1)) % ways.size();
            List<Somebody> a = by.get(ways.get(x)), b = by.get(ways.get(y));
            boolean first = wins(a.get(r.nextInt(a.size())), b.get(r.nextInt(b.size())), how, r.nextLong());
            synchronized (won) {
                won[ways.get(x).ordinal()][first ? 0 : 1]++;
                won[ways.get(y).ordinal()][first ? 1 : 0]++;
            }
        });
        Map<WayOfLife, Double> out = new EnumMap<>(WayOfLife.class);
        for (WayOfLife w : ways) out.put(w, won[w.ordinal()][0] / (double) (won[w.ordinal()][0] + won[w.ordinal()][1]));
        return out;
    }

    private static void print(String what, Map<WayOfLife, Double> won) {
        StringBuilder line = new StringBuilder("  " + what + ":");
        won.forEach((w, share) -> line.append(String.format(Locale.ROOT, " %s %.0f%%", w.id(), 100 * share)));
        System.out.println(line);
    }

    /** How many win more than this one. */
    private static long better(Map<WayOfLife, Double> won, WayOfLife w) { return won.values().stream().filter(s -> s > won.get(w)).count(); }

    /**
     * Each contest is its people's by what their bodies give them, and by nothing else. A few points of slack are left for chance and small changes.
     * The pack was meant to win 56 of 100 fights, and no numbers allowed here get it there: hunters' bodies are hardly above the middle
     * (docs/championships.md, "Who wins what").
     */
    private static void shares() {
        Map<WayOfLife, List<Somebody>> by = peoples();
        int draws = 40_000;
        System.out.println("Who wins what, one against one, of " + draws + " draws each:");
        for (Contest how : List.of(Contest.FIGHT, Contest.LONG_BOUT, Contest.STAND, Contest.AIR_COURSE, Contest.SEA_RACE)) {
            Map<WayOfLife, Double> won = won(by, how, draws);
            print(how.id(), won);
            if (TrialRules.race(how)) {
                for (WayOfLife w : won.keySet()) check(w.contest == how ? won.get(w) >= .55 : won.get(w) <= .7, how.id() + " is for whom it fits: " + w.id() + " wins " + won.get(w));
                continue;
            }
            for (WayOfLife w : won.keySet()) check(won.get(w) >= .35 && won.get(w) <= .7, "nobody is lost in " + how.id() + " or sure of it: " + w.id() + " wins " + won.get(w));
            switch (how) {
                case FIGHT -> check(won.get(WayOfLife.PACK) >= .51 && better(won, WayOfLife.PACK) <= 2, "a pack is among the best three in a fight: " + won);
                case LONG_BOUT -> check(won.get(WayOfLife.TANK) >= .58 && won.get(WayOfLife.TANK) <= .68 && better(won, WayOfLife.TANK) == 0, "a tank is the best in a long bout: " + won);
                default -> check(won.get(WayOfLife.HERD) >= .54 && better(won, WayOfLife.HERD) <= 1, "a herd is among the best two in a stand: " + won);
            }
        }
        for (BodyClass c : BodyClass.values()) {
            Map<WayOfLife, List<Somebody>> in = new EnumMap<>(WayOfLife.class);
            by.forEach((w, all) -> in.put(w, all.stream().filter(s -> BodyClass.of(s.build.complexity()) == c).toList()));
            for (Contest how : List.of(Contest.FIGHT, Contest.LONG_BOUT, Contest.STAND)) print(c.id() + " class, " + how.id(), won(in, how, draws / 5));
        }
    }

    // ---- what a body is worth ---------------------------------------------------------------------------------------------

    /** The bodies of rival species as the game draws them: 5,200 peoples of land cities, as PeopleTests counts them. */
    private static List<Build> drawn() {
        List<Build> out = new ArrayList<>();
        for (long world = 1; world <= 100; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) out.add(Build.of(PeopleTests.people(world, row, i, WildPool.THIRD), RealParts.PARTS));
        return out;
    }

    private static double at(List<Build> all, ToDoubleFunction<Build> what, double share) {
        double[] is = all.stream().mapToDouble(what).sorted().toArray();
        return is[(int) (share * (is.length - 1))];
    }

    private static double now(Key k) { return TrialTuning.now().of(k); }

    private static void bodies() {
        double least = now(Key.BODY_LEAST), most = now(Key.BODY_MOST);
        check(TrialRules.factor(14, 14, .8) == 1 && Math.abs(TrialRules.factor(13, 14, .8) - Math.pow(13 / 14.0, .8)) < 1e-9 && TrialRules.factor(13, 14, 0) == 1, "a middling body is as its grade, and others by their share of it");
        check(TrialRules.factor(0, 5, .5) == least && TrialRules.factor(1, 14, .8) == least && TrialRules.factor(200, 14, .8) == most && least < 1 && most > 1, "within bounds");
        for (int g = 1; g <= ContestRules.GRADES; g++) {
            ContestRules.Strength is = ContestRules.strength(g), plain = TrialRules.shaped(Build.PLAIN, g), strong = TrialRules.shaped(new Build(200, 40, 20, 1, .3, 0, .2, 0), g);
            check(plain.equals(is) && Math.abs(strong.health() - is.health() * most) < 1e-9 && Math.abs(strong.attack() - is.attack() * most) < 1e-9 && Math.abs(strong.armour() - is.armour() * most) < 1e-9, "the grade sets the scale: " + strong);
            check(TrialRules.might(Contest.FIGHT, Build.PLAIN, g) == ContestRules.might(g) && TrialRules.might(Contest.FIGHT, new Build(200, 40, 20, 1, .3, 0, .2, 0), g) > ContestRules.might(g), "and so where nobody watches");
        }
        List<Build> all = drawn();
        record Stat(String id, ToDoubleFunction<Build> of, Key usual, Key weight) {}
        for (Stat s : List.of(new Stat("health", Build::health, Key.USUAL_HEALTH, Key.WEIGHT_HEALTH), new Stat("attack", Build::attack, Key.USUAL_ATTACK, Key.WEIGHT_ATTACK), new Stat("defence", Build::defence, Key.USUAL_DEFENCE, Key.WEIGHT_DEFENCE))) {
            double middle = at(all, s.of, .5), mean = all.stream().mapToDouble(b -> TrialRules.factor(s.of.applyAsDouble(b), now(s.usual), now(s.weight))).average().orElse(0);
            System.out.printf(Locale.ROOT, "Of %d bodies drawn half have less than %.1f %s, and a grade's is multiplied by %.3f on average%n", all.size(), middle, s.id, mean);
            check(Math.abs(now(s.usual) / middle - 1) <= .1, "the usual " + s.id + " is still what half have: " + middle);
            check(mean >= .95 && mean <= 1.05, "the grades are as hard as they were: " + s.id + " by " + mean);
        }
        double low = at(all, Build::complexity, 1 / 3.0), high = at(all, Build::complexity, 2 / 3.0);
        int[] in = new int[3];
        for (Build b : all) in[BodyClass.of(b.complexity()).ordinal()]++;
        System.out.printf(Locale.ROOT, "Their complexity: a third under %.0f and a third over %.0f. Light %d, middle %d, heavy %d%n", low, high, in[0], in[1], in[2]);
        check(Math.abs(now(Key.CLASS_MIDDLE) / low - 1) <= .1 && Math.abs(now(Key.CLASS_HEAVY) / high - 1) <= .1, "the classes are still thirds: " + low + " " + high);
        for (int n : in) check(n > all.size() * .28 && n < all.size() * .39, "about a third in each: " + java.util.Arrays.toString(in));
    }

    private static void classes() {
        int middle = (int) now(Key.CLASS_MIDDLE), heavy = (int) now(Key.CLASS_HEAVY);
        check(BodyClass.of(0) == BodyClass.LIGHT && BodyClass.of(middle - 1) == BodyClass.LIGHT && BodyClass.of(middle) == BodyClass.MIDDLE && BodyClass.of(heavy - 1) == BodyClass.MIDDLE && BodyClass.of(heavy) == BodyClass.HEAVY, "by complexity");
        check(BodyClass.HEAVY.above(BodyClass.LIGHT) == 2 && BodyClass.HEAVY.above(BodyClass.MIDDLE) == 1 && BodyClass.LIGHT.above(BodyClass.HEAVY) == 0 && BodyClass.MIDDLE.above(BodyClass.MIDDLE) == 0, "only the heavier are above");
        check(BodyClass.deals(0) == 1 && BodyClass.takes(0) == 1 && BodyClass.gate(0) == 0, "who fights up pays nothing");
        check(Math.abs(BodyClass.deals(1) - .85) < 1e-9 && Math.abs(BodyClass.takes(1) - 1.15) < 1e-9 && BodyClass.gate(1) == 10 && Math.abs(BodyClass.deals(2) - .7) < 1e-9 && Math.abs(BodyClass.takes(2) - 1.3) < 1e-9 && BodyClass.gate(2) == 20, "15% and half a second for each class");
        Run slow = new Run(1, 0, 0, 0, BodyClass.gate(1));
        for (int i = 0; i < RaceRules.ALL; i++) slow = slow.passed(10 * i, Pass.THROUGH);
        check(slow.owes() == 24 * 10 && slow.counts() == 230 + 240 && !slow.home(469) && slow.home(470), "every gate costs them");
        Championship c = open(Contest.STAND, 1);
        check(c.held().isEmpty() && c.in(BodyClass.MIDDLE).held().orElseThrow() == BodyClass.MIDDLE && c.in(BodyClass.MIDDLE).with(List.of()).held().orElseThrow() == BodyClass.MIDDLE, "a championship keeps its class");
        for (BodyClass b : BodyClass.values()) check(BodyClass.byId(b.id()).orElseThrow() == b && ContestTests.lang().contains("\"primordia.msg.contest.class." + b.id() + "\""), "there are words for " + b);
    }

    /** No rule of a contest asks what a body eats or how its people live, only what it is made of. */
    private static void onlyBodies() {
        for (var m : TrialRules.class.getDeclaredMethods()) if (m.getName().equals("pushed")) check(java.util.Arrays.equals(m.getParameterTypes(), m.getParameterCount() == 1 ? new Class<?>[] {Build.class} : new Class<?>[] {double.class, double.class, double.class}), "a push goes by size, defence and health: " + m);
        for (var m : List.of(TrialRules.class, Build.class, BodyClass.class, RaceRules.class)) for (var of : m.getDeclaredMethods()) for (Class<?> t : of.getParameterTypes())
            check(t != WayOfLife.class && t != Diet.class && t != People.class, m.getSimpleName() + "." + of.getName() + " doesn't ask how they live");
        for (var part : Build.class.getRecordComponents()) check(part.getType() == double.class || part.getType() == int.class, "a build is numbers of the body: " + part.getName());
        Genome g = PeopleTests.people(7, 0, 3, WildPool.THIRD);
        check(Build.of(g, RealParts.PARTS).complexity() == StatCalculator.profile(g, RealParts.PARTS).complexity(), "complexity is the editor's");
    }
}
