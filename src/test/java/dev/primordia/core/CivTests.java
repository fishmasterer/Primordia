package dev.primordia.core;

import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.civ.TownSteps;
import dev.primordia.core.civ.CivGuide;
import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.civ.TownGardens;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.folk.Comfort;
import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.civ.folk.Skill;
import dev.primordia.core.civ.folk.Trade;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.CivilizationRules;
import dev.primordia.core.civ.rival.CityPlans;
import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.LevelTuning;
import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.LookTuning;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.BargainTuning;
import dev.primordia.core.civ.rival.CityBargain;
import dev.primordia.core.civ.rival.CityWorth;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.DemandTuning;
import dev.primordia.core.civ.rival.CityOffers;
import dev.primordia.core.civ.rival.OfferTuning;
import dev.primordia.core.civ.rival.*;
import dev.primordia.core.civ.rival.atlas.Ground;
import dev.primordia.core.civ.rival.atlas.Lens;
import dev.primordia.core.civ.rival.atlas.Models;
import dev.primordia.core.civ.rival.atlas.Realm;
import dev.primordia.core.civ.rival.atlas.Site;
import dev.primordia.core.civ.rival.atlas.Way;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import dev.primordia.core.civ.war.AssaultEnd;
import dev.primordia.core.civ.war.AssaultLanes;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.Larder;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.war.CityDefence;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.civ.war.DawnRaidRules;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.TroopTree;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.LordSiegeRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.TownRaidRules;
import dev.primordia.core.civ.rival.RivalActRules;
import dev.primordia.core.civ.rival.GovernorRules;
import dev.primordia.core.civ.CitySize;

import java.util.List;
import java.util.Set;
import java.util.Map;

/** Dependency-free checks for the Civilization stage's rules ({@code core.civ}). Run with {@code ./gradlew civTests}. */
public final class CivTests {
    private static int passed, failed;

    /** A building put up by hand counts as a town building when it has its work block, a door and a roof. */
    private static void handBuilt() {
        // A 5 x 5 box of walls, 3 high, on a 7 x 7 plot, with a bed (work block) and a door; the roof comes and goes.
        java.util.function.Function<boolean[], dev.primordia.core.civ.HandBuilt.Look> house = f -> (x, y, z) -> {
            boolean roof = f[0], door = f[1], work = f[2];
            if (x < 1 || x > 5 || z < 1 || z > 5 || y > 3) return dev.primordia.core.civ.HandBuilt.Cell.OPEN;
            if (y == 3) return roof ? dev.primordia.core.civ.HandBuilt.Cell.SOLID : dev.primordia.core.civ.HandBuilt.Cell.OPEN;
            boolean wall = x == 1 || x == 5 || z == 1 || z == 5;
            if (wall && x == 3 && z == 1 && y < 2) return door ? dev.primordia.core.civ.HandBuilt.Cell.DOOR : dev.primordia.core.civ.HandBuilt.Cell.SOLID;
            if (wall) return dev.primordia.core.civ.HandBuilt.Cell.SOLID;
            if (work && x == 3 && z == 3 && y == 0) return dev.primordia.core.civ.HandBuilt.Cell.WORK;
            return dev.primordia.core.civ.HandBuilt.Cell.OPEN;
        };
        var H = TownBuilding.HOUSE;
        check("a roofed box with a door and a bed is a House", dev.primordia.core.civ.HandBuilt.missing(H, 7, 24, 60, house.apply(new boolean[]{true, true, true})).isEmpty());
        check("without its bed it is no House", dev.primordia.core.civ.HandBuilt.missing(H, 7, 24, 60, house.apply(new boolean[]{true, true, false}))
                .equals(java.util.Optional.of(dev.primordia.core.civ.HandBuilt.Missing.WORK)));
        check("without a door it is no House", dev.primordia.core.civ.HandBuilt.missing(H, 7, 24, 60, house.apply(new boolean[]{true, false, true}))
                .equals(java.util.Optional.of(dev.primordia.core.civ.HandBuilt.Missing.DOOR)));
        check("without a roof it is no House", dev.primordia.core.civ.HandBuilt.missing(H, 7, 24, 60, house.apply(new boolean[]{false, true, true}))
                .equals(java.util.Optional.of(dev.primordia.core.civ.HandBuilt.Missing.ROOF)));
        check("too few blocks is no House", dev.primordia.core.civ.HandBuilt.missing(H, 7, 24, 0, house.apply(new boolean[]{true, true, true}))
                .equals(java.util.Optional.of(dev.primordia.core.civ.HandBuilt.Missing.SMALL)));
        check("the roof covers the nine spots inside", dev.primordia.core.civ.HandBuilt.roofed(7, 24, house.apply(new boolean[]{true, true, true})) == 9);
        check("a civic object needs neither roof nor door", dev.primordia.core.civ.HandBuilt.missing(TownBuilding.FOUNTAIN, 7, 24, 3, house.apply(new boolean[]{false, false, true})).isEmpty());
        check("the Unity Spire is never hand-built", dev.primordia.core.civ.HandBuilt.missing(TownBuilding.SPIRE, 7, 24, 999, house.apply(new boolean[]{true, true, true}))
                .equals(java.util.Optional.of(dev.primordia.core.civ.HandBuilt.Missing.SPIRE)));
    }

    /** A hand-built building copied as a town's plan comes out the same wherever it is put. */
    private static void ownPlans() {
        for (int size : new int[]{CityPlan.PLOT, CityGrid.WARD}) {
            // An L of planks two high with a stair facing the front, a door left open and a roof over the L's corner.
            java.util.Map<String, String> want = new java.util.HashMap<>();
            for (int i = 0; i < size; i++) for (int y = 0; y < 2; y++) {
                want.put(i + "," + y + ",0", "minecraft:oak_planks");
                want.put("0," + y + "," + i, "minecraft:oak_planks");
            }
            want.put("2,0,0", "minecraft:oak_door[facing=north,half=lower,hinge=left,open=true,powered=false]");
            want.put("2,1,0", "minecraft:oak_door[facing=north,half=upper,hinge=left,open=true,powered=false]");
            want.put("1,0,1", "minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]");
            want.put("1,3,1", "minecraft:oak_slab[type=bottom,waterlogged=false]");
            var plan = dev.primordia.core.civ.OwnPlan.copy("Test", size, 0, 24, (x, y, z) -> want.getOrDefault(x + "," + y + "," + z, "minecraft:air")).orElseThrow();
            var bp = plan.blueprint();
            check("a copied " + size + " plan: rooms are cleared, the garden isn't, and the door is shut", bp.sizeY() == 4
                    && bp.cells().stream().filter(dev.primordia.core.work.Blueprint.Placement::isAir).count() == 2
                    && bp.cells().stream().anyMatch(c -> c.block().equals("minecraft:oak_door[facing=north,half=lower,hinge=left]"))
                    && bp.cells().stream().anyMatch(c -> c.block().equals("minecraft:oak_stairs[facing=east,half=bottom]")));
            boolean same = true;
            for (int t = 0; t < 4; t++) {
                // Put it up turned, copy that from a plot facing the same way: the very same plan.
                java.util.Map<String, String> world = new java.util.HashMap<>();
                int[] mid = dev.primordia.core.civ.OwnPlan.middle(size, t);
                for (var c : bp.buildOrder(t)) {
                    int x = c.x() + mid[0], z = c.z() + mid[1];
                    same &= x >= 0 && z >= 0 && x < size && z < size;
                    world.put(x + "," + c.y() + "," + z, c.block());
                }
                var again = dev.primordia.core.civ.OwnPlan.copy("Test", size, t, 20, (x, y, z) -> world.getOrDefault(x + "," + y + "," + z, "minecraft:air")).orElseThrow();
                same &= again.blueprint().cost().equals(bp.cost()) && new java.util.HashSet<>(again.blueprint().cells()).containsAll(bp.cells().stream().filter(c -> !c.isAir()).toList());
            }
            check("it stays on its " + size + " block plot turned any way, and copies back the same", same);
            check("the same blocks give the same id, levels work on it", plan.id().equals(new dev.primordia.core.civ.OwnPlan("Test", size, plan.palette(), plan.layers()).id())
                    && BuildingLevels.levelOf(BuildingLevels.id(plan.id(), 2)) == 2 && BuildingLevels.baseOf(BuildingLevels.id(plan.id(), 2)).equals(plan.id()));
        }
        check("an empty plot has nothing to copy", dev.primordia.core.civ.OwnPlan.copy("", 7, 0, 3, (x, y, z) -> "minecraft:air").isEmpty());
        check("the Spire keeps its shape", !dev.primordia.core.civ.OwnPlan.may(TownBuilding.SPIRE) && dev.primordia.core.civ.OwnPlan.may(TownBuilding.HOUSE));
        check("a standing sign turns with its building", dev.primordia.core.work.Blueprint.turnStates("minecraft:oak_sign[rotation=14]", 1).equals("minecraft:oak_sign[rotation=2]"));
    }

    /** Rival vehicles on the road between two cities. */
    private static void roadParties() {
        var way = dev.primordia.core.civ.rival.RoadParties.Way.of(0, 0, 30, 270, 360, 70);
        check("The way runs from one city's edge to the other's: " + way.length(), Math.abs(way.length() - 350) < 1e-6);
        check("350 blocks at 3.5 a second take 100 seconds: " + way.ticks(), way.ticks() == 2000);
        check("It begins and ends at the edges", Math.hypot(way.at(0).x(), way.at(0).z()) - 30 < 1e-6 && Math.abs(Math.hypot(270 - way.at(9999).x(), 360 - way.at(9999).z()) - 70) < 1e-6);
        long wait = dev.primordia.core.civ.rival.RoadParties.WAIT;
        check("A trader is halfway at half the time", way.shuttle(1000).equals(way.at(175)));
        check("It waits in the city", way.shuttle(2000) == null && way.shuttle(2000 + wait - 1) == null);
        var back = way.shuttle(2000 + wait + 500);
        check("Then comes back, facing the other way", back.x() == way.at(262.5).x() && back.dx() == -way.dx());
        check("And sets out again", way.shuttle(2 * (2000 + wait) + 1000).equals(way.shuttle(1000)) && way.shuttle(1000 - 2 * (2000 + wait)).equals(way.shuttle(1000)));
        var id = new java.util.UUID(3, 9);
        long at = dev.primordia.core.civ.rival.RoadParties.leaves(id, 5, 100_000);
        check("Raiders leave soon after dawn, at one time", at >= 100_000 && at < 100_000 + dev.primordia.core.civ.rival.RoadParties.SETS_OUT && at == dev.primordia.core.civ.rival.RoadParties.leaves(id, 5, 100_000));
        var none = dev.primordia.core.civ.rival.RoadParties.Way.of(5, 5, 30, 5, 5, 30);
        check("Two cities in one place have no way between them", none.length() == 0 && none.at(10).x() == 5);
        for (var kind : dev.primordia.core.civ.rival.RoadParties.Kind.values()) {
            var d = dev.primordia.core.civ.rival.RoadParties.design(kind);
            for (var g : new dev.primordia.core.civ.vehicle.VehicleRules.Ground[]{dev.primordia.core.civ.vehicle.VehicleRules.Ground.ROAD, dev.primordia.core.civ.vehicle.VehicleRules.Ground.ROUGH})
                check(kind + " keeps up on " + g, dev.primordia.core.civ.vehicle.VehicleRules.speedOn(d, g) > dev.primordia.core.civ.rival.RoadParties.SPEED);
            var painted = dev.primordia.core.civ.rival.RoadParties.design(kind, 0x123456);
            check(kind + " flies its city's colour, and is no faster or stronger for it", painted.looks().paint() == 0x123456 && !painted.looks().trims().isEmpty()
                    && dev.primordia.core.civ.vehicle.VehicleRules.stats(painted).equals(dev.primordia.core.civ.vehicle.VehicleRules.stats(d)));
            check(kind + " can be driven by anyone, two aboard", dev.primordia.core.civ.vehicle.VehicleRules.canDrive(d, 0.5) && dev.primordia.core.civ.vehicle.VehicleRules.stats(d).seats() >= 2);
        }
    }

    public static void main(String[] args) {
        AnthemTests.run();
        CityMissionTests.run();
        HeroTests.run();
        TechniqueTests.run();
        CaravanTests.run();
        RoamTests.run();
        RoadNetTests.run();
        VillageTests.run();
        TownNameTests.run();
        TownGroundTests.run();
        SiegeBodyTests.run();
        WarTests.run();
        MachineTests.run();
        CarryTests.run();
        MarchTests.run();
        PactTests.run();
        ChainTests.run();
        PeopleTests.run();
        ScoutTests.run();
        TradePactTests.run();
        hallGate();
        ownPlans();
        handBuilt();
        roadParties();
        SceneTests.run();
        townsfolk();
        townChestGoods();
        townRoles();
        townDiplomacy();
        playerTrade();
        freeCities();
        cityContest();
        townWar();
        playerSieges();
        townGoalTracker();
        civGuide();
        firstCityLessons();
        townLevelsAndTheBell();
        systemsComeOneAtATime();
        citySizes();
        cityPlan();
        townBuildings();
        townEffects();
        playhouseWorksAndCivicObjects();
        townStreets();
        siteSurvey();
        claimNodes();
        wellsprings();
        spiceRoots();
        workingWellsprings();
        rivalAims();
        civilizations();
        cityWays();
        tribeThanks();
        rivalCities();
        rivalCityLayout();
        atlasView();
        citySheet();
        garrisons();
        voices();
        atlasLand();
        tradeRoute();
        cityPrices();
        cityGoods();
        cityPrice();
        cityDealings();
        cityOffers();
        cityDemands();
        cityBargain();
        cityWorth();
        chiefFavours();
        tradeContracts();
        guardRules();
        siegeRules();
        assaultRules();
        assaultLanes();
        assaultEnd();
        assaultHearts();
        lordSieges();
        campWork();
        squads();
        marches();
        captives();
        loot();
        rivalArmies();
        wounds();
        townRaidRules();
        rivalActRules();
        rivalGrowth();
        dealtRing();
        rivalMoves();
        governorRules();
        signalRules();
        charterRules();
        spireRules();
        skyfallRules();
        whistleRules();
        jobBoardRules();
        robberyRules();
        caravanRules();
        cityGrid();
        cityKits();
        cityBuilder();
        castles();
        cityWards();
        livingCities();
        roads();
        shaping();
        System.out.println("Civ tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tribeThanks() {
        var K = dev.primordia.core.tribe.TribeThanks.Kind.CHAMPION;
        check("tribe thanks: rare, and only from a tribe that was saved", !dev.primordia.core.tribe.TribeThanks.due(0, -100, 10, 0, 0.0)
                && dev.primordia.core.tribe.TribeThanks.due(1, 4, 10, 0, 0.2) && !dev.primordia.core.tribe.TribeThanks.due(1, 5, 10, 0, 0.2)
                && !dev.primordia.core.tribe.TribeThanks.due(1, 4, 10, 0, 0.3) && !dev.primordia.core.tribe.TribeThanks.due(1, 4, 10, 2, 0.0));
        check("tribe thanks: a champion only after two saves, some of the time", dev.primordia.core.tribe.TribeThanks.kind(1, 0.0) != K
                && dev.primordia.core.tribe.TribeThanks.kind(2, 0.1) == K && dev.primordia.core.tribe.TribeThanks.kind(2, 0.5) != K);
        java.util.Set<dev.primordia.core.tribe.TribeThanks.Kind> seen = new java.util.HashSet<>();
        for (int i = 0; i < 100; i++) seen.add(dev.primordia.core.tribe.TribeThanks.kind(3, i / 100.0));
        check("tribe thanks: every kind of offer is sent", seen.size() == 4);
        check("tribe thanks: more saves, a bigger gift, up to four", dev.primordia.core.tribe.TribeThanks.amount(dev.primordia.core.tribe.TribeThanks.Kind.MATERIALS, 1) == 24
                && dev.primordia.core.tribe.TribeThanks.amount(dev.primordia.core.tribe.TribeThanks.Kind.MONEY, 4) == 500
                && dev.primordia.core.tribe.TribeThanks.amount(dev.primordia.core.tribe.TribeThanks.Kind.MONEY, 9) == 500);
        var o = dev.primordia.core.tribe.TribeThanks.offer(java.util.UUID.randomUUID(), "Reedfolk", 1, 10, 0.0);
        check("tribe thanks: an offer waits five days", !o.expired(14) && o.expired(15) && o.daysLeft(12) == 3 && o.title().contains("Reedfolk"));
    }

    static void cityWays() {
        var pay = dev.primordia.core.civ.rival.RivalCityRules.tribute(HeldKind.JOINED, 2, 10, 0);
        long m = pay.get(Resource.MATERIALS);
        var merchant = dev.primordia.core.civ.rival.CityWays.tribute(pay, RivalTrait.MERCHANT);
        var builder = dev.primordia.core.civ.rival.CityWays.tribute(pay, RivalTrait.BUILDER);
        check("city ways: a Merchant city sends a quarter more money, and the usual materials", merchant.equals(pay)
                && dev.primordia.core.civ.TownIncome.ways(true, false) == 1.25 && dev.primordia.core.civ.TownIncome.ways(false, false) == 1);
        check("city ways: a Builder city sends half again the materials", builder.get(Resource.MATERIALS) == m + m / 2);
        check("city ways: a Hermit city sends only its tribute", dev.primordia.core.civ.rival.CityWays.tribute(pay, RivalTrait.HERMIT).equals(pay));
        check("city ways: Devout peace, Martial walls", dev.primordia.core.civ.rival.CityWays.peace(RivalTrait.DEVOUT) == 2
                && dev.primordia.core.civ.rival.CityWays.peace(RivalTrait.MARTIAL) == 0 && dev.primordia.core.civ.rival.CityWays.defends(RivalTrait.MARTIAL)
                && !dev.primordia.core.civ.rival.CityWays.defends(RivalTrait.DEVOUT) && !dev.primordia.core.civ.rival.CityWays.defends(null));
        java.util.function.Function<Object[], java.util.Optional<dev.primordia.core.civ.rival.CityWays.Refusal>> ask = a ->
                dev.primordia.core.civ.rival.CityWays.refusal((java.util.Optional<HeldKind>) a[0], (boolean) a[1], (boolean) a[2], RivalTrait.BUILDER,
                        (RivalTrait) a[3], (boolean) a[4], (boolean) a[5], (long) a[6], (int) a[7], (long) a[8], 2);
        var joined = java.util.Optional.of(HeldKind.JOINED);
        check("city ways: a held, governed, rested city changes for 800 credits at level 2",
                ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, false, 99L, 60, 800L}).isEmpty());
        check("city ways: not a city you don't hold, nor one whose seat is another town's", ask.apply(new Object[]{java.util.Optional.<HeldKind>empty(), true, true,
                RivalTrait.MERCHANT, true, false, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.NOT_HELD
                && ask.apply(new Object[]{joined, false, true, RivalTrait.MERCHANT, true, false, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.SEAT);
        check("city ways: only the leader, never to Hermit, never to the same", ask.apply(new Object[]{joined, true, false, RivalTrait.MERCHANT, true, false, 99L, 60, 800L}).get()
                == dev.primordia.core.civ.rival.CityWays.Refusal.ROLE
                && ask.apply(new Object[]{joined, true, true, RivalTrait.HERMIT, true, false, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.HERMIT
                && ask.apply(new Object[]{joined, true, true, RivalTrait.BUILDER, true, false, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.SAME);
        check("city ways: not in unrest, under siege, or within 6 days of the last change",
                ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, false, false, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.UNREST
                && ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, true, 99L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.SIEGE
                && ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, false, 5L, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.REST
                && ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, false, 6L, 60, 800L}).isEmpty());
        check("city ways: an Occupied city is never pushed into rebellion, and the money must be there",
                ask.apply(new Object[]{java.util.Optional.of(HeldKind.OCCUPIED), true, true, RivalTrait.MERCHANT, true, false, 99L, 39, 800L}).get()
                        == dev.primordia.core.civ.rival.CityWays.Refusal.RESTLESS
                && ask.apply(new Object[]{java.util.Optional.of(HeldKind.OCCUPIED), true, true, RivalTrait.MERCHANT, true, false, 99L, 40, 800L}).isEmpty()
                && ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, false, 99L, 60, 799L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.MONEY);
        check("city ways: the first choice is free, even in unrest, but not under siege",
                ask.apply(new Object[]{java.util.Optional.of(HeldKind.OCCUPIED), true, true, RivalTrait.MERCHANT, false, false, dev.primordia.core.civ.rival.CityWays.NEVER, 10, 0L}).isEmpty()
                && ask.apply(new Object[]{joined, true, true, RivalTrait.MERCHANT, true, true, dev.primordia.core.civ.rival.CityWays.NEVER, 60, 800L}).get() == dev.primordia.core.civ.rival.CityWays.Refusal.SIEGE);
        var city = new RivalCity(java.util.UUID.randomUUID(), "Test", java.util.UUID.randomUUID(), 0, RivalTrait.DEVOUT, "minecraft:overworld", 0, 64, 0,
                1, 2, 8, java.util.List.of(), null, 0, 0, java.util.List.of(), "", 0, 0, false);
        var changed = city.withTrait(RivalTrait.MERCHANT).withLastDay(4);
        check("city ways: a changed city keeps the look it was built in", city.founded() == RivalTrait.DEVOUT && changed.trait() == RivalTrait.MERCHANT
                && changed.founded() == RivalTrait.DEVOUT);
    }

    private static RivalCity cityAt(int n, int x, int z, int level, int citizens, int colour) {
        return new RivalCity(new java.util.UUID(n * 0x9E3779B97F4A7C15L, n), "City " + n, new java.util.UUID(5, n), colour, RivalTrait.values()[n % RivalTrait.values().length], "minecraft:overworld", x, 64, z,
                1, level, citizens, java.util.List.of(), null, 0, 0, java.util.List.of(), "", 0, 0, false);
    }

    static void civilizations() {
        check("civilizations: 7 cities are 3, 2 and 2, and 9 are 3, 2, 2 and 2", CivilizationRules.sizes(7).equals(java.util.List.of(3, 2, 2))
                && CivilizationRules.sizes(9).equals(java.util.List.of(3, 2, 2, 2)));
        check("civilizations: 2 make one and a lone city none", CivilizationRules.sizes(2).equals(java.util.List.of(2)) && CivilizationRules.sizes(1).isEmpty());
        boolean whole = true;
        for (int n = 2; n < 40; n++) {
            var sizes = CivilizationRules.sizes(n);
            whole &= sizes.stream().mapToInt(i -> i).sum() == n && sizes.stream().allMatch(i -> i == 2 || i == 3);
        }
        check("civilizations: any number is shared out in twos and threes", whole);

        // Three clumps, far from each other.
        var ring = new java.util.ArrayList<>(java.util.List.of(cityAt(1, 0, 0, 1, 10, 0xFF0000), cityAt(2, 100, 0, 3, 20, 0xFF0000), cityAt(3, 0, 100, 3, 25, 0x00FF00),
                cityAt(4, 2000, 0, 2, 10, 0xFF0000), cityAt(5, 2100, 0, 2, 10, 0xFF0000), cityAt(6, 0, 2000, 1, 9, 0xFF0000), cityAt(7, 0, 2100, 2, 5, 0xFF0000)));
        java.util.function.Function<java.util.List<RivalCity>, java.util.Set<java.util.Set<String>>> names = l -> {
            var out = new java.util.HashSet<java.util.Set<String>>();
            for (var g : CivilizationRules.group(l)) out.add(g.stream().map(RivalCity::name).collect(java.util.stream.Collectors.toSet()));
            return out;
        };
        var want = java.util.Set.of(java.util.Set.of("City 1", "City 2", "City 3"), java.util.Set.of("City 4", "City 5"), java.util.Set.of("City 6", "City 7"));
        check("civilizations: neighbours stand together", names.apply(ring).equals(want));
        boolean same = true;
        var order = new java.util.Random(4);
        for (int k = 0; k < 40; k++) {
            var spread = new java.util.ArrayList<RivalCity>();
            for (int i = 1; i <= 7 + k % 5; i++) spread.add(cityAt(i, order.nextInt(2400) - 1200, order.nextInt(2400) - 1200, 1, 5, 0));
            var first = names.apply(spread);
            java.util.Collections.shuffle(spread, order);
            same &= names.apply(spread).equals(first);
        }
        check("civilizations: the same cities make the same ones in any order", same);

        var two = new java.util.ArrayList<RivalCity>();
        for (int i = 1; i <= 6; i++) two.add(cityAt(i, i * 300, (i % 2) * 300, 1, 5, 0));
        two.add(cityAt(7, 9000, 0, 1, 5, 0));
        check("civilizations: a city far from every other joins none, now or beside a far ring", names.apply(two).stream().mapToInt(java.util.Set::size).sum() == 6
                && names.apply(two).stream().noneMatch(g -> g.contains("City 7")));
        two.add(cityAt(8, 9000, 900, 1, 5, 0));
        check("civilizations: until it has a neighbour", names.apply(two).contains(java.util.Set.of("City 7", "City 8")));
        // Seven past the ring of the first seven: three found one of their own, and the others join those there.
        boolean shared = true, near = true;
        for (int k = 0; k < 60; k++) {
            var inner = new java.util.ArrayList<RivalCity>();
            var outer = new java.util.ArrayList<RivalCity>();
            for (int i = 0; i < 14; i++) {
                double a = order.nextDouble() * 2 * Math.PI, d = i < 7 ? 400 + order.nextInt(1050) : 1450 + order.nextInt(600);
                (i < 7 ? inner : outer).add(cityAt(i + 1, (int) (Math.cos(a) * d), (int) (Math.sin(a) * d), 1, 5, 0));
            }
            var there = CivilizationRules.group(inner, dev.primordia.core.civ.rival.Rings.WIDE);
            if (there.stream().mapToInt(java.util.List::size).sum() < 7) continue; // one of them stands too far from the rest for a side
            var joined = CivilizationRules.join(outer, there);
            int[] size = there.stream().mapToInt(java.util.List::size).toArray();
            joined.to().values().forEach(i -> size[i]++);
            shared &= joined.fresh().size() == 3 && joined.to().size() == 4 && java.util.Arrays.stream(size).allMatch(n -> n == 3 || n == 4)
                    && joined.fresh().stream().noneMatch(joined.to()::containsKey);
            java.util.Collections.shuffle(outer, order);
            near &= CivilizationRules.join(outer, there).equals(joined);
        }
        check("civilizations: far cities make every side three or four, and one more of three", shared);
        check("civilizations: the same way in any order", near);
        check("civilizations: a few that came late found none", CivilizationRules.join(java.util.List.of(ring.get(3), ring.get(4)), java.util.List.of(java.util.List.of(ring.get(0)))).fresh().isEmpty());
        var hermit = cityAt(1, 0, 0, 4, 90, 0).withTrait(RivalTrait.HERMIT);
        check("civilizations: a Hermit city rules only where there is no other", CivilizationRules.largest(java.util.List.of(hermit, cityAt(2, 0, 0, 1, 5, 0).withTrait(RivalTrait.MARTIAL))).orElseThrow() != hermit
                && CivilizationRules.largest(java.util.List.of(hermit)).orElseThrow() == hermit);

        var made = new java.util.ArrayList<Civilization>();
        for (var g : CivilizationRules.group(ring)) made.add(CivilizationRules.found(g, made));
        check("civilizations: each has its own name, colour and id", made.stream().map(c -> c.name()).distinct().count() == 3 && made.stream().map(c -> c.id()).distinct().count() == 3
                && made.stream().map(c -> dev.primordia.core.civ.CityKit.nearestColour(c.colour())).distinct().count() == 3);
        var big = made.stream().filter(c -> c.members().size() == 3).findFirst().orElseThrow();
        var capital = ring.get(2);
        check("civilizations: the capital is the highest level, then the most citizens", big.capital().equals(capital.id()) && big.look() == capital.founded() && big.title().isPresent());

        var lost = big.without(capital.id(), true);
        var after = CivilizationRules.ruled(lost, ring, java.util.Set.of());
        check("civilizations: when the capital is taken the next largest rules", after.capital().equals(ring.get(1).id()) && after.reign() == big.reign() + 1 && after.lost().contains(capital.id()));
        var passed = CivilizationRules.ruled(lost, ring, java.util.Set.of(ring.get(1).id()));
        check("civilizations: a city another took in rules only if nothing else is left", passed.capital().equals(ring.get(0).id()));
        var back = CivilizationRules.ruled(after.with(capital.id()), ring, java.util.Set.of());
        check("civilizations: a city that is free again comes back, and the ruler stays", back.has(capital.id()) && back.lost().isEmpty() && back.capital().equals(ring.get(1).id()));
        var none = after.without(ring.get(0).id(), true).without(ring.get(1).id(), true);
        check("civilizations: one with no city left has fallen, and is still known", none.fallen() && none.lost().size() == 3 && none.title().isEmpty()
                && CivilizationRules.ruled(none, ring, java.util.Set.of()).equals(none));

        check("civilizations: a card names only cities the town has met", CivilizationRules.line("Aurmark", "Fern", true, java.util.List.of("Holt"), 1)
                        .equals("The capital of Aurmark. Its ruler settles war, peace and tribute for Holt and 1 city you haven't met too")
                && CivilizationRules.line("Aurmark", "", false, java.util.List.of(), 2).equals("A city of Aurmark. Its ruler sits in a city you haven't met and settles war, peace and tribute for it"));
        check("war map: a plan is one short line without codes", dev.primordia.core.civ.rival.WarMap.clean(" Siege \u00a7chere\n at  dusk ").equals("Siege here at dusk")
                && dev.primordia.core.civ.rival.WarMap.clean("x".repeat(90)).length() == dev.primordia.core.civ.rival.WarMap.TEXT && dev.primordia.core.civ.rival.WarMap.clean("\u00a7a \u00a7").isEmpty());
        check("war map: a civilization's lines", dev.primordia.core.civ.rival.WarMap.lines("Fern", java.util.List.of("Holt"), 1, java.util.List.of("Moor"), false, "A treaty stands.")
                        .equals(java.util.List.of("Ruled from Fern.", "Also: Holt, 1 you haven't met.", "Lost: Moor.", "A treaty stands."))
                && dev.primordia.core.civ.rival.WarMap.lines("", java.util.List.of(), 0, java.util.List.of("Moor"), true, "x").equals(java.util.List.of("Fallen.", "Lost: Moor.")));
        check("union: a city under treaty must be Friendly too", dev.primordia.core.civ.UnionRules.likes(30) && !dev.primordia.core.civ.UnionRules.likes(29));
    }

    static void rivalAims() {
        var T = AimTuning.now();
        var plain = new RivalAims.Side<>("plain", 0, 4, 4, 1, 1, 0, false);
        check("rival score: 2 a city, a half for each wellspring, 4 by land", RivalAims.score(plain) == 2 + 2 + 4);
        check("rival score: 3 by sea, 5 for last time's", RivalAims.score(new RivalAims.Side<>("sea", 0, 9, 4, 1, 0, 1, true)) == 2 + 2 + 3 + 5);
        check("rival score: a point for each step it is disliked", RivalAims.score(new RivalAims.Side<>("foe", -3, 4, 4, 1, 1, 0, false)) == 11);
        check("rival stock: (strength + 1) / 2 times 600 a city and 1,400, at 50 to a good", RivalAims.needs(4, 1) == 100 && RivalAims.needs(9, 3) == 320);
        var big = new RivalAims.Side<>("big", -1, 10, 2, 3, 2, 0, false);
        var liked = new RivalAims.Side<>("liked", 2, 30, 9, 5, 5, 0, true);
        var far = new RivalAims.Side<>("far", -10, 30, 9, 5, 0, 0, false);
        var all = java.util.List.of(plain, big, liked, far);
        check("rival choice: the highest score, of those it can reach and doesn't like", RivalAims.choose(1000, all).orElseThrow().who().equals("big"));
        check("rival choice: without the stock for that one it stays home", RivalAims.choose(RivalAims.needs(10, 3) - 1, all).isEmpty()
                && RivalAims.choose(RivalAims.needs(10, 3), all).isPresent() && RivalAims.choose(1000, java.util.List.<RivalAims.Side<String>>of()).isEmpty());
        check("rival size: each city past the first costs 0.4 steps", RivalAims.resentment(1, 5, CivDifficulty.HARD) == 0
                && RivalAims.resentment(2, 0, CivDifficulty.NORMAL) == -4 && RivalAims.resentment(6, 0, CivDifficulty.NORMAL) == -20);
        check("rival size: and each wellspring 0.2, a third of it all on easy and half again on hard", RivalAims.resentment(3, 2, CivDifficulty.NORMAL) == -12
                && RivalAims.resentment(3, 2, CivDifficulty.EASY) == -4 && RivalAims.resentment(3, 2, CivDifficulty.HARD) == -18);
        check("rival size: never enough by itself to make a city hostile", RivalAims.resentment(12, 20, CivDifficulty.HARD) == -40 && -40 > dev.primordia.core.civ.rival.RivalCityRules.HOSTILE);
        check("rival opinion: 3 steps less between two rivals, and a nemesis by how the city leans", RivalAims.ofRival(1, 3) == -3 && Math.abs(RivalAims.ofRival(3, 2) + 4.2) < 1e-9
                && RivalAims.nemesis(RivalAims.Leaning.HAWK) == -4 && RivalAims.nemesis(RivalAims.Leaning.PREACHER) == -3 && RivalAims.nemesis(RivalAims.Leaning.DOVE) == -2);

        java.util.function.BiFunction<RivalTrait, Integer, java.util.Map<RivalAims.Leaning, Integer>> count = (trait, cities) -> {
            var n = new java.util.EnumMap<RivalAims.Leaning, Integer>(RivalAims.Leaning.class);
            for (int i = 0; i < 6000; i++) RivalAims.leaning(trait, new java.util.UUID(i * 7919L, i), cities).ifPresent(l -> n.merge(l, 1, Integer::sum));
            return n;
        };
        check("rival leanings: a Hermit has none, and alone each goes by its trait", count.apply(RivalTrait.HERMIT, 5).isEmpty()
                && count.apply(RivalTrait.MARTIAL, 1).keySet().equals(java.util.Set.of(RivalAims.Leaning.HAWK)) && count.apply(RivalTrait.DEVOUT, 1).keySet().equals(java.util.Set.of(RivalAims.Leaning.PREACHER))
                && count.apply(RivalTrait.BUILDER, 1).keySet().equals(java.util.Set.of(RivalAims.Leaning.DOVE)));
        for (int cities : new int[]{1, 2, 3, 7}) {
            var sum = new java.util.EnumMap<RivalAims.Leaning, Integer>(RivalAims.Leaning.class);
            for (RivalTrait trait : RivalTrait.values()) count.apply(trait, cities).forEach((l, n) -> sum.merge(l, n, Integer::sum));
            double[] want = cities == 1 ? new double[]{0.25, 0.25, 0.5} : cities == 2 ? new double[]{0.5, 0.5, 0} : new double[]{1 / 3.0, 1 / 3.0, 1 / 3.0};
            boolean ok = true;
            for (var l : RivalAims.Leaning.values()) ok &= Math.abs(sum.getOrDefault(l, 0) / 24000.0 - want[l.ordinal()]) < 0.02;
            check("rival leanings: Spore's shares for " + cities + " cities: " + sum, ok);
        }

        var me = new java.util.UUID(1, 1);
        var foes = new java.util.ArrayList<RivalAims.Foe>();
        for (int i = 2; i < 10; i++) foes.add(new RivalAims.Foe(new java.util.UUID(i, i), false));
        var chosen = new java.util.HashSet<java.util.UUID>();
        for (int round = 0; round < 60; round++) chosen.add(RivalAims.nemesis(me, foes, round).orElseThrow());
        check("rival nemesis: by chance, the same for the same round", chosen.size() > 4 && RivalAims.nemesis(me, foes, 3).equals(RivalAims.nemesis(me, foes, 3)) && RivalAims.nemesis(me, java.util.List.of(), 1).isEmpty());
        foes.set(5, new RivalAims.Foe(foes.get(5).who(), true));
        boolean mutual = true;
        for (int round = 0; round < 60; round++) mutual &= RivalAims.nemesis(me, foes, round).orElseThrow().equals(foes.get(5).who());
        check("rival nemesis: always one that has set itself against it", mutual);
        var problems = new java.util.ArrayList<String>();
        var read = AimTuning.read(java.util.Map.of("reach", 100.0, "nonsense", 1.0), problems);
        check("rival numbers: read by name, the rest usual, and an unknown one is said", read.reach() == 100 && read.byLand() == T.byLand() && problems.size() == 1);
    }

    static void workingWellsprings() {
        var T = dev.primordia.core.civ.WellspringTuning.now();
        check("wellspring store: it fills a little each dawn and stops when full", WellspringRules.refilled(0) == T.refill() && WellspringRules.refilled(T.store() - 1) == T.store()
                && WellspringRules.refilled(T.store()) == T.store());
        check("wellspring store: a pack that makes it smaller takes nothing out", WellspringRules.refilled(T.store() + 30) == T.store() + 30);
        check("wellspring load: from 2 to 20 with a rig, 6 without", T.loadLeast() == 2 && WellspringRules.most(true) == 20 && WellspringRules.most(false) == 6);
        check("wellspring load: three tenths are lost, and never all of it", WellspringRules.delivered(20) == 14 && WellspringRules.delivered(12) == 8
                && WellspringRules.delivered(1) == 1 && WellspringRules.delivered(0) == 0);
        check("wellspring load: a crew leaves when full, or with enough when there is no more", WellspringRules.leaves(20, 20, 5) && WellspringRules.leaves(2, 20, 0)
                && !WellspringRules.leaves(1, 20, 0) && !WellspringRules.leaves(19, 20, 5));
        check("wellspring railway: half the loss, for ten days after a ride", WellspringRules.delivered(20, true) == 17 && WellspringRules.delivered(1, true) == 1 && !WellspringRules.railway(0, 0)
                && WellspringRules.railway(1, 0) && WellspringRules.railway(5, 13) && !WellspringRules.railway(5, 14));
        check("wellspring load: a day's flow comes to what a post paid before", WellspringRules.delivered(T.refill()) == dev.primordia.core.civ.Wellsprings.RICH
                && WellspringRules.delivered(WellspringRules.cityTakes(60)) == dev.primordia.core.civ.Wellsprings.CITY_YIELD);
        check("wellspring store: a city takes no more than there is", WellspringRules.cityTakes(4) == 4 && WellspringRules.cityTakes(0) == 0);

        var BUY = WellspringRules.Deal.BUY;
        var BRIBE = WellspringRules.Deal.BRIBE;
        check("wellspring deals: a bribe is cheaper, a Merchant dearer, and so is coming without a trader", WellspringRules.price(BUY, RivalTrait.BUILDER, 60, 1, 0, false) == 2000
                && WellspringRules.price(BRIBE, RivalTrait.BUILDER, 60, 1, 0, false) == 1000 && WellspringRules.price(BUY, RivalTrait.MERCHANT, 60, 1, 0, false) == 2500
                && WellspringRules.price(BUY, RivalTrait.BUILDER, 60, 1, 0, true) == 2500);
        check("wellspring deals: Spore's price, more for a buyer with more cities and half for one run dry", WellspringRules.price(60, 4) == 3800
                && WellspringRules.price(0, 1) == 1000 && WellspringRules.price(30, 1) == 1500);
        check("wellspring deals: what is paid already comes off", WellspringRules.price(BUY, RivalTrait.BUILDER, 60, 1, 40, false) == 1200);
        check("wellspring deals: a city that dislikes you doesn't sell, but its guards can be bribed", WellspringRules.refusal(BUY, RivalTrait.BUILDER, -1).isPresent()
                && WellspringRules.refusal(BUY, RivalTrait.BUILDER, 0).isEmpty() && WellspringRules.refusal(BRIBE, RivalTrait.BUILDER, -100).isEmpty());
        check("wellspring deals: a hostile Martial city's guards take nothing", WellspringRules.refusal(BRIBE, RivalTrait.MARTIAL, -50).isPresent()
                && WellspringRules.refusal(BRIBE, RivalTrait.MARTIAL, -49).isEmpty());
        check("wellspring deals: a bribe costs two steps", WellspringRules.bribeRelation() == -20);

        var c = WellspringRules.Claim.NONE;
        int carried = 2000, seconds = 0, over = 0;
        while (c.paid() < 100) {
            int hand = c.hands(carried);
            over += hand;
            carried -= hand;
            c = c.paidOn();
            seconds++;
        }
        check("wellspring deals: all the money goes over in about half a minute", over == 2000 && carried == 0 && seconds >= 20 && seconds <= 30);
        var half = new WellspringRules.Claim(0, 50);
        check("wellspring deals: a deal broken off keeps its Trade bar", half.bars(0).trade() == 50 && half.bars(0).sway() == 0 && half.preached(0, 1).paid() == 50);
        check("wellspring bars: each guard down is a third of Force", c.bars(1).force() == 33 && c.bars(3).force() == 100 && c.bars(0).force() == 0);
        var s = WellspringRules.Claim.NONE;
        int ticks = 0;
        while (!s.won() && ticks < 1000) {
            s = s.preached(dev.primordia.core.civ.vehicle.PreachRules.strength(java.util.List.of(1), false), 1);
            ticks++;
        }
        check("wellspring bars: one small horn wins its six people in under ten minutes", s.won() && s.bars(0).sway() == 100 && ticks >= 40 && ticks <= 60);
        check("wellspring bars: they drift back when nobody preaches", s.preached(0, 1).swayed() < s.swayed() && WellspringRules.Claim.NONE.preached(0, 1).empty());

        var problems = new java.util.ArrayList<String>();
        var read = dev.primordia.core.civ.WellspringTuning.read(java.util.Map.of("store", 10.0, "load_least", 50.0, "nonsense", 1.0), problems);
        check("wellspring numbers: read by name, the rest usual, and an unknown one is said", read.store() == 10 && read.refill() == 12 && read.loadLeast() == 20 && problems.size() == 1);
        var post = new dev.primordia.core.civ.ClaimNodes.Post(java.util.UUID.randomUUID(), "o", 0, 0, 0, dev.primordia.core.civ.ClaimNodes.Kind.FARMLAND, 0, false);
        var day = dev.primordia.core.civ.ClaimNodes.day(java.util.List.of(post), 0, 0, 0, p -> true, p -> true);
        check("wellspring posts: they cost their upkeep and give nothing by themselves", day.upkeep() == 50 && day.yields().isEmpty());
    }

    static void wellsprings() {
        check("wellsprings: one for every two cities, at least one", dev.primordia.core.civ.Wellsprings.count(0) == 0
                && dev.primordia.core.civ.Wellsprings.count(1) == 1 && dev.primordia.core.civ.Wellsprings.count(7) == 4
                && dev.primordia.core.civ.Wellsprings.count(9) == 5);
        java.util.List<int[]> cities = java.util.List.of(new int[]{600, 0}, new int[]{0, 600}, new int[]{-600, 0}, new int[]{0, -600},
                new int[]{900, 900}, new int[]{-900, 900}, new int[]{-900, -900});
        var spots = dev.primordia.core.civ.Wellsprings.layout(42L, 0, 0, cities);
        check("wellsprings: the layout is the count, and the same for the same seed", spots.size() == 4
                && java.util.Arrays.equals(spots.get(2), dev.primordia.core.civ.Wellsprings.layout(42L, 0, 0, cities).get(2)));
        boolean between = true, kinds = spots.stream().map(x -> x[2]).distinct().count() == 3;
        for (int[] xz : spots) {
            double hall = Math.hypot(xz[0], xz[1]);
            if (hall < 150) between = false;
            for (int[] c : cities) if (Math.hypot(xz[0] - c[0], xz[1] - c[1]) < 100) between = false;
        }
        check("wellsprings: they lie between cities, off the Hall, and come in every kind", between && kinds);
        int[] moved = dev.primordia.core.civ.Wellsprings.resite(spots.get(0), 4);
        check("wellsprings: a second spot is near the first", Math.hypot(moved[0] - spots.get(0)[0], moved[1] - spots.get(0)[1]) <= 96 + 1 && moved[2] == spots.get(0)[2]);

        java.util.UUID city = java.util.UUID.randomUUID(), other = java.util.UUID.randomUUID(), town = java.util.UUID.randomUUID();
        var free = new dev.primordia.core.civ.Wellsprings.Site(java.util.UUID.randomUUID(), "o", 100, 0, dev.primordia.core.civ.Wellsprings.Kind.GOLD);
        var far = new dev.primordia.core.civ.Wellsprings.Site(java.util.UUID.randomUUID(), "o", 5000, 0, dev.primordia.core.civ.Wellsprings.Kind.STONE);
        check("wellsprings: a city sets out for the nearest free one in reach", dev.primordia.core.civ.Wellsprings.nearestOpen(city, "o", 0, 0, java.util.List.of(far, free), 10)
                .filter(s -> s.id().equals(free.id())).isPresent()
                && dev.primordia.core.civ.Wellsprings.nearestOpen(city, "o", 0, 0, java.util.List.of(far), 10).isEmpty()
                && dev.primordia.core.civ.Wellsprings.nearestOpen(city, "nether", 0, 0, java.util.List.of(free), 10).isEmpty());
        var eyed = free.eyedBy(city, 10);
        check("wellsprings: it arrives in 3 days, and is busy meanwhile", eyed.daysLeft(10) == 3 && eyed.daysLeft(13) == 0
                && dev.primordia.core.civ.Wellsprings.busy(city, java.util.List.of(eyed)) && !dev.primordia.core.civ.Wellsprings.busy(other, java.util.List.of(eyed))
                && !eyed.openTo(other, 10));
        var held = eyed.heldByCity(13);
        var driven = held.drivenOff(20);
        check("wellsprings: a city driven off stays away 4 days, others don't", !driven.openTo(city, 24) && driven.openTo(city, 25) && driven.openTo(other, 20)
                && driven.state() == dev.primordia.core.civ.Wellsprings.State.FREE);
        var ours = free.heldByTown(town, java.util.UUID.randomUUID(), 5);
        check("wellsprings: a town's post holds it until it is freed", ours.state() == dev.primordia.core.civ.Wellsprings.State.TOWN && town.equals(ours.who())
                && !ours.openTo(city, 5) && ours.free().openTo(city, 5) && ours.free().post() == null);
        check("wellsprings: a post there comes to 8 a day however far", dev.primordia.core.civ.Wellsprings.bonus(4) == 4
                && dev.primordia.core.civ.Wellsprings.bonus(1) == 7 && dev.primordia.core.civ.Wellsprings.bonus(9) == 0);
        check("wellsprings: a post within 12 blocks is on it", dev.primordia.core.civ.Wellsprings.at(java.util.List.of(free), "o", 108, 8).isPresent()
                && dev.primordia.core.civ.Wellsprings.at(java.util.List.of(free), "o", 113, 0).isEmpty());
        check("wellsprings: each state says what to do", dev.primordia.core.civ.Wellsprings.describe(free, "", false, 0).contains("Claim Post") && dev.primordia.core.civ.Wellsprings.describe(free, "", false, 0).contains("treasure lies in a cave")
                && dev.primordia.core.civ.Wellsprings.describe(eyed, "Elvale", false, 11).contains("2 days")
                && dev.primordia.core.civ.Wellsprings.describe(held, "Elvale", false, 0).contains("guards")
                && dev.primordia.core.civ.Wellsprings.describe(held, "Elvale", true, 0).contains("still digging")
                && dev.primordia.core.civ.Wellsprings.describeSimple(held, "Elvale", true, 0).contains("pays your town")
                && dev.primordia.core.civ.Wellsprings.describe(ours, "Rivalton", false, 0).contains("war"));
    }

    static void spiceRoots() {
        var R = dev.primordia.core.civ.SpiceRoot.fresh(dev.primordia.core.civ.Wellsprings.Kind.GOLD);
        check("spice root: only a spice wellspring has one, full", R.state() == dev.primordia.core.civ.SpiceRoot.State.WAITING && R.store() == 100
                && dev.primordia.core.civ.SpiceRoot.fresh(dev.primordia.core.civ.Wellsprings.Kind.STONE).equals(dev.primordia.core.civ.SpiceRoot.NONE));
        check("spice root: 18 more each dawn, up to 100", R.withStore(0).refilled().store() == 18 && R.withStore(90).refilled().store() == 100 && dev.primordia.core.civ.SpiceRoot.NONE.refilled().store() == 0);
        var dug = R.opened(20).ramped(0, 90);
        check("spice root: a city is through on its third day", dug.due() == 0 && dug.dugOn().due() == 30 && dug.dugOn().dugOn().dugOn().due() == 90
                && dug.dugOn().dugOn().dugOn().dugOn().dug() == 3 && !dug.cutTo(89).reached() && dug.cutTo(90).reached());
        // Who gets spice from where.
        java.util.UUID town = java.util.UUID.randomUUID(), city = java.util.UUID.randomUUID();
        var fresh = new dev.primordia.core.civ.Wellsprings.Site(java.util.UUID.randomUUID(), "o", 0, 0, dev.primordia.core.civ.Wellsprings.Kind.GOLD);
        var ours = fresh.withRoot(R.opened(20)).heldByTown(town, java.util.UUID.randomUUID(), 5);
        check("spice below: nothing above, and none of it counted before the cave is reached", fresh.store() == 0 && ours.fromCave() && ours.refilled().store() == 0 && ours.holds() == 100 && ours.asStore() == 60
                && dev.primordia.core.civ.Wellsprings.describe(ours, "", true, 0).contains("Dig a tunnel"));
        var old = new dev.primordia.core.civ.Wellsprings.Site(ours.id(), "o", 0, 0, ours.kind(), ours.state(), town, 5, ours.post(), 20, ours.root(), 0, true);
        check("spice below: a town that held one goes on as before until its cave is reached", !old.fromCave() && old.refilled().store() == 32 && old.withRoot(old.root().found()).fromCave()
                && old.withRoot(old.root().found()).refilled().store() == 20);
        check("spice below: or until somebody else holds it", old.heldByCity(9).store() == 0 && !old.heldByCity(9).surface() && old.free().heldByTown(town, ours.post(), 9).fromCave());
        var none = ours.withRoot(dev.primordia.core.civ.SpiceRoot.NONE);
        check("spice below: with no room for a cave it stays above", !none.fromCave() && none.refilled().store() == 12 && none.withStore(5).free().store() == 5 && none.heldByCity(1).withStore(9).cityTakes() == 6);
        var theirs = ours.eyedBy(city, 1).heldByCity(4);
        check("spice below: a city gets none for the three days it digs, then 6 a day of the cave's", theirs.cityTakes() == 0 && theirs.withRoot(theirs.root().dugOn().dugOn()).cityTakes() == 0
                && theirs.withRoot(theirs.root().dugOn().dugOn().dugOn()).cityTakes() == 6 && theirs.taken(6).root().store() == 94 && theirs.taken(6).store() == 0);
        var stone = new dev.primordia.core.civ.Wellsprings.Site(java.util.UUID.randomUUID(), "o", 0, 0, dev.primordia.core.civ.Wellsprings.Kind.STONE);
        check("spice below: other wellsprings are as they were", stone.store() == 60 && !stone.cave() && stone.withStore(0).refilled().store() == 12 && stone.heldByCity(1).cityTakes() == 6 && stone.free().store() == 60);
        for (int spin = 0; spin < 4; spin++) {
            var ramp = dev.primordia.core.civ.SpiceRoot.ramp(spin, 120);
            boolean joined = true, apart = true, outside = true;
            java.util.Map<String, java.util.List<int[]>> open = new java.util.HashMap<>();
            for (int i = 0; i < ramp.size(); i++) {
                var step = ramp.get(i);
                if (i > 0) {
                    var last = ramp.get(i - 1);
                    joined &= step.half() - last.half() <= 1 && step.half() >= last.half() && step.columns().stream().filter(c -> last.columns().stream()
                            .anyMatch(b -> Math.abs(b.dx() - c.dx()) + Math.abs(b.dz() - c.dz()) == 1)).count() >= 3;
                }
                for (var c : step.columns()) {
                    outside &= i == 0 || dev.primordia.core.civ.SpiceRoot.hollow(c.dx(), c.dz()) == 0;
                    for (int[] other : open.computeIfAbsent(c.dx() + "," + c.dz(), k -> new java.util.ArrayList<>())) apart &= step.floor() - 1 > other[1] + 1;
                    open.get(c.dx() + "," + c.dz()).add(new int[]{step.floor(), step.top()});
                }
            }
            check("spice ramp " + spin + ": 3 wide without a gap, half a block a step, clear of the cave and of its own turns", ramp.size() == 120 && joined && apart && outside);
        }
        check("spice ramp: it comes up 40 blocks in about 90 steps", dev.primordia.core.civ.SpiceRoot.ramp(0, 90).get(89).half() >= 78);
    }

    static void playerTrade() {
        var N = dev.primordia.core.faction.Stance.NEUTRAL;
        check("player trade: open between met towns", dev.primordia.core.civ.PlayerTrade.openRefusal(false, true, N, false).isEmpty());
        check("player trade: not with yourself, unmet, at war or twice",
                dev.primordia.core.civ.PlayerTrade.openRefusal(true, true, N, false).isPresent()
                && dev.primordia.core.civ.PlayerTrade.openRefusal(false, false, N, false).isPresent()
                && dev.primordia.core.civ.PlayerTrade.openRefusal(false, true, dev.primordia.core.faction.Stance.WAR, false).isPresent()
                && dev.primordia.core.civ.PlayerTrade.openRefusal(false, true, N, true).isPresent());
        check("player trade: rivals and allies may trade", dev.primordia.core.civ.PlayerTrade.openRefusal(false, true, dev.primordia.core.faction.Stance.ALLIED, false).isEmpty());
        check("player trade: 3 crates a route a day", dev.primordia.core.civ.PlayerTrade.full(2, 0, 50).isEmpty()
                && dev.primordia.core.civ.PlayerTrade.full(3, 0, 50).orElseThrow() == dev.primordia.core.civ.PlayerTrade.Full.ROUTE);
        check("player trade: a small town takes in 2 a day", dev.primordia.core.civ.PlayerTrade.full(0, 2, 4).orElseThrow() == dev.primordia.core.civ.PlayerTrade.Full.RECEIVER
                && dev.primordia.core.civ.PlayerTrade.receiverCap(30) == 6);
        check("player trade: a want pays more", dev.primordia.core.civ.PlayerTrade.senderPay(true) > dev.primordia.core.civ.PlayerTrade.senderPay(false));
        check("player trade: the meter rises up to 5 a day", dev.primordia.core.civ.PlayerTrade.meterGain(0) == 1 && dev.primordia.core.civ.PlayerTrade.meterGain(5) == 0);
        var auto = dev.primordia.core.civ.PlayerTrade.autoWants(7, 1);
        check("player trade: two automatic wants, stable per rotation", auto.size() == 2 && auto.equals(dev.primordia.core.civ.PlayerTrade.autoWants(7, 1))
                && !auto.get(0).equals(auto.get(1)));
        check("player trade: set wants first, then automatic", dev.primordia.core.civ.PlayerTrade.wants(java.util.List.of("minecraft:glass"), auto).get(0).equals("minecraft:glass")
                && dev.primordia.core.civ.PlayerTrade.wants(java.util.List.of(), auto).equals(auto));
    }

    static void playerSieges() {
        check("player siege: declared at war, by day, near the Hall", dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 100, false, 5, 0, 0).isEmpty());
        check("player siege: not at peace, by night, far off or twice", dev.primordia.core.civ.war.PlayerSiegeRules.refusal(false, true, true, 100, false, 5, 0, 0).isPresent()
                && dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, false, 100, false, 5, 0, 0).isPresent()
                && dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 161, false, 5, 0, 0).isPresent()
                && dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 100, true, 5, 0, 0).isPresent());
        check("player siege: not on the day the war was declared", dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, false, true, 100, false, 5, 0, 0).isPresent()
                && !dev.primordia.core.civ.war.PlayerSiegeRules.warned(10, 10) && dev.primordia.core.civ.war.PlayerSiegeRules.warned(10, 11));
        check("player siege: safe days after a siege", dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 100, false, 5, 6, 0).isPresent()
                && dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 100, false, 5, 0, 9).isPresent()
                && dev.primordia.core.civ.war.PlayerSiegeRules.refusal(true, true, true, 100, false, 9, 6, 9).isEmpty());
        check("player siege: fought once a defender was on at midday", dev.primordia.core.civ.war.PlayerSiegeRules.atDusk(true, 10, 10) == dev.primordia.core.civ.war.PlayerSiegeRules.Tonight.FIGHT
                && dev.primordia.core.civ.war.PlayerSiegeRules.atDusk(false, 10, 12) == dev.primordia.core.civ.war.PlayerSiegeRules.Tonight.WAIT
                && dev.primordia.core.civ.war.PlayerSiegeRules.atDusk(false, 10, 13) == dev.primordia.core.civ.war.PlayerSiegeRules.Tonight.GUARDS_ONLY);
        check("player siege: a fifth, half at half stakes; a tenth back", dev.primordia.core.civ.war.PlayerSiegeRules.tribute(100, false) == 20
                && dev.primordia.core.civ.war.PlayerSiegeRules.tribute(100, true) == 10 && dev.primordia.core.civ.war.PlayerSiegeRules.repulsed(100, false) == 10);
        check("player siege: guards hold if as many as the attackers", dev.primordia.core.civ.war.PlayerSiegeRules.guardsHold(2, 2) && !dev.primordia.core.civ.war.PlayerSiegeRules.guardsHold(1, 2));
    }

    static void townWar() {
        var N = dev.primordia.core.faction.Stance.NEUTRAL;
        var W = dev.primordia.core.faction.Stance.WAR;
        var since = java.util.Optional.of(10L);
        check("war: allowed when all rules hold", dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, false, true, since, 11, 3, 2).isEmpty());
        check("war: off by the server switch", dev.primordia.core.civ.TownDiplomacy.warRefusal(false, true, N, false, true, since, 11, 3, 2).isPresent());
        check("war: both Open, no truce, not at war already", dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, false, false, since, 11, 3, 2).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, true, true, since, 11, 3, 2).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, W, false, true, since, 11, 3, 2).isPresent());
        check("war: rivals for a full day first", dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, false, true, java.util.Optional.empty(), 11, 3, 2).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, false, true, since, 10, 3, 2).isPresent());
        check("war: not on a town more than a level below", dev.primordia.core.civ.TownDiplomacy.warRefusal(true, true, N, false, true, since, 11, 4, 2).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.levelAllows(1, 5));
        check("war: five quiet days end it", dev.primordia.core.civ.TownDiplomacy.quietEnough(10, 15) && !dev.primordia.core.civ.TownDiplomacy.quietEnough(10, 14));
        check("war: peace leaves the meter at -9 at least", dev.primordia.core.civ.TownDiplomacy.peaceMeter(-60) == -9 && dev.primordia.core.civ.TownDiplomacy.peaceMeter(5) == 5);
    }

    static void cityContest() {
        java.util.UUID h = new java.util.UUID(0, 1), a = new java.util.UUID(0, 2), b = new java.util.UUID(0, 3);
        check("contest: home ring, first wins and Charters are safe", ContestRules.safe(256, false, false) && ContestRules.safe(900, true, false)
                && ContestRules.safe(900, false, true) && !ContestRules.safe(257, false, false));
        check("contest: a challenger stops at 75 while the city is held", ContestRules.cap(true) == 75 && ContestRules.cap(false) == 100);
        check("contest: nobody ahead at a tie", ContestRules.challenger(Map.of(h, 50, a, 50), h).isEmpty());
        check("contest: the most loyal challenger above the holder", ContestRules.challenger(Map.of(h, 50, a, 60, b, 70), h).equals(java.util.Optional.of(b)));
        var none = java.util.Optional.<ContestRules.Lead>empty();
        var first = ContestRules.day(none, java.util.Optional.of(a), 10);
        check("contest: a new challenger starts the count", first.outcome() == ContestRules.Outcome.NEW && first.lead().get().since() == 10 && first.daysLeft() == 3);
        check("contest: still ahead counts down", ContestRules.day(first.lead(), java.util.Optional.of(a), 11).outcome() == ContestRules.Outcome.STILL
                && ContestRules.day(first.lead(), java.util.Optional.of(a), 12).daysLeft() == 1);
        check("contest: no holder day passed, no count", ContestRules.day(first.lead(), java.util.Optional.of(a), 10).daysLeft() == 3);
        check("contest: three of the holder's days and it passes", ContestRules.day(first.lead(), java.util.Optional.of(a), 13).outcome() == ContestRules.Outcome.PASSES);
        check("contest: falling back clears it", ContestRules.day(first.lead(), java.util.Optional.empty(), 12).outcome() == ContestRules.Outcome.CLEARED);
        check("contest: a different challenger restarts", ContestRules.day(first.lead(), java.util.Optional.of(b), 12).outcome() == ContestRules.Outcome.NEW);
        var c = new dev.primordia.core.civ.SpireRules.Count(7, 3, 0, 2);
        check("contest: cities other towns hold are excused from the Spire", c.need() == 5 && !c.full()
                && new dev.primordia.core.civ.SpireRules.Count(7, 5, 0, 2).full());
        check("contest: no more excused than your own banners", new dev.primordia.core.civ.SpireRules.Count(7, 1, 0, 4).need() == 6);
    }

    static void freeCities() {
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), c = new java.util.UUID(0, 3);
        check("free cities: Halls within 1500 share a middle", FreeCityRules.contested(1500) && !FreeCityRules.contested(1501));
        check("free cities: a pair's key is the same either way", FreeCityRules.pairKey(a, b).equals(FreeCityRules.pairKey(b, a)));
        var sites = FreeCityRules.candidates(0, 0, 1000, 0);
        check("free cities: first sites sit off the line, either side of the midpoint", sites.get(0)[0] == 500 && sites.get(0)[1] == 160
                && sites.get(1)[0] == 500 && sites.get(1)[1] == -160);
        boolean between = true;
        for (int[] xz : sites) if (xz[0] < 300 || xz[0] > 700) between = false;
        check("free cities: every candidate stays near the middle", between);
        java.util.Optional<java.util.UUID> none = java.util.Optional.empty();
        check("free cities: nobody holds below 25", FreeCityRules.holder(Map.of(a, 24, b, 10), none).isEmpty());
        check("free cities: most loyalty holds", FreeCityRules.holder(Map.of(a, 40, b, 30), none).equals(java.util.Optional.of(a)));
        check("free cities: the holder keeps it on a tie", FreeCityRules.holder(Map.of(a, 40, b, 40), java.util.Optional.of(b)).equals(java.util.Optional.of(b)));
        check("free cities: strictly ahead takes it", FreeCityRules.holder(Map.of(a, 41, b, 40), java.util.Optional.of(b)).equals(java.util.Optional.of(a)));
        check("free cities: a tie with no holder goes the same way every time", FreeCityRules.holder(Map.of(c, 30, a, 30), none).equals(java.util.Optional.of(a)));
        check("free cities: a holder that falls below 25 lets go", FreeCityRules.holder(Map.of(a, 20), java.util.Optional.of(a)).isEmpty());
        var joined = RivalCityRules.tribute(HeldKind.JOINED, 2, 0, 0);
        var free = FreeCityRules.tribute(2, 0);
        check("free cities: double a joined city's materials, and treasure", free.get(Resource.MATERIALS) == 2 * joined.get(Resource.MATERIALS) && free.get(Resource.WEALTH) > 0);
    }

    static void townDiplomacy() {
        var P = dev.primordia.core.civ.TownDiplomacy.Mode.PEACEFUL;
        var O = dev.primordia.core.civ.TownDiplomacy.Mode.OPEN;
        var N = dev.primordia.core.faction.Stance.NEUTRAL;
        var A = dev.primordia.core.faction.Stance.ALLIED;
        var W = dev.primordia.core.faction.Stance.WAR;
        check("diplomacy: switch to Open", dev.primordia.core.civ.TownDiplomacy.modeRefusal(P, java.util.Optional.empty(), O, false, N).isEmpty());
        check("diplomacy: no switch while rivals or at war", dev.primordia.core.civ.TownDiplomacy.modeRefusal(P, java.util.Optional.empty(), O, true, N).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.modeRefusal(O, java.util.Optional.empty(), P, false, W).isPresent());
        check("diplomacy: no switch to what you are", dev.primordia.core.civ.TownDiplomacy.modeRefusal(P, java.util.Optional.empty(), P, false, N).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.modeRefusal(P, java.util.Optional.of(O), O, false, N).isPresent());
        check("diplomacy: cancel a pending switch by asking for the current mode", dev.primordia.core.civ.TownDiplomacy.modeRefusal(P, java.util.Optional.of(O), P, false, N).isEmpty());
        check("diplomacy: a switch takes 3 online days", dev.primordia.core.civ.TownDiplomacy.modeTakesEffect(10) == 13);
        check("diplomacy: denounce a met neutral town", dev.primordia.core.civ.TownDiplomacy.denounceRefusal(true, false, N, false).isEmpty());
        check("diplomacy: not unmet, twice, an ally or in truce", dev.primordia.core.civ.TownDiplomacy.denounceRefusal(false, false, N, false).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.denounceRefusal(true, true, N, false).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.denounceRefusal(true, false, A, false).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.denounceRefusal(true, false, N, true).isPresent());
        check("diplomacy: alliance at meter 70", dev.primordia.core.civ.TownDiplomacy.allianceRefusal(true, N, 70, false).isEmpty()
                && dev.primordia.core.civ.TownDiplomacy.allianceRefusal(true, N, 69, false).isPresent()
                && dev.primordia.core.civ.TownDiplomacy.allianceRefusal(true, N, 90, true).isPresent());
        check("diplomacy: a day as rivals before war", !dev.primordia.core.civ.TownDiplomacy.rivalLongEnough(5, 5) && dev.primordia.core.civ.TownDiplomacy.rivalLongEnough(5, 6));
        check("diplomacy: labels", dev.primordia.core.civ.TownDiplomacy.label(N, true, true).equals("Rivals")
                && dev.primordia.core.civ.TownDiplomacy.label(N, false, true).equals("Calls you rival")
                && dev.primordia.core.civ.TownDiplomacy.label(A, false, false).equals("Alliance"));
    }

    static void townRoles() {
        java.util.UUID lead = new java.util.UUID(0, 1), stew = new java.util.UUID(0, 2), cit = new java.util.UUID(0, 3);
        java.util.Set<java.util.UUID> stewards = java.util.Set.of(stew);
        check("roles: the founder leads", dev.primordia.core.civ.TownRoles.rank(lead, lead, stewards) == dev.primordia.core.civ.TownRoles.Rank.LEADER);
        check("roles: a named steward", dev.primordia.core.civ.TownRoles.rank(stew, lead, stewards) == dev.primordia.core.civ.TownRoles.Rank.STEWARD);
        check("roles: everyone else a citizen", dev.primordia.core.civ.TownRoles.rank(cit, lead, stewards) == dev.primordia.core.civ.TownRoles.Rank.CITIZEN);
        var Ct = dev.primordia.core.civ.TownRoles.Rank.CITIZEN;
        var St = dev.primordia.core.civ.TownRoles.Rank.STEWARD;
        var Ld = dev.primordia.core.civ.TownRoles.Rank.LEADER;
        check("roles: a pair has no ranks in practice", dev.primordia.core.civ.TownRoles.acting(Ct, 2) == St && dev.primordia.core.civ.TownRoles.acting(Ct, 3) == Ct);
        boolean ok = true;
        for (var a : dev.primordia.core.civ.TownRoles.Act.values()) {
            ok &= dev.primordia.core.civ.TownRoles.may(Ld, a);
            ok &= !dev.primordia.core.civ.TownRoles.may(Ct, a);
            ok &= dev.primordia.core.civ.TownRoles.may(St, a) == (a.needs == St);
        }
        check("roles: the leader may all, a steward all but lead, a citizen nothing that spends or speaks for the town", ok);
        siegeLock();
        var none = java.util.Set.<dev.primordia.core.civ.TownRoles.Office>of();
        boolean one = true;
        for (var o : dev.primordia.core.civ.TownRoles.Office.values())
            for (var a : dev.primordia.core.civ.TownRoles.Act.values()) {
                one &= dev.primordia.core.civ.TownRoles.may(Ct, java.util.Set.of(o), a) == (a.office == o);
                one &= dev.primordia.core.civ.TownRoles.may(St, none, a) == (a.needs == St);
            }
        check("offices: a citizen's office opens its own area and nothing else", one);
        check("offices: a deed that marks the name is the leader's or that officer's", !dev.primordia.core.civ.TownRoles.may(St, none, dev.primordia.core.civ.TownRoles.Act.BREAK_WORD)
                && dev.primordia.core.civ.TownRoles.may(St, java.util.Set.of(dev.primordia.core.civ.TownRoles.Office.ENVOY), dev.primordia.core.civ.TownRoles.Act.BREAK_WORD)
                && !dev.primordia.core.civ.TownRoles.may(St, java.util.Set.of(dev.primordia.core.civ.TownRoles.Office.ENVOY), dev.primordia.core.civ.TownRoles.Act.BESIEGE_FRIEND));
        check("offices: a pair holds them all, three don't", dev.primordia.core.civ.TownRoles.acting(none, 2).size() == 3 && dev.primordia.core.civ.TownRoles.acting(none, 3).isEmpty());
        check("offices: who may, in words", dev.primordia.core.civ.TownRoles.who(dev.primordia.core.civ.TownRoles.Act.LEAD).equals("leader")
                && dev.primordia.core.civ.TownRoles.who(dev.primordia.core.civ.TownRoles.Act.BUILD).equals("leader or a steward")
                && dev.primordia.core.civ.TownRoles.who(dev.primordia.core.civ.TownRoles.Act.FUND).equals("leader, a steward or its Treasurer")
                && dev.primordia.core.civ.TownRoles.who(dev.primordia.core.civ.TownRoles.Act.BREAK_WORD).equals("leader or its Envoy"));
        check("offices: only a member who doesn't lead", dev.primordia.core.civ.TownRoles.officeRefusal(true, false).isEmpty()
                && dev.primordia.core.civ.TownRoles.officeRefusal(false, false).isPresent() && dev.primordia.core.civ.TownRoles.officeRefusal(true, true).isPresent());
        check("roles: one steward per 3 members, at least one", dev.primordia.core.civ.TownRoles.stewardCap(2) == 1
                && dev.primordia.core.civ.TownRoles.stewardCap(6) == 2 && dev.primordia.core.civ.TownRoles.stewardCap(10) == 3);
        check("roles: appoint within the cap", dev.primordia.core.civ.TownRoles.appointRefusal(true, false, false, 0, 4).isEmpty()
                && dev.primordia.core.civ.TownRoles.appointRefusal(true, false, false, 1, 4).isPresent()
                && dev.primordia.core.civ.TownRoles.appointRefusal(false, false, false, 0, 4).isPresent()
                && dev.primordia.core.civ.TownRoles.appointRefusal(true, true, false, 0, 4).isPresent());
        long day = 24L * 60 * 60 * 1000;
        check("roles: a leader away 14 days may be succeeded", dev.primordia.core.civ.TownRoles.leaderAbsent(0 + day, 15 * day)
                && !dev.primordia.core.civ.TownRoles.leaderAbsent(day, 14 * day) && !dev.primordia.core.civ.TownRoles.leaderAbsent(0, 99 * day));
        check("roles: the longest-serving steward succeeds", dev.primordia.core.civ.TownRoles.successor(java.util.Map.of(stew, 50L, cit, 10L)).orElseThrow().equals(cit)
                && dev.primordia.core.civ.TownRoles.successor(java.util.Map.of()).isEmpty());
    }

    static void townsfolk() {
        check("a town without Houses gets no newcomers", Newcomers.places(10, 14, 0, 0, 200) == 0);
        check("places won from rivals stay the players'", Newcomers.places(14, 23, 5, 4, 200) == 4 && Newcomers.places(18, 23, 5, 4, 200) == 0);
        check("they stop at the server's most", Newcomers.places(98, 200, 0, 186, 100) == 2);
        check("a town counts in full to 40 citizens, by half after", dev.primordia.core.civ.TownScale.counted(40) == 40 && dev.primordia.core.civ.TownScale.counted(100) == 70 && dev.primordia.core.civ.TownScale.counted(-1) == 0);
        check("a big town's caps grow slower", TownGoods.dailyCap(Resource.MATERIALS, 100) == 140 && dev.primordia.core.civ.ClaimNodes.cap(100) == 19);
        check("a crowd eats half", dev.primordia.core.tribe.TribeRules.upkeep(20) == 120 && dev.primordia.core.tribe.TribeRules.upkeep(100) == 360);

        var content = TownMood.Band.CONTENT;
        check("nothing keeps them away from a fed town in a fair mood", Newcomers.stop(true, 4, 3, 5, content, false).isEmpty() && Newcomers.stop(true, 4, 3, 5, TownMood.Band.RESTLESS, false).isEmpty());
        check("what does is told, the first to put right first", Newcomers.stop(false, 4, 3, 5, content, false).orElseThrow() == Newcomers.Stop.OFF && Newcomers.stop(true, 0, 0, 0, content, false).orElseThrow() == Newcomers.Stop.HOUSES
                && Newcomers.stop(true, 4, 0, 0, TownMood.Band.WEARY, true).orElseThrow() == Newcomers.Stop.FOOD && Newcomers.stop(true, 4, 0, 5, TownMood.Band.WEARY, true).orElseThrow() == Newcomers.Stop.MOOD
                && Newcomers.stop(true, 4, 0, 5, content, true).orElseThrow() == Newcomers.Stop.RAID && Newcomers.stop(true, 4, 0, 5, content, false).orElseThrow() == Newcomers.Stop.FULL);
        check("one a day, one more for every ten empty places", Newcomers.coming(9, content, false) == 1 && Newcomers.coming(10, content, false) == 2 && Newcomers.coming(35, content, false) == 4);
        check("only one to a Restless town", Newcomers.coming(35, TownMood.Band.RESTLESS, false) == 1);
        check("two more to a Joyful one, and one where the Houses are comfortable", Newcomers.coming(9, TownMood.Band.JOYFUL, false) == 3 && Newcomers.coming(9, TownMood.Band.JOYFUL, true) == 4 && Newcomers.coming(2, TownMood.Band.JOYFUL, true) == 2);
        check("a lost raid scares them off for two days", Newcomers.scared(5, false, 5) && Newcomers.scared(5, false, 6) && !Newcomers.scared(5, false, 7) && !Newcomers.scared(5, true, 5) && !Newcomers.scared(-1, false, 0));
        var from = new java.util.TreeMap<Integer, Integer>();
        var r = new java.util.Random(3);
        for (int i = 0; i < 4000; i++) from.merge(Newcomers.from(r, 2), 1, Integer::sum);
        check("half are the town's own kind while it holds two cities", from.keySet().equals(Set.of(-1, 0, 1)) && Math.abs(from.get(-1) - 2000) < 150);
        check("and all while it holds none", Newcomers.from(r, 0) == -1);

        var q = dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST;
        var home = new dev.primordia.core.civ.CityPlan.Plot(q, 2, 2);
        var across = new dev.primordia.core.civ.CityPlan.Plot(q, 3, 3);
        var far = new dev.primordia.core.civ.CityPlan.Plot(q, 0, 2);
        var wards = dev.primordia.core.civ.WardPlan.NONE;
        check("a Garden in the ward makes a House comfortable", Comfort.of(List.of(at(TownBuilding.HOUSE, home, true), at(TownBuilding.GARDEN, across, true)), home, wards).orElseThrow().equals("garden"));
        check("one still going up doesn't, nor a Temple far off or a Works next door", Comfort.of(List.of(at(TownBuilding.HOUSE, home, true), at(TownBuilding.GARDEN, across, false), at(TownBuilding.TEMPLE, far, true),
                at(TownBuilding.WORKS, new dev.primordia.core.civ.CityPlan.Plot(q, 3, 2), true)), home, wards).isEmpty());
        var lot = new dev.primordia.core.civ.CityPlan.Plot(q, 1, 0);
        check("the lots round the square are one ward", Comfort.of(List.of(at(TownBuilding.TEMPLE, new dev.primordia.core.civ.CityPlan.Plot(q, 0, 1), true)), lot, wards).orElseThrow().equals("temple"));
        var two = List.of(at(TownBuilding.HOUSE, home, true), at(TownBuilding.HOUSE, far, true), at(TownBuilding.GARDEN, across, true));
        check("half of them is not most", Comfort.count(two, wards) == 1 && !Comfort.most(two, wards) && !Comfort.most(List.of(), wards));

        Skill s = Skill.NONE;
        for (int i = 0; i < 4; i++) s = s.day("miner");
        check("four days teach nothing yet, and a day off costs nothing", s.good().isEmpty() && s.day("idle") == s);
        Skill miner = s.day("idle").day("miner");
        check("the fifth does", miner.good().equals("miner") && miner.day("miner") == miner);
        Skill turned = miner.day("guard");
        check("another job starts over, and they stay good at the first until they know it", turned.good().equals("miner") && turned.days() == 1 && turned.day("guard").day("guard").day("guard").day("guard").good().equals("guard"));

        var best = at(TownBuilding.GRANARY, home, true).atLevel(3);
        check("a level 3 Granary helps those who bring food in, a level 2 one nobody", Trade.FEED.times(List.of(best), Set.of()) == 1 && Trade.FEED.times(List.of(best.atLevel(2)), Set.of()) == 0 && Trade.DIG.times(List.of(best), Set.of()) == 0);
        check("what a family gave for good counts once more, and never more than two", Trade.FEED.times(List.of(best), Set.of(Trade.FEED)) == 2 && Trade.FEED.times(List.of(best, best, best), Set.of(Trade.FEED)) == 2);
        check("each trade has its building, and that says so at level 3", java.util.stream.Stream.of(Trade.values()).allMatch(t -> Trade.of(t.building).orElseThrow() == t && !dev.primordia.core.civ.BuildingLevels.gives(t.building, 3).isEmpty())
                && dev.primordia.core.civ.BuildingLevels.gives(TownBuilding.WORKS, 3).contains("miners") && !dev.primordia.core.civ.BuildingLevels.gives(TownBuilding.WORKS, 2).contains("miners"));

        var village = CitySize.VILLAGE;
        var town = CitySize.TOWN;
        check("troops never make a town bigger", CitySize.counted(5, 90, java.util.Optional.of(village)) == Math.max(5, village.citizens));
        check("but they keep the size it has", CitySize.counted(2, 90, java.util.Optional.of(town)) == town.citizens && CitySize.counted(2, 3, java.util.Optional.of(town)) == 3);
        check("its townsfolk always count, and everybody does until its size is known", CitySize.counted(70, 90, java.util.Optional.of(village)) == 70 && CitySize.counted(5, 90, java.util.Optional.empty()) == 90);

        java.util.UUID id = java.util.UUID.randomUUID();
        var jobs = dev.primordia.core.tribe.RoleSkills.TALENTS;
        String own = dev.primordia.core.tribe.KinTalent.gift(id, jobs), poor = dev.primordia.core.tribe.KinTalent.flaw(id, jobs);
        check("what one has learnt takes the place of the gift they were born with", dev.primordia.core.tribe.KinTalent.gift(id, jobs, "fisher").equals("fisher")
                && dev.primordia.core.tribe.KinTalent.gift(id, jobs, "").equals(own) && !dev.primordia.core.tribe.KinTalent.flaw(id, jobs, poor).equals(poor));
        var tribe = dev.primordia.core.tribe.Tribe.found(id, id, "T", new dev.primordia.core.tribe.Tribe.Totem("d", 0, 0, 0),
                new dev.primordia.core.tribe.ChiefCopy(null, Diet.OMNIVORE, Set.of(), dev.primordia.core.progress.StageGoals.Style.KINDRED), 0, 0, 0).storeFood(60, 60).tribe();
        for (int i = 0; i < 4; i++) tribe = tribe.join(java.util.UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, 14);
        check("those who feed themselves take nothing from the store", tribe.dusk(1, true, Set.of()).eaten() == tribe.dusk().eaten() - 6 && tribe.dusk(9, true, Set.of()).eaten() == 0);
        var empty = tribe.takeFood(60);
        int before = empty.population();
        var hungry = java.util.stream.Stream.iterate(empty, t -> t.dusk(0, true, Set.of()).tribe()).skip(1).limit(4).map(dev.primordia.core.tribe.Tribe::population).toList();
        var camp = java.util.stream.Stream.iterate(empty, t -> t.dusk().tribe()).skip(1).limit(3).map(dev.primordia.core.tribe.Tribe::population).toList();
        check("from the second hungry day a town loses one each day: " + hungry, hungry.equals(List.of(before, before - 1, before - 2, before - 3)));
        java.util.UUID friend = java.util.UUID.randomUUID(), first = java.util.UUID.randomUUID(), second = java.util.UUID.randomUUID(), young = java.util.UUID.randomUUID();
        var mixed = empty.moveIn(first, "a", 30).moveIn(second, "a", 30).join(young, dev.primordia.core.tribe.TribeMember.Kind.KIN, 30)
                .join(friend, dev.primordia.core.tribe.TribeMember.Kind.COMPANION, 30).dusk(0, true, Set.of()).tribe();
        check("the newest newcomer leaves a hungry town, before kin and never a friend", mixed.dusk(0, true, Set.of()).left().orElseThrow().equals(second) && mixed.dusk().left().orElseThrow().equals(young));
        check("nor anybody who is out with a player", mixed.dusk(0, true, Set.of(second)).left().orElseThrow().equals(first));
        var others = mixed.members().stream().map(dev.primordia.core.tribe.TribeMember::id).filter(x -> !x.equals(friend)).collect(java.util.stream.Collectors.toSet());
        check("so nobody may leave at all", mixed.dusk(0, true, others).left().isEmpty());
        check("a Granary feeds four of those who bring food in, two of them eight", Trade.fed(20, 1) == 4 && Trade.fed(20, 2) == 8 && Trade.fed(3, 1) == 3 && Trade.fed(20, 0) == 0);
        check("a camp gets its days again after each: " + camp, camp.equals(List.of(before, before - 1, before - 1)));
    }

    private static TownBuilding.Placed at(TownBuilding kind, dev.primordia.core.civ.CityPlan.Plot plot, boolean done) {
        return new TownBuilding.Placed(kind, plot, java.util.UUID.randomUUID(), done);
    }

    static void townChestGoods() {
        check("materials cap is 2 x citizens", TownGoods.dailyCap(Resource.MATERIALS, 20) == 40);
        check("materials cap never under 32, so the first house fits on day one",
                TownGoods.dailyCap(Resource.MATERIALS, 6) == 32 && TownGoods.dailyCap(Resource.MATERIALS, 14) == 32
                        && TownGoods.dailyCap(Resource.MATERIALS, 6) >= dev.primordia.core.civ.TownSteps.FIRST_HOUSE_MATERIALS);
        check("the money cap is 50 per citizen", TownGoods.dailyCap(Resource.WEALTH, 14) == 700);
        check("the chest makes no food or fuel of its own", TownGoods.dailyCap(Resource.FOOD, 16) == 0 && TownGoods.dailyCap(Resource.FUEL, 16) == 0);
        check("co-op adds 25% per extra player", TownGoods.dailyCap(Resource.WEALTH, 16, 2) == 1000 && TownGoods.dailyCap(Resource.WEALTH, 16, 3) == 1200);
        check("co-op stops at double", TownGoods.dailyCap(Resource.WEALTH, 16, 5) == 1600 && TownGoods.dailyCap(Resource.WEALTH, 16, 8) == 1600);
        check("festival food is 120 in tribe food points", TownGoods.FESTIVAL_FOOD == 120);

        var log = new TownGoods.Value(Resource.MATERIALS, 4, 1);
        var emerald = new TownGoods.Value(Resource.WEALTH, dev.primordia.core.money.MoneyRules.EMERALD, 1);
        check("a stack of 10 logs with room 100 makes 40", TownGoods.convert(log, 10, 100).equals(new TownGoods.Converted(10, 40)));
        check("the last lot may overfill: room 26 takes 7 logs (28)", TownGoods.convert(log, 10, 26).equals(new TownGoods.Converted(7, 28)));
        check("an emerald makes 50, as at a Trade Post", TownGoods.convert(emerald, 9, 100).equals(new TownGoods.Converted(2, 100)));
        check("3 ingots of gold wait for a fourth past the cap", TownGoods.convert(new TownGoods.Value(Resource.WEALTH, 25, 4), 3, 100).equals(TownGoods.Converted.NONE));
        check("no room, nothing used", TownGoods.convert(log, 64, 0).equals(TownGoods.Converted.NONE));
        boolean refused;
        try { new TownGoods.Value(Resource.FOOD, 1, 1); refused = false; } catch (IllegalArgumentException e) { refused = true; }
        check("food is not a chest good (it goes to the tribe's store)", refused);

        // 14 citizens, solo: 32 materials at full value (8 logs), then the 14 band at a quarter value: 4 logs make 4,
        // and the last lot overfills it to 16 (16 logs). Then logs wait.
        var in = TownGoods.intake(TownGoods.Ledger.EMPTY, log, 64, 14, 1, 3);
        check("a stack of logs fills the cap, then the quarter band", in.ledger().amount(Resource.MATERIALS) == 32 + 16 && in.itemsUsed() == 8 + 16);
        check("a chest last filled on a later day, as in a world from when sleep moved it on, starts afresh", in.ledger().takenToday(Resource.MATERIALS, 2) == 0 && in.ledger().overflowToday(Resource.MATERIALS, 2) == 0);
        check("the quarter band is tracked apart from the cap", in.ledger().takenToday(Resource.MATERIALS, 3) == 32
                && in.ledger().overflowToday(Resource.MATERIALS, 3) == 16);
        var again = TownGoods.intake(in.ledger(), log, 64, 14, 1, 3);
        check("past both bands, items wait", again.itemsUsed() == 0);
        var tomorrow = TownGoods.intake(in.ledger(), log, 64, 14, 1, 4);
        check("a new day opens both bands again", tomorrow.ledger().amount(Resource.MATERIALS) == 2 * (32 + 16));
        var gems = TownGoods.intake(TownGoods.Ledger.EMPTY, emerald, 128, 14, 1, 3);
        check("emeralds: 14 at 50, then 14 more at a quarter, all of it money for the fund and none for the store",
                gems.money() == 14 * 50 + 14 * 50 && gems.itemsUsed() == 14 + 56 && gems.ledger().amount(Resource.WEALTH) == 0
                        && TownGoods.intake(gems.ledger(), emerald, 64, 14, 1, 3).money() == 0);

        var l = TownGoods.Ledger.EMPTY.takeIn(Resource.MATERIALS, 30, 3);
        check("taking in counts toward today", l.amount(Resource.MATERIALS) == 30 && l.room(Resource.MATERIALS, 16, 3) == 2);
        check("money has its own cap", l.room(Resource.WEALTH, 16, 3) == 800);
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

    static void civGuide() {
        var lvl2 = dev.primordia.core.civ.TownLevel.costOf(2);
        var fresh = new dev.primordia.core.civ.TownSteps.State(false, 14, 0, 0, 28, 0);
        var rung = new dev.primordia.core.civ.TownSteps.State(false, 14, 40, 28, 28, 1);
        var far = new dev.primordia.core.civ.CivGuide.City("Elvale", RivalTrait.HERMIT, false, false, Bar.TRADE, 0, 100, false, false, false, 420, "north");
        var near = new dev.primordia.core.civ.CivGuide.City("Ashford", RivalTrait.MERCHANT, false, false, Bar.TRADE, 0, 100, false, false, false, 330, "east");
        java.util.function.BiFunction<dev.primordia.core.civ.TownSteps.State, List<dev.primordia.core.civ.CivGuide.City>, dev.primordia.core.civ.CivGuide.State> at =
                (town, cities) -> new dev.primordia.core.civ.CivGuide.State(town, 0, cities.size(), false, false, 0, false, lvl2, 0, cities);

        var pinned = dev.primordia.core.civ.CivGuide.stageGoal(at.apply(fresh, List.of(far, near))).orElseThrow();
        check("the pinned line names the first city until it is won", pinned.text().equals("Goal: win your first city") && pinned.need() == 1);
        var one = dev.primordia.core.civ.CivGuide.stageGoal(new dev.primordia.core.civ.CivGuide.State(fresh, 1, 2, false, false, 0, false, lvl2, 0, List.of(far, near))).orElseThrow();
        check("and then counts the cities", one.text().startsWith("Goal: win every rival city") && one.text().endsWith("(1/2)") && one.need() == 2 && one.text().length() <= 80);
        check("no pinned line without an Atlas", dev.primordia.core.civ.CivGuide.stageGoal(at.apply(fresh, List.of())).isEmpty());

        var first = dev.primordia.core.civ.CivGuide.steps(at.apply(fresh, List.of(far, near)));
        check("a new founder reads one step: the Town Chest", first.size() == 1 && first.get(0).text().startsWith("Fill a Town Chest"));

        var next = dev.primordia.core.civ.CivGuide.steps(at.apply(rung, List.of(far, near)));
        check("after level 1: a house, the nearest city, then the next level", next.size() == 3 && next.get(0).text().startsWith("Build a House")
                && next.get(1).text().equals("Visit a rival city: 330 blocks east (use your Atlas)") && next.get(2).text().startsWith("Level 2 needs money"));
        check("goal lines fit two HUD lines", next.stream().allMatch(g -> g.text().length() <= 80) && pinned.text().length() <= 80);

        var met = new dev.primordia.core.civ.CivGuide.City("Elvale", RivalTrait.MARTIAL, true, false, Bar.TRADE, 0, 100, false, false, false, 420, "north");
        var builtUp = new dev.primordia.core.civ.CivGuide.State(rung, 0, 2, false, false, 1, false, lvl2, 450, List.of(met, near));
        var win = dev.primordia.core.civ.CivGuide.steps(builtUp);
        check("a met city comes before an unmet one, with one named way in", win.get(0).text().equals("Win Elvale with festivals: first build a Temple from the Town Hall"));
        check("450 is not enough money for level 2, which asks 500", win.get(1).text().startsWith("Level 2 needs money") && win.get(1).have() == 450 && win.get(1).need() == 500);
        for (var e : java.util.Map.of(RivalTrait.MERCHANT, Bar.TRADE, RivalTrait.BUILDER, Bar.TRADE, RivalTrait.DEVOUT, Bar.FORCE, RivalTrait.HERMIT, Bar.FORCE, RivalTrait.MARTIAL, Bar.SWAY).entrySet())
            check("the way named first is the easiest there: " + e.getKey(), CivGuide.firstMove(e.getKey(), true).equals(CivGuide.firstMove(e.getValue())));

        var going = new dev.primordia.core.civ.CivGuide.City("Ashford", RivalTrait.MERCHANT, true, false, Bar.TRADE, 35, 100, true, false, false, 330, "east");
        var prog = dev.primordia.core.civ.CivGuide.city(new dev.primordia.core.civ.CivGuide.State(rung, 0, 2, false, false, 1, false, lvl2, 450, List.of(met, going))).orElseThrow();
        check("the city furthest along is the one to work on, with its fullest bar", prog.text().startsWith("Win Ashford: trade 35 of 100") && prog.have() == 35 && prog.need() == 100);

        var held = new dev.primordia.core.civ.CivGuide.City("Ashford", RivalTrait.MERCHANT, true, true, Bar.TRADE, 100, 100, true, false, false, 330, "east");
        var all = new dev.primordia.core.civ.CivGuide.State(rung, 1, 1, false, false, 3, true, lvl2, 450, List.of(held));
        check("every city won: build the Spire", dev.primordia.core.civ.CivGuide.steps(all).get(0).text().startsWith("Build the Unity Spire")
                && dev.primordia.core.civ.CivGuide.stageGoal(all).orElseThrow().text().startsWith("Goal: raise the last banner"));
        var done = new dev.primordia.core.civ.CivGuide.State(rung, 1, 1, true, true, 3, true, lvl2, 450, List.of(held));
        check("the last banner raised: nothing pinned, no steps", dev.primordia.core.civ.CivGuide.stageGoal(done).isEmpty() && dev.primordia.core.civ.CivGuide.steps(done).isEmpty());

        check("no hints before level 1", dev.primordia.core.civ.CivGuide.hints(at.apply(fresh, List.of(far))).isEmpty());
        check("before the first city is won the lessons do the telling, and no hint does",
                dev.primordia.core.civ.CivGuide.hints(new dev.primordia.core.civ.CivGuide.State(rung, 0, 2, false, false, 1, false, lvl2, 450, List.of(met, going))).isEmpty());
        check("the first city won says what is left", dev.primordia.core.civ.CivGuide.hints(new dev.primordia.core.civ.CivGuide.State(rung, 1, 2, false, false, 1, false, lvl2, 450, List.of(met, held)))
                .equals(List.of(dev.primordia.core.civ.CivGuide.Hint.WON)));
        String lang;
        try {
            lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        for (String role : dev.primordia.core.civ.rival.CityFolkLook.ROLES) check("a label can say " + role, lang.contains("\"primordia.look.city_role." + role + "\""));
        check("a role without words is a citizen", dev.primordia.core.civ.rival.CityFolkLook.known("nobody").equals("citizen") && dev.primordia.core.civ.rival.CityFolkLook.known("colosseum_keeper").equals("colosseum_keeper"));
        for (var h : dev.primordia.core.civ.CivGuide.Hint.values()) check("lang has hint " + h.id, lang.contains("\"primordia.msg.civ.hints." + h.id + "\""));
        for (String id : dev.primordia.core.civ.CivTopics.pages()) check("lang has the hint and title of " + id, lang.contains("\"primordia.msg.civ.hints." + id + "\"")
                && lang.contains("\"primordia.msg.civ.hints." + id + ".title\""));
    }

    /** The four introductions at a first city: one at a time, in order, each with one line for what comes next. */
    static void firstCityLessons() {
        var W = CivLesson.WELLSPRING; var T = CivLesson.TOWN; var V = CivLesson.VEHICLE; var C = CivLesson.CITY;
        var none = CivLesson.Site.NONE; var raising = CivLesson.Site.RAISING; var alone = CivLesson.Site.ALONE; var ready = CivLesson.Site.READY;
        var fresh = new TownSteps.State(false, 14, 0, 0, 28, 0);
        var rung = new TownSteps.State(false, 14, 40, 28, 28, 1);
        var hungry = new TownSteps.State(true, 14, 40, 28, 28, 1);
        java.util.function.Function<CivLesson.Haul, CivLesson.Spring> far = h -> new CivLesson.Spring(h, 210, "south-east", false, false), by = h -> new CivLesson.Spring(h, 5, "north", false, false);
        java.util.function.BiFunction<TownSteps.State, CivLesson.Spring, CivLesson.Facts> spring = (town, s) ->
                new CivLesson.Facts(town, java.util.Optional.ofNullable(s), 0, 0, none, false, none, false, 0, 0, java.util.Optional.empty(), false, 0, false, java.util.Optional.empty());
        java.util.function.BiFunction<CivLesson.Site, Integer, CivLesson.Facts> town = (works, houses) ->
                new CivLesson.Facts(rung, java.util.Optional.empty(), 1, houses, works, false, none, false, 0, 0, java.util.Optional.empty(), false, 0, false, java.util.Optional.empty());
        java.util.function.BiFunction<CivLesson.Site, int[], CivLesson.Facts> yard = (site, v) ->
                new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, site, true, v[0], v[1], java.util.Optional.empty(), false, 0, false, java.util.Optional.empty());
        var elvale = new CivGuide.City("Elvale", RivalTrait.HERMIT, true, false, Bar.TRADE, 0, 100, false, false, false, 420, "north");
        var going = new CivGuide.City("Elvale", RivalTrait.HERMIT, true, false, Bar.TRADE, 35, 100, true, false, false, 420, "north");
        java.util.function.Function<Bar, CivLesson.Facts> city = way -> new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32,
                java.util.Optional.of(elvale), false, 0, false, java.util.Optional.ofNullable(way));

        var done = java.util.EnumSet.noneOf(CivLesson.class);
        check("the wellspring comes first", CivLesson.open(spring.apply(fresh, far.apply(CivLesson.Haul.CLAIM)), done::contains).orElseThrow() == W);
        check("a town with none to have goes on to the next", CivLesson.open(spring.apply(fresh, null), done::contains).orElseThrow() == T);
        done.add(W);
        done.add(T);
        check("a vehicle waits until the town can pay for a Workshop", CivLesson.open(town.apply(ready, 1), done::contains).isEmpty());
        check("and nothing jumps ahead of it", CivLesson.open(new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, none, false, 0, 0,
                java.util.Optional.of(elvale), false, 0, false, java.util.Optional.empty()), done::contains).isEmpty());
        check("then it opens", CivLesson.open(yard.apply(none, new int[]{0, 0}), done::contains).orElseThrow() == V);
        done.add(V);
        check("winning a city waits until one is met", CivLesson.open(yard.apply(ready, new int[]{1, 32}), done::contains).isEmpty()
                && CivLesson.open(city.apply(null), done::contains).orElseThrow() == C);
        done.add(C);
        check("and then there are no more", CivLesson.open(city.apply(null), done::contains).isEmpty());

        check("a load brought home is told by whoever brings it", !W.finished(spring.apply(rung, far.apply(CivLesson.Haul.HOME))));
        check("a Works beside a House is done at the dawn it pays", !T.finished(town.apply(ready, 1)) && T.finished(yard.apply(none, new int[]{0, 0})));
        check("a vehicle once it is driven", !V.finished(yard.apply(ready, new int[]{1, CivLesson.DRIVE - 1})) && V.finished(yard.apply(ready, new int[]{1, CivLesson.DRIVE})));
        var ahead = new CivLesson.Facts(fresh, java.util.Optional.empty(), 0, 0, none, false, none, false, 0, 0, java.util.Optional.empty(), true, 1, false, java.util.Optional.empty());
        check("a town that holds a city has had them all", java.util.Arrays.stream(CivLesson.values()).filter(CivLesson::first).allMatch(l -> l.had(ahead)));
        check("a new one has had none", java.util.Arrays.stream(CivLesson.values()).noneMatch(l -> l.had(spring.apply(fresh, far.apply(CivLesson.Haul.CLAIM)))));

        var lines = new java.util.ArrayList<String>();
        java.util.function.BiFunction<CivLesson, CivLesson.Facts, String> says = (l, f) -> {
            String line = l.line(f).text();
            lines.add(line);
            return line;
        };
        check("the way to the wellspring", says.apply(W, spring.apply(fresh, far.apply(CivLesson.Haul.CLAIM))).equals("Claim the wellspring: 210 blocks south-east"));
        check("the post at it", says.apply(W, spring.apply(fresh, by.apply(CivLesson.Haul.CLAIM))).startsWith("Place your Claim Post here"));
        check("back to it", says.apply(W, spring.apply(fresh, far.apply(CivLesson.Haul.LOAD))).startsWith("Fetch spice"));
        check("an armful", says.apply(W, spring.apply(fresh, by.apply(CivLesson.Haul.LOAD))).equals("Stand still by it to load an armful"));
        check("a cave first", says.apply(W, spring.apply(fresh, new CivLesson.Spring(CivLesson.Haul.LOAD, 5, "north", true, false))).startsWith("Dig down"));
        check("an empty one", says.apply(W, spring.apply(fresh, new CivLesson.Spring(CivLesson.Haul.LOAD, 5, "north", false, true))).contains("dawn"));
        check("and home", says.apply(W, spring.apply(fresh, far.apply(CivLesson.Haul.HOME))).equals("Carry your load home: 210 blocks south-east"));
        check("hungry citizens go ahead of all", says.apply(W, spring.apply(hungry, far.apply(CivLesson.Haul.CLAIM))).startsWith("Feed") && says.apply(C,
                new CivLesson.Facts(hungry, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.of(elvale), false, 0, false, java.util.Optional.empty())).startsWith("Feed"));
        check("the chest is the first line of the town's lesson", says.apply(T, spring.apply(fresh, null)).startsWith("Fill a Town Chest"));
        check("a House, then a Works beside it", says.apply(T, town.apply(none, 0)).startsWith("Build a House") && says.apply(T, town.apply(none, 1)).startsWith("Put a Works beside a House"));
        check("a Works with no House", says.apply(T, town.apply(alone, 0)).startsWith("Build a House beside your Works"));
        check("one going up, and one that waits for dawn", says.apply(T, town.apply(raising, 1)).contains("raising") && says.apply(T, town.apply(ready, 1)).contains("dawn"));
        check("a Workshop, a vehicle, and the drive", says.apply(V, yard.apply(none, new int[]{0, 0})).startsWith("Build a Workshop") && says.apply(V, yard.apply(raising, new int[]{0, 0})).contains("raising")
                && says.apply(V, yard.apply(ready, new int[]{0, 0})).equals("Build a vehicle at the Workshop") && V.line(yard.apply(ready, new int[]{1, 10})).have() == 10);
        check("or save up for it", says.apply(V, new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, false, 0, 0, java.util.Optional.empty(), false, 0, false,
                java.util.Optional.empty())).startsWith("Save up for a vehicle"));
        check("a city's card first", says.apply(C, city.apply(null)).startsWith("See how to win Elvale"));
        for (Bar b : Bar.values()) check("then the first move of the way picked: " + b, says.apply(C, city.apply(b)).equals("Win Elvale " + CivGuide.firstMove(b)));
        for (Bar b : Bar.values()) check("the tribe on its doorstep goes first: " + b, says.apply(C, new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32,
                java.util.Optional.of(elvale), false, 0, true, java.util.Optional.of(b), java.util.Optional.of("Reedfolk"), CivLesson.Nation.NONE)).contains("the Reedfolk"));
        check("and its bar once it has begun", says.apply(C, new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.of(going), false, 0, false,
                java.util.Optional.of(Bar.TRADE))).startsWith("Win Elvale: trade 35 of 100"));

        // Once a city is won: see to it, hear its neighbour, hold it.
        var G = CivLesson.GOVERN; var R = CivLesson.RULER; var H = CivLesson.HOLD;
        java.util.function.Function<CivLesson.Nation, CivLesson.Facts> nation = n -> new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.empty(), true, 1,
                true, java.util.Optional.empty(), java.util.Optional.empty(), n);
        java.util.function.BiFunction<Integer, Boolean, CivLesson.Nation> won = (d, governed) -> new CivLesson.Nation(java.util.Optional.of(new CivLesson.Won("Aurmark", d, "south-east", governed, true)),
                java.util.Optional.empty(), java.util.Optional.empty());
        java.util.function.Function<Boolean, CivLesson.Nation> visit = heard -> new CivLesson.Nation(won.apply(10, true).won(), java.util.Optional.of(new CivLesson.Visit("Marrowen of Kessia", 1240, "south-east", heard)), java.util.Optional.empty());
        java.util.function.Function<CivLesson.Move, CivLesson.Nation> move = m -> new CivLesson.Nation(won.apply(10, true).won(), visit.apply(true).visit(), java.util.Optional.of(m));
        check("nothing after the first city until one is won", CivLesson.open(nation.apply(CivLesson.Nation.NONE), done::contains).isEmpty());
        check("then seeing to it", CivLesson.open(nation.apply(won.apply(10, false)), done::contains).orElseThrow() == G && !G.finished(nation.apply(won.apply(10, false))) && G.finished(nation.apply(won.apply(10, true))));
        check("holding a city says nothing of having run it", !G.had(nation.apply(won.apply(10, false))) && !R.had(nation.apply(won.apply(10, true))));
        done.add(G);
        check("then the ruler, once they come", CivLesson.open(nation.apply(won.apply(10, true)), done::contains).isEmpty() && CivLesson.open(nation.apply(visit.apply(false)), done::contains).orElseThrow() == R
                && !R.finished(nation.apply(visit.apply(false))) && R.finished(nation.apply(visit.apply(true))));
        done.add(R);
        var first = new CivLesson.Move("Kessia", "Aurmark", Bar.TRADE, true, false, true);
        check("then their move, until it is over", CivLesson.open(nation.apply(move.apply(first)), done::contains).orElseThrow() == H && !H.finished(nation.apply(move.apply(first)))
                && H.finished(nation.apply(move.apply(new CivLesson.Move("Kessia", "Aurmark", Bar.TRADE, false, true, true)))));
        check("at its Hall what to do, and far off the way there", says.apply(G, nation.apply(won.apply(10, false))).startsWith("Use Aurmark's Hall") && says.apply(G, nation.apply(won.apply(1240, false))).endsWith("1240 blocks south-east"));
        var ruined = nation.apply(new CivLesson.Nation(java.util.Optional.of(new CivLesson.Won("Hintermoorwick", 10, "south-east", false, false)), java.util.Optional.empty(), java.util.Optional.empty()));
        check("a city in ruins is only governed", says.apply(G, ruined).contains("hero") && !says.apply(G, ruined).contains("place a building"));
        check("the ruler's name and the way", says.apply(R, nation.apply(visit.apply(false))).startsWith("Hear Marrowen of Kessia out"));
        check("a move is announced", says.apply(H, nation.apply(move.apply(first))).contains("Atlas"));
        for (Bar b : Bar.values()) for (boolean hero : new boolean[]{true, false})
            check("each way has its answer, and a hero only where one can go: " + b, says.apply(H, nation.apply(move.apply(new CivLesson.Move("Kessia", "Aurmark", b, false, false, hero)))).contains("hero") == hero);

        done.add(H);
        var O = CivLesson.ROUTE; var S = CivLesson.SAIL;
        java.util.function.Function<CivLesson.Reach, CivLesson.Facts> reach = r -> nation.apply(new CivLesson.Nation(won.apply(10, true).won(), java.util.Optional.empty(), java.util.Optional.empty(), false, true, r));
        java.util.function.BiFunction<Integer, Integer, CivLesson.Facts> sea = (d, boats) -> reach.apply(new CivLesson.Reach(java.util.Optional.of("Aurmark"), true, java.util.Optional.of(new CivLesson.Shore(d, "north-west")), boats));
        var inland = reach.apply(new CivLesson.Reach(java.util.Optional.of("Aurmark"), false, java.util.Optional.empty(), 0));
        check("then goods that go without them", CivLesson.open(inland, done::contains).orElseThrow() == O && !O.finished(inland));
        check("a route first, then a crew", says.apply(O, inland).startsWith("Open a trade route with Aurmark") && says.apply(O, sea.apply(300, 0)).startsWith("Send a crew to Aurmark"));
        var unvisited = nation.apply(new CivLesson.Nation(won.apply(10, true).won(), java.util.Optional.empty(), java.util.Optional.empty(), false, false, inland.nation().reach()));
        var came = nation.apply(new CivLesson.Nation(won.apply(10, true).won(), visit.apply(false).visit(), java.util.Optional.empty(), false, true, inland.nation().reach()));
        check("no ruler who could come holds nothing up", CivLesson.open(unvisited, l -> l.ordinal() <= G.ordinal()).orElseThrow() == O);
        check("one who could is waited for, and goes first once there", CivLesson.open(inland, l -> l.ordinal() <= G.ordinal()).isEmpty() && CivLesson.open(came, l -> l.ordinal() <= G.ordinal()).orElseThrow() == R);
        done.add(O);
        check("then a boat, where there is a shore", CivLesson.open(sea.apply(1240, 0), done::contains).orElseThrow() == S && CivLesson.open(inland, done::contains).isEmpty());
        check("the way to the water, the Workshop by it, then the crossing", says.apply(S, sea.apply(1240, 0)).endsWith("1240 blocks north-west") && says.apply(S, sea.apply(10, 0)).contains("here")
                && says.apply(S, sea.apply(10, 1)).startsWith("Sail"));
        check("a town with boats has sailed", S.had(sea.apply(10, 1)) && !S.had(sea.apply(10, 0)) && !O.had(inland));

        done.add(S);
        var F = CivLesson.FLY;
        java.util.function.BiFunction<Integer, Integer, CivLesson.Facts> sky = (craft, flown) -> reach.apply(new CivLesson.Reach(java.util.Optional.of("Aurmark"), true, java.util.Optional.empty(), 0, true, craft, flown));
        check("nothing flies before the cities for it", CivLesson.open(inland, done::contains).isEmpty() && CivLesson.open(sky.apply(0, 0), done::contains).orElseThrow() == F);
        check("build it, fly it, land it", says.apply(F, sky.apply(0, 0)).startsWith("Build something") && F.line(sky.apply(1, 80)).have() == 80 && says.apply(F, sky.apply(1, 200)).startsWith("Come down"));
        check("a town that flies already has flown", F.had(sky.apply(1, 0)) && !F.had(sky.apply(0, 0)));

        // The sixth city: how it can end, whatever came before and never had its moment.
        var E = CivLesson.ENDINGS;
        java.util.function.BiFunction<Boolean, Boolean, CivLesson.Facts> end = (stone, seen) -> new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.empty(), true, 5,
                true, java.util.Optional.empty(), java.util.Optional.empty(), won.apply(10, true), java.util.Optional.of(new CivLesson.End(stone, seen)));
        check("the endings wait for no move that never came", CivLesson.open(end.apply(false, false), l -> l.ordinal() < H.ordinal()).orElseThrow() == E);
        check("but for one that is under way", CivLesson.open(new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.empty(), true, 5, true, java.util.Optional.empty(),
                java.util.Optional.empty(), move.apply(first), java.util.Optional.of(new CivLesson.End(false, false))), l -> l.ordinal() < H.ordinal()).orElseThrow() == H);
        check("and go ahead of a crew nobody sent", CivLesson.open(new CivLesson.Facts(rung, java.util.Optional.empty(), 1, 1, ready, true, ready, true, 1, 32, java.util.Optional.empty(), true, 5, true, java.util.Optional.empty(),
                java.util.Optional.empty(), inland.nation(), java.util.Optional.of(new CivLesson.End(false, false))), l -> l.ordinal() <= H.ordinal()).orElseThrow() == E);
        check("looking at them is all there is to it", !E.finished(end.apply(false, false)) && E.finished(end.apply(false, true)) && !E.had(end.apply(true, false)));
        check("from the Spire Stone where one stands", says.apply(E, end.apply(true, false)).contains("Spire Stone") && says.apply(E, end.apply(false, false)).contains("Towns page"));
        var near = new dev.primordia.core.civ.EndingSteps.Left("Elvale", false, false, 100); var bound = new dev.primordia.core.civ.EndingSteps.Left("Hintermoorwick", false, true, 900);
        var warm = new dev.primordia.core.civ.EndingSteps.Left("Hintermoorwick", true, false, 2000);
        for (var l : List.of(near, bound, warm)) lines.add(dev.primordia.core.civ.EndingSteps.ally(List.of(l)).orElseThrow().text());
        check("a union goes on with the city that needs least", dev.primordia.core.civ.EndingSteps.ally(List.of(near, bound, warm)).orElseThrow().text().startsWith("Offer the ruler of Hintermoorwick")
                && dev.primordia.core.civ.EndingSteps.ally(List.of(near, bound)).orElseThrow().text().contains("has a treaty") && dev.primordia.core.civ.EndingSteps.ally(List.of()).isEmpty());
        lines.add(dev.primordia.core.civ.EndingSteps.ready("The Grand Bargain").text());

        for (var n : List.of(new CivGuide.Now(true, false, false, "", "", ""), new CivGuide.Now(false, true, false, "", "", ""), new CivGuide.Now(true, false, false, "", "", "Elvale"))) lines.add(CivGuide.urgent(n).orElseThrow().text());
        var small = CivGuide.small(new CivGuide.Now(false, false, true, "Broken Gates at the Hall (16,000)", "Elvale", ""));
        check("each small first has its line", small.size() == 3 && CivGuide.small(CivGuide.Now.NOTHING).isEmpty() && CivGuide.urgent(CivGuide.Now.NOTHING).isEmpty());
        small.forEach(g -> lines.add(g.text()));
        for (String line : lines) check("fits the tracker: " + line, line.length() <= 80);
        var pages = dev.primordia.core.journal.JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals("civilization")).findFirst().orElseThrow().pages();
        for (CivLesson l : CivLesson.values()) check("has a page in the Town chapter: " + l, pages.contains(l.page));
    }

    /** The larger systems come one at a time, each once it has something to act on. */
    static void systemsComeOneAtATime() {
        var none = java.util.Set.<String>of();
        var fresh = new dev.primordia.core.civ.CivTopics.Facts(1, 0, false, 0, false, false, false, false, false, false, 1, CitySize.VILLAGE, false, false);
        check("nothing before a building stands", dev.primordia.core.civ.CivTopics.next(fresh, none::contains).isEmpty());
        var house = new dev.primordia.core.civ.CivTopics.Facts(1, 1, true, 0, false, false, false, false, false, false, 1, CitySize.VILLAGE, false, false);
        check("the first building brings crews", dev.primordia.core.civ.CivTopics.next(house, none::contains).orElseThrow() == dev.primordia.core.civ.CivTopics.CREWS);
        check("then an empty House brings the townsfolk", dev.primordia.core.civ.CivTopics.next(house, java.util.Set.of("crews")::contains).orElseThrow() == dev.primordia.core.civ.CivTopics.TOWNSFOLK);
        var grown = new dev.primordia.core.civ.CivTopics.Facts(5, 9, true, 2, true, true, true, true, true, true, 3, CitySize.CITY, true, false);
        var met = new java.util.ArrayList<String>();
        for (var next = dev.primordia.core.civ.CivTopics.next(grown, met::contains); next.isPresent(); next = dev.primordia.core.civ.CivTopics.next(grown, met::contains)) met.add(next.get().page);
        check("a grown town meets each once, in order", met.equals(dev.primordia.core.civ.CivTopics.pages()));
        check("with a lesson open only a fight comes", dev.primordia.core.civ.CivTopics.next(grown, none::contains, true).orElseThrow() == dev.primordia.core.civ.CivTopics.WAR_MAP
                && dev.primordia.core.civ.CivTopics.next(house, none::contains, true).isEmpty());
        var camped = new dev.primordia.core.civ.CivTopics.Facts(5, 9, true, 2, true, true, true, true, true, true, 3, CitySize.CITY, true, true);
        check("at a siege camp vehicles come right after the war map, even in a lesson", dev.primordia.core.civ.CivTopics.next(camped, none::contains).orElseThrow() == dev.primordia.core.civ.CivTopics.WAR_MAP
                && dev.primordia.core.civ.CivTopics.next(camped, java.util.Set.of("war_map")::contains).orElseThrow() == dev.primordia.core.civ.CivTopics.SIEGE_VEHICLES
                && dev.primordia.core.civ.CivTopics.next(camped, java.util.Set.of("war_map")::contains, true).orElseThrow() == dev.primordia.core.civ.CivTopics.SIEGE_VEHICLES
                && dev.primordia.core.civ.CivTopics.next(grown, java.util.Set.of("war_map", "meeting")::contains, true).isEmpty());
        check("the one told of waits until its page is read", dev.primordia.core.civ.CivTopics.waits(house, java.util.Set.of("crews")::contains).orElseThrow() == dev.primordia.core.civ.CivTopics.CREWS
                && dev.primordia.core.civ.CivTopics.waits(house, none::contains).isEmpty());
        var led = new dev.primordia.core.civ.CivTopics.Facts(1, 1, true, 0, false, false, true, false, false, false, 1, CitySize.VILLAGE, false, false);
        check("or the player does what it is about", dev.primordia.core.civ.CivTopics.waits(led, java.util.Set.of("crews")::contains).isEmpty());
        check("or its moment has passed", dev.primordia.core.civ.CivTopics.waits(house, java.util.Set.of("war_map")::contains).isEmpty());
        check("a town below level 1 meets none", dev.primordia.core.civ.CivTopics.next(new dev.primordia.core.civ.CivTopics.Facts(0, 9, true, 2, true, true, true, true, true, true, 3, CitySize.CITY, true, false), none::contains).isEmpty());
        var town = dev.primordia.core.journal.JournalGuide.CHAPTERS.stream().filter(c -> c.id().equals("civilization")).findFirst().orElseThrow().pages();
        check("each has a page in the Town chapter", town.containsAll(met));
        check("a page reads \"later\" until it is met, and can be read before", dev.primordia.core.civ.CivTopics.later("wards", none) && !dev.primordia.core.civ.CivTopics.later("wards", java.util.Set.of("wards"))
                && !dev.primordia.core.civ.CivTopics.later("town", none));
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
        check("no money line where a level costs none", dev.primordia.core.civ.TownLevel.needs(0, enough).size() == 2);
        int[] asks = {0, 500, 1500, 4000, 8000};
        for (int l = 1; l <= 5; l++) check("level " + l + " costs " + asks[l - 1] + " money", dev.primordia.core.civ.TownLevel.costOf(l).get().money() == asks[l - 1]);
        check("a rival city's own levels cost it what they did", dev.primordia.core.civ.TownLevel.cityMoney(2) == 250 && dev.primordia.core.civ.TownLevel.cityMoney(5) == 1500);
        check("old Cheer is 70 money each", dev.primordia.core.civ.CheerRules.worth(7, 1) == 490);
        check("but only what the levels to come would have asked", dev.primordia.core.civ.CheerRules.worth(999, 0) == 10_500 && dev.primordia.core.civ.CheerRules.worth(999, 1) == 10_500
                && dev.primordia.core.civ.CheerRules.worth(999, 3) == 115 * 70 && dev.primordia.core.civ.CheerRules.worth(999, 4) == 4_900 && dev.primordia.core.civ.CheerRules.worth(999, 5) == 0);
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
        check("the Hall stands in the middle of a 21 x 21 square", dev.primordia.core.civ.CityPlan.partAt(0, 0, 2) == dev.primordia.core.civ.CityPlan.Part.PLAZA
                && dev.primordia.core.civ.CityPlan.partAt(10, -10, 2) == dev.primordia.core.civ.CityPlan.Part.PLAZA && dev.primordia.core.civ.CityPlan.partAt(11, 0, 2) != dev.primordia.core.civ.CityPlan.Part.PLAZA);
        check("5-wide avenues run out along the axes", dev.primordia.core.civ.CityPlan.partAt(2, 30, 4) == dev.primordia.core.civ.CityPlan.Part.AVENUE
                && dev.primordia.core.civ.CityPlan.partAt(-30, -2, 4) == dev.primordia.core.civ.CityPlan.Part.AVENUE && dev.primordia.core.civ.CityPlan.partAt(3, 30, 4) == dev.primordia.core.civ.CityPlan.Part.VERGE);
        check("the inner street and the wall street", dev.primordia.core.civ.CityPlan.partAt(19, 25, 4) == dev.primordia.core.civ.CityPlan.Part.STREET
                && dev.primordia.core.civ.CityPlan.partAt(25, 36, 4) == dev.primordia.core.civ.CityPlan.Part.STREET && dev.primordia.core.civ.CityPlan.partAt(25, 39, 4) == dev.primordia.core.civ.CityPlan.Part.OUTSIDE);
        check("the ground north of the square is kept for the Hall", dev.primordia.core.civ.CityPlan.partAt(6, -14, 4) == dev.primordia.core.civ.CityPlan.Part.HALL
                && dev.primordia.core.civ.CityPlan.partAt(6, 14, 4) == dev.primordia.core.civ.CityPlan.Part.PLOT);
        var first = dev.primordia.core.civ.CityPlan.plotAt(14, 6, 2);
        check("a frame lot sits beside the square", first.isPresent() && first.get().ex() == 1 && first.get().ez() == 0
                && first.get().quarter() == dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST);
        check("plots are 7x7", dev.primordia.core.civ.CityPlan.plotAt(11, 4, 2).equals(first) && dev.primordia.core.civ.CityPlan.plotAt(17, 10, 2).equals(first)
                && dev.primordia.core.civ.CityPlan.plotAt(18, 10, 2).isEmpty());
        check("quarters are the districts", dev.primordia.core.civ.CityPlan.plotAt(-14, -6, 2).get().quarter() == dev.primordia.core.civ.CityPlan.Quarter.NORTH_WEST);
        check("a village's grid is the frame lots", dev.primordia.core.civ.CityPlan.plotAt(24, 8, 2).isEmpty() && dev.primordia.core.civ.CityPlan.plotAt(24, 8, 4).isPresent());
        check("10 frame lots, 58 plots in all, as the spec counts", dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.VILLAGE.rings).size() == 10
                && dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.TOWN.rings).size() == 58
                && dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.civ.CitySize.CITY.rings).size() == 58);
        boolean cornersMatch = true, onGrid = true;
        for (var plot : dev.primordia.core.civ.CityPlan.plots(4)) {
            for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++)
                cornersMatch &= dev.primordia.core.civ.CityPlan.plotAt(plot.minX() + x, plot.minZ() + z, 4).equals(java.util.Optional.of(plot));
            // The plots are the rival plan's frame lots and wards, cut in 7 x 7.
            int cx = plot.minX() + 3, cz = plot.minZ() + 3;
            var part = dev.primordia.core.civ.CityGrid.partAt(cx, cz);
            onGrid &= part == dev.primordia.core.civ.CityGrid.Part.LOT || part == dev.primordia.core.civ.CityGrid.Part.WARD;
        }
        check("every plot's 49 blocks map back to it", cornersMatch);
        check("every plot is a frame lot or a quarter of a ward on the rival cities' plan", onGrid);
        boolean fronts = true;
        for (var plot : dev.primordia.core.civ.CityPlan.plots(4)) {
            int[] f = plot.front();
            int x = f[0] > 0 ? plot.minX() + 7 : f[0] < 0 ? plot.minX() - 1 : plot.minX() + 3;
            int z = f[1] > 0 ? plot.minZ() + 7 : f[1] < 0 ? plot.minZ() - 1 : plot.minZ() + 3;
            var part = dev.primordia.core.civ.CityPlan.partAt(x, z, 4);
            boolean ok = part == dev.primordia.core.civ.CityPlan.Part.PLAZA || part == dev.primordia.core.civ.CityPlan.Part.STREET || part == dev.primordia.core.civ.CityPlan.Part.VERGE || part == dev.primordia.core.civ.CityPlan.Part.AVENUE;
            if (!ok) System.out.println("  front " + plot + " -> " + part);
            fronts &= ok;
        }
        check("every plot fronts on the square, an avenue or a street", fronts);
        check("a ward's plots are neighbours", dev.primordia.core.civ.CityPlan.plotAt(31, 31, 4).get().neighbours(4).size() == 2
                && first.get().neighbours(2).size() == 1);
    }

    static void townBuildings() {
        var house = dev.primordia.core.civ.TownBuilding.HOUSE;
        var plot = dev.primordia.core.civ.CityPlan.plotAt(14, 6, 2);
        var none = java.util.List.<dev.primordia.core.civ.TownBuilding.Placed>of();
        check("a house costs 30 materials, so the first day's cap pays for it", house.materials == 30 && house.money() == 0
                && house.materials <= TownGoods.MIN_MATERIALS);
        check("blueprint ids are primordia:town_<id>", house.blueprint().equals("primordia:town_house")
                && dev.primordia.core.civ.TownBuilding.byId("temple").orElseThrow() == dev.primordia.core.civ.TownBuilding.TEMPLE);
        check("cycling wraps both ways", dev.primordia.core.civ.TownBuilding.SPIRE.next(1) == house && house.next(-1) == dev.primordia.core.civ.TownBuilding.SPIRE);
        check("a paid house on a free plot is allowed", dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, none, 30, 0).isEmpty());
        check("no plot (a street or the plaza) is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, java.util.Optional.empty(), 2, none, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.NO_PLOT);
        var far = dev.primordia.core.civ.CityPlan.plotAt(24, 8, 4);
        check("a plot past the village's rings is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, far, 2, none, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.OUTSIDE_GRID
                        && dev.primordia.core.civ.TownBuilding.refusal(house, far, 4, none, 99, 99).isEmpty());
        var taken = java.util.List.of(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.GRANARY, plot.orElseThrow(), java.util.UUID.randomUUID(), false));
        check("a plot with a building is taken",
                dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, taken, 99, 99).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.TAKEN);
        check("short of materials or money is refused",
                dev.primordia.core.civ.TownBuilding.refusal(house, plot, 2, none, 29, 0).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.SHORT
                        && dev.primordia.core.civ.TownBuilding.refusal(dev.primordia.core.civ.TownBuilding.MARKET, plot, 2, none, 99, 499).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.SHORT);
        check("finishing keeps the plot and order", taken.get(0).finished().done() && taken.get(0).finished().plot().equals(plot.get()));
        // Ward-sized buildings (city-design step 5): a Workshop in a free ward fills all four of its plots.
        var wardPlot = dev.primordia.core.civ.CityPlan.plotAt(30, 30, 4).orElseThrow();
        var ward = wardPlot.ward().orElseThrow();
        check("a ward is four plots, its anchor nearest the Hall", ward.size() == 4 && ward.get(0).ex() == 2 && ward.get(0).ez() == 2
                && ward.contains(wardPlot) && dev.primordia.core.civ.CityPlan.plotAt(14, 6, 4).orElseThrow().ward().isEmpty());
        var shop = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKSHOP, ward.get(0), java.util.UUID.randomUUID(), false, true);
        check("a ward building stands on all four plots and keeps that when finished", shop.plots().size() == 4 && shop.finished().ward());
        check("no house on a ward building's plot",
                dev.primordia.core.civ.TownBuilding.refusal(house, java.util.Optional.of(ward.get(3)), 4, java.util.List.of(shop), 99, 99).orElseThrow()
                        == dev.primordia.core.civ.TownBuilding.Refusal.TAKEN);
        var oneHouse = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, ward.get(2), java.util.UUID.randomUUID(), false);
        check("no ward building where a house already stands in the ward",
                dev.primordia.core.civ.TownBuilding.refusal(dev.primordia.core.civ.TownBuilding.WORKSHOP, java.util.Optional.of(ward.get(0)), true, 4,
                        java.util.List.of(oneHouse), 99, 9999).orElseThrow() == dev.primordia.core.civ.TownBuilding.Refusal.TAKEN
                        && dev.primordia.core.civ.TownBuilding.refusal(dev.primordia.core.civ.TownBuilding.WORKSHOP, java.util.Optional.of(ward.get(0)), false, 4,
                        java.util.List.of(oneHouse), 99, 9999).isEmpty());
        check("only the big buildings fill a ward", dev.primordia.core.civ.TownForms.wardSized(dev.primordia.core.civ.TownBuilding.TEMPLE)
                && !dev.primordia.core.civ.TownForms.wardSized(dev.primordia.core.civ.TownBuilding.HOUSE)
                && !dev.primordia.core.civ.TownForms.wardSized(dev.primordia.core.civ.TownBuilding.SPIRE));
        var forms = dev.primordia.core.civ.TownForms.all();
        boolean sized = true;
        for (var e : forms.entrySet()) {
            var bp = e.getValue();
            int n = e.getKey().contains("_ward_") ? 14 : 7;
            sized &= bp.sizeX() == n && bp.sizeZ() == n && bp.sizeY() >= 6 && !bp.cost().isEmpty();
        }
        check("every form is a blueprint 7 or 14 wide, in every look and wood", forms.size() == 6 * 7 * 8 && sized);
        var wb = dev.primordia.core.civ.TownForms.blueprint(dev.primordia.core.civ.TownBuilding.WORKSHOP, "spruce", true);
        int doorAir = 0, frontSolid = 0;
        for (var c : wb.cells()) if (c.y() >= 1 && c.y() <= 4) {
            if (c.z() <= -6 && c.isAir()) doorAir++;
            if (c.z() >= 5 && !c.isAir()) frontSolid++;
        }
        System.out.println("  workshop front air " + doorAir + ", back solid " + frontSolid);
        check("the Workshop opens on the blueprint's front (north) side", doorAir >= 16);
        check("a town in spruce builds in spruce", wb.cost().keySet().stream().anyMatch(id -> id.startsWith("minecraft:spruce")));
        check("an unknown wood falls back to oak", dev.primordia.core.civ.TownForms.wood("cherry").equals("oak"));
    }

    /** The Playhouse, the Works and the civic objects (civ-exact-spore step 11). */
    static void playhouseWorksAndCivicObjects() {
        var order = java.util.List.of(TownBuilding.PLAYHOUSE, TownBuilding.WORKS, TownBuilding.HOUSE, TownBuilding.WATCHTOWER);
        boolean rising = true;
        for (int i = 1; i < order.size(); i++) rising &= order.get(i - 1).materials < order.get(i).materials;
        check("costs keep Spore's order: entertainment, factory, house, turret", rising && order.stream().allMatch(b -> b.money() == 0));
        var civic = java.util.Arrays.stream(TownBuilding.values()).filter(TownBuilding::civic).toList();
        check("five civic objects, each cheaper than any building", civic.equals(java.util.List.of(TownBuilding.FOUNTAIN, TownBuilding.STATUE, TownBuilding.GARDEN, TownBuilding.BONE_ARCH, TownBuilding.WORLD_GARDEN))
                && java.util.Arrays.stream(TownBuilding.values()).allMatch(b -> b.civic() || b.materials > TownBuilding.FOUNTAIN.materials));
        boolean files = true;
        for (TownBuilding b : order) files &= CivTests.class.getResource("/data/primordia/blueprints/town_" + b.id + ".json") != null;
        for (TownBuilding b : civic) files &= CivTests.class.getResource("/data/primordia/blueprints/town_" + b.id + ".json") != null;
        check("each has a blueprint for a single plot", files);
        var arch = new TownBuilding.Placed(TownBuilding.BONE_ARCH, new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 0), java.util.UUID.randomUUID(), true);
        var free = java.util.Optional.of(new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 1));
        check("a Bone Arch costs nothing, is one a town and is never hand-built", TownBuilding.refusal(TownBuilding.BONE_ARCH, free, 2, java.util.List.of(), 0, 0).isEmpty()
                && TownBuilding.refusal(TownBuilding.BONE_ARCH, free, 2, java.util.List.of(arch), 0, 0).equals(java.util.Optional.of(TownBuilding.Refusal.ONE_ONLY))
                && !dev.primordia.core.civ.HandBuilt.may(TownBuilding.BONE_ARCH));
        var garden8 = new TownBuilding.Placed(TownBuilding.WORLD_GARDEN, free.get(), java.util.UUID.randomUUID(), true);
        check("a World Garden is one a town, never hand-built, and pleases as five", TownBuilding.WORLD_GARDEN.unique() && !dev.primordia.core.civ.HandBuilt.may(TownBuilding.WORLD_GARDEN)
                && java.util.Arrays.stream(dev.primordia.core.civ.TownEffects.civic(java.util.List.of(garden8, arch))).sum() == 6);
        var elite = dev.primordia.core.civ.war.Troop.all().stream().filter(x -> dev.primordia.core.civ.war.RaiseBill.fits(x)).findFirst().orElseThrow();
        var guard = dev.primordia.core.civ.war.Troop.all().stream().filter(x -> x.tier() == 2).findFirst().orElseThrow();
        var bill = dev.primordia.core.civ.war.RaiseBill.of(250, 2);
        check("minerals pay for top troops only, and only where the fund falls short", bill.most(elite, 100) == 4 && bill.most(guard, 100) == 2 && bill.with(guard, 100, 3).isEmpty()
                && bill.with(elite, 100, 3).get().equals(new dev.primordia.core.civ.war.RaiseBill(50, 1, 200, 1)) && bill.with(elite, 100, 5).isEmpty() && bill.with(guard, 0, 9).get().equals(bill));
        check("the Playhouse and the Works fill a free ward", dev.primordia.core.civ.TownForms.wardSized(TownBuilding.PLAYHOUSE)
                && dev.primordia.core.civ.TownForms.wardSized(TownBuilding.WORKS) && civic.stream().noneMatch(dev.primordia.core.civ.TownForms::wardSized));
        var form = dev.primordia.core.civ.TownForms.parse("primordia:town_form/works_ward_martial_spruce/cyan");
        check("a form's id reads back", form.isPresent() && form.get().kind() == TownBuilding.WORKS && form.get().ward());

        // Decorations alone make no city: no district, no Renown.
        var garden = new TownBuilding.Placed(TownBuilding.GARDEN, new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 0), java.util.UUID.randomUUID(), true);
        var house = new TownBuilding.Placed(TownBuilding.HOUSE, new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 1), java.util.UUID.randomUUID(), true);
        check("a civic object names no district", dev.primordia.core.civ.TownEffects.districts(java.util.List.of(garden)).isEmpty()
                && dev.primordia.core.civ.TownEffects.namedDistricts(java.util.List.of(garden)) == 0
                && dev.primordia.core.civ.TownEffects.districtFor(java.util.List.of(), dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, TownBuilding.GARDEN).isEmpty()
                && dev.primordia.core.civ.TownEffects.districts(java.util.List.of(garden, house)).get(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST) == TownBuilding.District.HEARTH);
        check("and adds no Renown", dev.primordia.core.civ.influence.InfluenceRules.town(java.util.List.of(TownBuilding.HOUSE, TownBuilding.GARDEN, TownBuilding.STATUE), 0, 0, 0)
                .equals(dev.primordia.core.civ.influence.InfluenceRules.town(java.util.List.of(TownBuilding.HOUSE), 0, 0, 0)));
        check("water goes in after its rim", dev.primordia.core.work.Blueprint.isAttached("minecraft:water") && !dev.primordia.core.work.Blueprint.isAttached("minecraft:water_cauldron"));
    }

    static void townEffects() {
        dev.primordia.core.civ.CityPlan.Plot a = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 0);
        dev.primordia.core.civ.CityPlan.Plot b = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 1);
        dev.primordia.core.civ.CityPlan.Plot c = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_WEST, 1, 0);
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
        check("a home next to the Workshop: -1", noisy.stream().mapToInt(dev.primordia.core.civ.TownEffects.Link::cheer).sum() == -1);
        var withTemple = java.util.List.of(house, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.TEMPLE, b, java.util.UUID.randomUUID(), true));
        check("cheer sums the finished buildings' links", dev.primordia.core.civ.TownEffects.cheer(withTemple, 2) == 1);
        check("the tribe's cap is unchanged without houses", dev.primordia.core.tribe.TribeRules.populationCap(2, 14) == 14
                && dev.primordia.core.tribe.TribeRules.populationCap(0, 14) == 6);
        check("houses lift the cap above 14, on top of the dens", dev.primordia.core.tribe.TribeRules.populationCap(2, 22) == 22
                && dev.primordia.core.tribe.TribeRules.populationCap(1, 18) == 14);
        check("a lower max still clamps", dev.primordia.core.tribe.TribeRules.populationCap(2, 8) == 8);
    }

    /** How the ground round a Hall is judged before it goes down. */
    static void siteSurvey() {
        int all = CityPlan.plots(CitySize.CITY.rings).size();
        java.util.function.Function<dev.primordia.core.civ.SiteSurvey.Ground, dev.primordia.core.civ.SiteSurvey> look = dev.primordia.core.civ.SiteSurvey::of;
        java.util.function.BiFunction<Integer, Boolean, java.util.Optional<dev.primordia.core.civ.SiteSurvey.Column>> col =
                (y, wet) -> java.util.Optional.of(new dev.primordia.core.civ.SiteSurvey.Column(y, wet));
        var flat = look.apply((x, z) -> col.apply(0, false));
        check("flat ground takes the whole plan", flat.usable() == all && flat.plots() == all && flat.hall() && !flat.rough());
        check("a gentle slope is fine", !look.apply((x, z) -> col.apply(Math.floorDiv(x, 8), false)).rough());
        var steep = look.apply((x, z) -> col.apply(x, false));
        check("a hillside is not", steep.usable() == 0 && steep.rough());
        check("nor is choppy ground", look.apply((x, z) -> col.apply(Math.floorMod(x * 7 + z * 13, 9), false)).rough());
        var sea = look.apply((x, z) -> col.apply(0, x > 0));
        check("half of it sea is half a city: " + sea, sea.usable() == all / 2 && !sea.rough());
        check("mostly sea is rough", look.apply((x, z) -> col.apply(0, x > 0 || z > 0)).rough());
        check("a cliff where the Hall stands is rough by itself", look.apply((x, z) -> col.apply(z <= CityGrid.HALL_Z1 && z >= CityGrid.HALL_Z0 && x == 0 ? 20 : 0, false)).rough());
        var unknown = look.apply((x, z) -> java.util.Optional.empty());
        check("nothing known, nothing said", unknown.plots() == 0 && !unknown.rough());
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
        var S = new Object() {
            java.util.Optional<dev.primordia.core.civ.TownStreets.Step> step(int g, boolean w, Integer prev) {
                return dev.primordia.core.civ.TownStreets.step(g, w, prev, 64);
            }
        };
        check("the first block lies on the ground near the Hall's height", S.step(66, false, null).get().y() == 66 && S.step(70, false, null).isEmpty());
        check("a street steps one block at a time", S.step(66, false, 64).get().y() == 65 && S.step(62, false, 64).get().y() == 63);
        check("it cuts or builds at most 3 blocks", S.step(67, false, 64).get().y() == 65 && S.step(69, false, 64).isEmpty());
        check("over water it is a bridge at the surface", S.step(62, true, 62).get().bridge() && S.step(62, true, 62).get().y() == 62
                && S.step(60, true, 64).get().y() == 63);
        check("a step down gets a slab", dev.primordia.core.civ.TownStreets.needsSlab(64, 65) && !dev.primordia.core.civ.TownStreets.needsSlab(64, 64));
        check("hills of stone may be cut, a player's planks never", dev.primordia.core.civ.TownStreets.natural("minecraft:stone")
                && !dev.primordia.core.civ.TownStreets.natural("minecraft:oak_planks"));
    }

    /** A change where nobody but this town has come anywhere. */
    static RivalCityRules.Applied change(CityStanding s, RivalCity c, int amount, LoyaltySource source, int relation, boolean closed, boolean seatFree, long today) {
        return RivalCityRules.addLoyalty(s, dev.primordia.core.civ.rival.CityRace.of(s.town(), s.bars()), c, amount, source, relation, RivalCityRules.JOIN, closed, seatFree, today);
    }

    /** One race a city: what one side does takes from whoever leads. */
    static void race(RivalCity c, CityStanding mine) {
        final int P = CityRace.POINT;
        java.util.UUID a = mine.town(), b = java.util.UUID.randomUUID();
        CityRace r = CityRace.NONE.push(Bar.TRADE, a, 30 * P, 100 * P).race();
        check("the first to do something leads", r.at(Bar.TRADE, a) == 30 * P && r.at(Bar.TRADE, b) == 0 && r.bars(a).equals(new Bars(30, 0, 0)) && r.bars(b).equals(Bars.NONE));
        var less = r.push(Bar.TRADE, b, 10 * P, 100 * P);
        check("somebody else pulls them down", less.race().at(Bar.TRADE, a) == 20 * P && less.off() == 10 * P && less.gained() == 0 && less.passed().isEmpty() && less.points() == 10);
        var over = r.push(Bar.TRADE, b, 45 * P, 100 * P);
        check("and leads with what is left over", over.race().at(Bar.TRADE, b) == 15 * P && over.race().at(Bar.TRADE, a) == 0 && over.passed().equals(java.util.Optional.of(a)) && over.points() == 45);
        check("level, nobody leads", r.push(Bar.TRADE, b, 30 * P, 100 * P).race().equals(CityRace.NONE));
        check("the three are apart", over.race().push(Bar.SWAY, a, P, 100 * P).race().leads().size() == 2);
        check("a cap holds what is led and not what is taken off", r.push(Bar.TRADE, b, 95 * P, 50 * P).race().at(Bar.TRADE, b) == 50 * P && r.push(Bar.TRADE, a, 9 * P, 20 * P).race().at(Bar.TRADE, a) == 30 * P);
        var full = r.push(Bar.TRADE, a, 200 * P, 100 * P);
        check("it fills once", full.filled() && full.race().at(Bar.TRADE, a) == CityRace.FULL && !full.race().push(Bar.TRADE, a, P, 100 * P).filled());
        check("whoever has the city only pulls down", r.defend(Bar.TRADE, 50 * P).equals(CityRace.NONE) && r.defend(Bar.SWAY, 50 * P).equals(r));
        check("nobody falls back for what somebody else forgot", r.fall(Bar.TRADE, b, 5 * P).equals(r) && r.fall(Bar.TRADE, a, 5 * P).at(Bar.TRADE, a) == 25 * P);
        check("who is gone leads nothing", over.race().without(b).equals(CityRace.NONE));

        CityRace theirs = CityRace.NONE.set(Bar.SWAY, b, 30 * P).set(Bar.TRADE, b, 100 * P);
        var held = mine.won(new CityStanding.Held(HeldKind.KINDRED, 0, true, true), 50);
        var kept = RivalCityRules.addLoyalty(held, theirs, c, 10, LoyaltySource.FEAST, 0, 100, false, true, 1);
        check("at a city of yours a feast wins loyalty and sets back who leads Influence", kept.standing().loyalty() == 60 && kept.race().at(Bar.SWAY, b) == 20 * P && kept.race().at(Bar.TRADE, b) == 100 * P);
        var won = RivalCityRules.addLoyalty(mine, theirs, c, 200, LoyaltySource.FEAST, 0, 100, false, true, 1);
        check("winning it ends the race for everybody", won.joined() && won.race().equals(CityRace.NONE) && won.passed().equals(java.util.Optional.of(b)));
        var courted = RivalCityRules.addLoyalty(mine, theirs, c, 200, LoyaltySource.FEAST, 0, 75, true, true, 1);
        check("at a city another holds it stops where it is told to", !courted.joined() && courted.standing().bar(Bar.SWAY) == 75);
    }

    static void rivalCities() {
        check("7 cities solo, 2 more per extra member", RivalCityRules.count(1) == 7 && RivalCityRules.count(3) == 11);
        check("solo quota is 3, 2, 2 by band", java.util.Arrays.equals(RivalCityRules.quota(7), new int[]{3, 2, 2}));
        check("extra cities go to the outer band", java.util.Arrays.equals(RivalCityRules.quota(11), new int[]{3, 2, 6}));
        check("bands by distance", RivalCityRules.bandAt(400).orElseThrow().level() == 1 && RivalCityRules.bandAt(700).orElseThrow().level() == 2
                && RivalCityRules.bandAt(1000).orElseThrow().level() == 4 && RivalCityRules.bandAt(100).isEmpty() && RivalCityRules.bandAt(1300).isEmpty());
        boolean inBand = true;
        for (var b : RivalCityRules.BANDS) for (int k = 0; k < 20; k++) {
            int[] c = RivalCityRules.candidate(42, b, k, 100, -50);
            double d = Math.hypot(c[0] - 100, c[1] + 50);
            inBand &= d >= b.from() - 1 && d <= b.to() + 1;
        }
        check("candidates fall in their band", inBand);
        check("candidates are deterministic", java.util.Arrays.equals(RivalCityRules.candidate(9, RivalCityRules.BANDS.get(0), 3, 0, 0),
                RivalCityRules.candidate(9, RivalCityRules.BANDS.get(0), 3, 0, 0)));
        int[] first = {500, 0};
        boolean near = true;
        for (int n = 0; n < 16; n++) { int[] r = RivalCityRules.resite(first, n); near &= Math.hypot(r[0] - 500, r[1]) <= RivalCityRules.RESITE + 1; }
        check("a resite stays near the first pick", near);
        check("cities keep 256 apart, 192 from a Hall, 64 from a camp",
                !RivalCityRules.spaced(0, 0, java.util.List.of(new int[]{200, 0}), java.util.List.of(), java.util.List.of())
                        && RivalCityRules.spaced(0, 0, java.util.List.of(new int[]{260, 0}), java.util.List.of(new int[]{0, 200}), java.util.List.of(new int[]{70, 0}))
                        && !RivalCityRules.spaced(0, 0, java.util.List.of(), java.util.List.of(new int[]{0, 150}), java.util.List.of())
                        && !RivalCityRules.spaced(0, 0, java.util.List.of(), java.util.List.of(), java.util.List.of(new int[]{30, 30})));

        check("a level 1 start is a village", city(1, RivalTrait.DEVOUT).size() == dev.primordia.core.civ.CitySize.VILLAGE);
        check("a level 2 start is a town", city(2, RivalTrait.DEVOUT).size() == dev.primordia.core.civ.CitySize.TOWN);
        check("a level 4 start is a city", city(4, RivalTrait.DEVOUT).size() == dev.primordia.core.civ.CitySize.CITY);
        check("houses make room: 8 + 4 each", city(1, RivalTrait.DEVOUT).housing() == 16);
        check("strength 2 + citizens/4 + buildings/3, and 5 guards in a village", city(1, RivalTrait.MERCHANT).strength() == 6
                && city(1, RivalTrait.MERCHANT).guards(0) == 5);
        check("downed guards return on their day", city(1, RivalTrait.MERCHANT).withHurt(3, 10, 5).guards(9) == 2
                && city(1, RivalTrait.MERCHANT).withHurt(3, 10, 5).guards(10) == 5);
        check("a garrison has room for twice what it keeps, a Merchant city's", java.util.stream.IntStream.rangeClosed(1, 5).map(l -> city(l, RivalTrait.MERCHANT).guardsAtMost()).boxed().toList().equals(java.util.List.of(10, 16, 26, 28, 42)));
        check("and by itself it fills half of that, less or more by its ways", java.util.stream.IntStream.rangeClosed(1, 5).map(l -> city(l, RivalTrait.MERCHANT).resting()).boxed().toList().equals(java.util.List.of(5, 8, 13, 14, 21))
                && city(5, RivalTrait.MERCHANT).roster().size() == 21 && city(3, RivalTrait.MARTIAL).resting() == 21 && city(3, RivalTrait.DEVOUT).resting() == 7 && city(3, RivalTrait.BUILDER).resting() == 22 && city(3, RivalTrait.HERMIT).resting() == 10);
        defenders();
        check("a garrison from before is as full as it was, at its new size", few(8, 4).regarrisoned().roster().size() == 8 // nobody leaves by it
                && few(4, 4).regarrisoned().roster().size() == 4 && few(0, 4).regarrisoned().roster().size() == 0
                && few(8, 4).regarrisoned().roster().garrison().size() == 1);
        check("the next building follows the build order", RivalCityRules.nextBuilding(java.util.List.of(TownBuilding.HOUSE)).orElseThrow() == TownBuilding.GRANARY
                && RivalCityRules.nextBuilding(java.util.List.of()).orElseThrow() == TownBuilding.HOUSE);

        RivalCity starving = city(1, RivalTrait.DEVOUT).withStock(Stockpile.EMPTY);
        var hungry = RivalCityRules.day(starving, 1);
        check("a city short of food is hungry and doesn't grow", hungry.action() == RivalCityRules.Action.HUNGRY && hungry.city().citizens() <= 12);
        RivalCity beaten = city(1, RivalTrait.DEVOUT).beaten(5);
        check("a city just beaten adds guards", RivalCityRules.day(beaten, 6).action() == RivalCityRules.Action.RECOVER
                && RivalCityRules.day(beaten, 6).city().guardBonus() == RivalCityRules.RECOVERY_GUARDS);
        check("an unmet city stays at most one level above its ring", RivalCityRules.levelCap(city(1, RivalTrait.DEVOUT)) == 2
                && RivalCityRules.levelCap(city(1, RivalTrait.DEVOUT).metNow()) == dev.primordia.core.civ.TownLevel.MAX);
        RivalCity capped = city(2, RivalTrait.DEVOUT);
        check("no level cost at the cap", RivalCityRules.levelCost(capped.grown(3, 24, capped.buildings(), capped.stock())).isEmpty()
                && RivalCityRules.levelCost(capped).isPresent());

        java.util.Map<RivalTrait, RivalCity> after = new java.util.EnumMap<>(RivalTrait.class);
        boolean sane = true;
        for (RivalTrait tr : RivalTrait.values()) {
            RivalCity c = city(1, tr);
            for (int d = 1; d <= 100; d++) c = RivalCityRules.day(c, d).city();
            after.put(tr, c);
            sane &= c.level() <= 2 && c.citizens() <= c.housing() && c.citizens() >= 12 && c.amount(Resource.FOOD) >= 0;
        }
        check("100 days alone: every trait grows but an unmet village stays within its cap", sane);
        check("100 days: cities build", after.values().stream().allMatch(c -> c.buildings().size() > 3));
        RivalCity caught = RivalCityRules.catchUp(city(1, RivalTrait.DEVOUT).withLastDay(0), 500);
        check("catch-up runs at most 30 days and lands on today", caught.lastDay() == 500);

        check("Martial starts wary, Merchant warm", RivalCityRules.relation(0, RivalCityRules.standing(RivalTrait.MARTIAL, false)) == -15
                && RivalCityRules.relation(0, RivalCityRules.standing(RivalTrait.MERCHANT, true)) == 20);
        check("a shared enemy is worth 15", RivalCityRules.relation(0, java.util.List.of(RivalCityRules.sharedEnemy("Ash"))) == 15);
        check("relation is clamped", RivalCityRules.relation(-95, RivalCityRules.standing(RivalTrait.MARTIAL, true)) == -100);
        check("the meter drifts to 0", RivalCityRules.drift(5) == -1 && RivalCityRules.drift(-5) == 1 && RivalCityRules.drift(0) == 0);

        check("the card opens another way at each: a Merchant to Trade from the start, a Devout one and a Hermit never by it at once", WayIn.trade(RivalTrait.MERCHANT.relation) == WayIn.OPEN
                && WayIn.trade(RivalTrait.DEVOUT.relation) == WayIn.HALF && WayIn.trade(RivalTrait.HERMIT.relation) == WayIn.SHUT && WayIn.trade(RivalTrait.MARTIAL.relation) == WayIn.SHUT);

        RivalCity m = city(1, RivalTrait.MERCHANT);
        var s0 = CityStanding.fresh(m.id(), java.util.UUID.randomUUID(), 0);
        var a = change(s0, m, 20, LoyaltySource.TRADE, 0, false, true, 1);
        check("a gain counts as it is, whatever the city's ways", a.delta() == 20 && a.standing().bar(Bar.TRADE) == 20 && a.standing().lastGainDay() == 1 && !a.joined());
        boolean one = true;
        for (LoyaltySource src : LoyaltySource.values()) {
            var fed = change(s0, m, 20, src, 0, false, true, 1).standing();
            for (Bar b : Bar.values()) one &= (fed.bar(b) > 0) == (b == src.bar);
            one &= fed.loyalty() == 0;
        }
        check("each source fills its own bar and no other, and never loyalty", one);
        check("trade and Fairs fill Trade, festivals and landmarks Influence, a siege Force", LoyaltySource.FAIR.bar == Bar.TRADE
                && LoyaltySource.REQUEST.bar == Bar.TRADE && LoyaltySource.MONUMENT.bar == Bar.SWAY && LoyaltySource.CHAMPIONSHIP.bar == Bar.SWAY && LoyaltySource.SIEGE.bar == Bar.FORCE);
        var hostile = change(s0.withBar(Bar.TRADE, 45), m, 20, LoyaltySource.TRADE, -60, false, true, 1);
        check("a hostile city caps a bar at 50", hostile.standing().bar(Bar.TRADE) == 50);
        var join = change(s0.withBar(Bar.SWAY, 90), m, 20, LoyaltySource.FEAST, 0, false, true, 1);
        check("a full Influence bar wins the city as Kindred at full loyalty", join.joined() && !join.forSale() && join.standing().held().orElseThrow().kind() == HeldKind.KINDRED
                && join.standing().held().orElseThrow().seat() && join.standing().loyalty() == 100);
        var sale = change(s0.withBar(Bar.TRADE, 90), m, 20, LoyaltySource.TRADE, 0, false, true, 1);
        check("a full Trade bar only puts the city up for sale", !sale.joined() && sale.forSale() && sale.standing().held().isEmpty());
        check("and says so once", !change(sale.standing(), m, 20, LoyaltySource.TRADE, 0, false, true, 1).forSale());
        check("bars don't add up", !change(s0.withBar(Bar.TRADE, 90).withBar(Bar.SWAY, 50), m, 20, LoyaltySource.FEAST, 0, false, true, 1).joined());
        var blocked = change(s0.withBar(Bar.SWAY, 90), m, 20, LoyaltySource.FEAST, 0, true, true, 1);
        check("a city another town holds won't join you", !blocked.joined() && blocked.standing().held().isEmpty());
        check("nor is it for sale", !change(s0.withBar(Bar.TRADE, 90), m, 20, LoyaltySource.TRADE, 0, true, true, 1).forSale());
        check("a siege makes it Occupied, a festival Kindred, a purchase Partner", Bar.FORCE.wins == HeldKind.OCCUPIED && Bar.SWAY.wins == HeldKind.KINDRED && Bar.TRADE.wins == HeldKind.PARTNER);
        check("a loss never goes below 0", change(s0.withBar(Bar.SWAY, 5), m, -20, LoyaltySource.PUSHBACK, 0, false, true, 1).standing().footing() == 0);
        var mine = s0.withBar(Bar.SWAY, 40).won(new CityStanding.Held(HeldKind.OCCUPIED, 0, true, true), 50);
        check("a city that is won leaves nobody ahead in it", mine.bars().equals(Bars.NONE) && mine.loyalty() == 50);
        var cared = change(mine, m, 10, LoyaltySource.REQUEST, 0, false, true, 1).standing();
        check("at a held city every source moves loyalty and no bar", cared.loyalty() == 60 && cared.bars().equals(mine.bars()));
        check("a city let go leaves what is left in the bar that won it", mine.released(25).bars().equals(new Bars(0, 0, 25)) && mine.released(25).loyalty() == 0 && !mine.released(25).holds());
        check("one that joined with its neighbours leaves it in Trade", s0.withBar(Bar.SWAY, 40).won(new CityStanding.Held(HeldKind.JOINED, 0, true, true), 50).released(25).bars().equals(new Bars(25, 0, 0)));
        race(m, s0);

        var idle = s0.withBar(Bar.TRADE, 40).withBar(Bar.SWAY, 30);
        check("no decay in the first idle days", RivalCityRules.onlineDay(idle, 2, false, false).bar(Bar.TRADE) == 40);
        check("then Trade falls 2 a day, and only Trade", RivalCityRules.onlineDay(idle, 3, false, false).bars().equals(new Bars(38, 30, 0)));
        check("an online day counts once", RivalCityRules.onlineDay(RivalCityRules.onlineDay(idle, 3, false, false), 3, false, false).bar(Bar.TRADE) == 38);
        var occ = s0.withLoyalty(27).withHeld(java.util.Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, true, true)));
        var rebelled = RivalCityRules.onlineDay(occ, 1, false, false);
        check("an Occupied city below 25 is ready to rebel, and its loyalty goes on falling", rebelled.holds() && rebelled.loyalty() == 23 && RivalCityRules.ready(rebelled) && !RivalCityRules.ready(occ)
                && RivalCityRules.onlineDay(rebelled, 2, false, false).loyalty() == 19);
        check("it pays less as its loyalty falls from 50, half at 25, and then nothing", RivalCityRules.pays(80) == 1 && RivalCityRules.pays(50) == 1 && Math.abs(RivalCityRules.pays(30) - 0.6) < 1e-9 && RivalCityRules.pays(25) == 0.5 && RivalCityRules.pays(24) == 0);
        int rose = 0;
        for (int d = 0; d < 4000; d++) if (RivalCityRules.rises(new java.util.UUID(3, 5), new java.util.UUID(8, 13), d)) rose++;
        check("one day in four it does: " + rose, Math.abs(rose - 1000) < 110);
        rebelled = RivalCityRules.rebelled(rebelled, 1);
        check("a city that rebels leaves 25 in the bar that won it", rebelled.held().isEmpty() && rebelled.bars().equals(new Bars(0, 0, 25)));
        check("two guards posted calm an Occupied city: +5 a day, so it doesn't rebel",
                RivalCityRules.onlineDay(occ, 1, false, false, true).loyalty() == 27 + RivalCityRules.OCCUPIED_UPKEEP + RivalCityRules.GUARDED
                        && RivalCityRules.onlineDay(occ, 1, false, false, true).holds());
        check("a visit keeps it", RivalCityRules.onlineDay(occ, 1, true, false).held().isPresent() && RivalCityRules.onlineDay(occ, 1, true, false).loyalty() == 31);
        var partner = s0.withLoyalty(100).withHeld(java.util.Optional.of(new CityStanding.Held(HeldKind.PARTNER, 0, true, true)));
        var p1 = RivalCityRules.onlineDay(partner, 1, false, false);
        var p3 = RivalCityRules.onlineDay(RivalCityRules.onlineDay(p1, 2, false, false), 4, false, false);
        check("a Partner loses 5 a day once its route is cut 3 days", p1.loyalty() == 100 && p3.loyalty() == 95);
        check("a running route clears the cut", RivalCityRules.onlineDay(p1, 2, false, true).cutSince() == -1);

        var t = RivalCityRules.tribute(HeldKind.PARTNER, 2, 10, 0);
        check("a Partner pays 4/level materials; its money is the town's income", t.get(Resource.MATERIALS) == 8 && !t.containsKey(Resource.WEALTH));
        check("Kindred pays half", RivalCityRules.tribute(HeldKind.KINDRED, 2, 10, 0).get(Resource.MATERIALS) == 4);
        check("a city's own stock pays prices in goods worth 50 each", RivalCityRules.goods(500) == 10 && RivalCityRules.goods(1) == 1 && RivalCityRules.worth(10) == 500);
        check("10% less per city over the cap", RivalCityRules.tribute(HeldKind.OCCUPIED, 5, 10, 2).get(Resource.MATERIALS) == 16);

        var b1 = RivalCityRules.board(77, 3, java.util.List.of("minecraft:sand"));
        check("a board is deterministic", b1.equals(RivalCityRules.board(77, 3, java.util.List.of("minecraft:sand"))));
        check("three wants, never local; the speciality is local", b1.wants().size() == 3 && !b1.wants().contains("minecraft:sand")
                && b1.speciality().equals("minecraft:sand"));
        check("names and traits come from the seed", RivalCityRules.name(5).equals(RivalCityRules.name(5)) && RivalCityRules.trait(5) == RivalCityRules.trait(5));
    }

    static void rivalCityLayout() {
        var V = dev.primordia.core.civ.CitySize.VILLAGE;
        var T = dev.primordia.core.civ.CitySize.TOWN;
        var C = dev.primordia.core.civ.CitySize.CITY;
        check("walls by size: none, palisade, stone", RivalCityLayout.Wall.of(V) == RivalCityLayout.Wall.NONE
                && RivalCityLayout.Wall.of(T) == RivalCityLayout.Wall.PALISADE && RivalCityLayout.Wall.of(C) == RivalCityLayout.Wall.STONE);
        check("a village is 43 across, a walled city 81 with its gate turrets and ditch beyond, plus a block",
                RivalCityLayout.footprint(V) == 22 && RivalCityLayout.footprint(C) == 43 && RivalCityLayout.maxFootprint() == 43);
        {
            var G = RivalCityLayout.Site.GOOD; var S = RivalCityLayout.Site.STEEP;
            check("steep ground: a city builds where it stands, levelling it; water still moves it on",
                    RivalCityLayout.accepts(G, 0) && RivalCityLayout.accepts(S, 0) && !RivalCityLayout.movesOn(S, 0)
                    && !RivalCityLayout.accepts(RivalCityLayout.Site.WET, 5) && RivalCityLayout.movesOn(RivalCityLayout.Site.WET, 5));
        }
        {
            // 0.40.0 playtest: a city tried the same lake nine times and stayed in it. Land lies past x = 700 only.
            CoastRules.Land lake = new CoastRules.Land() {
                public boolean sea(int x, int z) { return x < 700; }
                public int ground(int x, int z) { return x < 700 ? 40 : 63; }
                public int seaLevel() { return 63; }
            };
            DryLand.Spot dry = (x, z) -> DryLand.city(lake, x, z, 43, DryLand.NEW_SHARE);
            var tried = new java.util.ArrayList<int[]>(java.util.List.of(new int[] {0, 0}));
            boolean land = true, fresh = true;
            for (int n = 0; n < 9; n++) {
                int[] at = DryLand.search(tried.get(n)[0], tried.get(n)[1], tried, dry).orElse(new int[] {0, 0});
                land &= at[0] - RivalCityLayout.SQUARE >= 700;
                fresh &= !DryLand.failed(tried, at[0], at[1]);
                tried.add(at);
            }
            check("a city in a wide lake gets out onto land, however far", land);
            check("a spot that failed is never tried again", fresh);
            check("no land in reach: no spot", DryLand.search(-5000, 0, java.util.List.of(), dry).isEmpty());
            int[] last = DryLand.spot(0, 0, DryLand.SPOTS);
            check("a search reaches 1400 blocks", Math.hypot(last[0], last[1]) >= 1399);
            CoastRules.Land bay = new CoastRules.Land() {
                public boolean sea(int x, int z) { return x < 0 && z < 0; }
                public int ground(int x, int z) { return sea(x, z) ? 50 : 63; }
                public int seaLevel() { return 63; }
            };
            check("water at a corner is no lake, but any in the square is", DryLand.city(bay, 40, 20, 43, RivalCityLayout.WET_SHARE) && !DryLand.city(bay, 5, 5, 43, RivalCityLayout.WET_SHARE));
            CoastRules.Land marsh = new CoastRules.Land() {
                public boolean sea(int x, int z) { return false; }
                public int ground(int x, int z) { return x < 0 ? 63 : 65; }
                public int seaLevel() { return 63; }
                public boolean marsh(int x, int z) { return true; }
            };
            check("a marsh's lowest ground is pools, its rises are dry", !DryLand.city(marsh, -200, 0, 43, DryLand.NEW_SHARE) && DryLand.city(marsh, 200, 0, 43, DryLand.NEW_SHARE));
        }
        // 0.24.6 playtest: a shop's whole front was knocked out. Every house's walls stay closed but for its door,
        // windows and (a shop's) two serving hatches, in every look and height.
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (int storeys = 1; storeys <= 3; storeys++)
                for (boolean shop : new boolean[] {false, true}) {
                    var h = dev.primordia.core.civ.CityBuilder.houseAlone(kit(look, land), storeys, shop);
                    int n = dev.primordia.core.civ.CityGrid.LOT - 1, open = 0, top = storeys * dev.primordia.core.civ.CityBuilder.STOREY;
                    StringBuilder where = new StringBuilder();
                    for (int y = 1; y < top; y++)
                        for (int a = 0; a <= n; a++)
                            for (int[] c : new int[][] {{a, 0}, {a, n}, {0, a}, {n, a}}) {
                                String b = h.get(c[0], y, c[1]);
                                if (b == null || b.equals("air")) { open++; where.append(" ").append(c[0]).append(",").append(y).append(",").append(c[1]); }
                            }
                    // Each perimeter cell is seen twice at the corners only; holes allowed: 4 hatch cells on a shop.
                    check("closed walls: " + land + " " + look + " " + storeys + (shop ? " shop" : " house") + where, open <= (shop ? 4 : 0));
                }
        {
            var R = dev.primordia.core.civ.rival.CityRoutine.class;
            check("townsfolk shown: everybody who lives there, 8 to 80", dev.primordia.core.civ.rival.CityRoutine.shown(3) == 8
                    && dev.primordia.core.civ.rival.CityRoutine.shown(12) == 24 && dev.primordia.core.civ.rival.CityRoutine.shown(40) == 80 && dev.primordia.core.civ.rival.CityRoutine.shown(400) == 80);
            boolean day = true;
            for (int i = 0; i < 20; i++) {
                day &= dev.primordia.core.civ.rival.CityRoutine.phase(6000, i) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT;
                day &= dev.primordia.core.civ.rival.CityRoutine.phase(18000, i) == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME;
                day &= dev.primordia.core.civ.rival.CityRoutine.phase(12200, i) != dev.primordia.core.civ.rival.CityRoutine.Phase.OUT
                        || dev.primordia.core.civ.rival.CityRoutine.phase(11000, i) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT;
            }
            check("townsfolk: out at noon, home at midnight", day);
            int staggered = 0;
            for (int i = 0; i < 20; i++) if (dev.primordia.core.civ.rival.CityRoutine.phase(400, i) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT) staggered++;
            check("townsfolk leave home a few at a time", staggered > 0 && staggered < 20);
            cityLife();
            {
                StringBuilder bad = new StringBuilder();
                for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
                    for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
                        var plan = dev.primordia.core.civ.CityBuilder.build(kit(look, land), size, 7);
                        for (int[] at : new int[][] {dev.primordia.core.civ.rival.RivalCityLayout.NIGHT_DESK, dev.primordia.core.civ.rival.RivalCityLayout.CHIEF_HALL}) {
                            String g = plan.get(at[0], 0, at[1]), f = plan.get(at[0], 1, at[1]), h = plan.get(at[0], 2, at[1]);
                            if (g == null || g.equals("air") || f != null && !f.equals("air") || h != null && !h.equals("air"))
                                bad.append(" ").append(land).append(look).append("/").append(size).append(" ").append(at[0]).append(",").append(at[1]).append("=").append(g).append("/").append(f).append("/").append(h);
                        }
                    }
                StringBuilder full = new StringBuilder();
                for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
                    for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
                        var plan = dev.primordia.core.civ.CityBuilder.build(kit(look, land), size, 7);
                        int seats = hallSeats(plan);
                        if (seats < 2) full.append(" ").append(land).append(look).append("/").append(size).append("=").append(seats);
                    }
                check("every Hall has room for two lords" + full, full.length() == 0);
                check("the keeper's night desk and the chief's way into the Hall stand on a floor, under clear air" + bad, bad.length() == 0);
                boolean own = true;
                for (int i = 0; i < 8; i++) own &= dev.primordia.core.civ.rival.CityRoutine.phase(6000, dev.primordia.core.civ.rival.CityRoutine.WORKER + i) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT
                        && dev.primordia.core.civ.rival.CityRoutine.phase(18000, dev.primordia.core.civ.rival.CityRoutine.WORKER + i) == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME;
                own &= dev.primordia.core.civ.rival.CityRoutine.phase(18000, dev.primordia.core.civ.rival.CityRoutine.CHIEF) == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME;
                check("workers and the chief are out by day and home at midnight", own);
            }
            {
                boolean ok = dev.primordia.core.civ.rival.CityRoutine.phase(18000, 0, false) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT
                        && dev.primordia.core.civ.rival.CityRoutine.phase(18000, 1, false) == dev.primordia.core.civ.rival.CityRoutine.Phase.HOME
                        && dev.primordia.core.civ.rival.CityRoutine.phase(6000, 1, true) == dev.primordia.core.civ.rival.CityRoutine.Phase.GOING_HOME
                        && dev.primordia.core.civ.rival.CityRoutine.phase(6000, 12, true) == dev.primordia.core.civ.rival.CityRoutine.Phase.OUT
                        && dev.primordia.core.civ.rival.CityRoutine.night(18000) && !dev.primordia.core.civ.rival.CityRoutine.night(6000);
                check("the night watch stays out all night; rain sends everyone else home", ok);
            }
            {
                var M = dev.primordia.core.civ.rival.RivalTrait.MERCHANT;
                check("chief moods: hostile when attacked or far below, cold until a route would open, warm, close",
                        dev.primordia.core.civ.rival.ChiefTalk.mood(90, true) == dev.primordia.core.civ.rival.ChiefTalk.Mood.HOSTILE
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(-60, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.HOSTILE
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(-30, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.COLD
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(-1, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.COLD
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(0, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.NEUTRAL
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(50, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.WARM
                                && dev.primordia.core.civ.rival.ChiefTalk.mood(80, false) == dev.primordia.core.civ.rival.ChiefTalk.Mood.CLOSE);
                var lines = dev.primordia.core.civ.rival.ChiefTalk.lines("Ulcrest", M, "Oakmoor", java.util.Optional.empty(), 50, false, "Iron Ingot", 0);
                check("a chief greets your town, says what its city values and what it lacks", lines.size() == 3
                        && lines.get(0).contains("Oakmoor") && lines.get(1).equals(dev.primordia.core.civ.rival.ChiefTalk.advice(M, "Oakmoor", 1)) && lines.get(2).contains("Iron Ingot"));
                var held = dev.primordia.core.civ.rival.ChiefTalk.lines("Ulcrest", dev.primordia.core.civ.rival.RivalTrait.MARTIAL, "Oakmoor", java.util.Optional.of(dev.primordia.core.civ.rival.HeldKind.OCCUPIED), -90, true, null, 0);
                check("a won city's chief speaks as yours, not as a rival", held.size() == 1 && held.get(0).contains("Oakmoor") && held.get(0).contains("won by force"));
                boolean every = true, own = true, varied = true;
                java.util.Set<String> voices = new java.util.HashSet<>();
                for (var t : dev.primordia.core.civ.rival.RivalTrait.values()) {
                    every &= !dev.primordia.core.civ.rival.ChiefTalk.advice(t, "Oakmoor", 0).isBlank()
                            && !dev.primordia.core.civ.rival.ChiefTalk.advice(t, "Oakmoor", 0).contains("{");
                    for (var mood : dev.primordia.core.civ.rival.ChiefTalk.Mood.values()) {
                        int rel = switch (mood) { case HOSTILE -> -90; case COLD -> -40; case NEUTRAL -> 30; case WARM -> 60; case CLOSE -> 90; };
                        if (t == dev.primordia.core.civ.rival.RivalTrait.HERMIT && mood == dev.primordia.core.civ.rival.ChiefTalk.Mood.NEUTRAL) rel = 30;
                        String a = dev.primordia.core.civ.rival.ChiefTalk.lines("A", t, "B", java.util.Optional.empty(), rel, false, "X", 0).get(0);
                        String b = dev.primordia.core.civ.rival.ChiefTalk.lines("A", t, "B", java.util.Optional.empty(), rel, false, "X", 1).get(0);
                        own &= a.contains("B") && !a.contains("{");
                        varied &= !a.equals(b);
                        voices.add(a);
                    }
                    for (var k : dev.primordia.core.civ.rival.HeldKind.values())
                        every &= dev.primordia.core.civ.rival.ChiefTalk.lines("A", t, "B", java.util.Optional.of(k), 0, false, null, 0).get(0).contains("B");
                }
                check("every trait and every way a city is held has its words", every);
                check("each greeting names your town, in each trait's own words, and a second visit can say it differently", own && varied && voices.size() >= 20);
            }
            for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
                for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
                    var doors = dev.primordia.core.civ.CityBuilder.doors(look, size);
                    var plan = dev.primordia.core.civ.CityBuilder.build(kit(look, land), size, 7);
                    boolean ok = !doors.isEmpty();
                    StringBuilder bad = new StringBuilder();
                    for (int[] d : doors) {
                        String feet = plan.get(d[0], 1, d[1]), ground = plan.get(d[0], 0, d[1]);
                        boolean door = false;
                        for (int[] o : new int[][] {{0, 1}, {0, -1}, {1, 0}, {-1, 0}}) {
                            String b = plan.get(d[0] + o[0], 1, d[1] + o[1]);
                            if (b != null && b.contains("_door[")) door = true;
                        }
                        if ((feet != null && !feet.equals("air")) || !door) { ok = false; bad.append(" ").append(d[0]).append(",").append(d[1]).append("=").append(feet).append("/").append(ground); }
                    }
                    check("every house door opens onto clear ground: " + land + " " + look + " " + size + bad, ok);
                }
        }
        check("a city goes up fast while nobody watches: a full city in under 15 s",
                RivalCityLayout.rowsPerPass(false) > RivalCityLayout.rowsPerPass(true)
                && (2 * dev.primordia.core.civ.CityBuilder.WALLED_HALF + 1 + RivalCityLayout.rowsPerPass(false) - 1) / RivalCityLayout.rowsPerPass(false)
                        * RivalCityLayout.PASS_TICKS <= 15 * 20);
        {
            boolean gentle = true, ends = true;
            for (int land : new int[] {50, 64, 70, 90}) {
                int prev = 64;
                for (int d = 1; d <= RivalCityLayout.TAPER; d++) {
                    int h = RivalCityLayout.taperHeight(64, land, d);
                    gentle &= Math.abs(h - prev) <= Math.max(2, Math.abs(land - 64) / 4) && Math.min(64, land) <= h && h <= Math.max(64, land);
                    prev = h;
                }
                ends &= Math.abs(prev - land) <= Math.max(2, Math.abs(land - 64) / 4) && RivalCityLayout.taperHeight(64, land, RivalCityLayout.TAPER + 1) == land;
            }
            check("the ground round a city slopes from its level to the land's, no cliff", gentle && ends);
        }
        check("no wall cells in a village", RivalCityLayout.wallCells(V).isEmpty() && RivalCityLayout.wallAt(21, 0, V).isEmpty());
        int r = RivalCityLayout.wallRing(T);
        check("gates where the avenues meet the wall", RivalCityLayout.wallAt(r, 0, T).orElseThrow() == RivalCityLayout.WallPart.GATE
                && RivalCityLayout.wallAt(2, -r, T).orElseThrow() == RivalCityLayout.WallPart.GATE
                && RivalCityLayout.wallAt(r, 5, T).orElseThrow() == RivalCityLayout.WallPart.WALL && RivalCityLayout.wallAt(r - 1, 5, T).isEmpty());
        var cells = RivalCityLayout.wallCells(T);
        check("the wall ring is closed, each cell once", cells.size() == 8 * r
                && cells.stream().map(java.util.Arrays::toString).distinct().count() == cells.size());
        check("gates: 5 wide on each of 4 sides", cells.stream().filter(c -> RivalCityLayout.wallAt(c[0], c[1], T).orElseThrow() == RivalCityLayout.WallPart.GATE).count() == 20);
        check("the keeper stands on the square", Math.max(Math.abs(RivalCityLayout.KEEPER[0]), Math.abs(RivalCityLayout.KEEPER[1])) <= RivalCityLayout.SQUARE);

        java.util.List<RivalCityLayout.Sample> flat = new java.util.ArrayList<>();
        for (int[] o : RivalCityLayout.sampleOffsets(18)) flat.add(new RivalCityLayout.Sample(o[0], o[1], 64 + Math.floorMod(o[0], 3), false));
        check("gently rolling dry ground fits", RivalCityLayout.judge(flat) == RivalCityLayout.Site.GOOD && RivalCityLayout.plazaY(flat) >= 64);
        check("the samples reach every edge and the plaza", RivalCityLayout.sampleOffsets(18).stream().anyMatch(o -> o[0] == 18 && o[1] == 18)
                && RivalCityLayout.sampleOffsets(18).stream().anyMatch(o -> o[0] == 0 && o[1] == 0));
        var pond = new java.util.ArrayList<>(flat);
        pond.add(new RivalCityLayout.Sample(0, 0, 63, true));
        check("water on the plaza is wet", RivalCityLayout.judge(pond) == RivalCityLayout.Site.WET);
        var marsh = new java.util.ArrayList<RivalCityLayout.Sample>();
        for (var s : flat) marsh.add(new RivalCityLayout.Sample(s.dx(), s.dz(), s.y(), Math.abs(s.dx()) > 10 && s.dz() > 0));
        check("a marshy footprint is wet", RivalCityLayout.judge(marsh) == RivalCityLayout.Site.WET);
        var hill = new java.util.ArrayList<RivalCityLayout.Sample>();
        for (var s : flat) hill.add(new RivalCityLayout.Sample(s.dx(), s.dz(), 64 + s.dx(), false));
        check("a hillside is steep", RivalCityLayout.judge(hill) == RivalCityLayout.Site.STEEP);
        var peak = new java.util.ArrayList<RivalCityLayout.Sample>();
        for (var s : flat) peak.add(new RivalCityLayout.Sample(s.dx(), s.dz(), s.dx() == 0 && s.dz() == 0 ? 80 : 64, false));
        check("the plaza sits at its middle height, not a peak", RivalCityLayout.plazaY(peak) == 64);
    }

    static void atlasLand() {
        for (var k : AtlasLand.Kind.values()) {
            byte c = AtlasLand.cell(k, 4, true);
            check("a cell keeps its land, light and guess: " + k, AtlasLand.kind(c) == k
                    && AtlasLand.shade(c) == 4 && AtlasLand.guess(c));
        }
        check("unseen land is nothing", AtlasLand.kind((byte) 0) == null);
        long far = AtlasLand.key(-3, 7);
        check("chunk keys read back", AtlasLand.keyX(far) == -3 && AtlasLand.keyZ(far) == 7);

        var chunks = new java.util.HashMap<Long, byte[]>();
        for (int z = -20; z < 20; z++)
            for (int x = -20; x < 20; x++) {
                byte[] c = new byte[AtlasLand.PER_CHUNK];
                java.util.Arrays.fill(c, AtlasLand.cell(x < -8 ? AtlasLand.Kind.WATER
                        : AtlasLand.Kind.MEADOW, 2, false));
                chunks.put(AtlasLand.key(x, z), c);
            }
        for (int reach : new int[]{400, 2500, 9000}) {
            var g = AtlasLand.grid(chunks, 5, -9, reach);
            check("a grid of any reach stays small and finds its land: " + reach, g.side() <= AtlasLand.MAX_SIDE
                    && AtlasLand.kind(g.at(-200, 3)) == AtlasLand.Kind.WATER
                    && AtlasLand.kind(g.at(100, -100)) == AtlasLand.Kind.MEADOW
                    && g.at(390, 0) == 0 && g.at(100000, 0) == 0);
            var back = AtlasLand.Grid.unpack(g.x0(), g.z0(), g.step(), g.side(), g.pack());
            check("and comes over the network whole: " + reach, java.util.Arrays.equals(back.cells(), g.cells()));
        }
        check("a broken grid is an empty one", AtlasLand.Grid.unpack(0, 0, 4, 64, new byte[]{1, 2, 3}).side() == 0);

        check("heights read back to within a step, from the deepest to the highest", AtlasLand.heightOf(AtlasLand.height(63)) >= 61 && AtlasLand.heightOf(AtlasLand.height(63)) <= 63
                && AtlasLand.heightOf(AtlasLand.height(-64)) == -64 && AtlasLand.heightOf(AtlasLand.height(400)) > 300 && AtlasLand.heightOf((byte) 0) == AtlasLand.UNKNOWN);
        check("land read before heights were kept is looked at again", AtlasLand.unseen(new byte[AtlasLand.PER_CHUNK]) && AtlasLand.unseen(chunks.get(AtlasLand.key(0, 0))));
        for (int x = 0; x < 20; x++) for (int z = -20; z < 20; z++) {
            byte[] c = java.util.Arrays.copyOf(chunks.get(AtlasLand.key(x, z)), AtlasLand.KEPT);
            java.util.Arrays.fill(c, AtlasLand.PER_CHUNK, AtlasLand.KEPT, AtlasLand.height(63 + x * 4));
            chunks.put(AtlasLand.key(x, z), c);
        }
        check("a chunk with its heights is done", !AtlasLand.unseen(chunks.get(AtlasLand.key(3, 3))));
        var high = AtlasLand.grid(chunks, 0, 0, 400);
        var sent = AtlasLand.Grid.unpack(high.x0(), high.z0(), high.step(), high.side(), high.pack());
        check("heights come over the network beside the land", sent.same(high) && high.high(200, 0) >= 105 && high.high(-100, 0) == AtlasLand.UNKNOWN && high.high(9000, 0) == AtlasLand.UNKNOWN);

        var realms = java.util.List.of(new Realm(0, 0, 200, 0, 0xE0C040),
                new Realm(300, 0, 200, 0, 0xE0C040), new Realm(-300, 0, 200, 1, 0x3050C0));
        check("a nation's cities join up, and two nations meet halfway", Realm.at(realms, 150, 0).nation() == 0
                && Realm.at(realms, -140, 0).nation() == 0 && Realm.at(realms, -160, 0).nation() == 1
                && Realm.at(realms, 0, 300) == null);

        var rand = new java.util.Random(5);
        var sites = new java.util.ArrayList<Site>(java.util.List.of(new Site(Site.Kind.HALL, 0, 0, 0x4066C8, "")));
        for (int i = 0; i < 53; i++) sites.add(new Site(Site.Kind.values()[1 + rand.nextInt(4)], rand.nextInt(600) - 300, rand.nextInt(600) - 300, 0x9452CC, ""));
        for (int i = 0; i < 273; i++) sites.add(new Site(Site.Kind.CAMP, rand.nextInt(600) - 300, rand.nextInt(600) - 300, 0x9452CC, ""));
        var ways = java.util.List.of(new Way(java.util.List.of(0, 100, 200), java.util.List.of(0, 40, 0), 2, false));
        var ground = new Ground(high, sites, realms, ways);
        boolean cities = true, crowded = false;
        for (int l = 0; l < Ground.LEVELS; l++) {
            var shown = ground.shown(l);
            cities &= shown.stream().filter(s -> sites.get(s.site()).kind() != Site.Kind.CAMP).count() == 54;
            for (var s : shown) if (sites.get(s.site()).kind() == Site.Kind.CAMP) for (var o : shown)
                crowded |= o != s && Math.hypot(o.x() - s.x(), o.z() - s.z()) < (o.size() * sites.get(o.site()).kind().room + s.size() * Site.Kind.CAMP.room) * 0.99;
        }
        check("every city shows from any distance, and no camp stands in another place's way", cities && !crowded);
        atlasSpots();
        var empty = new Ground(AtlasLand.Grid.EMPTY, java.util.List.of(), java.util.List.of(), java.util.List.of()).tile(0, 0, 0);
        check("land nobody has seen is clouds", empty.faces() == 16 * 16 * 5);
        long t = System.nanoTime();
        var hills = new Ground(high, java.util.List.of(), java.util.List.of(), java.util.List.of());
        check("land with heights stands as high as it is", hills.high(0, 70, 0) > hills.high(0, 10, 0) + 5 && hills.high(0, -40, 0) == 0);
        int faces = 0;
        for (int z = -4; z < 4; z++) for (int x = -4; x < 4; x++) {
            var tile = ground.tile(0, x, z);
            faces += tile.faces();
            check("a tile stays within its own bounds", tile.low() >= -6 && tile.high() < 24);
        }
        System.out.println("  64 atlas tiles of " + faces / 64 + " faces laid in " + (System.nanoTime() - t) / 1_000_000 + " ms");
        check("every place and thing has a model", Models.all().stream().allMatch(m -> m.faces() > 10 && m.low() >= 0 && m.high() < 14));

        for (double off : new double[]{Lens.CLOSEST, 700, 5000, Lens.FARTHEST}) for (double near : new double[]{0, 0.5, 1}) {
            var lens = new Lens(Lens.level(off), 120, -340, off, 2, near, 9, Lens.LOW);
            double[] mid = lens.project(lens.x() / lens.wide(), 2, lens.z() / lens.wide(), 200, 110, 240), at = lens.ground(260, 150, 200, 110, 240, 2);
            check("the middle of the view is what is looked at: " + far + ", " + near, Math.hypot(mid[0] - 200, mid[1] - 110) < 1e-6);
            double[] back = lens.project(at[0] / lens.wide(), 2, at[1] / lens.wide(), 200, 110, 240);
            check("a spot on the screen is the spot on the land under it", Math.hypot(back[0] - 260, back[1] - 150) < 1e-6);
        }
    }

    /** Places are drawn larger than they are, and whoever is near one must still be seen on the right side of its wall. */
    private static void atlasSpots() {
        var two = List.of(new Site(Site.Kind.CITY, 0, 0, 0, ""), new Site(Site.Kind.TOWN, 700, -600, 0, ""));
        var ground = new Ground(AtlasLand.Grid.EMPTY, two, List.of(), List.of());
        int reach = two.get(0).reach();
        boolean in = true, out = true, way = true, exact = true, back = true;
        for (double far : new double[]{Lens.CLOSEST, 700, 1500, 2600}) {
            int level = Lens.level(far);
            double room = Site.Kind.CITY.room * ground.shown(level).get(0).size() * far / 100;
            for (int a = 0; a < 360; a += 15) {
                double c = Math.cos(Math.toRadians(a)), s = Math.sin(Math.toRadians(a)), edge = reach / Math.max(Math.abs(c), Math.abs(s));
                double[] inside = ground.drawn(level, far, c * edge * 0.95, s * edge * 0.95), outside = ground.drawn(level, far, c * edge * 1.05, s * edge * 1.05);
                in &= Math.hypot(inside[0], inside[1]) < room * 0.8;
                out &= Math.hypot(outside[0], outside[1]) > room;
                way &= Math.abs(outside[0] * s - outside[1] * c) < 1e-6 && outside[0] * c + outside[1] * s > 0;
                double[] meant = ground.meant(level, far, c * room * 0.9, s * room * 0.9);
                back &= Math.hypot(meant[0], meant[1]) <= reach;
            }
            double[] open = ground.drawn(level, far, -900, 400);
            exact &= open[0] == -900 && open[1] == 400;
        }
        check("whoever is in a city is drawn within its walls, from any distance", in);
        check("whoever is outside a city is drawn outside it, the way they are", out && way);
        check("in the open the spot is the very spot", exact);
        check("a click on a city as it is drawn means the city", back);
        // Beside a place, nothing that is still there may stand before the middle of it.
        var luck = new java.util.Random(11);
        var crowd = new java.util.ArrayList<Site>(List.of(new Site(Site.Kind.VILLAGE, 0, 0, 0, ""), new Site(Site.Kind.CASTLE, 40, 110, 0, ""), new Site(Site.Kind.CITY, -60, -400, 0, "")));
        for (int i = 0; i < 40; i++) crowd.add(new Site(Site.Kind.values()[luck.nextInt(5)], luck.nextInt(1600) - 800, luck.nextInt(1600) - 800, 0, ""));
        var full = new Ground(AtlasLand.Grid.EMPTY, crowd, List.of(), List.of());
        boolean clear = true;
        for (double far : new double[]{Lens.CLOSEST, 900, 2200}) {
            int level = Lens.level(far);
            for (var s : full.shown(level)) {
                var lens = full.beside(level, far, s);
                var away = full.before(lens, s);
                double room = lens.room() * lens.size();
                double[] low = lens.project(s.x() - room * 0.8, s.y(), s.z(), 0, 0, 100), high = lens.project(s.x() + room * 0.8, s.y() + room * 0.5, s.z(), 0, 0, 100);
                for (var o : full.shown(level)) if (o != s && !away.contains(o.site())) {
                    var m = Models.of(crowd.get(o.site()), o.soil());
                    double k = o.size() * lens.size();
                    for (int f = 0; f < m.faces(); f++) {
                        double[] p = lens.project(o.x() + m.at(f, 0) * k, o.y() + m.at(f, 1) * k, o.z() + m.at(f, 2) * k, 0, 0, 100);
                        clear &= p[2] < 0.01 || p[2] > low[2] - room || p[0] < low[0] || p[0] > high[0] || p[1] > low[1] || p[1] < high[1];
                    }
                }
            }
        }
        check("beside a place nothing stands before it, however crowded the land is", clear);
        var village = full.shown(Lens.level(900)).stream().filter(s -> s.site() == 0).findFirst().orElseThrow();
        var hidden = full.before(full.beside(Lens.level(900), 900, village), village);
        check("the castle before a village sinks away, and the city behind it stays", hidden.contains(1) && !hidden.contains(2));
        var dart = Models.of(Models.Token.YOU, 0xE03030);
        float tip = Float.MAX_VALUE;
        for (int f = 0; f < dart.faces(); f++) for (int i = 0; i < 4; i++) tip = Math.min(tip, dart.at(f, i * 5 + 2));
        check("your dart lies on the ground and turns about its tip", tip == 0 && dart.low() == 0);
    }

    /** Who holds the cities that count, who is winning one, and the dots ahead of whoever is on the move. */
    private static void atlasRace() {
        var you = new AtlasRace.Nation("Oakmere", 1, 2, 100, true);
        var red = new AtlasRace.Nation("Redcrag", 2, 3, -20, false);
        var dun = new AtlasRace.Nation("Dunhollow", 3, 1, 60, false);
        var tally = new AtlasRace.Tally(8, List.of(dun, red, new AtlasRace.Nation("Gone", 4, 0, 0, false), you));
        check("you come first, then whoever holds the most, and nobody who holds none", tally.nations().equals(List.of(you, red, dun)) && tally.yours() == 2 && tally.others().equals(List.of(red, dun)));
        check("a square for each city that counts, blank for those of nobody you met", tally.squares(9).equals(List.of(1, 1, 2, 2, 2, 3, 9, 9)));
        check("you are told of even with no city", new AtlasRace.Tally(3, List.of(new AtlasRace.Nation("Oakmere", 1, 0, 100, true))).nations().size() == 1);
        var mine = new AtlasRace.Lead(Bar.TRADE, 40, "Oakmere", 1, true);
        var theirs = new AtlasRace.Lead(Bar.SWAY, 60, "Redcrag", 2, false);
        var less = new AtlasRace.Lead(Bar.FORCE, 10, "Dunhollow", 3, false);
        check("a city's name shows the way that is furthest along", AtlasRace.furthest(List.of(mine, theirs, less)).equals(java.util.Optional.of(theirs)) && AtlasRace.furthest(List.of()).isEmpty());
        check("only others threaten a city of yours, the furthest first", AtlasRace.threats(List.of(less, mine, theirs)).equals(List.of(theirs, less)));
        var dots = AtlasRace.dots(List.of(new double[]{0, 0}, new double[]{10, 0}, new double[]{10, 25}), 8);
        check("dots go round a bend evenly and keep off the end", dots.size() == 3 && dots.get(0)[0] == 8 && dots.get(1)[0] == 10 && Math.abs(dots.get(1)[1] - 6) < 1e-9 && Math.abs(dots.get(2)[1] - 14) < 1e-9);
        check("no way, no dots", AtlasRace.dots(List.of(), 8).isEmpty() && AtlasRace.dots(List.of(new double[]{1, 1}, new double[]{1, 1}), 8).isEmpty());
    }

    static void atlasView() {
        atlasRace();
        boolean inside = true, same = true;
        for (int k = 0; k < 200; k++) {
            var id = new java.util.UUID(k * 7919L, k * 104729L);
            int[] c = AtlasView.rumourCentre(id, 1000, -400);
            inside &= Math.hypot(c[0] - 1000, c[1] + 400) <= AtlasView.RUMOUR_WIDTH / 2.0 - 4;
            same &= java.util.Arrays.equals(c, AtlasView.rumourCentre(id, 1000, -400));
        }
        check("a rumour's ring always holds the city", inside);
        check("and is drawn the same every time", same);
        check("the map reaches the farthest city, at least 256", AtlasView.radius(0, 0, java.util.List.of(new int[]{100, 0})) == 256
                && AtlasView.radius(0, 0, java.util.List.of(new int[]{1150, 0})) >= 1150 + 64);
        check("compass words, north is -z", AtlasView.direction(0, -10).equals("north") && AtlasView.direction(10, 10).equals("south-east")
                && AtlasView.direction(-10, 0).equals("west"));
        check("a rival camp's Atlas kind is its mood until it is won", AtlasView.rivalKind(false, "HOSTILE").equals("hostile")
                && AtlasView.rivalKind(true, "FRIENDLY").equals(AtlasView.TRIBE_WON));
        check("tribe lines say whose tribe and how big", AtlasView.tribeLine(AtlasView.TRIBE_YOURS, "", 1, true).equals("Your town's tribe, 1 member.")
                && AtlasView.tribeLine("wary", "Reedfolk", 4, false).equals("Rival camp of Reedfolk: wary, 4 members, its Totem broken.")
                && AtlasView.tribeLine(AtlasView.TRIBE_WON, "Reedfolk", 4, true).equals("Rival camp won by Reedfolk."));
        check("hostile caps loyalty at 50", AtlasView.loyaltyCap(-60, false).value() == 50);
        check("held by another town: capped at 75 and the card says how to win it over", AtlasView.loyaltyCap(0, true).value() == 75
                && AtlasView.loyaltyCap(0, true).why().contains("above their loyalty"));

        RivalCity c = city(1, RivalTrait.MARTIAL);
        var s = CityStanding.fresh(c.id(), java.util.UUID.randomUUID(), 0).withBar(Bar.SWAY, 30).logged(1, 12, "a Feast", false)
                .withProgress("trade", "deliveries", 2).withProgress("trade", "lastDelivery", 5);
        var standing = RivalCityRules.standing(RivalTrait.MARTIAL, true);
        var card = AtlasView.card(c, s, 0, 0, -13, false, java.util.Map.of("minecraft:sand", "Sand"), CitySheet.of(c, 0).lines());
        check("the card shows the city's sheet: " + card, card.contains("Food: 3 days") && card.contains("Garrison: 8 guards in 1 squad") && card.contains("Militia: 4 citizens"));
        check("the card names the trait and what it means", card.get(0).startsWith("Martial: Respects strength"));
        check("distance and direction", card.stream().anyMatch(l -> l.equals("500 blocks east of your Hall")));
        var feeling = AtlasView.feeling(-13, 7, standing);
        check("the face's reasons: the band and its number, then every modifier: " + feeling, feeling.get(0).equals("Standing: Wary (-13)") && feeling.contains("-15 Martial")
                && feeling.stream().anyMatch(l -> l.startsWith("-10 Your claim")) && feeling.stream().anyMatch(l -> l.startsWith("+7 gifts")));
        check("a city with nothing between you says so", AtlasView.feeling(0, 0, List.of()).equals(List.of("Standing: Neutral (0)", "Nothing between you yet.")));
        check("what a grand act adds has its own line", AtlasView.feeling(40, 0, List.of()).contains("+40 a grand act, while it lasts"));
        check("the bar in a line of text", AtlasView.leading(new Bars(40, 10, 0)).equals("Trade 40 of 100") && AtlasView.leading(Bars.NONE).equals("Nothing won there yet"));
        check("the card leaves feelings and bars to the face and the bar", card.stream().noneMatch(l -> l.startsWith("Standing:") || l.startsWith("Trade 0,")) && card.contains("  +12 a Feast"));
        var bar = AtlasView.progress(s, -13, false);
        check("the one bar tells the three ways apart on hover: " + bar, bar.contains("Trade 0 of 100") && bar.contains("Influence 30 of 100") && bar.contains("Force 0 of 100")
                && bar.stream().noneMatch(l -> l.startsWith("- ")));
        check("and why it stops short", AtlasView.progress(s, -60, true).contains("- Stops at 50 while it is Hostile")
                && AtlasView.progress(s, 0, true).contains("- Stops at 75 while another town holds it"));
        check("the fullest fills the bar and the others with anything are marks on it", new Bars(10, 30, 0).lead() == Bar.SWAY && new Bars(10, 30, 0).behind().equals(List.of(Bar.TRADE))
                && Bars.NONE.behind().isEmpty() && new Bars(20, 20, 20).behind().equals(List.of(Bar.SWAY, Bar.FORCE)));
        check("each way has its path's colour", Bar.TRADE.colour() != Bar.SWAY.colour() && Bar.SWAY.colour() != Bar.FORCE.colour());
        check("a line per route", card.contains("Trade: no route yet (talk to its market keeper to open one)") && card.stream().anyMatch(l -> l.startsWith("Force: no siege")));
    }

    /** The city sheet: what a siege would meet, told roughly until the town knows the city. */
    static void citySheet() {
        RivalCity c = city(4, RivalTrait.MERCHANT);
        var sheet = CitySheet.of(c, 0);
        check("the sheet counts the guards and militia a siege does", sheet.garrison() == c.guards(0) && sheet.hurt() == 0
                && sheet.militia() == dev.primordia.core.civ.war.GuardRules.militia(c.guards(0)));
        var beaten = CitySheet.of(c.withHurt(4, 10, 5).beaten(5), 6);
        check("guards laid up are told apart", beaten.garrison() == c.guards(0) - 4 && beaten.hurt() == 4 && beaten.lines().contains("Garrison: " + beaten.garrison() + " guards in 2 squads, 4 hurt"));
        check("a beaten city's Order is lower, and it is the mood preaching reads", beaten.order() < sheet.order()
                && sheet.order() == Math.round(dev.primordia.core.civ.vehicle.PreachRules.mood(c, 0)));
        var empty = CitySheet.of(c.withStock(Stockpile.EMPTY), 0);
        check("no food reads as none left, and starving from outside", empty.lines().get(0).equals("Food: none left") && empty.rough().get(0).startsWith("Looks starving"));
        check("from outside: " + sheet.rough(), sheet.rough().get(0).startsWith("Looks well fed and ") && sheet.rough().get(0).endsWith("with a strong garrison")
                && CitySheet.of(city(2, RivalTrait.MERCHANT), 0).rough().get(0).endsWith("a fair garrison") && CitySheet.of(city(1, RivalTrait.MERCHANT), 0).rough().get(0).endsWith("a weak garrison"));
        check("a town with moods off and no militia leaves those lines out", new CitySheet(0.5, CitySheet.NONE, 1, 0, CitySheet.NONE, 0).lines()
                .equals(List.of("Food: less than a day", "Garrison: 1 guard")));
        var s = CityStanding.fresh(c.id(), java.util.UUID.randomUUID(), 0);
        voiceJobs();
        tavern();
        safety();
        troubles();
        thanks();
        check("three talks make them known for ten days", CitySheet.known(s.withProgress(dev.primordia.core.civ.rival.CrowdTalk.ROUTE, dev.primordia.core.civ.rival.CrowdTalk.UNTIL, 15), 0, 14)
                && !CitySheet.known(s.withProgress(dev.primordia.core.civ.rival.CrowdTalk.ROUTE, dev.primordia.core.civ.rival.CrowdTalk.UNTIL, 15), 0, 15));
        check("people leave a hungry or a weary city, not one that only grumbles", dev.primordia.core.civ.rival.CrowdTalk.needy(empty)
                && dev.primordia.core.civ.rival.CrowdTalk.needy(new CitySheet(9, 20, 5, 0, 0, 0)) && !dev.primordia.core.civ.rival.CrowdTalk.needy(new CitySheet(9, 45, 5, 0, 0, 0)));
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            boolean words = true, differ = true;
            for (RivalTrait trait : RivalTrait.values()) for (int food : new int[]{0, 1, 2, 9}) for (int order : new int[]{-1, 5, 25, 45, 65, 95}) for (int guards : new int[]{2, 50, 120}) for (int rel : new int[]{-90, 0, 60}) {
                var lines = dev.primordia.core.civ.rival.CrowdTalk.lines(city(2, trait), new CitySheet(food * 0.5, order, guards, 1, 0, 1), dev.primordia.core.civ.rival.CitySafety.parts(guards, 50, 100, 30, new dev.primordia.core.civ.rival.CitySafety.Roads(food == 0 ? 40 : food == 1 ? 8 : 0, food == 2 ? 5 : 0, 0), 0, false, CityTroubles.City.NONE, 0), CityTroubles.City.NONE, 0, rel);
                for (var l : lines) words &= lang.contains("\"primordia.msg.civ.crowd." + l.key() + "\"");
                for (int i = 0; i < 6; i++) differ &= !dev.primordia.core.civ.rival.CrowdTalk.pick(lines, i, 4).equals(dev.primordia.core.civ.rival.CrowdTalk.pick(lines, i + 1, 4));
            }
            check("everything a citizen can say has its words", words);
            check("and the next one says something else", differ);
        } catch (java.io.IOException e) { check("the lang file reads: " + e, false); }
        check("true numbers need a visit, a friend or a hold", !CitySheet.known(s, 0, 0) && !CitySheet.known(s, 29, 50) && CitySheet.known(s, 30, 50)
                && CitySheet.known(s.visited(5), 0, 5 + CitySheet.SEEN_DAYS) && !CitySheet.known(s.visited(5), 0, 6 + CitySheet.SEEN_DAYS)
                && CitySheet.known(s.won(new CityStanding.Held(HeldKind.OCCUPIED, 0, false, true), 50), -80, 50));
    }

    /** What is wrong in a city: it has a cause, weighs more each day, is over with its cause or by somebody's help, and is spoken of. */
    static void troubles() {
        var hideout = java.util.UUID.randomUUID();
        var tribe = java.util.UUID.randomUUID();
        var none = java.util.List.<java.util.UUID>of();
        var well = new CityTroubles.Facts(none, 20, 25, 1, "minecraft:wheat", 0, none);
        check("a city that lacks nothing asks nothing", CityTroubles.dawn(CityTroubles.City.NONE, well, 5).equals(CityTroubles.City.NONE));
        var bad = new CityTroubles.Facts(java.util.List.of(hideout), 5, 25, 0.3, "minecraft:wheat", 2.4, java.util.List.of(tribe));
        var c = CityTroubles.dawn(CityTroubles.City.NONE, bad, 5);
        check("everybody has one thing on their mind, robbers before too few guards: " + c.open(), c.open().size() == 3 && c.of(Voice.Role.CAPTAIN).orElseThrow().kind() == CityTroubles.Kind.ROBBERS
                && c.of(Voice.Role.KEEPER).orElseThrow().count() == 48 && c.of(Voice.Role.SPEAKER).orElseThrow().about().equals(tribe) && c.of(Voice.Role.CHIEF).isEmpty());
        check("one takes a little Security at first", c.of(CityTroubles.Kind.ROBBERS).orElseThrow().drag(0) == CityTroubles.FIRST && c.drag(CityTroubles.Kind.ROBBERS, 1) == 3 && c.drag(CityTroubles.Kind.GUARDS, 1) == 0);
        var later = c;
        for (int d = 6; d < 30; d++) later = CityTroubles.dawn(later, bad, d);
        check("more each day, to an end", later.of(CityTroubles.Kind.ROBBERS).orElseThrow().drag(0) == 8 && later.of(CityTroubles.Kind.RAID).orElseThrow().drag(0) == 0);
        var often = CitySafety.Roads.NONE.robbedOn(4).robbedOn(4).robbedOn(4);
        check("a hideout takes no more than robberies may alone, and a raid nothing beside what it takes itself", CitySafety.parts(25, 25, 50, 40, CitySafety.Roads.NONE, 6, false, later, 0).equals(new CitySafety.Parts(60, -8, 0, -6, 0, -5))
                && CitySafety.parts(25, 25, 50, 40, often, 30, false, later, 0).equals(new CitySafety.Parts(60, -CitySafety.ROBBED_MOST, 0, -CitySafety.TRIBES_MOST, 0, -5)));
        var few = CityTroubles.dawn(CityTroubles.City.NONE, new CityTroubles.Facts(none, 5, 25, 1, "", 0, none), 5);
        check("nor does a thin garrison take more than having none", CitySafety.parts(25, 25, 50, 40, CitySafety.Roads.NONE, 0, false, few, 9).guards() == 55 && CitySafety.parts(0, 25, 50, 40, CitySafety.Roads.NONE, 0, false, few, 9).guards() == CitySafety.BARE);
        check("a tribe that is helped needs half as long, two days at least", VillageRules.helped(8) == 4 && VillageRules.helped(5) == 3 && VillageRules.helped(3) == 2 && VillageRules.helped(1) == 1);
        check("it is over when its cause is, and nobody is thanked", CityTroubles.dawn(later, well, 30).equals(CityTroubles.City.NONE));
        check("a market has to be full again before nobody speaks of it", CityTroubles.dawn(c, new CityTroubles.Facts(none, 20, 25, 0.8, "", 0, none), 6).open().size() == 1
                && CityTroubles.dawn(CityTroubles.City.NONE, new CityTroubles.Facts(none, 20, 25, 0.8, "", 0, none), 6).open().isEmpty());
        var town = java.util.UUID.randomUUID();
        var helped = c.solved(c.of(CityTroubles.Kind.HUNGER).orElseThrow(), 5, java.util.Optional.of(town), "Oakmere");
        check("who helped is spoken of for a while", helped.open().size() == 2 && helped.thanks(18).orElseThrow().by().equals("Oakmere") && helped.thanks(19).isEmpty());
        check("and the same isn't asked again at once", CityTroubles.dawn(helped, bad, 6).of(CityTroubles.Kind.HUNGER).isEmpty() && CityTroubles.dawn(helped, bad, 13).of(CityTroubles.Kind.HUNGER).isPresent());
        var cleared = c.solved(c.of(CityTroubles.Kind.ROBBERS).orElseThrow(), 5, java.util.Optional.empty(), "Lord Vess");
        check("with the robbers gone the captain has time for the garrison", CityTroubles.dawn(cleared, new CityTroubles.Facts(none, 5, 25, 1, "", 0, none), 6).of(Voice.Role.CAPTAIN).orElseThrow().kind() == CityTroubles.Kind.GUARDS);
        check("lords wait some days, and don't always help", !CityTroubles.lordHelps(c.open().get(0), 0) && CityTroubles.lordHelps(later.open().get(0), 0.3) && !CityTroubles.lordHelps(later.open().get(0), 0.4));
        check("a better hero is sooner back and surer", CityTroubles.days(0) == 4 && CityTroubles.days(150) == 1 && CityTroubles.fails(0) == 0.5 && CityTroubles.fails(45) == 0.2 && CityTroubles.fails(CityTroubles.SURE) == 0);
        var state = CityTroubles.State.NONE.with(town, helped);
        check("a city without any isn't kept", state.of(town).equals(helped) && state.with(town, CityTroubles.City.NONE).cities().isEmpty());
        var duty = dev.primordia.core.civ.hero.Duty.help(town, CityTroubles.Kind.RAID, 0);
        check("a hero is asked by the city and what is wrong there", dev.primordia.core.civ.hero.Duty.asked(duty.asked()).orElseThrow().equals(duty) && duty.trouble().orElseThrow() == CityTroubles.Kind.RAID
                && dev.primordia.core.civ.hero.Duty.asked("help:" + town + ",9").isEmpty() && dev.primordia.core.civ.hero.Duty.asked("help:" + town).isEmpty());
        var shrunk = city(3, RivalTrait.BUILDER);
        shrunk = shrunk.withGarrison(shrunk.roster().garrison().stream().limit(1).map(q -> q.withSize(2)).toList());
        var armed = Garrisons.armed(shrunk, CityTroubles.recruits(shrunk.resting()));
        check("iron arms some recruits, never more than it keeps by itself", armed.roster().size() == 2 + CityTroubles.recruits(shrunk.resting()) && Garrisons.armed(armed, 999).roster().size() == shrunk.resting());
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            boolean words = true;
            for (var k : CityTroubles.Kind.values()) for (String key : new String[]{"troubles.", "troubles.done.", "troubles.lord.", "troubles.new.", "crowd.trouble.", "crowd.helped."}) words &= lang.contains("\"primordia.msg.civ." + key + k.id() + "\"");
            check("each has its words", words);
        } catch (java.io.IOException e) { check("the lang file reads: " + e, false); }
    }

    /** Thanks for help nobody asked for. */
    static void thanks() {
        var k = dev.primordia.core.civ.rival.Thanks.Kind.values();
        check("a city's own danger counts for most, a cart for least", java.util.Arrays.stream(k).allMatch(x -> x.city <= dev.primordia.core.civ.rival.Thanks.Kind.CITY.city && x.city >= dev.primordia.core.civ.rival.Thanks.Kind.CART.city));
        check("somebody remembers each", java.util.Arrays.stream(k).allMatch(x -> x.who != null && x.person > 0 || x.tribe > 0));
        check("a city that is held grows more loyal by half as much", dev.primordia.core.civ.rival.Thanks.loyalty(dev.primordia.core.civ.rival.Thanks.Kind.CITY.city) == 3 && dev.primordia.core.civ.rival.Thanks.loyalty(dev.primordia.core.civ.rival.Thanks.Kind.CART.city) == 1);
        java.util.function.ToIntFunction<dev.primordia.core.civ.rival.Thanks.Kind> day4 = x -> x == dev.primordia.core.civ.rival.Thanks.Kind.CART ? dev.primordia.core.civ.rival.Thanks.kept(4) : x == dev.primordia.core.civ.rival.Thanks.Kind.CITY ? dev.primordia.core.civ.rival.Thanks.kept(3) : 0;
        int had = dev.primordia.core.civ.rival.Thanks.had(day4, 4);
        check("a day's largest thanks count, not those of another day", had == dev.primordia.core.civ.rival.Thanks.Kind.CART.city && dev.primordia.core.civ.rival.Thanks.had(day4, 5) == 0 && dev.primordia.core.civ.rival.Thanks.had(x -> 0, 0) == 0);
        check("one more that day brings only what it is worth more", dev.primordia.core.civ.rival.Thanks.more(dev.primordia.core.civ.rival.Thanks.Kind.CARAVAN.city, had) == 1 && dev.primordia.core.civ.rival.Thanks.more(dev.primordia.core.civ.rival.Thanks.Kind.CART.city, had) == 0 && dev.primordia.core.civ.rival.Thanks.more(dev.primordia.core.civ.rival.Thanks.Kind.CART.city, dev.primordia.core.civ.rival.Thanks.Kind.CITY.city) == 0);
        check("a tribe keeps its day and its thanks", java.util.Arrays.stream(k).allMatch(x -> dev.primordia.core.civ.rival.Thanks.tribeHad(dev.primordia.core.civ.rival.Thanks.tribeKept(4, x.tribe), 4) == x.tribe) && dev.primordia.core.civ.rival.Thanks.tribeHad(dev.primordia.core.civ.rival.Thanks.tribeKept(4, 8), 5) == 0 && dev.primordia.core.civ.rival.Thanks.tribeHad(0, 0) == 0);
        int kept = dev.primordia.core.civ.rival.Thanks.kept(0);
        check("people speak of it for two weeks, also of a first day's", dev.primordia.core.civ.rival.Thanks.spokenOf(kept, 0) && dev.primordia.core.civ.rival.Thanks.spokenOf(kept, 13) && !dev.primordia.core.civ.rival.Thanks.spokenOf(kept, 14)
                && !dev.primordia.core.civ.rival.Thanks.spokenOf(0, 0));
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            check("each has its words", java.util.Arrays.stream(k).allMatch(x -> java.util.stream.Stream.of("thanks.", "thanks.why.", "crowd.saved.").allMatch(w -> lang.contains("\"primordia.msg.civ." + w + x.id() + "\""))));
        } catch (java.io.IOException e) { check("the lang file reads: " + e, false); }
    }

    /** How safe a city is: what the roads do to it, and what that does to its people, its income and who moves in. */
    static void safety() {
        var quiet = CitySafety.Roads.NONE;
        java.util.function.BiFunction<Integer, CitySafety.Roads, Double> of = (guards, roads) -> CitySafety.parts(guards, 25, 50, 40, roads, 0, false, CityTroubles.City.NONE, 0).sum();
        check("a quiet city with its usual guards is as it always was", of.apply(25, quiet) == CitySafety.QUIET && CitySafety.mood(CitySafety.QUIET) == 0
                && CitySafety.income(CitySafety.QUIET) == 1 && CitySafety.loyalty(CitySafety.QUIET) == 0 && CitySafety.asTown(CitySafety.QUIET) == 100);
        check("more guards help a little, and none at all leaves it uneasy", of.apply(50, quiet) == CitySafety.QUIET + CitySafety.STRONG && of.apply(0, quiet) == CitySafety.BARE);
        var once = quiet.robbedOn(4);
        check("a robbery takes some of it, and one alone changes little", of.apply(25, once) == CitySafety.QUIET - CitySafety.ROBBED && CitySafety.mood(of.apply(25, once)) == 0);
        var often = quiet;
        for (int i = 0; i < 9; i++) often = often.robbedOn(4);
        double lawless = of.apply(0, often);
        check("robbers alone never make a guarded city unsafe", of.apply(25, often) == CitySafety.UNSAFE && CitySafety.loyalty(CitySafety.UNSAFE) == 0);
        check("with nobody on guard they make it lawless, and there is an end to it: " + lawless, often.robbed() == CitySafety.ROBBED_MOST && lawless == 20 && CitySafety.mood(lawless) == -6
                && CitySafety.loyalty(lawless) == -2 && !CitySafety.welcomes(lawless) && Math.abs(CitySafety.income(lawless) - 0.94) < 1e-9);
        check("robbers beaten give some back", of.apply(0, often.beatenOn(4)) == lawless + CitySafety.BEATEN);
        check("a hideout gone gives more, and there is an end to that too", quiet.clearedOn(1).beaten() == CitySafety.HIDEOUT && quiet.clearedOn(1).clearedOn(1).clearedOn(1).beaten() == CitySafety.BEATEN_MOST);
        check("a city taken by force has some days to find its guards", CitySafety.loyalty(20, HeldKind.OCCUPIED, 2) == 0 && CitySafety.loyalty(20, HeldKind.OCCUPIED, 3) == -2 && CitySafety.loyalty(20, HeldKind.PARTNER, 0) == -2);
        check("all of it fades in time", often.on(9).robbed() < often.robbed() * 0.55 && often.on(60).quiet() && often.on(3).equals(often));
        check("a siege and raided tribes count too", CitySafety.parts(25, 25, 50, 40, quiet, 6, true, CityTroubles.City.NONE, 0).sum() == CitySafety.QUIET - 6 - CitySafety.SIEGE);
        check("raided tribes alone never make a guarded city lawless", CitySafety.loyalty(CitySafety.parts(25, 25, 50, 40, quiet, 48, false, CityTroubles.City.NONE, 0).sum()) == -1);
        var id = java.util.UUID.randomUUID();
        var state = CitySafety.State.NONE.with(id, once);
        check("what is quiet again isn't kept", state.of(id, 4).equals(once) && state.with(java.util.UUID.randomUUID(), quiet.robbedOn(90)).roads().size() == 1 && state.without(id).roads().isEmpty());

        RivalCity c = city(2, RivalTrait.DEVOUT);
        double calm = dev.primordia.core.civ.vehicle.PreachRules.ruled(c, 0, CitySafety.QUIET), afraid = dev.primordia.core.civ.vehicle.PreachRules.ruled(c, 0, lawless);
        check("its people hold it against whoever rules them", calm - afraid == 6);
        var good = RivalCityRules.day(c, 1, false, 1, 1, CitySafety.QUIET).city();
        var bad = RivalCityRules.day(c, 1, false, 1, 1, 0).city();
        check("a quiet day is the day it always had", good.equals(RivalCityRules.day(c, 1, false, 1).city()));
        check("a lawless city takes in nobody and earns no more than a quiet one", bad.citizens() <= good.citizens() && RivalCityRules.day(c, 1, false, 1, 1, 0).action() != RivalCityRules.Action.GROW);
        RivalCity room = c;
        for (int d = 1; d < 40 && RivalCityRules.day(room, d, false, 1).action() != RivalCityRules.Action.GROW; d++) room = RivalCityRules.day(room, d, false, 1).city();
        if (RivalCityRules.day(room, 50, false, 1).action() == RivalCityRules.Action.GROW)
            check("one that would grow doesn't while it is lawless", RivalCityRules.day(room, 50, false, 1, 1, CitySafety.SHUNNED - 1).action() != RivalCityRules.Action.GROW
                    && RivalCityRules.day(room, 50, false, 1, 1, CitySafety.SHUNNED).action() == RivalCityRules.Action.GROW);
    }

    /** What stands between a place and whoever comes to take it, and when a city is open to each way. */
    static void defenders() {
        var none = dev.primordia.core.civ.rival.RivalCityLayout.Wall.NONE; var palisade = dev.primordia.core.civ.rival.RivalCityLayout.Wall.PALISADE; var stone = dev.primordia.core.civ.rival.RivalCityLayout.Wall.STONE;
        check("a soldier is one and twenty citizens another", CityDefence.of(6, 20, 0, 0, 0, 0, none).sum() == 7);
        check("a tower is 4, an engine 8, an iron golem 4 and a snow golem 1", CityDefence.of(0, 0, 1, 1, 1, 1, none).sum() == 17);
        check("golems count up to 3 of each, so that no farm of them makes a town safe", CityDefence.of(0, 0, 0, 0, 50, 50, none).sum() == 15);
        check("a palisade makes a third more of it, and stone two", CityDefence.of(30, 0, 0, 0, 0, 0, palisade).sum() == 40 && CityDefence.of(30, 0, 0, 0, 0, 0, stone).sum() == 50);
        check("nobody there is nothing", CityDefence.of(0, 0, 0, 0, 0, 0, stone).sum() == 0 && CityDefence.of(-3, 0, 0, 0, 0, 0, none).sum() == 0);
        check("Force is open from twice the Defenders and half open from one and a half", WayIn.force(40, 20) == WayIn.OPEN && WayIn.force(39, 20) == WayIn.HALF && WayIn.force(30, 20) == WayIn.HALF
                && WayIn.force(29, 20) == WayIn.SHUT && WayIn.force(0, 0) == WayIn.SHUT && WayIn.force(1, 0) == WayIn.OPEN);
        check("Influence by the Mood", WayIn.influence(0) == WayIn.OPEN && WayIn.influence(2) == WayIn.OPEN && WayIn.influence(3) == WayIn.HALF && WayIn.influence(4) == WayIn.SHUT);
        check("Trade by the Standing", WayIn.trade(20) == WayIn.OPEN && WayIn.trade(19) == WayIn.HALF && WayIn.trade(0) == WayIn.HALF && WayIn.trade(-1) == WayIn.SHUT);

        var doors = new dev.primordia.core.civ.rival.Doors(20, 30, 0, 20, -30);
        check("a city's card says how open each way is and what would open it", doors.way(Bar.FORCE) == WayIn.HALF && doors.way(Bar.SWAY) == WayIn.OPEN && doors.way(Bar.TRADE) == WayIn.SHUT
                && doors.best() == Bar.SWAY && doors.needed(true) == 30 && doors.needed(false) == 40);
        check("of two that are as open the one that needs no more than going there is named", new dev.primordia.core.civ.rival.Doors(20, 40, 0, 20, 90).best() == Bar.FORCE);

        // A rival's moves on what a town holds, as the balance of rivals has them.
        var moves = dev.primordia.core.civ.rival.MoveTuning.now();
        check("the moves in the file are the usual ones", moves.equals(dev.primordia.core.civ.rival.MoveTuning.USUAL));
        check("Force is open to a rival from twice the Defenders and half open from as many", moves.force(40, 20, -1) == WayIn.OPEN && moves.force(20, 20, -1) == WayIn.HALF && moves.force(19, 20, -1) == WayIn.SHUT);
        check("and shut to one that thinks no ill of the town", moves.force(400, 20, 0) == WayIn.SHUT);
        java.util.function.BiFunction<Integer, Integer, Integer> visits = (vehicles, pips) -> {
            // One day in three, until the bar is full; 0 if it never is within a month.
            double mood = pips * 20;
            int bar = 0;
            for (int day = 1; day <= 30; day++) {
                if (day % 3 == 1) bar += moves.visit(vehicles, mood, 30);
                if (bar >= dev.primordia.core.civ.rival.CityRace.FULL) return day;
                bar = Math.max(0, bar - moves.drift(mood, 30));
            }
            return 0;
        };
        check("three vehicles take a city at no pips in 4 days, at 1 in 7 to 10, and never at 2: " + visits.apply(3, 0) + ", " + visits.apply(3, 1) + ", " + visits.apply(3, 2),
                visits.apply(3, 0) == 4 && visits.apply(3, 1) >= 7 && visits.apply(3, 1) <= 10 && visits.apply(3, 2) == 0);
        check("nobody listens at 4 pips", moves.visit(4, 80, 30) == 0);
        check("four deliveries a day are 24 at no Standing, more at 60, none under 0", moves.trade(4, 0) == 2400 && moves.trade(4, 60) == 3840 && moves.trade(4, -1) == 0);

        // What a new city reads by its level, all of it counted: the balance's 6, 12, 20, 32 and 45 for a middling one.
        java.util.function.Function<RivalTrait, List<Integer>> read = t -> java.util.stream.IntStream.rangeClosed(1, 5).mapToObj(l -> city(l, t))
                .map(x -> CityDefence.of(x.guards(0), x.citizens(), x.count(TownBuilding.WATCHTOWER), 0, 0, 0, dev.primordia.core.civ.rival.RivalCityLayout.Wall.of(x.size())).sum()).toList();
        check("a Merchant city's Defenders: " + read.apply(RivalTrait.MERCHANT), read.apply(RivalTrait.MERCHANT).equals(List.of(6, 12, 19, 33, 45)));
        check("a Martial one has more and a Devout one fewer", read.apply(RivalTrait.MARTIAL).equals(List.of(9, 19, 30, 47, 67)) && read.apply(RivalTrait.DEVOUT).equals(List.of(4, 7, 11, 22, 28)));

        // An old world's garrison comes down to its new size, some at each dawn, and never where it isn't its own to thin.
        RivalCity old = city(5, RivalTrait.MERCHANT);
        old = old.withGarrison(List.of(dev.primordia.core.civ.war.Squad.levies(java.util.UUID.randomUUID(), 100, old.species(), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, old.id()))));
        List<Integer> sizes = new java.util.ArrayList<>();
        RivalCity c = old;
        for (int d = 0; d < 20; d++) {
            c = c.withGarrison(Garrisons.dawn(c, 1, true, List.of(), t -> List.of()));
            sizes.add(c.roster().size());
        }
        check("a quarter of those over it leave at a dawn: " + sizes, sizes.get(0) == 80 && sizes.get(1) == 65 && sizes.get(19) == 21);
        check("several dawns at once are the same as one by one", old.withGarrison(Garrisons.dawn(old, 2, true, List.of(), t -> List.of())).roster().size() == 65);
        check("a city somebody holds, or one besieged, keeps them all", old.withGarrison(Garrisons.dawn(old, 5, false, List.of(), t -> List.of())).roster().size() == 100);
    }

    /** A rival city's troops: who they are, how the lost are replaced, and how they learn. */
    static void garrisons() {
        int eight = dev.primordia.core.civ.war.SquadTuning.now().size();
        var levy = dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 1 && !t.elite() && !t.next().isEmpty()).findFirst().orElseThrow();
        java.util.function.Function<dev.primordia.core.civ.war.Troop, List<dev.primordia.core.civ.war.Troop>> next = dev.primordia.core.civ.war.Troop::next;
        boolean within = true, small = true, one = true;
        for (RivalTrait trait : RivalTrait.values()) for (int level : new int[]{1, 2, 4}) {
            RivalCity c = city(level, trait).metNow();
            for (int day = 1; day <= 60; day++) {
                c = RivalCityRules.day(c.withStock(c.stock().add(Resource.MATERIALS, 60).add(Resource.WEALTH, 20)), day).city();
                if (day % 13 == 0) c = c.withRoster(c.roster().fell(c.roster().garrison().get(0).id(), true, day, day)).withHurt(day / 6, day + 3, day);
                int was = c.roster().size();
                c = c.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(c, 1, false, java.util.Collections.nCopies(4, levy), next));
                one &= c.roster().size() <= was + 4 && c.roster().size() >= was;
                within &= c.roster().size() == c.guardsAtMost() || Math.abs(c.roster().size() - c.guardsAtMost()) < Math.abs(was - c.guardsAtMost());
                small &= c.roster().garrison().stream().allMatch(s -> s.size() > 0 && s.size() <= eight)
                        && c.roster().garrison().stream().map(dev.primordia.core.civ.war.Squad::id).distinct().count() == c.roster().garrison().size();
            }
        }
        check("a garrison grows to its size, four in a dawn at most, and nobody leaves one that somebody holds", within && one);
        check("no squad is larger than eight or empty, and each has its own id", small);
        RivalCity village = city(1, RivalTrait.MERCHANT), town = city(2, RivalTrait.MERCHANT), big = city(4, RivalTrait.MERCHANT), martial = city(1, RivalTrait.MARTIAL);
        var L = dev.primordia.core.civ.war.Squad.Rank.LEVY; var G = dev.primordia.core.civ.war.Squad.Rank.GUARD; var V = dev.primordia.core.civ.war.Squad.Rank.VETERAN;
        check("ranks by size, a Martial city one better", ranks(village).equals(all(L, 1)) && ranks(town).equals(all(G, 1)) && ranks(big).equals(best(V, G))
                && ranks(martial).equals(all(G, 1)));
        var own = big.roster().garrison().get(0);
        check("a squad is of the city's species and from it", own.species().equals(big.species()) && own.home().equals(new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, big.id())));
        RivalCity room = village.grown(4, 40, big.buildings(), village.stock());
        check("a city that grows has room for more, and nobody appears in it", room.roster().equals(village.roster()) && dev.primordia.core.civ.rival.Garrisons.room(room) > 0);
        RivalCity robbed = village.withRoster(village.roster().fell(own(village), false, 5, 9).captured(own(village), 1, 5).fell(own(village), true, 5, 9));
        check("the dead and the captured are gone for good", robbed.guards(5) == village.guards(5) - 2 && robbed.guards(500) == village.guards(5) - 2 && dev.primordia.core.civ.rival.Garrisons.room(robbed) == dev.primordia.core.civ.rival.Garrisons.room(village) + 2);
        RivalCity again = robbed.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(robbed, 1, true, List.of(levy), next));
        RivalCity shaken = village.withLastDay(40).beaten(40);
        java.util.function.ToIntFunction<RivalCity> hiring = c -> dev.primordia.core.civ.rival.Garrisons.hiring(c, 5);
        check("nobody joins on the day a city was beaten, nor the next", hiring.applyAsInt(village) == 5 && hiring.applyAsInt(shaken) == 0 && hiring.applyAsInt(shaken.withLastDay(41)) == 0
                && hiring.applyAsInt(shaken.withLastDay(42)) == 1 && hiring.applyAsInt(shaken.withLastDay(60)) == 5);
        check("the same recruits make the same squads", dev.primordia.core.civ.rival.Garrisons.dawn(robbed, 1, true, List.of(levy), next).equals(dev.primordia.core.civ.rival.Garrisons.dawn(robbed, 1, true, List.of(levy), next)));
        check("one recruit fills one place", again.roster().size() == village.roster().size() - 1 && dev.primordia.core.civ.rival.Garrisons.dawn(robbed, 1, true, List.of(), next).equals(robbed.roster().garrison()));
        RivalCity bare = town.withGarrison(List.of()), fresh = bare.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(bare, 1, true, java.util.Collections.nCopies(4, levy), next));
        int days = 1;
        while (days < 30 && !ranks(fresh).equals(List.of(G))) { fresh = fresh.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(fresh, 1, true, List.of(), next)); days++; }
        check("recruits come as they are and are as good as their town's after three dawns: " + days, days == 3 && fresh.roster().size() == 4
                && fresh.roster().garrison().get(0).troop().filter(levy.next()::contains).isPresent());
        check("a town's captives come home to it", dev.primordia.core.civ.rival.Garrisons.with(fresh, fresh.roster().garrison()).stream().mapToInt(dev.primordia.core.civ.war.Squad::size).sum() == 8);
        RivalCity grown = room.mustered();
        check("one founded that large has better its squads' ranks and keeps the squads", ranks(grown).equals(best(V, G))
                && grown.roster().garrison().get(0).id().equals(village.roster().garrison().get(0).id()));
        RivalCity shrunk = grown.grown(1, 4, List.of(TownBuilding.HOUSE), village.stock()).mustered();
        check("one that shrinks loses the newest first", shrunk.roster().garrison().size() < grown.roster().garrison().size() && shrunk.roster().garrison().get(0).id().equals(own(grown)));
        check("only a Martial city of level 5 has a squad of Elites", dev.primordia.core.civ.rival.Garrisons.rank(5, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, 0) == dev.primordia.core.civ.war.Squad.Rank.ELITE
                && dev.primordia.core.civ.rival.Garrisons.rank(4, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, 0) == dev.primordia.core.civ.war.Squad.Rank.VETERAN);
        var hardened = new dev.primordia.core.civ.war.Squad(own(big), V, own.troop(), own.size(), List.of(), own.species(), own.home(), 500, 0);
        int last = big.roster().garrison().size() - 1;
        var known = new java.util.ArrayList<>(big.roster().garrison());
        known.set(0, hardened);
        RivalCity veteran = big.withRoster(big.roster().withGarrison(known)).withHurt(3, 9, 4).beaten(4);
        var after = veteran.roster().garrison();
        int raw = big.roster().garrison().get(last).size(); // the least trained are hurt first, and then the others
        check("what it learnt is kept through a defeat", after.get(0).xp() == 500 && after.stream().skip(1).mapToInt(x -> x.fit(8)).sum() == big.roster().size() - own.size() - 3 && after.get(0).fit(8) == own.size()
                && after.get(0).fit(9) == own.size() && after.get(last).fit(9) == raw);
        check("a Martial city's are better, and raising them twice changes nothing", ranks(town.withTrait(RivalTrait.MARTIAL).mustered()).equals(all(V, 2))
                && veteran.mustered().equals(veteran) && grown.mustered().equals(grown));
        var moved = big.withSpecies(java.util.UUID.randomUUID());
        check("a city given its own people has guards of them", moved.roster().garrison().stream().allMatch(s -> s.species().equals(moved.species())) && moved.roster().voices().equals(big.roster().voices()));
    }

    private static List<dev.primordia.core.civ.war.Squad.Rank> ranks(RivalCity c) {
        return c.roster().garrison().stream().map(dev.primordia.core.civ.war.Squad::rank).toList();
    }

    private static List<dev.primordia.core.civ.war.Squad.Rank> all(dev.primordia.core.civ.war.Squad.Rank rank, int squads) {
        return java.util.Collections.nCopies(squads, rank);
    }

    /** Two squads, of which the first is the best. */
    private static List<dev.primordia.core.civ.war.Squad.Rank> best(dev.primordia.core.civ.war.Squad.Rank first, dev.primordia.core.civ.war.Squad.Rank others) {
        return java.util.stream.Stream.concat(all(first, 1).stream(), all(others, 1).stream()).toList();
    }

    /** A city with no more than so many troops. */
    private static RivalCity few(int troops, int level) {
        RivalCity c = city(level, RivalTrait.DEVOUT);
        var first = c.roster().garrison().get(0);
        return c.withGarrison(troops == 0 ? List.of() : List.of(first.withSize(troops)));
    }

    private static java.util.UUID own(RivalCity c) {
        return c.roster().garrison().get(0).id();
    }

    /** The four voices saved with every city. */
    static void voices() {
        boolean four = true, differ = true;
        java.util.Set<List<Voice>> casts = new java.util.HashSet<>();
        for (long seed = 0; seed < 200; seed++) {
            var v = Voice.cast(seed * 0x9E3779B97F4A7C15L);
            casts.add(v);
            for (Voice.Role r : Voice.Role.values()) four &= v.size() == 4 && v.get(r.ordinal()).role() == r;
            for (Voice x : v) differ &= x.tempers().size() == 2 && x.tempers().get(0).mark != x.tempers().get(1).mark;
        }
        check("every city has its four voices, with tempers on two different marks", four && differ);
        check("cities' voices differ: " + casts.size(), casts.size() > 150);
        RivalCity c = city(1, RivalTrait.MARTIAL);
        long seed = c.id().getMostSignificantBits();
        check("a city's voices are the same every time", c.roster().voices().equals(Voice.cast(seed)));
        var captain = new Voice(Voice.Role.CAPTAIN, List.of(Voice.Temper.SLY, Voice.Temper.GENTLE), -40);
        var mended = new CityRoster(List.of(), Voice.complete(List.of(captain), seed));
        check("a saved voice is kept and the missing found again", mended.voice(Voice.Role.CAPTAIN).equals(captain)
                && mended.voice(Voice.Role.KEEPER).equals(c.roster().voice(Voice.Role.KEEPER)));
        check("nobody thinks ill of themselves", new Voice(Voice.Role.CHIEF, List.of(), -90).ofChief() == 0);
        var s = CityStanding.fresh(c.id(), java.util.UUID.randomUUID(), 0);
        check("a voice thinks as its city until it leans", Voice.opinion(s, Voice.Role.KEEPER, 35) == 35
                && Voice.opinion(s.withProgress(Voice.ROUTE, "keeper", -20), Voice.Role.KEEPER, 35) == 15
                && Voice.opinion(s.withProgress(Voice.ROUTE, "keeper", 90), Voice.Role.KEEPER, 35) == 100);
        RivalCity changed = c.withTrait(RivalTrait.HERMIT).metNow();
        check("meeting a city keeps the trait whose look it stands in", changed.founded() == RivalTrait.MARTIAL && changed.trait() == RivalTrait.HERMIT);
    }

    /** A chief's favours and news (playtest 24 Dec: chiefs did nothing but greet). */
    static void chiefFavours() {
        check("each trait has a favour of its own", ChiefFavours.kind(RivalTrait.MARTIAL) == ChiefFavours.Kind.SOLDIERS
                && ChiefFavours.kind(RivalTrait.MERCHANT) == ChiefFavours.Kind.PURSE && ChiefFavours.kind(RivalTrait.DEVOUT) == ChiefFavours.Kind.BLESSING
                && ChiefFavours.kind(RivalTrait.BUILDER) == ChiefFavours.Kind.MASONS && ChiefFavours.kind(RivalTrait.HERMIT) == ChiefFavours.Kind.SECRET);
        check("only a warm or close chief grants one", ChiefFavours.refusal(ChiefTalk.Mood.NEUTRAL, false, 0, 5).orElse(null) == ChiefFavours.Refusal.NOT_WARM
                && ChiefFavours.refusal(ChiefTalk.Mood.HOSTILE, false, 0, 5).isPresent()
                && ChiefFavours.refusal(ChiefTalk.Mood.WARM, false, 0, 5).isEmpty() && ChiefFavours.refusal(ChiefTalk.Mood.CLOSE, false, 0, 5).isEmpty());
        check("a held city's chief grants it whatever its mood", ChiefFavours.refusal(ChiefTalk.Mood.COLD, true, 0, 5).isEmpty());
        // Asked on online day 5 (kept as 6): not again until day 8.
        check("then it rests three days", ChiefFavours.refusal(ChiefTalk.Mood.WARM, false, 6, 7).orElse(null) == ChiefFavours.Refusal.RESTING
                && ChiefFavours.rest(6, 5) == 3 && ChiefFavours.rest(6, 7) == 1 && ChiefFavours.refusal(ChiefTalk.Mood.WARM, false, 6, 8).isEmpty());
        check("the large favour is a close chief's or a held city's", ChiefFavours.large(ChiefTalk.Mood.CLOSE, false) && ChiefFavours.large(ChiefTalk.Mood.COLD, true)
                && !ChiefFavours.large(ChiefTalk.Mood.WARM, false));
        check("a large favour is twice a small one", ChiefFavours.soldiers(true) == 2 * ChiefFavours.soldiers(false) && ChiefFavours.masons(true) == 2 * ChiefFavours.masons(false)
                && ChiefFavours.purse(4, true) == CityDealings.tribute(4) && ChiefFavours.purse(4, false) == CityDealings.tribute(4) / 2
                && ChiefFavours.blessingSeconds(true) == 2 * ChiefFavours.blessingSeconds(false) && ChiefFavours.secrets(true) == 2);
        check("lent soldiers never stop a whole raid", ChiefFavours.raidersLeft(6, 4) == 2 && ChiefFavours.raidersLeft(3, 4) == 1 && ChiefFavours.raidersLeft(5, 0) == 5);
        check("every favour says what it does", java.util.Arrays.stream(ChiefFavours.Kind.values()).allMatch(k -> !ChiefFavours.effect(k, false, "100").contains("%")
                && !ChiefFavours.effect(k, true, "100").contains("%")));
        List<String> news = ChiefFavours.news(RivalTrait.MARTIAL, "Oakmere", List.of(
                new ChiefFavours.Rumour(ChiefFavours.Topic.WEAKEST, "Fen"),
                new ChiefFavours.Rumour(ChiefFavours.Topic.AT_ODDS, "Ash", "Fen"),
                new ChiefFavours.Rumour(ChiefFavours.Topic.AGAINST_YOU, "Ash"),
                new ChiefFavours.Rumour(ChiefFavours.Topic.RAID_COMING, "Ash")), 3);
        check("news comes most urgent first, three at most: " + news, news.size() == 3 && news.get(0).startsWith("Ash has Oakmere") && news.get(1).startsWith("Raiders from Ash")
                && news.get(2).startsWith("Ash has its eye on Fen"));
        check("price news comes last, and is news enough by itself", ChiefFavours.news(RivalTrait.HERMIT, "Oakmere", List.of(), 3, java.util.Optional.of("Grain is dear.")).equals(List.of("Grain is dear."))
                && ChiefFavours.news(RivalTrait.HERMIT, "Oakmere", List.of(), 3, java.util.Optional.empty()).equals(List.of("Nothing. Good."))
                && ChiefFavours.news(RivalTrait.HERMIT, "Oakmere", List.of(new ChiefFavours.Rumour(ChiefFavours.Topic.WEAKEST, "Ash")), 1, java.util.Optional.of("Grain is dear.")).size() == 2);
        check("a chief with nothing to tell says so in its own voice", ChiefFavours.news(RivalTrait.HERMIT, "Oakmere", List.of(), 3).equals(List.of("Nothing. Good.")));
        check("every trait has its words", java.util.Arrays.stream(RivalTrait.values()).allMatch(t -> !ChiefFavours.granted(t, "Ash", "Oakmere").contains("{")
                && !ChiefFavours.resting(t, "Ash", "Oakmere").isEmpty() && !ChiefFavours.newsOpening(t).isEmpty()));
    }

    static void cityOffers() {
        var pact = java.util.Optional.of(CityOffers.Kind.PACT);
        var stop = java.util.Optional.of(CityOffers.Kind.STOP);
        check("one that doesn't dislike you wants you against an enemy that does", CityOffers.asks(-19, -20, true, 2, true, false).equals(pact));
        check("never about a city it has no quarrel with, nor one that likes you", CityOffers.asks(50, -60, false, 3, true, true).isEmpty() && CityOffers.asks(50, -19, true, 3, true, true).isEmpty());
        check("nor of a town with one city, nor where no pact could be made", CityOffers.asks(50, -60, true, 1, true, false).isEmpty() && CityOffers.asks(50, -60, true, 2, false, false).isEmpty());
        check("one that dislikes you wants its enemy's trade stopped, if there is any", CityOffers.asks(-20, 40, true, 1, false, true).equals(stop) && CityOffers.asks(-20, 40, true, 2, true, false).isEmpty());
        int asked = 0, sold = 0;
        boolean steady = true;
        for (int day = 0; day < 2000; day++) {
            var town = new java.util.UUID(day, 4);
            var city = new java.util.UUID(9, day);
            if (CityOffers.today(town, city, day)) asked++;
            boolean a = CityOffers.agrees(CityOffers.Kind.STOP, town, city, day, -40);
            steady &= a == CityOffers.agrees(CityOffers.Kind.STOP, town, city, day, -40);
            if (a) sold++;
        }
        check("it asks one dawn in four, and pays for a stopped trade one time in two: " + asked + ", " + sold, Math.abs(asked - 500) < 80 && Math.abs(sold - 1000) < 100 && steady);
        check("more for a pact goes by what it thinks of you", CityOffers.bargain(CityOffers.Kind.PACT, 0) == 0 && CityOffers.bargain(CityOffers.Kind.PACT, 80) == 0.95);
        check("4,000 for a pact, 2,000 for the trade", CityOffers.more(CityOffers.Kind.PACT) == dev.primordia.core.civ.CivTuning.money(4000) && CityOffers.more(CityOffers.Kind.STOP) == dev.primordia.core.civ.CivTuning.money(2000));
        check("pleased on the day you fight its enemy and four more", CityOffers.holds(CityOffers.foughtUntil(3), 3) && CityOffers.holds(CityOffers.foughtUntil(3), 7) && !CityOffers.holds(CityOffers.foughtUntil(3), 8)
                && !CityOffers.holds(0, 0));
        var problems = new java.util.ArrayList<String>();
        var t = OfferTuning.read(java.util.Map.of("rest", 9.0, "nonsense", 1.0), problems);
        check("a pack's numbers are read by name", t.rest() == 9 && t.days() == OfferTuning.USUAL.days() && problems.size() == 1);
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("offers");
            var section = new java.util.HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            problems.clear();
            check("the mod's own file says the usual numbers", OfferTuning.read(section, problems).equals(OfferTuning.USUAL) && problems.isEmpty() && section.size() == 12);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void cityDemands() {
        int level = CityDealings.tribute(1);
        check("tribute is 600 a level", CityDemands.tribute(2, 10000) == CityDealings.tribute(2) && CityDemands.goods(CityDealings.tribute(2), 10000) == 24);
        check("and never more than a fifth of the stock", CityDemands.tribute(3, 100) == dev.primordia.core.civ.CivTuning.money(1000) && CityDemands.goods(CityDemands.tribute(3, 100), 100) == 20
                && CityDemands.tribute(3, 4) == 0 && CityDemands.tribute(3, 0) == 0 && CityDemands.tribute(1, 1000) == level);
        check("only of one under three quarters of your strength", CityDemands.weaker(14, 20) && !CityDemands.weaker(15, 20) && CityDemands.pays(RivalTrait.BUILDER, 15, 20) == 0);
        check("the weaker, the likelier it pays", CityDemands.pays(RivalTrait.BUILDER, 14, 20) < CityDemands.pays(RivalTrait.BUILDER, 10, 20) && Math.abs(CityDemands.pays(RivalTrait.BUILDER, 5, 20) - 0.9) < 1e-9
                && Math.abs(CityDemands.pays(RivalTrait.BUILDER, 1, 20) - 0.9) < 1e-9 && CityDemands.pays(RivalTrait.BUILDER, 14, 20) >= 0.3);
        check("a Martial city refuses more, and a Hermit is never asked", CityDemands.pays(RivalTrait.MARTIAL, 5, 20) < 0.6 && CityDemands.pays(RivalTrait.HERMIT, 1, 20) == 0);
        int paid = 0;
        boolean steady = true;
        for (int day = 0; day < 2000; day++) {
            var town = new java.util.UUID(day, 4);
            var city = new java.util.UUID(9, day);
            boolean a = CityDemands.answers(town, city, day, 0.6);
            steady &= a == CityDemands.answers(town, city, day, 0.6);
            if (a) paid++;
        }
        check("the answer is the day's and as likely as it says: " + paid, steady && Math.abs(paid - 1200) < 90);
        check("asked on day 0, again on day 6", !CityDemands.rested(1, 0) && !CityDemands.rested(1, 5) && CityDemands.rested(1, 6) && CityDemands.rested(0, 0));
        check("one that thinks ill of you never stands with you, any other of its enemies may", CityDemands.stands(-1) == 0 && CityDemands.stands(0) == 0.4 && CityDemands.stands(80) == 0.95);
        check("naming an enemy: 20 less, and 10 more with its enemies", CityDemands.named().amount() == -20 && CityDemands.against("X").amount() == 10);
        var me = new java.util.UUID(5, 5);
        int plain = 0, grudge = 0;
        for (int round = 0; round < 3000; round++) {
            var foes = new java.util.ArrayList<RivalAims.Foe>();
            for (int i = 1; i <= 8; i++) foes.add(new RivalAims.Foe(new java.util.UUID(i, i), false));
            if (RivalAims.nemesis(me, foes, round).orElseThrow().equals(foes.get(3).who())) plain++;
            foes.set(3, new RivalAims.Foe(foes.get(3).who(), false, true));
            if (RivalAims.nemesis(me, foes, round).orElseThrow().equals(foes.get(3).who())) grudge++;
        }
        check("one it bears a grudge is about twice as likely to be its nemesis: " + plain + ", " + grudge, grudge > plain * 1.5 && grudge < plain * 2.5);
        var problems = new java.util.ArrayList<String>();
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("demands");
            var section = new java.util.HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            check("the mod's own file says the usual numbers", DemandTuning.read(section, problems).equals(DemandTuning.USUAL) && problems.isEmpty() && section.size() == 15);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Bannerlord's sum for a town, with its money at a fifth. */
    static void cityWorth() {
        int scale = dev.primordia.core.civ.CivTuning.money(1);
        var three = java.util.Collections.nCopies(3, new CityWorth.Tribe(8, false));
        check("a town of 3,000 with three villages of 400 hearths is 4,350,000", CityWorth.base(3, three) == 4_350_000);
        check("and counts for a fifth of 1,435,500", CityWorth.worth(CityWorth.base(3, three), false, false, false, 1) == 287_100 * scale);
        check("a tenth more each for its own and for its own kind", CityWorth.worth(1_000_000, false, true, true, 1) == 79_860 * scale);
        check("a raided tribe counts for a fifth less", CityWorth.base(1, List.of(new CityWorth.Tribe(4, true))) == 1_750_000 + 120_000);
        check("deep in its own land it counts more, up to four times", CityWorth.place(true, 0, 500, 500) == 1 && CityWorth.place(true, 400, 500, 500) == 4 && CityWorth.place(true, 250, 500, 500) == 2 && CityWorth.place(true, 0, 5000, 500) == 1);
        check("far from it, less", CityWorth.place(false, 500, 500, 500) == 1 && CityWorth.place(false, 1000, 500, 500) == 0.5 && CityWorth.place(true, 1500, 500, 500) == 1 / 3.0);
        check("it is never endless", CityWorth.place(false, 0, 5000, 500) == 4 && CityWorth.place(true, 0, Double.MAX_VALUE, 500) == 1);
        var swap = new CityBargain.Deal(0, 0, 0, 0, 300_000, 0, 250_000);
        check("a city for a city, with money for the rest", !swap.gift() && !CityBargain.accepts(swap) && CityBargain.fair(swap, 60_000, 0).pays() == 50_000 && CityBargain.fair(swap, 60_000, 0).cities() == 250_000);
        StringBuilder table = new StringBuilder("What cities cost, with two tribes of 7, at place 1 and 4:");
        for (int l = 1; l <= 5; l++) {
            double b = CityWorth.base(l, List.of(new CityWorth.Tribe(7, false), new CityWorth.Tribe(7, false)));
            table.append(" level ").append(l).append(' ').append(CityWorth.worth(b, false, true, true, 1)).append(" to ").append(CityWorth.worth(b, false, true, true, 4)).append(';');
        }
        System.out.println(table);
    }

    static void cityBargain() {
        int scale = dev.primordia.core.civ.CivTuning.money(1);
        var none = new CityBargain.Deal(0, 0, 0, 0, 0, 0);
        check("an empty table is fair", CityBargain.accepts(none) && CityBargain.balance(none) == 0 && none.gift());
        check("goods count 40% for the city that gets them and 210% for the one that gives", CityBargain.sum(new CityBargain.Deal(0, 1000, 0, 0, 0, 0)) == 400 && CityBargain.sum(new CityBargain.Deal(0, 0, 0, 1000, 0, 0)) == -2100);
        check("so a swap of like for like is refused", !CityBargain.accepts(new CityBargain.Deal(0, 1000, 0, 1000, 0, 0)));
        int far = CityBargain.war(0.01), sure = CityBargain.war(0.95);
        check("a war costs near 4,000 of a cool city, and a friend pays 2,000 for it: " + far + ", " + sure, far > 3900 * scale && far <= 4000 * scale && sure == -2000 * scale && CityBargain.war(0.5) < CityBargain.war(0.4));
        check("an end to trade costs 2,000, less the better it likes you", CityBargain.embargo(0) == 2000 * scale && CityBargain.embargo(40) == 1000 * scale && CityBargain.embargo(80) == 0 && CityBargain.embargo(100) == 0);
        check("all of its purse at most, and its own pay for a war it wants", CityBargain.most(1200, 0) == 1200 && CityBargain.most(1200, 500) == 1200 && CityBargain.most(1200, -2000) == 3200 && CityBargain.most(-5, 0) == 0);
        var short1 = new CityBargain.Deal(100, 500, 0, 0, 1000, 0);
        var fair = CityBargain.fair(short1, 5000, 300);
        check("making it fair changes the credits only", fair.pays() == 800 && fair.asks() == 0 && fair.goods() == 500 && CityBargain.sum(fair) == 0 && CityBargain.balance(fair) == 0 && CityBargain.balance(short1) < 0);
        check("and it asks for credits when the town would pay less than nothing", CityBargain.fair(new CityBargain.Deal(50, 1000, 0, 0, 0, 0), 5000, 300).asks() == 300 && CityBargain.fair(new CityBargain.Deal(50, 100, 0, 0, 0, 0), 5000, 300).asks() == 40);
        check("a poor town can't", !CityBargain.accepts(CityBargain.fair(short1, 200, 300)) && CityBargain.fair(short1, 200, 300).pays() == 200);
        var r = new java.util.Random(8);
        boolean ok = true;
        for (int i = 0; i < 2000; i++) {
            var d = new CityBargain.Deal(r.nextInt(5000), r.nextInt(4000), r.nextInt(3000), r.nextInt(3000), r.nextInt(6000) - 2000, r.nextInt(2) * r.nextInt(3000));
            var f = CityBargain.fair(d, Integer.MAX_VALUE, Integer.MAX_VALUE);
            ok &= CityBargain.accepts(f) && CityBargain.sum(f) < 1 && (f.pays() == 0 || f.asks() == 0) && Math.abs(CityBargain.balance(d)) <= 1 && CityBargain.accepts(d) == (CityBargain.balance(d) >= 0);
        }
        check("with enough money any deal can be made fair, to the credit, and the mark says what it answers", ok);
        check("paying too much is worth 3 at most", CityBargain.thanks(none.credits(99 * scale, 0)) == 0 && CityBargain.thanks(none.credits(250 * scale, 0)) == 2 && CityBargain.thanks(none.credits(90000 * scale, 0)) == 3 && CityBargain.thanks(none.credits(0, 500)) == 0);
        check("closed on day 4, again on day 7", !CityBargain.rested(5, 4) && !CityBargain.rested(5, 6) && CityBargain.rested(5, 7) && CityBargain.rested(0, 0));
        check("a purse closes a quarter of its gap each morning", CityGoods.refill(0, 1200, 1) == 300 && CityGoods.refill(0, 1200, 2) == 525 && CityGoods.refill(2400, 1200, 1) == 2100 && CityGoods.refill(100, 1200, 0) == 100 && CityGoods.refill(0, 1200, 400) == 1200);
        var problems = new java.util.ArrayList<String>();
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("bargain");
            var section = new java.util.HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            check("the mod's own file says the usual numbers", BargainTuning.read(section, problems).equals(BargainTuning.USUAL) && problems.isEmpty() && section.size() == 5);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void cityDealings() {
        var tuning = dev.primordia.core.civ.CivTuning.now();
        double scale = tuning.moneyScale();
        check("three gifts of 1,000, 2,000 and 4,000, by the money scale", CityDealings.gifts().equals(java.util.List.of(
                (int) Math.round(1000 * scale), (int) Math.round(2000 * scale), (int) Math.round(4000 * scale))));
        check("they are worth 10, 20 and 40", CityDealings.giftRelation(0, false) == 10 && CityDealings.giftRelation(1, false) == 20 && CityDealings.giftRelation(2, false) == 40);
        check("a third of that under a treaty", CityDealings.giftRelation(0, true) == 3 && CityDealings.giftRelation(1, true) == 6 && CityDealings.giftRelation(2, true) == 13);
        check("a word is one step either way", CityDealings.word(true) == 10 && CityDealings.word(false) == -10);
        check("a pact pays 2,000 and costs 4,000 to break", CityDealings.pactPays() == Math.round(2000 * scale) && CityDealings.breakCost() == Math.round(4000 * scale));
        check("the tribute price is 600 a level", CityDealings.tribute(1) == Math.round(600 * scale) && CityDealings.tribute(5) == Math.round(3000 * scale));

        check("a city that thinks nothing of you never agrees, and none is ever certain", CityDealings.pactChance(0) == 0 && CityDealings.pactChance(-80) == 0
                && CityDealings.pactChance(80) == 0.95 && CityDealings.pactChance(100) == 0.95 && CityDealings.pactChance(40) > CityDealings.pactChance(20));
        var town = new java.util.UUID(3, 4);
        int yes = 0;
        boolean steady = true;
        for (int day = 0; day < 1000; day++) {
            var city = new java.util.UUID(day, 9);
            boolean a = CityDealings.agrees(town, city, day, CityDealings.pactChance(40));
            steady &= a == CityDealings.agrees(town, city, day, CityDealings.pactChance(40));
            if (a) yes++;
        }
        check("the answer is the same all day and comes out near its chance: " + yes, steady && Math.abs(yes / 1000.0 - CityDealings.pactChance(40)) < 0.06);
        check("it raids only the weaker, and only in reach", CityDealings.canRaid(20, 14, 1000) && !CityDealings.canRaid(20, 15, 1000) && !CityDealings.canRaid(20, 5, 1025));

        check("only a hostile, stronger city demands tribute", CityDealings.demands(-50, 9, 8, false, false) && !CityDealings.demands(-49, 9, 8, false, false)
                && !CityDealings.demands(-50, 8, 8, false, false));
        check("not one refused already, nor one paid lately", !CityDealings.demands(-90, 9, 1, true, false) && !CityDealings.demands(-90, 9, 1, false, true));
        int until = CityDealings.sparedUntil(5);
        check("paid on day 5, it leaves you be on days 5, 6 and 7", CityDealings.spared(until, 5) && CityDealings.spared(until, 7) && !CityDealings.spared(until, 8) && !CityDealings.spared(0, 0));
        check("once a day, day 0 included", !CityDealings.done(0, 0) && CityDealings.done(1, 0) && !CityDealings.done(1, 1));

        // Trade stopped on day 0: three days stand still, then the bar falls as it would have.
        var s = CityStanding.fresh(new java.util.UUID(1, 1), town, 0).withBar(Bar.TRADE, 40).withProgress(CityDealings.ROUTE, CityDealings.PAUSED, 1);
        var free = s.withProgress(CityDealings.ROUTE, CityDealings.PAUSED, 0);
        int[] stopped = new int[8], idle = new int[8];
        for (int day = 1; day < 8; day++) {
            s = RivalCityRules.onlineDay(CityDealings.pausedDay(s, day), day, false, false);
            free = RivalCityRules.onlineDay(CityDealings.pausedDay(free, day), day, false, false);
            stopped[day] = s.bar(Bar.TRADE);
            idle[day] = free.bar(Bar.TRADE);
        }
        check("left idle, Trade falls from the third day", idle[2] == 40 && idle[3] == 38);
        check("stopped by choice, it falls three days later", stopped[5] == 40 && stopped[6] == 38);
        var again = CityDealings.pausedDay(s.withProgress(CityDealings.ROUTE, CityDealings.PAUSED, 9), 8);
        check("stopping it again earns no more days", again.lastGainDay() == s.lastGainDay());
        check("a city you hold always trades", !CityDealings.paused(s.won(new CityStanding.Held(HeldKind.PARTNER, 1, true, true), 100)));

        check("a surrendered city is marked with the route used most", CityDealings.mostUsed(java.util.List.of(HeldKind.KINDRED, HeldKind.OCCUPIED, HeldKind.OCCUPIED, HeldKind.JOINED)).orElseThrow() == Bar.FORCE
                && CityDealings.mostUsed(java.util.List.of(HeldKind.JOINED, HeldKind.CHARTERED)).isEmpty());
        check("and hangs that banner", dev.primordia.core.civ.SpireRules.mark(HeldKind.JOINED, CityDealings.banner(s.withProgress(CityDealings.ROUTE, CityDealings.BANNER, Bar.FORCE.ordinal() + 1)))
                == dev.primordia.core.civ.SpireRules.Mark.BLADE && dev.primordia.core.civ.SpireRules.mark(HeldKind.JOINED, CityDealings.banner(s)) == dev.primordia.core.civ.SpireRules.Mark.PLAIN);

        boolean said = true;
        for (RivalTrait trait : RivalTrait.values()) for (ChiefTalk.Reply r : ChiefTalk.Reply.values()) {
            String line = ChiefTalk.reply(r, trait, "Ashford", "Oakmere", "Fenwick");
            said &= !line.isBlank() && !line.contains("{");
        }
        check("every chief has an answer to everything", said);
        try {
            dev.primordia.core.civ.CivTuning.use(com.google.gson.JsonParser.parseString("{\"dealings\":{\"gifts\":[500],\"pact_pays\":100}}"));
            var d = dev.primordia.core.civ.CivTuning.now().dealings();
            check("a pack's file changes what it names of the dealings", d.gifts().equals(java.util.List.of(500.0)) && d.pactPays() == 100 && d.pactBreak() == tuning.dealings().pactBreak()
                    && dev.primordia.core.civ.CivTuning.now().bars().equals(tuning.bars()));
        } finally {
            dev.primordia.core.civ.CivTuning.use(null);
        }
    }

    static void cityPrice() {
        var tuning = dev.primordia.core.civ.CivTuning.now();
        double v = 1000 * tuning.moneyScale(), band = CityPrice.band(), bit = band / 1000;
        check("the band is 1200 before the money's scale", Math.abs(band - 1200 * tuning.moneyScale()) < 1e-9);
        check("a tenth of the band under the price still sells", CityPrice.answer(v - band / 10 + bit, v) == CityPrice.Answer.SOLD
                && CityPrice.answer(v - band / 10 - bit, v) == CityPrice.Answer.LOW);
        check("up to the band over it is a plain sale, from there a generous one", CityPrice.answer(v + band - bit, v) == CityPrice.Answer.SOLD
                && CityPrice.answer(v + band, v) == CityPrice.Answer.GENEROUS);
        check("up to the band under it is too low, more than that an insult", CityPrice.answer(v - band, v) == CityPrice.Answer.LOW
                && CityPrice.answer(v - band - bit, v) == CityPrice.Answer.INSULT);
        double most = 16000 * tuning.moneyScale(), k = 1000 * tuning.moneyScale();
        check("Standing moves 0, +20, -10 and -30", CityPrice.standing(v, v) == 0 && CityPrice.standing(v + band, v) == 20 && CityPrice.standing(v - band, v) == -10 && CityPrice.standing(v - band - bit, v) == -30);
        check("8,000 over the price is +40 and +10 with its partners, 16,000 over +60 and +20", CityPrice.standing(24 * k, most) == 40 && CityPrice.partners(24 * k, most) == 10
                && CityPrice.standing(32 * k, most) == 60 && CityPrice.partners(32 * k, most) == 20 && CityPrice.partners(8 * k, 2 * k) == 0);
        check("five offers, from 4,000 to 32,000", CityPrice.offers().equals(java.util.stream.Stream.of(4, 8, 16, 24, 32).map(n -> (int) Math.round(n * k)).toList()));
        java.util.function.BiFunction<Integer, Integer, Integer> buys = (buildings, cities) -> CityPrice.offers().get(CityPrice.enough(CityPrice.price(buildings, buildings / 8, cities, 0)));
        check("4,000 buys a free village, 8,000 a free city or a nation's village, 16,000 anything: " + buys.apply(4, 1) + ", " + buys.apply(8, 1) + ", " + buys.apply(4, 2) + ", " + buys.apply(14, 6),
                buys.apply(4, 1) == Math.round(4 * k) && buys.apply(8, 1) == Math.round(8 * k) && buys.apply(4, 2) == Math.round(8 * k) && buys.apply(30, 9) == Math.round(16 * k));
        check("what the town traded there brings it down, by 4,000 at most and never under 2,000", CityPrice.price(8, 1, 2, 0) - CityPrice.price(8, 1, 2, Math.round(1000 * tuning.moneyScale())) > 999 * tuning.moneyScale()
                && Math.abs(CityPrice.price(8, 1, 2, 0) - CityPrice.price(8, 1, 2, 1_000_000_000) - 4 * k) < 1e-6 && CityPrice.price(1, 0, 1, 1_000_000_000) == 2 * k);
        try {
            dev.primordia.core.civ.CivTuning.use(com.google.gson.JsonParser.parseString("{\"bars\":{\"price\":{\"least\":500}}}"));
            var t = dev.primordia.core.civ.CivTuning.now();
            check("a pack's file changes what it names and leaves the rest", t.bars().price().least() == 500 && t.bars().offers().equals(tuning.bars().offers()) && t.moneyScale() == tuning.moneyScale());
            boolean refused = false;
            try { dev.primordia.core.civ.CivTuning.use(com.google.gson.JsonParser.parseString("{\"money_scale\":0}")); } catch (RuntimeException e) { refused = true; }
            check("a file with no sense in it is refused", refused);
        } finally {
            dev.primordia.core.civ.CivTuning.use(null);
        }
        check("and without one the mod's own numbers hold", dev.primordia.core.civ.CivTuning.now().equals(tuning));
    }

    static void tradeRoute() {
        var T = TradeRoute.Grade.TRAIL;
        check("a trail carries 1 a day, a road 2, a rail 3", T.perDay == 1 && TradeRoute.Grade.ROAD.perDay == 2 && TradeRoute.Grade.RAIL.perDay == 3);
        check("opening needs relation of at least 0 and 250 credits", TradeRoute.openRefusal(false, -10, 10, false).orElseThrow() == TradeRoute.Refusal.RELATION
                && TradeRoute.openRefusal(false, 0, 249, false).orElseThrow() == TradeRoute.Refusal.MONEY
                && TradeRoute.openRefusal(false, 0, 250, false).isEmpty());
        check("a Mercantile town opens free", TradeRoute.openRefusal(false, 0, 0, true).isEmpty());
        check("whatever the city's ways, it is the Standing that counts", TradeRoute.openRefusal(false, -1, 9999, true).orElseThrow() == TradeRoute.Refusal.RELATION);
        check("one route per city", TradeRoute.openRefusal(true, 90, 99, false).orElseThrow() == TradeRoute.Refusal.ALREADY_OPEN);
        var wants = java.util.List.of("minecraft:sand", "minecraft:wheat", "minecraft:leather");
        check("the dearer a crate the more it wins, and a wanted one counts double", java.util.Arrays.stream(PriceBand.values())
                .map(b -> TradeRoute.worth("minecraft:wheat", b, "").loyalty()).toList().equals(List.of(1, 2, 3, 6, 8)));
        check("a city's own speciality wins nothing", TradeRoute.worth("minecraft:wheat", PriceBand.SCARCE, "minecraft:wheat").loyalty() == 0);
        check("bulk materials are tagged for Builders", TradeRoute.worth("minecraft:sand", PriceBand.FAIR, "").source() == LoyaltySource.TRADE_BULK
                && TradeRoute.worth("minecraft:wheat", PriceBand.FAIR, "").source() == LoyaltySource.TRADE);
        check("a cart of six to a city that has its usual share is worth Spore's 8 x 6 over the cities and 6", dev.primordia.core.civ.rival.TradeRace.hundredths(dev.primordia.core.civ.rival.TradeRace.value(PriceBand.FAIR), 1, 0) == 686
                && dev.primordia.core.civ.rival.TradeRace.hundredths(6, 4, 0) == 480);
        check("half again more of what it is short of, half of what it is drowning in", dev.primordia.core.civ.rival.TradeRace.value(PriceBand.SCARCE) == 9 && dev.primordia.core.civ.rival.TradeRace.value(PriceBand.GLUT) == 3);
        check("a ruler who likes you counts it for more, and one who doesn't for nothing", dev.primordia.core.civ.rival.TradeRace.hundredths(6, 1, 100) == 1371 && dev.primordia.core.civ.rival.TradeRace.hundredths(6, 1, -1) == 0);
        check("a Fair is a crate for each sale, ten at most", dev.primordia.core.civ.rival.TradeRace.fair(6) == 6 && dev.primordia.core.civ.rival.TradeRace.fair(40) == 10);
        check("a city's tribes are a third together, however many", dev.primordia.core.civ.rival.TradeRace.tribe(3) == 1100 && dev.primordia.core.civ.rival.TradeRace.tribe(1) == 3300);
        java.util.UUID one = java.util.UUID.nameUUIDFromBytes(new byte[]{1}), two = java.util.UUID.nameUUIDFromBytes(new byte[]{2});
        var level = dev.primordia.core.civ.rival.CityRace.NONE.set(Bar.TRADE, one, 500).push(Bar.TRADE, two, 500, 10000);
        check("a lead pulled down to nothing is nobody's, and nobody has passed anybody", level.race().leads().isEmpty() && level.passed().isEmpty() && level.off() == 500);
        check("never more than seven a day, however good the road", TradeRoute.left(TradeRoute.Grade.RAIL, 0, 40) == 7);
        check("deliveries left today", TradeRoute.left(TradeRoute.Grade.ROAD, 1) == 1 && TradeRoute.left(T, 3) == 0);
        check("a short hop grades nothing", TradeRoute.graded(10, 10, 0).isEmpty());
        check("a ride nearly all on road makes a road", TradeRoute.graded(100, 86, 0).orElseThrow() == TradeRoute.Grade.ROAD
                && TradeRoute.graded(100, 80, 0).orElseThrow() == T);
        check("on rails makes a rail; rails count as road too", TradeRoute.graded(100, 0, 90).orElseThrow() == TradeRoute.Grade.RAIL
                && TradeRoute.graded(100, 50, 40).orElseThrow() == TradeRoute.Grade.ROAD);
        // Pacing: a road delivering wanted goods, against a neutral trait, reaches 100 in about two weeks of play
        // (6 a crate x 2 a day, less if one good is used over and over): fast enough to feel, slow enough to plan.
        tradeRank();
        workshops();
        check("a well-run road wins a neutral city in 5 to 8 days: " + TradePriceSim.daysToFill(2, 2, 3), TradePriceSim.daysToFill(2, 2, 3) >= 5 && TradePriceSim.daysToFill(2, 2, 3) <= 8);
        check("one good alone takes longer, and longest at a rail", TradePriceSim.daysToFill(2, 2, 1) > TradePriceSim.daysToFill(2, 2, 3)
                && TradePriceSim.lastPay(2, 3, 1) < TradePriceSim.lastPay(2, 2, 1));
    }

    static void cityPrices() {
        var K = CityPrices.Kind.OTHER;
        Set<CityPrices.Event> calm = Set.of();
        RivalCity c = city(1, RivalTrait.BUILDER).withWants(List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", 0);
        check("a city is short of what it wants, has plenty of what it sells, and its share of the rest",
                CityPrices.rest(c, "minecraft:leather", K, calm) == PriceBand.SHORT && CityPrices.rest(c, "minecraft:clay_ball", K, calm) == PriceBand.PLENTY
                        && CityPrices.rest(c, "minecraft:string", K, calm) == PriceBand.FAIR);
        check("each two crates sold are a band cheaper, and each two bought a band dearer", CityPrices.band(c, "minecraft:leather", K, calm, 1) == PriceBand.SHORT
                && CityPrices.band(c, "minecraft:leather", K, calm, 2) == PriceBand.FAIR && CityPrices.band(c, "minecraft:leather", K, calm, 5) == PriceBand.PLENTY
                && CityPrices.band(c, "minecraft:leather", K, calm, 6) == PriceBand.GLUT && CityPrices.band(c, "minecraft:clay_ball", K, calm, -2) == PriceBand.FAIR);
        check("a stone city takes three", CityPrices.width(3) == 2 && CityPrices.width(4) == 3);
        check("a market can only be pushed so far", CityPrices.hold(40, 1) == 6 && CityPrices.hold(-40, 4) == -9);
        check("it evens out by itself, and makes its speciality twice as fast", CityPrices.after(5, 2, false) == 3 && CityPrices.after(1, 9, false) == 0
                && CityPrices.after(-4, 1, false) == -3 && CityPrices.after(-4, 1, true) == -2 && CityPrices.after(3, 1, true) == 2 && CityPrices.after(3, -1, false) == 3);
        var F = CityPrices.Kind.FOOD;
        check("a raid, a festival or hunger makes food dearer, once", CityPrices.rest(c, "minecraft:cod", F, Set.of(CityPrices.Event.RAIDED)) == PriceBand.SHORT
                && CityPrices.rest(c, "minecraft:cod", F, Set.of(CityPrices.Event.RAIDED, CityPrices.Event.HUNGRY, CityPrices.Event.FESTIVAL)) == PriceBand.SHORT
                && CityPrices.rest(c, "minecraft:wheat", F, Set.of(CityPrices.Event.RAIDED)) == PriceBand.SCARCE && CityPrices.rest(c, "minecraft:string", K, Set.of(CityPrices.Event.RAIDED)) == PriceBand.FAIR);
        check("a starving city names no price for food", CityPrices.rest(c, "minecraft:cod", F, Set.of(CityPrices.Event.STARVING)) == PriceBand.SCARCE);
        check("a war makes materials dearer", CityPrices.rest(c, "minecraft:oak_log", CityPrices.Kind.MATERIALS, Set.of(CityPrices.Event.WAR)) == PriceBand.SHORT);
        check("a siege makes everything dear, until enough of it gets in", CityPrices.band(c, "minecraft:clay_ball", K, Set.of(CityPrices.Event.SIEGE), 1) == PriceBand.SCARCE
                && CityPrices.band(c, "minecraft:clay_ball", K, Set.of(CityPrices.Event.SIEGE), 6) == PriceBand.PLENTY);
        check("kinds", CityPrices.kind("minecraft:wheat", false) == F && CityPrices.kind("minecraft:bread", true) == F
                && CityPrices.kind("minecraft:iron_ingot", false) == CityPrices.Kind.MATERIALS && CityPrices.kind("minecraft:string", false) == K);
        check("hunger", CityPrices.hunger(0).orElseThrow() == CityPrices.Event.STARVING && CityPrices.hunger(1.9).orElseThrow() == CityPrices.Event.HUNGRY && CityPrices.hunger(2).isEmpty());
    }

    private static CityGoods.Good crates(double stock) {
        return new CityGoods.Good("minecraft:clay_ball", stock, stock, 6, 100, 0);
    }

    /** Real stock ({@code docs/city-prices.md}): what a city makes and uses, and the price that makes. */
    static void cityGoods() {
        var t = MarketTuning.now();
        List<String> land = List.of("minecraft:cod");
        RivalCity c = city(1, RivalTrait.BUILDER).withWants(List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", 0);
        double need = CityGoods.need(c.citizens());
        java.util.function.ToDoubleFunction<String> rest = item -> CityGoods.rest(c, item, land);
        java.util.function.Function<String, PriceBand> band = item -> CityGoods.band(CityGoods.ratio(need, rest.applyAsDouble(item)));
        check("left alone a city is short of its wants, has plenty of its speciality and of what its land gives, and its share of the rest",
                band.apply("minecraft:leather") == PriceBand.SHORT && band.apply("minecraft:clay_ball") == PriceBand.PLENTY && band.apply("minecraft:cod") == PriceBand.PLENTY
                        && band.apply("minecraft:string") == PriceBand.FAIR);
        check("the price is need over stock to the power of 0.6, from 0.1 to 10", CityGoods.ratio(6, 6) == 1 && Math.abs(CityGoods.ratio(6, 3) - Math.pow(2, 0.6)) < 1e-9
                && CityGoods.ratio(6, 1000) == 0.1 && CityGoods.ratio(6, 0.1) == 10 && CityGoods.ratio(6, 0) == 10);
        check("a sale moves the price a little at once and the rest over the next days", CityGoods.ratio(6, 12, 6) > 0.8 && CityGoods.ratio(6, 12, 6) < 1
                && CityGoods.ratio(6, 12, 9) < CityGoods.ratio(6, 12, 6) && CityGoods.after(12, 6, 6, 6 * t.uses(), 3).supply() > 7);
        double day = need * t.uses();
        check("a bigger city needs more, and uses more a day", CityGoods.need(24) > CityGoods.need(12) && Math.abs(CityGoods.uses(12) - day) < 1e-9);
        for (double share : new double[]{t.speciality(), t.land(), t.other(), t.want()}) {
            double rests = need * Math.pow(share, 1 / (t.power() * (1 - t.spends())));
            CityGoods.Held same = CityGoods.after(rests, rests, need, share * day, 10), low = CityGoods.after(1, 1, need, share * day, 400);
            check("a city that makes " + share + " of what it uses settles where the two meet", Math.abs(same.stock() - rests) < 0.01 && Math.abs(low.stock() - rests) < 0.05);
        }
        CityGoods.Held week = CityGoods.after(2 * need, need, need, day, 7);
        check("a glut lasts for weeks: twice the need is still over 1.7 times after one: " + week.stock() / need, week.stock() > 1.7 * need && week.stock() < 1.9 * need);
        CityGoods.Held one = CityGoods.after(1, 2, need, day, 1), three = CityGoods.after(1, 2, need, day, 3), later = CityGoods.after(one.stock(), one.supply(), need, day, 2);
        check("days one by one are the same as days at once", Math.abs(later.stock() - three.stock()) < 1e-9 && Math.abs(later.supply() - three.supply()) < 1e-9);
        check("a city shut in by a siege only uses, and never less than nothing is left", CityGoods.after(need, need, need, 0, 5).stock() < need && CityGoods.after(need, need, need, 0, 400).stock() >= 0);
        check("trouble makes a good dearer, and a siege everything", CityGoods.urge(CityPrices.Kind.FOOD, Set.of(CityPrices.Event.RAIDED)) == t.trouble()
                && CityGoods.urge(CityPrices.Kind.OTHER, Set.of(CityPrices.Event.RAIDED)) == 1 && CityGoods.urge(CityPrices.Kind.MATERIALS, Set.of(CityPrices.Event.WAR)) == t.trouble()
                && CityGoods.urge(CityPrices.Kind.OTHER, Set.of(CityPrices.Event.SIEGE)) == t.dire());
        check("a world from before starts at the price it had", java.util.Arrays.stream(PriceBand.values()).allMatch(b -> CityGoods.band(CityGoods.ratio(need, CityGoods.stockAt(b, need))) == b));
        check("every good a market deals in has its own worth", dev.primordia.core.civ.rival.RivalCityRules.GOODS.stream().allMatch(g -> CityGoods.worth(g) >= 60) && CityGoods.worth("minecraft:dirt") == 50);

        // However much is bought, selling it straight back never makes money: whoever buys, however hard the stage is, wherever the stock stands.
        boolean fair = true, dearer = true;
        for (CivDifficulty d : CivDifficulty.values()) for (double stock = 0.3; stock < 40; stock += 0.7) for (double supply : new double[]{0.3, stock, 25})
            for (var held : List.of(java.util.Optional.<HeldKind>empty(), java.util.Optional.of(HeldKind.OCCUPIED), java.util.Optional.of(HeldKind.PARTNER)))
                for (int n = 1; n <= Math.min(8, (int) stock); n++) {
                    var g = new CityGoods.Good("minecraft:clay_ball", stock, supply, need, d.pays(80), MarketRules.markUp(0.06, held));
                    var then = new CityGoods.Good("minecraft:clay_ball", stock - n, supply, need, d.pays(80), MarketRules.markUp(0.06, held));
                    fair &= then.paysFor(n) <= g.asksFor(n);
                    dearer &= g.asks(n) >= g.asks(n - 1) && g.pays(n) <= g.pays(n - 1);
                }
        check("nothing sells back to its own city for more than it cost", fair);
        check("each crate bought is dearer than the last, and each sold cheaper", dearer);

        double[] gain = {0};
        check("a caravan carries a few crates to where they are dearer, never the last ones", CityGoods.load(100, crates(10), crates(3), gain) == t.caravan() && gain[0] > 0
                && CityGoods.load(100, crates(1.5), crates(0), gain) == 0 && CityGoods.load(100, crates(3), crates(9), gain) == 0);
        for (int level : new int[]{1, 2, 4}) {
            double first = TradePriceSim.trader(level, 16, 1, 1), daily = TradePriceSim.steady(level, 1) / first, round = TradePriceSim.steady(level, 3) / first;
            check("the first trip with a good pays well, and the same one every day next to nothing, at level " + level + ": " + first + ", " + daily + ", " + round,
                    first > 300 && daily < 0.05 && round < 0.2 && round > daily);
        }
    }

    static void tradeContracts() {
        check("no contract below 25", TradeContracts.due(24, 0, false, 5, 0).isEmpty());
        check("tier 1 at 25, then 2 at 50, then 3 at 75", TradeContracts.due(30, 0, false, 5, 0).orElseThrow() == 1
                && TradeContracts.due(60, TradeContracts.bit(1), false, 5, 0).orElseThrow() == 2
                && TradeContracts.due(80, TradeContracts.bit(1) | TradeContracts.bit(2), false, 5, 0).orElseThrow() == 3);
        check("the lowest tier not kept comes first", TradeContracts.due(80, TradeContracts.bit(2), false, 5, 0).orElseThrow() == 1);
        check("one at a time, and a missed one waits", TradeContracts.due(80, 0, true, 5, 0).isEmpty() && TradeContracts.due(80, 0, false, 5, 7).isEmpty());
        var wants = java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather");
        var c1 = TradeContracts.offer(1, wants, TradeRoute.Grade.TRAIL, RivalTrait.DEVOUT, 10);
        check("tier 1: 48 of its first want in 3 days", c1.kind() == TradeContracts.Kind.BULK && c1.item().equals("minecraft:wheat")
                && c1.need() == 48 && c1.due() == 13);
        check("48 is three trail days: doable, but not idle", c1.need() == 3 * TradeRoute.CRATE);
        var c2 = TradeContracts.offer(2, wants, TradeRoute.Grade.TRAIL, RivalTrait.DEVOUT, 10);
        check("tier 2: raise the road a grade", c2.kind() == TradeContracts.Kind.GRADE && c2.need() == 1 && !c2.met());
        check("on a rail already, a great order instead", TradeContracts.offer(2, wants, TradeRoute.Grade.RAIL, RivalTrait.DEVOUT, 10).kind() == TradeContracts.Kind.BIG_BULK);
        check("tier 3: food, materials for Builders and Martial cities",
                TradeContracts.offer(3, wants, TradeRoute.Grade.ROAD, RivalTrait.DEVOUT, 10).item().equals("FOOD")
                        && TradeContracts.offer(3, wants, TradeRoute.Grade.ROAD, RivalTrait.BUILDER, 10).item().equals("MATERIALS"));
        check("late after its day", !c1.late(13) && c1.late(14));
        check("the card line names the job, the time left and the reward",
                TradeContracts.describe(c1, 11, s -> s.equals("minecraft:wheat") ? "Wheat" : s).equals("A bulk order: 0/48 Wheat, 2 days left. Reward: Trading post: your crews bring back its speciality"));
    }

    private static RivalCity city(int level, RivalTrait trait) {
        var s = RivalCityRules.start(level);
        return new RivalCity(java.util.UUID.randomUUID(), "Test", java.util.UUID.randomUUID(), 0, trait, "minecraft:overworld", 500, 64, 0,
                level, level, s.citizens(), s.buildings(), s.stock(), 0, -1, java.util.List.of(), "", 0, 0, false);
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
        check("a day: each good from its node, 50 credits upkeep a post", day.yields().get(dev.primordia.core.sim.Resource.MATERIALS) == 3
                && day.yields().get(dev.primordia.core.sim.Resource.FOOD) == 3 && day.upkeep() == 100);
        check("faded posts give and cost nothing", dev.primordia.core.civ.ClaimNodes.day(own, 9, 0, 0).upkeep() == 0
                && dev.primordia.core.civ.ClaimNodes.day(own, 9, 0, 0).yields().isEmpty());
        var l = TownGoods.Ledger.EMPTY.receive(dev.primordia.core.sim.Resource.MATERIALS, 7);
        check("node goods skip the chest's daily intake", l.amount(dev.primordia.core.sim.Resource.MATERIALS) == 7 && l.takenToday(dev.primordia.core.sim.Resource.MATERIALS, 0) == 0);
    }

    /** Roads design steps 1 to 3: the route as a stored line, the crew's plan and day, and the projects. */
    static void shaping() {
        class Hill { // flat ground at 64 with a mound of 3 by 3, two high, at (5, 5), and a cliff at x = 20
            int at(int x, int z) { return x >= 20 ? 90 : Math.abs(x - 5) <= 1 && Math.abs(z - 5) <= 1 ? 66 : 64; }
        }
        Hill hill = new Hill();
        boolean round = true;
        java.util.Set<ShapeRules.Choice> all = new java.util.HashSet<>();
        ShapeRules.Choice c = ShapeRules.Choice.FIRST;
        for (int i = 0; i < ShapeRules.Choice.COUNT; i++, c = c.next()) {
            round &= ShapeRules.Choice.of(c.index()).equals(c);
            all.add(c);
        }
        check("the work goes through every kind and wraps", round && all.size() == 10 && c.equals(ShapeRules.Choice.FIRST));
        var site = new ShapeRules.Site(8, 2, 2, 8, 64);
        check("a site spans its corners either way round", site.columns() == 49 && site.x(0) == 2 && site.z(0) == 2 && site.x(48) == 8 && site.z(48) == 8);
        check("a side of 16 is the most", !new ShapeRules.Site(0, 0, 15, -15, 64).tooBig() && new ShapeRules.Site(0, 0, 16, 0, 64).tooBig());
        int[] flat = ShapeRules.targets(ShapeRules.Choice.FIRST, site, hill::at);
        check("Level brings it all to the first corner's height", java.util.Arrays.stream(flat).allMatch(y -> y == 64));
        int[] up = ShapeRules.targets(new ShapeRules.Choice(dev.primordia.core.voyage.Sculpt.Mode.RAISE, 3), site, hill::at);
        int[] down = ShapeRules.targets(new ShapeRules.Choice(dev.primordia.core.voyage.Sculpt.Mode.LOWER, 4), site, hill::at);
        boolean even = true;
        for (int i = 0; i < up.length; i++) even &= up[i] == hill.at(site.x(i), site.z(i)) + 3 && down[i] == hill.at(site.x(i), site.z(i)) - 4;
        check("Raise and Lower move every column alike", even);
        int[] smooth = ShapeRules.targets(new ShapeRules.Choice(dev.primordia.core.voyage.Sculpt.Mode.SMOOTH, 0), site, hill::at);
        int step = 0;
        for (int i = 0; i < smooth.length; i++) if (i % 7 > 0) step = Math.max(step, Math.abs(smooth[i] - smooth[i - 1]));
        check("Smooth leaves no step over one block", step <= 1);
        int[] cliff = ShapeRules.targets(ShapeRules.Choice.FIRST, new ShapeRules.Site(18, 0, 21, 0, 64), hill::at);
        check("Level leaves ground too far off alone", cliff[0] == 64 && cliff[2] == 90 && cliff[3] == 90);
        int[] none = ShapeRules.targets(ShapeRules.Choice.of(2), site, (x, z) -> dev.primordia.core.voyage.Sculpt.NONE);
        check("no ground stays none", none[0] == dev.primordia.core.voyage.Sculpt.NONE);
        check("a material moves 8 blocks", ShapeRules.price(0) == 0 && ShapeRules.price(1) == 1 && ShapeRules.price(8) == 1 && ShapeRules.price(9) == 2);
        check("a crew of four shapes the largest site in a day", ShapeRules.perDay(4) == 256 && ShapeRules.perDay(9) == 256 && ShapeRules.perDay(0) == 0);
        check("tunnels have a price up to 48 long", ShapeRules.tunnelPrice(48).orElseThrow() == 212 && ShapeRules.tunnelPrice(49).isEmpty());
        var plot = java.util.Optional.of(new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0));
        check("the Shaper's Hall waits for Town size", TownBuilding.refusal(TownBuilding.SHAPER, plot, 2, java.util.List.of(), 999, 999).orElseThrow() == TownBuilding.Refusal.SMALL
                && TownBuilding.refusal(TownBuilding.SHAPER, plot, 4, java.util.List.of(), 120, 2000).isEmpty());
    }

    static void roads() {
        var P = dev.primordia.core.civ.road.RouteLine.Point.class;
        java.util.List<dev.primordia.core.civ.road.RouteLine.Point> pts = new java.util.ArrayList<>();
        for (int x = 0; x <= 100; x += 3) pts = dev.primordia.core.civ.road.RouteLine.extend(pts, x, x < 50 ? 0 : x - 50);
        check("road line: a point every 16 blocks of the ride", pts.size() >= 5 && pts.size() <= 8);
        pts = dev.primordia.core.civ.road.RouteLine.finish(pts, 100, 50);
        var line = new dev.primordia.core.civ.road.RouteLine(pts);
        var cols = line.columns();
        boolean connected = true;
        for (int i = 1; i < cols.size(); i++)
            connected &= Math.max(Math.abs(cols.get(i).x() - cols.get(i - 1).x()), Math.abs(cols.get(i).z() - cols.get(i - 1).z())) == 1;
        check("road line: its columns run unbroken from the town to the city (" + cols.size() + ")", connected
                && cols.get(0).equals(pts.get(0)) && cols.get(cols.size() - 1).equals(new dev.primordia.core.civ.road.RouteLine.Point(100, 50)));
        var a = line.project(30, 10);
        check("road line: Waystations measure along the real road", Math.abs(a.t() - 30) < 1 && Math.abs(a.off() - 10) < 1);
        var bend = line.project(85, 36);
        check("road line: past the bend it measures along the second leg", bend.t() > 70 && bend.off() < 3);
        check("road line: a point along it", line.at(10).equals(new dev.primordia.core.civ.road.RouteLine.Point(10, 0)));
        var moved = line.splice(1, 3, java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(25, 20),
                new dev.primordia.core.civ.road.RouteLine.Point(40, 20)));
        check("road line: the Survey Flag replaces the stretch between two points", moved.points().contains(new dev.primordia.core.civ.road.RouteLine.Point(25, 20))
                && moved.points().get(0).equals(pts.get(0)) && moved.points().get(moved.points().size() - 1).equals(pts.get(pts.size() - 1)));

        // The plan over flat ground with a stream, a river and a rise.
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> flat = i -> new dev.primordia.core.civ.road.RoadRules.Ground(64, false);
        var R = dev.primordia.core.civ.road.RoadRules.class;
        var plan = dev.primordia.core.civ.road.RoadRules.plan(200, flat, java.util.Set.of());
        check("road plan: flat ground is road all the way", plan.reach() == 200 && plan.stop().isEmpty());
        var day = dev.primordia.core.civ.road.RoadRules.day(0, 4, 1000, plan);
        check("road day: four citizens pave 96 blocks for 24 materials", day.progress() == 96 && day.spent() == 24);
        var poor = dev.primordia.core.civ.road.RoadRules.day(0, 4, 5, plan);
        check("road day: no further than the stockpile pays", poor.progress() == 20 && poor.spent() == 5);
        check("road day: no crew, no road", dev.primordia.core.civ.road.RoadRules.day(0, 0, 1000, plan).progress() == 0);
        check("road day: at most four citizens", dev.primordia.core.civ.road.RoadRules.day(0, 9, 1000, plan).progress() == 96);
        check("road cost: 500 blocks is about 125 materials", dev.primordia.core.civ.road.RoadRules.cost(
                dev.primordia.core.civ.road.RoadRules.plan(500, flat, java.util.Set.of()), 0, 500) == 125);

        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> stream = i ->
                new dev.primordia.core.civ.road.RoadRules.Ground(i >= 50 && i < 60 ? 62 : 64, i >= 50 && i < 60);
        var s = dev.primordia.core.civ.road.RoadRules.plan(100, stream, java.util.Set.of());
        check("road plan: a stream 10 wide is decked over by the crew", s.reach() == 100 && s.cells().get(55).kind() == dev.primordia.core.civ.road.RoadRules.Kind.DECK);
        check("road cost: a deck column costs 2 materials", dev.primordia.core.civ.road.RoadRules.cost(s, 50, 60) == 20);

        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> river = i ->
                new dev.primordia.core.civ.road.RoadRules.Ground(i >= 50 && i < 90 ? 62 : 64, i >= 50 && i < 90);
        var r = dev.primordia.core.civ.road.RoadRules.plan(150, river, java.util.Set.of());
        check("road plan: a river 40 wide stops the crew at a bridge site", r.reach() == 50 && r.stop().get().kind() == dev.primordia.core.civ.road.RoadRules.StopKind.BRIDGE_SITE
                && r.stop().get().length() == 40);
        check("road price: a long bridge costs 3 a column for a town, 5 for a city",
                dev.primordia.core.civ.road.RoadRules.price(r.stop().get(), 1).get() == 120 && dev.primordia.core.civ.road.RoadRules.price(r.stop().get(), 2).get() == 200);
        var paid = dev.primordia.core.civ.road.RoadRules.plan(150, river, java.util.Set.of(50));
        check("road plan: a paid bridge site is built through", paid.reach() == 150 && paid.cells().get(70).kind() == dev.primordia.core.civ.road.RoadRules.Kind.LONG_DECK
                && paid.cells().get(70).y() >= 63);
        check("road day: the crew never passes a stop", dev.primordia.core.civ.road.RoadRules.day(40, 4, 1000, r).progress() == 50);

        // 0.39.0 playtest: a road off a hill over low ground ran on level and ended in the air.
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> offHill = i -> new dev.primordia.core.civ.road.RoadRules.Ground(i < 20 ? 84 : 64, false);
        var down = dev.primordia.core.civ.road.RoadRules.plan(300, offHill, java.util.Set.of(20));
        boolean gentle = true;
        for (int i = 1; i < down.reach(); i++) gentle &= Math.abs(down.cells().get(i).y() - down.cells().get(i - 1).y()) <= 1;
        check("road plan: a bridge off a hill comes down to the ground a step at a time", down.reach() == 300 && gentle && down.cells().get(30).deck()
                && !down.cells().get(80).deck() && down.cells().get(299).y() == 64);
        check("road plan: that bridge is priced by where it lands", dev.primordia.core.civ.road.RoadRules.plan(300, offHill, java.util.Set.of()).stop().get().length() < 45);
        // 0.39.0 playtest: "too thin for the vehicle so it keeps getting stuck". Straight, on a slant and round a bend.
        for (var to : java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(120, 0), new dev.primordia.core.civ.road.RouteLine.Point(90, 90), new dev.primordia.core.civ.road.RouteLine.Point(40, 100))) {
            var way = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(0, 0), new dev.primordia.core.civ.road.RouteLine.Point(40, 5), to)).columns();
            var cells = dev.primordia.core.civ.road.RoadRules.plan(way.size(), i -> new dev.primordia.core.civ.road.RoadRules.Ground(i < 10 || i > 60 ? 64 : 40, false), java.util.Set.of(10)).cells();
            java.util.Set<Long> posts = new java.util.HashSet<>();
            for (int i = 0; i < cells.size(); i++) if (cells.get(i).deck()) for (var piece : dev.primordia.core.civ.road.BridgeShape.column(way, cells, i, 1, j -> new dev.primordia.core.civ.road.RoadRules.Ground(j < 10 || j > 60 ? 64 : 40, false)))
                if (piece.y() > cells.get(i).y()) posts.add(new dev.primordia.core.civ.road.RouteLine.Point(piece.x(), piece.z()).key());
            double room = dev.primordia.core.civ.vehicle.VehicleTuning.MOST_WIDE / 2 + 0.5;
            boolean clear = !posts.isEmpty();
            for (var at : way) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                if (Math.abs(dx) < room + 0.5 && Math.abs(dz) < room + 0.5) clear &= !posts.contains(new dev.primordia.core.civ.road.RouteLine.Point(at.x() + dx, at.z() + dz).key());
            check("bridge: the widest vehicle passes between the railings with room to spare, to " + to, clear);
        }
        // A driver at a wall 5 wide backs off and gets round it, keeping to one side, whichever way the second try goes.
        var round = new dev.primordia.core.civ.vehicle.Detour();
        double px = 0, pz = 0;
        for (int sec = 0; sec < 60 && px < 20; sec++) {
            boolean stopped = px >= 7 && px < 9 && Math.abs(pz) < 4;
            double way = Math.toRadians(round.turn(stopped, 1)) + Math.atan2(-pz, 30 - px), nx = px + 3 * Math.cos(way), nz = pz + 3 * Math.sin(way);
            if (nx > 7 && px <= 9 && Math.abs(nz) < 4) nx = Math.min(nx, 7);
            px = nx;
            pz = nz;
        }
        check("a driver gets round a wall: " + px + ", " + pz, px >= 20);
        // 0.39.0 playtest: over a ravine the supports come from its walls, and none goes down to the bottom.
        var over = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(0, 0), new dev.primordia.core.civ.road.RouteLine.Point(99, 0))).columns();
        for (int width : new int[]{12, 30, 50}) for (int tier = 0; tier <= 2; tier++) {
            java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> cut = i -> new dev.primordia.core.civ.road.RoadRules.Ground(i >= 20 && i < 20 + width ? 30 : 64, false);
            var cells = dev.primordia.core.civ.road.RoadRules.plan(100, cut, java.util.Set.of(20)).cells();
            boolean legs = false, footed = true;
            for (int i = 20; i < 20 + width; i++) {
                int low = 99;
                for (var piece : dev.primordia.core.civ.road.BridgeShape.column(over, cells, i, tier, cut)) {
                    legs |= piece.role() == dev.primordia.core.civ.road.BridgeShape.Role.LEG;
                    low = Math.min(low, piece.y());
                }
                if (width < 40 && (i == 20 || i == 19 + width)) footed &= low <= cells.get(i).y() - 5;
            }
            check("bridge: over a drop " + width + " wide, make " + tier + (width < 40 ? ", it is braced from the walls" : ", it stands on legs"), legs == width > 40 && footed);
        }
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> hillByLake = i -> new dev.primordia.core.civ.road.RoadRules.Ground(i < 20 ? 74 : 62, i >= 20 && i < 120);
        var lake = dev.primordia.core.civ.road.RoadRules.plan(200, hillByLake, java.util.Set.of(20));
        boolean overWater = lake.reach() == 200;
        for (int i = 20; i < 120; i++) overWater &= lake.cells().get(i).deck() && lake.cells().get(i).y() > 62;
        check("road plan: over a lake it comes down no lower than just above the water, and to the far shore", overWater && lake.cells().get(199).y() == 62);
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> gorge = i -> new dev.primordia.core.civ.road.RoadRules.Ground(i >= 20 && i < 60 ? 40 : 64, false);
        var across = dev.primordia.core.civ.road.RoadRules.plan(100, gorge, java.util.Set.of(20));
        check("road plan: a gorge is bridged level to its far side", across.reach() == 100 && across.cells().get(20).y() == 63 && across.cells().get(59).y() == 63 && across.cells().get(40).deck());
        var unseen = dev.primordia.core.civ.road.RoadRules.plan(300, i -> i < 40 ? offHill.apply(i) : null, java.util.Set.of(20));
        check("road plan: the crew waits until it has seen where a bridge comes down", unseen.reach() == 20 && !unseen.stop().get().project());
        check("old roads: a bridge that ended in the air is found where it starts", dev.primordia.core.civ.road.RoadRules.hanging(300, offHill, java.util.Set.of(20), 300) == 20);
        check("old roads: a bridge that met its far side is left as it stands", dev.primordia.core.civ.road.RoadRules.hanging(100, gorge, java.util.Set.of(20), 100) == 100
                && dev.primordia.core.civ.road.RoadRules.hanging(100, gorge, java.util.Set.of(20), 60) == 60);

        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> rise = i ->
                new dev.primordia.core.civ.road.RoadRules.Ground(i >= 30 && i < 40 ? 72 : 64, false);
        var c = dev.primordia.core.civ.road.RoadRules.plan(80, rise, java.util.Set.of());
        check("road plan: a rise of 8 is a cutting", c.stop().get().kind() == dev.primordia.core.civ.road.RoadRules.StopKind.CUTTING
                && c.stop().get().height() > 3 && c.reach() <= 30);
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> hill = i ->
                new dev.primordia.core.civ.road.RoadRules.Ground(i >= 30 && i < 60 ? 90 : 64, false);
        check("road plan: a hill too big to cut wants a tunnel", dev.primordia.core.civ.road.RoadRules.plan(80, hill, java.util.Set.of()).stop().get().kind()
                == dev.primordia.core.civ.road.RoadRules.StopKind.TUNNEL);
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> slope = i -> new dev.primordia.core.civ.road.RoadRules.Ground(64 + i / 2, false);
        var sl = dev.primordia.core.civ.road.RoadRules.plan(40, slope, java.util.Set.of());
        boolean steps = sl.reach() == 40;
        for (int i = 1; i < 40; i++) steps &= Math.abs(sl.cells().get(i).y() - sl.cells().get(i - 1).y()) <= 1;
        check("road plan: a gentle slope is followed a block at a time", steps);
        java.util.function.IntFunction<dev.primordia.core.civ.road.RoadRules.Ground> unknown = i -> i < 20 ? new dev.primordia.core.civ.road.RoadRules.Ground(64, false) : null;
        var u = dev.primordia.core.civ.road.RoadRules.plan(80, unknown, java.util.Set.of());
        check("road plan: unsurveyed ground waits, but is no project", u.reach() == 20 && !u.stop().get().project());
        check("road line: a detour over twice the way is no road", dev.primordia.core.civ.road.RoadRules.direct(900, 500)
                && !dev.primordia.core.civ.road.RoadRules.direct(1100, 500));
        // Step 4: the caravan's timetable.
        var R2 = dev.primordia.core.civ.road.RoadRules.class;
        check("caravan: off the road before it leaves and after it arrives", dev.primordia.core.civ.road.RoadRules.caravanAt(500, 400, 200).isEmpty()
                && dev.primordia.core.civ.road.RoadRules.caravanAt(12000, 400, 200).isEmpty());
        check("caravan: rests at midday where the rest stop is", dev.primordia.core.civ.road.RoadRules.caravanAt(6000, 400, 150).getAsDouble() == 150);
        double early = dev.primordia.core.civ.road.RoadRules.caravanAt(3000, 400, 200).getAsDouble(), late = dev.primordia.core.civ.road.RoadRules.caravanAt(9000, 400, 200).getAsDouble();
        check("caravan: walks out in the morning and on in the afternoon", early > 0 && early < 200 && late > 200 && late < 400);
        // Step 5: rival lines.
        var g = dev.primordia.core.civ.road.RouteLine.gate(0, 0, 45, 300, 40);
        check("rival road: leaves by the gate facing the partner", g.x() == 45 && g.z() == 0);
        var straight = dev.primordia.core.civ.road.RouteLine.straight(new dev.primordia.core.civ.road.RouteLine.Point(0, 0), new dev.primordia.core.civ.road.RouteLine.Point(160, 0));
        check("rival road: a point every 16 blocks", straight.size() == 11);
        var existing = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(40, 20),
                new dev.primordia.core.civ.road.RouteLine.Point(80, 20), new dev.primordia.core.civ.road.RouteLine.Point(120, 20)));
        var merged = dev.primordia.core.civ.road.RouteLine.merge(straight, java.util.List.of(existing));
        check("rival road: joins a road within 32 blocks instead of running beside it", merged.contains(new dev.primordia.core.civ.road.RouteLine.Point(80, 20))
                && merged.get(0).equals(straight.get(0)) && merged.get(merged.size() - 1).equals(straight.get(straight.size() - 1)));
        var far = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(40, 90),
                new dev.primordia.core.civ.road.RouteLine.Point(80, 90), new dev.primordia.core.civ.road.RouteLine.Point(120, 90)));
        check("rival road: past the end of a road it doesn't join", !dev.primordia.core.civ.road.RouteLine.merge(straight, java.util.List.of(existing))
                .contains(new dev.primordia.core.civ.road.RouteLine.Point(160, 20)));
        check("rival road: a road far off is left alone", dev.primordia.core.civ.road.RouteLine.merge(straight, java.util.List.of(far)).equals(straight));
        check("partner road: the line run from the other end", existing.reversed().points().get(0).equals(new dev.primordia.core.civ.road.RouteLine.Point(120, 20)));
        // Step 6: Waystations grow.
        var W = dev.primordia.core.civ.road.WaystationRules.Stage.class;
        check("waystation: a rest stop at 20 crates, by itself", dev.primordia.core.civ.road.WaystationRules.grown(dev.primordia.core.civ.road.WaystationRules.Stage.POST, 19)
                == dev.primordia.core.civ.road.WaystationRules.Stage.POST && dev.primordia.core.civ.road.WaystationRules.grown(dev.primordia.core.civ.road.WaystationRules.Stage.POST, 20)
                == dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP);
        check("waystation: an outpost only paid for, at 60 crates", !dev.primordia.core.civ.road.WaystationRules.mayRaiseOutpost(dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP, 59)
                && dev.primordia.core.civ.road.WaystationRules.mayRaiseOutpost(dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP, 60)
                && dev.primordia.core.civ.road.WaystationRules.grown(dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP, 200) == dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP);
        check("job boards: a shovel is the Earthworks job, four at most",
                dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.SHOVEL).equals(dev.primordia.core.sim.Roles.EARTHWORKS)
                && dev.primordia.core.civ.JobBoardRules.targets(1, java.util.Collections.nCopies(6, dev.primordia.core.civ.JobBoardRules.Tool.SHOVEL), 0)
                        .get().get(dev.primordia.core.sim.Roles.EARTHWORKS) == 4);
    }

    /** A party on the march goes as fast as its slowest, and stops short of its leader. */
    /** A rival city's squads out in the field, and those it loses there. */
    private static void rivalArmies() {
        RivalCity c = city(4, RivalTrait.DEVOUT);
        var squads = c.roster().garrison();
        int all = c.resting();
        var first = squads.get(0);
        var army = new dev.primordia.core.civ.rival.CityArmy(new java.util.UUID(0, 9), new java.util.UUID(0, 1), List.of(first.id()), false, 3, 4);
        RivalCity out = c.withArmy(army);
        check("who is out doesn't guard the city: " + out.guards(5), out.guards(5) == all - first.size() && out.roster().away(5) == first.size() && c.guards(5) == all);
        var sheet = CitySheet.of(out, 5);
        check("and is neither hurt nor counted at home", sheet.hurt() == 0 && sheet.away() == first.size() && sheet.squads() == squads.size() - 1 && sheet.lines().stream().anyMatch(l -> l.endsWith(first.size() + " out with an army")));
        RivalCity bled = out.withRoster(out.roster().fell(first.id(), false, 5, 7).fell(first.id(), true, 5, 7));
        check("whoever falls out there is missing from the army, not from those at home", bled.roster().away(5) == first.size() - 2 && bled.guards(5) == out.guards(5) && bled.roster().away(7) == first.size() - 1);
        RivalCity back = bled.withArmy(null);
        check("and from the city once it is back, but for the dead", back.guards(5) == all - 2 && back.guards(7) == all - 1 && back.guards(500) == all - 1);
        RivalCity beaten = bled.withHurt(3, 6, 5);
        check("those beaten at home lie at home, not in the army", beaten.roster().away(5) == first.size() - 2 && beaten.guards(5) == Math.max(0, all - first.size() - 3));
        check("what is healed is forgotten", back.withLastDay(7).roster().garrison().get(0).hurt().isEmpty() && back.withLastDay(6).roster().garrison().get(0).hurt().equals(List.of(7L)));
        java.util.function.BiFunction<Integer, Integer, Squad> of = (id, n) -> Squad.levies(new java.util.UUID(1, id), n, c.species(), first.home());
        var many = List.of(of.apply(1, 8), of.apply(2, 8), of.apply(3, 8), of.apply(4, 8), of.apply(5, 3));
        check("a city sends as few squads as will do, and keeps one if it has two", dev.primordia.core.civ.war.PartyRules.sent(many, 9, 0).size() == 2 && dev.primordia.core.civ.war.PartyRules.sent(many, 99, 0).size() == 4
                && dev.primordia.core.civ.war.PartyRules.sent(many.subList(0, 2), 16, 0).size() == 1 && dev.primordia.core.civ.war.PartyRules.sent(many.subList(0, 1), 4, 0).size() == 1);
        // A town's land lies across its way, 60 blocks wide.
        java.util.function.BiPredicate<Double, Double> shut = (x, z) -> x > 50 && x < 110 && Math.abs(z) < 30;
        double x = 0, z = 0;
        boolean on = false;
        int steps = 0;
        for (; steps < 200 && Math.hypot(200 - x, z) > 1; steps++) {
            double[] to = dev.primordia.core.civ.war.PartyRules.round(x, z, 200, 0, 8.6, shut);
            x = to[0];
            z = to[1];
            on |= shut.test(x, z);
        }
        check("it goes round the land of a town it has no quarrel with, and gets there: " + steps, !on && steps < 60);
    }

    private static void captives() {
        var city = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, new java.util.UUID(0, 7));
        java.util.function.BiFunction<Integer, Integer, Squad> of = (tier, n) -> new Squad(new java.util.UUID(tier, n), Squad.Rank.at(tier), java.util.Optional.empty(), n, List.of(5L), new java.util.UUID(0, 2), city, 900, 2);
        check("all of the knocked out are taken where there is room", dev.primordia.core.civ.war.CaptiveRules.best(List.of(10, 4, 0), List.of(1, 3, 6), 99).equals(List.of(10, 4, 0)));
        check("the best first where not all can be guarded", dev.primordia.core.civ.war.CaptiveRules.best(List.of(100, 100), List.of(1, 3), 20).equals(List.of(0, 20)));
        check("nobody without room, or with nobody down", dev.primordia.core.civ.war.CaptiveRules.best(List.of(9), List.of(1), 0).equals(List.of(0)) && dev.primordia.core.civ.war.CaptiveRules.best(List.of(), List.of(), 5).isEmpty());
        check("sixteen troops guard eight", dev.primordia.core.civ.war.CaptiveRules.party(16) == 8 && dev.primordia.core.civ.war.CaptiveRules.party(1) == 0);
        check("only a raised Barracks has a Jail", dev.primordia.core.civ.war.CaptiveRules.jail(List.of(1)) == 0 && dev.primordia.core.civ.war.CaptiveRules.jail(List.of(1, 2, 3)) == 32);
        check("a city pays a quarter of the recruit price", dev.primordia.core.civ.war.CaptiveRules.ransom(of.apply(2, 1)) == dev.primordia.core.civ.war.SquadTuning.now().price(2) / 4);
        dev.primordia.core.civ.war.Captives some = dev.primordia.core.civ.war.Captives.NONE.with(of.apply(1, 6)).with(of.apply(3, 4));
        check("they are well, and have nothing learnt and nothing owed", some.size() == 10 && some.held().stacks().stream().allMatch(s -> s.hurt().isEmpty() && s.xp() == 0 && s.unpaid() == 0));
        dev.primordia.core.civ.war.Captives later = some;
        var luck = new java.util.Random(9);
        for (int i = 0; i < 4; i++) later = later.dawn(luck, 0);
        check("a dawn loses nobody, and the common ones come round first: " + later, later.size() == 10 && later.willing().size() > 0
                && later.willing().stacks().stream().filter(s -> s.rank().tier() == 1).mapToInt(Squad::size).sum() >= 4);
        check("whoever gets away is one of the best who won't serve", some.atMost(7).size() == 7 && some.atMost(7).held().stacks().stream().filter(s -> s.rank().tier() == 3).mapToInt(Squad::size).sum() == 1 && later.atMost(later.willing().size()).held().isEmpty());
        String kind = dev.primordia.core.civ.war.PartyDraft.kind(of.apply(1, 1));
        dev.primordia.core.civ.war.Captives.Split split = later.take(new java.util.UUID(0, 2), kind, 3, true);
        check("some are taken out, and none are lost or made", split.taken().size() == 3 && split.left().size() == 7 && split.left().with(split.taken()).size() == 10);
        // Given a weapon to learn from: as much as it is worth, each once, and never more than makes all of them ready.
        var line = dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 1 && !t.next().isEmpty()).findFirst().orElseThrow();
        Squad pupils = Squad.levies(new java.util.UUID(3, 4), 4, new java.util.UUID(0, 9), city).withTroop(line);
        var lesson = dev.primordia.core.civ.war.PartyDraft.of(new dev.primordia.core.civ.war.Roster(List.of(pupils)), dev.primordia.core.civ.war.Roster.NONE);
        java.util.function.BiFunction<String, Integer, dev.primordia.core.civ.war.PartyDraft.Step> arm = (id, n) -> new dev.primordia.core.civ.war.PartyDraft.Step(
                dev.primordia.core.civ.war.PartyDraft.What.ARM, true, pupils.species(), line.id(), id, n);
        var taught = lesson.with(arm.apply("a", 450), 0).with(arm.apply("a", 450), 0).with(arm.apply("b", 165), 0);
        int all = SquadRules.needs(pupils);
        check("a weapon teaches a stack once: " + taught, taught.party().stacks().getFirst().xp() == 615 && taught.steps().size() == 2 && taught.armed("b") && !taught.armed("c") && SquadRules.raises(taught.party().stacks().getFirst()) == 2);
        var full = taught.with(arm.apply("c", 5000), 0);
        check("no more than they can use, and then no more weapons: " + full, full.party().stacks().getFirst().xp() == all && !SquadRules.learns(full.party().stacks().getFirst()) && full.with(arm.apply("d", 60), 0).equals(full));
        // On the Party screen: into the Jail, out again, taken in, let go.
        var troops = new dev.primordia.core.civ.war.Roster(List.of(Squad.levies(new java.util.UUID(3, 3), 8, new java.util.UUID(0, 9), city)));
        dev.primordia.core.civ.war.Captives ready = new dev.primordia.core.civ.war.Captives(some.held(), new dev.primordia.core.civ.war.Roster(List.of(dev.primordia.core.civ.war.CaptiveRules.captive(of.apply(1, 2)))));
        var draft = dev.primordia.core.civ.war.PartyDraft.of(troops, dev.primordia.core.civ.war.Roster.NONE, ready, dev.primordia.core.civ.war.Captives.NONE);
        java.util.function.BiFunction<dev.primordia.core.civ.war.PartyDraft.What, Integer, dev.primordia.core.civ.war.PartyDraft.Step> step = (what, n) -> new dev.primordia.core.civ.war.PartyDraft.Step(what, true, new java.util.UUID(0, 2), kind, "", n);
        var jailed = draft.with(step.apply(dev.primordia.core.civ.war.PartyDraft.What.HAND_OVER, 5), 0);
        check("handed over they are on the other side", jailed.held().size() == 7 && jailed.jail().size() == 5 && jailed.party().size() == 8 && jailed.other().isEmpty());
        var joined = draft.with(step.apply(dev.primordia.core.civ.war.PartyDraft.What.ENLIST, 5), 0);
        check("only those who would serve can be taken in: " + joined.party().size(), joined.party().size() == 10 && joined.held().size() == 10 && joined.held().willing().isEmpty());
        check("those let go are gone", draft.with(step.apply(dev.primordia.core.civ.war.PartyDraft.What.FREE, 8), 0).held().size() == 4);
    }

    private static void loot() {
        check("a fifth of the recruit prices is found on the fallen", dev.primordia.core.civ.war.LootRules.money(Map.of(1, 4, 3, 2)) == (4 * dev.primordia.core.civ.war.SquadTuning.now().price(1) + 2 * dev.primordia.core.civ.war.SquadTuning.now().price(3)) * 0.2 && dev.primordia.core.civ.war.LootRules.money(Map.of()) == 0);
        check("and the food they had left", dev.primordia.core.civ.war.LootRules.food(6) == 36);
        check("and half as many goods as there were of them", dev.primordia.core.civ.war.LootRules.goods(7) == 4 && dev.primordia.core.civ.war.LootRules.goods(-1) == 0);
        spoils();
        shares();
    }

    /** What friends win together is dealt by strength: all of it, nothing twice, and never a head each. */
    private static void shares() {
        for (List<Double> worth : List.of(List.of(1.0), List.of(3.0, 1.0), List.of(30.0, 10.0, 5.0), List.of(1.0, 1.0, 1.0), List.of(0.0, 0.0), List.of(7.0, 0.0))) for (int n = 0; n < 60; n++) {
            double all = worth.stream().mapToDouble(w -> w).sum();
            int[] got = new dev.primordia.core.civ.war.LootShares(worth).split(n);
            check("all is dealt: " + worth, java.util.stream.IntStream.of(got).sum() == n);
            for (int i = 0; i < got.length; i++) {
                double due = n * (all <= 0 ? 1.0 / got.length : worth.get(i) / all);
                check("each within one of their share: " + worth + " of " + n + " " + java.util.Arrays.toString(got), Math.abs(got[i] - due) <= 1 + 1e-6 && (due > 0 || got[i] == 0));
            }
        }
        check("the best goes to the strongest first", new dev.primordia.core.civ.war.LootShares(List.of(1.0, 3.0)).deal(List.of("a", "b", "c", "d")).get(1).getFirst().equals("a"));
    }

    private static void spoils() {
        var plain = dev.primordia.core.weapon.Quality.PLAIN;
        var cheap = new dev.primordia.core.weapon.CarvingRules.Prize(dev.primordia.core.weapon.Design.FIRST, plain);
        var dear = new dev.primordia.core.weapon.CarvingRules.Prize(dev.primordia.core.weapon.Design.FIRST.with(dev.primordia.core.weapon.Piece.LANCE_SPINE), dev.primordia.core.weapon.Quality.FINE);
        var s = new dev.primordia.core.civ.war.FieldSpoils(List.of(cheap, dear), "minecraft:clay_ball", 10, 20);
        check("food comes in loads of 8, the last not full", s.foodLoads() == 3 && s.food(2) == 16 && s.food(3) == 20 && s.food(9) == 20);
        for (int most = 0; most <= 20; most++) {
            var best = s.best(most);
            check("the best fits, and fills all there is room for: " + most, s.allows(best, most) && best.load() == Math.min(most, 15));
        }
        check("weapons first, the dearest of them before all", s.best(1).weapons().equals(java.util.Set.of(1)) && s.best(2).weapons().size() == 2 && s.best(4).food() == 2 && s.best(6).goods() == 1);
        var take = new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(0), 4, 1);
        check("a choice is held to the load", s.allows(take, 6) && !s.allows(take, 5));
        check("and to what lies there", !s.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(2), 0, 0), 9) && !s.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 11, 0), 99)
                && !s.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), -1, 1), 99) && !s.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 0, 4), 99));
        check("no goods without a good", new dev.primordia.core.civ.war.FieldSpoils(List.of(), "", 5, 0).isEmpty());
        // Other piles of goods: what a beaten lord carried besides.
        var piled = new dev.primordia.core.civ.war.FieldSpoils(List.of(), "minecraft:clay_ball", 4, 0, List.of(new dev.primordia.core.civ.war.FieldSpoils.Pile("minecraft:brick", 6), new dev.primordia.core.civ.war.FieldSpoils.Pile("", 9), new dev.primordia.core.civ.war.FieldSpoils.Pile("minecraft:flint", 0)));
        check("a pile of nothing isn't one", piled.piles() == 2 && piled.good(1).equals("minecraft:brick") && piled.goods(1) == 6 && piled.goods(0) == 4);
        var some = new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 1, 0, List.of(5));
        check("each pile is a load apiece", some.load() == 6 && some.goods(1) == 5 && piled.allows(some, 6) && !piled.allows(some, 5));
        check("no more of a pile than lies there, nor of one that isn't", !piled.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 0, 0, List.of(7)), 99)
                && !piled.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 0, 0, List.of(1, 1)), 99) && !piled.allows(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 0, 0, List.of(-1)), 99));
        check("the best takes the first good, then the others", piled.best(7).equals(new dev.primordia.core.civ.war.FieldSpoils.Take(java.util.Set.of(), 4, 0, List.of(3))) && piled.best(99).load() == 10);
        check("goods alone are spoils", !new dev.primordia.core.civ.war.FieldSpoils(List.of(), "", 0, 0, List.of(new dev.primordia.core.civ.war.FieldSpoils.Pile("minecraft:brick", 1))).isEmpty());
    }

    /** What a besieged city eats says how long it holds out, and a people of the night dares more in the dark. */
    private static void larders() {
        var any = dev.primordia.core.people.BodyNeeds.ANYBODY;
        java.util.function.BiFunction<dev.primordia.core.progress.Diet, dev.primordia.core.people.WayOfLife, dev.primordia.core.people.BodyNeeds> of = (d, w) -> new dev.primordia.core.people.BodyNeeds(d, false, false, any.home(), w);
        var herd = of.apply(dev.primordia.core.progress.Diet.HERBIVORE, dev.primordia.core.people.WayOfLife.HERD);
        var cold = new dev.primordia.core.people.BodyNeeds(herd.diet(), true, true, herd.home(), herd.way());
        Larder graze = Larder.of(herd), meat = Larder.of(of.apply(dev.primordia.core.progress.Diet.CARNIVORE, dev.primordia.core.people.WayOfLife.PACK)), dig = Larder.of(of.apply(dev.primordia.core.progress.Diet.CARNIVORE, dev.primordia.core.people.WayOfLife.BURROWER));
        check("grazers have pasture but not in the cold, meat-eaters meat, and burrowers a tunnel whatever they eat", graze == Larder.PASTURE && Larder.of(cold) == Larder.STORES && meat == Larder.MEAT && dig == Larder.TUNNEL && Larder.of(any) == Larder.STORES);
        check("stores for 4 and 8 days are 6 and 12 on pasture, and 2 and 5 of meat", graze.days(4) == 6 && graze.days(8) == 12 && meat.days(4) == 2 && meat.days(8) == 5 && dig.days(4) == 4);
        for (Larder l : Larder.values()) check(l + " is saved by name", Larder.parse(l.id()) == l);
        check("a siege from before this has plain stores", Larder.parse("") == Larder.STORES);
        var night = dev.primordia.core.wild.spawn.Niche.Rhythm.NOCTURNAL;
        check("a people of the night comes out in the dark against a camp it leaves alone by day", BlockadeRules.sally(12, 20, 12, false, Larder.dares(night, dev.primordia.core.battle.Hour.NIGHT)) && !BlockadeRules.sally(12, 20, 12, false)
                && !BlockadeRules.sally(12, 28, 12, false, Larder.dares(night, dev.primordia.core.battle.Hour.DAY)));
        check("others take no notice of the hour", Larder.dares(dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL, dev.primordia.core.battle.Hour.NIGHT) == 1);
    }

    private static void marches() {
        var home = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, new java.util.UUID(0, 1));
        java.util.function.Function<String, Squad> of = role -> Squad.levies(new java.util.UUID(0, role.hashCode()), 8, new java.util.UUID(0, 2), home)
                .withTroop(dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.role().id().equals(role)).findFirst().orElseThrow());
        double quick = dev.primordia.core.civ.war.PartyRules.pace(List.of(of.apply("runner"))), slow = dev.primordia.core.civ.war.PartyRules.pace(List.of(of.apply("runner"), of.apply("warden")));
        double eight = dev.primordia.core.civ.war.PartyRules.crowd(8), sixteen = dev.primordia.core.civ.war.PartyRules.crowd(16);
        check("Runners alone march at 1.4, and with Wardens at 0.85", Math.abs(quick - 1.4 * eight) < 1e-9 && Math.abs(slow - 0.85 * sixteen) < 1e-9);
        check("a hundred are 15 in a hundred slower than a few, and eight hardly at all", Math.round(100 * dev.primordia.core.civ.war.PartyRules.crowd(100)) == 85 && eight > 0.98 && dev.primordia.core.civ.war.PartyRules.crowd(0) == 1);
        var p = new dev.primordia.core.civ.war.Party(new java.util.UUID(0, 3), new java.util.UUID(0, 1), dev.primordia.core.civ.war.Party.Leader.player(new java.util.UUID(0, 4)), new dev.primordia.core.civ.war.Roster(List.of(of.apply("runner"))), dev.primordia.core.civ.war.Party.State.MARCH, "a", 0, 0, 0, 0, 0, dev.primordia.core.civ.war.Captives.NONE);
        var one = dev.primordia.core.civ.war.PartyRules.step(p, 1, 30, 40, 5);
        check("one step of two seconds goes 11 blocks towards a leader far ahead", Math.abs(one.from(0, 0) - 4.3 * 1.3 * 2) < 1e-9 && Math.abs(one.x() / one.z() - 0.75) < 1e-9);
        var near = p;
        for (int k = 0; k < 20; k++) near = dev.primordia.core.civ.war.PartyRules.step(near, 1, 30, 40, 5);
        check("and it stops 5 short of them", Math.abs(near.from(30, 40) - 5) < 1e-6);
        check("a party on its way home fights beside nobody", dev.primordia.core.civ.war.PartyRules.with(p, 64, 0) && !dev.primordia.core.civ.war.PartyRules.with(p, 65, 0)
                && !dev.primordia.core.civ.war.PartyRules.with(p.with(dev.primordia.core.civ.war.Party.State.HOME), 0, 0));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
    static void guardRules() {
        check("a defender's harder blows stay under half a player's health each", GuardRules.SIEGE_BLOW > 1 && GuardRules.SIEGE_BLOW <= 1.5 && GuardRules.SIEGE_BLOW_MOST <= 10);
        check("wardens are tough and slow, brawlers fast",
                GuardRules.Kit.WARDEN.health > 1 && GuardRules.Kit.WARDEN.speed < 1 && GuardRules.Kit.BRAWLER.speed > 1 && GuardRules.Kit.WATCHER.health < 1);
        check("the leash doubles on alarm", GuardRules.leash(false) == 12 && GuardRules.leash(true) == 24);
        check("falling back moves one line in and stops at the bell",
                GuardRules.fallBack(GuardRules.Line.WALL) == GuardRules.Line.GATE && GuardRules.fallBack(GuardRules.Line.BELL) == GuardRules.Line.BELL);
        check("a guard falls back at 30% health", GuardRules.fallsBack(6, 20) && !GuardRules.fallsBack(7, 20) && !GuardRules.fallsBack(0, 0));
        java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID(), c = java.util.UUID.randomUUID();
        var foes = java.util.List.of(new GuardRules.Foe(a, GuardRules.Doing.FIGHTING, 2, false),
                new GuardRules.Foe(b, GuardRules.Doing.WORKING_OBJECTIVE, 10, false),
                new GuardRules.Foe(c, GuardRules.Doing.WORKING_OBJECTIVE, 1, true));
        check("a guard takes whoever works the gate first, never a protected player",
                GuardRules.pick(foes, Map.of()).get().id().equals(b));
        check("no more than 3 guards on one attacker", GuardRules.pick(foes, Map.of(b, 3)).get().id().equals(a)
                && GuardRules.pick(foes, Map.of(a, 3, b, 3)).isEmpty());
        check("a walled garrison splits in thirds, the square keeping the rest",
                GuardRules.split(7, true).equals(new GuardRules.Split(2, 2, 3)) && GuardRules.split(7, true).total() == 7);
        check("no wall: the whole garrison holds the square", GuardRules.split(5, false).equals(new GuardRules.Split(0, 0, 5)));
        check("one guard stands down per 25 loyalty, never more than there are",
                GuardRules.standingDown(60, 6) == 2 && GuardRules.standingDown(500, 3) == 3 && GuardRules.standingDown(-30, 3) == 0);
        check("the militia is half the garrison, twenty at the most", GuardRules.militia(7) == 3 && GuardRules.militia(200) == 20);
        check("of a large garrison a tenth stand down for each 25 loyalty", GuardRules.standingDown(50, 200) == 40);
    }

    static void siegeRules() {
        check("a gate on foot: 2 min palisade, 4 min stone", SiegeRules.gateOnFoot(false) == 2400 && SiegeRules.gateOnFoot(true) == 4800);
        check("a ram opens a gate four times faster", SiegeRules.gateWithRam(false) * 4 == SiegeRules.gateOnFoot(false)
                && SiegeRules.gateWithRam(true) * 4 == SiegeRules.gateOnFoot(true));
        double g = 0;
        for (int i = 0; i < SiegeRules.gateWithRam(false); i++) g = SiegeRules.gateTick(g, false, false, true);
        check("a ram fills a palisade gate in 30 s", g > 0.999);
        check("an unworked gate keeps its progress", SiegeRules.gateTick(0.4, true, false, false) == 0.4);
        check("the square takes 90/120/150 seconds by size", SiegeRules.hold(CitySize.VILLAGE) == 1800
                && SiegeRules.hold(CitySize.TOWN) == 2400 && SiegeRules.hold(CitySize.CITY) == 3000);
        double m = 0;
        for (int i = 0; i < SiegeRules.hold(CitySize.TOWN); i++) m = SiegeRules.meterTick(m, CitySize.TOWN, true, false, false, false);
        check("a clean hold fills the meter in time", m > 0.999);
        check("a defender in the square pauses it", SiegeRules.meterTick(0.5, CitySize.TOWN, true, true, false, false) == 0.5);
        check("an empty square drains at the rate it fills",
                Math.abs(SiegeRules.meterTick(0.5, CitySize.TOWN, false, false, false, false) - (0.5 - 1.0 / 2400)) < 1e-9);
        check("a watching catapult stops the drain", SiegeRules.meterTick(0.5, CitySize.TOWN, false, false, false, true) == 0.5);
        check("a large body fills faster",
                SiegeRules.meterTick(0, CitySize.CITY, true, false, true, false) > SiegeRules.meterTick(0, CitySize.CITY, true, false, false, false));
        check("half the meter rallies the militia, a full one calls the captain",
                SiegeRules.beat(0.49, 0.5) == SiegeRules.Beat.RALLY && SiegeRules.beat(0.99, 1) == SiegeRules.Beat.CAPTAIN
                        && SiegeRules.beat(0.6, 0.7) == SiegeRules.Beat.NONE);
        check("dawn keeps half the meter only if the banner stands", SiegeRules.kept(0.8, true) == 0.4 && SiegeRules.kept(0.8, false) == 0);
        check("dawn waits for a last stand while somebody is there, and not for ever", SiegeRules.dawnWaits(SiegeRules.Phase.CAPTAIN, true, 0)
                && SiegeRules.dawnWaits(SiegeRules.Phase.BELL, true, 0) && !SiegeRules.dawnWaits(SiegeRules.Phase.OPEN, true, 0)
                && !SiegeRules.dawnWaits(SiegeRules.Phase.CAPTAIN, false, 0) && !SiegeRules.dawnWaits(SiegeRules.Phase.CAPTAIN, true, SiegeRules.OVERTIME));
        double fast = SiegeRules.gateTick(0, true, true, false, 20);
        check("a second at a stone gate is 20 ticks of it", Math.abs(fast - 20.0 / 4800) < 1e-12);
        check("a second in the square is 20 ticks of it",
                Math.abs(SiegeRules.meterTick(0, CitySize.VILLAGE, true, false, false, false, 20) - 20.0 / 1800) < 1e-12);
        check("each gateway belongs to its side", SiegeRules.Gate.of(0, -9, 9) == SiegeRules.Gate.NORTH && SiegeRules.Gate.of(1, 9, 9) == SiegeRules.Gate.SOUTH
                && SiegeRules.Gate.of(-9, 1, 9) == SiegeRules.Gate.WEST && SiegeRules.Gate.of(9, -1, 9) == SiegeRules.Gate.EAST);
        check("a gate's face: outside is past the ring", java.util.Arrays.equals(SiegeRules.Gate.EAST.face(9, 2), new int[]{11, 0})
                && java.util.Arrays.equals(SiegeRules.Gate.NORTH.face(9, -2), new int[]{0, -7}));
        check("a siege is declared by day, near the gate, by a town",
                SiegeRules.declareRefusal(true, true, 40, false, false, false, false).isEmpty()
                        && SiegeRules.declareRefusal(true, false, 40, false, false, false, false).isPresent()
                        && SiegeRules.declareRefusal(true, true, 70, false, false, false, false).isPresent()
                        && SiegeRules.declareRefusal(false, true, 40, false, false, false, false).isPresent());
        check("never on a city held by a town you aren't at war with, nor your own, nor one already besieged",
                SiegeRules.declareRefusal(true, true, 40, false, true, false, false).isPresent()
                        && SiegeRules.declareRefusal(true, true, 40, true, false, false, false).isPresent()
                        && SiegeRules.declareRefusal(true, true, 40, false, false, true, false).isPresent());
        check("the Atlas tells how to declare, then that a siege is on",
                AtlasView.forceLine(Map.of()).contains("War Banner") && AtlasView.forceLine(Map.of(AtlasView.SIEGE, 1, AtlasView.KEPT, 30)).contains("30%"));
        check("a Merchant hires 2 guards if it has 20 wealth", SiegeRules.hires(25, 10) == 2 && SiegeRules.hires(15, 10) == 1 && SiegeRules.hires(0, 10) == 0);
        check("and with a large garrison a fifth of it", SiegeRules.hires(10000, 200) == 40 && SiegeRules.hires(50, 200) == 5);
        check("its pay-off is the fifth of its wealth a win would take", SiegeRules.payoff(100) == 20);
        check("a Devout city's second bell rings once, at three quarters", SiegeRules.secondBell(0.74, 0.75) && !SiegeRules.secondBell(0.75, 0.8));
        check("a war party brings 6 companions, 7 for a Martial town", SiegeRules.warParty(false) == 6 && SiegeRules.warParty(true) == 7);
        check("guards whose city likes you stand down", SiegeRules.defending(6, 50) == 4 && SiegeRules.defending(2, 100) == 0);
        check("the winner takes a fifth of the stockpile, nothing from a hermit",
                SiegeRules.loot(103, false) == 20 && SiegeRules.loot(103, true) == 0);
    }

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    /** How a lord besieges a city nobody plays. */
    static void lordSieges() {
        System.out.println("GuardLines");
        List<int[]> lines = dev.primordia.core.civ.war.GuardLines.places(20, 2, 2, (x, in) -> Math.abs(x) <= 3);
        check("they stand in lines across the way in, the middle first", lines.size() == 20 && lines.get(0)[0] == 0 && lines.get(0)[1] == 0 && lines.subList(0, 3).stream().allMatch(x -> x[1] == 0) && lines.get(3)[1] == 2);
        check("with room between them", lines.stream().allMatch(x -> lines.stream().allMatch(y -> x == y || Math.max(Math.abs(x[0] - y[0]), Math.abs(x[1] - y[1])) >= 2)));
        check("a small place takes as many as it has room for", dev.primordia.core.civ.war.GuardLines.places(20, 2, 2, (x, in) -> Math.abs(x) <= 1 && in <= 2).size() == 9);
        check("a wide body needs more room", dev.primordia.core.civ.war.GuardLines.apart(2.6) == 3 && dev.primordia.core.civ.war.GuardLines.apart(0.6) == 2);
        List<java.util.UUID> guards = java.util.stream.IntStream.range(0, 5).mapToObj(i -> new java.util.UUID(0, i)).toList();
        var stood = dev.primordia.core.civ.war.GuardLines.take(guards, Map.of(), (id, i) -> Math.abs(id.getLeastSignificantBits() - i));
        check("everybody has a place of their own", stood.equals(Map.of(guards.get(0), 0, guards.get(1), 1, guards.get(2), 2, guards.get(3), 3, guards.get(4), 4)));
        List<java.util.UUID> fewer = List.of(guards.get(0), guards.get(2), guards.get(3), guards.get(4));
        var after = dev.primordia.core.civ.war.GuardLines.take(fewer, stood, (id, i) -> Math.abs(id.getLeastSignificantBits() - i));
        check("whoever is behind steps up, and the front keeps its place", after.get(guards.get(0)) == 0 && after.get(guards.get(2)) == 1 && new java.util.HashSet<>(after.values()).equals(java.util.Set.of(0, 1, 2, 3)));
        System.out.println("LordSiegeRules");
        check("walls and friends stand against a besieger, and hunger weakens walls", near(LordSiegeRules.against(10, 2, 1, 3), 19.6) && near(LordSiegeRules.against(10, 2, 0, 0), 10));
        java.util.Random rounds = new java.util.Random(7);
        int them = 400, us = 65, most = 0, n = 0;
        while (us > 0 && them > 0 && n++ < 500) {
            LordSiegeRules.Round r = LordSiegeRules.round(them, 1, us, 1, 0.8, rounds);
            most = Math.max(most, Math.max(r.attackers(), r.defenders()));
            them -= r.attackers();
            us -= r.defenders();
        }
        check("an assault takes many small rounds", us == 0 && n >= 10 && most <= 40);
        check("nothing falls below nobody", LordSiegeRules.round(1, 1, 1, 1, 0.8, rounds).attackers() <= 1);
        check("they give up once they have lost too much of their lead", LordSiegeRules.givesUp(LordSiegeRules.ratio(100, 1, 50, 1), 10, 1, 50, 1) && !LordSiegeRules.givesUp(LordSiegeRules.ratio(100, 1, 50, 1), 100, 1, 50, 1));
        for (dev.primordia.core.civ.war.CampWork work : dev.primordia.core.civ.war.CampWork.offered()) {
            List<dev.primordia.core.civ.war.CampModels.Part> parts = dev.primordia.core.civ.war.CampModels.of(work);
            check(work + " has a shape that stands on the ground", parts.size() >= 8 && parts.stream().allMatch(x -> x.length() > 0 && x.height() > 0 && x.width() > 0)
                    && Math.abs(parts.stream().mapToDouble(x -> x.up() - x.height() / 2).min().orElse(9)) < 0.3);
        }
        check("a siege is begun at twice the strength", LordSiegeRules.worth(19.9, 10, 3, 1, false, false, 1, 1) == 0 && LordSiegeRules.worth(20, 10, 3, 1, false, false, 1, 1) > 0);
        check("and kept up at one and a half", LordSiegeRules.worth(15, 10, 3, 1, true, true, 1, 1) > 0 && LordSiegeRules.worth(14.9, 10, 3, 1, true, true, 1, 1) == 0);
        check("it is worth less than defending a city", LordSiegeRules.worth(99, 10, 3, 1, false, false, 1, 1) < 3.5 * 2);
        check("a hungry lord hardly thinks of it", near(LordSiegeRules.worth(30, 10, 3, 1, false, false, 1, 0), LordSiegeRules.worth(30, 10, 3, 1, false, false, 1, 1) / 10));
        var nobody = dev.primordia.core.civ.war.SiegeBodies.NONE;
        var four = nobody.with(false, true, 4);
        var eight = nobody.with(true, false, 8);
        double all = LordSiegeRules.advantage(2, false, four, 1, 1);
        check("a squad that rams does what a ram did, and two at the most count", four.squads() == 1 && four.parties() == 0 && nobody.with(false, true, 99).squads() == 2 && nobody.with(false, true, 3).squads() == 0);
        check("those who climb help too, and less: ", eight.parties() == 1 && LordSiegeRules.advantage(2, false, eight, 0, 0) < LordSiegeRules.advantage(2, false, nobody, 0, 0) && LordSiegeRules.advantage(2, false, eight, 0, 0) > LordSiegeRules.advantage(2, false, four, 0, 0));
        check("one who does both counts once", nobody.with(true, true, 5).with(false, false, 3).neither() == 3 && nobody.with(true, true, 5).all() == 5);
        check("four who ram take a palisade gate in 16 seconds and a stone one in 28: " + four.breaks(false) + ", " + four.breaks(true), four.breaks(false) == 16 && four.breaks(true) == 28 && nobody.with(false, true, 40).breaks(true) == 28 && nobody.with(false, true, 1).breaks(false) == 0);
        check("two who ram or four who climb are ready, others not", nobody.with(false, true, 2).ready() && nobody.with(true, false, 4).ready() && !nobody.with(false, true, 1).with(true, false, 3).with(false, false, 90).ready());
        for (double roll : new double[]{0, 0.3, 0.6, 0.99}) for (boolean rams : new boolean[]{true, false}) {
            var plan = LordSiegeRules.plan(roll, rams);
            check("a lord builds what camps make, and one thing more with nobody who rams: " + plan, CampWork.offered().containsAll(plan) && plan.size() == (rams ? 2 : 3));
        }
        check("engines take off what walls give: " + all, near(LordSiegeRules.advantage(2, false, nobody, 0, 0), 6) && near(all, 6 / 1.65) && near(LordSiegeRules.advantage(2, true, nobody, 0, 0), 5.25));
        double soon = LordSiegeRules.odds(30, 10, all, 0.5, true, true), late = LordSiegeRules.odds(30, 10, all, 1.2, true, true), end = LordSiegeRules.odds(30, 10, all, 3, true, true);
        check("they grow bolder with the days: " + soon + ", " + late + ", " + end, soon < late && late < end && near(end, 3) && LordSiegeRules.odds(30, 10, all, 0.5, false, true) < soon);
        check("nobody storms with worse odds or without an engine", LordSiegeRules.storms(1, 3, 0, true) == 0 && LordSiegeRules.storms(5, 0, 0, true) == 0);
        check("an empty city is walked into", LordSiegeRules.storms(0, 0, 0, false) == 1);
        check("they wait for an engine that is nearly done", near(LordSiegeRules.storms(2, 3, 0, true), 0.2 * (1 - 0.85 * 0.25)) && LordSiegeRules.storms(2, 3, 0.9, true) < LordSiegeRules.storms(2, 3, 0, true) / 3);
        int[] won = new int[3], many = {20, 40, 80};
        for (int k = 0; k < 3; k++) for (int i = 0; i < 400; i++) if (LordSiegeRules.assault(many[k], 1, 20, 1, all, new java.util.Random(i * 31L + k)).taken()) won[k]++;
        check("equals hardly ever take a city, and four times as many nearly always: " + java.util.Arrays.toString(won), won[0] < 40 && won[1] > won[0] && won[2] > 320);
        var none = LordSiegeRules.assault(10, 1, 0, 1, all, new java.util.Random(1));
        var bare = LordSiegeRules.forecast(60, 1, 20, 1, LordSiegeRules.advantage(2, false, nobody, 0, 0));
        var built = LordSiegeRules.forecast(60, 1, 20, 1, LordSiegeRules.advantage(2, true, four, 1, 2));
        var plain = LordSiegeRules.forecast(60, 1, 20, 1, LordSiegeRules.OPEN);
        check("walls make it dear to send troops in, and engines cheaper: " + bare + ", " + built + ", " + plain, bare.wins() < built.wins() && bare.fall() > built.fall() && built.fall() > plain.fall() && plain.outlook() == 4);
        check("the same sides look the same", bare.equals(LordSiegeRules.forecast(60, 1, 20, 1, LordSiegeRules.advantage(2, false, nobody, 0, 0))) && LordSiegeRules.forecast(20, 1, 20, 1, all).outlook() <= 1);
        check("nobody falls for an empty one", none.taken() && none.attackers() == 0 && none.defenders() == 0);
        check("their own kind is spared", LordSiegeRules.spoils(true, -2, 0.99) == HeldRules.Spoils.MERCY);
        check("others: a fifth, three fifths, a fifth", LordSiegeRules.spoils(false, 0, 0.19) == HeldRules.Spoils.MERCY && LordSiegeRules.spoils(false, 0, 0.5) == HeldRules.Spoils.PILLAGE && LordSiegeRules.spoils(false, 0, 0.81) == HeldRules.Spoils.DEVASTATE);
        check("a cruel one never spares, a kind one never razes", LordSiegeRules.spoils(false, -1, 0) == HeldRules.Spoils.PILLAGE && LordSiegeRules.spoils(false, 1, 0.99) == HeldRules.Spoils.PILLAGE);
        check("an empty garrison draws a lord", LordSiegeRules.leave(0, 20, 20, 20, 1) == 8 && LordSiegeRules.leave(18, 20, 20, 20, 1) < 0.01 && LordSiegeRules.leave(0, 20, 10, 20, 1) == 0);
        check("who shares fairly and keeps some", LordSiegeRules.leaves(0, 20, 20, 20) == 10 && LordSiegeRules.leaves(20, 20, 20, 20) == 0);
        check("and never goes under half of what they should have", LordSiegeRules.leaves(0, 40, 16, 20) == 6 && LordSiegeRules.leaves(0, 40, 10, 20) == 0);
    }

    /** How both sides of an assault use the ways into a city. */
    static void assaultLanes() {
        System.out.println("AssaultLanes");
        AssaultLanes.Lane shut = new AssaultLanes.Lane("shut", 0, false, false, false), ram = new AssaultLanes.Lane("ram", AssaultLanes.RAM, false, true, false), climb = new AssaultLanes.Lane("climb/NORTH", AssaultLanes.CLIMB, true, false, false),
                breach = new AssaultLanes.Lane("breach", AssaultLanes.OPEN, true, false, true);
        check("a large party takes every way in it can use", AssaultLanes.taken(List.of(shut, ram, climb), 26).equals(List.of(ram, climb)));
        check("a small one takes the best", AssaultLanes.taken(List.of(shut, ram), 25).equals(List.of(ram)));
        check("and climbs rather than wait at a shut gate for those who ram", AssaultLanes.taken(List.of(shut, ram, climb), 25).equals(List.of(climb)));
        check("nobody climbs where the wall is broken", AssaultLanes.taken(List.of(shut, ram, climb, breach), 26).equals(List.of(breach, ram)));
        AssaultLanes.Lane gate = new AssaultLanes.Lane("gate", AssaultLanes.OPEN, true, false, false), more = new AssaultLanes.Lane("climb/EAST", 3 * AssaultLanes.CLIMB, true, false, false);
        check("but goes by the gate once that is open", AssaultLanes.taken(List.of(climb, gate), 25).equals(List.of(gate)));
        check("they do beside an open gate, and take three ways at the most", AssaultLanes.taken(List.of(gate, climb), 26).equals(List.of(gate, climb)) && AssaultLanes.taken(List.of(gate, climb, ram, more), 26).equals(List.of(gate, ram, more)));
        check("not even by many climbers where it is broken", AssaultLanes.taken(List.of(more, breach), 26).equals(List.of(breach)));
        AssaultLanes.Lane second = new AssaultLanes.Lane("breach/2", AssaultLanes.OPEN, true, false, true);
        check("with two gaps they go in by nothing else", AssaultLanes.taken(List.of(shut, ram, climb, gate, breach, second), 26).equals(List.of(breach, second)));
        check("none is none", AssaultLanes.taken(List.of(shut), 26).isEmpty());
        check("they wait while something is on its way", !AssaultLanes.goIn(false, false, true));
        check("and go when it is there, when a way is open, or when nothing comes", AssaultLanes.goIn(true, false, true) && AssaultLanes.goIn(false, true, true) && AssaultLanes.goIn(false, false, false));
        check("the next goes where the fewest are", AssaultLanes.fewest(new int[]{3, 1, 1}) == 1);
        check("with every way shut they run at under 60% of the first strength", !AssaultLanes.flee(0.6, 1, 0, 0, 2) && AssaultLanes.flee(0.59, 1, 0, 0, 2));
        check("with one open of two, under 45%", !AssaultLanes.flee(0.45, 1, 0, 1, 2) && AssaultLanes.flee(0.44, 1, 0, 1, 2));
        check("with a group inside by each, never", !AssaultLanes.flee(0.01, 1, 2, 2, 2));
        check("and not without a way in or a start", !AssaultLanes.flee(0.01, 1, 0, 0, 0) && !AssaultLanes.flee(0.01, 0, 0, 0, 2));
        check("a way in is lost to four with four more behind and fewer than four there", AssaultLanes.stand(true, true, 8, 4, 3, false) == AssaultLanes.Stand.LOST && AssaultLanes.stand(true, true, 8, 4, 4, false) == AssaultLanes.Stand.FULL && AssaultLanes.stand(true, true, 7, 4, 3, false) == AssaultLanes.Stand.FULL);
        check("quiet, empty and in force", AssaultLanes.stand(true, true, 7, 0, 0, false) == AssaultLanes.Stand.TOKEN && AssaultLanes.stand(false, false, 9, 0, 0, false) == AssaultLanes.Stand.UNUSED && AssaultLanes.stand(false, true, 8, 0, 0, false) == AssaultLanes.Stand.FULL);
        check("and stays lost until four stand there again", AssaultLanes.stand(true, true, 0, 0, 3, true) == AssaultLanes.Stand.LOST && AssaultLanes.stand(true, true, 0, 0, 4, true) == AssaultLanes.Stand.TOKEN);
        List<AssaultLanes.Lane> three = List.of(ram, climb, breach);
        int[] share = AssaultLanes.share(20, three, List.of(AssaultLanes.Stand.FULL, AssaultLanes.Stand.TOKEN, AssaultLanes.Stand.FULL));
        check("four for the quiet one and the rest by worth: " + java.util.Arrays.toString(share), java.util.Arrays.equals(share, new int[]{5, 4, 11}));
        int[] few = AssaultLanes.share(8, three, List.of(AssaultLanes.Stand.FULL, AssaultLanes.Stand.TOKEN, AssaultLanes.Stand.FULL));
        check("few defenders spare less for it: " + java.util.Arrays.toString(few), few[1] <= 1 && few[0] + few[1] + few[2] == 8);
        check("with nobody pressing, a few stand where somebody may come and the rest by every gate", java.util.Arrays.equals(AssaultLanes.share(24, three, List.of(AssaultLanes.Stand.UNUSED, AssaultLanes.Stand.TOKEN, AssaultLanes.Stand.UNUSED)), new int[]{7, 11, 6}));
        check("one moves when more than a fifth are wrong", AssaultLanes.move(new int[]{8, 2}, new int[]{5, 5}).filter(m -> m[0] == 0 && m[1] == 1).isPresent() && AssaultLanes.move(new int[]{7, 3}, new int[]{5, 5}).isEmpty());
        check("archers come down when those on foot are under a third", AssaultLanes.comeDown(3, 7) && !AssaultLanes.comeDown(4, 8) && !AssaultLanes.comeDown(0, 0));
    }

    /** How an assault ends, and that nothing leaves it standing for ever. */
    static void assaultEnd() {
        System.out.println("AssaultEnd");
        check("a small fight has everybody in the world", java.util.Arrays.equals(AssaultEnd.places(30, 40), new int[]{30, 40}));
        check("a hundred places go by size", java.util.Arrays.equals(AssaultEnd.places(170, 170), new int[]{50, 50}) && java.util.Arrays.equals(AssaultEnd.places(40, 80), new int[]{33, 67}));
        check("three quarters at most, and none stay empty", java.util.Arrays.equals(AssaultEnd.places(30, 220), new int[]{25, 75}) && java.util.Arrays.equals(AssaultEnd.places(7, 220), new int[]{7, 93}) && java.util.Arrays.equals(AssaultEnd.places(200, 10), new int[]{90, 10}));
        check("a sixth of those who wait step in, as far as there is room", AssaultEnd.stepIn(60, 30) == 10 && AssaultEnd.stepIn(60, 3) == 3 && AssaultEnd.stepIn(2, 5) == 1 && AssaultEnd.stepIn(0, 5) == 0);
        check("a tenth has to have run for the hall, four at least and twenty at most", AssaultEnd.hallNeeds(12) == 4 && AssaultEnd.hallNeeds(75) == 8 && AssaultEnd.hallNeeds(600) == 20);
        check("sixteen against eleven at the most in it", AssaultEnd.hallDefends(40) == 16 && AssaultEnd.hallAttacks(16) == 11 && AssaultEnd.hallAttacks(5) == 4 && AssaultEnd.hallAttacks(1) == 1);
        AssaultEnd.End none = AssaultEnd.End.NONE;
        check("it goes on while one stands, waits or still runs", AssaultEnd.walls(1, 0, 0, 0, 60, 9, 1, 0, 0) == none && AssaultEnd.walls(0, 1, 0, 0, 60, 9, 1, 0, 0) == none && AssaultEnd.walls(0, 0, 1, 20, 60, 9, 1, 0, 0) == none);
        check("then the city falls, or its hall is fought for", AssaultEnd.walls(0, 0, 0, 5, 60, 9, 1, 0, 0) == AssaultEnd.End.TAKEN && AssaultEnd.walls(0, 0, 0, 6, 60, 9, 1, 0, 0) == AssaultEnd.End.HALL);
        check("a player alone may go on", AssaultEnd.walls(5, 0, 0, 0, 60, 0, 1, 0, 0) == none && AssaultEnd.walls(5, 0, 0, 0, 60, 0, 0, AssaultEnd.LOST, 0) == AssaultEnd.End.LOST);
        check("nobody of the town near, or nobody falling, calls it off", AssaultEnd.walls(5, 0, 0, 0, 60, 9, 0, AssaultEnd.LEFT, 0) == AssaultEnd.End.CALLED_OFF && AssaultEnd.walls(5, 0, 0, 0, 60, 9, 1, 0, AssaultEnd.QUIET) == AssaultEnd.End.CALLED_OFF);
        check("the hall is won, lost, or lost by waiting", AssaultEnd.hall(0, 3, 0) == AssaultEnd.End.TAKEN && AssaultEnd.hall(2, 0, 0) == AssaultEnd.End.LOST && AssaultEnd.hall(2, 3, AssaultEnd.HALL_QUIET) == AssaultEnd.End.LOST && AssaultEnd.hall(2, 3, 0) == none);
        check("hunger takes a garrison's heart", AssaultEnd.morale(0) == 50 && AssaultEnd.morale(3) == 20 && AssaultEnd.morale(9) == 0);
        // Fought out by numbers alone: who stands strikes, and one in twelve blows fells.
        for (int[] of : new int[][]{{12, 30}, {60, 40}, {60, 90}, {200, 170}}) {
            double ran = 0, down = 0, first = 0;
            for (int seed = 0; seed < 40; seed++) {
                int[] r = fought(of[0], of[1], seed);
                ran += r[0] / 40.0;
                down += r[1] / 40.0;
                first += r[2] / 40.0;
            }
            System.out.printf("  %d behind the wall against %d: %.1f ran and %.1f fell of the defenders, the first ran after %.0f%% were gone%n", of[0], of[1], ran, down, 100 * first / of[0]);
            check("nobody runs at the first fall, and some do before the end: " + of[0] + " against " + of[1], first >= 0.2 * of[0] && ran < 0.7 * of[0] && (of[1] < of[0] || ran > 0.03 * of[0]));
        }
    }

    /** One assault: how many defenders ran, how many fell, and how many had fallen before the first ran (all of them if none did). */
    static int[] fought(int defend, int attack, int seed) {
        return fought(defend, attack, seed, dev.primordia.core.battle.Breed.NONE, dev.primordia.core.battle.Breed.NONE);
    }

    private static dev.primordia.core.battle.Breed holds(dev.primordia.core.people.WayOfLife way) {
        return new dev.primordia.core.battle.Breed(way, dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL, false, false, false);
    }

    /** The same numbers fought out by each people, on the walls and before them. */
    static void assaultHearts() {
        var none = dev.primordia.core.battle.Breed.NONE;
        for (var way : dev.primordia.core.people.WayOfLife.values()) {
            double ran = 0, won = 0, off = 0, took = 0;
            for (int seed = 0; seed < 60; seed++) {
                int[] in = fought(60, 75, seed, holds(way), none), out = fought(60, 75, seed, none, holds(way));
                ran += in[0] / 60.0;
                won += in[3] / 60.0;
                off += out[4] / 60.0;
                took += 1.0 / 60 * (1 - out[3]);
            }
            System.out.printf("  %s: 60 on the walls, %.1f run and they hold %.0f%%; 75 before them, %.1f run and they take it %.0f%%%n", way, ran, 100 * won, off, 100 * took);
            check("a herd at home and a tank never run from the walls, and the others may: " + way, (way == dev.primordia.core.people.WayOfLife.HERD || way == dev.primordia.core.people.WayOfLife.TANK) == (ran == 0));
            check("before a wall only a tank never runs: " + way, (way == dev.primordia.core.people.WayOfLife.TANK) == (off == 0));
        }
        var tank = new dev.primordia.core.battle.Nerves(1, 8, 8, 8, 8);
        var one = tank.join(new java.util.UUID(1, 0), true, 1, false, 50, holds(dev.primordia.core.people.WayOfLife.TANK));
        for (int i = 1; i < 8; i++) tank.join(new java.util.UUID(1, i), true, 1, false, 50);
        check("a tank comes with its heart whole", !one.worn());
        for (int i = 1; i < 8; i++) tank.fell(new java.util.UUID(1, i), null, false);
        tank.second();
        check("and is worn down when its friends are gone, but stays", one.worn() && !one.runs());
    }

    private static int[] fought(int defend, int attack, int seed, dev.primordia.core.battle.Breed walls, dev.primordia.core.battle.Breed camp) {
        var luck = new java.util.SplittableRandom(seed);
        var nerves = new dev.primordia.core.battle.Nerves(seed, attack, attack, defend, defend);
        List<java.util.UUID> a = new java.util.ArrayList<>(), d = new java.util.ArrayList<>();
        for (int i = 0; i < attack; i++) a.add(new java.util.UUID(1, i));
        for (int i = 0; i < defend; i++) d.add(new java.util.UUID(2, i));
        for (var id : a) nerves.join(id, true, 1 + luck.nextInt(3), false, 50, camp);
        for (var id : d) nerves.join(id, false, 1 + luck.nextInt(3), false, 50, walls);
        for (var id : a) nerves.at(id, "way" + id.getLeastSignificantBits() % 3, 0, 0, 1000 * (id.getLeastSignificantBits() % 3) + id.getLeastSignificantBits());
        for (var id : d) nerves.at(id, "way" + id.getLeastSignificantBits() % 3, 0, 0, 1000 * (id.getLeastSignificantBits() % 3) + id.getLeastSignificantBits());
        for (var id : a) nerves.under(id, true, false, false);
        for (var id : d) nerves.under(id, true, false, false);
        int ran = 0, fell = 0, first = -1, left = 0;
        for (int t = 0; t < 5000 && !a.isEmpty() && !d.isEmpty(); t++) {
            int by = Math.min(20, a.size()), back = Math.min(20, d.size());
            for (int i = 0; i < by && !d.isEmpty(); i++) if (strikes(nerves, a, luck)) {
                nerves.fell(d.remove(luck.nextInt(d.size())), a.get(luck.nextInt(a.size())), false);
                fell++;
            }
            for (int i = 0; i < back && !a.isEmpty() && !d.isEmpty(); i++) if (strikes(nerves, d, luck)) nerves.fell(a.remove(luck.nextInt(a.size())), d.get(luck.nextInt(d.size())), false);
            for (var s : nerves.second()) {
                (s.attacks ? a : d).remove(s.id);
                nerves.left(s.id);
                if (s.attacks) {
                    left++;
                    continue;
                }
                ran++;
                if (first < 0) first = fell;
            }
        }
        return new int[]{ran, fell, first < 0 ? defend : first, d.isEmpty() ? 0 : 1, left};
    }

    /** One blow in 24 fells, and fewer of a worn tank's. */
    private static boolean strikes(dev.primordia.core.battle.Nerves nerves, List<java.util.UUID> by, java.util.SplittableRandom luck) {
        return luck.nextInt(24) == 0 && (!nerves.of(by.get(luck.nextInt(by.size()))).worn() || luck.nextDouble() < 0.65);
    }

    static void assaultRules() {
        check("the town's own signal opens a siege on a city nobody holds, and only that", AssaultRules.applies(false, false)
                && !AssaultRules.applies(true, false) && !AssaultRules.applies(false, true) && !AssaultRules.applies(true, true));
        check("with an engine ready there is no wait; on foot the camp stands 2 minutes first", AssaultRules.wait(1, 0) == 0
                && AssaultRules.wait(0, 0) == 2400 && AssaultRules.wait(0, 1400) == 1000 && AssaultRules.wait(0, 5000) == 0);
        check("with enough who climb or ram it is 1 minute", AssaultRules.wait(0, true, 0) == 1200 && AssaultRules.wait(0, true, 1200) == 0 && AssaultRules.wait(1, true, 0) == 0);
        check("a charge takes 16, more at a better level, half as much again of a heavy body with horns", near(AssaultRules.charge(1, false), 16) && AssaultRules.charge(2, false) > 16 && AssaultRules.charge(3, false) > AssaultRules.charge(2, false) && near(AssaultRules.charge(1, true), 24) && AssaultRules.charge(0, true) == 0);
        check("one climbs 2 blocks a second, a heavy one slower", near(AssaultRules.climbs(1, false), 2) && near(AssaultRules.climbs(3, false), 3) && near(AssaultRules.climbs(1, true), 1.2) && AssaultRules.climbs(0, false) == 0);
        check("at one place, one more for every 8, and four at the most", AssaultRules.climbs(0) == 0 && AssaultRules.climbs(1) == 1 && AssaultRules.climbs(8) == 2 && AssaultRules.climbs(100) == 4);
        check("a hit sets a build back a quarter of its time, never past the whole of it", AssaultRules.struck(1000, 200, 3600) == 1900 && AssaultRules.struck(3700, 200, 3600) == 3800);
        check("a build grows from nothing to done", AssaultRules.built(3600, 0, 3600) == 0 && AssaultRules.built(3600, 1800, 3600) == 0.5 && AssaultRules.built(3600, 9000, 3600) == 1);

        check("a palisade gate has 200, a stone one 400", AssaultRules.gateHealth(false) == 200 && AssaultRules.gateHealth(true) == 400);
        double gate = 0;
        int blows = 0;
        for (int t = 0; gate < 1; t += 20) for (int i = 0; i < AssaultRules.ramBlows(t, t + 20); i++) {
            gate = AssaultRules.struckGate(gate, false, SiegeTuning.now().ramBlow());
            blows++;
        }
        check("ten blows of a ram bring a palisade gate down: " + blows, blows == 10 && gate == 1);
        check("one blow every 2 seconds", AssaultRules.ramBlows(0, 20) == 0 && AssaultRules.ramBlows(20, 40) == 1 && AssaultRules.ramBlows(0, 400) == 10);
        check("a gate takes a quarter of a besieger's blow", AssaultRules.onGate(8) == 2);
        check("a gate that still stands never reads 0", AssaultRules.gateLeft(0.9999, true) == 1 && AssaultRules.gateLeft(1, true) == 0 && AssaultRules.gateLeft(0.4, true) == 240);
        check("an old gate meter is the same share of its health", AssaultRules.gateLeft(0.25, false) == 150 && AssaultRules.gateLeft(0.25, true) == 300);

        int r = dev.primordia.core.civ.CityGrid.WALL;
        check("the plain wall can be climbed on any side", AssaultRules.climbAt(12, -r - 2, r, true).isEmpty() && AssaultRules.climbAt(r + 2, -28, r, false).isEmpty()
                && AssaultRules.climbAt(-r - 2, 30, r, true).isEmpty());
        check("not inside it, on it or out in the field", AssaultRules.climbAt(12, -r + 1, r, true).orElse(null) == AssaultRules.NoClimb.NOT_THE_WALL
                && AssaultRules.climbAt(12, -r, r, true).orElse(null) == AssaultRules.NoClimb.NOT_THE_WALL && AssaultRules.climbAt(12, -r - 9, r, true).orElse(null) == AssaultRules.NoClimb.NOT_THE_WALL);
        check("not at a gate, nor a corner, nor a stone wall's towers", AssaultRules.climbAt(3, r + 2, r, false).orElse(null) == AssaultRules.NoClimb.GATE
                && AssaultRules.climbAt(r - 1, r + 2, r, false).orElse(null) == AssaultRules.NoClimb.TOWER && AssaultRules.climbAt(-20, r + 2, r, true).orElse(null) == AssaultRules.NoClimb.TOWER
                && AssaultRules.climbAt(-20, r + 2, r, false).isEmpty());
        int push = 0;
        for (int i = 0; i < 5; i++) push = AssaultRules.push(push, true, false, 20);
        check("a guard throws a climber down in 6 seconds", !AssaultRules.pushedOff(push) && AssaultRules.pushedOff(AssaultRules.push(push, true, false, 20)));
        check("somebody at the top stops it, and so does the guard's going", AssaultRules.push(push, true, true, 20) == 0 && AssaultRules.push(push, false, false, 20) == 0);

        // A raid at dawn: strength decides, and an easy one brings twice the loot.
        check("a raid is won by a garrison as strong as theirs", DawnRaidRules.odds(5, 5) == DawnRaidRules.Odds.WINS && DawnRaidRules.odds(4.9, 5) == DawnRaidRules.Odds.BEATEN
                && DawnRaidRules.odds(10, 5) == DawnRaidRules.Odds.EASILY && DawnRaidRules.odds(1, 0) == DawnRaidRules.Odds.EASILY && DawnRaidRules.odds(0, 0) == DawnRaidRules.Odds.BEATEN);
        check("half of the guards fall in a raid they lose, and at most a quarter in one they beat off", DawnRaidRules.falls(5, 5, 9) == 5 && DawnRaidRules.falls(4, 8, 16) == 2 && DawnRaidRules.falls(0, 5, 9) == 0 && DawnRaidRules.falls(3, 1, 0) == 0);

        // A city that was taken: its garrison is the holder's, for what they may cost.
        check("a held city may cost 200 a level until its town says otherwise", HeldRules.limit(3, -1) == 600 && HeldRules.limit(3, 50) == 50 && HeldRules.limit(0, -1) == 200);
        check("the limit goes in steps of 50", HeldRules.stepped(200, true) == 250 && HeldRules.stepped(200, false) == 150 && HeldRules.stepped(210, false) == 200 && HeldRules.stepped(210, true) == 250
                && HeldRules.stepped(0, false) == 0 && HeldRules.covering(201) == 250 && HeldRules.covering(200) == 200);
        check("a governor hires as many as the limit still pays: " + HeldRules.hires(9, 90, 120), HeldRules.hires(9, 90, 120) == 6 && HeldRules.hires(1, 0, 100) == 1 && HeldRules.hires(9, 120, 100) == 0);
        check("one troop for every 6 citizens keeps a city quiet", HeldRules.needs(24) == 4 && HeldRules.needs(25) == 5 && HeldRules.needs(0) == 0);
        RivalCity seized = city(4, RivalTrait.MERCHANT);
        var housed = dev.primordia.core.civ.rival.Garrisons.home(seized);
        var again = seized.withGarrison(dev.primordia.core.civ.rival.Garrisons.of(seized, housed, 1));
        check("a garrison goes into one roster and back into squads of 8", housed.size() == seized.roster().size() && again.roster().size() == seized.roster().size() && again.roster().garrison().stream().allMatch(x -> x.size() <= 8)
                && again.roster().garrison().stream().map(dev.primordia.core.civ.war.Squad::id).distinct().count() == again.roster().garrison().size());
        var some = housed.stacks().get(0);
        var taken = PartyDraft.of(Roster.NONE, housed).with(new PartyDraft.Step(PartyDraft.What.CAPTURE, false, some.species(), PartyDraft.kind(some), "", 2), 1);
        check("beaten troops become captives of the party", taken.held().size() == 2 && taken.other().size() == housed.size() - 2 && taken.theirs(housed, some.species(), PartyDraft.kind(some)) == some.size() - 2);
        var staying = CityStanding.fresh(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), 3).won(new CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 3, false, true), RivalCityRules.REBEL_BELOW);
        check("only a city taken by force is ever ready to rebel", RivalCityRules.ready(RivalCityRules.onlineDay(staying, 4, false, false))
                && !RivalCityRules.ready(staying.withLoyalty(1).withHeld(java.util.Optional.of(new CityStanding.Held(HeldKind.PARTNER, 3, false, true)))));

        // The camp: a catapult wears down the walls and the gate, a city that is shut in eats what it has, and its garrison may come out.
        double walls = 0;
        int stones = 0;
        for (; walls < 1; stones++) walls = dev.primordia.core.civ.war.BlockadeRules.struckWalls(walls, true);
        check("a catapult needs 20 stones for a stone wall, one a minute", stones == 20 && dev.primordia.core.civ.war.BlockadeRules.stones(0, 20 * 60 * 20) == 20 && dev.primordia.core.civ.war.BlockadeRules.stones(1180, 1200) == 1 && dev.primordia.core.civ.war.BlockadeRules.stones(1200, 1220) == 0);
        check("a worn wall mends 4% a day", BlockadeRules.mended(1, 0) == 1 && Math.abs(BlockadeRules.mended(1, 10) - 0.6) < 1e-9 && BlockadeRules.mended(0.1, 3) == 0);
        for (SiegeRules.Gate by : SiegeRules.Gate.values()) for (int side : new int[]{-1, 1}) for (boolean stone : new boolean[]{false, true}) for (int k = -AssaultRules.BREACH_HALF; k <= AssaultRules.BREACH_HALF; k++) {
            int[] o = AssaultRules.breach(by, 38, side);
            int x = o[0] + (by.dx == 0 ? k : by.dx), z = o[1] + (by.dz == 0 ? k : by.dz);
            check("a breach is in a plain stretch of the wall", AssaultRules.climbAt(x, z, 38, stone).isEmpty());
        }
        for (int out = -1; out < 10; out++) check("anybody can walk over a breach's rubble", Math.abs(AssaultRules.rubble(out, 0) - AssaultRules.rubble(out + 1, 0)) <= 1);
        check("four times the troops build twice as fast, and one alone at half the pace", AssaultRules.pace(40) == 1 && AssaultRules.pace(160) == 2 && AssaultRules.pace(1) == 0.5 && AssaultRules.pace(0) == 0.5);
        check("a camp shuts a city in when somebody is there half of the day", dev.primordia.core.civ.war.BlockadeRules.shutIn(12000, 24000) && !dev.primordia.core.civ.war.BlockadeRules.shutIn(11000, 24000) && !dev.primordia.core.civ.war.BlockadeRules.shutIn(0, 0));
        RivalCity shut = city(2, RivalTrait.MERCHANT).withLastDay(10), waits = RivalCityRules.catchUp(shut, 20, true), lives = RivalCityRules.catchUp(shut, 20);
        check("nothing comes into a city that is shut in, and it builds nothing", waits.amount(Resource.FOOD) == 0 && waits.citizens() == shut.citizens() && waits.buildings().equals(shut.buildings())
                && waits.amount(Resource.MATERIALS) == shut.amount(Resource.MATERIALS) && lives.amount(Resource.FOOD) > 0);
        java.util.function.IntFunction<List<Integer>> holds = level -> java.util.stream.LongStream.of(0, 500, 1000).mapToObj(food -> dev.primordia.core.civ.war.BlockadeRules.store(
                city(level, RivalTrait.MERCHANT).withStock(Stockpile.EMPTY.add(Resource.FOOD, food)))).toList();
        check("a village has food for 4 days as a siege begins, and a great city for 4 to 8: " + holds.apply(5), holds.apply(1).equals(List.of(4, 4, 4)) && holds.apply(5).equals(List.of(4, 6, 8)));
        larders();
        check("with its store empty a tenth of a garrison falls out each dawn", BlockadeRules.fallOut(30) == 3 && BlockadeRules.fallOut(4) == 1 && BlockadeRules.fallOut(0) == 0);
        RivalCity weak = shut.mustered();
        int fit = weak.guards(10);
        weak = weak.withHurt(2, 10 + BlockadeRules.LAID_LOW, 10);
        check("hunger lays troops low until there is food: " + fit, weak.guards(15) == fit - 2 && weak.fed(12).guards(12) == fit);
        check("nobody mends without food", shut.mustered().withHurt(2, 12, 10).guards(12) == fit && shut.mustered().withHurt(2, 12, 10).starving(40, 11).guards(12) == fit - 2);
        check("a garrison comes out when it is more than twice as strong as the camp, whatever else", BlockadeRules.sally(12, 25, 12, false) && !BlockadeRules.sally(12, 24, 12, false) && !BlockadeRules.sally(0, 25, 12, false));
        check("half as strong again is enough while friends fight the camp", BlockadeRules.sally(12, 19, 12, true) && !BlockadeRules.sally(12, 18, 12, true));
        check("the outlook goes from hopeless to easy", dev.primordia.core.civ.war.BlockadeRules.outlook(1, 30) == 0 && dev.primordia.core.civ.war.BlockadeRules.outlook(20, 20) == 2 && dev.primordia.core.civ.war.BlockadeRules.outlook(90, 20) == 4);
        check("a large body's blows count half as much again on a captain", AssaultRules.onCaptain(4, 2.6) == 6 && AssaultRules.onCaptain(4, 1.8) == 4);

        var problems = new java.util.ArrayList<String>();
        var t = SiegeTuning.read(java.util.Map.of("ram_blow", 30.0, "nonsense", 1.0), problems);
        check("a pack's siege numbers are read by name", t.ramBlow() == 30 && t.gateStone() == SiegeTuning.USUAL.gateStone() && problems.size() == 1);
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("sieges");
            var section = new java.util.HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            problems.clear();
            check("the mod's own file says the usual siege numbers", SiegeTuning.read(section, problems).equals(SiegeTuning.USUAL) && problems.isEmpty()
                    && section.size() == SiegeTuning.class.getRecordComponents().length);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void tradeRank() {
        check("a trade rank comes with every 75 points of Trading", TradeRank.of(0) == 0 && TradeRank.of(74.9) == 0 && TradeRank.of(75) == 1 && TradeRank.of(299) == 3 && TradeRank.of(300) == 4);
        TradeRank.Lot lot = TradeRank.Lot.NONE.with(2, 100).with(2, 200);
        TradeRank.Sale some = TradeRank.sell(lot, 2, 250), more = TradeRank.sell(lot, 6, 1_200);
        check("profit is what goods bring over what was paid for them", some.profit() == 100 && some.left().equals(new TradeRank.Lot(2, 150)));
        check("goods from home count for a sixth, once those that were bought are gone", Math.abs(more.profit() - (800 - 300 + 400 / 6.0)) < 1e-9 && more.left().equals(TradeRank.Lot.NONE));
        check("a sale at a loss is one", TradeRank.sell(lot, 4, 200).profit() == -100 && TradeRank.sell(lot, 0, 0).left().equals(lot));
        check("a hero's talent adds an eighth at most", TradeRank.better(0) == 0 && TradeRank.better(0.1) == 0.1 && TradeRank.better(0.5) == TradeRank.MOST);
        check("each point of Trading lowers the keeper's cut, from 6% to 3.75%", TradeRank.cut(0.06, 0) == 0.06 && Math.abs(TradeRank.cut(0.06, 150) - 0.0461538) < 1e-6 && Math.abs(TradeRank.cut(0.06, 300) - 0.0375) < 1e-9);
    }

    static void workshops() {
        var kind = dev.primordia.core.civ.rival.WorkshopRules.Kind.LEATHER;
        check("a workshop costs its tools, four times what the city is worth and its capital", WorkshopRules.price(kind, 2) == 200 + 1_600 + 400 && WorkshopRules.price(WorkshopRules.Kind.IRON, 4) == 1_000 + 3_200 + 400);
        check("and brings back less than it cost", WorkshopRules.sells(kind, 2, 2_000) == 1_200 && WorkshopRules.sells(kind, 2, -5) == 200);
        check("each trade rank allows one more", WorkshopRules.most(0) == 1 && WorkshopRules.most(4) == 5);
        java.util.function.BiFunction<String, Double, CityGoods.Good> good = (item, stock) -> new CityGoods.Good(item, stock, stock, 6, 100, 0.06);
        CityGoods.Good much = good.apply(kind.from, 12.0), little = good.apply(kind.to, 3.0);
        var day = WorkshopRules.day(much, little, 100, 150, 0, 2_000, 5_000);
        check("it makes two crates of one on a usual day", day.tries() == 2 && day.left() == 0 && day.stop() == WorkshopRules.Stop.NONE && day.got() > day.paid());
        check("the second try pays more and brings less", day.got() < 2 * WorkshopRules.day(much, little, 100, 150, 0, 2_000, 5_000).got() && day.paid() > 0);
        check("a try kept from the day before is made up", WorkshopRules.day(much, little, 100, 150, 1, 2_000, 5_000).tries() == 3 && WorkshopRules.day(much, little, 100, 150, 9, 2_000, 5_000).tries() == 3);
        var dry = WorkshopRules.day(new CityGoods.Good(kind.from, 0.5, 12, 6, 100, 0.06), little, 100, 150, 0, 2_000, 5_000);
        check("it stops when the market has nothing left to use", dry.tries() == 1 && dry.left() == 0 && dry.stop() == WorkshopRules.Stop.NOTHING_TO_USE);
        check("a failed first try leaves the second for the next day", WorkshopRules.day(good.apply(kind.from, 0.0), little, 100, 150, 0, 2_000, 5_000).left() == 1);
        check("when what it makes is too cheap", WorkshopRules.day(good.apply(kind.from, 1.5), good.apply(kind.to, 60.0), 100, 150, 0, 2_000, 5_000).stop() == WorkshopRules.Stop.TOO_CHEAP);
        check("when the keeper can't pay", WorkshopRules.day(much, little, 100, 150, 0, 2_000, 10).stop() == WorkshopRules.Stop.EMPTY_PURSE);
        check("and when it can't pay itself", WorkshopRules.day(much, little, 100, 150, 0, 1, 5_000).stop() == WorkshopRules.Stop.NO_MONEY);
        check("a fifth of what it has over its capital goes to its owner", WorkshopRules.pays(1_900) == 0 && WorkshopRules.pays(2_100) == 20);
        for (WorkshopRules.Kind k : WorkshopRules.Kind.values()) check(k + " uses and makes goods that cities trade", RivalCityRules.GOODS.contains(k.from) && RivalCityRules.GOODS.contains(k.to));
    }

    static void squads() {
        var home = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, java.util.UUID.randomUUID());
        Squad s = Squad.levies(java.util.UUID.randomUUID(), 8, java.util.UUID.randomUUID(), home);
        check("eight Levies fight like five Guards, for 40 a day", Math.abs(SquadRules.strength(s, 0) - 4.8) < 1e-9 && SquadRules.wage(s) == 40);
        Troop shell = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty() && t.next().size() == 1 && t.next().get(0).next().size() > 1).findFirst().orElseThrow(), plate = shell.next().get(0);
        check("Levies are what their body makes them, once it is worked out", s.troop().isEmpty() && s.withTroop(shell).troop().orElseThrow() == shell && s.withTroop(plate).rank() == Squad.Rank.GUARD);
        s = s.withTroop(shell);
        check("a day of drill readies two of eight, three days all of them", SquadRules.raises(SquadRules.drilled(s, 8, 1)) == 2 && SquadRules.raises(SquadRules.drilled(SquadRules.drilled(s, 8, 2), 8, 1)) == 8);
        check("what each rank takes", java.util.Arrays.stream(Squad.Rank.values()).map(Squad.Rank::lesson).toList().equals(List.of(300, 550, 900, 1300, 1700, 0)));
        check("felling a fresh one of their own tier teaches Levies 108, Veterans 259, Champions 541", Math.round(SquadRules.lesson(1, 1, 1, true)) == 108 && Math.round(SquadRules.lesson(3, 3, 1, true)) == 259
                && Math.round(SquadRules.lesson(5, 5, 1, true)) == 541 && Math.abs(SquadRules.lesson(1, 1, 0.5, false) * 4 - SquadRules.lesson(1, 1, 1, true)) < 1e-9);
        check("a fight nobody saw teaches nine tenths, for no more than the town could fell", Math.abs(SquadRules.lessonUnseen(1, 4, 20) - 0.9 * 8 * SquadRules.lesson(1, 1, 1, true)) < 1e-9);
        check("nobody goes up by itself", SquadRules.learnt(s, 9999).rank() == Squad.Rank.LEVY);
        Squad g = new Squad(s.id(), Squad.Rank.GUARD, java.util.Optional.of(plate), 8, List.of(), s.species(), home, 100, 0);
        check("drill teaches Guards a little, and only those who are fit", SquadRules.drilled(g, 8, 1).xp() == 340 && SquadRules.drilled(g, 0, 9).equals(g));
        Squad v = g.withTroop(plate.next().get(1));
        check("Veterans are worth twelve Guards and cost 100 a day", v.rank() == Squad.Rank.VETERAN && SquadRules.strength(v, 0) == 12 && SquadRules.wage(v) == 100 && SquadRules.drilled(new Squad(v.id(), Squad.Rank.ELITE, v.troop(), 8, List.of(), v.species(), v.home(), 0, 0), 8, 9).xp() == 0);
        check("health and damage together make a rank's strength", Math.abs(Squad.Rank.VETERAN.body() * Squad.Rank.VETERAN.body() - 1.5) < 1e-9 && Squad.Rank.GUARD.body() == 1);
        check("an upgrade costs half of what the better troop does more", java.util.Arrays.stream(Squad.Rank.values()).map(SquadRules::cost).toList().equals(List.of(0.0, 18.75, 31.25, 62.5, 125.0, 125.0)));
        check("wages rise by Bannerlord's steps, the best 8.5 times a Levy's", java.util.Arrays.stream(Squad.Rank.values()).map(SquadRules::wage).toList().equals(List.of(5.0, 7.5, 12.5, 20.0, 30.0, 42.5)));
        check("a town with one Works by one House can pay eight Levies and keep half its income", SquadRules.wage(s) * 2 <= dev.primordia.core.civ.IncomeTuning.now().worksLink()
                && 8 * SquadTuning.now().price(1) <= dev.primordia.core.civ.IncomeTuning.now().start());
        check("beating the weak teaches a quarter", SquadRules.worth(10, 5) == 1 && SquadRules.worth(10, 4) == 0.25);

        var dead = RosterRules.dead(List.of(10000, 10000, 0), List.of(1, 6, 3), true, new java.util.Random(3));
        var unseen = RosterRules.dead(List.of(10000, 10000, 0), List.of(1, 6, 3), false, new java.util.Random(3));
        check("89 of 100 fallen Levies die and 62 Paragons, 80 and 56 where nobody sees: " + dead + unseen, Math.abs(dead.get(0) - 8929) < 150 && Math.abs(dead.get(1) - 6173) < 150 && dead.get(2) == 0
                && Math.abs(unseen.get(0) - 8036) < 150 && Math.abs(unseen.get(1) - 5556) < 150);
        Squad h = SquadRules.after(g, 5, 1, 10, false);
        check("one of five fallen is gone, four are hurt for 2 days", h.size() == 7 && h.fit(10) == 3 && h.fit(11) == 3 && h.fit(12) == 7);
        check("a healer has them back in 1", SquadRules.after(g, 5, 1, 10, true).fit(11) == 7);
        check("the hurt can't fall again", SquadRules.after(h, 99, 0, 10, false).fit(10) == 0 && SquadRules.after(h, 99, 0, 10, false).size() == 7);
        check("a new day forgets who is well", SquadRules.healed(h, 12).hurt().isEmpty() && SquadRules.healed(h, 11).equals(h));
        check("militia follow citizens and Order", SquadRules.militia(40, 50) == 4 && SquadRules.militia(130, 50) == 13 && SquadRules.militia(130, 100) == 26 && SquadRules.militia(130, 0) == 0);
        check("no saved name is refused", Squad.Rank.byId("nonsense") == Squad.Rank.LEVY && Squad.Rank.byId("VETERAN") == Squad.Rank.VETERAN);

        rosters();
        troops();
        var problems = new java.util.ArrayList<String>();
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("squads");
            var section = new java.util.HashMap<String, Double>();
            o.entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            check("the mod's own file says the usual squad numbers", SquadTuning.read(section, problems).equals(SquadTuning.USUAL) && problems.isEmpty()
                    && section.size() == SquadTuning.class.getRecordComponents().length);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void troops() {
        java.util.Set<Integer> marks = new java.util.HashSet<>();
        for (Troop t : Troop.all()) {
            check(t.id() + " is found by its id and its place", Troop.byId(t.id()).orElseThrow() == t && Troop.at(t.index()).orElseThrow() == t);
            check(t.id() + ": only a line's first troop is of tier I, or II for those born to it", t.first() == (t.tier() == (t.elite() ? 2 : 1)));
            check(t.id() + " grows parts that are drawn", t.parts().keySet().stream().allMatch(p -> dev.primordia.core.look.TroopParts.STYLES.stream().allMatch(s ->
                    CivTests.class.getResource("/assets/primordia/parts/" + dev.primordia.core.look.TroopParts.id(p, s).substring(10) + "/geo.json") != null)));
            check(t.id() + " is like parts there are", t.like().stream().allMatch(p -> RealParts.PARTS.get("primordia:" + p).isPresent()));
            check(t.id() + ": what of its body differs has a name the look knows", java.util.Set.of("head", "eyes", "radii", "front", "rear", "spine", "legs", "thick", "colour", "droop", "level").containsAll(t.build().keySet()));
            check(t.id() + " wears parts there are", t.gains().stream().allMatch(p -> RealParts.PARTS.get("primordia:" + p).isPresent()));
            check(t.id() + " takes bodies by parts there are", t.body().stream().flatMap(b -> b.parts().stream()).allMatch(p -> RealParts.PARTS.get("primordia:" + p).isPresent()));
            check(t.id() + " has a name", LANG.contains("\"primordia.ui.troop." + t.id() + "\""));
            int m = dev.primordia.core.anim.SquadMarks.of(0xB5473C, true, t);
            check(t.id() + "'s marks say who it is", marks.add(m) && dev.primordia.core.anim.SquadMarks.troop(m).orElseThrow() == t && (dev.primordia.core.anim.SquadMarks.rgb(m) & 0xF8F8F8) == 0xB04038);
        }
        check("a plain citizen's marks are no troop's", dev.primordia.core.anim.SquadMarks.troop(dev.primordia.core.anim.SquadMarks.PLAIN).isEmpty() && dev.primordia.core.anim.SquadMarks.troop(0).isEmpty());
        for (Troop t : Troop.all()) for (int[] at : new int[][]{{7, 2, 1}, {21, 2, 2}, {82, 0, 1}}) {
            var look = dev.primordia.core.look.TroopLook.of(RealParts.species(at[0], at[1], at[2]), t, RealParts.PARTS);
            var g = look.genome();
            if (!look.body().worn().keySet().stream().allMatch(id -> g.parts().stream().anyMatch(x -> x.partId().equals(id))) || look.body().worn().size() != t.parts().size()) check(t.id() + " wears the parts of its line", false);
            if (g.parts().stream().filter(x -> dev.primordia.core.look.TroopParts.with(RealParts.PARTS).get(x.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.MOUTH)).count() > 1) check(t.id() + " has one mouth", false);
        }
        for (Troop.Role r : Troop.roles()) check(r.id() + " is somebody's role, and has a range if it shoots", Troop.all().stream().anyMatch(t -> t.role() == r)
                && r.range() > 0 == (r.has(Troop.Trait.SHOOTER) || r.has(Troop.Trait.THROWER)));

        int served = 0, all = 0;
        java.util.Map<Troop, Integer> n = new java.util.HashMap<>(), away = new java.util.HashMap<>();
        for (int w = 0; w < 12; w++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 4; i++) {
            var f = dev.primordia.core.civ.war.TroopTypes.of(RealParts.species(w * 77 + 5, row, i), RealParts.PARTS, WildSheet.BIOMES[row][0].equals("Desert") ? "desert" : WildSheet.BIOMES[row][0].equals("Swamp") ? "swamp" : WildSheet.BIOMES[row][0].equals("Snowy taiga") ? "snow" : WildSheet.BIOMES[row][0].equals("Plains") ? "plains" : WildSheet.BIOMES[row][2].contains("minecraft:is_forest") ? "forest" : WildSheet.BIOMES[row][0].equals("Badlands") ? "badlands" : WildSheet.BIOMES[row][0].equals("Savanna") ? "savanna" : WildSheet.BIOMES[row][0].equals("Jungle") ? "jungle" : WildSheet.BIOMES[row][0].equals("Beach") ? "coast" : WildSheet.BIOMES[row][0].equals("Windswept hills") ? "hills" : "");
            all++;
            if (f.first().filter(t -> f.serves(t) && f.quality(t) > 0 && f.next(t).stream().allMatch(f::serves)).isPresent()) served++;
            f.first().ifPresent(t -> n.merge(t, 1, Integer::sum));
            // A species far from home serves in a land with no troops of its own, as one of the common ones.
            dev.primordia.core.civ.war.TroopTypes.of(RealParts.species(w * 77 + 5, row, i), RealParts.PARTS, "").first().ifPresent(t -> away.merge(t, 1, Integer::sum));
        }
        check("every wild species makes a troop: " + served + " of " + all, served == all);
        for (Troop t : Troop.all()) if (t.first()) check("some species make " + t.id(), n.getOrDefault(t, 0) + away.getOrDefault(t, 0) > 0);

        Troop levy = Troop.byId("sand_levy").orElseThrow(), sail = Troop.byId("yoke_youth").orElseThrow();
        long born = n.getOrDefault(sail, 0), plain = n.getOrDefault(levy, 0);
        check("few of a desert's species are born to its best line: " + born + " beside " + plain, born * 4 <= plain);
        check("all others of a desert are Sand Levies, and nobody elsewhere", born + plain == 48);
        long fen = n.getOrDefault(Troop.byId("fen_youth").orElseThrow(), 0), marsh = n.getOrDefault(Troop.byId("marsh_levy").orElseThrow(), 0);
        check("few of a swamp's species are born to its best line: " + fen + " beside " + marsh, fen > 0 && fen * 4 <= marsh);
        check("all others of a swamp are Marsh Levies, and nobody elsewhere", fen + marsh == 48);
        long page = n.getOrDefault(Troop.byId("tusk_page").orElseThrow(), 0), frost = n.getOrDefault(Troop.byId("frost_levy").orElseThrow(), 0);
        check("few of the snow's species are born to its best line: " + page + " beside " + frost, page > 0 && page * 4 <= frost);
        check("all others of the snow are Frost Levies, and nobody elsewhere", page + frost == 48);
        {
            long best = n.getOrDefault(Troop.byId("wind_youth").orElseThrow(), 0), rest = n.getOrDefault(Troop.byId("grass_levy").orElseThrow(), 0);
            check("few of the savanna's species are born to its best line: " + best + " beside " + rest, best > 0 && best * 4 <= rest);
            check("all others of the savanna are its levies, and nobody elsewhere", best + rest == 48);
        }
        {
            long best = n.getOrDefault(Troop.byId("mantis_youth").orElseThrow(), 0), rest = n.getOrDefault(Troop.byId("vine_levy").orElseThrow(), 0);
            check("few of the jungle's species are born to its best line: " + best + " beside " + rest, best > 0 && best * 4 <= rest);
            check("all others of the jungle are its levies, and nobody elsewhere", best + rest == 48);
        }
        {
            long best = n.getOrDefault(Troop.byId("shell_youth").orElseThrow(), 0), rest = n.getOrDefault(Troop.byId("tide_levy").orElseThrow(), 0);
            check("few of the coast's species are born to its best line: " + best + " beside " + rest, best > 0 && best * 4 <= rest);
            check("all others of the coast are its levies, and nobody elsewhere", best + rest == 48);
        }
        {
            long best = n.getOrDefault(Troop.byId("peak_youth").orElseThrow(), 0), rest = n.getOrDefault(Troop.byId("crag_levy").orElseThrow(), 0);
            check("few of the hills's species are born to its best line: " + best + " beside " + rest, best > 0 && best * 4 <= rest);
            check("all others of the hills are its levies, and nobody elsewhere", best + rest == 48);
        }
        // Parts must look grown: one piece with the body, and no eye hidden. One species in a hundred may be too odd to fit.
        for (String land : List.of("desert", "swamp", "snow", "plains", "forest", "badlands", "savanna", "jungle", "coast", "hills")) {
            int[] seats = TroopSeats.check(land, 1);
            check(land + ": every part of a troop's line reaches the body: " + seats[1] + " of " + seats[0] + " do not", seats[0] > 500 && seats[1] * 100 <= seats[0]);
            check(land + ": no part of a troop's line hides an eye: " + seats[2] + " of " + seats[0] + " do", seats[2] * 100 <= seats[0]);
        }
        long cadet = n.getOrDefault(Troop.byId("dome_cadet").orElseThrow(), 0), meadow = n.getOrDefault(Troop.byId("meadow_levy").orElseThrow(), 0);
        check("few of the plains' species are born to their best line: " + cadet + " beside " + meadow, cadet > 0 && cadet * 4 <= meadow);
        check("all others of the plains are Meadow Levies, and nobody elsewhere", cadet + meadow == 48);
        long bough = n.getOrDefault(Troop.byId("bough_youth").orElseThrow(), 0), wood = n.getOrDefault(Troop.byId("wood_levy").orElseThrow(), 0);
        check("few of a forest's species are born to its best line: " + bough + " beside " + wood, bough > 0 && bough * 4 <= wood);
        check("all others of a forest are Wood Levies, and nobody elsewhere", bough + wood == 4 * 48);
        long slag = n.getOrDefault(Troop.byId("slag_youth").orElseThrow(), 0), mesa = n.getOrDefault(Troop.byId("mesa_levy").orElseThrow(), 0);
        check("few of the badlands' species are born to their best line: " + slag + " beside " + mesa, slag > 0 && slag * 4 <= mesa);
        check("all others of the badlands are Mesa Levies, and nobody elsewhere", slag + mesa == 48);
        check("a swamp's shooters grow a sac or a trunk, the same for every species", dev.primordia.core.look.TroopParts.id("sac_5", "horned").equals("primordia:troop_sac_5")
                && dev.primordia.core.look.TroopParts.id("tube_4", "spined").equals("primordia:troop_tube_4") && dev.primordia.core.look.TroopParts.id("shield_4", "spined").endsWith("_spined"));
        check("a Paragon is the best there is", Troop.byId("sun_sovereign").orElseThrow().tier() == 6 && Squad.Rank.at(6) == Squad.Rank.PARAGON && SquadRules.barracksFor(Squad.Rank.PARAGON) == 3);
        check("a line with its own parts needs one of a tier below its own", dev.primordia.core.civ.war.TroopTypes.found(Troop.byId("dune_clubtail").orElseThrow(), List.of("primordia:detail_tail_club_2"), RealParts.PARTS)
                && !dev.primordia.core.civ.war.TroopTypes.found(Troop.byId("sand_mauler").orElseThrow(), List.of("primordia:detail_tail_club_2"), RealParts.PARTS));

        java.util.function.Function<Troop.Trait[], Troop.Role> with = t -> new Troop.Role("x", Troop.Group.LINE, java.util.Set.of(t), 1, 0, java.util.Map.of(), null);
        var shield = with.apply(new Troop.Trait[]{Troop.Trait.SHIELDED});
        var brace = with.apply(new Troop.Trait[]{Troop.Trait.BRACED});
        var shock = with.apply(new Troop.Trait[]{Troop.Trait.SHOCK});
        var bow = with.apply(new Troop.Trait[]{Troop.Trait.SHOOTER});
        var fast = with.apply(new Troop.Trait[]{Troop.Trait.FAST});
        var heavy = with.apply(new Troop.Trait[]{Troop.Trait.FAST, Troop.Trait.HEAVY});
        check("shock beats shields and spears, shots all but shields, the fast whoever shoots", SquadRules.edge(shock, shield, true) == 1.5 && SquadRules.edge(shock, brace, true) == 1.5
                && SquadRules.edge(bow, shock, true) == 1.5 && SquadRules.edge(bow, shield, true) == 0.5 && SquadRules.edge(fast, bow, true) == 1.5 && SquadRules.edge(fast, shield, true) == 1);
        check("from the side or behind it is the same for all", SquadRules.edge(bow, shield, false) == 1.25 && SquadRules.edge(shield, bow, false) == 1.25);
        check("shields stop a light charge, spears any", SquadRules.stopsCharge(shield, fast) && !SquadRules.stopsCharge(shield, heavy) && SquadRules.stopsCharge(brace, heavy) && !SquadRules.stopsCharge(bow, fast));
    }

    static final String LANG;

    static {
        try (var in = CivTests.class.getResourceAsStream("/assets/primordia/lang/en_us.json")) {
            LANG = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Stacks of troops: how they join, split, learn and are raised, and who leaves. */
    static void rosters() {
        var home = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, new java.util.UUID(1, 1));
        Troop low = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty()).findFirst().orElseThrow(), up = low.next().get(0);
        var kin = new java.util.UUID(1, 9);
        java.util.function.IntFunction<Squad> of = n -> Squad.levies(java.util.UUID.randomUUID(), n, kin, home).withTroop(low);
        Squad ten = new Squad(new java.util.UUID(1, 2), Squad.Rank.LEVY, java.util.Optional.of(low), 10, List.of(5L, 7L, 7L), kin, home, 650, 0);
        Roster r = Roster.NONE.with(ten);
        check("those of one kind are one stack", r.with(of.apply(6)).stacks().size() == 1 && r.with(of.apply(6)).size() == 16 && r.with(of.apply(6)).stacks().get(0).xp() == 650);
        check("another species is another stack", r.with(Squad.levies(new java.util.UUID(3, 3), 6, new java.util.UUID(9, 9), home).withTroop(low)).stacks().size() == 2);
        var split = r.take(ten.id(), 8, 5);
        check("those who are well go first, with their share of what was learnt", split.taken().orElseThrow().size() == 8 && split.taken().orElseThrow().fit(5) == 8 && split.taken().orElseThrow().xp() == 520
                && split.left().size() == 2 && split.left().fit(5) == 0 && split.left().stacks().get(0).xp() == 130);
        check("nobody is made or lost by it", split.left().with(split.taken().orElseThrow()).size() == 10 && split.left().with(split.taken().orElseThrow()).stacks().get(0).xp() == 650 && r.take(ten.id(), 99, 5).left().isEmpty());
        check("two of ten have learnt enough", SquadRules.raises(ten) == 2);
        Roster raised = r.raise(ten.id(), up, 99, 5);
        check("and those two are the next troop, no more", raised.size() == 10 && raised.stacks().size() == 2 && raised.stacks().get(1).size() == 2 && raised.stacks().get(1).troop().orElseThrow() == up && raised.stacks().get(0).xp() == 50);
        check("one falls and is hurt, another is gone", r.fell(ten.id(), false, 5, 9).fit(5) == 7 && r.fell(ten.id(), true, 5, 9).size() == 9);

        check("a party is 30, 25 more a level of the town and 20 with a Marshal", RosterRules.party(0, false) == 30 && RosterRules.party(1, false) == 30 && RosterRules.party(2, false) == 55 && RosterRules.party(5, true) == 150 && RosterRules.party(9, true) == 150);
        java.util.function.BiFunction<String, Integer, List<dev.primordia.core.tribe.TribeMember>> tribe = (role, n) -> java.util.stream.IntStream.range(0, n)
                .mapToObj(i -> new dev.primordia.core.tribe.TribeMember(java.util.UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, role, i)).toList();
        java.util.function.BiFunction<Integer, Integer, List<String>> first = (guards, hunters) -> {
            var all = new java.util.ArrayList<>(tribe.apply(dev.primordia.core.sim.Roles.HUNTER, hunters));
            all.addAll(tribe.apply(dev.primordia.core.sim.Roles.GUARD, guards));
            return dev.primordia.core.civ.folk.FirstSoldiers.pick(all, 6, m -> true).stream().map(dev.primordia.core.tribe.TribeMember::role).toList();
        };
        check("a tribe's guards are its town's first soldiers, then its hunters, and one goes on hunting", first.apply(2, 3).equals(List.of("guard", "guard", "hunter", "hunter")) && first.apply(0, 1).isEmpty() && first.apply(9, 4).size() == 6);
        check("a garrison is 50 for each level of each Barracks", RosterRules.garrison(List.of(1, 3)) == 200 && RosterRules.garrison(List.of()) == 0);
        check("on the road troops eat as citizens do, less each past twenty", RosterRules.eats(0) == 0 && RosterRules.eats(1) == 6 && RosterRules.eats(20) == 120 && RosterRules.eats(21) == 123 && RosterRules.days(290, 24, 0) == 2);
        check("a town has one free guard, on the road first and then at home", RosterRules.eats(12, RosterRules.free(12, 0)) == 36 && RosterRules.free(12, 4) == 2 && RosterRules.free(6, 6) == 0 && RosterRules.free(4, 0) == 4 && RosterRules.eatsHome(10, 0, 12) == 30 && RosterRules.eatsHome(10, 0, 2) == 18);
        check("a party that eats nothing never runs out", RosterRules.days(0, 6, 6) == RosterRules.LASTS && RosterRules.days(50, 0, 0) == 0);
        check("at home the first six eat nothing, the rest and the captives as citizens in a crowd", RosterRules.eatsHome(6, 0) == 0 && RosterRules.eatsHome(7, 0) == 3 && RosterRules.eatsHome(24, 0) == 54 && RosterRules.eatsHome(2, 3) == 9);
        check("four from each House and the free guard, more from a raised one", RosterRules.raises(List.of()) == 6 && RosterRules.raises(List.of(1, 1)) == 14 && RosterRules.raises(List.of(3)) > RosterRules.raises(List.of(1)));
        check("hunger slows from the first day and makes nobody leave", RosterRules.pace(0) == 1 && RosterRules.pace(1) == 0.75 && RosterRules.pace(9) == 0.75
                && RosterRules.stays(RosterRules.reasons(r, 8, 3, 0)) == RosterRules.stays(RosterRules.reasons(r, 8, 0, 0)));
        check("wages are kept as what a troop is worth, and a town pays none of them", SquadRules.due(ten) == 0 && SquadRules.wage(ten) > 0);
        var luck = new java.util.Random(5);
        Roster big = Roster.NONE.with(of.apply(1000).withHurt(java.util.Collections.nCopies(100, 9L)));
        check("nobody leaves with morale of 10, and under it the weakest soonest", RosterRules.disheartened(big, 10, luck) == big || RosterRules.disheartened(big, 10, luck).equals(big));
        check("the chances are Bannerlord's: 13, 25, 43 and 57 in a hundred of tier I, 6, 11, 21 and 30 of tier VI", List.of(5, 0, -10, -20).stream().map(m -> Math.round(100 * RosterRules.leaves(6, m))).toList().equals(List.of(13L, 25L, 43L, 57L))
                && List.of(5, 0, -10, -20).stream().map(m -> Math.round(100 * RosterRules.leaves(31, m))).toList().equals(List.of(6L, 11L, 21L, 30L)));
        check("and never more than a middling troop's chance takes: " + RosterRules.disheartened(big, 0, luck).size(), RosterRules.disheartened(big, 0, luck).size() == 852);
        check("the hurt leave first", RosterRules.disheartened(big, 0, luck).fit(5) == 852 && RosterRules.gone(big, 60).fit(5) == 900 && RosterRules.gone(big, 5000).isEmpty());
        check("a quarter of those too many leave, and one at least", RosterRules.crowded(16, 16) == 0 && RosterRules.crowded(17, 16) == 1 && RosterRules.crowded(28, 16) == 3);
        check("from the last stack on", RosterRules.gone(raised, 1).stacks().get(0).size() == 8 && RosterRules.gone(raised, 1).stacks().get(1).size() == 1 && RosterRules.gone(raised, 4).size() == 6);
        Roster ill = Roster.NONE.with(RosterRules.marching(of.apply(40).withHurt(java.util.Collections.nCopies(40, 9L)), 5));
        check("five mend a day on the road whatever the size, ten with a healer", RosterRules.mended(ill, 5, RosterRules.mends(false, 0), luck).fit(5) == 5 && RosterRules.mended(ill, 5, RosterRules.mends(true, 0), luck).fit(5) == 10
                && RosterRules.mended(ill, 5, 99, luck).fit(5) == 40 && RosterRules.marching(ten, 5).fit(99) == 8);
        Roster beds = RosterRules.beds(ill, 5, luck);
        check("and fifteen at home", beds.fit(5) == 0 && beds.fit(6) == 15 && beds.fit(7) == 30 && beds.fit(8) == 40);
        check("hunger makes a quarter of the healthy ill, and nobody leaves or mends", RosterRules.starved(big, 0.25, RosterRules.ROAD).fit(5) == 675 && RosterRules.starved(big, 0.25, RosterRules.ROAD).size() == 1000);
        check("every land shows its twenty troops, five rows deep", TroopTree.lands().size() == 10 && TroopTree.lands().stream().allMatch(l -> TroopTree.of(l).rows().size() == 20 && TroopTree.of(l).depth() == 5));
        check("no two of a tier share a place", TroopTree.lands().stream().allMatch(l -> TroopTree.of(l).rows().entrySet().stream().map(e -> e.getKey().tier() + " " + e.getValue()).distinct().count() == 20));
        Troop pike = Troop.byId("hornguard").orElseThrow(), shot = Troop.all().stream().filter(t -> t.role().id().equals("sniper")).findFirst().orElseThrow();
        check("shots are good against all who have no shield", TroopTree.beats(shot).contains(Troop.Group.SHOCK) && !TroopTree.losesTo(shot).isEmpty() && TroopTree.losesTo(pike).contains(Troop.Group.SHOCK));
        List<Troop> starts = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty()).toList();
        List<String> speak = List.of("chief", "captain");
        Offers fresh = Offers.NONE.on(100, 7, speak, starts, Troop::next, Offers.TOP);
        check("each of those who speak for a place offers three at most, the best last", fresh.by().keySet().equals(new java.util.HashSet<>(speak)) && fresh.by().values().stream().allMatch(l -> l.size() == 3
                && l.stream().allMatch(x -> x.who().isPresent()) && l.get(0).who().get().tier() <= l.get(1).who().get().tier() && l.get(1).who().get().tier() <= l.get(2).who().get().tier()));
        check("the same place offers the same troops to all who look", fresh.equals(Offers.NONE.on(100, 7, speak, starts, Troop::next, Offers.TOP)) && fresh.on(100, 7, speak, starts, Troop::next, Offers.TOP) == fresh);
        Offers empty = fresh.without("chief", 0).without("chief", 1).without("chief", 2);
        check("one new recruit comes to each at dawn", empty.on(101, 7, speak, starts, Troop::next, 3).of("chief").stream().filter(x -> x.who().isPresent()).count() == 1
                && empty.on(102, 7, speak, starts, Troop::next, 3).of("chief").stream().filter(x -> x.who().isPresent()).count() == 2 && empty.on(101, 7, speak, starts, Troop::next, 3).of("chief").getFirst().who().get().tier() == 1);
        for (int top : new int[] {Offers.TOP, Offers.TOP_CAPITAL}) {
            Offers long_ = fresh.on(112, 7, speak, starts, Troop::next, top);
            check("left alone they learn, up to tier " + top, long_.by().values().stream().allMatch(l -> l.stream().allMatch(x -> x.who().get().tier() <= top && x.who().get().tier() >= 3)) && long_.by().values().stream().anyMatch(l -> l.get(2).who().get().tier() == top));
        }
        check("the better one stands, the more places are open", Offers.needs(0, -40) == 0 && Offers.needs(0, 0) == 0 && Offers.needs(1, 9) == 10 && Offers.needs(1, 10) == 0 && Offers.needs(2, 29) == 30 && Offers.needs(2, 30) == 0);
        check("one citizen in seven a day may join, and one at least", dev.primordia.core.civ.war.RosterRules.calls(12) == 1 && dev.primordia.core.civ.war.RosterRules.calls(39) == 5 && dev.primordia.core.civ.war.RosterRules.calls(80) == 11);
        check("a beaten place is cowed for three days", Offers.cowed(5, 5) && Offers.cowed(5, 7) && !Offers.cowed(5, 8) && !Offers.cowed(-1, 1));
        check("a recruit's price rises by Bannerlord's steps, and friends pay half", Troop.all().stream().allMatch(t -> Offers.price(t, false) == List.of(25.0, 62.5, 125.0, 250.0, 500.0, 750.0).get(t.tier() - 1) && Offers.price(t, true) * 2 == Offers.price(t, false)));

        var why = RosterRules.reasons(r, 8, 1, 20);
        check("morale is the sum of its reasons", RosterRules.morale(why) == 50 + 20 - 30 - 1 && why.size() == 4 && RosterRules.morale(RosterRules.reasons(Roster.NONE, 8, 9, -30)) == 0 && RosterRules.sum(RosterRules.reasons(Roster.NONE, 8, 9, -30)) == -10);
        check("a lost fight takes 20, and a tenth wears off each dawn", RosterRules.spirit(5, RosterRules.LOST) == -15 && RosterRules.spirit(-95, RosterRules.LOST) == -100 && Math.abs(RosterRules.dawn(-20, 0, 0) + 18) < 1e-9);
        check("a won one adds a little, and more against the odds", Math.abs(RosterRules.won(10.56, 10.56, RosterRules.IN_THE_FIELD) - 1.6) < 0.01 && RosterRules.won(100, 1, RosterRules.IN_THE_FIELD) < 0.6 && RosterRules.won(10, 80, RosterRules.IN_THE_FIELD) > 8
                && RosterRules.won(10, 10, RosterRules.AT_A_PLACE) > RosterRules.won(10, 10, RosterRules.IN_THE_FIELD));
        double events = 0;
        List<Long> unpaidDays = new java.util.ArrayList<>();
        for (int d = 0; d < 10; d++) { events = RosterRules.dawn(events, d == 0 ? 0 : 1, 1); unpaidDays.add(Math.round(50 - RosterRules.UNPAID + events)); }
        check("without pay morale is 24 the first day, 19 the third and under 10 the tenth: " + unpaidDays, unpaidDays.get(0) == 24 && unpaidDays.get(2) == 19 && unpaidDays.get(9) == 9);

        var draft = PartyDraft.of(Roster.NONE, r);
        var took = draft.with(new PartyDraft.Step(PartyDraft.What.MOVE, false, kin, low.id(), "", 5), 5).with(new PartyDraft.Step(PartyDraft.What.DISMISS, true, kin, low.id(), "", 1), 5);
        check("the Party screen moves and dismisses", took.party().size() == 4 && took.other().size() == 5 && took.changed() && !draft.changed());
        check("and nothing comes of nonsense", draft.with(new PartyDraft.Step(PartyDraft.What.RAISE, false, kin, low.id(), low.id(), 5), 5) == draft && draft.with(new PartyDraft.Step(PartyDraft.What.MOVE, true, kin, low.id(), "", 5), 5) == draft
                && draft.with(new PartyDraft.Step(PartyDraft.What.MOVE, false, kin, low.id(), "", -5), 5) == draft);

        check("a stronger town loses fewer in a raid nobody sees", SquadRules.fallenUnseen(5, 10, 8) == 4 && SquadRules.fallenUnseen(20, 10, 8) == 1 && SquadRules.fallenUnseen(1, 18, 8) == 8
                && SquadRules.fallenUnseen(0, 5, 0) == 0);
        check("those who shoot go up first, then whoever is next", GuardRules.places(List.of(false, true, false), List.of(false, false, true, false)).equals(List.of(0, 2, 1, -1)));
        check("no post stays empty while there are guards", GuardRules.places(List.of(true, true), List.of(false, false)).equals(List.of(0, 1)));
    }

    /** Bannerlord's chances for the fallen: about 11, 18, 24, 30, 34 and 38 in a hundred live, and 53 to 62 with a healer. */
    static void wounds() {
        var u = dev.primordia.core.civ.war.WoundTuning.USUAL;
        check("a healer counts a quarter in a fight nobody sees, and a tenth fewer die there", Math.abs(u.diesUnseen(1, true) - 0.9 / 1.37) < 1e-9 && u.diesUnseen(3, false) == u.diesAtHome(3, false));
        int[] alone = {11, 18, 24, 30, 34, 38}, healed = {53, 55, 57, 59, 60, 62};
        for (int rank = 1; rank <= 6; rank++) {
            check("rank " + rank + " lives", Math.round(100 * (1 - u.dies(rank, false))) == alone[rank - 1]);
            check("rank " + rank + " lives with a healer: " + (1 - u.dies(rank, true)), Math.abs(100 * (1 - u.dies(rank, true)) - healed[rank - 1]) < 1);
        }
        var problems = new java.util.ArrayList<String>();
        try (var in = CivTests.class.getResourceAsStream("/data/primordia/civ_tuning.json")) {
            var section = new java.util.HashMap<String, Double>();
            com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in)).getAsJsonObject().getAsJsonObject("wounds")
                    .entrySet().forEach(e -> section.put(e.getKey(), e.getValue().getAsDouble()));
            check("the mod's own file says the usual numbers for wounds", dev.primordia.core.civ.war.WoundTuning.read(section, problems).equals(u) && problems.isEmpty() && section.size() == 6);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static void campWork() {
        check("ladders, from before creatures climbed, were 10 materials and a minute", CampWork.LADDERS.materials() == 10 && CampWork.LADDERS.ticks() == 1200 && CampWork.LADDERS.items().isEmpty()
                && CampWork.LADDERS.design(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).isEmpty());
        check("a tower and a catapult take 4 minutes", CampWork.TOWER.ticks() == 4800 && CampWork.CATAPULT.ticks() == 4800);
        check("a camp makes no ladders and no rams", CampWork.offered().stream().noneMatch(CampWork::old) && CampWork.LADDERS.old() && CampWork.RAM.old());
        for (CampWork w : CampWork.values()) {
            check(w.id + " is found by its id", CampWork.of(w.id).orElse(null) == w);
            w.design(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).ifPresent(d -> {
                check("a camp's " + w.id + " is a war vehicle a Workshop could build", dev.primordia.core.civ.vehicle.VehicleRules.valid(d) && dev.primordia.core.civ.vehicle.VehicleRules.warVehicle(d));
                var whole = dev.primordia.core.civ.vehicle.VehicleRules.cost(d);
                int wood = whole.getOrDefault("#minecraft:logs", 0) * 4 + whole.getOrDefault("#minecraft:planks", 0);
                check("its wood comes from the stockpile, the rest from whoever orders it", w.materials() == wood && w.items().size() == whole.size() - (whole.containsKey("#minecraft:planks") ? 2 : 1)
                        && w.items().entrySet().stream().allMatch(e -> whole.get(e.getKey()).equals(e.getValue())));
            });
        }
    }

    static void townRaidRules() {
        check("raid strength: 2 + citizens/4 + buildings/3", Math.abs(TownRaidRules.strength(8, 6, 10, 1) - 6) < 1e-9);
        check("the first 5 online days are weaker", Math.abs(TownRaidRules.strength(8, 6, 5, 1) - 4.2) < 1e-9);
        check("a beaten town gets weaker raids", Math.abs(TownRaidRules.strength(8, 6, 10, 0.8) - 4.8) < 1e-9);
        check("a big town draws more raiders, and never more than 18", TownRaidRules.raiders(17) == 11 && TownRaidRules.raiders(37) == 15 && TownRaidRules.raiders(400) == 18);
        check("2 to 10 raiders", TownRaidRules.raiders(0.5) == 2 && TownRaidRules.raiders(5.6) == 6 && TownRaidRules.raiders(10) == 10);
        check("the next raid is 3 to 5 online days on", TownRaidRules.next(10, 0) == 13 && TownRaidRules.next(10, 0.5) == 14 && TownRaidRules.next(10, 0.99) == 15);
        check("a Watchtower warns a dusk earlier", TownRaidRules.warning(0) == 1 && TownRaidRules.warning(1) == 2);
        check("adaptation recovers a tenth a day", Math.abs(TownRaidRules.recover(0.8, 1) - 0.9) < 1e-9 && TownRaidRules.recover(0.8, 5) == 1);
        var a = new TownRaidRules.Candidate<>("A", -30, 500, false);
        var b = new TownRaidRules.Candidate<>("B", -60, 900, false);
        var c = new TownRaidRules.Candidate<>("C", -90, 300, true);
        var d = new TownRaidRules.Candidate<>("D", -60, 400, false);
        check("the city that likes you least raids, the nearer on a tie; held or friendly cities never",
                TownRaidRules.raider(java.util.List.of(a, b, c, d)).orElse("").equals("D"));
        check("nobody raids a town no one dislikes",
                TownRaidRules.raider(java.util.List.of(new TownRaidRules.Candidate<>("E", 0, 100, false))).isEmpty());
        check("away, a town holds if it is worth half the raiders", dev.primordia.core.civ.war.SquadRules.holdsUnseen(3, 6) && !dev.primordia.core.civ.war.SquadRules.holdsUnseen(2, 5));
        check("a lost raid takes a fifth", TownRaidRules.taken(103) == 20 && TownRaidRules.taken(-5) == 0);
        double m = TownRaidRules.meterTick(0, true, false, 20);
        check("the square fills only with no defender in it",
                Math.abs(m - 20.0 / TownRaidRules.HOLD) < 1e-12 && TownRaidRules.meterTick(m, true, true, 20) == m && TownRaidRules.meterTick(m, false, false, 20) == 0);
    }

    static void rivalActRules() {
        check("a city acts outward every 3 days", RivalActRules.due(-1, 0) && !RivalActRules.due(10, 12) && RivalActRules.due(10, 13));
        var weak = new RivalActRules.Target<>("weak", 4, -10, 100, false);
        var weaker = new RivalActRules.Target<>("weaker", 3, -10, 200, false);
        var liked = new RivalActRules.Target<>("liked", 2, 5, 50, false);
        var strong = new RivalActRules.Target<>("strong", 8, -60, 50, false);
        var far = new RivalActRules.Target<>("far", 2, -60, 300, false);
        check("a Martial city raids the weakest neighbour it dislikes, under three quarters of its strength",
                RivalActRules.martialTarget(10, java.util.List.of(weak, weaker, liked, strong, far)).orElse("").equals("weaker"));
        check("a strong town is left alone", RivalActRules.martialTarget(10, java.util.List.of(strong)).isEmpty());
        check("a raided city loses a fifth", RivalActRules.taken(51) == 10);
        check("2 manned posts beat off a raid on a held city", RivalActRules.beatenOff(2) && !RivalActRules.beatenOff(1));
        var hermit = new RivalActRules.Partner<>("hermit", true, false, 10);
        var held = new RivalActRules.Partner<>("held", false, true, 20);
        var near = new RivalActRules.Partner<>("near", false, false, 300);
        var tooFar = new RivalActRules.Partner<>("far", false, false, 600);
        check("a Merchant trades with the nearest free city that isn't a Hermit",
                RivalActRules.merchantPartner(java.util.List.of(hermit, held, near, tooFar)).orElse("").equals("near"));
        check("route wealth grows with citizens", RivalActRules.routeWealth(16) == 4);
        check("a Devout festival pulls 3 from held cities in range, unless a landmark covers them",
                RivalActRules.festivalPull(200, false) == -3 && RivalActRules.festivalPull(200, true) == 0 && RivalActRules.festivalPull(300, false) == 0);
        check("a city absorbs a neighbour at half its strength or less, within 256", RivalActRules.canAbsorb(20, 10, 200)
                && !RivalActRules.canAbsorb(20, 11, 200) && !RivalActRules.canAbsorb(20, 5, 300));
        check("the nearest absorbable city", RivalActRules.absorbTarget(java.util.List.of(new RivalActRules.Partner<>("a", false, true, 10),
                new RivalActRules.Partner<>("b", false, false, 90), new RivalActRules.Partner<>("c", false, false, 50))).orElse("").equals("c"));
    }

    static void rivalMoves() {
        var F = Bar.FORCE; var I = Bar.SWAY; var T = Bar.TRADE;
        check("moves: one at a time until 4 cities, then two", MoveRules.atOnce(1) == 1 && MoveRules.atOnce(3) == 1 && MoveRules.atOnce(4) == 2 && MoveRules.atOnce(8) == 2);
        check("moves: every 3 dawns, 4 on easy and 2 on hard", MoveRules.gap(dev.primordia.core.civ.CivDifficulty.NORMAL) == 3 && MoveRules.gap(dev.primordia.core.civ.CivDifficulty.EASY) == 4 && MoveRules.gap(dev.primordia.core.civ.CivDifficulty.HARD) == 2);
        check("moves: chosen a dawn before the town is warned, sooner with a Watchtower", !MoveRules.choose(7, 10, 0) && MoveRules.choose(8, 10, 0) && MoveRules.choose(6, 10, 2) && !MoveRules.choose(5, 10, 2));
        var third = java.util.Map.of(F, 1 / 3.0, I, 1 / 3.0, T, 1 / 3.0);
        var doors = java.util.Map.of(F, WayIn.SHUT, I, WayIn.OPEN, T, WayIn.HALF);
        var n = new java.util.EnumMap<Bar, Integer>(Bar.class);
        for (int i = 0; i < 3000; i++) n.merge(MoveRules.way(third, doors, i / 3000.0).orElseThrow(), 1, Integer::sum);
        check("moves: an open door counts twice a half open one, and a shut one never: " + n, !n.containsKey(F) && Math.abs(n.get(I) - 2000) < 3 && Math.abs(n.get(T) - 1000) < 3);
        check("moves: none with every door shut, and one at the very end of the roll", MoveRules.way(third, java.util.Map.of(), 0.5).isEmpty() && MoveRules.way(third, doors, 1).isPresent());
        check("moves: a nation goes only by the ways it leans to", MoveRules.way(java.util.Map.of(T, 1.0), doors, 0.1).orElseThrow() == T && MoveRules.way(java.util.Map.of(F, 1.0), doors, 0.1).isEmpty());
        var town = new java.util.UUID(1, 1); var city = new java.util.UUID(2, 2);
        var m = new RivalMove(new java.util.UUID(4, 4), new java.util.UUID(3, 3), town, city, I, 8, 10);
        check("moves: the stages of one in their order", MoveRules.stage(m, 8, 0, false, false, 0) == RivalMove.Stage.EYES && MoveRules.stage(m, 9, 0, false, false, 0) == RivalMove.Stage.CHOSEN
                && MoveRules.stage(m, 10, 0, true, false, 0) == RivalMove.Stage.ROAD && MoveRules.stage(m, 11, 0, true, true, 40) == RivalMove.Stage.LEADING && MoveRules.stage(m, 12, 0, true, true, 75) == RivalMove.Stage.LAST_PUSH);
        var norm = dev.primordia.core.civ.CivDifficulty.NORMAL;
        check("moves: it sends more the more cities you have, and never over half of what defends its own", MoveRules.sends(1, 99, norm) == 8 && MoveRules.sends(3, 99, norm) == 20 && MoveRules.sends(4, 99, norm) == 36
                && MoveRules.sends(6, 199, norm) == 50 && MoveRules.sends(6, 30, norm) == 15 && MoveRules.sends(1, 99, dev.primordia.core.civ.CivDifficulty.EASY) == 6 && MoveRules.sends(3, 99, dev.primordia.core.civ.CivDifficulty.HARD) == 25);
        check("moves: crews and carts by your cities, and no carts to a first town", MoveRules.crews(1) == 1 && MoveRules.crews(7) == 4 && MoveRules.deliveries(1) == 0 && MoveRules.deliveries(2) == 2 && MoveRules.deliveries(6) == 4);
        var D = dev.primordia.core.civ.rival.RivalAims.Leaning.DOVE;
        check("moves: a city on its own goes by its trait, a nation by Spore's shares", MoveRules.lean(D, 1).equals(java.util.Map.of(T, 1.0)) && MoveRules.lean(D, 2).get(F) > 0 && Math.abs(MoveRules.lean(D, 3).values().stream().mapToDouble(x -> x).sum() - 1) < 1e-9);
        check("moves: only from six cities, and only a nation with one left, comes with an offer", MoveRules.offer(5, 1, 50, 999, 1, 0).isEmpty() && MoveRules.offer(6, 2, 50, 999, 1, 0).isEmpty() && MoveRules.offer(6, 1, 0, 999, 1, 0).isEmpty());
        check("moves: a friend asks for a treaty, and one who fears three times its Defenders gives in on some dawns", MoveRules.offer(6, 1, 20, 0, 40, 0.99).equals(java.util.Optional.of(MoveRules.Offer.TREATY))
                && MoveRules.offer(6, 1, -50, 120, 40, 0.24).equals(java.util.Optional.of(MoveRules.Offer.GIVES_IN)) && MoveRules.offer(6, 1, -50, 120, 40, 0.25).isEmpty() && MoveRules.offer(6, 1, -50, 119, 40, 0).isEmpty() && MoveRules.offer(6, 1, -49, 120, 40, 0).isEmpty());
        check("moves: a first town never comes to the last push", MoveRules.stage(new RivalMove(m.id(), m.from(), town, town, I, 8, 10), 12, 0, true, true, 90) == RivalMove.Stage.LEADING);
    }

    static void dealtRing() {
        var all = java.util.EnumSet.allOf(Bar.class);
        boolean each = true, kept = true;
        for (long seed = 0; seed < 500; seed++) {
            var near = new java.util.ArrayList<RivalTrait>();
            for (int i = 0; i < DealRules.NEAREST; i++) near.add(DealRules.trait((seed * 31 + i) << 7, java.util.List.copyOf(near)));
            each &= near.stream().map(DealRules::open).collect(java.util.stream.Collectors.toSet()).equals(all);
            kept &= DealRules.trait(seed << 7, near) == RivalCityRules.trait(seed << 7);
        }
        check("dealing: the three nearest are each open to a different way", each);
        check("dealing: the ones after them come from the seed as ever", kept);
        check("dealing: it fills in round cities that stand there already", DealRules.trait(7, java.util.List.of(RivalTrait.BUILDER, RivalTrait.HERMIT)) == RivalTrait.MARTIAL);
    }

    static void rivalGrowth() {
        var once = dev.primordia.core.civ.rival.ShoreRules.next(null, Bar.FORCE, 10);
        var twice = dev.primordia.core.civ.rival.ShoreRules.next(once, Bar.FORCE, 12);
        check("shoring up: 15% more Defenders each time, twice at most, for 6 days", dev.primordia.core.civ.rival.ShoreRules.defenders(20, once) == 23 && once.until() == 16
                && dev.primordia.core.civ.rival.ShoreRules.defenders(20, dev.primordia.core.civ.rival.ShoreRules.next(twice, Bar.FORCE, 13)) == 26);
        check("shoring up: it begins anew when it is over, and another way takes its place", dev.primordia.core.civ.rival.ShoreRules.next(once, Bar.FORCE, 16).times() == 1
                && dev.primordia.core.civ.rival.ShoreRules.defenders(20, dev.primordia.core.civ.rival.ShoreRules.next(twice, Bar.TRADE, 13)) == 20);
        check("shoring up: 10 Mood or 2 deliveries of 6", dev.primordia.core.civ.rival.ShoreRules.mood(95, new dev.primordia.core.civ.rival.ShoreRules.Shore(Bar.SWAY, 2, 9)) == 100 && dev.primordia.core.civ.rival.ShoreRules.mood(40, new dev.primordia.core.civ.rival.ShoreRules.Shore(Bar.SWAY, 1, 9)) == 50
                && dev.primordia.core.civ.rival.ShoreRules.trade(new dev.primordia.core.civ.rival.ShoreRules.Shore(Bar.TRADE, 2, 9)) == 24 && dev.primordia.core.civ.rival.ShoreRules.trade(once) == 0);
        check("rival growth: a nation holds at most the player's cities and one more, and 3 at least", RivalGrowth.ceiling(1) == 3 && RivalGrowth.ceiling(2) == 3 && RivalGrowth.ceiling(4) == 5);
        check("rival growth: nobody grows while the player has only a town", !RivalGrowth.may(1, 1) && !RivalGrowth.may(0, 1));
        check("rival growth: from 2 cities up to the ceiling", RivalGrowth.may(2, 2) && !RivalGrowth.may(2, 3) && RivalGrowth.may(4, 4) && !RivalGrowth.may(4, 5));
        check("rival growth: nobody grows from 6 cities", RivalGrowth.may(5, 5) && !RivalGrowth.may(6, 1));
        check("rival growth: only cities that stand alone until the player has 4", RivalGrowth.from(3, 2, 1) && !RivalGrowth.from(3, 2, 2) && RivalGrowth.from(4, 2, 2));
        check("rival growth: a match for the player from 4 cities, if none has 3", RivalGrowth.wantsPeer(4, 2) && !RivalGrowth.wantsPeer(4, 3) && !RivalGrowth.wantsPeer(3, 2) && !RivalGrowth.wantsPeer(6, 2) && !RivalGrowth.wantsPeer(4, 0));
        check("rival growth: levels rise with the player's cities, not with the days", RivalGrowth.level(1, 1, false) == 1 && RivalGrowth.level(2, 1, false) == 2 && RivalGrowth.level(5, 2, false) == 3
                && RivalGrowth.level(6, 2, false) == 4 && RivalGrowth.level(6, 4, false) == 5);
        check("rival growth: one city at the top until the player has 6", RivalGrowth.level(4, 4, false) == 5 && RivalGrowth.level(4, 4, true) == 4 && RivalGrowth.level(6, 4, true) == 5);
        check("rival growth: a city at the limit pays for no level, and one past it keeps its own", RivalCityRules.levelCost(city(2, RivalTrait.DEVOUT).metNow(), 2).isEmpty()
                && RivalCityRules.levelCost(city(2, RivalTrait.DEVOUT).metNow(), 3).isPresent() && RivalCityRules.levelCost(city(4, RivalTrait.DEVOUT).metNow(), 2).isEmpty());
        check("rival growth: it takes in the weakest neighbour, the nearest on a tie", RivalGrowth.weakest(java.util.List.of(new RivalGrowth.Neighbour<>("strong", 9, 10), new RivalGrowth.Neighbour<>("far", 4, 300),
                new RivalGrowth.Neighbour<>("near", 4, 200))).orElse("").equals("near") && RivalGrowth.weakest(java.util.List.<RivalGrowth.Neighbour<String>>of()).isEmpty());
    }

    static void governorRules() {
        var J = dev.primordia.core.civ.rival.HeldKind.JOINED;
        var O = dev.primordia.core.civ.rival.HeldKind.OCCUPIED;
        check("every won city has a governor; an Occupied one after its unrest",
                GovernorRules.governed(J, 0) && !GovernorRules.governed(O, 2) && GovernorRules.governed(O, 3));
        check("a governor keeps +3, +2 for its own kind", GovernorRules.keep(false) == 3 && GovernorRules.keep(true) == 5);
        check("guards or governor, never both", GovernorRules.upkeep(true, true, true) == 5 && GovernorRules.upkeep(false, true, false) == 3
                && GovernorRules.upkeep(true, false, false) == 5 && GovernorRules.upkeep(false, false, true) == 0);
        var R = dev.primordia.core.sim.Resource.class;
        var pay = java.util.Map.of(dev.primordia.core.sim.Resource.MATERIALS, 8L, dev.primordia.core.sim.Resource.WEALTH, 4L);
        var grow = GovernorRules.split(pay, GovernorRules.Focus.GROW, true);
        check("Grow raises as many materials again for the city, the town still gets its tribute", grow.city().get(dev.primordia.core.sim.Resource.MATERIALS) == 8
                && grow.town().equals(pay));
        check("Trade sends a quarter more money, and no more goods", GovernorRules.split(pay, GovernorRules.Focus.TRADE, true).town().equals(pay)
                && dev.primordia.core.civ.TownIncome.ways(false, true) == 1.25);
        check("no governor, no focus", GovernorRules.split(pay, GovernorRules.Focus.GROW, false).town().equals(pay));
        check("Defend beats off raids", GovernorRules.defends(GovernorRules.Focus.DEFEND, true) && !GovernorRules.defends(GovernorRules.Focus.DEFEND, false)
                && !GovernorRules.defends(GovernorRules.Focus.TRADE, true));
        check("the focus cycles and saves", GovernorRules.Focus.GROW.next() == GovernorRules.Focus.DEFEND && GovernorRules.Focus.TRADE.next() == GovernorRules.Focus.GROW
                && GovernorRules.Focus.of(0) == GovernorRules.Focus.GROW && GovernorRules.Focus.of(GovernorRules.Focus.TRADE.saved()) == GovernorRules.Focus.TRADE);
    }

    static void signalRules() {
        check("posts link at Road or better", !dev.primordia.core.civ.SignalRules.linked(0) && dev.primordia.core.civ.SignalRules.linked(1)
                && dev.primordia.core.civ.SignalRules.linked(2));
        var l = java.util.List.of("a", "b", "c");
        check("destinations cycle", dev.primordia.core.civ.SignalRules.next(l, "a").orElseThrow().equals("b")
                && dev.primordia.core.civ.SignalRules.next(l, "c").orElseThrow().equals("a") && dev.primordia.core.civ.SignalRules.next(l, "x").orElseThrow().equals("a")
                && dev.primordia.core.civ.SignalRules.next(java.util.List.<String>of(), "a").isEmpty());
        check("a hit or a step away breaks the signal", dev.primordia.core.civ.SignalRules.broken(true, 0)
                && dev.primordia.core.civ.SignalRules.broken(false, 2) && !dev.primordia.core.civ.SignalRules.broken(false, 1));
    }

    static void cityGrid() {
        check("the city is 81 across", 2 * dev.primordia.core.civ.CityGrid.HALF + 1 == 81);
        check("the parts sit where the plan says",
                dev.primordia.core.civ.CityGrid.partAt(0, 0) == dev.primordia.core.civ.CityGrid.Part.SQUARE
                && dev.primordia.core.civ.CityGrid.partAt(0, -14) == dev.primordia.core.civ.CityGrid.Part.HALL
                && dev.primordia.core.civ.CityGrid.partAt(0, 25) == dev.primordia.core.civ.CityGrid.Part.AVENUE
                && dev.primordia.core.civ.CityGrid.partAt(3, 25) == dev.primordia.core.civ.CityGrid.Part.VERGE
                && dev.primordia.core.civ.CityGrid.partAt(12, -8) == dev.primordia.core.civ.CityGrid.Part.LOT
                && dev.primordia.core.civ.CityGrid.partAt(10, 25) == dev.primordia.core.civ.CityGrid.Part.WARD
                && dev.primordia.core.civ.CityGrid.partAt(19, 5) == dev.primordia.core.civ.CityGrid.Part.STREET
                && dev.primordia.core.civ.CityGrid.partAt(36, 0) == dev.primordia.core.civ.CityGrid.Part.WALL_STREET
                && dev.primordia.core.civ.CityGrid.partAt(39, 5) == dev.primordia.core.civ.CityGrid.Part.WALL
                && dev.primordia.core.civ.CityGrid.partAt(41, 0) == dev.primordia.core.civ.CityGrid.Part.OUTSIDE);
        check("ten frame lots and twelve wards", dev.primordia.core.civ.CityGrid.LOTS.size() == 10 && dev.primordia.core.civ.CityGrid.WARDS.size() == 12);
        boolean clear = true;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (var l : dev.primordia.core.civ.CityGrid.LOTS)
            for (int x = l.x0(); x < l.x0() + 7; x++) for (int z = l.z0(); z < l.z0() + 7; z++) {
                int m = Math.max(Math.abs(x), Math.abs(z)), n = Math.min(Math.abs(x), Math.abs(z));
                clear &= m >= 11 && m <= 17 && n >= 4 && seen.add(((long) x << 32) ^ (z & 0xffffffffL));
            }
        for (var w : dev.primordia.core.civ.CityGrid.WARDS)
            for (int x = w.x0(); x < w.x0() + 14; x++) for (int z = w.z0(); z < w.z0() + 14; z++) {
                int m = Math.max(Math.abs(x), Math.abs(z)), n = Math.min(Math.abs(x), Math.abs(z));
                clear &= m >= 21 && m <= 34 && n >= 4 && seen.add(((long) x << 32) ^ (z & 0xffffffffL));
            }
        check("lots and wards keep off the avenues, the square and each other", clear);
        check("lamps stand on verges or at the square's corners, never in the Hall",
                dev.primordia.core.civ.CityGrid.lamps().stream().allMatch(p -> {
                    var part = dev.primordia.core.civ.CityGrid.partAt(p[0], p[1]);
                    return part == dev.primordia.core.civ.CityGrid.Part.VERGE || part == dev.primordia.core.civ.CityGrid.Part.SQUARE;
                }) && dev.primordia.core.civ.CityGrid.lamps().size() == 2 * 3 * 2 * 2 - 2 + 2); // two avenue lamps and two corners fall in the Hall
    }

    static void livingCities() {
        java.util.Optional<dev.primordia.core.civ.rival.HeldKind> none = java.util.Optional.empty();
        check("a keeper keeps its cut, in a city you hold too, and nothing in a Partner", MarketRules.markUp(0.2, none) == 0.2
                && MarketRules.markUp(0.2, java.util.Optional.of(HeldKind.OCCUPIED)) == 0.2 && MarketRules.markUp(0.2, java.util.Optional.of(HeldKind.PARTNER)) == 0);
        check("a hostile city won't trade", !MarketRules.trades(-50) && MarketRules.trades(-49));
        check("a gift is 8 of a worked good, 16 of a bulk one", dev.primordia.core.civ.rival.MarketRules.lotSize("minecraft:iron_ingot") == 8
                && dev.primordia.core.civ.rival.MarketRules.lotSize("minecraft:oak_log") == 16);
        // Every working citizen stands somewhere clear inside their own building, on a floor.
        boolean clear = true;
        int jobs = 0;
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var size : new dev.primordia.core.civ.CitySize[] {dev.primordia.core.civ.CitySize.TOWN, dev.primordia.core.civ.CitySize.CITY}) {
                var plan = dev.primordia.core.civ.CityBuilder.build(kit(look, land), size, 7);
                for (var w : dev.primordia.core.civ.CityGrid.WARDS) {
                    var job = dev.primordia.core.civ.CityWards.job(look, size, w, java.util.Map.of());
                    if (job.isEmpty()) continue;
                    jobs++;
                    var j = job.get();
                    String at = plan.get(j.dx(), j.y(), j.dz()), head = plan.get(j.dx(), j.y() + 1, j.dz()), floor = plan.get(j.dx(), j.y() - 1, j.dz());
                    boolean ok = w.contains(j.dx(), j.dz()) && passable(at) && passable(head) && floor != null && !passable(floor);
                    if (!ok) { clear = false; System.out.println("  " + land + " " + look + " " + size + " " + w.id() + " " + j + ": " + floor + " / " + at + " / " + head); }
                }
            }
        check("every working citizen stands clear inside their building, on its floor", clear && jobs > 60);
        var jobsList = java.util.List.of("Soldier", "Smith", "Farmer");
        var r1 = dev.primordia.core.civ.rival.RequestRules.today(42, 7, jobsList);
        check("one citizen asks each day, the same all day", r1.isPresent() && r1.equals(dev.primordia.core.civ.rival.RequestRules.today(42, 7, jobsList)));
        java.util.Set<Integer> who = new java.util.HashSet<>();
        for (int d = 0; d < 30; d++) who.add(dev.primordia.core.civ.rival.RequestRules.today(42, d, jobsList).orElseThrow().worker());
        check("over a month every working citizen gets a turn", who.size() == 3);
        check("nobody at work, no request", dev.primordia.core.civ.rival.RequestRules.today(42, 7, java.util.List.of()).isEmpty());
        boolean everyTrade = true;
        for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var w : dev.primordia.core.civ.CityGrid.WARDS)
                for (var size : new dev.primordia.core.civ.CitySize[] {dev.primordia.core.civ.CitySize.TOWN, dev.primordia.core.civ.CitySize.CITY})
                    everyTrade &= dev.primordia.core.civ.CityWards.job(look, size, w, java.util.Map.of()).map(j -> dev.primordia.core.civ.rival.RequestRules.ASKS.containsKey(j.name())).orElse(true);
        check("every trade has something to ask for", everyTrade);
        check("a request filled today is closed until tomorrow; a new city's is open on day 0",
                !dev.primordia.core.civ.rival.RequestRules.open(8, 7) && dev.primordia.core.civ.rival.RequestRules.open(8, 8)
                        && dev.primordia.core.civ.rival.RequestRules.open(0, 0));
    }

    static boolean passable(String b) {
        if (b == null || b.equals("air")) return true;
        String id = b.contains("[") ? b.substring(0, b.indexOf('[')) : b;
        return id.endsWith("_carpet") || java.util.List.of("poppy", "dandelion", "orange_tulip", "cornflower", "white_tulip", "lily_of_the_valley",
                "allium", "fern", "short_grass", "oxeye_daisy", "blue_orchid", "red_mushroom").contains(id);
    }

    static void cityWards() {
        var W = dev.primordia.core.civ.CityWards.class;
        java.util.function.BiFunction<dev.primordia.core.civ.CityKit.Look, dev.primordia.core.civ.CitySize, java.util.List<dev.primordia.core.civ.CityWards.Kind>> kinds =
                (look, size) -> dev.primordia.core.civ.CityGrid.WARDS.stream().map(w -> dev.primordia.core.civ.CityWards.kindOf(look, size, w)).toList();
        var L = dev.primordia.core.civ.CityKit.Look.class;
        boolean all = true, noLandmarkInTown = true;
        for (var look : L.getEnumConstants())
            for (var size : new dev.primordia.core.civ.CitySize[] {dev.primordia.core.civ.CitySize.TOWN, dev.primordia.core.civ.CitySize.CITY}) {
                var ks = kinds.apply(look, size);
                all &= ks.size() == 12 && ks.stream().allMatch(java.util.Objects::nonNull);
                if (size == dev.primordia.core.civ.CitySize.TOWN)
                    noLandmarkInTown &= !ks.contains(dev.primordia.core.civ.CityWards.Kind.MARKET_HALL) && !ks.contains(dev.primordia.core.civ.CityWards.Kind.TEMPLE);
            }
        check("every look fills all twelve wards at town and city size", all);
        check("landmarks (market hall, great temple) wait for city size", noLandmarkInTown);
        var C = dev.primordia.core.civ.CitySize.CITY;
        var martial = kinds.apply(dev.primordia.core.civ.CityKit.Look.MARTIAL, C);
        check("a Martial city has two barracks and two drill yards", java.util.Collections.frequency(martial, dev.primordia.core.civ.CityWards.Kind.BARRACKS) == 2
                && java.util.Collections.frequency(martial, dev.primordia.core.civ.CityWards.Kind.DRILL) == 2);
        var merchant = kinds.apply(dev.primordia.core.civ.CityKit.Look.MERCHANT, C);
        check("a Merchant city has the market hall, warehouses and shop terraces", merchant.contains(dev.primordia.core.civ.CityWards.Kind.MARKET_HALL)
                && java.util.Collections.frequency(merchant, dev.primordia.core.civ.CityWards.Kind.WAREHOUSES) == 2 && merchant.contains(dev.primordia.core.civ.CityWards.Kind.SHOPS));
        var devout = kinds.apply(dev.primordia.core.civ.CityKit.Look.DEVOUT, C);
        check("a Devout city has the great temple, two cloisters, a grove and a graveyard", devout.contains(dev.primordia.core.civ.CityWards.Kind.TEMPLE)
                && java.util.Collections.frequency(devout, dev.primordia.core.civ.CityWards.Kind.CLOISTER) == 2
                && devout.contains(dev.primordia.core.civ.CityWards.Kind.GROVE) && devout.contains(dev.primordia.core.civ.CityWards.Kind.GRAVES));
        var hermit = kinds.apply(dev.primordia.core.civ.CityKit.Look.HERMIT, C);
        check("a Hermit city hides its stockpile: no warehouses or market, and most wards green",
                !hermit.contains(dev.primordia.core.civ.CityWards.Kind.WAREHOUSES) && !hermit.contains(dev.primordia.core.civ.CityWards.Kind.MARKET_YARD)
                        && hermit.stream().filter(x -> x == dev.primordia.core.civ.CityWards.Kind.GROVE || x == dev.primordia.core.civ.CityWards.Kind.GARDENS).count() >= 6);
        check("a Builder town always has a building site", kinds.apply(dev.primordia.core.civ.CityKit.Look.BUILDER, dev.primordia.core.civ.CitySize.TOWN)
                .contains(dev.primordia.core.civ.CityWards.Kind.SITE));
        // Every building stays on its ward (a one-block eave or banner may overhang), at every turn.
        boolean inside = true;
        for (String land : LANDS) for (var look : L.getEnumConstants())
            for (var kind : dev.primordia.core.civ.CityWards.Kind.values())
                for (int turn = 0; turn < 4; turn++) {
                    var p = new dev.primordia.core.civ.CityBuilder.Plan(60);
                    dev.primordia.core.civ.CityWards.build(p, kit(look, land), kind, 0, 0, turn, 3, 5);
                    int[] bad = {0};
                    p.forEach((x, y, z, b) -> { if (x < -1 || x > 14 || z < -1 || z > 14 || y < 0 || y > 24) bad[0]++; });
                    if (bad[0] > 0) { inside = false; System.out.println("  " + land + " " + look + " " + kind + " turn " + turn + " spills " + bad[0]); }
                }
        check("every ward building stays on its 14 x 14 at every turn", inside);
        var wp = new dev.primordia.core.civ.CityBuilder.Plan(60);
        dev.primordia.core.civ.CityWards.build(wp, dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.MERCHANT, null, null),
                dev.primordia.core.civ.CityWards.Kind.WORKSHOP, 0, 0, 0, 3, 5);
        boolean door = true;
        for (int x = 5; x <= 8; x++) for (int y = 1; y <= 4; y++) door &= "air".equals(wp.get(x, y, 8));
        check("the Workshop's door is 4 wide and 4 high, so vehicles can drive out", door && !"air".equals(wp.get(5, 5, 8)));
        // Ward buildings in a whole city face their street: a Merchant city's market hall arcade opens on the avenue.
        var city = dev.primordia.core.civ.CityBuilder.build(dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.MERCHANT, null, null), C, 7);
        check("a city's wards are built, not left as gardens", city.size() > 40000);
    }

    /** A castle in every look and land: whole inside its edge, one gate, a yard and a keep like a city's square and Hall, and ground to stand on where its people do. */
    /** Whether somebody walks from outside a castle into its yard, at head height, with the gate {@code shut} south of its middle closed. */
    private static boolean castleReached(dev.primordia.core.civ.CityBuilder.Plan p, int shut) {
        int n = dev.primordia.core.civ.CastlePlan.HALF + 1, w = 2 * n + 1;
        boolean[] seen = new boolean[w * w];
        java.util.ArrayDeque<int[]> next = new java.util.ArrayDeque<>();
        next.add(new int[] {0, n});
        seen[n * w + 2 * n] = true;
        while (!next.isEmpty()) {
            int[] at = next.poll();
            if (at[0] == 0 && at[1] == 30) return true;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = at[0] + d[0], z = at[1] + d[1];
                if (Math.abs(x) > n || Math.abs(z) > n || seen[(x + n) * w + z + n] || z == shut && Math.abs(x) <= 2) continue;
                String b = p.get(x, 2, z);
                if (b != null && !b.equals("air")) continue;
                seen[(x + n) * w + z + n] = true;
                next.add(new int[] {x, z});
            }
        }
        return false;
    }

    /** Castles beside the cities: how many, how strong, and their day. */
    private static void castleRules() {
        check("7 cities have 3 castles beside them, one in the middle band and two further out", dev.primordia.core.civ.rival.RivalCityRules.castles(7) == 3
                && java.util.Arrays.equals(dev.primordia.core.civ.rival.RivalCityRules.castleQuota(3), new int[] {0, 1, 2}) && dev.primordia.core.civ.rival.RivalCityRules.castles(0) == 0);
        boolean strong = true, better = true;
        for (int level : new int[] {1, 2, 4}) {
            var s = dev.primordia.core.civ.rival.RivalCityRules.castleStart(level);
            var city = new dev.primordia.core.civ.rival.RivalCity(new java.util.UUID(level, 7), "Keepton", new java.util.UUID(0, 1), 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, "minecraft:overworld", 0, 64, 0,
                    level, level, s.citizens(), s.buildings(), s.stock(), 0, -1, java.util.List.of(), "minecraft:wheat", 0, 0, false);
            var castle = city.newCastle();
            strong &= castle.guardsAtMost() == city.guardsAtMost() * 2 / 3 && castle.roster().size() == castle.resting();
            better &= castle.roster().garrison().get(0).rank().compareTo(city.roster().garrison().get(0).rank()) > 0 || city.roster().garrison().get(0).rank() == dev.primordia.core.civ.war.Squad.Rank.VETERAN;
            var fed = dev.primordia.core.civ.rival.RivalCityRules.catchUp(castle, 5);
            var starved = dev.primordia.core.civ.rival.RivalCityRules.catchUp(castle, 5, false, 0);
            check("a castle of level " + level + " eats and never grows", fed.level() == level && fed.citizens() == castle.citizens() && fed.buildings().equals(castle.buildings())
                    && fed.amount(dev.primordia.core.sim.Resource.FOOD) + dev.primordia.core.civ.rival.RivalCityRules.upkeep(castle) >= castle.amount(dev.primordia.core.sim.Resource.FOOD) && starved.amount(dev.primordia.core.sim.Resource.FOOD) < fed.amount(dev.primordia.core.sim.Resource.FOOD));
        }
        check("a castle has room for two thirds of a city's garrison, and better troops", strong && better);
        int half = dev.primordia.core.civ.CastlePlan.HALF + 1, further = dev.primordia.core.civ.rival.VillageRules.further(half);
        boolean apart = true;
        for (int n = 0; n < 40; n++) {
            int[] at = dev.primordia.core.civ.rival.VillageRules.spot(99, n % 2, 2, n, 0, 0, further);
            apart &= Math.hypot(at[0], at[1]) >= half + 70 && dev.primordia.core.civ.rival.VillageRules.fits(at[0], at[1], 0, 0, further, java.util.List.of(), java.util.List.of(), java.util.List.of(), java.util.List.of());
        }
        check("its tribes stand as far from its wall as a city's do", apart && dev.primordia.core.civ.rival.VillageRules.further(dev.primordia.core.civ.rival.RivalCityLayout.USUAL_HALF) == 0);
    }

    /** Who gets a castle, and what a member has of a place given to them. */
    private static void fiefs() {
        double gap = 400, worth = dev.primordia.core.civ.rival.CityWorth.base(true, 2, java.util.List.of()), city = dev.primordia.core.civ.rival.CityWorth.base(2, java.util.List.of());
        check("a castle is worth less than a city", worth < city);
        check("and a quarter more on the table than its bare sum", dev.primordia.core.civ.rival.CityWorth.worth(1_000_000, true, false, false, 1) == Math.round(1.25 * dev.primordia.core.civ.rival.CityWorth.worth(1_000_000, false, false, false, 1)));
        var plain = new dev.primordia.core.civ.rival.FiefRules.Claim(2, 20, 0, false, false, city, 400);
        double m = dev.primordia.core.civ.rival.FiefRules.merit(plain, worth, gap);
        check("who has a castle already stands behind who has none", dev.primordia.core.civ.rival.FiefRules.merit(new dev.primordia.core.civ.rival.FiefRules.Claim(2, 20, 1, false, false, city + worth, 400), worth, gap) < m);
        check("who took it, who rules, who is stronger and who is nearer stand before", dev.primordia.core.civ.rival.FiefRules.merit(new dev.primordia.core.civ.rival.FiefRules.Claim(2, 20, 0, true, false, city, 400), worth, gap) > m
                && dev.primordia.core.civ.rival.FiefRules.merit(new dev.primordia.core.civ.rival.FiefRules.Claim(2, 20, 0, false, true, city, 400), worth, gap) > m
                && dev.primordia.core.civ.rival.FiefRules.merit(new dev.primordia.core.civ.rival.FiefRules.Claim(2, 40, 0, false, false, city, 400), worth, gap) > m
                && dev.primordia.core.civ.rival.FiefRules.merit(new dev.primordia.core.civ.rival.FiefRules.Claim(2, 20, 0, false, false, city, 1200), worth, gap) < m);
        check("only the nearest two places count", dev.primordia.core.civ.rival.FiefRules.away(java.util.List.of(900.0, 100.0, 300.0)) == 200 && dev.primordia.core.civ.rival.FiefRules.away(java.util.List.of()) == 0);
        check("a member has a quarter of what a place pays, and the town never less than the rest", dev.primordia.core.civ.rival.FiefRules.share(300) == 75 && dev.primordia.core.civ.rival.FiefRules.share(3) == 0
                && dev.primordia.core.civ.rival.FiefRules.share(-5) == 0);
        check("it is theirs for 5 days at least", dev.primordia.core.civ.rival.FiefRules.left(10, 10) == 5 && dev.primordia.core.civ.rival.FiefRules.left(10, 14) == 1 && dev.primordia.core.civ.rival.FiefRules.left(10, 30) == 0);
    }

    /** A castle under siege: its one gate, its wall that is no square, the gap in it and who may stand where. */
    private static void castleSiege() {
        int ring = dev.primordia.core.civ.CastlePlan.RING;
        var castle = dev.primordia.core.civ.CitySize.CASTLE;
        check("a castle has one gate, its south one", SiegeRules.Gate.of(castle).equals(java.util.List.of(SiegeRules.Gate.SOUTH))
                && SiegeRules.Gate.of(dev.primordia.core.civ.CitySize.CITY).size() == 4);
        check("its wall is reckoned from itself, not from a square round the bell",
                Math.abs(dev.primordia.core.civ.CastlePlan.out(0, ring)) < 1.5 && dev.primordia.core.civ.CastlePlan.out(0, 0) < -10
                        && dev.primordia.core.civ.CastlePlan.out(0, ring + 10) > 8 && dev.primordia.core.civ.CastlePlan.out(0, -ring) > 0);
        check("each stretch of it faces its own way", dev.primordia.core.civ.CastlePlan.facing(0, ring) == SiegeRules.Gate.SOUTH
                && dev.primordia.core.civ.CastlePlan.facing(-66, 25) == SiegeRules.Gate.WEST && dev.primordia.core.civ.CastlePlan.facing(66, 25) == SiegeRules.Gate.EAST);
        String no = SiegeRules.declareRefusal(true, true, 70, false, false, false, true).orElse("");
        check("a refusal calls a castle a castle", no.contains("castle") && !no.contains("city"));
        check("more guards make the last stand in a castle", SiegeRules.honourGuards(true) > SiegeRules.honourGuards(false));
    }

    static void castles() {
        castleSiege();
        fiefs();
        var size = dev.primordia.core.civ.CitySize.CASTLE;
        int ring = RivalCityLayout.wallRing(size);
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values()) {
            var k = kit(look, land);
            var p = dev.primordia.core.civ.CityBuilder.build(k, size, 7);
            StringBuilder bad = new StringBuilder();
            p.forEach((x, y, z, b) -> { if (Math.max(Math.abs(x), Math.abs(z)) > dev.primordia.core.civ.CastlePlan.HALF) bad.append(" over its edge at ").append(x).append(",").append(z); });
            if (!"air".equals(p.get(0, 1, ring)) || !"air".equals(p.get(0, 3, ring))) bad.append(" no way in");
            int inner = ring - dev.primordia.core.civ.CastlePlan.INNER_GATE;
            if (!castleReached(p, 99)) bad.append(" no way through both gates");
            if (castleReached(p, ring)) bad.append(" a hole in the wall");
            if (castleReached(p, inner)) bad.append(" a way round the inner gate");
            java.util.List<int[]> stand = new java.util.ArrayList<>(dev.primordia.core.civ.CityBuilder.doors(look, size));
            stand.add(RivalCityLayout.NIGHT_DESK);
            stand.add(RivalCityLayout.CHIEF_HALL);
            for (int[] at : stand) for (int y = 1; y <= 2; y++) {
                String b = p.get(at[0], y, at[1]);
                if (b != null && !b.equals("air")) bad.append(" ").append(b).append(" where somebody stands at ").append(at[0]).append(",").append(at[1]);
            }
            for (int[] post : dev.primordia.core.civ.vehicle.SiegeHooks.wallPosts(size)) {
                int up = dev.primordia.core.civ.CityBuilder.perch(k, size, dev.primordia.core.civ.vehicle.SiegeHooks.gatePost(post));
                String under = p.get(post[0], up - 1, post[1]), feet = p.get(post[0], up, post[1]);
                if (under == null || under.equals("air") || feet != null && !feet.equals("air")) bad.append(" no footing on the post at ").append(post[0]).append(",").append(post[1]).append(" ").append(under).append("/").append(feet);
            }
            check(land + " " + look + ": a castle stands whole, with one gate" + bad, bad.isEmpty());
        }
        var gates = dev.primordia.core.civ.war.SiegeRules.Gate.of(size);
        int cells = 0;
        for (int[] c : RivalCityLayout.wallCells(size)) if (RivalCityLayout.wallAt(c[0], c[1], size).orElseThrow() == RivalCityLayout.WallPart.GATE) cells += c[1] == ring ? 1 : 100;
        check("a castle's one gate is to the south", gates.equals(java.util.List.of(dev.primordia.core.civ.war.SiegeRules.Gate.SOUTH)) && cells == 5);
        boolean engines = true;
        for (var t : RivalTrait.values()) for (var e : dev.primordia.core.civ.war.EngineRules.places(size, t, true, 0, 60)) engines &= Math.max(Math.abs(e.dx()), Math.abs(e.dz())) <= ring;
        check("its engines stand on its own wall", engines);
        int in = 0, wide = 0, deep = 0;
        for (int x = -90; x <= 90; x++) for (int z = -90; z <= 90; z++) if (dev.primordia.core.civ.CastlePlan.out(x, z) <= 0) in++;
        for (int i = -90; i <= 90; i++) { boolean w = false, d = false; for (int j = -90; j <= 90; j++) { w |= dev.primordia.core.civ.CastlePlan.out(i, j) <= 0; d |= dev.primordia.core.civ.CastlePlan.out(j, i) <= 0; } if (w) wide++; if (d) deep++; }
        check("it is as large as Bannerlord's, longer than deep, and no square: " + wide + " x " + deep + ", " + in, wide >= 120 && wide <= 245 && deep >= 80 && deep <= 190 && wide > deep && in < 0.92 * wide * deep);
        boolean corners = true;
        for (int[] c : dev.primordia.core.civ.CastlePlan.towers()) corners &= dev.primordia.core.civ.CastlePlan.out(c[0], c[1]) == 0;
        check("every tower stands on the wall", corners);
        var plan = dev.primordia.core.civ.CityBuilder.build(kit(dev.primordia.core.civ.CityKit.Look.HEARTH, LANDS.get(0)), size, 7);
        var outline = new dev.primordia.core.civ.rival.Outline(plan, 32);
        int off = 0;
        for (int x = -108; x <= 108; x++) for (int z = -108; z <= 108; z++) if (outline.out(x, z) != Math.min(33, Math.max(0, dev.primordia.core.civ.CastlePlan.out(x, z) - 4))) off++;
        check("the land is graded round its outline, not round a square: " + off, off == 0);
        var land = dev.primordia.core.civ.rival.CityGround.SQUARE;
        int past = dev.primordia.core.civ.CastlePlan.HALF - dev.primordia.core.civ.CastlePlan.RING + 1, astray = 0;
        for (int x = -108; x <= 108; x++) for (int z = -108; z <= 108; z++)
            if (land.beyond(x, z, CitySize.CASTLE) != dev.primordia.core.civ.CastlePlan.out(x, z) - past) astray++;
        check("whoever asks what a castle covers is told its own outline: " + astray, astray == 0);
        check("and it reaches as far as the ground it claims", land.reach(CitySize.CASTLE) == dev.primordia.core.civ.rival.RivalCityLayout.footprint(CitySize.CASTLE));
        var ways = land.gates(CitySize.CASTLE);
        check("with its one gate south", ways.size() == 1 && ways.getFirst().dz() == dev.primordia.core.civ.CastlePlan.RING && ways.getFirst().outZ() == 1);
        dev.primordia.core.civ.rival.DryLand.Relief hills = (x, z) -> x > 300 ? 10 : x > 100 ? 20 : 40;
        var flat = dev.primordia.core.civ.rival.DryLand.flattest(0, 0, java.util.List.of(), (x, z) -> true, hills, 14, 32, 400);
        var close = dev.primordia.core.civ.rival.DryLand.flattest(0, 0, java.util.List.of(), (x, z) -> true, hills, 14, 32, 20);
        check("a wide place goes to flat ground if any is near, else to the flattest, never to a cliff", flat.orElseThrow()[0] > 300 && close.orElseThrow()[0] > 100
                && dev.primordia.core.civ.rival.DryLand.flattest(0, 0, java.util.List.of(), (x, z) -> true, (x, z) -> 40, 14, 32, 20).isEmpty());
        // The same search with the ground read elsewhere: the same answer, and an end where nothing fits.
        var slow = new dev.primordia.core.civ.rival.DryLand.Search(0, 0, java.util.List.of(), (x, z) -> true, 14, 32, 400);
        while (!slow.over()) slow.next().ifPresent(at -> slow.saw(at, hills.at(at[0], at[1])));
        check("a search whose ground is read elsewhere finds the same", java.util.Arrays.equals(slow.found().orElseThrow(), flat.orElseThrow()));
        var none = new dev.primordia.core.civ.rival.DryLand.Search(0, 0, java.util.List.of(), (x, z) -> true, 14, 32, 3);
        int steps = 0;
        for (; !none.over(); steps++) none.next().ifPresent(at -> none.saw(at, dev.primordia.core.civ.rival.DryLand.WET));
        check("water is no look, and a search that finds nothing ends", none.found().isEmpty() && steps == dev.primordia.core.civ.rival.DryLand.SPOTS);
        check("two wide places keep their banks apart, two cities what they always kept", RivalCityRules.apart(43, 43) == 256 && RivalCityRules.apart(140, 140) == 390
                && !RivalCityRules.spaced(0, 0, 77, java.util.List.of(new int[] {320, 0, 140}), java.util.List.of(), java.util.List.of())
                && RivalCityRules.spaced(0, 0, 77, java.util.List.of(new int[] {330, 0, 140}), java.util.List.of(), java.util.List.of()));
        castleRules();
        check("no town is ever a castle", dev.primordia.core.civ.CitySize.of(new dev.primordia.core.civ.CitySize.State(5, 500, 9, 9)) == dev.primordia.core.civ.CitySize.CITY
                && size.next() == size && !dev.primordia.core.civ.CitySize.TOWNS.contains(size));
    }

    static void cityBuilder() {
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
                var k = kit(look, land);
                var p = dev.primordia.core.civ.CityBuilder.build(k, size, 7);
                int[] far = {0};
                p.forEach((x, y, z, b) -> far[0] = Math.max(far[0], Math.max(Math.abs(x), Math.abs(z))));
                boolean ok = p.size() > 2000 && far[0] <= (size == dev.primordia.core.civ.CitySize.VILLAGE ? 22 : dev.primordia.core.civ.CityBuilder.WALLED_HALF)
                        && "air".equals(p.get(0, 1, -14)) && p.get(0, 0, 0) != null;
                if (size != dev.primordia.core.civ.CitySize.VILLAGE)
                    ok &= "air".equals(p.get(0, 1, 38)) && "air".equals(p.get(38, 2, 0)) && p.get(10, 2, 39) != null && !"air".equals(p.get(10, 2, 39));
                check(land + " " + look + " " + size + ": built inside its edge, the Hall's gate and the wall's gates open", ok);
            }
        cityWalls();
        townWall();
        townGardens();
        cityPlans();
        union();
        townLooks();
        buildingLevels();
        townPalettes();
        townDress();
        townLevels();
        greatCity();
        capital();
        cityDress();
        var h = dev.primordia.core.civ.CityBuilder.heights(dev.primordia.core.civ.CityKit.Look.BUILDER, dev.primordia.core.civ.CitySize.CITY);
        var hm = dev.primordia.core.civ.CityBuilder.heights(dev.primordia.core.civ.CityKit.Look.HERMIT, dev.primordia.core.civ.CitySize.TOWN);
        check("Builder halls are tallest, Hermit houses lowest", h.hall() == 4 && h.front() == 4 && hm.front() == 1 && hm.hall() == 1);
    }

    /** Whether a number is this at levels 1, 2 and 3. */
    private static boolean byLevel(java.util.function.IntToDoubleFunction f, double one, double two, double three) {
        return f.applyAsDouble(1) == one && f.applyAsDouble(2) == two && f.applyAsDouble(3) == three;
    }

    private static TownBuilding.Placed standing(TownBuilding k, int ez, int level) {
        return new TownBuilding.Placed(k, new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, ez), java.util.UUID.randomUUID(), true).atLevel(level);
    }

    /** Levels 2 and 3 of a town's buildings (civ-exact-spore step 12). */
    static void buildingLevels() {
        java.util.function.BiFunction<TownBuilding, Integer, java.util.List<TownBuilding.Placed>> one = (k, l) -> java.util.List.of(standing(k, 0, l));
        check("a House holds 4, 6, then 8", byLevel(l -> TownEffects.extraCitizens(one.apply(TownBuilding.HOUSE, l)), 4, 6, 8));
        check("a Playhouse entertains half again as many each level", byLevel(l -> TownEffects.leisure(one.apply(TownBuilding.PLAYHOUSE, l)), 1, 1.5, 2));
        check("so do a Works' jobs", byLevel(l -> TownEffects.jobs(one.apply(TownBuilding.WORKS, l)), 5, 7, 10));
        check("a Barracks its guard posts", byLevel(l -> TownEffects.guardPosts(one.apply(TownBuilding.BARRACKS, l)), 4, 6, 8));
        check("a Granary its store", byLevel(l -> TownEffects.foodCap(300, one.apply(TownBuilding.GRANARY, l)), 600, 750, 900));
        check("a Market earns more by itself", byLevel(l -> dev.primordia.core.civ.TownIncome.trade(one.apply(TownBuilding.MARKET, l), 3), 0, 50, 100));
        check("a Watchtower shoots further, and the best sees raids sooner", byLevel(TownEffects::towerRange, 24, 32, 40)
                && byLevel(l -> TownEffects.raidWarningDusks(one.apply(TownBuilding.WATCHTOWER, l)), 1, 1, 2) && TownEffects.raidWarningDusks(java.util.List.of()) == 0);
        var home = standing(TownBuilding.HOUSE, 1, 1);
        check("a Works beside a House earns more, whichever came first",
                byLevel(l -> TownEffects.links(java.util.List.of(standing(TownBuilding.WORKS, 0, l), home), 3).stream().mapToDouble(TownEffects.Link::credits).sum(), 800, 1200, 1600)
                        && byLevel(l -> TownEffects.links(java.util.List.of(home, standing(TownBuilding.WORKS, 0, l)), 3).stream().mapToDouble(TownEffects.Link::credits).sum(), 800, 1200, 1600));

        var middle = java.util.List.of(new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1));
        var both = java.util.List.of(standing(TownBuilding.HOUSE, 0, 1), standing(TownBuilding.HOUSE, 2, 1));
        var ties = TownEffects.ties(both, middle, TownBuilding.WORKS, 3);
        check("a Works between two Houses is tied to each for 400", ties.size() == 2 && ties.stream().allMatch(t -> t.by() != null && t.credits() == 400));
        check("a Works far from every House is tied to nothing", TownEffects.ties(java.util.List.of(), middle, TownBuilding.WORKS, 3).isEmpty());
        check("a Playhouse is tied to a House for its mood", TownEffects.ties(both.subList(0, 1), middle, TownBuilding.PLAYHOUSE, 3).stream().anyMatch(t -> t.mood() > 0 && t.credits() == 0));
        check("a Works is tied to a Playhouse for the worse", TownEffects.ties(java.util.List.of(standing(TownBuilding.PLAYHOUSE, 0, 1)), middle, TownBuilding.WORKS, 3).stream().anyMatch(t -> t.mood() < 0));

        var house = standing(TownBuilding.HOUSE, 0, 2);
        var up = house.refit(java.util.UUID.randomUUID(), "x");
        check("while it is raised it stays what it was", up.level() == 2 && up.done() && up.finished(3).level() == 3 && !up.finished(3).refitting());
        check("a wrecked building does nothing, and is what it was once repaired", TownEffects.extraCitizens(java.util.List.of(house.damaged())) == 0 && house.damaged().finished().level() == 2);
        check("decorations and the Spire have one level", !BuildingLevels.has(TownBuilding.GARDEN) && !BuildingLevels.has(TownBuilding.SPIRE) && !BuildingLevels.has(TownBuilding.SHAPER)
                && standing(TownBuilding.GARDEN, 0, 3).level() == 1 && standing(TownBuilding.HOUSE, 0, 9).level() == 3 && standing(TownBuilding.HOUSE, 0, -1).level() == 1);

        boolean ordered = true, tiers = true, said = true;
        var order = java.util.List.of(TownBuilding.PLAYHOUSE, TownBuilding.WORKS, TownBuilding.HOUSE, TownBuilding.WATCHTOWER);
        for (int l = 1; l < BuildingLevels.MAX; l++) for (int i = 1; i < order.size(); i++)
            ordered &= BuildingLevels.next(order.get(i - 1), l).orElseThrow().materials() < BuildingLevels.next(order.get(i), l).orElseThrow().materials();
        for (TownBuilding k : TownBuilding.values()) {
            tiers &= BuildingLevels.next(k, BuildingLevels.MAX).isEmpty() && BuildingLevels.next(k, 1).isPresent() == BuildingLevels.has(k);
            if (!BuildingLevels.has(k)) continue;
            tiers &= BuildingLevels.next(k, 1).get().item().equals("minecraft:iron_ingot") && BuildingLevels.next(k, 2).get().item().equals("minecraft:diamond");
            said &= !BuildingLevels.gives(k, 2).isEmpty() && !BuildingLevels.gives(k, 2).equals(BuildingLevels.gives(k, 3));
        }
        check("a town holds the levels it could pay for", BuildingLevels.most(TownBuilding.HOUSE, 2) == 1 && BuildingLevels.most(TownBuilding.HOUSE, 3) == 2
                && BuildingLevels.most(TownBuilding.HOUSE, 4) == 2 && BuildingLevels.most(TownBuilding.HOUSE, 5) == 3 && BuildingLevels.most(TownBuilding.SPIRE, 5) == 1);
        check("the prices keep Spore's order at every level", ordered);
        check("iron, then diamond, then no more", tiers);
        check("each level says what it gives", said);

        // Every building at every level: an id that reads back, the same shape, and a look of its own.
        java.util.Map<String, dev.primordia.core.work.Blueprint> bases = new java.util.LinkedHashMap<>(TownForms.all());
        for (String land : dev.primordia.core.civ.Land.SHIPPED) for (var look : CityKit.Look.values()) for (TownBuilding k : TownBuilding.values()) for (boolean ward : new boolean[] {false, true}) {
            if (ward ? !TownForms.wardSized(k) : !TownForms.plotForm(k)) continue;
            var form = new TownForms.Form(k, TownForms.paletteOn(land, look, null), ward, 0, TownForms.STOREYS);
            bases.put(form.id(), form.blueprint());
        }
        for (TownBuilding k : TownBuilding.values()) if (BuildingLevels.has(k)) bases.put(k.blueprint(), plain(k));
        java.util.List<String> wrong = new java.util.ArrayList<>();
        for (var e : bases.entrySet()) {
            var was = e.getValue();
            for (int l = 2; l <= BuildingLevels.MAX; l++) {
                String id = BuildingLevels.id(e.getKey(), l);
                if (BuildingLevels.levelOf(id) != l || !BuildingLevels.baseOf(id).equals(e.getKey()) || !BuildingLevels.id(id, 1).equals(e.getKey())) wrong.add(id + " doesn't read back");
                var now = BuildingLevels.dress(e.getKey(), was, l);
                int other = 0;
                boolean shape = now.cells().size() == was.cells().size();
                for (int i = 0; shape && i < now.cells().size(); i++) {
                    var a = was.cells().get(i);
                    var b = now.cells().get(i);
                    shape = a.x() == b.x() && a.y() == b.y() && a.z() == b.z() && a.isAir() == b.isAir();
                    if (!a.block().equals(b.block())) other++;
                }
                if (!shape) wrong.add(id + " has another shape");
                if (other < 4) wrong.add(id + " looks the same: " + other);
                // What stands is the town's own form built grander, or this one's walls trimmed.
                if (TownForms.parse(e.getKey()).isEmpty()) continue;
                var grand = BuildingLevels.raised(id, was);
                if (grand.sizeY() < was.sizeY() || grand.cells().size() <= was.cells().size()) wrong.add(id + " is no grander");
                if (!grand.cells().equals(BuildingLevels.raised(id, was).cells())) wrong.add(id + " isn't the same twice");
                if (l == 3 && now.cells().equals(BuildingLevels.dress(e.getKey(), was, 2).cells())) wrong.add(id + " looks like level 2");
            }
        }
        check("every building keeps its shape at every level and looks different: " + wrong, wrong.isEmpty());
        // One that hangs from nothing falls. The plain Houses' do, but an id names one blueprint for good (LAND_FREE).
        java.util.Set<String> falls = new java.util.TreeSet<>();
        for (String id : TownForms.all().keySet()) for (String end : java.util.List.of("", "/v1", "/v2", "/v3", "/s3")) {
            var form = TownForms.parse(id + end);
            if (form.isEmpty()) continue;
            for (int l = 2; l <= BuildingLevels.MAX; l++) {
                var bp = BuildingLevels.raised(BuildingLevels.id(id + end, l), form.get().blueprint());
                java.util.Map<java.util.List<Integer>, String> at = new java.util.HashMap<>();
                bp.cells().forEach(c -> at.put(java.util.List.of(c.x(), c.y(), c.z()), c.id()));
                for (var c : bp.cells()) if (c.block().contains("hanging=true") && at.getOrDefault(java.util.List.of(c.x(), c.y() + 1, c.z()), "minecraft:air").equals("minecraft:air"))
                    falls.add(id + end + " level " + l);
            }
        }
        check("every lamp in a raised building hangs from something: " + falls, falls.isEmpty());
        check("an ordinary id has level 1", BuildingLevels.levelOf("primordia:town_house") == 1 && BuildingLevels.levelOf("primordia:other/l2") == 1 && BuildingLevels.levelOf(null) == 1);
        var problems = new java.util.ArrayList<String>();
        var read = LevelTuning.read(java.util.Map.of("iron", 3.0, "sight", 500.0, "more", -1.0, "nonsense", 1.0), problems);
        check("the level numbers are read from the file within sense, a wrong name is told", read.iron() == 3 && read.sight() == 16 && read.more() == 0
                && read.diamonds() == LevelTuning.USUAL.diamonds() && problems.size() == 1);
    }

    /** A kind's own blueprint, for a single plot. */
    private static dev.primordia.core.work.Blueprint plain(TownBuilding k) {
        try (var in = new java.io.InputStreamReader(CivTests.class.getResourceAsStream("/data/primordia/blueprints/town_" + k.id + ".json"))) {
            var o = com.google.gson.JsonParser.parseReader(in).getAsJsonObject();
            java.util.Map<String, String> palette = new java.util.LinkedHashMap<>();
            o.getAsJsonObject("palette").entrySet().forEach(e -> palette.put(e.getKey(), e.getValue().getAsString()));
            java.util.List<java.util.List<String>> layers = new java.util.ArrayList<>();
            for (var l : o.getAsJsonArray("layers")) {
                java.util.List<String> rows = new java.util.ArrayList<>();
                l.getAsJsonArray().forEach(r -> rows.add(r.getAsString()));
                layers.add(rows);
            }
            return dev.primordia.core.work.Blueprint.of(k.displayName, palette, layers, null);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** A town's look: any of the six, in its biome's wood. */
    static void townLooks() {
        var H = dev.primordia.core.civ.CityKit.Look.HEARTH;
        var M = dev.primordia.core.civ.CityKit.Look.MARTIAL;
        check("Timber palettes are just the wood, as before", dev.primordia.core.civ.TownForms.palette(H, "spruce").equals("spruce")
                && dev.primordia.core.civ.TownForms.id(dev.primordia.core.civ.TownBuilding.HOUSE, "spruce", false).equals("primordia:town_form/house_spruce"));
        String pal = dev.primordia.core.civ.TownForms.palette(M, "spruce");
        check("A trait palette names its look", pal.equals("martial:spruce") && dev.primordia.core.civ.TownForms.look(pal) == M
                && dev.primordia.core.civ.TownForms.woodOf(pal).equals("spruce") && dev.primordia.core.civ.TownForms.kit(pal).look() == M);
        check("A trait form has its own id", dev.primordia.core.civ.TownForms.id(dev.primordia.core.civ.TownBuilding.GRANARY, pal, true)
                .equals("primordia:town_form/granary_ward_martial_spruce"));
        check("A Merchant town in the plains builds in dark oak", dev.primordia.core.civ.TownForms.paletteIn("minecraft:plains",
                dev.primordia.core.civ.CityKit.Look.MERCHANT).equals("merchant:dark_oak"));
        var all = dev.primordia.core.civ.TownForms.all();
        check("Every look has every form in every wood", all.size() == 6 * 7 * 8 && all.containsKey("primordia:town_form/house_martial_spruce")
                && all.containsKey("primordia:town_form/house_oak"));
        var timber = dev.primordia.core.civ.TownWall.kit("oak");
        var martial = dev.primordia.core.civ.TownWall.kit("martial:oak");
        var T = dev.primordia.core.civ.CitySize.TOWN;
        dev.primordia.core.civ.TownRampart.Land level = (x, z) -> 0;
        var lands = java.util.Map.of(T, level);
        var old = dev.primordia.core.civ.TownWall.plan(timber, T, level);
        var walls = dev.primordia.core.civ.TownWall.before(martial, T, java.util.List.of(timber), lands);
        var before = dev.primordia.core.civ.TownWall.earlier(walls);
        check("A new look's wall may go up over the old look's", before.containsKey(dev.primordia.core.civ.CityBuilder.Plan.keyOf(10, 1, 39))
                && before.get(dev.primordia.core.civ.CityBuilder.Plan.keyOf(10, 1, 39)).contains(dev.primordia.core.civ.TownWall.id(old.get(10, 1, 39))));
        var now = dev.primordia.core.civ.TownWall.plan(martial, T, level);
        check("and the old look's leftovers come down", dev.primordia.core.civ.TownWall.outgrown(now, walls).stream()
                .allMatch(sp -> now.get(sp.x(), sp.y(), sp.z()) == null)
                && !dev.primordia.core.civ.TownWall.outgrown(now, dev.primordia.core.civ.TownWall.before(martial, T, java.util.List.of(dev.primordia.core.civ.TownWall.kit("hermit:oak")), lands)).isEmpty() && dev.primordia.core.civ.TownWall.outgrown(now, dev.primordia.core.civ.TownWall.before(martial, T, java.util.List.of(), lands)).isEmpty());
    }

    /** A gate's columns are kept together, roof and all, so that it goes up in one go. */
    static void wholeGates() {
        boolean four = true, whole = true, once = true;
        for (CityKit.Look look : CityKit.Look.values()) for (CitySize size : CitySize.TOWNS) {
            CityKit k = CityKit.of(look, null, null);
            var plan = TownWall.plan(k, size, (x, z) -> 0);
            var columns = TownWall.columns(plan);
            var gates = TownWall.gates(columns, k, size);
            four &= gates.size() == (look == CityKit.Look.BUILDER && size != CitySize.VILLAGE ? 7 : 4);
            java.util.Set<Long> in = new java.util.HashSet<>();
            for (var g : gates) for (var c : g) once &= in.add(TownWall.key(c.x(), c.z()));
            // No roof goes on past a gate's edge.
            int reach = in.stream().mapToInt(c -> Math.min(Math.abs((int) (c >> 32)), Math.abs(c.intValue()))).max().orElse(0);
            for (var c : columns) if (Math.min(Math.abs(c.x()), Math.abs(c.z())) == reach + 1)
                for (var s : c.spots()) whole &= !s.block().startsWith(k.roofStair("north", false).split("\\[")[0]) || s.block().contains("half=top");
        }
        check("Every wall has its gates, a Builder's inner ones apart", four);
        check("and a column is in one gate", once);
        check("A gate takes in all of its roof", whole);
    }

    /** A land's style rides on the wood, has ids of its own, and leaves every form from before it as it was. */
    static void landForms() {
        var M = CityKit.Look.MARTIAL;
        var H = CityKit.Look.HEARTH;
        String cyan = TownForms.paletteOn("desert", M, "cyan");
        check("A land rides on the wood", cyan.equals("martial:birch@desert:cyan") && TownForms.paletteOn("desert", H, null).equals("birch@desert")
                && TownForms.paletteOn("desert", H, "cyan").equals("hearth:birch@desert:cyan") && TownForms.paletteOn("desert", M, "red").equals("martial:birch@desert"));
        check("and reads back", TownForms.look(cyan) == M && TownForms.woodOf(cyan).equals("birch") && TownForms.landOf(cyan).equals("desert")
                && "cyan".equals(TownForms.colourOf(cyan)) && TownForms.landOf("martial:birch:cyan").isEmpty() && TownForms.landOf("birch@nowhere").isEmpty()
                && TownForms.landOf(TownForms.recoloured(cyan, "lime")).equals("desert") && TownForms.woodOf("birch@desert").equals("birch"));
        check("A building in a land's style has one more word in its id",
                new TownForms.Form(dev.primordia.core.civ.TownBuilding.HOUSE, cyan, false, 1, TownForms.STOREYS).id().equals("primordia:town_form/house_martial_birch/desert/cyan/v1"));
        boolean back = true, sized = true;
        for (String land : dev.primordia.core.civ.Land.SHIPPED) for (var look : CityKit.Look.values()) for (String colour : new String[] {null, "cyan"})
            for (var kind : dev.primordia.core.civ.TownBuilding.values()) for (boolean ward : new boolean[] {false, true}) {
                if (ward ? !TownForms.wardSized(kind) : !TownForms.plotForm(kind)) continue;
                var form = new TownForms.Form(kind, TownForms.paletteOn(land, look, colour), ward, 0, TownForms.STOREYS);
                back &= TownForms.parse(form.id()).filter(form::equals).isPresent();
                var bp = form.blueprint();
                sized &= bp.sizeX() == (ward ? TownForms.WARD : TownForms.LOT) && bp.sizeZ() == bp.sizeX();
            }
        check("Every form on every land reads back and keeps to its ground", back && sized);
        boolean steps = true;
        for (var look : CityKit.Look.values()) for (int variant = 0; variant < TownForms.VARIANTS; variant++) {
            java.util.Map<String, String> at = new java.util.HashMap<>();
            new TownForms.Form(dev.primordia.core.civ.TownBuilding.HOUSE, TownForms.paletteOn("swamp", look, null), false, variant, TownForms.STOREYS).blueprint().cells()
                    .forEach(c -> at.put(c.x() + "," + c.y() + "," + c.z(), c.block().replace("minecraft:", "")));
            boolean one = false;
            int front = at.keySet().stream().mapToInt(c -> Integer.parseInt(c.split(",")[2])).min().orElseThrow();
            for (var e : at.entrySet()) if (e.getValue().contains("_door[") && e.getValue().contains("half=lower")) {
                String[] c = e.getKey().split(",");
                int x = Integer.parseInt(c[0]), y = Integer.parseInt(c[1]), z = Integer.parseInt(c[2]);
                one = z == front + 1 && at.getOrDefault(x + "," + (y - 1) + "," + front, "").contains("_stairs") && at.getOrDefault(x + "," + y + "," + front, "").equals("air")
                        && at.getOrDefault(x + "," + (y + 1) + "," + front, "").equals("air") && !passable(at.get(x + "," + (y - 1) + "," + z)) && passable(at.get(x + "," + y + "," + (z + 1)));
            }
            steps &= one;
        }
        check("A House in the marsh has a stair up to a door that opens onto clear floor", steps);
        boolean thatched = true, walks = true, clear = true;
        int[] over = {0}, trees = {0, 0};
        for (var look : CityKit.Look.values()) for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
            int[] straw = new int[2];
            CityBuilder.build(kit(look, "savanna"), size, 7).forEach((x, y, z, b) -> { if (b.startsWith("hay_block")) straw[0]++; if (b.contains("waterlogged=false")) straw[1]++; });
            thatched &= straw[0] > 200 && straw[1] == 0;
            if (size == dev.primordia.core.civ.CitySize.VILLAGE) continue;
            for (String land : List.of("taiga", "savanna", "jungle")) {
                CityBuilder.Plan wall = dev.primordia.core.civ.TownRampart.flat(kit(look, land), size);
                for (int along = CityGrid.AVENUE + 6; along < CityGrid.AVENUE + 9; along++)
                    for (int in = 0; in < 6; in++) for (int y = 3; y < 8; y++) {
                        String b = wall.get(along, y, -wall.half + in);
                        walks &= b == null || !b.startsWith("moss_block") && !b.startsWith("hay_block");
                    }
            }
            CityBuilder.Plan jungle = CityBuilder.build(kit(look, "jungle"), size, 7);
            for (int seed = 7; seed < 10; seed++) {
                CityBuilder.Plan grown = seed == 7 ? jungle : CityBuilder.build(kit(look, "jungle"), size, seed);
                // A verge's tree goes unbroken from the ground to its crown, not up through a roof.
                for (int side : new int[] {-3, 3}) for (int far : new int[] {-26, -15, 15, 26}) for (int turn = 0; turn < 2; turn++) {
                    int x = turn == 0 ? side : far, z = turn == 0 ? far : side;
                    if (!"jungle_log[axis=y]".equals(grown.get(x, 7, z))) continue;
                    trees[0]++;
                    for (int y = 1; y <= 10; y++) if (!"jungle_log[axis=y]".equals(grown.get(x, y, z))) trees[1]++;
                }
                grown.forEach((x, y, z, b) -> {
                    if (Math.max(Math.abs(x), Math.abs(z)) <= CityGrid.WALL_STREET || !b.startsWith("jungle_leaves")) return;
                    String under = grown.get(x, y - 1, z);
                    if (under == null || !under.startsWith("moss_block")) over[0]++;
                });
            }
            for (int a = -CityGrid.AVENUE; a <= CityGrid.AVENUE; a++) for (int d = CityGrid.SQUARE + 1; d < CityGrid.WARDS_OUT; d++) for (int y = 1; y <= 4; y++)
                clear &= jungle.get(a, y, d) == null || !jungle.get(a, y, d).contains("jungle") && !jungle.get(a, y, d).startsWith("bamboo");
        }
        check("In the savanna every roof is thatch", thatched);
        check("Nothing grows on a wall's walk", walks);
        check("The jungle's tall trees stand clear of the roofs beside them: " + trees[0] + ", " + trees[1], trees[0] > 0 && trees[1] == 0);
        check("No tree's crown hangs over the wall: " + over[0], over[0] == 0);
        check("The jungle's bridges leave the avenues open under them", clear);
        check("The words of an id come in one order", TownForms.parse("primordia:town_form/house_martial_birch/cyan/desert").isEmpty());
        check("The plains have no style of their own", dev.primordia.core.civ.Land.at("minecraft:plains").isEmpty() && dev.primordia.core.civ.Land.named("plains").isEmpty());
        check("Every land in use is one there is", dev.primordia.core.civ.Land.SHIPPED.stream().allMatch(l -> dev.primordia.core.civ.Land.named(l).isPresent()));
        for (var land : dev.primordia.core.civ.Land.ALL)
            check("No id names a land that may still change: " + land.name(), dev.primordia.core.civ.Land.SHIPPED.contains(land.name())
                    == TownForms.parse("primordia:town_form/house_martial_birch/" + land.name()).isPresent());
        var choice = new dev.primordia.core.civ.TownDress.Choice(M, "cyan", true);
        check("A choice carries the land's style, which costs nothing", dev.primordia.core.civ.TownDress.Choice.read(choice.write()).filter(choice::equals).isPresent()
                && dev.primordia.core.civ.TownDress.Choice.read("martial:cyan").filter(choice.withLand(false)::equals).isPresent()
                && dev.primordia.core.civ.TownDress.Choice.read("martial:cyan:sea").isEmpty() && choice.cost(choice.withLand(false)) == 0
                && choice.cost(choice.withLook(M, "red")) > 0);
        var level = (dev.primordia.core.civ.TownRampart.Land) (x, z) -> 0;
        var T = dev.primordia.core.civ.CitySize.TOWN;
        check("A wall in the land's style may go up over the same look's without it", !dev.primordia.core.civ.TownWall.before(TownForms.kit("martial:birch@desert"), T,
                java.util.List.of(TownForms.kit("martial:birch")), java.util.Map.of(T, level)).isEmpty());
        check("Every building a town could stand in before the land styles is still built block for block the same", LAND_FREE.equals(landFree()));
        LAND_BUILT.forEach((land, digest) -> check("Every building in the style of the " + land + " is still built block for block the same: " + landBuilt(land), digest.equals(landBuilt(land))));
        String grand = grandForms();
        check("Every raised building is still built block for block the same: " + grand, GRAND.equals(grand));
        LAND_RAISED.forEach((land, digest) -> check("and so is every one of the " + land + " at levels 2 and 3: " + landRaised(land), digest.equals(landRaised(land))));
        check("Every land in use has its digest", LAND_BUILT.keySet().equals(dev.primordia.core.civ.Land.SHIPPED) && LAND_RAISED.keySet().equals(dev.primordia.core.civ.Land.SHIPPED));
    }

    /** No land, and each in use: what holds for a building holds for it in every land's style. */
    private static final java.util.List<String> LANDS = java.util.stream.Stream.concat(java.util.stream.Stream.of(""), dev.primordia.core.civ.Land.SHIPPED.stream().sorted()).toList();

    private static CityKit kit(CityKit.Look look, String land) {
        return CityKit.of(look, null, null).on(dev.primordia.core.civ.Land.named(land).orElse(null));
    }

    /** What {@link #landFree} was before there were land styles. An id names one blueprint for good, so this never changes. */
    private static final String LAND_FREE = "db04c6ac238eb51a9bc981a861a36270757f8da53c6a574b2cb50412ae66ed5a";

    /** What {@link #landBuilt} was when each land came into use. Its ids name what they built then for good, so these never change. */
    private static final java.util.Map<String, String> LAND_BUILT = java.util.Map.of("desert", "d1361be716c03383073d263cb777ce7970cfd2fa32f6a74db687bf554768137f",
            "snow", "da93c78c2ddc9bcd6b0f6aef8519192424340b3b1147202a61c146e59f1f0a9a", "swamp", "a8172e66576756be38fd1dfe2b32da5f80b3f8adbb4d6c16652b8311ecdaafc2",
            "taiga", "8050c444d06ae0b416f8b9bec5e6449ce629b01695b8dcd8356df51bae19f1cd",
            "savanna", "cd6fcdf5cd347d803236639f75d713b52afaa97dafb4a2b96eb3dd67d847f328",
            "jungle", "3fee456c33e0a36a43f773aba498407ce9a3627bf80b2d63f31ac138ebb657c1");

    /** A digest of every form in a land's style. */
    private static String landBuilt(String land) {
        return built(java.util.Arrays.stream(CityKit.Look.values()).flatMap(l -> colours().map(c -> TownForms.paletteOn(land, l, c))).toList(), 1);
    }

    /** The same at levels 2 and 3. */
    private static final java.util.Map<String, String> LAND_RAISED = java.util.Map.of("desert", "9113e067e605bf5fc0b7c6e6917de456e0ad695ba6b7c98deeba056a5ce5633e",
            "snow", "4f46d6758117e43480f4ee898f6eff4d99fb7cfbe44b8a0cac0718dc48fe942b", "swamp", "41413d264254ba9414078e398b20db5a81059d4189dc5d2f8113c3e9f1b4ebf8",
            "taiga", "701d3c4572306ab6a1bfd353a1f1512364295f0d34b6bb4a3b6901a9c1e7aa16",
            "savanna", "bd67397494ad97a0a4a4213df2544b29fd1bfef3504a56c6259c499b81b39f10",
            "jungle", "9f1be429ea2a6b95a9530d425da9a9610ef91eaf81e2efd74decff1e7fdc39d1");

    /** A digest of every raised form in its new look: each look, wood, land, kind, sort and height, and every coat. */
    private static final String GRAND = "11413f7ba945c3da2842be2a3ad714fb3f0217fa906ad0bea33df0f2af5ec2d1";

    private static String grandForms() {
        try {
            var sum = java.security.MessageDigest.getInstance("SHA-256");
            java.util.List<String> palettes = new java.util.ArrayList<>();
            for (var look : CityKit.Look.values()) {
                for (String wood : TownForms.WOODS) palettes.add(TownForms.palette(look, wood));
                palettes.add(TownForms.palette(look, "oak", "cyan"));
                for (String land : new java.util.TreeSet<>(LAND_RAISED.keySet())) palettes.add(TownForms.paletteOn(land, look, null));
            }
            boolean over = true, under = true;
            for (String palette : palettes) for (var kind : dev.primordia.core.civ.TownBuilding.values()) {
                java.util.List<TownForms.Form> forms = new java.util.ArrayList<>();
                if (TownForms.wardSized(kind)) forms.add(new TownForms.Form(kind, palette, true, 0, TownForms.STOREYS));
                if (TownForms.plotForm(kind)) for (int v = 0; v < TownForms.VARIANTS; v++) for (int s = TownForms.STOREYS; s <= TownForms.TALL; s++) forms.add(new TownForms.Form(kind, palette, false, v, s));
                for (var form : forms) {
                    var low = form.blueprint();
                    for (int level = 2; level <= 3; level++) for (int x = 0; x < (form.variant() == 0 && form.storeys() == TownForms.STOREYS && !form.ward() ? 8 : 1); x++) {
                        String id = dev.primordia.core.civ.BuildingLevels.id(form.id(), level, new CityPlan.Plot(CityPlan.Quarter.NORTH_EAST, x, 0));
                        var bp = dev.primordia.core.civ.BuildingLevels.raised(id, low);
                        sum.update((id + "\n" + bp.name() + bp.cells() + java.util.Arrays.toString(bp.anchor())).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        int half = form.ward() ? TownForms.WARD / 2 : TownForms.LOT / 2;
                        for (var c : bp.cells()) {
                            boolean out = c.z() < -half;
                            over &= c.x() >= -half && c.x() <= half && c.z() <= half && c.z() >= -half - (form.ward() ? 0 : 1);
                            under &= !out || c.y() >= 3 && !c.isAir();
                        }
                    }
                }
            }
            check("A raised building keeps to its plot, but for what a House hangs over the street", over);
            check("People walk under what hangs over the street", under);
            return java.util.HexFormat.of().formatHex(sum.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String landRaised(String land) {
        return built(java.util.Arrays.stream(CityKit.Look.values()).map(l -> TownForms.paletteOn(land, l, null)).toList(), 2, 3);
    }

    /** A digest of every form without a land: each look, wood, colour, kind, sort and height, by id and block. */
    private static String landFree() {
        return built(java.util.Arrays.stream(CityKit.Look.values()).flatMap(l -> TownForms.WOODS.stream().flatMap(w -> colours().map(c -> TownForms.palette(l, w, c)))).toList(), 1);
    }

    /** Every colour a look can have, and its own. */
    private static java.util.stream.Stream<String> colours() {
        java.util.List<String> out = new java.util.ArrayList<>(TownForms.COLOURS);
        out.add(null);
        return out.stream();
    }

    private static String built(java.util.List<String> palettes, int... levels) {
        try {
            var sum = java.security.MessageDigest.getInstance("SHA-256");
            for (String palette : palettes) for (var kind : dev.primordia.core.civ.TownBuilding.values()) {
                java.util.List<TownForms.Form> forms = new java.util.ArrayList<>();
                if (TownForms.wardSized(kind)) forms.add(new TownForms.Form(kind, palette, true, 0, TownForms.STOREYS));
                if (TownForms.plotForm(kind)) for (int v = 0; v < TownForms.VARIANTS; v++)
                    for (int s = TownForms.STOREYS; s <= TownForms.TALL; s++) forms.add(new TownForms.Form(kind, palette, false, v, s));
                for (var form : forms) for (int level : levels) {
                    var bp = dev.primordia.core.civ.BuildingLevels.dress(form.id(), TownForms.parse(form.id()).orElseThrow().blueprint(), level);
                    sum.update((form.id() + "\n" + bp.name() + bp.cells() + java.util.Arrays.toString(bp.anchor())).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            return java.util.HexFormat.of().formatHex(sum.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A look and a colour make a palette, and every form in it has an id of its own that reads back. */
    static void townPalettes() {
        var B = dev.primordia.core.civ.TownBuilding.HOUSE;
        var looks = dev.primordia.core.civ.CityKit.Look.values();
        String cyan = TownForms.palette(dev.primordia.core.civ.CityKit.Look.MARTIAL, "spruce", "cyan");
        check("A palette names a colour of its own, and leaves out its look's", cyan.equals("martial:spruce:cyan")
                && TownForms.palette(dev.primordia.core.civ.CityKit.Look.MARTIAL, "spruce", "red").equals("martial:spruce")
                && TownForms.palette(dev.primordia.core.civ.CityKit.Look.HEARTH, "birch", null).equals("birch") && TownForms.kit(cyan).hi().equals("cyan"));
        boolean back = true, sized = true;
        java.util.Set<String> ids = new java.util.HashSet<>();
        int n = 0;
        for (var look : looks) for (String colour : TownForms.COLOURS)
            for (int v = 0; v < TownForms.VARIANTS; v++) for (int st : new int[] {TownForms.STOREYS, TownForms.TALL}) {
                var form = new TownForms.Form(B, TownForms.palette(look, "oak", colour), false, v, st);
                back &= TownForms.parse(form.id()).filter(form::equals).isPresent();
                ids.add(form.id());
                n++;
                var bp = form.blueprint();
                sized &= bp.sizeX() == 7 && bp.sizeZ() == 7;
            }
        check("Every kind of House reads back from its id, and no two share one", back && ids.size() == n);
        check("Every kind of House keeps to its plot", sized);
        for (String id : TownForms.all().keySet()) back &= TownForms.parse(id).filter(f -> f.id().equals(id)).isPresent();
        check("The forms towns already stand in read back too", back);
        wholeGates();
        landForms();
        check("What isn't a form doesn't read", TownForms.parse("primordia:town_form/house_oak/v9").isEmpty() && TownForms.parse("primordia:town_form/house_cherry").isEmpty()
                && TownForms.parse("primordia:town_form/house_oak/v0").isEmpty() && TownForms.parse("primordia:town_form/granary_ward_oak/s3").isEmpty()
                && TownForms.parse("primordia:town_house").isEmpty() && TownForms.parse(null).isEmpty());
        boolean apart = true;
        for (var q : CityPlan.Quarter.values()) for (int ex = 0; ex < 4; ex++) for (int ez = 0; ez < 4; ez++) {
            int v = TownForms.variantOf(new CityPlan.Plot(q, ex, ez));
            if (ex < 3) apart &= v != TownForms.variantOf(new CityPlan.Plot(q, ex + 1, ez));
            if (ez < 3) apart &= v != TownForms.variantOf(new CityPlan.Plot(q, ex, ez + 1));
        }
        check("Houses side by side are never the same kind", apart);
        var plain = new TownForms.Form(B, "oak", false, 1, TownForms.STOREYS);
        check("A raised House is taller, and rises only once", plain.mayRise() && !plain.raised().mayRise() && plain.raised().blueprint().sizeY() > plain.blueprint().sizeY());
        boolean reads = true;
        for (var look : looks) for (String colour : TownForms.COLOURS) {
            var c = new TownDress.Choice(look, colour);
            reads &= TownDress.Choice.read(c.write()).filter(c::equals).isPresent();
        }
        check("A choice at the Hall reads back", reads && TownDress.Choice.read("hearth:beige").isEmpty() && TownDress.Choice.read("").isEmpty() && TownDress.Choice.read(null).isEmpty());
        var t = LookTuning.USUAL;
        var usual = TownDress.Choice.USUAL;
        check("Another colour costs less than another look, and no change is free", usual.cost(usual) == 0
                && usual.cost(new TownDress.Choice(usual.look(), "cyan")) == t.changeColour()
                && usual.cost(new TownDress.Choice(dev.primordia.core.civ.CityKit.Look.DEVOUT, "cyan")) == t.changeLook() && t.changeColour() < t.changeLook());
        var problems = new java.util.ArrayList<String>();
        var read = LookTuning.read(java.util.Map.of("change_look", 7.0, "raise_house", -3.0, "nonsense", 1.0), problems);
        check("The look numbers are read from the file, a wrong name is told", read.changeLook() == 7 && read.raiseHouse() == 0 && read.changeColour() == t.changeColour() && problems.size() == 1);
    }

    /** The Hall, square and avenues of your own town. */
    static void townDress() {
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values()) {
            var k = kit(look, land);
            int last = 0;
            boolean grows = true, inside = true, open = true, ornaments = true, quiet = true;
            for (CitySize size : CitySize.TOWNS) {
                if (size == CitySize.CAPITAL) continue; // a Great City's Hall is as tall
                var hall = TownDress.hall(k, TownDress.stage(size, 1), TownStreets.tier(size));
                int[] top = {0}, out = {0};
                hall.forEach((x, y, z, b) -> { top[0] = Math.max(top[0], y); if (!TownDress.onHall(x, z) && (Math.abs(x) > 12 || z < -20 || z > -8)) out[0]++; });
                grows &= top[0] > last;
                last = top[0];
                inside &= out[0] == 0;
                for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) open &= "air".equals(hall.get(0, 1, z)) && "air".equals(hall.get(0, 2, z));
                for (int l = 1; l <= 5; l++) for (var o : TownDress.ornaments(k, size, l)) {
                    boolean onStreet = Math.abs(o.x()) <= CityGrid.AVENUE && Math.abs(o.z()) > CityGrid.SQUARE || Math.abs(o.z()) <= CityGrid.AVENUE && Math.abs(o.x()) > CityGrid.SQUARE;
                    ornaments &= !onStreet && !TownDress.onHall(o.x(), o.z()) && o.spots().stream().allMatch(s -> s.y() >= 1 && (s.x() != 0 || s.z() != 0));
                }
                for (int[] c : TownStreets.cells(size.rings)) quiet &= Math.max(Math.abs(c[0]), Math.abs(c[1])) > CityGrid.SQUARE;
                quiet &= !TownStreets.replaces(dev.primordia.core.civ.TownWall.id(k.townKerb()), 2);
            }
            check(land + " " + look + ": the Hall gains a storey with each size, on its own ground, its passage open", grows && inside && open);
            check(land + " " + look + ": lamps and trees stand off the streets, the Hall and its block", ornaments && !TownDress.ornaments(k, CitySize.CITY, 1).isEmpty());
            check(land + " " + look + ": the street layer leaves the square and kerbs alone", quiet);
        }
        check("Only a city or a town of level 3 has kerbs", TownDress.kerbCells(CitySize.TOWN, 2).isEmpty() && !TownDress.kerbCells(CitySize.TOWN, 3).isEmpty() && !TownDress.kerbCells(CitySize.CITY, 1).isEmpty());
    }

    /** What a town's level adds to its Hall, streets and wall, whatever its size. */
    static void townLevels() {
        boolean grows = true, own = true, open = true, wall = true, clear = true;
        java.util.List<int[]> doors = CityBuilder.doors(CityKit.Look.HEARTH, CitySize.CITY);
        for (String land : LANDS) for (var look : CityKit.Look.values()) {
            var k = kit(look, land);
            int last = 0;
            for (int stage = 1; stage <= TownDress.STAGES; stage++) {
                int[] top = {0, 0};
                var hall = TownDress.hall(k, stage, 2);
                hall.forEach((x, y, z, b) -> { top[0] = Math.max(top[0], y); if (y < 4 && !TownDress.onHall(x, z) && z != CityGrid.HALL_Z1 + 1) top[1]++; });
                grows &= stage == 5 ? top[0] >= last : top[0] > last; // the end towers may only reach a steep roof's ridge
                own &= top[1] == 0;
                last = top[0];
                for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) open &= "air".equals(hall.get(0, 1, z)) && "air".equals(hall.get(0, 2, z));
            }
            String palette = land.isEmpty() ? TownForms.palette(look, "oak") : TownForms.paletteOn(land, look, null);
            int height = 0;
            for (int level = 1; level <= 5; level++) {
                var kit = dev.primordia.core.civ.TownWall.kit(palette, level);
                wall &= kit.wallHeight() >= height && CityBuilder.stoneWall(kit, CitySize.TOWN) == (level >= 3 || CityBuilder.stoneWall(TownForms.kit(palette), CitySize.TOWN));
                height = kit.wallHeight();
                for (CitySize size : CitySize.TOWNS) {
                    java.util.Set<Long> taken = new java.util.HashSet<>();
                    for (var o : TownDress.ornaments(k, size, level)) for (var s : o.spots()) {
                        if (TownDress.Ornament.leaf(s) || s.y() > 2) continue;
                        clear &= taken.add(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z()));
                        for (int[] d : doors) clear &= s.x() != d[0] || s.z() != d[1];
                    }
                }
            }
            wall &= height >= 9 && dev.primordia.core.civ.TownWall.kits(palette, java.util.List.of(palette), 1).size() == 1 && dev.primordia.core.civ.TownWall.kits(palette, java.util.List.of(palette), 5).size() >= 3;
        }
        check("No Hall is lower than the one before", grows);
        check("and keeps to its own ground", own);
        check("with the avenue open through it", open);
        check("The wall is stone from level 3 and as high as a rival's at level 5", wall);
        check("Lamps, stalls, banners and fountains keep out of each other's way and off doorsteps", clear);
        check("A size or a level gives the Hall its storeys", TownDress.stage(CitySize.VILLAGE, 1) == 1 && TownDress.stage(CitySize.GREAT_CITY, 1) == 4 && TownDress.stage(CitySize.VILLAGE, 3) == 3
                && TownDress.stage(CitySize.CITY, 4) == 5 && TownDress.stage(CitySize.TOWN, 5) == TownDress.STAGES);
        check("Streets are paved from level 2", TownStreets.tier(CitySize.VILLAGE, 1) == 0 && TownStreets.tier(CitySize.VILLAGE, 2) == 2 && TownStreets.tier(CitySize.CITY, 0) == 2);
    }

    /** The size past City, for a player's own town only: its outer wards, their streets, its wall and its land. */
    static void greatCity() {
        var G = CitySize.GREAT_CITY;
        var ready = new CitySize.State(G.level, G.citizens, G.districts, G.landmarks);
        check("No rival's state makes a Great City", CitySize.of(new CitySize.State(5, 500, 4, 9)) == CitySize.CITY && G.blockers(ready).isEmpty());
        check("What a Great City needs is told in words", G.blockers(new CitySize.State(4, 40, 4, 1)).equals(java.util.List.of("Town level 5 (4)", "80 citizens (40)", "2 landmarks (1)")));
        var town = new Town(new java.util.UUID(0, 1), new java.util.UUID(0, 2), "T", new Town.Hall("d", 0, 0, 0), null, 14, 1, 5);
        check("A town is a Great City once it has grown, and stays one", town.size(ready) == CitySize.CITY && town.grown(CitySize.GREAT_CITY).size(ready) == G
                && town.grown(CitySize.GREAT_CITY).withLevel(0).withName("U").withLeader(town.id()).size(new CitySize.State(0, 3, 0, 0)) == G);
        var plots = CityPlan.plots(G.rings);
        check("138 plots, twenty outer wards more than a city's twelve", plots.size() == 138 && TownGardens.wards(G.rings).size() == 32
                && plots.containsAll(CityPlan.plots(CitySize.CITY.rings)));
        java.util.Set<Long> taken = new java.util.HashSet<>();
        boolean apart = true, fronts = true, lamps = true;
        java.util.List<int[]> doors = new java.util.ArrayList<>();
        for (var p : plots) {
            for (int x = 0; x < CityPlan.PLOT; x++) for (int z = 0; z < CityPlan.PLOT; z++) {
                apart &= taken.add(TownWall.key(p.minX() + x, p.minZ() + z));
                apart &= CityPlan.plotAt(p.minX() + x, p.minZ() + z, G.rings).equals(java.util.Optional.of(p));
            }
            int[] f = p.front(), at = {p.minX() + 3 + f[0] * 4, p.minZ() + 3 + f[1] * 4};
            fronts &= CityPlan.partAt(at[0], at[1], G.rings) != CityPlan.Part.PLOT && CityPlan.partAt(at[0], at[1], G.rings) != CityPlan.Part.OUTSIDE;
            if (p.ring() >= 4) doors.add(at);
        }
        for (var w : TownGardens.wards(G.rings)) {
            int[] f = w.get(0).wardFront().orElseThrow(), m = w.get(0).wardMin();
            for (int off = 6; off <= 7; off++) {
                int[] at = {m[0] + (f[0] == 0 ? off : f[0] > 0 ? 14 : -1), m[1] + (f[1] == 0 ? off : f[1] > 0 ? 14 : -1)};
                fronts &= CityPlan.partAt(at[0], at[1], G.rings) != CityPlan.Part.PLOT && CityPlan.partAt(at[0], at[1], G.rings) != CityPlan.Part.OUTSIDE;
                doors.add(at);
            }
        }
        for (var w : CityGrid.WARDS) {
            int[] f = CityPlan.plotAt(w.x0() + 3, w.z0() + 3, 4).orElseThrow().wardFront().orElseThrow();
            fronts &= f[1] == (w.turn() == 0 ? 1 : w.turn() == 2 ? -1 : 0) && f[0] == (w.turn() == 3 ? 1 : w.turn() == 1 ? -1 : 0);
        }
        check("Its plots don't overlap", apart);
        check("Every plot and ward fronts a street", fronts);
        for (String land : LANDS) for (var look : CityKit.Look.values()) {
            var k = kit(look, land);
            var outer = TownDress.ornaments(k, G, 1).stream().filter(o -> Math.max(Math.abs(o.x()), Math.abs(o.z())) > CityGrid.WALL_STREET).toList();
            lamps &= outer.size() >= 40;
            for (var o : outer) for (int[] d : doors) lamps &= Math.abs(o.x() - d[0]) > 1 || Math.abs(o.z() - d[1]) > 1;
            // The old wall comes down to grass, with the avenue still paved.
            java.util.Map<Long, String> stands = new java.util.HashMap<>();
            var was = TownWall.plan(k, CitySize.CITY, (x, z) -> 0);
            was.forEach((x, y, z, b) -> stands.put(CityBuilder.Plan.keyOf(x, y, z), b));
            was.forEach((x, y, z, b) -> {
                if (Math.max(Math.abs(x), Math.abs(z)) < CityGrid.WALL_STREET) stands.remove(CityBuilder.Plan.keyOf(x, y, z));
                else switch (TownWall.mend(x, y, z, b, 0, TownWall.ring(CitySize.CITY))) {
                    case AIR -> stands.remove(CityBuilder.Plan.keyOf(x, y, z));
                    case GRASS, FILL -> stands.put(CityBuilder.Plan.keyOf(x, y, z), "grass_block");
                    case LEAVE -> { if (y > 0) stands.remove(CityBuilder.Plan.keyOf(x, y, z)); }
                }
            });
            boolean[] flat = {true};
            was.forEach((x, y, z, b) -> {
                String now = stands.get(CityBuilder.Plan.keyOf(x, y, z));
                boolean avenue = Math.min(Math.abs(x), Math.abs(z)) <= CityGrid.AVENUE;
                if (now != null && (y != 0 || TownWall.isAir(now) || !avenue && !now.equals("grass_block"))) flat[0] = false;
            });
            check(land + " " + look + ": the old wall leaves flat ground to build on", flat[0]);
        }
        check("Its outer lamps stand clear of doors", lamps);
        boolean land = true;
        for (int at = 0; at < 16; at++) {
            var got = TownFounding.greatGrowth(new TownFounding.Site(true, java.util.Optional.empty(), true, c -> java.util.Optional.empty(), c -> false, c -> false), "d", at, -at, G);
            int half = TownWall.half(TownWall.ring(G));
            for (int x : new int[] {-half, half}) for (int z : new int[] {-half, half}) land &= got.contains(dev.primordia.core.claim.ChunkRef.ofBlock("d", at + x, -at + z));
        }
        check("Its land reaches past its wall wherever the Hall stands", land);
        check("Its wall is a ward and a street further out", TownWall.ring(G) == 55 && CityPlan.edge(G.rings) == 54 && TownWall.beyond(G) == 17 && TownWall.beyond(CitySize.VILLAGE) == 0);
        check("Your chunk of a neighbour's land is not taken", TownFounding.greatGrowth(new TownFounding.Site(true, java.util.Optional.empty(), true,
                c -> c.x() == 1 ? java.util.Optional.of(new dev.primordia.core.claim.Claimant("x", town.id())) : java.util.Optional.empty(), c -> false, c -> c.z() == 1), "d", 0, 0, G).size() == 64);
    }

    /** A Capital: two more rounds of wards, three places in its corners, and all a Great City had stays where it was. */
    static void capital() {
        var K = CitySize.CAPITAL;
        var G = CitySize.GREAT_CITY;
        check("It comes after a Great City and is the last", G.next() == K && K.next() == K && CitySize.CASTLE.next() == CitySize.CASTLE && K.atLeast(G) && !G.atLeast(K));
        check("No rival city is one", CitySize.of(new CitySize.State(5, 900, 9, 9)) == CitySize.CITY);
        check("A castle keeps its place in saved cities", CitySize.CASTLE.ordinal() == 4);
        var town = new Town(new java.util.UUID(0, 1), new java.util.UUID(0, 2), "T", new Town.Hall("d", 0, 0, 0), null, 14, 1, 5).grown(G);
        var small = new CitySize.State(5, 0, 0, 0);
        check("It stays one", town.size(small) == G && town.grown(K).size(small) == K && town.grown(K).withLevel(3).withName("U").capital() && !town.capital());
        check("It is 183 across, and its wall a street and a ward further out twice over", TownWall.ring(K) == 89 && 2 * TownWall.half(TownWall.ring(K)) + 1 >= 183 && CityPlan.edge(K.rings) == 88 && TownWall.beyond(K) == 51);
        var plots = CityPlan.plots(K.rings);
        check("346 plots in 84 wards", plots.size() == 346 && TownGardens.wards(K.rings).size() == 84);
        boolean same = true, found = true;
        for (int x = -88; x <= 88; x++) for (int z = -88; z <= 88; z++) {
            var was = CityPlan.partAt(x, z, G.rings);
            var is = CityPlan.partAt(x, z, K.rings);
            if (was != CityPlan.Part.OUTSIDE) same &= was == is || was == CityPlan.Part.STREET && is == CityPlan.Part.VERGE;
            found &= is != CityPlan.Part.OUTSIDE;
        }
        check("What a Great City laid stays what it was", same && found);
        for (var p : plots) found &= CityPlan.plotAt(p.minX(), p.minZ(), K.rings).filter(p::equals).isPresent() && CityPlan.plotAt(p.minX() + 6, p.minZ() + 6, K.rings).filter(p::equals).isPresent();
        check("Every plot is found where it lies", found);
        for (String pal : List.of("hearth:oak", "martial:spruce:red")) for (var place : dev.primordia.core.civ.CapitalPlaces.ALL) {
            var spots = place.spots(pal);
            boolean in = true, sorted = true;
            int top = 0, low = 0, last = Integer.MIN_VALUE;
            for (var s : spots) {
                in &= CityPlan.partAt(s.x(), s.z(), K.rings) == CityPlan.Part.PLACE;
                sorted &= s.y() >= last;
                last = s.y();
                if (!TownWall.isAir(s.block())) top = Math.max(top, s.y());
                if (s.y() == 0) low++;
            }
            check("The " + place.id + " in " + pal + " keeps to its ground (" + spots.size() + " blocks, " + top + " high)", in && sorted && low > 900 && top >= 6);
        }
        var plan = TownWall.plan(TownWall.kit("hearth:oak", 5), K, (x, z) -> 0);
        boolean clear = true;
        java.util.Set<Long> place = new java.util.HashSet<>();
        for (var p : dev.primordia.core.civ.CapitalPlaces.ALL) for (var s : p.spots("hearth:oak")) place.add(TownWall.key(s.x(), s.z()));
        for (var c : TownWall.columns(plan)) clear &= !place.contains(TownWall.key(c.x(), c.z())) || c.bottom().isEmpty();
        check("The wall and its towers stand clear of the places", clear);
        var marks = TownDress.ornaments(TownWall.kit("hearth:oak", 5), K, 5);
        boolean open = true;
        for (var o : marks) {
            var part = CityPlan.partAt(o.x(), o.z(), K.rings);
            open &= part != CityPlan.Part.PLACE && part != CityPlan.Part.PLOT && part != CityPlan.Part.OUTSIDE;
        }
        check("Its lamps, trees and banners stand on streets and verges", open && marks.size() > TownDress.ornaments(TownWall.kit("hearth:oak", 5), G, 5).size() + 60);
    }

    /** A held city part way from one look to another. */
    static void cityDress() {
        var C = CitySize.CITY;
        var whole = CityDress.whole("martial:spruce");
        var same = dev.primordia.core.civ.CityBuilder.build(TownForms.kit("martial:spruce"), C, 7);
        check("A city in one palette is the city it always was", whole.size() == 25 && CityDress.changes(CityDress.plan(whole, C, 7), same).isEmpty());
        var cyan = CityDress.recoloured(whole, "cyan");
        boolean dye = true;
        for (var ch : CityDress.changes(CityDress.plan(whole, C, 7), CityDress.plan(cyan, C, 7)))
            dye &= ch.was() != null && ch.now() != null && ch.was().contains("red") && ch.now().contains("cyan");
        check("A new holder's colour changes only what is dyed", dye && !cyan.equals(whole));
        var want = CityDress.whole("merchant:spruce:cyan");
        java.util.List<String> now = cyan;
        int days = 0;
        boolean one = true;
        while (!now.equals(want) && days < 100) {
            var next = CityDress.next(now, want, C);
            int built = 0;
            for (int i = 0; i < CityDress.PIECES; i++) if (!next.get(i).equals(now.get(i)) && (CityDress.built(TownForms.look(now.get(i)), C, i) || CityDress.built(TownForms.look(next.get(i)), C, i))) built++;
            one &= built <= 1;
            now = next;
            days++;
        }
        check("It is rebuilt a building a day, in some 25 days (" + days + ")", one && days > 15 && days <= 25 && CityDress.next(now, want, C) == now || CityDress.next(now, want, C).equals(now));
        var half = new java.util.ArrayList<>(cyan);
        for (int i = 0; i < 8; i++) half.set(i, "merchant:spruce:cyan");
        var mixed = CityDress.plan(half, C, 7);
        boolean each = true;
        int[] off = {0};
        var old = CityDress.plan(cyan, C, 7);
        var fresh = CityDress.plan(want, C, 7);
        mixed.forEach((x, y, z, b) -> { if (!b.equals((CityDress.pieceAt(x, z) < 8 ? fresh : old).get(x, y, z))) off[0]++; });
        check("Half way, each building is whole in one look or the other", each && off[0] == 0);
        var all = dev.primordia.core.civ.rival.CityRuins.buildings(whole, C);
        check("Force brings down every house and ward, never the Hall, the streets or the wall", all.size() > 12 && all.stream().allMatch(i -> i < CityDress.HALL)
                && dev.primordia.core.civ.rival.CityRuins.buildings(whole, CitySize.VILLAGE).stream().allMatch(i -> i < CityDress.WARDS));
        var ruin = dev.primordia.core.civ.rival.CityRuins.ruined(old, all, 7);
        int[] left = {0, 0, 0, 0};
        old.forEach((x, y, z, b) -> {
            int piece = CityDress.pieceAt(x, z);
            if (piece >= CityDress.HALL || y <= 0 || !all.contains(piece)) { // only an eave that reached over a street comes down there
                if (!b.equals(ruin.get(x, y, z)) && !(ruin.get(x, y, z) == null && y > 1)) left[0]++;
                return;
            }
            left[1]++;
            if (ruin.get(x, y, z) == null) return;
            left[2]++;
            if (y > 3 || y > 1 && ruin.get(x, y - 1, z) == null) left[3]++;
        });
        check("What is left is low broken walls that stand on the ground (" + left[2] + " of " + left[1] + ")", left[0] == 0 && left[3] == 0 && left[2] > 50 && left[2] < left[1] * 0.35);
        var up = new java.util.HashSet<java.util.List<Integer>>();
        var next = new java.util.ArrayDeque<java.util.List<Integer>>();
        ruin.forEach((x, y, z, b) -> { if (y <= 1 && !b.startsWith("minecraft:air")) { up.add(java.util.List.of(x, y, z)); next.add(java.util.List.of(x, y, z)); } });
        while (!next.isEmpty()) {
            var a = next.poll();
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                var n = java.util.List.of(a.get(0) + d[0], a.get(1) + d[1], a.get(2) + d[2]);
                String b = ruin.get(n.get(0), n.get(1), n.get(2));
                if (b != null && !b.startsWith("minecraft:air") && up.add(n)) next.add(n);
            }
        }
        int[] free = {0, 0, 0};
        ruin.forEach((x, y, z, b) -> {
            if (y > 3 && all.contains(CityDress.pieceAt(x, z)) && !b.startsWith("minecraft:air")) free[0]++;
            if (y > 1 && !b.startsWith("minecraft:air") && !up.contains(java.util.List.of(x, y, z)) && all.contains(CityDress.pieceAt(x, z))) free[1]++;
            if (y == 1 && b.startsWith("minecraft:campfire") && !b.equals(old.get(x, y, z))) free[2]++;
        });
        ruin.forEach((x, y, z, b) -> { // an eave over a street has nothing under it down to the ground, and nothing beside it that has
            int piece = CityDress.pieceAt(x, z);
            if (piece < CityDress.HALL || y < 4 || b.startsWith("minecraft:air") || up.contains(java.util.List.of(x, y, z))) return;
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (all.contains(CityDress.pieceAt(x + dx, z + dz))) { free[1]++; return; }
        });
        check("No roof hangs in the air over a wrecked city (" + free[0] + ", " + free[1] + ")", free[0] == 0 && free[1] == 0);
        check("Smoke rises from the ruins, one fire a building at most (" + free[2] + ")", free[2] > 5 && free[2] <= all.size());
        check("Nothing in ruins is the city as it was", dev.primordia.core.civ.rival.CityRuins.ruined(old, java.util.List.of(), 7) == old);
        check("One building goes up a day, seen or not", dev.primordia.core.civ.rival.CityRuins.after(all, 0).equals(all) && dev.primordia.core.civ.rival.CityRuins.after(all, 3).size() == all.size() - 3
                && dev.primordia.core.civ.rival.CityRuins.after(all, 999).isEmpty());
        var some = dev.primordia.core.civ.rival.CityRuins.fall(all, java.util.List.of(all.get(0)), 4, 7);
        check("Some buildings can fall alone, and only ones that stand", some.size() == 4 && !some.contains(all.get(0)) && dev.primordia.core.civ.rival.CityRuins.fall(all, all, 4, 7).isEmpty());
        check("A wrecked city pays a quarter, a half built one its share", dev.primordia.core.civ.rival.CityRuins.pay(0) == 0.25 && dev.primordia.core.civ.rival.CityRuins.pay(dev.primordia.core.civ.rival.CityRuins.standing(20, 10)) == 0.5
                && dev.primordia.core.civ.rival.CityRuins.pay(dev.primordia.core.civ.rival.CityRuins.standing(20, 0)) == 1);
        int markets = 0;
        for (int i = 0; i < CityDress.PIECES; i++) if (CityDress.market(dev.primordia.core.civ.CityKit.Look.MERCHANT, C, i)) markets++;
        check("A Merchant city has a market a Partner keeps (" + markets + ")", markets >= 1);
    }

    /** The ending by alliance: four cities, everyone left an ally. */
    static void union() {
        var own = dev.primordia.core.civ.UnionRules.Stand.OWN;
        var ally = dev.primordia.core.civ.UnionRules.Stand.ALLIED;
        var taken = dev.primordia.core.civ.UnionRules.Stand.TAKEN;
        var out = dev.primordia.core.civ.UnionRules.Stand.OUT;
        java.util.function.Function<java.util.List<dev.primordia.core.civ.UnionRules.Stand>, dev.primordia.core.civ.UnionRules.Count> n = l -> dev.primordia.core.civ.UnionRules.count(l, 0);
        check("Three won cities and the town itself, the rest allied: a union", n.apply(java.util.List.of(own, own, own, ally, ally, ally, ally)).ready());
        check("Not with three cities, unless one of its own founding makes the fourth", !n.apply(java.util.List.of(own, own, ally, ally)).ready()
                && dev.primordia.core.civ.UnionRules.count(java.util.List.of(own, own, ally, ally), 1).ready());
        check("Not with one left out, nor with no ally at all", !n.apply(java.util.List.of(own, own, own, ally, out)).ready() && !n.apply(java.util.List.of(own, own, own)).ready());
        check("Cities other towns took are excused, up to your own", n.apply(java.util.List.of(own, own, own, ally, taken, taken, taken)).ready()
                && !n.apply(java.util.List.of(own, own, own, ally, taken, taken, taken, taken)).ready());
        var ready = n.apply(java.util.List.of(own, own, own, ally));
        check("Only the leader, once", dev.primordia.core.civ.UnionRules.refusal(true, false, ready).isEmpty()
                && dev.primordia.core.civ.UnionRules.refusal(false, false, ready).orElseThrow() == dev.primordia.core.civ.UnionRules.Refusal.NOT_LEADER
                && dev.primordia.core.civ.UnionRules.refusal(true, true, ready).orElseThrow() == dev.primordia.core.civ.UnionRules.Refusal.OVER);
    }

    /** Planning a city you hold: what stands where, what its links earn, and what the governor picks. */
    static void cityPlans() {
        var looks = java.util.Collections.nCopies(CityDress.PIECES, dev.primordia.core.civ.CityKit.Look.MERCHANT);
        var C = dev.primordia.core.civ.CitySize.CITY;
        var own = CityPlans.layout(looks, C, java.util.Map.of());
        check("A city's own buildings lie on the town's grid, none twice", own.stream().flatMap(s -> s.building().plots().stream()).distinct().count()
                == own.stream().mapToLong(s -> s.building().plots().size()).sum() && own.stream().filter(s -> s.ward() < 0).count() == 10);
        boolean apart = true;
        for (int i = 0; i < CityPlans.WARDS; i++) {
            int[] m = CityPlans.plot(i).wardMin();
            var w = dev.primordia.core.civ.CityGrid.WARDS.get(i);
            apart &= m[0] == w.x0() && m[1] == w.z0();
        }
        check("Each ward is the four plots under it", apart);
        check("No city has Works of its own, so a city nobody plans makes what it did", CityPlans.earns(own, 100) == 0 && CityPlans.base(own, 5, 100) == 2000 && CityPlans.mood(own, own) == 0);
        var works = CityPlans.layout(looks, C, java.util.Map.of(3, TownBuilding.WORKS)); // the south's lots are all there
        check("Works beside two houses earn 400 for each, with 5 to staff them", CityPlans.earns(works, 5) >= 800 && CityPlans.earns(works, 0) == 0 && CityPlans.earns(works, 5) % 400 == 0);
        double most = 0;
        int full = CityPlans.mostWorks(5);
        for (int a = 0; a < CityPlans.WARDS; a++)
            for (int b = a + 1; b < CityPlans.WARDS; b++)
                for (int c = b + 1; c < CityPlans.WARDS; c++) {
                    java.util.Map<Integer, TownBuilding> all = new java.util.HashMap<>();
                    for (int i = 0; i < CityPlans.WARDS; i++) all.put(i, i == a || i == b || i == c ? TownBuilding.WORKS : TownBuilding.HOUSE);
                    most = Math.max(most, CityPlans.earns(CityPlans.layout(looks, C, all), 100));
                }
        check("The best plan of a level 5 city makes more than it does alone, and not twice as much (" + most + ")", full == 3 && most > 2000 && most <= 4000);
        check("It costs the city's cheer to put Works beside a Playhouse", CityPlans.mood(own, CityPlans.layout(looks, C, java.util.Map.of(0, TownBuilding.WORKS, 2, TownBuilding.PLAYHOUSE)))
                < CityPlans.mood(own, CityPlans.layout(looks, C, java.util.Map.of(2, TownBuilding.PLAYHOUSE))));
        var V = dev.primordia.core.civ.CitySize.VILLAGE;
        java.util.Map<Integer, TownBuilding> none = java.util.Map.of();
        check("What is refused, and why", CityPlans.refusal(false, true, false, C, false, false, none, 0, TownBuilding.HOUSE, 3, true).orElseThrow() == CityPlans.Refusal.NOT_YOURS
                && CityPlans.refusal(true, true, false, V, false, false, none, 0, TownBuilding.HOUSE, 1, true).orElseThrow() == CityPlans.Refusal.VILLAGE
                && CityPlans.refusal(true, true, false, C, false, false, java.util.Map.of(1, TownBuilding.WORKS), 0, TownBuilding.WORKS, 2, true).orElseThrow() == CityPlans.Refusal.WORKS_FULL
                && CityPlans.refusal(true, true, false, C, false, false, none, 0, TownBuilding.HOUSE, 3, false).orElseThrow() == CityPlans.Refusal.COST
                && CityPlans.refusal(true, true, false, C, false, false, none, 0, TownBuilding.HOUSE, 3, true).isEmpty());
        check("One building a day, in turn", CityPlans.ready(5, java.util.List.of()) == 6 && CityPlans.ready(5, java.util.List.of(6L, 7L)) == 8);
        var trade = dev.primordia.core.civ.rival.GovernorRules.Focus.TRADE;
        java.util.Map<Integer, TownBuilding> plan = new java.util.HashMap<>();
        for (int i = 0; i < 20; i++) CityPlans.suggest(looks, C, plan, trade, 5, 40).ifPresent(p -> plan.put(p.ward(), p.kind()));
        check("A Trade governor plans a city that earns more, and leaves half its wards alone (" + plan + ")", plan.size() == 6
                && CityPlans.base(CityPlans.layout(looks, C, plan), 5, 40) > 2000 && CityPlans.mood(own, CityPlans.layout(looks, C, plan)) >= -1);
        check("A Defend governor starts with a Barracks", CityPlans.suggest(looks, C, none, dev.primordia.core.civ.rival.GovernorRules.Focus.DEFEND, 3, 20).orElseThrow().kind() == TownBuilding.BARRACKS);
        check("A village's governor waits", CityPlans.suggest(looks, V, none, trade, 1, 12).isEmpty());
    }

    /** Crop fields in your town's empty wards: inside the ward's own ground, every crop near water, built-on wards skipped. */
    static void townGardens() {
        var wards = dev.primordia.core.civ.TownGardens.wards(4);
        check("A town has 12 wards of 4 plots", wards.size() == 12 && wards.stream().allMatch(w -> w.size() == 4));
        check("A village has no wards to plant", dev.primordia.core.civ.TownGardens.wards(2).isEmpty());
        var w = wards.get(0);
        var field = dev.primordia.core.civ.TownGardens.field(w);
        boolean inside = true, wet = true;
        for (var c : field) {
            var at = dev.primordia.core.civ.CityPlan.plotAt(c.x(), c.z(), 4);
            inside &= at.isPresent() && w.contains(at.get());
            if (!c.water()) {
                boolean near = false;
                for (var d : field) if (d.water() && Math.abs(d.x() - c.x()) <= 4 && Math.abs(d.z() - c.z()) <= 4) near = true;
                wet &= near;
            }
        }
        check("A field stays on its ward's plots, inside a rim", inside && field.size() == 12 * 12);
        check("Every crop is within 4 of a channel", wet);
        check("Two channels and four crops", field.stream().filter(dev.primordia.core.civ.TownGardens.Cell::water).count() == 24
                && field.stream().filter(c -> !c.water()).map(dev.primordia.core.civ.TownGardens.Cell::crop).distinct().count() == 4);
        var all = dev.primordia.core.civ.TownGardens.cells(4, java.util.List.of());
        var less = dev.primordia.core.civ.TownGardens.cells(4, java.util.List.of(w.get(3)));
        check("A ward with a building on any plot is not planted", all.size() == 12 * 144 && less.size() == 11 * 144);
        townYards();
        check("Only grass and dirt are tilled", dev.primordia.core.civ.TownGardens.tills("minecraft:grass_block")
                && !dev.primordia.core.civ.TownGardens.tills("minecraft:oak_planks") && !dev.primordia.core.civ.TownGardens.tills("minecraft:dirt_path"));
    }

    /** What empty wards become from town level 3: gardens, orchards and yards of nothing a building can't clear, and room kept for homes. */
    static void townYards() {
        var order = dev.primordia.core.civ.TownGardens.nearest(4);
        var all = dev.primordia.core.civ.TownGardens.nearest(6);
        check("The nearest wards keep their places as a town grows", order.size() == 12 && all.size() == 32 && all.subList(0, 12).equals(order));
        check("Every other ward is kept for homes, a field until then", order.stream().filter(dev.primordia.core.civ.TownGardens::homes).count() == 6
                && order.stream().filter(dev.primordia.core.civ.TownGardens::homes).allMatch(k -> dev.primordia.core.civ.TownGardens.look(k, 5) == dev.primordia.core.civ.TownGardens.Look.FIELD));
        check("A town of level 2 has fields only", order.stream().allMatch(k -> dev.primordia.core.civ.TownGardens.look(k, 2) == dev.primordia.core.civ.TownGardens.Look.FIELD));
        check("A town of level 3 has all four looks", order.stream().map(k -> dev.primordia.core.civ.TownGardens.look(k, 3)).distinct().count() == 4);
        // hut_clearable, flowers and leaves, or a tree's trunk
        var clears = java.util.regex.Pattern.compile("minecraft:(dirt|grass_block|dirt_path|water|short_grass|.*_leaves|.*_log|.*tulip|oxeye_daisy|allium|cornflower|azure_bluet|dandelion)"
                + "|primordia:(camp_torch|log_seat|food_rack|food_basket|hide_rack|wood_pile|stake_fence)");
        for (var look : dev.primordia.core.civ.TownGardens.Look.values()) {
            if (look == dev.primordia.core.civ.TownGardens.Look.FIELD) continue;
            for (var k : order) {
                var ward = k.ward().orElseThrow();
                var pieces = dev.primordia.core.civ.TownGardens.pieces(ward, look);
                java.util.Set<Long> cells = new java.util.HashSet<>();
                boolean inside = true, clear = true, leaves = true;
                for (var p : pieces) {
                    cells.add(dev.primordia.core.civ.TownWall.key(p.x(), p.z()));
                    for (var s : p.spots()) {
                        inside &= dev.primordia.core.civ.CityPlan.plotAt(p.x() + s.dx(), p.z() + s.dz(), 4).filter(ward::contains).isPresent();
                        clear &= clears.matcher(dev.primordia.core.civ.TownWall.id(s.block())).matches();
                        if (s.leaf()) leaves &= s.dy() >= 2 && s.block().matches(".*distance=[1-6],.*");
                    }
                }
                check(look + " covers its ward once and stays in it", inside && cells.size() == 144 && pieces.size() == 144);
                check(look + " is only what a building clears by itself", clear);
                check(look + "'s leaves are held by their trunk and clear of the ground", leaves);
            }
        }
        var none = dev.primordia.core.civ.WardPlan.NONE;
        var first = none.choose(java.util.List.of(), 4, 3).orElseThrow();
        check("They start with the ward nearest the Hall", first.equals(order.get(0)) && none.choose(java.util.List.of(), 4, 2).isEmpty());
        check("Not where something stands, nor in a painted one", none.choose(java.util.List.of(first.ward().orElseThrow().get(3)), 4, 3).orElseThrow().equals(order.get(2))
                && none.with(first, new dev.primordia.core.civ.WardPlan.Ward(dev.primordia.core.civ.WardPlan.Purpose.TRADE, false)).choose(java.util.List.of(), 4, 3).orElseThrow().equals(order.get(2)));
        check("Never once told not to, whatever else changes", none.own(false).reserve(50).with(first, null).choose(java.util.List.of(), 4, 5).isEmpty());
        check("Half the wards are never taken", order.stream().filter(k -> !dev.primordia.core.civ.TownGardens.homes(k)).count() == 6);
    }

    /** Your town's wall (city-design spec step 5, part 3): the rival's edge in the timber look, gates first, clear of every plot. */
    static void townWall() {
        var T = dev.primordia.core.civ.CitySize.TOWN;
        var V = dev.primordia.core.civ.CitySize.VILLAGE;
        var C = dev.primordia.core.civ.CitySize.CITY;
        var k = dev.primordia.core.civ.TownWall.kit("spruce");
        dev.primordia.core.civ.TownRampart.Land level = (x, z) -> 0;
        var lands = java.util.Map.of(V, level, T, level, C, level);
        var town = dev.primordia.core.civ.TownWall.plan(k, T, level);
        var city = dev.primordia.core.civ.TownWall.plan(k, C, level);
        check("A town's wall is a spruce palisade at ring 39, on a stone foot", town.get(9, 4, 39) != null && town.get(9, 4, 39).startsWith("spruce_log") && !town.get(9, 1, 39).contains("spruce"));
        check("A city's wall is stone", city.get(10, 1, 38) != null && !city.get(10, 1, 38).contains("spruce"));
        check("An unknown wood falls back to the timber look's own", dev.primordia.core.civ.TownWall.kit("crimson").wood().equals(dev.primordia.core.civ.TownWall.kit(null).wood()));
        boolean clear = true;
        for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
            int edge = dev.primordia.core.civ.CityPlan.edge(size.rings);
            var p = dev.primordia.core.civ.TownWall.plan(k, size, level);
            boolean[] ok = {true};
            p.forEach((x, y, z, b) -> {
                if (Math.max(Math.abs(x), Math.abs(z)) <= edge && !"air".equals(b)
                        && dev.primordia.core.civ.CityPlan.plotAt(x, z, size.rings).isPresent()) ok[0] = false;
            });
            clear &= ok[0];
        }
        check("No wall block stands on a plot at any size", clear);
        var cols = dev.primordia.core.civ.TownWall.columns(town);
        var first = cols.get(0);
        check("The gates go up first, the corners last", Math.min(Math.abs(first.x()), Math.abs(first.z())) == 0
                && Math.min(Math.abs(cols.get(cols.size() - 1).x()), Math.abs(cols.get(cols.size() - 1).z())) >= 35);
        boolean sorted = true;
        for (var c : cols) for (int i = 1; i < c.spots().size(); i++) sorted &= c.spots().get(i).y() >= c.spots().get(i - 1).y();
        check("Each column goes up bottom first", sorted);
        var gone = dev.primordia.core.civ.TownWall.outgrown(town, dev.primordia.core.civ.TownWall.before(k, T, java.util.List.of(), lands));
        check("A town takes down the village's fence", gone.stream().anyMatch(s -> Math.max(Math.abs(s.x()), Math.abs(s.z())) == 21 && s.y() == 1)
                && gone.stream().noneMatch(s -> town.get(s.x(), s.y(), s.z()) != null));
        check("A village has nothing to take down", dev.primordia.core.civ.TownWall.before(k, V, java.util.List.of(), lands).isEmpty());
        var before = dev.primordia.core.civ.TownWall.earlier(dev.primordia.core.civ.TownWall.before(k, C, java.util.List.of(), lands));
        String palisade = dev.primordia.core.civ.TownWall.id(town.get(10, 1, 39));
        check("A city's stone may go up over the palisade, never over a player's block",
                dev.primordia.core.civ.TownWall.mayReplace(palisade, false, before.get(dev.primordia.core.civ.CityBuilder.Plan.keyOf(10, 1, 39)))
                        && !dev.primordia.core.civ.TownWall.mayReplace("minecraft:oak_planks", false, before.get(dev.primordia.core.civ.CityBuilder.Plan.keyOf(10, 1, 39)))
                        && dev.primordia.core.civ.TownWall.mayReplace("minecraft:grass_block", false, null)
                        && dev.primordia.core.civ.TownWall.mayReplace("minecraft:short_grass", true, null));
        townWallOnHills(k);
        widerWall(k);
    }

    /** A wall on a further ring than a rival's is whole: a gate, towers no further apart than on the near one, and a corner. */
    static void widerWall(dev.primordia.core.civ.CityKit k) {
        int r = 55;
        var p = dev.primordia.core.civ.CityBuilder.wallPlan(k, dev.primordia.core.civ.CitySize.CITY, r);
        boolean closed = true;
        for (int a = -r; a <= r; a++) if (Math.abs(a) > 4) closed &= p.get(a, k.wallHeight(), r) != null && p.get(r, k.wallHeight(), a) != null;
        int[] winch = dev.primordia.core.civ.CityBuilder.winch(1, r);
        check("A wall on a further ring is closed, with its gates and towers", closed && p.get(winch[0], 1, winch[1]).startsWith("grindstone")
                && p.get(20, k.wallHeight() + 4, r - 2) != null && p.get(40, k.wallHeight() + 4, r - 2) != null && p.get(38, 1, 38) == null);
    }

    /** On hills, a cliff and a shelf the wall keeps to the ground: nothing hangs, nothing is buried, and its walk can be walked. */
    static void townWallOnHills(dev.primordia.core.civ.CityKit timber) {
        var lands = java.util.Map.<String, dev.primordia.core.civ.TownRampart.Land>of(
                "hills", (x, z) -> (int) Math.round(6 * Math.sin(x / 9.0 + 1) + 5 * Math.cos(z / 8.0)),
                "a slope", (x, z) -> Math.floorDiv(x, 4),
                "a cliff", (x, z) -> x > 20 ? -20 : 0,
                "a shelf", (x, z) -> z > 25 ? 6 : 0);
        var kits = java.util.List.of(timber, dev.primordia.core.civ.TownWall.kit("martial:oak"), dev.primordia.core.civ.TownWall.kit("merchant:oak"),
                dev.primordia.core.civ.TownWall.kit("hermit:oak"), dev.primordia.core.civ.TownWall.kit("builder:oak"), dev.primordia.core.civ.TownWall.kit("devout:oak"));
        for (var e : lands.entrySet()) for (var k : kits) for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
            var land = e.getValue();
            // What the game keeps is the measured cells alone: the wall must need no others.
            int ring = dev.primordia.core.civ.TownWall.ring(size);
            var cells = dev.primordia.core.civ.TownWall.cells(ring);
            var kept = new dev.primordia.core.civ.TownWall.Ground(ring, cells.stream().mapToInt(c -> land.at(c[0], c[1])).toArray());
            var p = dev.primordia.core.civ.TownWall.plan(k, size, kept);
            var same = dev.primordia.core.civ.TownWall.plan(k, size, land);
            int[] n = {0, 0};
            same.forEach((x, y, z, b) -> { if (!b.equals(p.get(x, y, z))) n[0]++; });
            String what = " (" + k.look() + " " + size + " on " + e.getKey() + ")";
            check("The measured land is all the wall asks about" + what, n[0] == 0 && p.size() == same.size());
            int r = size == dev.primordia.core.civ.CitySize.VILLAGE ? ring : ring + 1;
            boolean closed = true, footed = true, walked = true;
            for (int a = -r + 5; a <= r - 5; a++) {
                if (Math.abs(a) <= 8) continue; // a gate
                int g = land.at(a, r), top = Integer.MIN_VALUE;
                for (int y = g + 1; y < g + 60; y++) if (p.get(a, y, r) != null && !dev.primordia.core.civ.TownWall.isAir(p.get(a, y, r))) top = y;
                closed &= top >= g + 2;
                for (int y = g + 1; y <= top && y <= g + 2; y++) footed &= p.get(a, y, r) != null;
            }
            check("The wall has no gap and stands on the ground" + what, closed && footed);
            if (size == dev.primordia.core.civ.CitySize.VILLAGE) continue;
            var line = dev.primordia.core.civ.TownRampart.outer(k, size, land);
            for (int a = -r + 1; a <= r; a++) for (int side = 0; side < 2; side++) {
                int x = side == 0 ? a : r, z = side == 0 ? r : a, px = side == 0 ? a - 1 : r, pz = side == 0 ? r : a - 1;
                boolean road = Math.abs(a) <= 9, cliff = Math.abs(land.at(x, z) - land.at(px, pz)) > 2 || e.getKey().equals("a cliff");
                walked &= road || cliff || Math.abs(line.at(x, z) - line.at(px, pz)) <= 1;
            }
            check("The walk never goes up by more than a block at a time" + what, walked);
        }
    }

    /** Walls and gatehouses (city-design spec section 9): the siege's hooks stand where the siege looks for them. */
    static void cityWalls() {
        int r = dev.primordia.core.civ.CityGrid.WALL, in = dev.primordia.core.civ.CityBuilder.INNER_RING;
        boolean hooks = true, posts = true, passages = true;
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var size : new dev.primordia.core.civ.CitySize[] {dev.primordia.core.civ.CitySize.TOWN, dev.primordia.core.civ.CitySize.CITY}) {
                var k = kit(look, land);
                var p = dev.primordia.core.civ.CityBuilder.build(k, size, 7);
                for (var gate : dev.primordia.core.civ.war.SiegeRules.Gate.values()) {
                    int[] w = gate.winch(r), l = gate.lever(r), m = gate.face(r, 0);
                    String wb = p.get(w[0], 1, w[1]), lb = p.get(l[0], l[2], l[1]);
                    boolean ok = wb != null && wb.startsWith("grindstone") && lb != null && lb.startsWith("lever")
                            && dev.primordia.core.civ.CityGrid.partAt(w[0], w[1]) != dev.primordia.core.civ.CityGrid.Part.WALL;
                    if (look == dev.primordia.core.civ.CityKit.Look.BUILDER && gate != dev.primordia.core.civ.war.SiegeRules.Gate.NORTH) {
                        int[] iw = gate.winch(in), il = gate.lever(in);
                        ok &= String.valueOf(p.get(iw[0], 1, iw[1])).startsWith("grindstone") && String.valueOf(p.get(il[0], il[2], il[1])).startsWith("lever");
                    }
                    if (!ok) { hooks = false; System.out.println("  hooks " + look + " " + size + " " + gate + ": " + wb + " / " + lb); }
                    // The portcullis's row is open floor to lintel, 5 wide and 5 high, under something solid.
                    for (int a = -2; a <= 2; a++) {
                        int x = m[0] + (gate.dx == 0 ? a : 0), z = m[1] + (gate.dz == 0 ? a : 0);
                        for (int y = 1; y <= 5; y++) if (!"air".equals(p.get(x, y, z))) { passages = false; System.out.println("  passage " + look + " " + size + " " + gate + " " + x + "," + y + "," + z + ": " + p.get(x, y, z)); }
                        if (p.get(x, 6, z) == null || "air".equals(p.get(x, 6, z))) { passages = false; System.out.println("  lintel " + look + " " + size + " " + gate); }
                    }
                }
                for (int[] post : dev.primordia.core.civ.vehicle.SiegeHooks.wallPosts(size)) {
                    int y = dev.primordia.core.civ.CityBuilder.perch(k, size, dev.primordia.core.civ.vehicle.SiegeHooks.gatePost(post));
                    String below = p.get(post[0], y - 1, post[1]), at = p.get(post[0], y, post[1]), head = p.get(post[0], y + 1, post[1]);
                    boolean ok = below != null && !below.equals("air") && (at == null || at.equals("air")) && (head == null || head.equals("air"));
                    if (!ok) { posts = false; System.out.println("  post " + look + " " + size + " " + post[0] + "," + post[1] + " y" + y + ": " + below + " / " + at + " / " + head); }
                }
            }
        check("every gate has its winch inside the passage and its lever in the room over it, the Builder's inner gates too", hooks);
        check("every portcullis row is open 5 wide and 5 high under a lintel", passages);
        check("every wall post has a floor for its watcher, with room to stand", posts);
        var martial = dev.primordia.core.civ.CityBuilder.build(dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.MARTIAL, null, null),
                dev.primordia.core.civ.CitySize.CITY, 7);
        int d = dev.primordia.core.civ.CityBuilder.DITCH_IN;
        check("a Martial city has a ditch two wide outside its wall, bridged at the gates", "air".equals(martial.get(15, 0, d))
                && "air".equals(martial.get(-d - 1, 0, 20)) && !"air".equals(martial.get(0, 0, d)) && !"air".equals(martial.get(d, 0, 3)));
        var merchant = dev.primordia.core.civ.CityBuilder.build(dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.MERCHANT, null, null),
                dev.primordia.core.civ.CitySize.CITY, 7);
        check("only a Martial city digs a ditch", !"air".equals(merchant.get(15, 0, d)));
        check("a Builder's inner wall holds the square until one of its gates is open",
                dev.primordia.core.civ.war.SiegeRules.innerHolds(dev.primordia.core.civ.rival.RivalTrait.BUILDER, true, false)
                        && !dev.primordia.core.civ.war.SiegeRules.innerHolds(dev.primordia.core.civ.rival.RivalTrait.BUILDER, true, true)
                        && !dev.primordia.core.civ.war.SiegeRules.innerHolds(dev.primordia.core.civ.rival.RivalTrait.MARTIAL, true, false)
                        && !dev.primordia.core.civ.war.SiegeRules.innerHolds(dev.primordia.core.civ.rival.RivalTrait.BUILDER, false, false));
    }

    static void cityKits() {
        java.util.Set<String> roofs = new java.util.HashSet<>();
        boolean lamps = true;
        for (var look : dev.primordia.core.civ.CityKit.Look.values()) {
            var k = kit(look, "");
            roofs.add(k.roof() + "/" + k.lamp());
            lamps &= !k.lampColumn().isEmpty() && k.post().endsWith("log") && k.ground().at(1, 1, 1) != null;
        }
        check("each look has its own roof and lamp", roofs.size() == 6);
        check("every kit builds a lamp and a frame", lamps);
        var martial = dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.MARTIAL, null, null);
        check("Martial stone: a dark footing, a polished band, grey above",
                martial.stone().at(0, 2, 0).contains("deepslate") && martial.stone().at(0, 10, 0).equals("polished_deepslate")
                && !martial.stone().at(0, 7, 0).contains("deepslate"));
        check("the biome gives the wood, plains keeps the look's",
                dev.primordia.core.civ.CityKit.biomeWood("minecraft:snowy_taiga", dev.primordia.core.civ.CityKit.Look.MERCHANT).equals("spruce")
                && dev.primordia.core.civ.CityKit.biomeWood("minecraft:plains", dev.primordia.core.civ.CityKit.Look.DEVOUT).equals("birch"));
        check("the nearest of the eight colours", dev.primordia.core.civ.CityKit.nearestColour(0xc0301f).equals("red")
                && dev.primordia.core.civ.CityKit.nearestColour(0x2090e0).equals("light_blue"));
        check("a town's streets are gravel, a city's are the look's paving",
                dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.DEVOUT, null, null).street(dev.primordia.core.civ.CitySize.CITY).at(3, 0, 3).contains("sand")
                || dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.DEVOUT, null, null).street(dev.primordia.core.civ.CitySize.CITY).at(3, 0, 3).contains("calcite")
                || dev.primordia.core.civ.CityKit.of(dev.primordia.core.civ.CityKit.Look.DEVOUT, null, null).street(dev.primordia.core.civ.CitySize.CITY).at(3, 0, 3).contains("diorite"));
    }

    static void caravanRules() {
        check("no hold, no caravan", dev.primordia.core.civ.vehicle.CaravanRules.extra(0, true) == 0);
        check("no cargo crate, no caravan", dev.primordia.core.civ.vehicle.CaravanRules.extra(8, false) == 0);
        check("a wagon with a crate adds two", dev.primordia.core.civ.vehicle.CaravanRules.extra(32, true) == 2);
        var cart = dev.primordia.core.civ.vehicle.VehicleRules.stats(dev.primordia.core.civ.vehicle.VehicleDesign.of("Cart",
                dev.primordia.core.civ.vehicle.VehiclePart.CART, java.util.List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS,
                        dev.primordia.core.civ.vehicle.VehiclePart.CARGO_CRATE), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT));
        check("the stock cart is a small hauler", dev.primordia.core.civ.vehicle.CaravanRules.extra(cart.cargo(), true) == 1);
    }

    static void robberyRules() {
        check("a poor road is robbed more", dev.primordia.core.civ.rival.RobberyRules.chance(dev.primordia.core.civ.rival.TradeRoute.Grade.TRAIL)
                > dev.primordia.core.civ.rival.RobberyRules.chance(dev.primordia.core.civ.rival.TradeRoute.Grade.ROAD)
                && dev.primordia.core.civ.rival.RobberyRules.chance(dev.primordia.core.civ.rival.TradeRoute.Grade.ROAD)
                > dev.primordia.core.civ.rival.RobberyRules.chance(dev.primordia.core.civ.rival.TradeRoute.Grade.RAIL));
        check("rail is rarely robbed", dev.primordia.core.civ.rival.RobberyRules.robs(dev.primordia.core.civ.rival.TradeRoute.Grade.RAIL, 0.05)
                && !dev.primordia.core.civ.rival.RobberyRules.robs(dev.primordia.core.civ.rival.TradeRoute.Grade.RAIL, 0.2));
        check("3 or 4 robbers", dev.primordia.core.civ.rival.RobberyRules.raiders(0.9) == 3 && dev.primordia.core.civ.rival.RobberyRules.raiders(0.1) == 4);
        var a = dev.primordia.core.civ.rival.RobberyRules.along(0, 0, 100, 0, 40, -30);
        check("a post is placed along the route and off its line", Math.abs(a.t() - 40) < 1e-9 && Math.abs(a.off() - 30) < 1e-9);
        java.util.List<dev.primordia.core.civ.rival.RobberyRules.Along> none = java.util.List.of();
        check("a city within the home stretch is never robbed", dev.primordia.core.civ.rival.RobberyRules.gap(120, none).isEmpty());
        var gap = dev.primordia.core.civ.rival.RobberyRules.gap(300, none);
        check("the ambush is in the middle of the open stretch", gap.isPresent() && Math.abs(gap.getAsDouble() - 214) < 1e-9);
        check("one Waystation at 250 guards a 300-block road",
                dev.primordia.core.civ.rival.RobberyRules.gap(300, java.util.List.of(new dev.primordia.core.civ.rival.RobberyRules.Along(250, 10))).isEmpty());
        check("too far off the line, it guards nothing",
                dev.primordia.core.civ.rival.RobberyRules.gap(300, java.util.List.of(new dev.primordia.core.civ.rival.RobberyRules.Along(250, 70))).isPresent());
        var mid = dev.primordia.core.civ.rival.RobberyRules.gap(700, java.util.List.of(new dev.primordia.core.civ.rival.RobberyRules.Along(250, 0),
                new dev.primordia.core.civ.rival.RobberyRules.Along(640, 0)));
        check("a hole between posts is where they wait", mid.isPresent() && Math.abs(mid.getAsDouble() - 445) < 1e-9);
        check("three posts guard 700 blocks", dev.primordia.core.civ.rival.RobberyRules.gap(700, java.util.List.of(
                new dev.primordia.core.civ.rival.RobberyRules.Along(250, 0), new dev.primordia.core.civ.rival.RobberyRules.Along(500, 0),
                new dev.primordia.core.civ.rival.RobberyRules.Along(640, 0))).isEmpty());
        check("red after three", !dev.primordia.core.civ.rival.RobberyRules.red(2) && dev.primordia.core.civ.rival.RobberyRules.red(3));
    }

    static void jobBoardRules() {
        check("no board, the Totem's numbers stand", dev.primordia.core.civ.JobBoardRules.targets(0, java.util.List.of(), 3).isEmpty());
        var t = dev.primordia.core.civ.JobBoardRules.targets(4, java.util.List.of(dev.primordia.core.civ.JobBoardRules.Tool.HOE,
                dev.primordia.core.civ.JobBoardRules.Tool.HOE, dev.primordia.core.civ.JobBoardRules.Tool.AXE), 2).orElseThrow();
        check("each hung tool is one job, each guard post one guard, an empty board none",
                t.get("gatherer") == 2 && t.get("builder") == 1 && t.get("hunter") == 0 && t.get("trader") == 0 && t.get("guard") == 2
                        && t.get("miner") == 0 && t.get("crier") == 0);
        check("the axe makes a builder, the pickaxe a miner, the note block a crier, emerald a trader",
                dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.AXE).equals("builder")
                        && dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.PICKAXE).equals("miner")
                        && dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.NOTE_BLOCK).equals("crier")
                        && dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.EMERALD).equals("trader")
                        && dev.primordia.core.civ.JobBoardRules.role(dev.primordia.core.civ.JobBoardRules.Tool.SWORD).equals("hunter"));
    }

    static void whistleRules() {
        check("orders that take guards away reach only the war party",
                dev.primordia.core.civ.war.WhistleRules.reaches(dev.primordia.core.civ.war.WhistleRules.Order.FOLLOW, 10, false) == 6
                        && dev.primordia.core.civ.war.WhistleRules.reaches(dev.primordia.core.civ.war.WhistleRules.Order.CHARGE, 10, true) == 7
                        && dev.primordia.core.civ.war.WhistleRules.reaches(dev.primordia.core.civ.war.WhistleRules.Order.HOLD, 10, false) == 10
                        && dev.primordia.core.civ.war.WhistleRules.reaches(dev.primordia.core.civ.war.WhistleRules.Order.POSTS, 3, false) == 3);
        check("an order lapses after 10 minutes or when its giver goes",
                dev.primordia.core.civ.war.WhistleRules.stands(0, 100, true) && !dev.primordia.core.civ.war.WhistleRules.stands(0, 12000, true)
                        && !dev.primordia.core.civ.war.WhistleRules.stands(0, 100, false));
        check("the radial: up is the first order, clockwise after, nothing in the middle",
                dev.primordia.core.civ.war.WhistleRules.wedge(0, -50, 5, 10) == 0 && dev.primordia.core.civ.war.WhistleRules.wedge(50, -10, 5, 10) == 1
                        && dev.primordia.core.civ.war.WhistleRules.wedge(-50, -10, 5, 10) == 4 && dev.primordia.core.civ.war.WhistleRules.wedge(3, 3, 5, 10) == -1);
        check("five orders for all guards, then a squad's own two", dev.primordia.core.civ.war.WhistleRules.Order.values().length == 7
                && dev.primordia.core.civ.war.WhistleRules.Order.byIndex(4) == dev.primordia.core.civ.war.WhistleRules.Order.POSTS);
    }

    static void skyfallRules() {
        check("night runs from dusk to dawn", !dev.primordia.core.civ.SkyfallRules.night(6000) && dev.primordia.core.civ.SkyfallRules.night(13000)
                && dev.primordia.core.civ.SkyfallRules.night(24000 * 5 + 18000) && !dev.primordia.core.civ.SkyfallRules.night(23000));
        check("the star falls at night, with a member near, after the wait",
                dev.primordia.core.civ.SkyfallRules.falls(true, true, 500, 400) && !dev.primordia.core.civ.SkyfallRules.falls(false, true, 500, 400)
                        && !dev.primordia.core.civ.SkyfallRules.falls(true, false, 500, 400) && !dev.primordia.core.civ.SkyfallRules.falls(true, true, 300, 400));
        check("the crater is a bowl: deepest in the middle, 0 at the rim, nothing past it",
                dev.primordia.core.civ.SkyfallRules.depth(0, 0) == dev.primordia.core.civ.SkyfallRules.DEPTH
                        && dev.primordia.core.civ.SkyfallRules.depth(dev.primordia.core.civ.SkyfallRules.RADIUS, 0) == 0
                        && dev.primordia.core.civ.SkyfallRules.depth(5, 5) == -1
                        && dev.primordia.core.civ.SkyfallRules.depth(3, 0) <= dev.primordia.core.civ.SkyfallRules.depth(1, 0));
        check("it lands out of the city but within sight", dev.primordia.core.civ.SkyfallRules.MIN > dev.primordia.core.civ.SkyfallRules.FALLBACK_MAX
                && dev.primordia.core.civ.SkyfallRules.MAX < dev.primordia.core.civ.SkyfallRules.NEAR);
    }

    static void spireRules() {
        var OWN = dev.primordia.core.civ.SpireRules.Hook.OWN;
        var ALLY = dev.primordia.core.civ.SpireRules.Hook.ALLIED;
        var OUT = dev.primordia.core.civ.SpireRules.Hook.OUT;
        var c = dev.primordia.core.civ.SpireRules.count(java.util.List.of(OWN, OWN, ALLY, OUT));
        check("a Spire counts its own and allied banners", c.atlas() == 4 && c.own() == 2 && c.allied() == 1 && c.banners() == 3 && !c.full()
                && c.line().equals("Spire: 3 of 4 banners (2 yours, 1 allied)"));
        var full = dev.primordia.core.civ.SpireRules.count(java.util.List.of(OWN, OWN, ALLY, ALLY));
        check("half your own and half allied fills it", full.full() && full.banners() == 4);
        var over = dev.primordia.core.civ.SpireRules.count(java.util.List.of(OWN, ALLY, ALLY, ALLY));
        check("allied banners count only up to your own", !over.full() && over.alliedCounted() == 1 && over.banners() == 2
                && over.line().contains("2 more allied wait on your own"));
        check("all yours fills it", dev.primordia.core.civ.SpireRules.count(java.util.List.of(OWN, OWN)).full()
                && dev.primordia.core.civ.SpireRules.count(java.util.List.of(OWN, OWN)).line().endsWith("(all yours)"));
        check("an empty Atlas never fills a Spire", !dev.primordia.core.civ.SpireRules.count(java.util.List.of()).full());
        check("only the leader raises the last banner, on a built Spire, once, when full",
                dev.primordia.core.civ.SpireRules.raise(false, true, false, full).orElseThrow() == dev.primordia.core.civ.SpireRules.Refusal.NOT_LEADER
                        && dev.primordia.core.civ.SpireRules.raise(true, false, false, full).orElseThrow() == dev.primordia.core.civ.SpireRules.Refusal.NOT_BUILT
                        && dev.primordia.core.civ.SpireRules.raise(true, true, true, full).orElseThrow() == dev.primordia.core.civ.SpireRules.Refusal.RAISED
                        && dev.primordia.core.civ.SpireRules.raise(true, true, false, c).orElseThrow() == dev.primordia.core.civ.SpireRules.Refusal.NOT_FULL
                        && dev.primordia.core.civ.SpireRules.raise(true, true, false, full).isEmpty());
        var hooks = dev.primordia.core.civ.SpireRules.hooks();
        check("24 hooks, all different, around the 3-wide shaft", hooks.size() == 24 && new java.util.HashSet<>(hooks).size() == 24
                && hooks.stream().allMatch(h -> Math.max(Math.abs(h.dx()), Math.abs(h.dz())) == 2 && Math.min(Math.abs(h.dx()), Math.abs(h.dz())) == 1));
        check("a banner's mark is how its city joined", dev.primordia.core.civ.SpireRules.mark(HeldKind.PARTNER) == dev.primordia.core.civ.SpireRules.Mark.COIN
                && dev.primordia.core.civ.SpireRules.mark(HeldKind.KINDRED) == dev.primordia.core.civ.SpireRules.Mark.LANTERN
                && dev.primordia.core.civ.SpireRules.mark(HeldKind.OCCUPIED) == dev.primordia.core.civ.SpireRules.Mark.BLADE);
        var spire = new TownBuilding.Placed(TownBuilding.SPIRE, new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0), java.util.UUID.randomUUID(), false);
        check("one Unity Spire per town", TownBuilding.refusal(TownBuilding.SPIRE, java.util.Optional.of(new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 0, 1)), 3,
                java.util.List.of(spire), 1000, 1000).orElseThrow() == TownBuilding.Refusal.ONE_ONLY
                && TownBuilding.refusal(TownBuilding.HOUSE, java.util.Optional.of(new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 0, 1)), 3,
                java.util.List.of(spire), 1000, 1000).isEmpty());
    }

    static void charterRules() {
        check("a Charter at level 3, another at 5", dev.primordia.core.civ.CharterRules.earned(2) == 0 && dev.primordia.core.civ.CharterRules.earned(3) == 1
                && dev.primordia.core.civ.CharterRules.earned(5) == 2 && dev.primordia.core.civ.CharterRules.owed(5, 1) == 1 && dev.primordia.core.civ.CharterRules.owed(3, 1) == 0);
        check("a Charter founds only on your own post, far enough out, up to two",
                dev.primordia.core.civ.CharterRules.refusal(true, 300, 300, 0) == null
                        && dev.primordia.core.civ.CharterRules.refusal(false, 300, 300, 0) != null
                        && dev.primordia.core.civ.CharterRules.refusal(true, 100, 300, 0) != null
                        && dev.primordia.core.civ.CharterRules.refusal(true, 300, 100, 0) != null
                        && dev.primordia.core.civ.CharterRules.refusal(true, 300, 300, 2) != null);
    }

    /** A plan's streets as a crowd walks them: solid ground with two clear blocks over it. */
    static dev.primordia.core.crowd.WalkGrid streets(dev.primordia.core.civ.CityBuilder.Plan plan) {
        java.util.function.Predicate<String> clear = b -> b == null || b.equals("air") || b.contains("carpet") || b.contains("poppy") || b.contains("dandelion")
                || b.contains("tulip") || b.contains("bluet") || b.contains("daisy") || b.contains("cornflower") || b.contains("allium") || b.contains("lily_of");
        return new dev.primordia.core.crowd.WalkGrid(plan.half, (x, z) -> {
            String under = plan.get(x, 0, z);
            boolean ground = under != null && !under.equals("air") && !under.startsWith("water") && !under.startsWith("farmland");
            return ground && clear.test(plan.get(x, 1, z)) && clear.test(plan.get(x, 2, z)) ? 0 : dev.primordia.core.crowd.WalkGrid.BLOCKED;
        });
    }

    /** How many lords find a place in a plan's Hall. */
    /** Who the guards of a great hall let in. */
    static void hallGate() {
        var gate = new Object() { dev.primordia.core.civ.rival.HallGate.Access at(boolean town, boolean war, int relation) { return dev.primordia.core.civ.rival.HallGate.access(town, war, relation); } };
        check("friends walk into a lord's hall", gate.at(true, false, 20) == dev.primordia.core.civ.rival.HallGate.Access.FREE);
        check("strangers pay", gate.at(true, false, 19) == dev.primordia.core.civ.rival.HallGate.Access.BRIBE && gate.at(false, false, 0) == dev.primordia.core.civ.rival.HallGate.Access.BRIBE);
        check("enemies are kept out, however well they were liked", gate.at(true, true, 90) == dev.primordia.core.civ.rival.HallGate.Access.SHUT && gate.at(true, false, -50) == dev.primordia.core.civ.rival.HallGate.Access.SHUT);
        check("a bribe grows with the place", dev.primordia.core.civ.rival.HallGate.bribe(1) == 100 && dev.primordia.core.civ.rival.HallGate.bribe(5) == 300);
        check("it is easier to slip in by night", dev.primordia.core.civ.rival.HallGate.unseen(true, false) > dev.primordia.core.civ.rival.HallGate.unseen(false, false)
                && dev.primordia.core.civ.rival.HallGate.unseen(false, true) < 0.5);
        check("leave ends with its day", dev.primordia.core.civ.rival.HallGate.holds(5, 5) && !dev.primordia.core.civ.rival.HallGate.holds(4, 5));
    }

    static int hallSeats(dev.primordia.core.civ.CityBuilder.Plan plan) {
        java.util.function.Predicate<String> air = b -> b == null || b.equals("air");
        return dev.primordia.core.civ.HallSeats.find((x, z) -> !air.test(plan.get(x, 0, z)) && air.test(plan.get(x, 1, z)) && air.test(plan.get(x, 2, z))
                && java.util.stream.IntStream.range(3, 17).anyMatch(h -> !air.test(plan.get(x, h, z)))).size();
    }

    /** Playtest 26 Dec: a city's people live all over it, and don't stand about in the square. */
    static void cityLife() {
        StringBuilder bad = new StringBuilder(), worst = new StringBuilder();
        for (String land : LANDS) for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var size : dev.primordia.core.civ.CitySize.TOWNS) {
                String name = " " + look + "/" + size;
                var plan = dev.primordia.core.civ.CityBuilder.build(kit(look, land), size, 7);
                var grid = streets(plan);
                java.util.List<dev.primordia.core.civ.CityLife.Place> places = new java.util.ArrayList<>();
                for (var p : dev.primordia.core.civ.CityLife.places(size, w -> dev.primordia.core.civ.CityWards.kindOf(look, size, w))) {
                    int[] at = grid.walkable(p.x(), p.z()) ? new int[] {p.x(), p.z()} : grid.nearest(p.x(), p.z(), 3);
                    if (at != null) places.add(new dev.primordia.core.civ.CityLife.Place(p.use(), at[0], at[1], p.lookX(), p.lookZ()));
                }
                if (System.getProperty("streets") != null && System.getProperty("streets").equals(look + "/" + size))
                    for (int z = -plan.half; z <= plan.half; z++) { StringBuilder r = new StringBuilder(); for (int x = -plan.half; x <= plan.half; x++) r.append(grid.walkable(x, z) ? '.' : plan.get(x, 1, z) != null && !plan.get(x, 1, z).equals("air") ? '#' : ' '); System.out.println(r); }
                var town = new dev.primordia.core.civ.CityLife.Town(places);
                int n = size == dev.primordia.core.civ.CitySize.VILLAGE ? 24 : size == dev.primordia.core.civ.CitySize.TOWN ? 48 : 80;
                var doors = dev.primordia.core.civ.CityBuilder.doors(look, size);
                double square = 0, most = 0;
                double[] share = new double[4];
                java.util.Set<Integer> used = new java.util.HashSet<>();
                int moved = 0, all = 0;
                for (int t = 1000; t < 11000; t += 500) {
                    int in = 0;
                    int[] quarter = new int[4], crowd = new int[places.size()];
                    for (int i = 0; i < n; i++) {
                        int at = town.at(i, t, doors.get(i % doors.size()));
                        var p = places.get(at);
                        used.add(at);
                        crowd[at]++;
                        if (Math.max(Math.abs(p.x()), Math.abs(p.z())) <= 10) in++;
                        quarter[(p.x() > 0 ? 1 : 0) + (p.z() > 0 ? 2 : 0)]++;
                        if (at != town.at(i, t - 500, doors.get(i % doors.size()))) moved++;
                        all++;
                        if (at != town.at(i, t, doors.get(i % doors.size()))) bad.append(name).append(" unsteady");
                    }
                    square += (double) in / n / 20;
                    for (int q = 0; q < 4; q++) { share[q] += (double) quarter[q] / n / 20; if (quarter[q] == 0 && size != dev.primordia.core.civ.CitySize.VILLAGE) bad.append(name).append(" empty quarter at ").append(t).append(java.util.Arrays.toString(quarter)); }
                    for (int c : crowd) most = Math.max(most, (double) c / n);
                }
                double limit = size == dev.primordia.core.civ.CitySize.VILLAGE ? 0.6 : 0.3;
                for (double q : share) if (q < 0.14) bad.append(name).append(" quarters ").append(java.util.Arrays.toString(share));
                if (square > limit) bad.append(name).append(" on the square ").append(square);
                if (most > 0.25) bad.append(name).append(" at one place ").append(most);
                if ((double) moved / all < 0.35 || (double) moved / all > 0.9) bad.append(name).append(" moving ").append((double) moved / all);
                worst.append(String.format("%s: %d places, %.0f%% on the square, %.0f%% on to somewhere new each half minute%n", name, used.size(), square * 100, 100.0 * moved / all));
                // Every place can be walked to from every door, and nobody walks through a wall on the way.
                // Two of a Builder town's houses open onto a shut passage behind its inner wall: nobody lives there.
                int lived = 0;
                for (int[] d : doors) if (grid.nearest(d[0], d[1], 2) != null) lived++;
                if (lived < doors.size() - 2) bad.append(name).append(" only ").append(lived).append(" of ").append(doors.size()).append(" houses can be lived in");
                for (var p : places) {
                    var way = dev.primordia.core.crowd.FlowField.to(grid, p.x(), p.z());
                    for (int[] d : doors) {
                        int[] from = grid.nearest(d[0], d[1], 2);
                        if (from == null) continue;
                        if (!way.reaches(from[0], from[1])) { bad.append(name).append(" no way from the door at ").append(d[0]).append(",").append(d[1]).append(" to ").append(p); continue; }
                        for (int lane = 0; lane < 3; lane++) {
                            int[] last = from;
                            for (int[] c : way.path(from[0], from[1], lane)) {
                                if (!grid.walkable(c[0], c[1]) || Math.hypot(c[0] - last[0], c[1] - last[1]) > 6) bad.append(name).append(" bad step ").append(c[0]).append(",").append(c[1]);
                                last = c;
                            }
                            if (last != from && (last[0] != p.x() || last[1] != p.z())) bad.append(name).append(" stops short of ").append(p);
                        }
                    }
                }
            }
        System.out.print(worst);
        check("a city's people are all over it, and every place can be reached" + bad, bad.length() == 0);

        var open = new dev.primordia.core.crowd.WalkGrid(20, (x, z) -> x == 0 && z != 10 ? dev.primordia.core.crowd.WalkGrid.BLOCKED : 0);
        var way = dev.primordia.core.crowd.FlowField.to(open, 10, 0);
        var path = way.path(-10, 0);
        check("a way goes round a wall by its gap", path.stream().anyMatch(c -> c[0] == 0 && c[1] == 10) && path.get(path.size() - 1)[0] == 10);
        var shut = new dev.primordia.core.crowd.WalkGrid(20, (x, z) -> x == 5 ? dev.primordia.core.crowd.WalkGrid.BLOCKED : 0);
        check("ground shut off from the rest is nobody's", shut.walkable(-10, 0) && !shut.walkable(10, 0)
                && dev.primordia.core.crowd.FlowField.to(shut, 10, 0).path(-10, 0).isEmpty());
        var field = new dev.primordia.core.crowd.WalkGrid(20, (x, z) -> 0);
        var east = dev.primordia.core.crowd.FlowField.to(field, 15, 0).path(-15, 0, 2).get(12);
        var west = dev.primordia.core.crowd.FlowField.to(field, -15, 0).path(15, 0, 2).get(12);
        check("two streams keep to their right", east[1] > 0 && west[1] < 0);

        var budget = new dev.primordia.core.anim.DetailBudget();
        int full = 0, posed = 0;
        for (int frame = 0; frame < 2; frame++) {
            full = posed = 0;
            for (int i = 0; i < 80; i++) switch (budget.tier(4 + i * 5, 1)) { case FULL -> full++; case REDUCED -> posed++; default -> {} }
            budget.frame();
        }
        check("a crowd close by: the nearest in full, some once a tick, the rest from shared poses: " + full + ", " + posed,
                full == dev.primordia.core.anim.DetailBudget.FULL && full + posed == dev.primordia.core.anim.DetailBudget.REDUCED);
        for (int i = 0; i < 10; i++) budget.tier(100, 1);
        budget.frame();
        check("a few creatures are drawn as ever", budget.tier(100, 1) == dev.primordia.core.anim.MeshLod.Tier.FULL);
    }

    /** The locked ground of a siege: who is thrown back at the wall, and where they land. */
    private static void siegeLock() {
        int ring = 38;
        check("siege lock: 24 blocks past the city's own ground, corners too", dev.primordia.core.civ.rival.CityGround.SQUARE.beyond(67, -67, dev.primordia.core.civ.CitySize.CITY) <= dev.primordia.core.civ.war.SiegeLock.MARGIN && dev.primordia.core.civ.rival.CityGround.SQUARE.beyond(67.5, 0, dev.primordia.core.civ.CitySize.CITY) > dev.primordia.core.civ.war.SiegeLock.MARGIN);
        check("siege lock: the city's own land, and the ground round it", dev.primordia.core.civ.rival.CityGround.SQUARE.beyond(43, -43, dev.primordia.core.civ.CitySize.CITY) <= 0 && dev.primordia.core.civ.rival.CityGround.SQUARE.beyond(44, 0, dev.primordia.core.civ.CitySize.CITY) > 0);
        double[] in = dev.primordia.core.civ.war.SiegeLock.foot(60, 10, 0, 0, ring).orElseThrow();
        check("siege lock: from outside, at the outer foot", in[0] == 43 && in[1] > 6 && in[1] < 8);
        double[] out = dev.primordia.core.civ.war.SiegeLock.foot(0, 0, -5, -60, ring).orElseThrow();
        check("siege lock: from inside, at the inner foot", out[1] == -36 && out[0] < -2.5 && out[0] > -3.5);
        check("siege lock: onto the wall is across it", dev.primordia.core.civ.war.SiegeLock.foot(0, 60, 0, 39, ring).isPresent());
        double[] near = dev.primordia.core.civ.war.SiegeLock.foot(42, 0, 0, 0, ring).orElseThrow();
        check("siege lock: at the foot already, they stay", near[0] == 42 && near[1] == 0);
        check("siege lock: no wall between, or off the wall itself", dev.primordia.core.civ.war.SiegeLock.foot(60, 0, 60, 60, ring).isEmpty()
                && dev.primordia.core.civ.war.SiegeLock.foot(0, 0, 20, 20, ring).isEmpty() && dev.primordia.core.civ.war.SiegeLock.foot(39, 0, 0, 0, ring).isEmpty());
        boolean all = true;
        for (int a = 0; a < 360; a += 7)
            for (int r = 5; r <= 30; r += 5) {
                double fx = 70 * Math.cos(Math.toRadians(a)), fz = 70 * Math.sin(Math.toRadians(a));
                var foot = dev.primordia.core.civ.war.SiegeLock.foot(fx, fz, r * Math.sin(a), r * Math.cos(a), ring);
                var back = dev.primordia.core.civ.war.SiegeLock.foot(r * Math.sin(a), r * Math.cos(a), fx, fz, ring);
                all &= foot.isPresent() && dev.primordia.core.civ.war.SiegeLock.side(foot.get()[0], foot.get()[1], ring) == dev.primordia.core.civ.war.SiegeLock.Side.OUTSIDE;
                all &= back.isPresent() && dev.primordia.core.civ.war.SiegeLock.side(back.get()[0], back.get()[1], ring) == dev.primordia.core.civ.war.SiegeLock.Side.INSIDE;
            }
        check("siege lock: from every way in or out, nobody ends past the wall", all);
    }

    /** What a city's market keeper, captain and priest ask of a town, and who of its workers they are. */
    /** Every town and city keeps a tavern, and a band of soldiers waits in it for a few days. */
    private static void tavern() {
        for (CityKit.Look look : CityKit.Look.values()) for (CitySize size : List.of(CitySize.TOWN, CitySize.CITY)) {
            List<dev.primordia.core.civ.CityWards.Kind> own = dev.primordia.core.civ.CityGrid.WARDS.stream().map(w -> dev.primordia.core.civ.CityWards.kindOf(look, size, w)).toList();
            var ward = dev.primordia.core.civ.rival.TavernRules.ward(own, java.util.Map.of());
            check("a " + look + " " + size + " has a tavern, and only a house or a garden gives way for it", ward.isPresent() && dev.primordia.core.civ.CityWards.job(look, size,
                    dev.primordia.core.civ.CityGrid.WARDS.get(ward.get()), java.util.Map.of()).filter(j -> !j.name().equals("Farmer")).isEmpty());
            check("its keeper is there", dev.primordia.core.civ.CityWards.job(look, size, dev.primordia.core.civ.CityGrid.WARDS.get(ward.get()), java.util.Map.of(ward.get(), dev.primordia.core.civ.CityWards.Kind.TAVERN))
                    .filter(j -> dev.primordia.core.civ.rival.FolkTalk.Folk.of(j.name()).equals(java.util.Optional.of(dev.primordia.core.civ.rival.FolkTalk.Folk.TAVERN))).isPresent());
            check("one its holder has built there moves it", !ward.equals(dev.primordia.core.civ.rival.TavernRules.ward(own, java.util.Map.of(ward.get(), dev.primordia.core.civ.CityWards.Kind.WORKS))));
            check("one its holder has put up is enough", dev.primordia.core.civ.rival.TavernRules.ward(own, java.util.Map.of(0, dev.primordia.core.civ.CityWards.Kind.TAVERN)).isEmpty());
        }
        var lines = dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 1).toList();
        java.util.Set<Integer> counts = new java.util.HashSet<>(), tiers = new java.util.HashSet<>();
        for (int n = 0; n < 400; n++) {
            long seed = dev.primordia.core.civ.rival.TavernRules.seed(n * 7919L, n % 11);
            var band = dev.primordia.core.civ.rival.TavernRules.band(seed, lines, dev.primordia.core.civ.war.Troop::next).orElseThrow();
            check("the same band for everybody", band.equals(dev.primordia.core.civ.rival.TavernRules.band(seed, lines, dev.primordia.core.civ.war.Troop::next).orElseThrow()));
            check("three times a recruit's price", dev.primordia.core.civ.rival.TavernRules.price(band) == 3.0 * band.count() * dev.primordia.core.civ.war.Offers.price(band.troop(), false));
            counts.add(band.count());
            tiers.add(band.troop().tier());
        }
        check("bands of 6 to 12, of the second to the fourth rank: " + counts + tiers, counts.equals(java.util.Set.of(6, 9, 12)) && tiers.equals(java.util.Set.of(2, 3, 4)));
        for (CityKit.Look look : CityKit.Look.values()) for (CitySize size : List.of(CitySize.TOWN, CitySize.CITY)) {
            List<dev.primordia.core.civ.CityWards.Kind> own = dev.primordia.core.civ.CityGrid.WARDS.stream().map(w -> dev.primordia.core.civ.CityWards.kindOf(look, size, w)).toList();
            int tavern = dev.primordia.core.civ.rival.TavernRules.ward(own, java.util.Map.of()).orElseThrow();
            var gang = dev.primordia.core.civ.rival.CityPlans.spare(own, java.util.Map.of(tavern, dev.primordia.core.civ.CityWards.Kind.TAVERN));
            check("a " + look + " " + size + " has a back street, and its tavern", gang.isPresent() && gang.get() != tavern);
            var w = dev.primordia.core.civ.CityGrid.WARDS.get(gang.orElseThrow());
            var placed = java.util.Map.of(gang.get(), dev.primordia.core.civ.CityWards.Kind.BACK_STREET);
            var plan = CityBuilder.build(CityKit.of(look, null, null), size, 7, placed);
            var leader = dev.primordia.core.civ.CityWards.job(look, size, w, placed).orElseThrow();
            check("its leader is there, with room to stand", leader.name().equals("Gang leader") && open(plan, leader.dx(), leader.dz()));
            var jail = dev.primordia.core.civ.rival.CityPlans.spare(own, java.util.Map.of(tavern, dev.primordia.core.civ.CityWards.Kind.TAVERN, gang.get(), dev.primordia.core.civ.CityWards.Kind.BACK_STREET));
            check("and a jail beside them", jail.isPresent());
            var held = java.util.Map.of(jail.orElseThrow(), dev.primordia.core.civ.CityWards.Kind.JAIL);
            var jailer = dev.primordia.core.civ.CityWards.job(look, size, dev.primordia.core.civ.CityGrid.WARDS.get(jail.get()), held).orElseThrow();
            check("its jailer has room to stand", jailer.name().equals("Jailer") && open(CityBuilder.build(CityKit.of(look, null, null), size, 7, held), jailer.dx(), jailer.dz()));
            var cells = dev.primordia.core.civ.CityWards.cells(look, size, dev.primordia.core.civ.CityGrid.WARDS.get(jail.get()), held);
            var jailed = CityBuilder.build(CityKit.of(look, null, null), size, 7, held);
            check("a prisoner has room in each of its cells", cells.size() == 5 && cells.stream().allMatch(s -> open(jailed, s[0], s[2])));
            for (int[] at : dev.primordia.core.civ.CityBackStreet.yard(w)) check("thugs have room in the yard", open(plan, at[0], at[1]));
        }
        java.util.Set<dev.primordia.core.civ.rival.GangRules.Kind> jobs = new java.util.HashSet<>();
        for (int n = 0; n < 60; n++) {
            java.util.UUID city = new java.util.UUID(n * 7919L, 3);
            jobs.add(dev.primordia.core.civ.rival.GangRules.job(city, n % 7, true).kind());
            check("no fight where there are none", dev.primordia.core.civ.rival.GangRules.job(city, n % 7, false).kind() == dev.primordia.core.civ.rival.GangRules.Kind.BRING);
        }
        check("both kinds of job come up", jobs.size() == 2);
        check("three thugs for one, five at most", dev.primordia.core.civ.rival.GangRules.thugs(1) == 3 && dev.primordia.core.civ.rival.GangRules.thugs(9) == 5);
        check("a leader pays an old friend more, to a point", dev.primordia.core.civ.rival.GangRules.pay(100, 0) == 100 && dev.primordia.core.civ.rival.GangRules.pay(100, 50) == 150);
        check("a tavern keeper speaks for nobody", dev.primordia.core.civ.rival.VoiceJobs.seats(List.of("Tavern keeper", "Farmer", "Mason")).keySet().equals(java.util.Set.of(1, 2)));
    }

    private static boolean open(CityBuilder.Plan p, int x, int z) {
        return List.of(1, 2).stream().allMatch(y -> p.get(x, y, z) == null || p.get(x, y, z).equals("air"));
    }

    private static void voiceJobs() {
        var roles = dev.primordia.core.civ.rival.Voice.Role.values();
        java.util.Set<dev.primordia.core.civ.rival.VoiceJobs.Kind> seen = new java.util.HashSet<>();
        for (int n = 0; n < 300; n++) {
            java.util.UUID city = new java.util.UUID(7, n * 7919L);
            for (var r : roles) {
                var job = dev.primordia.core.civ.rival.VoiceJobs.job(city, r, n % 9, List.of("minecraft:wheat"), true);
                check("only a governor has no job of this kind", job.isPresent() == (r != dev.primordia.core.civ.rival.Voice.Role.CHIEF));
                check("and it is the same whenever it is asked", job.equals(dev.primordia.core.civ.rival.VoiceJobs.job(city, r, n % 9, List.of("minecraft:wheat"), true)));
                job.ifPresent(j -> seen.add(j.kind()));
                check("with nowhere to go nobody sends a message", dev.primordia.core.civ.rival.VoiceJobs.job(city, r, n % 9, List.of("minecraft:wheat"), false).filter(j -> j.kind() == dev.primordia.core.civ.rival.VoiceJobs.Kind.WORD).isEmpty());
            }
        }
        check("both kinds of job come up", seen.size() == 2);
        var seats = dev.primordia.core.civ.rival.VoiceJobs.seats(List.of("Smith", "Shrine keeper", "Soldier", "Soldier"));
        check("the first soldier is captain and the shrine keeper priest", seats.equals(java.util.Map.of(2, dev.primordia.core.civ.rival.Voice.Role.CAPTAIN, 1, dev.primordia.core.civ.rival.Voice.Role.SPEAKER)));
        check("where there are none, others are", dev.primordia.core.civ.rival.VoiceJobs.seats(List.of("Farmer", "Mason")).size() == 2
                && dev.primordia.core.civ.rival.VoiceJobs.seats(List.of("Shrine keeper")).equals(java.util.Map.of(0, dev.primordia.core.civ.rival.Voice.Role.SPEAKER)) && dev.primordia.core.civ.rival.VoiceJobs.seats(List.of()).isEmpty());
        check("a lean has an end", dev.primordia.core.civ.rival.VoiceJobs.leaned(55, 10) == dev.primordia.core.civ.rival.VoiceJobs.MOST_LEAN);
    }
}
