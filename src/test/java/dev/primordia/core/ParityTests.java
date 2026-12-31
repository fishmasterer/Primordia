package dev.primordia.core;

import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Relics;
import dev.primordia.core.voyage.TerraRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Dependency-free checks for the Spore parity work (project handoff {@code spore-parity}): the Kiln's forge and its
 * Kindling. Run with {@code ./gradlew parityTests}.
 */
public final class ParityTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        kindlingCharges();
        kindlingRefusals();
        kindlingRaises();
        forgeSpeech();
        kindlingPools();
        livingWorldsCountWhenChargesRunShort();
        relicPlacement();
        relicSets();
        relicLang();
        hiddenHome();
        hiddenHomeCamp();
        stagePowers();
        System.out.println("Parity tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- C1 ----------------------------------------------------------------------------------------------------

    static void kindlingCharges() {
        check("a town has 42 charges", Kindling.CHARGES == 42 && Kindling.left(0) == 42);
        check("each use spends one", Kindling.left(1) == 41 && Kindling.left(41) == 1);
        check("never below none", Kindling.left(42) == 0 && Kindling.left(60) == 0);
    }

    static void kindlingRefusals() {
        var barren = TerraRules.Stage.BARREN;
        check("works over a planet that isn't Living", Kindling.refusal(0, true, false, barren).isEmpty()
                && Kindling.refusal(41, true, false, TerraRules.Stage.SETTLED).isEmpty());
        check("spent after 42", Kindling.refusal(42, true, false, barren).equals(Optional.of(Kindling.Refusal.SPENT)));
        check("spent comes first", Kindling.refusal(42, false, true, TerraRules.Stage.LIVING).equals(Optional.of(Kindling.Refusal.SPENT)));
        check("the home world and the Deep are no planet", Kindling.refusal(0, false, false, barren).equals(Optional.of(Kindling.Refusal.NOT_A_PLANET)));
        check("the Kiln itself is left alone", Kindling.refusal(0, true, true, barren).equals(Optional.of(Kindling.Refusal.STORY)));
        check("a Living planet needs nothing", Kindling.refusal(0, true, false, TerraRules.Stage.LIVING).equals(Optional.of(Kindling.Refusal.LIVING)));
    }

    static void kindlingRaises() {
        boolean all = true, living = true;
        for (int air = 0; air <= 100; air += 5)
            for (int heat = 0; heat <= 100; heat += 5)
                for (int rooted = 0; rooted <= 3; rooted++) {
                    Climate c = Climate.start(air, heat).withRooted(rooted);
                    all &= Kindling.neverLowers(c);
                    Climate r = Kindling.raised(c);
                    living &= TerraRules.settle(TerraRules.Stage.BARREN, r, 0) == TerraRules.Stage.LIVING && r.airStart() == air && r.heatStart() == heat;
                }
        check("no colony's climate is ever moved away from the middle", all);
        check("every climate is raised to Living, holds without a census, and keeps where it began", living);
    }

    static void forgeSpeech() {
        check("many worlds make a gardener, whatever else", Kindling.ending(3, Kindling.Gloam.BROKE) == Kindling.Ending.GARDENER
                && Kindling.ending(9, Kindling.Gloam.PEACE) == Kindling.Ending.GARDENER);
        check("peace with the Gloam", Kindling.ending(0, Kindling.Gloam.PEACE) == Kindling.Ending.PEACEMAKER);
        check("broke the Gloam", Kindling.ending(2, Kindling.Gloam.BROKE) == Kindling.Ending.BREAKER);
        check("neither", Kindling.ending(1, Kindling.Gloam.NEITHER) == Kindling.Ending.WAYFARER);
        List<Kindling.Line> s = Kindling.speech("Emberwick", Philosophy.SCHOLAR, 2, Kindling.Gloam.PEACE, List.of());
        check("it wakes with the town's name", s.get(0).key().equals("wake") && s.get(0).args().equals(List.of("Emberwick")));
        check("it names the philosophy", s.get(1).key().equals("who.scholar"));
        check("it counts the worlds", s.get(2).key().equals("worlds.many") && s.get(2).args().equals(List.of("2")));
        check("and ends with the gift", s.get(s.size() - 1).key().equals("gift") && s.get(s.size() - 1).args().equals(List.of("42")));
        check("relic lines go before the gift", Kindling.speech("A", Philosophy.WANDERER, 0, Kindling.Gloam.NEITHER, List.of("relic.x")).get(6).key().equals("relic.x"));
        String lang;
        try {
            lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        List<String> missing = new java.util.ArrayList<>();
        for (Philosophy p : Philosophy.values())
            for (int worlds : new int[] {0, 1, 5})
                for (Kindling.Gloam g : Kindling.Gloam.values())
                    for (Kindling.Line l : Kindling.speech("T", p, worlds, g, List.of()))
                        if (!lang.contains("\"primordia.kiln.voice." + l.key() + "\"")) missing.add(l.key());
        check("every line the forge can say is in the lang file: " + missing, missing.isEmpty());
    }

    /** A town that lit the Kiln can always finish: too few charges for the worlds left, and Living ones count. */
    static void livingWorldsCountWhenChargesRunShort() {
        check("a full Kindling wakes its own", !Kindling.livingCount(0, Kindling.CHARGES) && !Kindling.livingCount(0, 5) && !Kindling.livingCount(4, 1));
        check("too few left, down to none", Kindling.livingCount(0, 4) && Kindling.livingCount(4, 0) && !Kindling.livingCount(5, 0));
    }

    /** However a player moves between towns or lights the hearth again, they never draw on more than one pool of 42. */
    static void kindlingPools() {
        Kindling.Pools pools = new Kindling.Pools();
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), late = new java.util.UUID(0, 3);
        java.util.UUID townOne = new java.util.UUID(1, 1), townTwo = new java.util.UUID(1, 2);
        check("nobody holds a pool before the hearth is lit", pools.of(a, Optional.of(townOne)).isEmpty());
        check("the first lighting makes a pool", pools.light(a, Optional.of(townOne), new java.util.UUID(9, 1)));
        java.util.UUID pool = pools.of(a, Optional.of(townOne)).orElseThrow();
        check("a townmate draws on it too", pools.of(b, Optional.of(townOne)).equals(Optional.of(pool)));
        pools.joined(late, townOne);
        check("one who joins later draws on it", pools.of(late, Optional.empty()).equals(Optional.of(pool)));
        for (int i = 0; i < 10; i++) pools.spend(pool);
        check("leaving the town keeps the same pool", pools.of(a, Optional.empty()).equals(Optional.of(pool)));
        check("founding another town keeps it too", pools.of(a, Optional.of(townTwo)).equals(Optional.of(pool)));
        check("lighting the hearth again from the new town makes no pool", !pools.light(a, Optional.of(townTwo), new java.util.UUID(9, 2)));
        check("and the new town draws on the old pool", pools.of(new java.util.UUID(0, 7), Optional.of(townTwo)).equals(Optional.of(pool)));
        check("the townmate who stayed keeps it once they have drawn", !pools.light(b, Optional.of(townOne), new java.util.UUID(9, 3)));
        check("all of it is still one pool of 42, 10 used", pools.used.size() == 1 && Kindling.left(pools.used(pool)) == 32);
    }

    // ---- C2 ----------------------------------------------------------------------------------------------------

    static void relicPlacement() {
        check("ten sets of five", Relics.Set.values().length == 10 && Relics.all().size() == 50 && new java.util.HashSet<>(Relics.all()).size() == 50);
        var a = Relics.on(42, "primordia:planet_3_1", 4, false, Relics.Ground.LIVING, 1000);
        check("the same world has the same relics", a.equals(Relics.on(42, "primordia:planet_3_1", 4, false, Relics.Ground.LIVING, 1000)));
        check("another seed, other relics somewhere", java.util.stream.IntStream.range(0, 20).anyMatch(i ->
                !Relics.on(42, "primordia:planet_" + i, 4, false, Relics.Ground.LIVING, 1000).equals(Relics.on(43, "primordia:planet_" + i, 4, false, Relics.Ground.LIVING, 1000))));
        int sites = 0, held = 0, buried = 0, n = 600;
        boolean keysUnique = true, inside = true, valid = true;
        for (int i = 0; i < n; i++) {
            var on = Relics.on(7, "primordia:planet_" + i, 3, i % 5 == 0, Relics.Ground.LIVING, 1000);
            sites += 3;
            java.util.Set<String> keys = new java.util.HashSet<>();
            for (var x : on) {
                keysUnique &= keys.add(x.key());
                valid &= Relics.valid(x.relic());
                if (x.where() == Relics.Where.SITE) { held++; inside &= x.index() >= 0 && x.index() < 3; }
                if (x.where() == Relics.Where.BURIED) { buried++; inside &= Math.abs(x.x()) <= 500 && Math.abs(x.z()) <= 500; }
            }
            check("a planet with a Waymark has a relic there", i % 5 != 0 || on.stream().anyMatch(x -> x.where() == Relics.Where.WAYMARK));
        }
        double share = held / (double) sites, buriedShare = buried / (double) n;
        check("about 40 in 100 sites hold one: " + share, share > 0.33 && share < 0.47);
        check("about one planet in three has one buried: " + buriedShare, buriedShare > 0.26 && buriedShare < 0.41);
        check("each spot is its own, inside the charted land, with a real relic", keysUnique && inside && valid);
        check("a story planet has nothing buried", Relics.on(7, "primordia:hush", 0, false, Relics.Ground.STORY, 1000).isEmpty());
        int dead = 0;
        for (int i = 0; i < 200; i++) {
            var on = Relics.on(7, "primordia:planet_" + i, 0, false, Relics.Ground.DEAD, 1000);
            check("a dead world has one or two buried, each its own", (on.size() == 1 || on.size() == 2) && on.stream().map(Relics.Placed::key).distinct().count() == on.size());
            dead += on.size();
        }
        check("and about half have two: " + dead, dead > 260 && dead < 340);
    }

    static void relicSets() {
        java.util.List<String> found = new java.util.ArrayList<>(java.util.List.of("star_maps.1", "star_maps.2", "star_maps.3", "star_maps.4", "gloam_parts.1"));
        check("four of five is not a set", Relics.finished(found).isEmpty() && Relics.count(Relics.Set.STAR_MAPS, found) == 4);
        found.add("star_maps.5");
        check("five of five is", Relics.finished(found).equals(java.util.List.of(Relics.Set.STAR_MAPS)));
        check("and opens its line of the Forgeheart's", Relics.kilnLines(found).equals(java.util.List.of("relic.star_maps")));
        check("a set belongs to its relics", Relics.setOf("kiln_ash.3").equals(Optional.of(Relics.Set.KILN_ASH)) && Relics.setOf("nope.1").isEmpty());
        check("Scholars pay most, for a gift and a sale", Relics.giftWorth("scholar") > Relics.giftWorth("trader") && Relics.price("scholar") > Relics.price("trader"));
        check("the licence sets name real makers", java.util.Arrays.stream(Relics.Set.values()).filter(s -> s.reward == Relics.Reward.LICENCE)
                .allMatch(s -> dev.primordia.core.voyage.ship.Makers.BUNDLED.contains(s.gives)));
    }

    static void relicLang() {
        String lang;
        try {
            lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String r : Relics.all()) for (String k : java.util.List.of("primordia.relic." + r, "primordia.relic." + r + ".text"))
            if (!lang.contains("\"" + k + "\"")) missing.add(k);
        for (Relics.Set s : Relics.Set.values()) {
            for (String k : java.util.List.of("primordia.relic.set." + s.id(), "primordia.ui.relic.set." + s.id(), "primordia.ui.relic.set." + s.id() + ".gives"))
                if (!lang.contains("\"" + k + "\"")) missing.add(k);
            if (s.reward == Relics.Reward.KILN_LINE && !lang.contains("\"primordia.kiln.voice." + s.gives + "\"")) missing.add(s.gives);
        }
        check("every relic, set and line is in the lang file: " + missing, missing.isEmpty());
    }

    // ---- C3 ----------------------------------------------------------------------------------------------------

    static void hiddenHome() {
        for (long seed : new long[]{42, 7, 1234567}) {
            var g = dev.primordia.core.galaxy.Galaxy.generate(seed, 100);
            int at = dev.primordia.core.galaxy.HiddenHome.star(g);
            var star = g.star(at).orElseThrow();
            check("one quiet yellow star with planets, seed " + seed, star.kind() == dev.primordia.core.galaxy.Star.Kind.YELLOW
                    && star.role() == dev.primordia.core.galaxy.Star.Role.NONE && !star.planets().isEmpty());
            double r = Math.hypot(star.x(), star.y());
            check("far out: no quiet yellow star is farther, seed " + seed, g.stars().stream().filter(s -> s.kind() == star.kind() && s.role() == star.role() && !s.planets().isEmpty())
                    .allMatch(s -> Math.hypot(s.x(), s.y()) <= r));
            check("the same star for the same seed", dev.primordia.core.galaxy.HiddenHome.star(dev.primordia.core.galaxy.Galaxy.generate(seed, 100)) == at);
            if (seed != 42) continue;
            var plain = dev.primordia.core.galaxy.StarPlanets.roll(star);
            var hidden = dev.primordia.core.galaxy.StarPlanets.roll(g, star);
            var home = hidden.get(0);
            check("its first planet is the home", dev.primordia.core.galaxy.HiddenHome.is(home) && !dev.primordia.core.galaxy.HiddenHome.is(plain.get(0)));
            check("with its id, name and seed", home.id().equals(plain.get(0).id()) && home.name().equals(plain.get(0).name()) && home.seed() == plain.get(0).seed());
            check("the others are as they were", hidden.subList(1, hidden.size()).equals(plain.subList(1, plain.size())));
            check("blue, wet, overworld ground, nothing alive, nothing to loot", home.sea() && !home.airless() && home.hazards().isEmpty() && home.gravity() == 1.0
                    && home.palette().surface().equals("minecraft:grass_block") && home.life().isNone() && home.sites().isEmpty());
            var other = g.stars().stream().filter(s -> s.address() != at && !s.planets().isEmpty()).findFirst().orElseThrow();
            check("no other star has it", dev.primordia.core.galaxy.StarPlanets.roll(g, other).stream().noneMatch(dev.primordia.core.galaxy.HiddenHome::is));
            var ground = new dev.primordia.core.terrain.Ground(home.script());
            check("the camp stands on dry land", ground.height(dev.primordia.core.galaxy.HiddenHome.CAMP_X, dev.primordia.core.galaxy.HiddenHome.CAMP_Z) > dev.primordia.core.galaxy.HiddenHome.SEA);
        }
    }

    static void hiddenHomeCamp() {
        java.util.Map<dev.primordia.core.galaxy.HiddenHome.Part, Integer> parts = new java.util.EnumMap<>(dev.primordia.core.galaxy.HiddenHome.Part.class);
        dev.primordia.core.galaxy.HiddenHome.camp((x, y, z, p) -> parts.merge(p, 1, Integer::sum));
        check("a campfire, a jukebox and a sign", parts.get(dev.primordia.core.galaxy.HiddenHome.Part.FIRE) == 1 && parts.get(dev.primordia.core.galaxy.HiddenHome.Part.JUKEBOX) == 1
                && parts.get(dev.primordia.core.galaxy.HiddenHome.Part.SIGN) == 1 && parts.containsKey(dev.primordia.core.galaxy.HiddenHome.Part.CANVAS));
        check("found at the camp, not from the pad", dev.primordia.core.galaxy.HiddenHome.atCamp(dev.primordia.core.galaxy.HiddenHome.CAMP_X + 3, dev.primordia.core.galaxy.HiddenHome.CAMP_Z)
                && !dev.primordia.core.galaxy.HiddenHome.atCamp(0, 0));
        var planet = new dev.primordia.core.voyage.Planet("P", 3, 0, "primordia:p", true, 1, java.util.List.of(), java.util.List.of(java.util.List.of(0, 0)), 1000, "", dev.primordia.core.voyage.Planet.Life.NONE, "", 0);
        java.util.function.Function<java.util.Set<String>, Boolean> line = f -> dev.primordia.core.voyage.SurveyRules.page("p", planet, java.util.List.of(), f, 0).lines().stream().anyMatch(l -> l.key().equals("home"));
        check("a Journal line once found, and no hint before", line.apply(java.util.Set.of(dev.primordia.core.galaxy.HiddenHome.FIRST)) && !line.apply(java.util.Set.of()));
    }

    // ---- D1 ----------------------------------------------------------------------------------------------------

    static void stagePowers() {
        var P = dev.primordia.core.lineage.Path.PEACEFUL; var M = dev.primordia.core.lineage.Path.MIDDLE; var A = dev.primordia.core.lineage.Path.AGGRESSIVE; var N = dev.primordia.core.lineage.Path.NONE;
        check("twelve stage powers", dev.primordia.core.voyage.StagePower.values().length == 12);
        for (String stage : Philosophy.STAGES) for (var path : List.of(P, M, A))
            check(stage + " " + path + " gives a power", dev.primordia.core.voyage.StagePower.of(stage, path).filter(x -> x.stage.equals(stage) && x.path == path).isPresent());
        check("no mark, no power", dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(0), N).isEmpty());
        var held = dev.primordia.core.voyage.StagePower.of(List.of(P, M, A, N));
        check("four held, one for each stage, a blank where there's no mark", held.size() == 4 && held.get(0).get() == dev.primordia.core.voyage.StagePower.SOCIAL_SUAVE
                && held.get(1).get() == dev.primordia.core.voyage.StagePower.SPEED_DEMON && held.get(2).get() == dev.primordia.core.voyage.StagePower.ARMS_DEALER && held.get(3).isEmpty());
        check("a short list is blanks to the end", dev.primordia.core.voyage.StagePower.of(List.of(A)).stream().skip(1).allMatch(java.util.Optional::isEmpty));
        check("holds", dev.primordia.core.voyage.StagePower.holds(List.of(P, P, P, P), dev.primordia.core.voyage.StagePower.GREEN_KEEPER) && !dev.primordia.core.voyage.StagePower.holds(List.of(P, P, P, P), dev.primordia.core.voyage.StagePower.PIRATES_B_GONE));
        check("Spice Savant: half as much again (Spore's file: x1.5), never less", dev.primordia.core.voyage.StagePower.gathered(10, true) == 15 && dev.primordia.core.voyage.StagePower.gathered(1, true) >= 1 && dev.primordia.core.voyage.StagePower.gathered(10, false) == 10);
        check("Spore's own stages and paths", dev.primordia.core.voyage.StagePower.of("tide_pool".equals(Philosophy.STAGES.get(0)) ? Philosophy.STAGES.get(0) : Philosophy.STAGES.get(0), A).get() == dev.primordia.core.voyage.StagePower.POWER_MONGER
                && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(1), A).get() == dev.primordia.core.voyage.StagePower.PRIME_SPECIMEN && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(1), M).get() == dev.primordia.core.voyage.StagePower.SPEED_DEMON
                && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(3), P).get() == dev.primordia.core.voyage.StagePower.GREEN_KEEPER && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(3), M).get() == dev.primordia.core.voyage.StagePower.SPICE_SAVANT
                && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(3), A).get() == dev.primordia.core.voyage.StagePower.PIRATES_B_GONE && dev.primordia.core.voyage.StagePower.of(Philosophy.STAGES.get(2), M).get() == dev.primordia.core.voyage.StagePower.COLONY_CRAZE);
        check("Power Monger: two thirds a use (a tank half as far again); Social Suave a fifth off a friendly tool only; never free",
                dev.primordia.core.voyage.StagePower.energy(300, false, true, false) == 201 && dev.primordia.core.voyage.StagePower.energy(100, true, false, true) == 80 && dev.primordia.core.voyage.StagePower.energy(100, false, false, true) == 100
                && dev.primordia.core.voyage.StagePower.energy(1, true, true, true) == 1 && dev.primordia.core.voyage.StagePower.energy(100, true, true, true) == 53);
        check("prices: a fifth off, rounded up, never free", dev.primordia.core.voyage.StagePower.price(100, 80) == 80 && dev.primordia.core.voyage.StagePower.price(1, 80) == 1 && dev.primordia.core.voyage.StagePower.price(7, 80) == 6);
        check("Speed Demon halves a warp, never to nothing", dev.primordia.core.voyage.StagePower.warp(160, true) == 80 && dev.primordia.core.voyage.StagePower.warp(1, true) == 1 && dev.primordia.core.voyage.StagePower.warp(160, false) == 160);
        check("Goodwill: a quarter more", dev.primordia.core.voyage.StagePower.gift(8, true) == 10 && dev.primordia.core.voyage.StagePower.gift(8, false) == 8);
        check("Green Keeper: a third as many sick dawns", java.util.stream.LongStream.range(0, 3000).filter(d -> dev.primordia.core.voyage.Sickness.today(7, "t", d, 3)).count() * 2
                < java.util.stream.LongStream.range(0, 3000).filter(d -> dev.primordia.core.voyage.Sickness.today(7, "t", d)).count());
        long raids = java.util.stream.LongStream.range(0, 4000).filter(d -> dev.primordia.core.voyage.Threats.today(9, "c", d, java.util.Map.of("c", 0L), Long.MIN_VALUE / 2, 1).filter(k -> k.kind() == dev.primordia.core.voyage.Threats.Kind.RAID).isPresent()).count();
        long rarer = java.util.stream.LongStream.range(0, 4000).filter(d -> dev.primordia.core.voyage.Threats.today(9, "c", d, java.util.Map.of("c", 0L), Long.MIN_VALUE / 2, 3).filter(k -> k.kind() == dev.primordia.core.voyage.Threats.Kind.RAID).isPresent()).count();
        long blights = java.util.stream.LongStream.range(0, 4000).filter(d -> dev.primordia.core.voyage.Threats.today(9, "c", d, java.util.Map.of("c", 0L), Long.MIN_VALUE / 2, 1).filter(k -> k.kind() == dev.primordia.core.voyage.Threats.Kind.BLIGHT).isPresent()).count();
        long blightsToo = java.util.stream.LongStream.range(0, 4000).filter(d -> dev.primordia.core.voyage.Threats.today(9, "c", d, java.util.Map.of("c", 0L), Long.MIN_VALUE / 2, 3).filter(k -> k.kind() == dev.primordia.core.voyage.Threats.Kind.BLIGHT).isPresent()).count();
        check("Pirates-B-Gone: about a third the raids, and every blight still comes: " + raids + " to " + rarer, rarer * 2 < raids && rarer * 5 > raids && blights == blightsToo);
        check("Haggler: a tenth more for a route's lot, at least one, and nothing on buying", dev.primordia.core.voyage.StagePower.haggled(50, true, true) == 55
                && dev.primordia.core.voyage.StagePower.haggled(5, true, true) == 6 && dev.primordia.core.voyage.StagePower.haggled(50, false, true) == 50 && dev.primordia.core.voyage.StagePower.haggled(50, true, false) == 50);
        check("Dread: one smaller, never none", dev.primordia.core.voyage.StagePower.party(4, true) == 3 && dev.primordia.core.voyage.StagePower.party(1, true) == 1 && dev.primordia.core.voyage.StagePower.party(4, false) == 4);
        check("Charge fills twice as fast", java.util.stream.LongStream.range(0, 600).filter(t -> BeltRules.recharge(0, 100, false, true, t, 2) == 1).count()
                == 2 * java.util.stream.LongStream.range(0, 600).filter(t -> BeltRules.recharge(0, 100, false, true, t, 1) == 1).count());
    }

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }
}
