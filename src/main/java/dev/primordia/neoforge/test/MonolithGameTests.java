package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PeopleRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.galaxy.people.UpliftRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.YoungEmpires;
import dev.primordia.neoforge.voyage.people.Monoliths;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.people.PlanetPeoplesData;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * Monoliths in the game (docs/planet-peoples.md, "Monoliths"; brief E2): one set down by hand raises a camp to an
 * empire that is its town's ally, and one let down from a ship does the same for a city.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MonolithGameTests {
    private MonolithGameTests() {}

    /** A planet closes when its chunks are done, on other threads, while test ticks race on. */
    private static final int PATIENCE = 60000;

    /** A wooded planet of a free star an empire may hold, with a camp or a city 250 blocks from its pad. */
    private static PlanetRecipe world(MinecraftServer server, int skip, PlanetCharacter.Tech tech) {
        Galaxy g = Galaxies.galaxy(server);
        int star = g.stars().stream().filter(s -> EmpireGen.holdable(g, s) && !EmpireRealms.forTestsLand(server).containsKey(s.address())).skip(skip).findFirst().orElseThrow().address();
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, 5);
            if (!p.look().equals("Glow woods")) continue;
            PlanetRecipe bare = p.recipe(new PlanetId(Integer.toString(star), 90 + skip), p.look(), PlanetFamily.BARREN).withLife(PlanetRecipe.Life.NONE);
            var pad = bare.script().pads().get(0);
            int size = tech == PlanetCharacter.Tech.TRIBE ? 16 : 42;
            var people = new PlanetCharacter.People(77, "ape", 0, List.of(new PlanetCharacter.Place(pad.x() + 250, pad.z(), 0, size, 0)));
            return bare.withCharacter(PlanetCharacter.none(bare.life()).withPeople(tech, Optional.of(people)));
        }
        throw new IllegalStateException();
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        PlanetPeoples.forTestsForget(level.getServer(), recipe.id().dimension());
        return (PlanetLevel) level;
    }

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        Stages.completeCurrent(p);
        p.getInventory().clearContent();
        return town;
    }

    private static void force(ServerLevel level, int x, int z, int half, boolean on) {
        for (int cx = (x - half) >> 4; cx <= (x + half) >> 4; cx++) for (int cz = (z - half) >> 4; cz <= (z + half) >> 4; cz++) {
            if (on) level.getChunk(cx, cz);
            level.setChunkForced(cx, cz, on);
        }
    }

    private static PlanetPeople people(MinecraftServer server, PlanetId id) {
        return PlanetPeoples.of(server, id.dimension()).orElseThrow();
    }

    /** One dawn for a planet's people. */
    private static void dawn(MinecraftServer server, PlanetId id) {
        PlanetPeoples.forTestsPut(server, people(server, id).withDay(WorldClock.day(server) - 1));
        PlanetPeoples.forTestsTick(server);
    }

    private static BlockPos top(ServerLevel level, int x, int z) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
    }

    private static boolean stands(ServerLevel level, BlockPos foot) {
        return level.getBlockState(foot).is(Voyage.MONOLITH.get()) && level.getBlockState(foot.above(2)).is(Voyage.MONOLITH.get());
    }

    private static void assertClosed(GameTestHelper helper, PlanetId id) {
        helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for " + id.dimension() + " to close");
    }

    private static void done(GameTestHelper helper, PlanetId id, PlanetLevel level, int x, int z, ServerPlayer... players) {
        MinecraftServer server = helper.getLevel().getServer();
        force(level, x, z, 90, false);
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        for (ServerPlayer p : players) {
            p.stopRiding();
            p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
        }
        RuntimePlanets.drop(server, id);
        PlanetPeoples.forTestsForget(server, id.dimension());
        YoungEmpires.forTestsForget(server, id.dimension());
    }

    /** By hand by a camp: village, town, city, and an empire of their own, the ally of the town that did it and of nobody else. */
    @GameTest(template = "floor", batch = "monoliths", timeoutTicks = PATIENCE)
    public static void aMonolithRaisesACampToAnEmpire(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        long time = server.overworld().getDayTime();
        server.overworld().setDayTime(time + 3 * 24_000L); // a planet has to have lived a day before a dawn comes to it
        PlanetRecipe recipe = world(server, 0, PlanetCharacter.Tech.TRIBE);
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        q.setGameMode(GameType.SURVIVAL);
        Camp c = PeopleRules.found(recipe).orElseThrow().camps().get(0);
        force(level, c.x(), c.z(), 90, true);
        BlockPos at = top(level, c.x() + 30, c.z());
        p.teleportTo(level, at.getX() + 3, at.getY() + 1, at.getZ(), 0, 0);
        q.teleportTo(level, at.getX() + 5, at.getY() + 1, at.getZ(), 0, 0);
        helper.assertTrue(Monoliths.forTestsRefusal(p, level, at).equals(Optional.of("no_town")), "Somebody with no town has nobody for them to be allies of");
        Town town = town(helper, p, "Saltmere");
        p.teleportTo(level, at.getX() + 3, at.getY() + 1, at.getZ(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(people(server, id).camps().get(0).built(), "The camp is there");
        helper.assertTrue(Monoliths.forTestsRefusal(p, level, at.east(60)).equals(Optional.of("nobody")), "Not 90 blocks from the fire");
        at = top(level, at.getX(), at.getZ());
        var map = dev.primordia.neoforge.claim.Claims.map(server);
        var far = new dev.primordia.core.claim.ChunkRef(id.dimension(), 60, 60);
        map.claim(far, dev.primordia.core.claim.Claimant.player(q.getUUID()), 0);
        helper.assertTrue(Monoliths.forTestsRefusal(p, level, at).equals(Optional.of("shared")), "Not on a planet somebody else has land on");
        map.forceUnclaim(far);
        helper.assertTrue(Monoliths.forTestsSetDown(p, level, at) && stands(level, at), "Set down by the camp: " + Monoliths.forTestsRefusal(p, level, at));
        helper.assertTrue(!Monoliths.forTestsSetDown(p, level, at.north(3)), "One at a time");
        helper.assertTrue(!q.gameMode.destroyBlock(at) && !q.gameMode.destroyBlock(at.above(2)) && stands(level, at), "Nobody else can break it");
        var member = PeopleMembers.forTestsShown(level, id.dimension(), 0).get(0);
        float health = member.getHealth();
        member.hurt(level.damageSources().playerAttack(q), 2f);
        helper.assertTrue(member.getHealth() == health && !PlanetPeoples.liftable(member, q), "Nor hurt its people, nor lift them");
        member.hurt(level.damageSources().playerAttack(p), 2f);
        helper.assertTrue(member.getHealth() < health, "Its own town's harm is its own affair");

        for (int i = 0; i < UpliftRules.STEP; i++) dawn(server, id);
        PlanetPeople now = people(server, id);
        helper.assertTrue(now.cities().isPresent() && now.cities().get().cities().get(0).size() == CitySize.VILLAGE, "A village after two dawns");
        PlanetCities.forTestsBuild(level, 0);
        City v = people(server, id).cities().orElseThrow().cities().get(0);
        helper.assertTrue(v.built() && stands(level, at), "Built where the camp was, and the Monolith left standing");
        helper.assertTrue(PeopleMembers.forTestsShown(level, id.dimension(), 0).isEmpty(), "Its people live in the village now");
        for (int i = 0; i < 2 * UpliftRules.STEP; i++) dawn(server, id);
        PlanetCities.forTestsBuild(level, 0);
        now = people(server, id);
        helper.assertTrue(now.cities().orElseThrow().cities().get(0).size() == CitySize.CITY && now.cities().get().program().stage() == Cities.Stage.BUILDING && stands(level, at),
                "A walled city after six, its tower begun");
        helper.assertTrue(WorldStoreGameTests.reload(server, PlanetPeoplesData.KIND).of(id.dimension()).orElseThrow().equals(now), "After a restart it is as it was");
        for (int i = 0; i < UpliftRules.dawns(false); i++) dawn(server, id);
        now = people(server, id);
        helper.assertTrue(now.uplift().done() && now.cities().orElseThrow().program().stage() == Cities.Stage.SPACE, "In space: " + now.uplift());

        YoungEmpire y = YoungEmpires.all(server).stream().filter(x -> x.planet().equals(id.dimension())).findFirst().orElseThrow();
        helper.assertTrue(Integer.toString(y.home()).equals(id.star()) && y.id().equals(EmpireRealms.forTestsLand(server).get(y.home())), "They hold their own star");
        helper.assertTrue(EmpireRealms.realms(server).containsKey(y.id()) && EmpireRealms.body(server.overworld(), y.id()) != null, "An empire like the others, with their body");
        var ours = Relations.get(server, Side.town(town.id()), Empire.side(y.id()));
        helper.assertTrue(ours.stance() == Stance.ALLIED && ours.meter() >= 50, "The ally of the town that raised them: " + ours);
        helper.assertTrue(!Relations.ledger(server).known(Side.town(java.util.UUID.randomUUID()), Empire.side(y.id())), "And nobody else's");
        helper.assertTrue(EmpireRealms.Data.forTestsReload(server).forTestsYoung().equals(YoungEmpires.all(server)), "Kept in the save");
        dawn(server, id);
        helper.assertTrue(YoungEmpires.all(server).stream().filter(x -> x.planet().equals(id.dimension())).count() == 1, "Once");
        helper.assertTrue(!p.gameMode.destroyBlock(at) && stands(level, at), "Its work done, it stays");
        server.overworld().setDayTime(time);
        done(helper, id, level, c.x(), c.z(), p, q);
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /** Let down from a ship by a city: refused from too high, settled on the ground from near, and taken up again by its own town. */
    @GameTest(template = "floor", batch = "monoliths", timeoutTicks = PATIENCE)
    public static void aShipLetsAMonolithDownByACity(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = world(server, 1, PlanetCharacter.Tech.CITY);
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        town(helper, p, "Brackwater");
        City c = CityRules.found(recipe).orElseThrow().cities().get(0);
        force(level, c.x(), c.z(), 90, true);
        p.teleportTo(level, c.x() + 80, 200, c.z(), 0, 0);
        PlanetPeoples.forTestsTick(server);
        PlanetCities.forTestsBuild(level, 0);
        int x = c.x() + CityRules.held(c) + 8;
        BlockPos ground = top(level, x, c.z());
        ShipEntity ship = ShipTools.forTestsShip(p, level, ground.above(70), ShipLayout.starter(Hull.DART));
        ship.setNoGravity(true);
        p.teleportTo(level, ship.getX(), ship.getY(), ship.getZ(), 0, 0);
        helper.assertTrue(p.startRiding(ship, true), "In the pilot's seat");
        helper.assertTrue(!Monoliths.forTestsLetDown(p), "Not from 70 blocks up");
        ship.moveTo(x + 0.5, ground.getY() + 25, c.z() + 0.5, 0, 0);
        helper.assertTrue(Monoliths.forTestsLetDown(p) && stands(level, ground), "From 25 it settles on the ground: " + Monoliths.forTestsRefusal(p, level, ground));
        PlanetPeople now = people(server, id);
        helper.assertTrue(now.uplift().city() == 0 && now.cities().orElseThrow().program().stage() == Cities.Stage.BUILDING, "The tower begins at once");
        p.stopRiding();
        ship.discard();
        p.teleportTo(level, x + 3, ground.getY() + 1, c.z(), 0, 0);
        helper.assertTrue(p.gameMode.destroyBlock(ground.above()), "Its own town may take it up");
        helper.assertTrue(!people(server, id).uplift().rising(), "And its work stops");
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            helper.assertTrue(level.getBlockState(ground).isAir() && level.getBlockState(ground.above(2)).isAir(), "All of it is gone");
            int back = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ground).inflate(6)).stream()
                    .filter(e -> e.getItem().is(Voyage.MONOLITH_ITEM.get())).mapToInt(e -> e.getItem().getCount()).sum() + p.getInventory().countItem(Voyage.MONOLITH_ITEM.get());
            helper.assertTrue(back == 1, "And back in hand: " + back);
            done(helper, id, level, c.x(), c.z(), p);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }
}
