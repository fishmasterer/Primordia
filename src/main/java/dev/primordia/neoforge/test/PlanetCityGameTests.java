package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRoads;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetCitizens;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.people.PlanetPeoplesData;
import dev.primordia.neoforge.voyage.people.PlanetRoads;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * A planet's cities in the game (docs/planet-peoples.md, "Cities"; brief P6-a): one is built once, held, and kept
 * through a restart and a prune; its citizens, its carts and its war parties are there while a player is, and it
 * answers a ship by what that ship's team has done.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetCityGameTests {
    private PlanetCityGameTests() {}

    /** A planet closes when its chunks are done, on other threads, while test ticks race on. */
    private static final int PATIENCE = 60000;

    /** A wooded planet with two nations of a city each, 300 blocks apart. */
    private static PlanetRecipe cityWorld(String star) {
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", star, 5, PlanetRecipe.Life.NONE);
        var pad = bare.script().pads().get(0);
        var places = List.of(new PlanetCharacter.Place(pad.x() + 250, pad.z(), 0, 42, 0), new PlanetCharacter.Place(pad.x() + 250, pad.z() + 300, 0, 42, 1));
        // Neither of them hermits, who hide from strangers.
        for (long seed = 77; ; seed++) {
            var people = new PlanetCharacter.People(seed, "ape", 0, places);
            PlanetRecipe made = bare.withCharacter(PlanetCharacter.none(bare.life()).withPeople(PlanetCharacter.Tech.NATIONS, Optional.of(people)));
            if (CityRules.found(made).orElseThrow().nations().stream().noneMatch(n -> n.trait() == RivalTrait.HERMIT)) return made;
        }
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        PlanetPeoples.forTestsForget(level.getServer(), recipe.id().dimension());
        return (PlanetLevel) level;
    }

    private static void force(ServerLevel level, int x, int z, int half, boolean on) {
        for (int cx = (x - half) >> 4; cx <= (x + half) >> 4; cx++) for (int cz = (z - half) >> 4; cz <= (z + half) >> 4; cz++) {
            if (on) level.getChunk(cx, cz);
            level.setChunkForced(cx, cz, on);
        }
    }

    private static Cities cities(MinecraftServer server, PlanetId id) {
        return PlanetPeoples.of(server, id.dimension()).flatMap(PlanetPeople::cities).orElseThrow();
    }

    private static void put(MinecraftServer server, PlanetId id, Cities c) {
        PlanetPeoples.forTestsPut(server, PlanetPeoples.of(server, id.dimension()).orElseThrow().withCities(c).withDay(WorldClock.day(server)));
    }

    private static void home(GameTestHelper helper, ServerPlayer p) {
        p.stopRiding();
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
    }

    private static void assertClosed(GameTestHelper helper, PlanetId id) {
        helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for " + id.dimension() + " to close");
    }

    private static int count(ServerLevel level, City c, net.minecraft.world.level.block.Block block) {
        int n = 0, h = RivalCityLayout.footprint(c.size());
        for (BlockPos at : BlockPos.betweenClosed(c.x() - h, c.y() - 1, c.z() - h, c.x() + h, c.y() + 30, c.z() + h)) if (level.getBlockState(at).is(block)) n++;
        return n;
    }

    /**
     * A city is laid when a player comes near and never twice, on ground nobody may change; a restart and a prune leave
     * it as it was; taken by another nation, it stands as it did in that nation's colour.
     */
    @GameTest(template = "floor", batch = "planet_cities", timeoutTicks = PATIENCE)
    public static void aPlanetCityIsBuiltOnceAndKept(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = cityWorld("city-built");
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        City first = CityRules.found(recipe).orElseThrow().cities().get(0);
        p.teleportTo(level, first.x() - 400, 200, first.z(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(cities(server, id).cities().size() == 2 && !cities(server, id).cities().get(0).started(), "Known, but not begun from 400 blocks");
        force(level, first.x(), first.z(), 90, true);
        p.teleportTo(level, first.x() - 200, 200, first.z(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        City begun = cities(server, id).cities().get(0);
        helper.assertTrue(begun.started() && !begun.built() && begun.rows() > 0, "Begun from 200 blocks, some rows at a time: " + begun.rows());
        PlanetCities.forTestsBuild(level, 0);
        City c = cities(server, id).cities().get(0);
        helper.assertTrue(c.built() && !cities(server, id).cities().get(1).started(), "Built, and only the city near");
        helper.assertTrue(level.getBlockState(new BlockPos(c.x(), c.y() + 2, c.z())).is(Blocks.BELL), "A bell on its square");
        var mine = net.minecraft.world.item.DyeColor.byName(cities(server, id).nations().get(0).colour(), null);
        var theirs = net.minecraft.world.item.DyeColor.byName(cities(server, id).nations().get(1).colour(), null);
        int own = count(level, c, wool(mine)) + count(level, c, carpet(mine)), other = count(level, c, wool(theirs)) + count(level, c, carpet(theirs));
        helper.assertTrue(own > other, "In its nation's colour: " + own + " against " + other);

        BlockPos mark = new BlockPos(c.x() + 5, c.y() + 1, c.z() + 5), ring = new BlockPos(c.x() + CityRules.held(c), c.y() + 1, c.z());
        level.setBlockAndUpdate(mark, Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(ring, Blocks.GOLD_BLOCK.defaultBlockState());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(level.getBlockState(mark).is(Blocks.GOLD_BLOCK), "Not laid again");
        helper.assertTrue(!p.gameMode.destroyBlock(mark) && !p.gameMode.destroyBlock(ring), "Nobody breaks a block of the city or its ring");
        level.explode(null, c.x() + 5.5, c.y() + 2.5, c.z() + 5.5, 4f, Level.ExplosionInteraction.TNT);
        helper.assertTrue(level.getBlockState(mark).is(Blocks.GOLD_BLOCK), "Nor blows one up");
        helper.assertTrue(PlanetPeoples.near(level, ring.east(60), CityRules.NO_COLONY) && !PlanetPeoples.near(level, ring.east(70), CityRules.NO_COLONY), "No colony within 64 blocks of it");
        PlanetPeople before = PlanetPeoples.of(server, id.dimension()).orElseThrow();
        helper.assertTrue(WorldStoreGameTests.reload(server, PlanetPeoplesData.KIND).of(id.dimension()).orElseThrow().equals(before), "After a restart it is as it was");

        // Another nation's now: the same city, painted over.
        put(server, id, cities(server, id).city(0, x -> x.withNation(1)));
        helper.assertTrue(!cities(server, id).cities().get(0).built(), "It is to be painted");
        PlanetCities.forTestsBuild(level, 0);
        int after = count(level, c, wool(theirs)) + count(level, c, carpet(theirs));
        helper.assertTrue(after > other && level.getBlockState(new BlockPos(c.x(), c.y() + 2, c.z())).is(Blocks.BELL), "It flies the colour of who holds it: " + after);
        force(level, first.x(), first.z(), 90, false);
        home(helper, p);
        helper.startSequence().thenIdle(2).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts"))
                .thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
                    PlanetLevel again = (PlanetLevel) RuntimePlanets.open(server, id);
                    helper.assertTrue(again.getBlockState(new BlockPos(c.x(), c.y() + 2, c.z())).is(Blocks.BELL) && again.getBlockState(ring).is(Blocks.GOLD_BLOCK), "It stands after a prune, its ring with it");
                    RuntimePlanets.drop(server, id);
                    PlanetPeoples.forTestsForget(server, id.dimension());
                }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /** A city whose land somebody had claimed first isn't built, and that land stays theirs. */
    @GameTest(template = "floor", batch = "planet_cities", timeoutTicks = PATIENCE)
    public static void aClaimedCitySiteStaysItsOwners(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = cityWorld("city-claimed");
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        City c = CityRules.found(recipe).orElseThrow().cities().get(0);
        var chunk = new dev.primordia.core.claim.ChunkRef(id.dimension(), c.x() >> 4, c.z() >> 4);
        // As a world from before cities has it: claimed with no city known there.
        dev.primordia.neoforge.claim.Claims.map(server).claim(chunk, dev.primordia.core.claim.Claimant.player(p.getUUID()), 0);
        force(level, c.x(), c.z(), 90, true);
        p.teleportTo(level, c.x(), level.getMaxBuildHeight() - 40, c.z(), 0, 0);
        for (int i = 0; i < 5; i++) PlanetPeoples.forTestsTick(server);
        helper.assertTrue(!cities(server, id).cities().get(0).started(), "It is left unbuilt");
        BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, new BlockPos(c.x(), 0, c.z()));
        level.setBlockAndUpdate(at, Blocks.DIRT.defaultBlockState());
        helper.assertTrue(!PlanetPeoples.held(level, at) && PlanetCities.cityAt(level, at.getX(), at.getZ()).isEmpty(), "And holds nothing");
        dev.primordia.neoforge.claim.Claims.map(server).forceUnclaim(chunk);
        force(level, c.x(), c.z(), 90, false);
        home(helper, p);
        RuntimePlanets.drop(server, id);
        PlanetPeoples.forTestsForget(server, id.dimension());
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    private static net.minecraft.world.level.block.Block wool(net.minecraft.world.item.DyeColor c) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(c.getName() + "_wool"));
    }

    private static net.minecraft.world.level.block.Block carpet(net.minecraft.world.item.DyeColor c) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(c.getName() + "_carpet"));
    }

    /**
     * By day its people are about; a stranger's ship draws a crowd, a frightened city runs indoors, and one that was
     * hurt turns its wall engines on that team and no other. A cart drives between two cities at trade, and a war party
     * at the gate takes the city or doesn't by the fight a player sees.
     */
    @GameTest(template = "floor", batch = "planet_cities", timeoutTicks = PATIENCE)
    public static void aPlanetCityLivesAndAnswers(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = cityWorld("city-lives");
        PlanetId id = recipe.id();
        String dim = id.dimension();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        City a = CityRules.found(recipe).orElseThrow().cities().get(0), b = CityRules.found(recipe).orElseThrow().cities().get(1);
        long was = server.overworld().getDayTime(), dawn = was - Math.floorMod(was, 24_000L);
        server.overworld().setDayTime(dawn + 6_000);
        force(level, a.x(), (a.z() + b.z()) / 2, 240, true);
        p.teleportTo(level, a.x() - 60, 200, a.z(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        PlanetCities.forTestsBuild(level, 0);
        PlanetCities.forTestsBuild(level, 1);
        put(server, id, cities(server, id).withState(0, 1, Cities.State.TRADE));
        City c = cities(server, id).cities().get(0);
        String team = PlanetPeoples.team(server, p.getUUID()), others = PlanetPeoples.team(server, q.getUUID());
        ShipEntity ship = ShipTools.forTestsShip(p, level, new BlockPos(c.x() + 10, c.y() + 60, c.z()), ShipLayout.starter(Hull.DART));
        ship.setNoGravity(true);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            // Citizens by day, and the crowd.
            PlanetPeoples.forTestsTick(server);
            List<CreatureEntity> out = PlanetCitizens.forTestsShown(level, dim, 0);
            helper.assertTrue(!out.isEmpty() && out.size() <= CityRules.CITIZENS && out.stream().allMatch(PeopleMembers::isMember), "Its people are about: " + out.size());
            helper.assertTrue(cities(server, id).cities().get(0).seen().contains(team), "The team has seen it");
            helper.assertTrue(PlanetCities.forTestsEngines(level, 0) == CityRules.ENGINES, "An engine on each corner");
            helper.assertTrue(PlanetCities.forTestsGreet(level, 0, ship) == CityRules.Welcome.CROWD, "A stranger draws a crowd");
            helper.assertTrue(cities(server, id).cities().get(0).remembers(team, PeopleMemory.FROM_SKY), "It came from the sky");
            // A fright.
            ShipTools.forTestsReady(ship);
            ship.moveTo(c.x() + 10, c.y() + 20, c.z());
            PlanetCities.toolUsed(ship);
            City scared = cities(server, id).cities().get(0);
            helper.assertTrue(scared.remembers(team, PeopleMemory.PANICKED) && scared.mood(others) == 0, "A tool used over it frightens it, of that team");
            helper.assertTrue(PlanetCities.forTestsGreet(level, 0, ship) != CityRules.Welcome.GUNS, "But is no harm");
            // Harm.
            PlanetCities.struck(level, c.x() + 20, c.z(), p);
            helper.assertTrue(PlanetCities.forTestsGreet(level, 0, ship) == CityRules.Welcome.GUNS, "Hurt, its engines turn on that team's ship");
            helper.assertTrue(cities(server, id).cities().get(1).mood(team) == 0, "The other city knows nothing of it");
            // Clear of the trees.
            ship.moveTo(c.x() - 80, c.y() + 40, c.z());
            p.startRiding(ship, true);
        }).thenWaitUntil(() -> {
            PlanetPeoples.forTestsTick(server);
            helper.assertTrue(ship.getHealth() < ship.getMaxHealth() || !ship.isAlive(), "Its bolts hit the ship");
        }).thenExecute(() -> {
            p.stopRiding();
            ship.discard();
            // A cart on the road, halfway at midday.
            CityRoads.Spot at = CityRoads.cart(c, cities(server, id).cities().get(1), 6_000);
            p.teleportTo(level, at.x() + 20, 200, at.z(), 0, 0);
            PlanetPeoples.forTestsTick(server);
            List<VehicleEntity> carts = PlanetRoads.forTestsVehicles(level);
            helper.assertTrue(carts.size() == 2 && carts.stream().allMatch(v -> v.getPassengers().size() == 1 && Math.hypot(v.getX() - at.x(), v.getZ() - at.z()) < 30), "A cart each way passes: " + carts.size());
        }).thenIdle(40).thenExecute(() -> {
            helper.assertTrue(PlanetRoads.forTestsVehicles(level).size() == 2, "They stay on the road");
            // War: five vehicles from the second city at the first one's gate, by night.
            put(server, id, cities(server, id).withState(0, 1, Cities.State.WAR).city(0, x -> x.with(50, 4, 0, 100))
                    .withMarches(List.of(new Cities.March(1, 0, 1, 5, WorldClock.day(server)))));
            server.overworld().setDayTime(dawn + CityRoads.ASSAULT + 100);
            p.teleportTo(level, c.x() + 60, 200, c.z() + 60, 0, 0);
        }).thenWaitUntil(() -> {
            if (helper.getLevel().getGameTime() % 20 == 0) PlanetPeoples.forTestsTick(server);
            helper.assertTrue(PlanetRoads.forTestsVehicles(level).size() == 5 && PlanetRoads.forTestsGate(level) > 0, "They work at the gate: " + PlanetRoads.forTestsVehicles(level).size() + ", " + PlanetRoads.forTestsGate(level));
        }).thenWaitUntil(() -> {
            if (helper.getLevel().getGameTime() % 20 == 0) PlanetPeoples.forTestsTick(server);
            helper.assertTrue(cities(server, id).cities().get(0).nation() == 1, "With no engine on its walls, it falls: " + PlanetRoads.forTestsGate(level));
        }).thenExecute(() -> {
            Cities now = cities(server, id);
            helper.assertTrue(now.marches().isEmpty() && now.victor().orElseThrow().index() == 1 && now.cities().size() == 2, "One nation holds both");
            PlanetPeoples.forTestsTick(server);
            helper.assertTrue(PlanetRoads.forTestsVehicles(level).isEmpty(), "The war party is gone");
            server.overworld().setDayTime(was);
            force(level, a.x(), (a.z() + b.z()) / 2, 240, false);
            home(helper, p);
            RuntimePlanets.drop(server, id);
            PlanetPeoples.forTestsForget(server, dim);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    private static boolean gateShut(ServerLevel level, City c, dev.primordia.core.civ.war.SiegeRules.Gate g) {
        int[] f = g.face(dev.primordia.core.civ.CityGrid.WALL, 0);
        for (int dy = -3; dy <= 4; dy++)
            if (level.getBlockState(new BlockPos(c.x() + f[0], c.y() + dy, c.z() + f[1])).is(dev.primordia.neoforge.civ.war.Sieges.CITY_GATE.get())) return true;
        return false;
    }

    private static City liked(City c, String team, long day) {
        for (int i = 0; i < 2; i++) c = c.remember(team, PeopleMemory.FOUGHT_FOR, day);
        return c;
    }

    /**
     * On foot at a planet's city (brief P6-b): its chief, keeper and guards are there; the gate shuts on a team the city
     * hates and opens to a stranger who comes unarmed; the market sells to a team it likes; a request is done at the
     * chief's desk; and in an assault every gate is shut, the market closed and the chief on the wall.
     */
    @GameTest(template = "floor", batch = "planet_cities", timeoutTicks = PATIENCE)
    public static void dealingWithAPlanetCityOnFoot(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = cityWorld("city-foot");
        PlanetId id = recipe.id();
        String dim = id.dimension();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        City a = CityRules.found(recipe).orElseThrow().cities().get(0);
        long was = server.overworld().getDayTime(), dawn = was - Math.floorMod(was, 24_000L);
        server.overworld().setDayTime(dawn + 6_000);
        force(level, a.x(), a.z(), 120, true);
        p.teleportTo(level, a.x() - 60, 200, a.z(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        PlanetCities.forTestsBuild(level, 0);
        long day = WorldClock.day(server);
        String team = PlanetPeoples.team(server, p.getUUID());
        City c = cities(server, id).cities().get(0);
        var south = dev.primordia.core.civ.war.SiegeRules.Gate.SOUTH;
        int[] out = south.face(dev.primordia.core.civ.CityGrid.WALL + 6, 0);
        p.teleportTo(level, c.x() + out[0] + 0.5, c.y() + 1, c.z() + out[1] + 0.5, 0, 0);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            CreatureEntity chief = dev.primordia.neoforge.voyage.people.CityVisits.forTestsStaff(level, dim, 0, "chief");
            CreatureEntity keeper = dev.primordia.neoforge.voyage.people.CityVisits.forTestsStaff(level, dim, 0, "keeper");
            helper.assertTrue(chief != null && keeper != null && dev.primordia.neoforge.voyage.people.CityVisits.forTestsStaff(level, dim, 0, "guard0") != null, "Its chief, keeper and guards are there");
            helper.assertTrue(!gateShut(level, c, south), "The gate is open to a stranger who comes unarmed");
            // Hated: the gate shuts in their face.
            City hated = c;
            for (int i = 0; i < 3; i++) hated = hated.remember(team, PeopleMemory.CITY_HARMED, day - i);
            City h = hated;
            put(server, id, cities(server, id).city(0, x -> h));
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            helper.assertTrue(gateShut(level, c, south), "The gate shuts on a team the city hates");
            put(server, id, cities(server, id).city(0, x -> c));
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            helper.assertTrue(!gateShut(level, c, south), "And opens again to a stranger");

            // The market: not to a stranger; to a team it likes, a lot of the good only it sells.
            dev.primordia.neoforge.money.Money.earn(p, 100, dev.primordia.core.money.MoneyRules.DEBUG);
            int purse = dev.primordia.neoforge.money.Money.balance(p);
            dev.primordia.neoforge.voyage.people.CityVisits.act(p, keeper, dev.primordia.neoforge.voyage.people.CityVisits.BUY_GOOD);
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == purse, "The market won't sell to a stranger");
            put(server, id, cities(server, id).city(0, x -> liked(x, team, day)));
            Cities all = cities(server, id);
            var good = dev.primordia.core.galaxy.people.CityDeals.good(all, all.cities().get(0), PlanetPeoples.of(server, dim).orElseThrow().seed());
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(good.item()));
            int had = p.getInventory().countItem(item);
            dev.primordia.neoforge.voyage.people.CityVisits.act(p, keeper, dev.primordia.neoforge.voyage.people.CityVisits.BUY_GOOD);
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == purse - good.price() && p.getInventory().countItem(item) == had + dev.primordia.core.galaxy.people.CityDeals.LOT,
                    "Liked, it sells its own good: " + dev.primordia.neoforge.money.Money.balance(p) + " of " + purse);
            City traded = cities(server, id).cities().get(0);
            helper.assertTrue(traded.remembers(team, PeopleMemory.TRADE_DONE) && dev.primordia.core.galaxy.people.CityDeals.left(traded, team, day) == dev.primordia.core.galaxy.people.CityDeals.LOTS - 1, "Trade is remembered and counted");

            // A request: bring what the planet lacks, handed in at the chief's desk.
            put(server, id, cities(server, id).city(0, x -> dev.primordia.core.galaxy.people.CityDeals.take(x,
                    new dev.primordia.core.galaxy.people.CityDeals.Request(dev.primordia.core.galaxy.people.CityDeals.Ask.BRING, 0, -1, "", 1), team, day)));
            Cities now = cities(server, id);
            var q = dev.primordia.core.galaxy.people.CityDeals.offer(now, now.cities().get(0), team, day, false, java.util.Set.of()).orElseThrow();
            helper.assertTrue(q.ask() == dev.primordia.core.galaxy.people.CityDeals.Ask.BRING, "The request taken stands: " + q);
            var want = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(q.item()));
            p.getInventory().add(new net.minecraft.world.item.ItemStack(want, q.count()));
            double before = now.cities().get(0).mood(team);
            dev.primordia.neoforge.voyage.people.CityVisits.act(p, chief, dev.primordia.neoforge.voyage.people.CityVisits.HAND);
            City done = cities(server, id).cities().get(0);
            helper.assertTrue(done.remembers(team, PeopleMemory.REQUEST_DONE) && done.mood(team) > before && done.book().deal(team).done() == day
                    && p.getInventory().countItem(want) == 0, "The request is done and remembered");

            // An assault: every gate shut, the market closed, the chief on the wall over the gate.
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsAssault(level, 0, "town:00000000-0000-0000-0000-0000000000aa", south);
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            for (var g : dev.primordia.core.civ.war.SiegeRules.Gate.values()) helper.assertTrue(gateShut(level, c, g), "In an assault the " + g + " gate is shut to everyone");
            int lots = dev.primordia.core.galaxy.people.CityDeals.left(cities(server, id).cities().get(0), team, day), purse2 = dev.primordia.neoforge.money.Money.balance(p);
            dev.primordia.neoforge.voyage.people.CityVisits.act(p, keeper, dev.primordia.neoforge.voyage.people.CityVisits.BUY_GOOD);
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == purse2 && dev.primordia.core.galaxy.people.CityDeals.left(cities(server, id).cities().get(0), team, day) == lots,
                    "The keeper doesn't trade during an assault");
            helper.assertTrue(chief.getY() > c.y() + 3, "The chief is on the wall: " + chief.getY() + " over " + c.y());
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsGate(dim, 0, 1);
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            helper.assertTrue(!gateShut(level, c, south) && gateShut(level, c, dev.primordia.core.civ.war.SiegeRules.Gate.NORTH), "The gate given way is open, the rest shut");
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsEnd(dim, 0);
            dev.primordia.neoforge.voyage.people.CityVisits.forTestsTick(level, 0);
            helper.assertTrue(!gateShut(level, c, dev.primordia.core.civ.war.SiegeRules.Gate.NORTH), "The assault over, the gates open");
            server.overworld().setDayTime(was);
            force(level, a.x(), a.z(), 120, false);
            home(helper, p);
            RuntimePlanets.drop(server, id);
            PlanetPeoples.forTestsForget(server, dim);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }
}
