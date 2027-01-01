package dev.primordia.core;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.LayerGoods;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.CaravanBody;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.Stats;
import dev.primordia.core.people.BodyGood;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.people.KeeperFear;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.JobBodies.Plan;
import dev.primordia.core.tribe.JobPile;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.wild.WildPool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** What bodies do to trade: prices, goods, caravans, the keeper's cut and the spice posts (docs/city-prices.md, "Whose body"). Run by {@link PeopleTests}. */
final class PeopleTradeTests {
    private PeopleTradeTests() {}

    private static final String WHEAT = "minecraft:wheat", BEEF = "minecraft:beef", WOOL = "minecraft:white_wool", LEATHER = "minecraft:leather";

    private static void check(String name, boolean ok) {
        CivTests.check("peoples, trade: " + name, ok);
    }

    private static BodyNeeds needs(Diet d, boolean covered, boolean cold, Dwelling home, WayOfLife way) { return new BodyNeeds(d, covered, cold, home, way); }

    /** A city that wants and makes nothing special. */
    private static RivalCity city(Dwelling home) {
        var start = RivalCityRules.start(2);
        return new RivalCity(new UUID(1, 2), "Ash", new UUID(1, 1), 0, RivalTrait.HERMIT, "minecraft:overworld", 0, 64, 0, 2, 2, start.citizens(), start.buildings(), start.stock(), 0, -1,
                List.of("minecraft:glass"), "minecraft:brick", 0, 0, true).living(home);
    }

    /** The price a good comes to rest at there, as a share of the usual. */
    private static double rests(RivalCity c, String good, BodyNeeds who) {
        List<String> land = who.makes(List.of());
        return CityGoods.ratio(CityGoods.need(c.citizens(), good, who), CityGoods.rest(c, good, land, who));
    }

    static void run() {
        prices();
        crafts();
        grows();
        fear();
        caravans();
        spice();
    }

    private static void prices() {
        RivalCity land = city(Dwelling.LAND);
        BodyNeeds grazer = needs(Diet.HERBIVORE, true, false, Dwelling.LAND, WayOfLife.TANK), hunter = needs(Diet.CARNIVORE, true, false, Dwelling.LAND, WayOfLife.PACK),
                both = needs(Diet.OMNIVORE, false, false, Dwelling.LAND, WayOfLife.SCAVENGER), bare = needs(Diet.OMNIVORE, false, true, Dwelling.LAND, WayOfLife.SCAVENGER);
        check("plant eaters pay for wheat and hardly for beef", rests(land, WHEAT, grazer) > 1.5 && rests(land, BEEF, grazer) < 0.7);
        check("meat eaters hardly pay for wheat", rests(land, WHEAT, hunter) < 0.7 && grazer.uses(BEEF) < 1 && hunter.uses(BEEF) > 1);
        check("who eats both pays the usual for both", both.uses(WHEAT) == 1 && both.uses(BEEF) == 1);
        check("a city of bare people in the cold pays about three times what furred ones do for wool: " + rests(land, WOOL, bare) + " to " + rests(land, WOOL, grazer),
                rests(land, WOOL, bare) / rests(land, WOOL, grazer) >= 2.5);
        check("sea people have no use for wool", needs(Diet.OMNIVORE, false, true, Dwelling.WATER, WayOfLife.SCHOOL).uses(WOOL) < 1);
        BodyNeeds[] all = Arrays.stream(Diet.values()).flatMap(d -> Arrays.stream(WayOfLife.values()).flatMap(w -> Arrays.stream(Dwelling.values())
                .flatMap(h -> java.util.stream.Stream.of(true, false).flatMap(cov -> java.util.stream.Stream.of(true, false).map(cold -> needs(d, cov, cold, h, w)))))).toArray(BodyNeeds[]::new);
        double most = 0, least = 9;
        Set<String> why = new TreeSet<>();
        boolean fed = true;
        for (BodyNeeds who : all) {
            RivalCity c = city(who.home());
            for (String g : RivalCityRules.GOODS) {
                double r = rests(c, g, who);
                most = Math.max(most, r);
                least = Math.min(least, r);
                who.why(g).ifPresent(why::add);
            }
            List<String> foods = RivalCityRules.GOODS.stream().filter(g -> BodyNeeds.MEAT.contains(g) || BodyNeeds.PLANTS.contains(g)).toList();
            fed &= CityGoods.enoughFood(c, foods, who.makes(List.of()), who) > 0;
        }
        check("no body makes a price over three and a half times the usual, or under a tenth: " + least + " to " + most, most <= 3.5 && least > 0.1);
        check("every people eats something a market sells", fed);
        check("nothing that happens makes them need what they have no use for", CityGoods.urge(CityPrices.Kind.FOOD, Set.of(CityPrices.Event.RAIDED), BEEF, grazer) == 1
                && CityGoods.urge(CityPrices.Kind.FOOD, Set.of(CityPrices.Event.RAIDED), WHEAT, grazer) > 1);
        for (String k : why) check("there are words for why " + k, CivTests.LANG.contains("\"primordia.ui.market.why." + k + "\""));
        check("nobody in particular is as before", RivalCityRules.GOODS.stream().allMatch(g -> BodyNeeds.ANYBODY.uses(g) == 1 && BodyNeeds.ANYBODY.why(g).isEmpty()
                && Math.abs(CityGoods.rest(land, g, List.of(), BodyNeeds.ANYBODY) - CityGoods.rest(land, g, List.of())) < 1e-9));
    }

