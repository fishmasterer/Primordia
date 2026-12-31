package dev.primordia.core;

import java.util.UUID;
import dev.primordia.core.voyage.TerraRules.Stage;
import dev.primordia.core.voyage.Beats;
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
        casting();
        reach();
        sixtyDays();
        wars();
        rules();
        jobs();
        beats();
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

    /** The four near home have a name and a people of each world's own; the Gloam, and worlds from before, keep theirs. */
    static void casting() {
        Map<String, Empire> files = new LinkedHashMap<>();
        Map<String, String> texts = new LinkedHashMap<>();
        for (String id : List.of("vashti", "korrund", "lumen", "tessellate", "gloam")) {
            com.google.gson.JsonObject o;
            try (var in = new java.io.InputStreamReader(EmpireTests.class.getResourceAsStream("/data/primordia/empires/" + id + ".json"), java.nio.charset.StandardCharsets.UTF_8)) {
                o = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            List<String> names = new ArrayList<>();
            if (o.has("names")) o.getAsJsonArray("names").forEach(n -> names.add(n.getAsString()));
            List<EmpireJob> favours = new ArrayList<>();
            if (o.has("favours")) o.getAsJsonArray("favours").forEach(f -> favours.add(new EmpireJob(EmpireJob.Kind.DELIVER, "", 1, 0, 0, 0, 0, f.getAsJsonObject().get("text").getAsString())));
            files.put("primordia:" + id, new Empire(o.get("name").getAsString(), o.get("trait").getAsString(), 1, o.get("body").getAsString(), "", List.of(), 0, "", favours, names));
        }
        Empire gloam = files.get("primordia:gloam");
        check("the Gloam have one name", gloam.names().isEmpty());
        Set<String> every = new HashSet<>();
        for (var e : files.entrySet()) if (!e.getValue().core()) {
            check(e.getKey() + " has eight names, its first among them", e.getValue().names().size() == 8 && e.getValue().names().contains(e.getValue().name()));
            check(e.getKey() + "'s names are nobody else's", e.getValue().names().stream().allMatch(every::add));
        }
        Map<String, Set<String>> drawn = new TreeMap<>();
        Set<Long> peoples = new HashSet<>();
        boolean kept = true, bodies = true, told = true;
        for (long seed = 0; seed < 200; seed++) {
            var cast = EmpireGen.cast(files, seed, true);
            kept &= cast.get("primordia:gloam").equals(gloam) && cast.equals(EmpireGen.cast(files, seed, true));
            for (var e : cast.entrySet()) {
                if (e.getValue().core()) continue;
                drawn.computeIfAbsent(e.getKey(), k -> new HashSet<>()).add(e.getValue().name());
                peoples.add(EmpireGen.castPeople(seed, e.getKey()));
                bodies &= e.getValue().body().isEmpty() && e.getValue().trait().equals(files.get(e.getKey()).trait());
                told &= e.getValue().favours().stream().noneMatch(f -> f.text().contains("{"));
            }
            String owes = cast.get("primordia:tessellate").name().substring(1);
            told &= cast.get("primordia:vashti").favours().stream().anyMatch(f -> f.text().startsWith("T" + owes + " owe us"));
        }
        check("the same seed gives the same names, and the Gloam never change", kept);
        check("their people come from the seed, their temperament doesn't", bodies);
        check("a favour names the empire as this world does", told);
        check("every name turns up", drawn.values().stream().allMatch(s -> s.size() == 8));
        check("every world has its own people for each", peoples.size() == 800);
        var old = EmpireGen.cast(files, 7, false);
        check("a world from before keeps every name and body", files.entrySet().stream().allMatch(e -> old.get(e.getKey()).name().equals(e.getValue().name()) && old.get(e.getKey()).body().equals(e.getValue().body())));
        check("and its favours read as they did", old.get("primordia:vashti").favours().stream().anyMatch(f -> f.text().startsWith("The Tessellate owe us")));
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

    /** The empires past the core: worked out shell by shell, so a world given more stars later keeps every one it had. */
    static void reach() {
        for (long seed = 1; seed <= 4; seed++) {
            String at = " (seed " + seed + ")";
            Galaxy core = Galaxy.generate(seed, 300), less = Galaxy.reaching(seed, 300, 0, 3000), g = Galaxy.reaching(seed, 300, 0, 9000);
            var first = EmpireGen.generate(core, seed, written());
            check("the core's empires are the same with a Reach" + at, first.equals(EmpireGen.generate(g, seed, written())));
            check("no Reach, no more empires" + at, EmpireGen.reach(core, seed).isEmpty());
            var some = EmpireGen.reach(less, seed);
            var all = EmpireGen.reach(g, seed);
            check("the same seed, the same empires in the Reach" + at, new ArrayList<>(all.entrySet()).equals(new ArrayList<>(EmpireGen.reach(g, seed).entrySet())));
            check("more shells change none of those there were" + at, new ArrayList<>(all.entrySet()).subList(0, some.size()).equals(new ArrayList<>(some.entrySet())));
            int wanted = 0;
            for (int k = 0; k < g.shells(); k++) wanted += g.shell(k).size() / EmpireGen.STARS_EACH;
            check("one for every twelve stars of a shell, found " + all.size() + " of " + wanted + at, all.size() == wanted);
            Set<Integer> held = new HashSet<>(EmpireLand.start(first).keySet());
            Set<String> names = new HashSet<>(), traits = new HashSet<>();
            boolean legal = true, alone = true, placed = true, own = true;
            for (var r : all.values()) {
                own &= g.shell(shell(g, r.home())).stream().map(Star::address).toList().containsAll(r.stars());
                placed &= r.id().equals(EmpireGen.REACH + r.home()) && r.home() >= core.size() && r.stars().get(0) == r.home() && !g.stars().get(r.home()).planets().isEmpty();
                for (int s : r.stars()) {
                    alone &= held.add(s);
                    legal &= EmpireGen.holdable(g, g.stars().get(s));
                }
                names.add(r.empire().name());
                traits.add(r.empire().trait());
            }
            check("each is named by its home star, out in the Reach, with a planet" + at, placed);
            check("each begins with stars of its own shell" + at, own);
            check("no star has two holders, and none is one nobody may hold" + at, alone && legal);
            check("no two share a name (" + names.size() + ")" + at, names.size() == all.size());
            check("all eight temperaments are out there" + at, traits.size() == 8);
        }
        long before = System.nanoTime();
        Galaxy spore = Galaxy.reaching(42, 300, 0, 42_010);
        long made = System.nanoTime();
        var core = EmpireGen.generate(spore, 42, written());
        var all = EmpireGen.reach(spore, 42);
        long took = (System.nanoTime() - made) / 1_000_000;
        System.out.println(spore.size() + " stars in " + (made - before) / 1_000_000 + " ms, " + all.size() + " empires in the Reach in " + took + " ms");
        check("Spore's number of stars has thousands of empires (" + all.size() + "), soon made", all.size() > 3000 && took < 20_000);
        int print = 0;
        for (var r : all.values()) print = print * 31 + (r.id() + r.empire().name() + r.empire().trait() + r.empire().colour() + r.empire().craved() + r.stars() + r.people()).hashCode();
        check("worlds stand on these never changing: " + print, print == PRINT);

        // A war among thousands: whatever an awake empire is in is looked at, and what is far from everyone isn't.
        Map<String, EmpireGen.Realm> realms = new LinkedHashMap<>(core);
        realms.putAll(all);
        List<String> ids = List.copyOf(all.keySet());
        RelationLedger ledger = new RelationLedger();
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 4000; i++) {
            String a = ids.get(r.nextInt(ids.size())), b = ids.get(r.nextInt(ids.size()));
            if (!a.equals(b)) ledger.restore(Empire.side(a), Empire.side(b), new Relation(-60, i % 2 == 0 ? Stance.WAR : Stance.NEUTRAL, DAY, 0, 0));
        }
        Set<String> awake = new java.util.TreeSet<>(ids.subList(0, 20));
        List<String> dealing = EmpirePolitics.dealing(ledger, realms.keySet(), awake);
        check("everyone an awake empire has met is dealt with, in order", awake.stream().allMatch(a -> dealing.contains(a) && ledger.relationsOf(Empire.side(a)).keySet().stream().allMatch(s -> dealing.contains(Empire.idOf(s))))
                && dealing.equals(dealing.stream().sorted().toList()));
        check("so is all the core, and not the thousands asleep (" + dealing.size() + ")", dealing.containsAll(core.keySet()) && dealing.size() < 200);
        check("with nobody named awake, everyone is", EmpirePolitics.dealing(ledger, realms.keySet(), null).size() == realms.size());
        Map<Integer, String> land = EmpireLand.start(realms);
        String one = ids.get(7);
        Set<String> mine = EmpireLand.neighbours(spore, realms, land, one);
        Set<String> near = new HashSet<>();
        for (int s : all.get(one).stars()) for (var x : land.entrySet())
            if (!x.getValue().equals(one) && spore.stars().get(s).distance(spore.stars().get(x.getKey())) <= EmpireLand.REACH) near.add(x.getValue());
        check("an empire of the Reach has the written ones and those a hop away for neighbours", near.stream().allMatch(o -> mine.contains(EmpirePolitics.pair(one, o)))
                && mine.stream().allMatch(p -> near.stream().anyMatch(o -> p.equals(EmpirePolitics.pair(one, o))) || core.values().stream().anyMatch(c -> c.people() == 0 && p.equals(EmpirePolitics.pair(one, c.id())))));
    }

    private static int shell(Galaxy g, int address) {
        for (int k = 0; k < g.shells(); k++) if (address <= g.shell(k).get(g.shell(k).size() - 1).address()) return k;
        return -1;
    }

    /** What the Reach's empires come to for seed 42 and Spore's number of stars. */
    private static final int PRINT = -853378708;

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
        land.remove(realms.get("primordia:vashti").home());
        EmpireLand.mend(realms, land, java.util.Set.of(realms.get("primordia:vashti").home()));
        check("nor to an empire that was ended", !land.containsKey(realms.get("primordia:vashti").home()));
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
        check("an embassy takes a badge", EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, false, 9_999).equals(java.util.Optional.of("no_badge")));
        check("an embassy is paid for, once", EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, true, 1_599).isPresent() && EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, false, true, 1_600).isEmpty()
                && EmpireRules.embassyRefusal(trader, Stance.NEUTRAL, true, true, 9_999).isPresent());
        check("one demand a week", EmpireRules.demandRefusal(trader, Stance.NEUTRAL, -1).isEmpty() && EmpireRules.demandRefusal(trader, Stance.NEUTRAL, 6).isPresent()
                && EmpireRules.demandRefusal(trader, Stance.NEUTRAL, 7).isEmpty() && EmpireRules.demandRefusal(trader, Stance.ALLIED, -1).isPresent());
        check("only a stronger town is given in to, and fighters hold out longer", !EmpireRules.givesIn(trader, 3, 0, 0, 3) && EmpireRules.givesIn(trader, 3, 0, 1, 2) && !EmpireRules.givesIn(warlike, 3, 0, 1, 2));
        check("a star is sold after thirty lots along a pact, never a home star", EmpireRules.buyRefusal(true, 29, false, 999, 100).isPresent() && EmpireRules.buyRefusal(true, 30, false, 100, 100).isEmpty()
                && EmpireRules.buyRefusal(true, 30, true, 999, 100).isPresent() && EmpireRules.buyRefusal(false, 30, false, 999, 100).isPresent() && EmpireRules.buyRefusal(true, 30, false, 99, 100).isPresent());
        check("a Minstrel cools without visits, never below nothing", EmpireRules.bored(minstrel, 10, 6) && !EmpireRules.bored(minstrel, 10, 5) && !EmpireRules.bored(minstrel, 0, 60) && !EmpireRules.bored(trader, 10, 60));
    }

    /** The four goals of the stage: when a town moves on, whose star a colony makes, and which jobs help. */
    static void beats() {
        var none = Beats.Now.NOTHING;
        check("begins at the first", Beats.reached(none, Beats.Beat.COLONY) == Beats.Beat.COLONY);
        check("a first sale", Beats.reached(now(true, false, Stage.BARREN, 0), Beats.Beat.COLONY) == Beats.Beat.NEIGHBOURS);
        check("a friend alone isn't enough", Beats.reached(now(true, true, Stage.SHELTERED, 1), Beats.Beat.COLONY) == Beats.Beat.NEIGHBOURS);
        check("a friend and a Settled world", Beats.reached(now(true, true, Stage.SETTLED, 1), Beats.Beat.COLONY) == Beats.Beat.EMPIRE);
        check("four stars, whatever came before", Beats.reached(now(false, false, Stage.BARREN, 4), Beats.Beat.COLONY) == Beats.Beat.CROSSING);
        var lit = new Beats.Now(false, false, 0, Stage.BARREN, 0, java.util.Set.of(), "", "", true, 2, false);
        check("the Kiln lit: the last, whatever came before", Beats.reached(lit, Beats.Beat.COLONY) == Beats.Beat.WAKING && Beats.goal(Beats.Beat.WAKING, lit).have() == 2);
        for (Beats.Beat b : Beats.Beat.values()) {
            check("never back from " + b, Beats.reached(none, b) == b);
            check("its id is kept", Beats.Beat.byId(b.id).orElseThrow() == b);
        }

        UUID a = new UUID(0, 1), z = new UUID(0, 2);
        var stars = Beats.settled(List.of(new Beats.Colony(1, a, Stage.BARREN, 1), new Beats.Colony(2, a, Stage.SHELTERED, 5), new Beats.Colony(2, z, Stage.LIVING, 9),
                new Beats.Colony(3, a, Stage.SETTLED, 5), new Beats.Colony(3, z, Stage.SETTLED, 4), new Beats.Colony(4, a, Stage.SHELTERED, 1), new Beats.Colony(4, a, Stage.SETTLED, 2)));
        check("a Barren world makes no star yours, the best world does, then the first to come: " + stars, stars.equals(java.util.Map.of(2, z, 3, z, 4, a)));

        var home = new Beats.Giver(true, false, false);
        var stranger = new Beats.Giver(false, false, false);
        var ally = new Beats.Giver(false, true, true);
        EmpireJob salt = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 32, 80, 5), cure = new EmpireJob(EmpireJob.Kind.CURE, "x", 1, 1_200, 7);
        EmpireJob settle = new EmpireJob(EmpireJob.Kind.TERRAFORM, "x", 2, 1_500, 6).withBase(Stage.SETTLED.ordinal()), theirs = new EmpireJob(EmpireJob.Kind.TERRAFORM, "x", 2, 2_000, 8).withBase(3);
        EmpireJob chart = new EmpireJob(EmpireJob.Kind.CHART, "5", 1, 800, 5), defend = new EmpireJob(EmpireJob.Kind.DEFEND, "p|gloam", 1, 900, 7);
        check("a world of the town's own is told from theirs", settle.raisesOwn() && !theirs.raisesOwn());
        var grows = new Beats.Now(false, false, 0, Stage.BARREN, 0, java.util.Set.of("emberpepper"), "", "", false, 0, false);
        check("first goal: a spice the colony has", Beats.helps(Beats.Beat.COLONY, none, stranger, salt, "gloam") && !Beats.helps(Beats.Beat.COLONY, grows, stranger, salt, "gloam")
                && !Beats.helps(Beats.Beat.COLONY, none, stranger, cure, "gloam"));
        var friend = now(true, true, Stage.SHELTERED, 1);
        check("second: what warms an empire, until one is a friend", Beats.helps(Beats.Beat.NEIGHBOURS, none, stranger, cure, "gloam") && !Beats.helps(Beats.Beat.NEIGHBOURS, none, home, cure, "gloam")
                && !Beats.helps(Beats.Beat.NEIGHBOURS, none, stranger, salt, "gloam") && !Beats.helps(Beats.Beat.NEIGHBOURS, friend, stranger, cure, "gloam"));
        check("and a world raised, until one is Settled", Beats.helps(Beats.Beat.NEIGHBOURS, friend, home, settle, "gloam") && !Beats.helps(Beats.Beat.NEIGHBOURS, now(true, false, Stage.SETTLED, 1), home, settle, "gloam"));
        check("third: stars to settle, and allies to make", Beats.helps(Beats.Beat.EMPIRE, friend, home, chart, "gloam") && Beats.helps(Beats.Beat.EMPIRE, friend, stranger, cure, "gloam")
                && !Beats.helps(Beats.Beat.EMPIRE, friend, ally, cure, "gloam"));
        check("fourth: the Gloam beaten, even for an ally", Beats.helps(Beats.Beat.CROSSING, friend, ally, defend, "gloam") && !Beats.helps(Beats.Beat.CROSSING, friend, ally, defend, "other"));
        check("last: the Gloam beaten and friends made, and no more stars to chart", Beats.helps(Beats.Beat.WAKING, friend, ally, defend, "gloam") && Beats.helps(Beats.Beat.WAKING, friend, stranger, cure, "gloam")
                && !Beats.helps(Beats.Beat.WAKING, friend, home, chart, "gloam"));
    }

    private static Beats.Now now(boolean sold, boolean friend, Stage best, int stars) {
        return new Beats.Now(sold, friend, 0, best, stars, java.util.Set.of(), "", "", false, 0, false);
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
        java.util.function.Predicate<EmpireJob> chart = j -> j.kind() == EmpireJob.Kind.CHART;
        boolean one = true, room = true;
        for (long seed = 0; seed < 200; seed++) {
            List<EmpireJob> open = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                if (open.size() == EmpireJob.OPEN) open.remove((int) Math.floorMod(seed + i, EmpireJob.OPEN));
                while (open.size() < EmpireJob.OPEN) open.add(EmpireJob.next(seed, i * 3 + open.size(), choices, open, chart).orElseThrow());
                one &= open.stream().anyMatch(chart);
                room &= open.stream().anyMatch(chart.negate());
            }
        }
        check("of three open jobs one helps, whichever is handed in", one);
        check("and never all three", room);
        check("none that helps: the usual draw", EmpireJob.next(5, 0, choices, List.of(), j -> false).equals(EmpireJob.next(5, 0, choices, List.of())));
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
