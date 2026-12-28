package dev.primordia.neoforge.test;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.road.RoadNet;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.road.RealmRoads;
import dev.primordia.neoforge.civ.road.RoadLayer;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The roads rival civilizations build by themselves (docs/roads.md). Far from every other test's cities. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RoadGameTests {
    private RoadGameTests() {}

    private static final int AWAY = 140000;

    private static RivalCity city(GameTestHelper helper, String name, int x, int z, int citizens) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + x, 0, z);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, UUID.randomUUID(), 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, citizens,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(helper.getLevel().getServer()).put(city);
        return city;
    }

    /** Its own cities, then its tribe, then a neighbour, whom a war cuts off. */
    @GameTest(template = "floor", batch = "realm_roads")
    public static void aCivilizationSpreadsItsRoads(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        RivalCity a = city(helper, "Fernhaven", 0, 0, 60), b = city(helper, "Holt", 400, 0, 20), x = city(helper, "Oldmoor", 1000, 0, 40), y = city(helper, "Reedvale", 1200, 0, 10);
        Set<UUID> ours = Set.of(a.id(), b.id());
        Roads.Data d = Roads.Data.get(server);
        RivalTribe tribe = Villages.forTests(helper.getLevel(), b, new BlockPos(b.x(), b.y(), b.z() + 180));
        try {
            Civilizations.ensure(server, List.of(a, b, x, y));
            helper.assertTrue(Civilizations.together(server, a.id(), b.id()) && !Civilizations.together(server, b.id(), x.id()), "Two civilizations of two");
            RealmRoads.forTestsDawn(server, ours);
            Roads.Road own = d.get(a.id(), b.id()).orElseThrow();
            helper.assertTrue(own.progress() == RoadNet.PACE && !own.path() && d.of(b.id()).isEmpty(), "First the road between its cities, a day's stretch of it");
            RealmRoads.forTestsDawn(server, ours);
            Roads.Road path = d.get(b.id(), tribe.id()).orElseThrow();
            helper.assertTrue(path.path() && path.progress() == RoadNet.PATH_PACE && own.progress() == 2 * RoadNet.PACE, "Then its second crew begins a path to the tribe");
            RouteLine.Point end = path.line().points().get(path.line().points().size() - 1);
            helper.assertTrue(end.dist(new RouteLine.Point(tribe.camp().x(), tribe.camp().z())) < 20, "that ends at the camp: " + end);

            Set<UUID> all = new HashSet<>(ours);
            all.addAll(Set.of(x.id(), y.id()));
            for (int i = 0; i < 10; i++) RealmRoads.forTestsDawn(server, all);
            Optional<Roads.Road> abroad = d.get(b.id(), x.id()).or(() -> d.get(x.id(), b.id()));
            helper.assertTrue(abroad.isPresent() && d.get(a.id(), y.id()).isEmpty() && d.get(y.id(), a.id()).isEmpty(), "Neighbours at peace are joined by one road");
            CompoundTag saved = d.save(new CompoundTag(), helper.getLevel().registryAccess());
            Roads.Data back = Roads.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.get(b.id(), tribe.id()).orElseThrow().path() && !back.get(a.id(), b.id()).orElseThrow().path(), "Kept as written");

            Roads.Road road = abroad.get();
            RealmWars.forTestsWar(server, a.id(), x.id());
            int had = road.progress();
            RealmRoads.forTestsDawn(server, all);
            helper.assertTrue(had < road.length() && road.progress() == had, "In a war nobody works on it: " + had + " of " + road.length());
            RealmWars.forTestsPeace(server, a.id(), x.id());
            RealmRoads.forTestsDawn(server, all);
            helper.assertTrue(road.progress() > had, "And at peace it goes on");
        } finally {
            RealmWars.forTestsPeace(server, a.id(), x.id());
            for (RivalCity c : List.of(a, b, x, y)) {
                d.forgetTown(c.id());
                RivalCityWorld.forget(server, c.id());
            }
            RivalSavedData.get(server).remove(tribe.id());
        }
        helper.succeed();
    }

    /** A dirt path is two wide, stops short of a house and goes on behind it, and lays nothing on claimed land. */
    @GameTest(template = "floor", batch = "realm_road_house", timeoutTicks = 200)
    public static void aPathLeavesWhatPlayersBuiltAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        RivalCity c = city(helper, "Fernhaven", 5000, 0, 20);
        BlockPos o = new BlockPos(c.x() + 200 & ~15, 100, c.z() & ~15).offset(0, 0, 8);
        for (int cx = o.getX() - 32 >> 4; cx <= o.getX() + 160 >> 4; cx++) for (int cz = o.getZ() - 24 >> 4; cz <= o.getZ() + 24 >> 4; cz++) level.getChunk(cx, cz);
        Map<BlockPos, BlockState> had = new HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-12, -2, -12), o.offset(140, 12, 12))) {
            had.put(at.immutable(), level.getBlockState(at));
            level.setBlock(at, (at.getY() > 100 ? Blocks.AIR : at.getY() == 100 ? Blocks.GRASS_BLOCK : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // A hut of smooth stone, which a road would cut through, with a door to tell whose work it is.
        for (BlockPos at : BlockPos.betweenClosed(o.offset(34, 1, -2), o.offset(38, 3, 2))) level.setBlock(at, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(o.offset(38, 1, 2), Blocks.OAK_FENCE_GATE.defaultBlockState(), Block.UPDATE_CLIENTS);
        var claimed = Claims.chunk(level.dimension(), o.offset(66, 0, 0));
        Claimant owner = Claimant.player(UUID.randomUUID());
        Claims.claim(server, claimed, owner, 0, null);
        Roads.Data d = Roads.Data.get(server);
        try {
            RouteLine line = new RouteLine(RouteLine.straight(new RouteLine.Point(o.getX(), o.getZ()), new RouteLine.Point(o.getX() + 128, o.getZ())));
            Roads.Road r = RealmRoads.forTestsPath(server, c.id(), UUID.randomUUID(), line);
            RoadLayer.forTestsPaved(r, r.length());
            for (int i = 0; i < 4; i++) RoadLayer.layRoad(server, level, Optional.empty(), r, 100);
            helper.assertTrue(r.finished(), "Laid to its end: " + r.laid() + " of " + r.length());
            for (BlockPos at : BlockPos.betweenClosed(o.offset(34, 1, -2), o.offset(38, 3, 2)))
                helper.assertTrue(level.getBlockState(at).is(Blocks.STONE) || level.getBlockState(at).is(Blocks.OAK_FENCE_GATE), "The hut stands: " + at + " " + level.getBlockState(at));
            for (int x = 28; x < 46; x++) helper.assertTrue(level.getBlockState(o.offset(x, 0, 0)).is(Blocks.GRASS_BLOCK) || x > 38 + 1, "Nothing is laid up to it at " + x);
            for (int x : new int[]{4, 20, 60, 100}) {
                int wide = 0;
                for (int z = -4; z <= 4; z++) if (level.getBlockState(o.offset(x, 0, z)).is(Blocks.DIRT_PATH)) wide++;
                helper.assertTrue(wide == 2, "Two wide at " + x + ": " + wide);
            }
            for (int x = 64; x < 80; x++) helper.assertTrue(level.getBlockState(o.offset(x, 0, 0)).is(Blocks.GRASS_BLOCK), "Claimed land is left alone at " + x);
            RoadLayer.forTestsNextDay(r);
            RoadLayer.layRoad(server, level, Optional.empty(), r, 100);
            helper.assertTrue(level.getBlockState(o.offset(33, 0, 0)).is(Blocks.GRASS_BLOCK), "Nor does the next day's mending pave it");
        } finally {
            Claims.unclaim(server, claimed, owner);
            d.forgetTown(c.id());
            RivalCityWorld.forget(server, c.id());
            had.forEach((at, s) -> level.setBlock(at, s, Block.UPDATE_CLIENTS));
        }
        helper.succeed();
    }
}