    private static void crafts() {
        boolean known = true;
        for (WayOfLife w : WayOfLife.values()) known &= RivalCityRules.GOODS.containsAll(needs(Diet.OMNIVORE, false, false, Dwelling.LAND, w).craft());
        check("what each way of life makes is traded", known);
        BodyNeeds herd = needs(Diet.HERBIVORE, false, false, Dwelling.LAND, WayOfLife.HERD), pack = needs(Diet.CARNIVORE, false, false, Dwelling.LAND, WayOfLife.PACK);
        check("hunters make meat and leather, and grazers neither: they farm", pack.makes(List.of()).containsAll(List.of(BEEF, LEATHER))
                && herd.makes(List.of(LEATHER, BEEF, "minecraft:cod")).stream().noneMatch(g -> g.equals(LEATHER) || BodyNeeds.MEAT.contains(g)) && herd.makes(List.of()).contains(WHEAT));
        check("below the land its home alone says what it makes", needs(Diet.CARNIVORE, false, false, Dwelling.WATER, WayOfLife.PACK).craft().isEmpty());
        check("meat is scarce below", LayerGoods.lacks(Dwelling.WATER).contains(BEEF) && LayerGoods.lacks(Dwelling.UNDERGROUND).contains("minecraft:porkchop"));
    }

    private static void grows() {
        check("every part that grows something is a part, and every good is traded", RealParts.ALL.keySet().containsAll(BodyGood.PARTS.keySet()) && RivalCityRules.GOODS.containsAll(BodyGood.GOODS));
        check("so is every part that covers a body", RealParts.ALL.keySet().containsAll(BodyNeeds.COVERS));
        check("workers bring it in by the head, up to a full load", new BodyGood(WOOL, 2).day(5) == 10 && new BodyGood(WOOL, 3).day(500) == BodyGood.MOST && new BodyGood(WOOL, 1).day(0) == 0);
        Genome plain = PeopleTests.people(7, 0, 3, WildPool.FIRST);
        java.util.function.Function<String[], Optional<BodyGood>> with = ids -> BodyGood.of(plain.withParts(Arrays.stream(ids).map(i -> new dev.primordia.core.genome.PartPlacement(i, 0, 0, null, 1, false, null)).toList()));
        check("as many as the best part's tier, and two parts don't add up", with.apply(new String[]{"primordia:body_fur"}).orElseThrow().equals(new BodyGood(WOOL, 1))
                && with.apply(new String[]{"primordia:body_fur", "primordia:body_fur"}).orElseThrow().each() == 1 && with.apply(new String[]{"primordia:body_fur", "primordia:body_plates_3"}).orElseThrow().equals(new BodyGood(LEATHER, 3))
                && with.apply(new String[]{"primordia:body_plates", "primordia:body_fur"}).orElseThrow().item().equals(WOOL) && with.apply(new String[0]).isEmpty());
        check("it lies in a Worker's pile, and never in a Fighter's", JobPile.pile(Plan.WORKER, Optional.of(new BodyGood(WOOL, 2)), j -> 0).equals(List.of(WOOL, WOOL))
                && JobPile.pile(Plan.FIGHTER, Optional.of(new BodyGood(WOOL, 2)), j -> 0).isEmpty() && JobPile.pile(Plan.WORKER, Optional.of(new BodyGood(WOOL, 5)), j -> 5).size() == JobPile.PILE);
    }

