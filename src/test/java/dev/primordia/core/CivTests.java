package dev.primordia.core;

import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.Map;

/** Dependency-free checks for the Civilization stage's rules ({@code core.civ}). Run with {@code ./gradlew civTests}. */
public final class CivTests {
    private static int passed, failed;

    public static void main(String[] args) {
        townChestGoods();
        townGoalTracker();
        townLevelsAndTheBell();
        citySizes();
        cityPlan();
        townBuildings();
        townEffects();
        townStreets();
        claimNodes();
        System.out.println("Civ tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void townChestGoods() {
        check("materials cap is 2 x citizens", TownGoods.dailyCap(Resource.MATERIALS, 20) == 40);
        check("materials cap never under 32, so the first house fits on day one",
                TownGoods.dailyCap(Resource.MATERIALS, 6) == 32 && TownGoods.dailyCap(Resource.MATERIALS, 14) == 32
                        && TownGoods.dailyCap(Resource.MATERIALS, 6) >= dev.primordia.core.civ.TownSteps.FIRST_HOUSE_MATERIALS);
        check("wealth cap is 1 per citizen", TownGoods.dailyCap(Resource.WEALTH, 14) == 14);
        check("the chest makes no food or fuel of its own", TownGoods.dailyCap(Resource.FOOD, 16) == 0 && TownGoods.dailyCap(Resource.FUEL, 16) == 0);
        check("co-op adds 25% per extra player", TownGoods.dailyCap(Resource.WEALTH, 16, 2) == 20 && TownGoods.dailyCap(Resource.WEALTH, 16, 3) == 24);
        check("co-op stops at double", TownGoods.dailyCap(Resource.WEALTH, 16, 5) == 32 && TownGoods.dailyCap(Resource.WEALTH, 16, 8) == 32);
        check("festival food is 120 in tribe food points", TownGoods.FESTIVAL_FOOD == 120);

        var log = new TownGoods.Value(Resource.MATERIALS, 4, 1);
        var emerald = new TownGoods.Value(Resource.WEALTH, 1, TownGoods.EMERALDS_PER_WEALTH);
        check("a stack of 10 logs with room 100 makes 40", TownGoods.convert(log, 10, 100).equals(new TownGoods.Converted(10, 40)));
        check("the last lot may overfill: room 26 takes 7 logs (28)", TownGoods.convert(log, 10, 26).equals(new TownGoods.Converted(7, 28)));
        check("4 emeralds make 1 wealth", TownGoods.convert(emerald, 9, 100).equals(new TownGoods.Converted(8, 2)));
        check("3 emeralds wait", TownGoods.convert(emerald, 3, 100).equals(TownGoods.Converted.NONE));
        check("no room, nothing used", TownGoods.convert(log, 64, 0).equals(TownGoods.Converted.NONE));
        boolean refused;
        try { new TownGoods.Value(Resource.FOOD, 1, 1); refused = false; } catch (IllegalArgumentException e) { refused = true; }
        check("food is not a chest good (it goes to the tribe's store)", refused);

        // 14 citizens, solo: 32 materials at full value (8 logs), then the 14 band at a quarter value: 4 logs make 4,
        // and the last lot overfills it to 16 (16 logs). Then logs wait.
        var in = TownGoods.intake(TownGoods.Ledger.EMPTY, log, 64, 14, 1, 3);
        check("a stack of logs fills the cap, then the quarter band", in.ledger().amount(Resource.MATERIALS) == 32 + 16 && in.itemsUsed() == 8 + 16);
        check("the quarter band is tracked apart from the cap", in.ledger().takenToday(Resource.MATERIALS, 3) == 32
                && in.ledger().overflowToday(Resource.MATERIALS, 3) == 16);
        var again = TownGoods.intake(in.ledger(), log, 64, 14, 1, 3);
        check("past both bands, items wait", again.itemsUsed() == 0);
        var tomorrow = TownGoods.intake(in.ledger(), log, 64, 14, 1, 4);
        check("a new day opens both bands again", tomorrow.ledger().amount(Resource.MATERIALS) == 2 * (32 + 16));
        var gems = TownGoods.intake(TownGoods.Ledger.EMPTY, emerald, 128, 14, 1, 3);
        check("emeralds: 14 wealth, then 14 more at 16 emeralds each is too many for a stack, so 4 more",
                gems.ledger().amount(Resource.WEALTH) == 14 + 4 && gems.itemsUsed() == 56 + 64);

        var l = TownGoods.Ledger.EMPTY.takeIn(Resource.MATERIALS, 30, 3);
        check("taking in counts toward today", l.amount(Resource.MATERIALS) == 30 && l.room(Resource.MATERIALS, 16, 3) == 2);
        check("wealth has its own cap", l.room(Resource.WEALTH, 16, 3) == 16);
        check("a new day resets the intake but keeps the goods", l.room(Resource.MATERIALS, 16, 4) == 32 && l.amount(Resource.MATERIALS) == 30);
        var full = new TownGoods.Ledger(Stockpile.EMPTY.withCap(40).add(Resource.MATERIALS, 38), 5, 0, 0);
        check("the store's cap limits the room too", full.room(Resource.MATERIALS, 100, 5) == 2);
        var spent = l.spend(Map.of(Resource.MATERIALS, 20L));
        check("spending takes all of a cost", spent.amount(Resource.MATERIALS) == 10);
        check("a cost that is short takes nothing", l.spend(Map.of(Resource.WEALTH, 99L)) == l);

        // A farm feeding the chest all day: the bands hold no matter how much arrives.
        var farm = TownGoods.Ledger.EMPTY;
        for (int i = 0; i < 1000; i++) farm = TownGoods.intake(farm, log, 64, 16, 1, 7).ledger();
        check("an automatic farm gives no more than one day's cap plus the quarter band", farm.amount(Resource.MATERIALS) <= 32 + 3 + 16);
    }

    static void townGoalTracker() {
        var fresh = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 0, 0, 28));
        check("a new town's goal is to fill the Town Chest", fresh.size() == 1 && fresh.get(0).need() == dev.primordia.core.civ.TownSteps.FIRST_HOUSE_MATERIALS);
        var hungry = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(true, 14, 0, 0, 28));
        check("hunger comes first, and only one goal shows", hungry.size() == 1 && hungry.get(0).text().startsWith("Feed"));
        var stocked = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 10, 28));
        check("with the house paid for, fill today's intake", stocked.size() == 1 && stocked.get(0).have() == 10 && stocked.get(0).need() == 28);
        var unrung = dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 10, 28, 0));
        check("with the house paid for, a level 0 town rings the bell next", unrung.size() == 1 && unrung.get(0).text().startsWith("Ring"));
        check("nothing to nag about once today's intake is full",
                dev.primordia.core.civ.TownSteps.goals(new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 28, 28)).isEmpty());
    }

    static void townLevelsAndTheBell() {
        check("five levels, wood to diamond", dev.primordia.core.civ.TownLevel.costOf(1).get().tier().equals("wood")
                && dev.primordia.core.civ.TownLevel.costOf(5).get().tier().equals("diamond") && dev.primordia.core.civ.TownLevel.costOf(6).isEmpty());
        var c2 = dev.primordia.core.civ.TownLevel.next(1).get();
        check("level 2 is the copper age: 16 copper ingots", c2.level() == 2 && c2.item().equals("minecraft:copper_ingot") && c2.itemCount() == 16);
        var enough = new dev.primordia.core.civ.TownLevel.Have(16, 999, 999);
        var poor = new dev.primordia.core.civ.TownLevel.Have(16, 10, 999);
        check("the bell rings with everything carried and stocked", dev.primordia.core.civ.TownLevel.canRing(0, enough));
        check("short of materials, it doesn't", !dev.primordia.core.civ.TownLevel.canRing(0, poor)
                && dev.primordia.core.civ.TownLevel.needs(0, poor).stream().filter(n -> !n.met()).count() == 1);
        check("no wealth line where a level costs none", dev.primordia.core.civ.TownLevel.needs(0, enough).size() == 2);
        check("the top level can't ring", !dev.primordia.core.civ.TownLevel.canRing(5, enough) && dev.primordia.core.civ.TownLevel.needs(5, enough).isEmpty());
        check("item names read well", dev.primordia.core.civ.TownLevel.itemName("#minecraft:logs").equals("logs")
                && dev.primordia.core.civ.TownLevel.itemName("minecraft:copper_ingot").equals("copper ingots")
                && dev.primordia.core.civ.TownLevel.itemName("minecraft:redstone").equals("redstone dust"));
        check("a town record keeps its level in range", new dev.primordia.core.civ.Town(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(),
                "T", new dev.primordia.core.civ.Town.Hall("o", 0, 0, 0), null, 14, 0, 9).level() == 5);
    }

    static void citySizes() {
        var founded = new dev.primordia.core.civ.CitySize.State(0, 14, 0, 0);
        check("a founded town is a village", dev.primordia.core.civ.CitySize.of(founded) == dev.primordia.core.civ.CitySize.VILLAGE);
        check("a town needs level 2, 24 citizens and 3 districts",
                dev.primordia.core.civ.CitySize.of(new dev.primordia.core.civ.CitySize.State(2, 24, 3, 0)) == dev.primordia.core.civ.CitySize.TOWN
                        && dev.primordia.core.civ.CitySize.of(new dev.primordia.core.civ.CitySize.State(2, 23, 3, 0)) == dev.primordia.core.civ.CitySize.VILLAGE);
        check("a city needs level 4, 40 citizens, 4 districts and a landmark",
                dev.primordia.core.civ.CitySize.of(new dev.primordia.core.civ.CitySize.State(4, 40, 4, 1)) == dev.primordia.core.civ.CitySize.CITY
                        && dev.primordia.core.civ.CitySize.of(new dev.primordia.core.civ.CitySize.State(5, 40, 4, 0)) == dev.primordia.core.civ.CitySize.TOWN);
        check("a village lists what a town needs", dev.primordia.core.civ.CitySize.TOWN.blockers(founded).size() == 3);
    }

    static void cityPlan() {
        check("the Hall stands in the plaza", dev.primordia.core.civ.CityPlan.partAt(0, 0, 2) == dev.primordia.core.civ.CityPlan.Part.PLAZA
                && dev.primordia.core.civ.CityPlan.partAt(4, -4, 2) == dev.primordia.core.civ.CityPlan.Part.PLAZA);
        check("avenues run out along the axes", dev.primordia.core.civ.CityPlan.partAt(1, 20, 3) == dev.primordia.core.civ.CityPlan.Part.AVENUE
                && dev.primordia.core.civ.CityPlan.partAt(-20, 0, 3) == dev.primordia.core.civ.CityPlan.Part.AVENUE);
        check("a side street every 6 blocks", dev.primordia.core.civ.CityPlan.partAt(5, 8, 2) == dev.primordia.core.civ.CityPlan.Part.STREET
                && dev.primordia.core.civ.CityPlan.partAt(11, 8, 2) == dev.primordia.core.civ.CityPlan.Part.STREET);
        var first = dev.primordia.core.civ.CityPlan.plotAt(6, 6, 2);
        check("the first plot starts just past the first street", first.isPresent() && first.get().ex() == 0 && first.get().ez() == 0
                && first.get().quarter() == dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST);
        check("plots are 5x5", dev.primordia.core.civ.CityPlan.plotAt(10, 10, 2).equals(first) && dev.primordia.core.civ.CityPlan.plotAt(12, 10, 2).get().ex() == 1);
        check("quarters are the districts", dev.primordia.core.civ.CityPlan.plotAt(-8, -8, 2).get().quarter() == dev.primordia.core.civ.CityPlan.Quarter.NORTH_WEST);
        check("a village's grid ends at 2 rings", dev.primordia.core.civ.CityPlan.plotAt(18, 8, 2).isEmpty()
                && dev.primordia.core.civ.CityPlan.plotAt(18, 8, 3).isPresent());
        check("16, 36 and 64 plots", dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.VILLAGE.rings).size() == 16
                && dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.TOWN.rings).size() == 36
                && dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.CITY.rings).size() == 64);
        boolean cornersMatch = true;
        for (var plot : dev.primordia.core.civ.CityPlan.plots(3))
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
                cornersMatch &= dev.primordia.core.civ.CityPlan.plotAt(plot.minX() + x, plot.minZ() + z, 3).equals(java.util.Optional.of(plot));
        check("every plot's 25 blocks map back to it", cornersMatch);
        check("plots have neighbours in their quarter", first.get().neighbours(2).size() == 2);
    }

    static void townBuildings() {
        var house = dev.primordia.core.civ.TownBuilding.HOUSE;
        var plot = dev.primordia.core.civ.CityPlan.plotAt(6, 6, 2);
        var none = java.util.List.<dev.primordia.core.civ.TownBuilding.Placed>of();
        check("a house costs 30 materials, so the first day's cap pays for it", house.materials == 30 && house.wealth == 0
                && house.materials <= TownGoods.MIN_MATERIALS);
        check("blueprint ids are primordia:town_<id>", house.blueprint().equals("primordia:town_house")
                && dev.primordia.core.civ.TownBuilding.byId("temple").orElseThrow() == dev.primordia.core.civ.TownBuilding.TEMPLE);
        check("cycling wraps both ways", dev.primordia.core.civ.TownBuilding.TEMPLE.next(1) == house && house.next(-1) == dev.primordia.core.civ.TownBuilding.TEMPLE);
        check("a paid house on a free plot is allowed", dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, none, 30, 0).isEmpty());
        check("no plot (a street or the plaza) is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, java.util.Optional.empty(), 2, none, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.NO_PLOT);
        var far = dev.primordia.core.civ.CityPlan.plotAt(18, 8, 3);
        check("a plot past the village's rings is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, far, 2, none, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.OUTSIDE_GRID
                        && dev.primordia.core.civ.TownBuilding.refusal(house, far, 3, none, 99, 99).isEmpty());
        var taken = java.util.List.of(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.GRANARY, plot.orElseThrow(), java.util.UUID.randomUUID(), false));
        check("a plot with a building is taken",
                dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, taken, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.TAKEN);
        check("short of materials or wealth is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, none, 29, 0).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.SHORT
                        && dev.primordia.core.civ.TownBuilding.refusal(dev.primordia.core.civ.TownBuilding.MARKET, plot, 2, none, 99, 9).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.SHORT);
        check("finishing keeps the plot and order", taken.get(0).finished().done() && taken.get(0).finished().plot().equals(plot.get()));
    }

    static void townEffects() {
        dev.primordia.core.civ.CityPlan.Plot a = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 0, 0);
        dev.primordia.core.civ.CityPlan.Plot b = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 0);
        dev.primordia.core.civ.CityPlan.Plot c = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_WEST, 0, 0);
        var house = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, a, java.util.UUID.randomUUID(), true);
        var granaryUp = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.GRANARY, c, java.util.UUID.randomUUID(), false);
        var list = java.util.List.of(house, granaryUp);
        check("a finished house adds 4 citizens", dev.primordia.core.civ.TownEffects.extraCitizens(list) == 4);
        check("a granary still going up does nothing", dev.primordia.core.civ.TownEffects.foodCap(300, list) == 300);
        check("a finished granary doubles the food store", dev.primordia.core.civ.TownEffects.foodCap(300, java.util.List.of(house, granaryUp.finished())) == 600);
        check("the first building names its quarter",
                dev.primordia.core.civ.TownEffects.districts(list).get(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST) == dev.primordia.core.civ.TownBuilding.District.HEARTH
                        && dev.primordia.core.civ.TownEffects.districts(list).size() == 2);
        check("only districts with a finished building count for the size gate", dev.primordia.core.civ.TownEffects.namedDistricts(list) == 1);
        var temple = dev.primordia.core.civ.TownEffects.links(list, b, dev.primordia.core.civ.TownBuilding.TEMPLE, 2);
        check("a temple next to a home: +1 cheer", temple.size() == 1 && temple.get(0).cheer() == 1);
        var noisy = dev.primordia.core.civ.TownEffects.links(java.util.List.of(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKSHOP, a, java.util.UUID.randomUUID(), true)),
                b, dev.primordia.core.civ.TownBuilding.HOUSE, 2);
        check("a home next to the Workshop, in the Works district: -2", noisy.stream().mapToInt(dev.primordia.core.civ.TownEffects.Link::cheer).sum() == -2);
        var withTemple = java.util.List.of(house, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.TEMPLE, b, java.util.UUID.randomUUID(), true));
        check("cheer sums the finished buildings' links", dev.primordia.core.civ.TownEffects.cheer(withTemple, 2) == 1);
        check("the tribe's cap is unchanged without houses", dev.primordia.core.tribe.TribeRules.populationCap(2, 14) == 14
                && dev.primordia.core.tribe.TribeRules.populationCap(0, 14) == 6);
        check("houses lift the cap above 14, on top of the dens", dev.primordia.core.tribe.TribeRules.populationCap(2, 22) == 22
                && dev.primordia.core.tribe.TribeRules.populationCap(1, 18) == 14);
        check("a lower max still clamps", dev.primordia.core.tribe.TribeRules.populationCap(2, 8) == 8);
    }

    static void townStreets() {
        var cells = dev.primordia.core.civ.TownStreets.cells(2);
        check("streets start next to the plaza", Math.max(Math.abs(cells.get(0)[0]), Math.abs(cells.get(0)[1])) == dev.primordia.core.civ.CityPlan.PLAZA + 1);
        boolean allRoads = true;
        for (int[] c : cells) {
            var part = dev.primordia.core.civ.CityPlan.partAt(c[0], c[1], 2);
            allRoads &= part == dev.primordia.core.civ.CityPlan.Part.AVENUE || part == dev.primordia.core.civ.CityPlan.Part.STREET;
        }
        check("only avenues and streets are laid", allRoads && !cells.isEmpty());
        check("a city has more street than a village", dev.primordia.core.civ.TownStreets.cells(4).size() > cells.size());
        check("dirt, gravel, stone", dev.primordia.core.civ.TownStreets.block(dev.primordia.core.civ.TownStreets.tier(dev.primordia.core.civ.CitySize.VILLAGE)).equals("minecraft:dirt_path")
                && dev.primordia.core.civ.TownStreets.block(dev.primordia.core.civ.TownStreets.tier(dev.primordia.core.civ.CitySize.CITY)).equals("minecraft:stone_bricks"));
        check("grass becomes a street", dev.primordia.core.civ.TownStreets.replaces("minecraft:grass_block", 0));
        check("a path is upgraded, never downgraded", dev.primordia.core.civ.TownStreets.replaces("minecraft:dirt_path", 1)
                && !dev.primordia.core.civ.TownStreets.replaces("minecraft:gravel", 0));
        check("a player's planks are left alone", !dev.primordia.core.civ.TownStreets.replaces("minecraft:oak_planks", 2));
    }

    static void claimNodes() {
        var N = dev.primordia.core.civ.ClaimNodes.Kind.ORE_CAVE;
        check("post cap is 2 + citizens / 4", dev.primordia.core.civ.ClaimNodes.cap(0) == 2 && dev.primordia.core.civ.ClaimNodes.cap(14) == 5
                && dev.primordia.core.civ.ClaimNodes.cap(40) == 12);
        check("a node near the Hall gives its full 4", dev.primordia.core.civ.ClaimNodes.dailyYield(N, 100) == 4 && dev.primordia.core.civ.ClaimNodes.dailyYield(N, 256) == 4);
        check("a quarter less per 256 blocks past 256", dev.primordia.core.civ.ClaimNodes.dailyYield(N, 300) == 3 && dev.primordia.core.civ.ClaimNodes.dailyYield(N, 600) == 2);
        check("never below 1", dev.primordia.core.civ.ClaimNodes.dailyYield(N, 5000) == 1
                && dev.primordia.core.civ.ClaimNodes.dailyYield(dev.primordia.core.civ.ClaimNodes.Kind.COAST, 600) == 1);
        check("ore underground makes a cave", dev.primordia.core.civ.ClaimNodes.classify(new dev.primordia.core.civ.ClaimNodes.Survey(12, 0, 0, false, false)).orElseThrow() == N);
        check("a field makes farmland", dev.primordia.core.civ.ClaimNodes.classify(new dev.primordia.core.civ.ClaimNodes.Survey(3, 20, 0, false, false)).orElseThrow() == dev.primordia.core.civ.ClaimNodes.Kind.FARMLAND);
        check("water on a beach is a coast, in a river a crossing",
                dev.primordia.core.civ.ClaimNodes.classify(new dev.primordia.core.civ.ClaimNodes.Survey(0, 0, 30, false, true)).orElseThrow() == dev.primordia.core.civ.ClaimNodes.Kind.COAST
                        && dev.primordia.core.civ.ClaimNodes.classify(new dev.primordia.core.civ.ClaimNodes.Survey(0, 0, 30, true, false)).orElseThrow() == dev.primordia.core.civ.ClaimNodes.Kind.CROSSING);
        check("a plain field of grass is no node", dev.primordia.core.civ.ClaimNodes.classify(new dev.primordia.core.civ.ClaimNodes.Survey(2, 4, 30, false, false)).isEmpty());
        var id = java.util.UUID.randomUUID();
        var post = new dev.primordia.core.civ.ClaimNodes.Post(id, "minecraft:overworld", 300, 64, 0, N, 0, true);
        check("a post fades after 5 online days unvisited", !post.faded(4) && post.faded(5) && !post.visited(3).faded(7));
        var own = java.util.List.of(post, new dev.primordia.core.civ.ClaimNodes.Post(java.util.UUID.randomUUID(), "minecraft:overworld", 0, 64, 300, dev.primordia.core.civ.ClaimNodes.Kind.FARMLAND, 0, true));
        check("at the cap a new post is refused", dev.primordia.core.civ.ClaimNodes.refusal(own, own, 0, 0, "minecraft:overworld", 1000, 1000).orElseThrow() == dev.primordia.core.civ.ClaimNodes.Refusal.AT_CAP);
        check("faded posts don't count toward the cap", dev.primordia.core.civ.ClaimNodes.refusal(own, own, 9, 0, "minecraft:overworld", 1000, 1000).isEmpty());
        check("posts keep 48 blocks apart, per dimension", dev.primordia.core.civ.ClaimNodes.refusal(java.util.List.of(), own, 0, 14, "minecraft:overworld", 320, 20).orElseThrow() == dev.primordia.core.civ.ClaimNodes.Refusal.TOO_CLOSE
                && dev.primordia.core.civ.ClaimNodes.refusal(java.util.List.of(), own, 0, 14, "minecraft:the_nether", 320, 20).isEmpty());
        var day = dev.primordia.core.civ.ClaimNodes.day(own, 0, 0, 0);
        check("a day: each good from its node, 1 wealth upkeep a post", day.yields().get(dev.primordia.core.sim.Resource.MATERIALS) == 3
                && day.yields().get(dev.primordia.core.sim.Resource.FOOD) == 3 && day.upkeep() == 2);
        check("faded posts give and cost nothing", dev.primordia.core.civ.ClaimNodes.day(own, 9, 0, 0).upkeep() == 0
                && dev.primordia.core.civ.ClaimNodes.day(own, 9, 0, 0).yields().isEmpty());
        var l = TownGoods.Ledger.EMPTY.receive(dev.primordia.core.sim.Resource.MATERIALS, 7);
        check("node goods skip the chest's daily intake", l.amount(dev.primordia.core.sim.Resource.MATERIALS) == 7 && l.takenToday(dev.primordia.core.sim.Resource.MATERIALS, 0) == 0);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
