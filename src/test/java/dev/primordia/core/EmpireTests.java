package dev.primordia.core;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Temperament;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Dependency-free checks for the galaxy's empires, their territory and their jobs. Run with {@code ./gradlew empireTests}. */
public final class EmpireTests {
    private static int passed, failed;
    private static final long DAY = 24000;

    public static void main(String[] args) {
        VoyageTests.loadTemperaments();
        temperaments();
        generation();
        sixtyDays();
        wars();
        rules();
        jobs();
        System.out.println("Empire tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Map<String, Empire> written() {
        Map<String, Empire> m = new LinkedHashMap<>();
        m.put("primordia:vashti", new Empire("the Vashti Exchange", "trader", 1, "x", "frostclove", List.of("hush", "loft"), 35, ""));
        m.put("primordia:korrund", new Empire("the Korrund Ascendancy", "warlike", 2, "x", "skyanise", List.of("scald", "brumal"), 125, ""));
        m.put("primordia:lumen", new Empire("the Lumen Choir", "devout", 3, "x", "glowmace", List.of("selke"), 215, ""));
        m.put("primordia:tessellate", new Empire("the Tessellate", "builder", 4, "x", "emberpepper", List.of("verdance"), 305, ""));
        m.put("primordia:gloam", new Empire("the Gloam", "hoarder", 5, "x", "", List.of(), 0, ""));
        return m;
    }

    static void temperaments() {
        var all = Temperament.REGISTRY.all();
        check("eight common temperaments and the Gloam's: " + all.keySet(), all.size() == 9 && all.values().stream().filter(Temperament::common).count() == 8);
        check("every temperament a deed's tuning names exists", EmpireDeeds.LIST.stream().allMatch(k -> all.keySet().containsAll(dev.primordia.core.faction.DeedKind.of(k).byTemperament().keySet())));
        check("every temperament it cools toward exists", all.values().stream().allMatch(t -> all.keySet().containsAll(t.cools())));
        check("every common one has titles and a line about it", all.values().stream().filter(Temperament::common).allMatch(t -> !t.titles().isEmpty() && !t.blurb().isEmpty()));
        check("scholars like maps, wardens hate a stripped world", dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.CHART_STAR, "scholar") > dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.CHART_STAR, "trader")
                && dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.WORLD_LOWERED, "warden") < dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.WORLD_LOWERED, "trader")
                && dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.HERD_LIFTED, "warden") < 0 && dev.primordia.core.faction.DeedKind.feels(EmpireDeeds.DECLARE_WAR, "envoy") < 0);
        check("one that isn't there is plain", Temperament.of("nobody") == Temperament.PLAIN);
    }

    static void generation() {
        for (int size : new int[]{100, 300, 1000}) for (long seed = 1; seed <= 12; seed++) {
            Galaxy g = Galaxy.generate(seed, size);
            var realms = EmpireGen.generate(g, seed, written());
            String at = " (seed " + seed + ", " + size + " stars)";
            check("one empire for every twelve stars, found " + realms.size() + at, realms.size() == size / EmpireGen.STARS_EACH);
            check("the same seed, the same empires" + at, realms.equals(EmpireGen.generate(Galaxy.generate(seed, size), seed, written())));
            check("the written ones are among them, and the Gloam aren't" + at, realms.keySet().containsAll(List.of("primordia:vashti", "primordia:korrund", "primordia:lumen", "primordia:tessellate"))
                    && !realms.containsKey("primordia:gloam"));
            Set<Integer> stars = new HashSet<>();
            boolean apart = true, legal = true, counts = true;
            double near = 0, far = 1e9;
            for (var r : realms.values()) {
                counts &= !r.stars().isEmpty() && r.stars().size() <= EmpireGen.MAX_START && r.stars().get(0) == r.home();
                for (int a : r.stars()) {
                    Star s = g.star(a).orElseThrow();
                    apart &= stars.add(a);
                    legal &= s.role() == Star.Role.NONE && !g.gloam(s);
                }
                double d = g.home().distance(g.star(r.home()).orElseThrow());
                if (r.people() == 0) near = Math.max(near, d);
                else far = Math.min(far, d);
            }
            check("one to four stars each, home first" + at, counts);
            check("no star is held twice" + at, apart);
            check("none in the Home Cluster or the Gloam's seventh" + at, legal);
            check("the written four are the nearest" + at, near < far);
            check("every name and colour is its own" + at, realms.values().stream().map(r -> r.empire().name()).distinct().count() == realms.size()
                    && realms.values().stream().map(r -> r.empire().colour()).distinct().count() == realms.size());
            if (size >= 300) check("every temperament is out there" + at, realms.values().stream().map(r -> r.empire().trait()).distinct().count() == 8);
            check("each craves a spice" + at, realms.values().stream().allMatch(r -> r.empire().craved().isPresent()));
        }
        check("another seed, other empires", !EmpireGen.generate(Galaxy.generate(1, 300), 1, written()).equals(EmpireGen.generate(Galaxy.generate(2, 300), 2, written())));
    }

    private record Played(Map<Integer, String> land, List<EmpirePolitics.Event> events) {}

    /** Sixty dawns, as the game runs them with every empire awake: upkeep, then the turns of those whose day it is. */
    static Played play(Galaxy g, Map<String, EmpireGen.Realm> realms, long seed, int days, Set<Integer> closed) {
        return play(g, realms, seed, days, closed, "");
    }

    /** @param beaten an empire a town has taken every star of, or "" */
    static Played play(Galaxy g, Map<String, EmpireGen.Realm> realms, long seed, int days, Set<Integer> closed, String beaten) {
        RelationLedger ledger = new RelationLedger();
        Map<String, String> posts = new TreeMap<>();
        realms.forEach((id, r) -> r.empire().posts().forEach(p -> posts.put(p, id)));
        Map<Integer, String> land = EmpireLand.start(realms);
        land.replaceAll((star, h) -> h.equals(beaten) ? EmpireLand.TOWN + new java.util.UUID(1, 2) : h);
        var w = new dev.primordia.core.voyage.mind.EmpireTurns.World(g, realms, land, new java.util.TreeSet<>(), new TreeMap<>(), new TreeMap<>(),
                new ArrayList<>(), ledger, seed);
        w.closed = closed;
        List<EmpirePolitics.Event> events = new ArrayList<>();
        Set<String> awake = realms.keySet();
        for (long day = 1; day <= days; day++) {
            w.now = day * DAY;
            events.addAll(dev.primordia.core.voyage.mind.EmpireTurns.dawn(w, awake, posts, day));
            for (String id : dev.primordia.core.voyage.mind.EmpireTurns.queue(w, awake, day)) events.addAll(dev.primordia.core.voyage.mind.EmpireTurns.turn(w, id, day).events());
        }
        return new Played(land, events);
    }

    static void sixtyDays() {
        int wars = 0, taken = 0, settled = 0;
        for (long seed = 1; seed <= 12; seed++) {
            Galaxy g = Galaxy.generate(seed, 300);
            var realms = EmpireGen.generate(g, seed, written());
            Set<Integer> closed = Set.of(g.stars().stream().filter(s -> EmpireGen.holdable(g, s) && !EmpireLand.start(realms).containsKey(s.address())).findFirst().orElseThrow().address());
            Played p = play(g, realms, seed, 60, closed);
            String at = " (seed " + seed + ")";
            check("every empire still has its home" + at, realms.values().stream().allMatch(r -> r.id().equals(p.land.get(r.home()))));
            int most = realms.keySet().stream().mapToInt(id -> EmpireLand.of(p.land, id).size()).max().orElse(0);
            check("no runaway winner: the largest holds " + most + at, most <= 18);
            check("free stars are left to find" + at, p.land.size() < g.size() * 2 / 3);
            check("a first interstellar drive finds no empire from home" + at, java.util.Arrays.stream(dev.primordia.core.voyage.mind.StarReach.near(g, g.home().address()))
                    .noneMatch(star -> p.land.containsKey(star) || EmpireGen.holdable(g, g.star(star).orElseThrow())));
            check("the Gloam's seventh and the Home Cluster are never settled" + at, p.land.keySet().stream().allMatch(a -> EmpireGen.holdable(g, g.star(a).orElseThrow())));
            check("nor a star a town holds" + at, p.land.keySet().stream().noneMatch(closed::contains));
            check("the same seed tells the same history" + at, p.equals(play(g, realms, seed, 60, closed)));
            check("only the written empires hold posts in the Home Cluster" + at, p.events.stream().filter(e -> e.kind() == EmpirePolitics.Kind.POST_TAKEN)
                    .allMatch(e -> realms.get(e.a()).people() == 0));
            for (var e : p.events) switch (e.kind()) {
                case WAR -> wars++;
                case STAR_TAKEN -> taken++;
                case STAR_SETTLED -> settled++;
                default -> { }
            }
        }
        Galaxy g = Galaxy.generate(3, 300);
        var realms = EmpireGen.generate(g, 3, written());
        String beaten = realms.keySet().iterator().next();
        Played p = play(g, realms, 3, 60, Set.of(), beaten);
        check("an empire with no star left holds none again", EmpireLand.of(p.land, beaten).isEmpty());
        check("there are wars (" + wars + "), stars taken (" + taken + ") and stars settled (" + settled + ")", wars > 12 && taken > 12 && settled > 60);
    }

    static void wars() {
        Galaxy g = Galaxy.generate(7, 300);
        var realms = EmpireGen.generate(g, 7, written());
        // Two neighbours at war, the first a fighter.
        Map<Integer, String> land = EmpireLand.start(realms);
        String a = null, b = null;
        for (String pair : new java.util.TreeSet<>(EmpireLand.neighbours(g, realms, land))) {
            String[] two = pair.split("\\|");
            for (int i = 0; i < 2 && a == null; i++) {
                var win = realms.get(two[i]);
                var lose = realms.get(two[1 - i]);
                if (win.empire().temperament().fights() && !lose.empire().temperament().fights()
                        && EmpireLand.border(g, land, lose, win.stars()).isPresent()) { a = win.id(); b = lose.id(); }
            }
        }
        if (a != null) {
            RelationLedger ledger = new RelationLedger();
            ledger.restore(Empire.side(a), Empire.side(b), new Relation(-60, Stance.WAR, 10 * DAY, 0, 0));
            int before = EmpireLand.of(land, b).size();
            String winner = a;
            java.util.function.ToIntFunction<String> strength = id -> id.equals(winner) ? 1000 : 1;
            var one = EmpireLand.wars(g, realms, land, ledger, null, strength, 11, 7, 11 * DAY, DAY);
            check("nothing is taken on a war's first day", one.stream().noneMatch(e -> e.kind() == EmpirePolitics.Kind.STAR_TAKEN));
            for (long day = 12; day <= 40; day++) EmpireLand.wars(g, realms, land, ledger, null, strength, day, 7, day * DAY, DAY);
            check("the loser keeps its home, whatever else it had (" + before + ")", land.get(realms.get(b).home()).equals(b));
        }
        land.remove(realms.get("primordia:vashti").home());
        land.put(4, "primordia:gone");
        EmpireLand.mend(realms, land);
        check("mending gives a home back and drops an empire that is gone", "primordia:vashti".equals(land.get(realms.get("primordia:vashti").home())) && !"primordia:gone".equals(land.get(4)));
        land.put(realms.get("primordia:vashti").home(), "town:x");
        EmpireLand.mend(realms, land);
        check("but not one a town has taken by war", "town:x".equals(land.get(realms.get("primordia:vashti").home())));
        check("a star by the seventh borders the Gloam, home doesn't", g.stars().stream().anyMatch(s -> EmpireLand.bordersGloam(g, s)) && !EmpireLand.bordersGloam(g, g.home())
                && !EmpireLand.bordersGloam(g, g.centre()));

        // An Envoy who has met both sides ends a war in half the time.
        Map<String, Empire> three = new LinkedHashMap<>();
        three.put("p:a", new Empire("a", "warlike", 0, "", "", List.of(), 0, ""));
        three.put("p:b", new Empire("b", "builder", 0, "", "", List.of(), 0, ""));
        for (boolean envoy : new boolean[]{false, true}) {
            if (envoy) three.put("p:c", new Empire("c", "envoy", 0, "", "", List.of(), 0, ""));
            RelationLedger ledger = new RelationLedger();
            if (envoy) { ledger.meet(Empire.side("p:c"), Empire.side("p:a")); ledger.meet(Empire.side("p:c"), Empire.side("p:b")); }
            ledger.restore(Empire.side("p:a"), Empire.side("p:b"), new Relation(-60, Stance.WAR, DAY, 0, 0));
            long ended = 0;
            for (long day = 2; ended == 0 && day < 20; day++)
                if (EmpirePolitics.wars(ledger, three, new TreeMap<>(), null, id -> 1, day, 1, day * DAY, DAY).stream().anyMatch(e -> e.kind() == EmpirePolitics.Kind.PEACE)) ended = day - 1;
            check("a war lasts " + ended + " days" + (envoy ? " with an Envoy by" : ""), ended == (envoy ? EmpirePolitics.BROKERED_DAYS : EmpirePolitics.WAR_DAYS));
        }
    }

    static void rules() {
        Empire trader = written().get("primordia:vashti"), warlike = written().get("primordia:korrund"), gloam = written().get("primordia:gloam");
        Empire minstrel = new Empire("m", "minstrel", 0, "", "", List.of(), 0, "");
        check("a pact needs a warm meter and no war", EmpireRules.pactRefusal(trader, Stance.NEUTRAL, 19, false).isPresent() && EmpireRules.pactRefusal(trader, Stance.NEUTRAL, 20, false).isEmpty()
                && EmpireRules.pactRefusal(trader, Stance.WAR, 50, false).isPresent() && EmpireRules.pactRefusal(gloam, Stance.NEUTRAL, 50, false).isPresent());
        check("an embassy takes a badge", EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, false, 99).equals(java.util.Optional.of("no_badge")));
        check("an embassy is paid for, once", EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, true, 31).isPresent() && EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, true, 32).isEmpty()
                && EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, true, true, 99).isPresent());
        check("one demand a week", EmpireRules.demandRefusal(trader, Stance.NEUTRAL, -1).isEmpty() && EmpireRules.demandRefusal(trader, Stance.NEUTRAL, 6).isPresent()
                && EmpireRules.demandRefusal(trader, Stance.NEUTRAL, 7).isEmpty() && EmpireRules.demandRefusal(trader, Stance.ALLIED, -1).isPresent());
        check("only a stronger town is given in to, and fighters hold out longer", !EmpireRules.givesIn(trader, 3, 0, 0, 3) && EmpireRules.givesIn(trader, 3, 0, 1, 2) && !EmpireRules.givesIn(warlike, 3, 0, 1, 2));
        check("a star is sold after thirty lots along a pact, never a home star", EmpireRules.buyRefusal(true, 29, false, 999, 100).isPresent() && EmpireRules.buyRefusal(true, 30, false, 100, 100).isEmpty()
                && EmpireRules.buyRefusal(true, 30, true, 999, 100).isPresent() && EmpireRules.buyRefusal(false, 30, false, 999, 100).isPresent() && EmpireRules.buyRefusal(true, 30, false, 99, 100).isPresent());
        check("a Minstrel cools without visits, never below nothing", EmpireRules.bored(minstrel, 10, 6) && !EmpireRules.bored(minstrel, 10, 5) && !EmpireRules.bored(minstrel, 0, 60) && !EmpireRules.bored(trader, 10, 60));
    }

    static void jobs() {
        List<EmpireJob> choices = new ArrayList<>();
        for (int i = 0; i < 12; i++) choices.add(new EmpireJob(EmpireJob.Kind.CHART, "" + i, 1, 10, 5));
        choices.add(new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 8, 10, 5));
        choices.add(new EmpireJob(EmpireJob.Kind.CONTACT, "p:a", 1, 10, 5));
        choices.add(new EmpireJob(EmpireJob.Kind.ESCORT, "x", 1, 10, 5));
        check("every kind of job is in the game now", java.util.Arrays.stream(EmpireJob.Kind.values()).allMatch(k -> k.live));
        for (long seed = 1; seed <= 30; seed++) {
            List<EmpireJob> open = new ArrayList<>();
            for (int i = 0; i < EmpireJob.OPEN; i++) open.add(EmpireJob.next(seed, i, choices, open).orElseThrow());
            check("three jobs of three kinds: " + open, open.stream().map(EmpireJob::kind).distinct().count() == 3);
            check("the same draw each time", EmpireJob.next(seed, 0, choices, List.of()).equals(EmpireJob.next(seed, 0, choices, List.of())));
        }
        check("nothing left to offer, nothing offered", EmpireJob.next(1, 1, choices.subList(12, 13), choices.subList(12, 13)).isEmpty());
        check("a count stops at what was asked", new EmpireJob(EmpireJob.Kind.CORSAIRS, "near", 2, 1, 1).counted(5).done() == 2);
        deadlines();
        chains();
    }

    /** Brief J2: deadlines count only days the town was seen, and fail on the last. */
    static void deadlines() {
        EmpireJob deliver = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 8, 10, 5).offered();
        check("a delivery gives six days, a survey none", deliver.left() == 6 && new EmpireJob(EmpireJob.Kind.SURVEY, "p", 2, 10, 5).offered().left() == -1);
        check("a defence gives its raid day", new EmpireJob(EmpireJob.Kind.DEFEND, "p|r", 1, 10, 5).offered().left() == EmpireJob.DEFEND_DAYS);
        check("a day nobody played doesn't count", deliver.dawn(false).orElseThrow().left() == 6);
        check("a day played does", deliver.dawn(true).orElseThrow().left() == 5);
        EmpireJob last = deliver.withLeft(1);
        check("the last day is the raid day", last.lastDay() && !deliver.lastDay());
        check("out of days, it fails", last.dawn(true).isEmpty() && last.dawn(false).isPresent());
        check("a job without a deadline never fails", new EmpireJob(EmpireJob.Kind.SURVEY, "p", 2, 10, 5).dawn(true).orElseThrow().left() == -1);
        check("a job done waits for its hand-in", last.counted(8).dawn(true).isPresent());
        check("a chain's mark and line are kept through counting", deliver.withChain("primordia:x#2", "Said.").counted(1).chain().equals("primordia:x#2")
                && deliver.withChain("primordia:x#2", "Said.").text().equals("Said."));
    }

    /** Brief J2: a chain is offered in order, ends on a failed step, and comes back after ten days. */
    static void chains() {
        dev.primordia.core.voyage.JobChain c = new dev.primordia.core.voyage.JobChain("T", "warlike", List.of(
                new dev.primordia.core.voyage.JobChain.Step(EmpireJob.Kind.CORSAIRS, "a"), new dev.primordia.core.voyage.JobChain.Step(EmpireJob.Kind.DEFEND, "b"),
                new dev.primordia.core.voyage.JobChain.Step(EmpireJob.Kind.DELIVER, "c")), 100, 8);
        check("a good chain has no problem", c.problem().isEmpty());
        check("too short a chain has", new dev.primordia.core.voyage.JobChain("T", "warlike", c.steps().subList(0, 2), 1, 1).problem().length() > 0);
        check("a hunt can't be a step", new dev.primordia.core.voyage.JobChain("T", "warlike", List.of(c.steps().get(0), c.steps().get(1),
                new dev.primordia.core.voyage.JobChain.Step(EmpireJob.Kind.FETCH, "x")), 1, 1).problem().length() > 0);
        var st = dev.primordia.core.voyage.JobChain.State.NEW;
        check("a new chain opens at its first step", st.open(c, 0) && st.step() == 0);
        st = st.done(c);
        check("then the second", st.step() == 1 && !st.finished());
        var failed = st.failed(5);
        check("a failed step ends it, back to the start", failed.step() == 0 && !failed.open(c, 14) && failed.open(c, 15));
        st = st.done(c).done(c);
        check("after the last it is finished and never offered again", st.finished() && !st.open(c, 1000));
        check("a mark reads back", dev.primordia.core.voyage.JobChain.idOf(dev.primordia.core.voyage.JobChain.mark("primordia:a_b", 3)).equals("primordia:a_b")
                && dev.primordia.core.voyage.JobChain.stepOf("primordia:a_b#3") == 3);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