    private static void fear() {
        Stats s = new Stats(14, 0.25, 4, 2, 16, 0.42);
        People.Body hunter = new People.Body(Diet.CARNIVORE, s, Set.of(), true), dread = new People.Body(Diet.CARNIVORE, s, Set.of("primordia:intimidate"), true),
                grazer = new People.Body(Diet.HERBIVORE, s, Set.of(), true);
        check("a hunter pays a little more among plant eaters, and more so if it frightens", KeeperFear.adds(Diet.HERBIVORE, hunter, 0) > 0 && KeeperFear.adds(Diet.HERBIVORE, dread, 0) > KeeperFear.adds(Diet.HERBIVORE, hunter, 0)
                && KeeperFear.adds(Diet.HERBIVORE, dread, -100) <= 0.03 + 1e-9);
        check("nobody else does", KeeperFear.adds(Diet.HERBIVORE, grazer, 0) == 0 && KeeperFear.adds(Diet.CARNIVORE, dread, -100) == 0 && KeeperFear.adds(Diet.OMNIVORE, hunter, 0) == 0);
        check("trust ends it", KeeperFear.adds(Diet.HERBIVORE, hunter, 15) < KeeperFear.adds(Diet.HERBIVORE, hunter, 0) && KeeperFear.adds(Diet.HERBIVORE, hunter, KeeperFear.TRUST) == 0);
    }

    private static void caravans() {
        List<Double> bulk = new ArrayList<>(), speed = new ArrayList<>(), teeth = new ArrayList<>();
        double carries = 0, pace = 0, looks = 0, seen = 0;
        int grow = 0, covered = 0, n = 0;
        java.util.Map<String, Integer> words = new java.util.TreeMap<>();
        for (long world = 1; world <= 20; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 3; i++) {
            Genome g = PeopleTests.people(world, row, i, WildPool.THIRD);
            Stats s = dev.primordia.core.part.StatCalculator.profile(g, RealParts.PARTS).stats();
            bulk.add(s.health() + s.defence());
            speed.add(s.speed());
            teeth.add(s.attack() + s.defence());
            CaravanBody b = CaravanBody.of(g, RealParts.PARTS);
            words.merge(b.word(), 1, Integer::sum);
            carries += b.carries();
            pace += b.pace();
            looks += b.looks();
            seen += b.seen();
            if (BodyGood.of(g).isPresent()) grow++;
            if (BodyNeeds.covered(g)) covered++;
            n++;
        }
        for (var l : List.of(bulk, speed, teeth)) l.sort(null);
        String table = String.format(java.util.Locale.ROOT, "middle bulk %.1f, speed %.3f, teeth %.1f; means: carries %.2f, pace %.2f, looks %.2f, seen %.2f; %.0f%% grow a good, %.0f%% are covered; %s",
                bulk.get(n / 2), speed.get(n / 2), teeth.get(n / 2), carries / n, pace / n, looks / n, seen / n, 100.0 * grow / n, 100.0 * covered / n, words);
        System.out.println("Bodies with caravans: " + table);
        check("over all peoples a caravan is as good as before: " + table, Math.abs(carries / n - 1) < 0.06 && Math.abs(pace / n - 1) < 0.06 && Math.abs(looks / n - 1) < 0.12 && seen / n > 0.75);
        CaravanBody big = CaravanBody.of(new Stats(60, 0.15, 10, 10, 16, 0.42), Set.of()), slight = CaravanBody.of(new Stats(6, 0.4, 1, 0, 16, 0.42), Set.of());
        check("a big body carries more and comes later, a slight one the other way round", big.room(32) > 32 && big.pace() < 1 && slight.room(32) < 32 && slight.pace() > 1 && slight.seen() < 1 && slight.looks() < 1);
        check("a quiet one is missed and a frightening one left alone", CaravanBody.of(new Stats(16, 0.26, 4, 4, 16, 0.42), Set.of("primordia:stealth")).seen() == 0.5
                && CaravanBody.of(new Stats(16, 0.26, 4, 4, 16, 0.42), Set.of("primordia:intimidate")).looks() == 1.3);
        for (String w : List.of("frightening", "quiet", "broad", "swift", "small", "plain")) check("there are words for a " + w + " body", CivTests.LANG.contains("\"primordia.msg.civ.caravan.body." + w + "\""));
    }

    private static void spice() {
        int like = 0, unlike = 0;
        Set<Spice> ever = new HashSet<>();
        for (long day = 0; day < 1000; day++) {
            var wants = SpiceRules.wants(5, "scald", Optional.of(Spice.EMBERPEPPER), day).keySet();
            ever.addAll(wants);
            if (wants.contains(Spice.FROSTCLOVE)) like++;
            if (wants.contains(Spice.MOONSALT)) unlike++;
        }
        check("a hot world's post wants the cold moon's spice more often than a nearer one: " + unlike + " to " + like + " days in 1000", unlike > like && unlike > 500);
        check("but any other now and then", ever.size() == Spice.values().length - 1);
    }
}
