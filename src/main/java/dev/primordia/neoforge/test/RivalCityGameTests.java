package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.FarCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.ClaimExempt;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Rival cities in the world: laid when their ground loads and fits, on land nobody may change. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalCityGameTests {
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private RivalCityGameTests() {}

    /** A level 1 city record off the test grid (other tests leave blocks behind), its ground loaded and nobody's claims near. */
    static RivalCity city(GameTestHelper helper, int offsetX) {
        return city(helper, offsetX, UUID.randomUUID());
    }

    static RivalCity city(GameTestHelper helper, int offsetX, UUID species) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 0, 3)).offset(offsetX, 0, 0);
        int max = RivalCityLayout.maxFootprint();
        for (int x = (c.getX() - max - 16) >> 4; x <= (c.getX() + max + 16) >> 4; x++)
            for (int z = (c.getZ() - max - 16) >> 4; z <= (c.getZ() + max + 16) >> 4; z++) {
                level.getChunk(x, z);
                var ref = new dev.primordia.core.claim.ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(level.getServer()).ownerAt(ref).ifPresent(o -> Claims.unclaim(level.getServer(), ref, o));
            }
        var s = RivalCityRules.start(1);
        RivalCity city = new RivalCity(UUID.randomUUID(), "Testholm", species, 0, RivalTrait.BUILDER,
                level.dimension().location().toString(), c.getX(), RivalCity.UNPLACED, c.getZ(), 1, 1, s.citizens(), s.buildings(), s.stock(),
                0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        RivalCityData.get(level.getServer()).put(city);
        return city;
    }

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    /** Seven cities past a town's ring: on its Atlas and on the map of lords before anybody came near, and none of them counts for its stage. */
    @GameTest(template = "floor", batch = "far_cities", timeoutTicks = 400)
    public static void farCitiesBringLordsAndNoWork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(-40_000, 0, 40_000);
        Town t = new Town(UUID.randomUUID(), UUID.randomUUID(), "Farrington", new Town.Hall(level.dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        try {
            List<UUID> ring = RivalCities.ensureRing(server, t);
            Civilizations.ensure(server, ring.stream().map(id -> data.get(id).orElseThrow()).toList());
            int sides = Civilizations.all(server).size();
            FarCities.forTestsFind(server, t);
            List<UUID> far = List.copyOf(data.far(t.id()));
            helper.assertTrue(far.size() == RivalCityRules.FAR_CITIES, "All were found: " + far.size());
            helper.assertTrue(data.stageAtlas(t.id()).equals(ring) && data.atlas(t.id()).size() == ring.size() + far.size(), "On its Atlas, but not of its stage");
            helper.assertTrue(Spire.count(server, t).atlas() == ring.size(), "The Spire asks for none of them");
            for (UUID id : far) {
                var c = data.get(id).orElseThrow();
                helper.assertTrue(data.rings().far().has(c.distanceTo(hall.getX(), hall.getZ())), "Past the ring");
                helper.assertTrue(!c.placed() && data.onMap(c) && data.outer(id), "Its lord rides though nobody has been there");
                helper.assertTrue(Civilizations.of(server, id).filter(s -> s.cities().size() >= 3).isPresent(), "It has a side");
            }
            helper.assertTrue(Civilizations.all(server).size() == sides + 1, "One side more");
            helper.assertTrue(ring.stream().noneMatch(data::outer), "Those of the ring are as they were");
            var back = RivalCityData.forTestsAgain(data, level.registryAccess());
            helper.assertTrue(back.far(t.id()).equals(data.far(t.id())) && back.farOn() && back.stageAtlas(t.id()).equals(ring), "A save keeps that");
        } finally {
            for (UUID id : data.atlas(t.id())) RivalCityWorld.forget(server, id);
            TownSavedData.get(server).remove(t.id());
            data.forgetTown(t.id());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_city_lay")
    public static void aRivalCityIsLaidWhenItsGroundLoads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, 3000);
        RivalCity far = c.at(c.x() + 400_000, RivalCity.UNPLACED, c.z());
        helper.assertTrue(RivalCityWorld.lay(level, far) == null, "Nothing is laid while its ground isn't loaded");

        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "Laid on dry, flat ground");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        helper.assertTrue(laid.placed(), "The record knows its height");
        BlockPos hall = new BlockPos(laid.x(), laid.y() + 1, laid.z());
        helper.assertTrue(level.getBlockState(hall).is(RivalCityWorld.RIVAL_HALL.get()) && level.getBlockState(hall.above()).is(Blocks.BELL),
                "The Rival Hall and its bell stand on the plaza");
        helper.assertTrue(!level.getBlockState(hall.below()).isAir(), "The bell stone stands on the square's ground");
        helper.assertTrue(RivalCityWorld.RIVAL_HALL.get() instanceof ClaimExempt, "Anyone may use the Hall");

        Claimant me = RivalCityWorld.claimant(c.id());
        int max = RivalCityLayout.maxFootprint();
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), hall).filter(me::equals).isPresent()
                        && Claims.ownerAt(server, level.dimension(), hall.offset(max, 0, -max)).filter(me::equals).isPresent(),
                "The city claims all the ground it can grow into");
        var p = TestPlayers.mock(helper);
        helper.assertTrue(!Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.BREAK)
                && !Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.PLACE)
                && !Claims.may(p, level.dimension(), hall.offset(6, 0, 6), ClaimAction.OPEN_CONTAINERS), "Nobody may change a rival city");

        RivalCityWorld.grow(level, laid);
        int first = RivalCityData.get(server).shown(c.id())[0];
        helper.assertTrue(first == RivalCityLayout.PER_PASS || first == RivalCityLayout.UNWATCHED_PER_PASS, "A few rows a pass: " + first);
        for (int i = 0; i < 20 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        helper.assertTrue(RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).orElse(null) == dev.primordia.core.civ.CitySize.VILLAGE,
                "The whole village stands after a few passes");
        var lot = dev.primordia.core.civ.CityGrid.LOTS.get(0);
        helper.assertTrue(!level.getBlockState(new BlockPos(laid.x() + lot.x0(), laid.y() + 2, laid.z() + lot.z0())).isAir(), "Its first house stands on the first lot");
        helper.assertTrue(!level.getBlockState(new BlockPos(laid.x() + 6, laid.y() + 2, laid.z() + dev.primordia.core.civ.CityGrid.HALL_Z0)).isAir()
                && level.getBlockState(new BlockPos(laid.x(), laid.y() + 1, laid.z() - 14)).isAir(), "The Hall stands on the square's north side, its gate open");
        helper.assertTrue(level.getBlockState(hall).is(RivalCityWorld.RIVAL_HALL.get()), "The bell stone survives the stamping");
        helper.assertTrue(RivalCityWorld.builtWall(RivalCityData.get(server).shown(c.id())) == RivalCityLayout.Wall.NONE, "A village has no wall");

        RivalCityWorld.forget(server, c.id());
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), hall).isEmpty(), "Cleaned up");
        helper.succeed();
    }

    /** A city from before plans were gone over (PlanTidy) has its faults put right where it stands, and what somebody built there since stays. */
    @GameTest(template = "floor", batch = "rival_city_tidy", timeoutTicks = 1200)
    public static void aStandingCityIsPutRight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = city(helper, 6000);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "Laid on dry, flat ground");
        RivalCity laid = data.get(c.id()).orElseThrow();
        for (int i = 0; i < 20 && RivalCityWorld.builtSize(data.shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        var size = RivalCityWorld.builtSize(data.shown(c.id())).orElseThrow();
        int seed = (int) c.id().getLeastSignificantBits();
        var looks = dev.primordia.neoforge.civ.rival.CityLooks.pieces(level, laid);
        var faults = dev.primordia.core.civ.CityDress.changes(dev.primordia.core.civ.CityDress.before(looks, size, seed, java.util.Map.of(), 2), dev.primordia.core.civ.CityDress.plan(looks, size, seed));
        helper.assertTrue(faults.size() > 10, "Its first plan had faults: " + faults.size());
        BlockPos[] theirs = new BlockPos[1];
        for (var f : faults) {
            BlockPos at = new BlockPos(laid.x() + f.x(), laid.y() + f.y(), laid.z() + f.z());
            var was = f.was() == null ? Blocks.AIR.defaultBlockState() : dev.primordia.neoforge.work.Building.stateOf(f.was()).orElseThrow();
            if (theirs[0] == null && was.isAir()) {
                theirs[0] = at;
                was = Blocks.BRICKS.defaultBlockState();
            }
            level.setBlock(at, was, 2 | 16 | 32);
        }
        helper.assertTrue(theirs[0] != null, "Somebody built in a gap");
        data.setShown(c.id(), 0, size.ordinal() + 1, 2);
        helper.onEachTick(() -> data.get(c.id()).ifPresent(now -> {
            RivalCityWorld.grow(level, now);
            dev.primordia.neoforge.civ.rival.CityLooks.forTestsDrawn(c.id());
        }));
        helper.succeedWhen(() -> {
            helper.assertTrue(data.shown(c.id())[2] == RivalCityLayout.PLAN_VERSION, "It is gone over");
            for (var f : faults) {
                BlockPos at = new BlockPos(laid.x() + f.x(), laid.y() + f.y(), laid.z() + f.z());
                var is = level.getBlockState(at);
                if (at.equals(theirs[0])) helper.assertTrue(is.is(Blocks.BRICKS), "What somebody built stays");
                else helper.assertTrue(f.now() == null || f.now().equals("air") ? is.isAir() : is.is(dev.primordia.neoforge.work.Building.stateOf(f.now()).orElseThrow().getBlock()), "Put right: " + f + ", not " + is);
            }
            RivalCityWorld.forget(server, c.id());
        });
    }

    /** Every block a rival city is built from, in every look and size, is a real block with real states. */
    @GameTest(template = "floor", batch = "rival_city_blocks")
    public static void everyCityBlockIsARealBlock(GameTestHelper helper) {
        java.util.Set<String> seen = new java.util.HashSet<>(), bad = new java.util.TreeSet<>();
        for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (var size : dev.primordia.core.civ.CitySize.TOWNS)
                for (String wood : new String[] {null, "spruce", "mangrove", "acacia"})
                    dev.primordia.core.civ.CityBuilder.build(dev.primordia.core.civ.CityKit.of(look, wood, null), size, 3).forEach((x, y, z, b) -> {
                        if (!seen.add(b)) return;
                        try {
                            net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), b, false);
                        } catch (Exception e) {
                            bad.add(b);
                        }
                    });
        helper.assertTrue(bad.isEmpty(), "Unknown blocks or states: " + bad);
        helper.succeed();
    }

    /** The gatehouse of its colosseum is made of real blocks, stands outside the wall on the city's own land, and is saved. */
    @GameTest(template = "floor", batch = "rival_city_colosseum")
    public static void aCityBuildsAColosseumOutsideItsGate(GameTestHelper helper) {
        java.util.Set<String> bad = new java.util.TreeSet<>();
        for (var look : dev.primordia.core.civ.CityKit.Look.values())
            for (dev.primordia.core.civ.ColosseumDoor door : List.of(new dev.primordia.core.civ.Colosseum(72, 60, 0), new dev.primordia.core.civ.ColosseumGate(19, 14, 0)))
                door.build(dev.primordia.core.civ.CityKit.of(look, "spruce", null), (x, y, z, b) -> {
                    if (dev.primordia.neoforge.work.Building.stateOf(b).isEmpty()) bad.add(b);
                });
        helper.assertTrue(bad.isEmpty(), "Unknown blocks: " + bad);

        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, 25000);
        RivalCityWorld.lay(level, c);
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        var arena = dev.primordia.neoforge.civ.rival.Colosseums.buildNow(level, laid).orElse(null);
        helper.assertTrue(arena != null && arena.stands(), "It stands");
        var spot = arena.spot();
        double[] mid = spot.building().middle();
        BlockPos sand = arena.at((int) mid[0], 0, (int) mid[1]);
        helper.assertTrue(spot.outside(laid.x(), laid.z()) > RivalCityLayout.maxFootprint() + RivalCityLayout.TAPER, "Outside the city");
        helper.assertTrue(!level.getBlockState(sand).isAir() && level.getBlockState(sand.above()).isAir(), "Open in the middle");
        var seat = spot.building().seats().get(0);
        helper.assertTrue(level.getBlockState(arena.at(seat.x(), seat.y(), seat.z())).isSolid() && level.getBlockState(arena.at(seat.x(), seat.y() + 1, seat.z())).isAir(), "Room for people about it");
        helper.assertTrue(!spot.whole() && level.getBlockState(arena.at(spot.building().host()[0], 1, spot.building().host()[1])).isAir(), "A gatehouse, with its keeper's place free");
        var old = new dev.primordia.core.civ.rival.ColosseumSite.Spot(spot.x(), spot.z(), 72, 60, 0);
        dev.primordia.neoforge.civ.rival.Colosseums.forTestsWhole(server, c.id(), old, arena.y());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Colosseums.of(server, c.id()).filter(a -> a.spot().equals(old)).isPresent(), "A city that built a whole one keeps it");
        helper.assertTrue(Claims.ownerAt(server, level.dimension(), sand).filter(RivalCityWorld.claimant(c.id())::equals).isPresent(), "On the city's own land");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Colosseums.forTestsReadsBack(server), "Saved whole");
        RivalCityWorld.forget(server, c.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Colosseums.of(server, c.id()).isEmpty() && Claims.ownerAt(server, level.dimension(), sand).isEmpty(), "Forgotten with its city");
        for (int x = -1; x <= spot.width(); x++) for (int z = -1; z <= spot.depth(); z++) for (int y = 1; y <= dev.primordia.core.civ.Colosseum.TOP; y++)
            level.setBlock(arena.at(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        helper.succeed();
    }

    /** A portcullis drops from the passage floor to its lintel, never into the gatehouse room above, and lifts again. */
    @GameTest(template = "floor", batch = "rival_city_lay")
    public static void portcullisFillsThePassageNotTheRoom(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(new BlockPos(1, 1, 1)).offset(5200, 0, 0);
        level.getChunk(centre.getX() >> 4, centre.getZ() >> 4);
        var gate = dev.primordia.core.civ.war.SiegeRules.Gate.SOUTH;
        int cy = centre.getY(), z = centre.getZ() + 3;
        for (int x = -3; x <= 3; x++)
            for (int y = 0; y <= 10; y++) {
                BlockPos at = new BlockPos(centre.getX() + x, cy + y, z);
                boolean solid = y == 0 || y == 6 || y == 10 || Math.abs(x) == 3;
                level.setBlockAndUpdate(at, solid ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        dev.primordia.neoforge.civ.war.Sieges.forTestsPortcullis(level, centre, gate, true, 3);
        var portcullis = dev.primordia.neoforge.civ.war.Sieges.CITY_GATE.get();
        boolean down = true, roomClear = true;
        for (int x = -2; x <= 2; x++) {
            for (int y = 1; y <= 5; y++) down &= level.getBlockState(new BlockPos(centre.getX() + x, cy + y, z)).is(portcullis);
            for (int y = 7; y <= 9; y++) roomClear &= level.getBlockState(new BlockPos(centre.getX() + x, cy + y, z)).isAir();
        }
        helper.assertTrue(down, "The portcullis fills the 5 x 5 passage");
        helper.assertTrue(roomClear, "The room over the passage stays clear");
        dev.primordia.neoforge.civ.war.Sieges.forTestsPortcullis(level, centre, gate, false, 3);
        boolean up = true;
        for (int x = -2; x <= 2; x++) for (int y = 1; y <= 5; y++) up &= level.getBlockState(new BlockPos(centre.getX() + x, cy + y, z)).isAir();
        helper.assertTrue(up, "Lifted, the passage is open");
        helper.succeed();
    }

    /** Levelling takes a tall trunk out whole instead of cutting it and leaving the top floating. */
    @GameTest(template = "floor", batch = "rival_city_lay")
    public static void levellingTakesTreesOutWhole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1)).offset(5000, 0, 0);
        level.getChunk(base.getX() >> 4, base.getZ() >> 4);
        int y = base.getY() - 1;
        for (int dy = 1; dy <= 18; dy++) level.setBlockAndUpdate(base.offset(0, dy - 1, 0), Blocks.SPRUCE_LOG.defaultBlockState());
        RivalCityWorld.levelColumn(level, base.getX(), y, base.getZ(), Blocks.DIRT_PATH.defaultBlockState());
        boolean gone = true;
        for (int dy = 1; dy <= 18; dy++) if (!level.getBlockState(new BlockPos(base.getX(), y + dy, base.getZ())).isAir()) gone = false;
        helper.assertTrue(gone, "The whole 18-block trunk is gone");
        level.setBlockAndUpdate(new BlockPos(base.getX(), y, base.getZ()), Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_city_refuse")
    public static void aRivalCityRefusesWetClaimedOrBuiltGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, -3000);
        BlockPos centre = new BlockPos(c.x(), top(level, c.x(), c.z()), c.z());
        var was = level.getBlockState(centre);

        level.setBlockAndUpdate(centre.above(), Blocks.WATER.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.WET, "Water on the plaza: refused");
        level.setBlockAndUpdate(centre.above(), Blocks.AIR.defaultBlockState());

        var ref = Claims.chunk(level.dimension(), centre.offset(24, 0, 0));
        Claimant someone = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
        Claims.claim(server, ref, someone, 0, null);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.CLAIMED, "A claim on its ground: refused");
        Claims.unclaim(server, ref, someone);

        BlockPos chest = centre.offset(10, 1, 10);
        level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.BUILT, "Someone's chest on its ground: refused");
        level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());

        // A build with no chest in it, out where the city would only reach once it grows: a plank bridge.
        int edge = RivalCityLayout.maxFootprint() - 2;
        int bridgeY = top(level, c.x() + edge, c.z()) + 1;
        for (int i = 0; i < RivalCityWorld.MADE_LIMIT + 2; i++)
            level.setBlockAndUpdate(new BlockPos(c.x() + edge, bridgeY, c.z() - 5 + i), Blocks.OAK_PLANKS.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.BUILT, "A plank bridge on the ground it would grow into: refused");
        for (int i = 0; i < RivalCityWorld.MADE_LIMIT + 2; i++)
            level.setBlockAndUpdate(new BlockPos(c.x() + edge, bridgeY, c.z() - 5 + i), Blocks.AIR.defaultBlockState());

        helper.assertTrue(!RivalCityData.get(server).get(c.id()).orElseThrow().placed(), "Nothing was laid");
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "Once the ground is clear, it is laid");
        RivalCityWorld.forget(server, c.id());
        level.setBlockAndUpdate(centre, was);
        helper.succeed();
    }

    /** 0.40.0 playtest: a city whose spot was a lake kept trying it, and the Atlas showed it there. It goes to other ground, and until it stands nobody meets it. */
    @GameTest(template = "floor", batch = "rival_city_refuse")
    public static void aCityInWaterMovesToLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, -11000);
        BlockPos pond = new BlockPos(c.x(), top(level, c.x(), c.z()) + 1, c.z());
        level.setBlockAndUpdate(pond, Blocks.WATER.defaultBlockState());
        var p = TestPlayers.mock(helper);
        var hall = new dev.primordia.core.civ.Town.Hall(c.dim(), c.x() - 400, pond.getY(), c.z());
        var town = new dev.primordia.core.civ.Town(UUID.randomUUID(), p.getUUID(), "Pondham", hall, dev.primordia.core.civ.TownStyle.MERCANTILE, 1, 0);
        dev.primordia.neoforge.civ.TownSavedData.get(server).put(town);
        RivalCityData data = RivalCityData.get(server);
        data.addToAtlas(town.id(), c.id());
        try {
            net.minecraft.world.phys.Vec3 home = p.position();
            p.moveTo(c.x() + 0.5, pond.getY() + 1, c.z() + 0.5);
            dev.primordia.neoforge.civ.rival.RivalCities.meet(p);
            p.moveTo(home);
            helper.assertTrue(!data.get(c.id()).orElseThrow().met(), "Nobody is met where no city stands");
            RivalCity stands = RivalCityWorld.buildNow(level, c.id()).orElseThrow();
            helper.assertTrue(stands.placed() && stands.distanceTo(c.x(), c.z()) >= dev.primordia.core.civ.rival.DryLand.SAME, "It stands on other ground: " + stands.x() + ", " + stands.z());
            helper.assertTrue(data.rings().at(stands.distanceTo(hall.x(), hall.z())).filter(data.rings().bands().get(0)::equals).isPresent(), "as far from the town as it should be");
            helper.assertTrue(data.atlas(town.id()).contains(c.id()) && data.get(c.id()).orElseThrow().x() == stands.x(), "and the Atlas has it there");
            RivalCity again = RivalCityWorld.buildNow(level, c.id()).orElseThrow();
            helper.assertTrue(again.x() == stands.x() && again.z() == stands.z(), "One that stands is never moved");
        } finally {
            RivalCityWorld.forget(server, c.id());
            data.forgetTown(town.id());
            dev.primordia.neoforge.civ.TownSavedData.get(server).remove(town.id());
            level.setBlockAndUpdate(pond, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** On the Overworld's own noise: the land read from it tells sea from shore as the whole column does. */
    @GameTest(template = "floor", batch = "siege_coast", timeoutTicks = 400)
    public static void dryLandIsToldFromTheNoise(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var settings = access.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS).getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var shape = settings.value().noiseSettings();
        var land = dev.primordia.neoforge.civ.rival.RivalCities.land(gen, net.minecraft.world.level.levelgen.RandomState.create(settings.value(), access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 8100L),
                net.minecraft.world.level.LevelHeightAccessor.create(shape.minY(), shape.height()));
        int agree = 0, wet = 0, all = 400;
        for (int i = 0; i < all; i++) {
            int x = i % 20 * 170, z = i / 20 * 170;
            boolean dry = land.ground(x, z) >= land.seaLevel();
            if (!dry) wet++;
            if (dry == land.dry(x, z)) agree++;
        }
        helper.assertTrue(wet > 20 && wet < all - 20 && agree >= all * 97 / 100, agree + " of " + all + " agree, " + wet + " of them wet");
        helper.succeed();
    }

    /** 0.24 playtest: met cities never appeared in forested hills. Trunks aren't ground, and steep ground is taken in the end. */
    @GameTest(template = "floor", batch = "rival_city_steep")
    public static void aCityInTheTreesOrHillsStillGetsBuilt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        int p = RivalCityLayout.SQUARE;

        RivalCity woods = city(helper, 7000);
        BlockPos trunk = new BlockPos(woods.x() - p, top(level, woods.x() - p, woods.z() + p) + 1, woods.z() + p);
        for (int dy = 0; dy < 12; dy++) level.setBlockAndUpdate(trunk.above(dy), Blocks.OAK_LOG.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, woods) == RivalCityLayout.Site.GOOD, "A tall tree on the plaza isn't a hill");
        for (int dy = 0; dy < 12; dy++) level.setBlockAndUpdate(trunk.above(dy), Blocks.AIR.defaultBlockState());
        RivalCityWorld.forget(server, woods.id());

        RivalCity hill = city(helper, -7000);
        BlockPos rock = new BlockPos(hill.x() + p, top(level, hill.x() + p, hill.z() + p) + 1, hill.z() + p);
        for (int dy = 0; dy < RivalCityLayout.PLAZA_RANGE + 4; dy++) level.setBlockAndUpdate(rock.above(dy), Blocks.STONE.defaultBlockState());
        helper.assertTrue(RivalCityWorld.lay(level, hill, 0) == RivalCityLayout.Site.STEEP
                && RivalCityData.get(server).get(hill.id()).orElseThrow().placed(), "Steep ground: it builds where it stands at once");
        for (int dy = 0; dy < RivalCityLayout.PLAZA_RANGE + 4; dy++) level.setBlockAndUpdate(rock.above(dy), Blocks.AIR.defaultBlockState());
        RivalCityWorld.forget(server, hill.id());
        helper.succeed();
    }

    /**
     * A castle is 153 blocks across, more than one player loads: its ground is asked for as it is read and built on, a part at a time. The hill it
     * stands half on is cut away and the hollow on its other side filled, with a slope to the land round it.
     */
    @GameTest(template = "floor", batch = "castle_ground", timeoutTicks = 2400)
    public static void aCastleIsLaidOnGroundNobodyLoads(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 0, 3)).offset(0, 0, 14000);
        var s = RivalCityRules.start(2);
        RivalCity c = new RivalCity(UUID.randomUUID(), "Testkeep", UUID.randomUUID(), 0, RivalTrait.BUILDER, level.dimension().location().toString(),
                at.getX(), RivalCity.UNPLACED, at.getZ(), 1, 2, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false).asCastle();
        data.put(c);
        int half = data.half(c), high = 14;
        level.getChunk(c.x() >> 4, c.z() >> 4);
        int floor = top(level, c.x(), c.z());
        helper.assertTrue(half == dev.primordia.core.civ.CastlePlan.HALF + 1 && !data.all().contains(c) && data.castles().contains(c), "It is a castle, apart from the cities");
        for (var ch : RivalCityWorld.chunks(c.dim(), c.x(), c.z(), half)) Claims.map(server).ownerAt(ch).ifPresent(o -> Claims.unclaim(server, ch, o));
        // A hill over its north-east, and out past its wall.
        for (int x = c.x() + 20; x <= c.x() + half + 6; x++) for (int z = c.z() - half - 6; z <= c.z() - 20; z++) for (int y = 1; y <= high; y++)
            level.setBlock(new BlockPos(x, floor + y, z), Blocks.STONE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        helper.assertTrue(!RivalCityWorld.loaded(level, c.x(), c.z(), half), "Not all of its ground is loaded");
        BlockPos corner = new BlockPos(c.x() - half + 1, floor + 1, c.z() - half + 1); // outside its wall, which stands further in here
        level.setBlockAndUpdate(corner, Blocks.STONE.defaultBlockState());
        long[] took = new long[4]; // the longest and all of the time reading, then building
        int[] passes = new int[2];
        helper.onEachTick(() -> {
            RivalCity now = data.get(c.id()).orElse(null);
            if (now == null || helper.getTick() % 4 != 0) return;
            boolean laying = !now.placed();
            if (!laying && RivalCityWorld.builtSize(data.shown(c.id())).isPresent()) return;
            java.util.concurrent.locks.LockSupport.parkNanos(20_000_000); // a test server ticks faster than ground is made
            long from = System.nanoTime();
            if (laying) RivalCityWorld.lay(level, now); else RivalCityWorld.forTestsWide(level, now);
            long ns = System.nanoTime() - from;
            int k = laying ? 0 : 1;
            took[2 * k] = Math.max(took[2 * k], ns);
            took[2 * k + 1] += ns;
            passes[k]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(RivalCityWorld.builtSize(data.shown(c.id())).filter(dev.primordia.core.civ.CitySize.CASTLE::equals).isPresent(), "It stands: " + java.util.Arrays.toString(data.shown(c.id())));
            RivalCity laid = data.get(c.id()).orElseThrow();
            LOG.info("A castle: read in {} passes, {} ms, the longest {}; built in {} passes, {} ms, the longest {}", passes[0], took[1] / 1_000_000, took[0] / 1_000_000,
                    passes[1], took[3] / 1_000_000, took[2] / 1_000_000);
            helper.assertTrue(laid.y() == floor, "At the level of most of its ground: " + laid.y() + ", " + floor);
            int ring = dev.primordia.core.civ.CastlePlan.RING, bank = RivalCityLayout.bank(half);
            for (int[] o : new int[][] {{ring, 40}, {30, -54}, {-66, 25}, {-27, ring}}) {
                level.getChunk(c.x() + o[0] >> 4, c.z() + o[1] >> 4);
                helper.assertTrue(!level.getBlockState(new BlockPos(c.x() + o[0], laid.y() + 3, c.z() + o[1])).isAir(), "Its wall stands at " + o[0] + ", " + o[1]);
            }
            level.getChunk(c.x() + 50 >> 4, c.z() - 50 >> 4);
            helper.assertTrue(top(level, c.x() + 60, c.z() - 26) < laid.y() + high, "The hill in its yard is gone");
            level.getChunk(c.x() + half + 6 >> 4, c.z() - 50 >> 4);
            int slope = top(level, c.x() + half + 6, c.z() - 50);
            helper.assertTrue(slope > laid.y() - 1 && slope < laid.y() + high, "and outside it slopes down to the wall: " + slope);
            helper.assertTrue(level.getBlockState(corner).is(Blocks.STONE), "The land the wall goes round is left as it was");
            level.setBlockAndUpdate(corner, Blocks.AIR.defaultBlockState());
            for (var ch : RivalCityWorld.chunks(c.dim(), c.x(), c.z(), half))
                helper.assertTrue(Claims.map(server).ownerAt(ch).equals(java.util.Optional.of(RivalCityWorld.claimant(c.id()))), "All of its ground is its own");
            var saved = data.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
            helper.assertTrue(saved.getList("Castles", 10).size() >= 1 && saved.getCompound("Halves").getIntArray(c.id().toString())[0] == half, "and it is saved with its width");
            RivalCityWorld.forget(server, c.id());
            helper.assertTrue(data.get(c.id()).isEmpty(), "gone again");
        });
    }

    /** 0.39.0 playtest: on somebody's land a blow was turned away, but an arrow or spit was not. */
    @GameTest(template = "floor", batch = "shots_on_claims")
    public static void aShotObeysTheLandAsABlowDoes(GameTestHelper helper) {
        net.minecraft.server.level.ServerPlayer owner = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        ServerLevel level = helper.getLevel();
        var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, new BlockPos(3, 1, 3));
        var at = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), cow.blockPosition());
        var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.PLAYER, owner.getUUID());
        dev.primordia.neoforge.claim.Claims.claim(level.getServer(), at, land, 100, null);
        try {
            float full = cow.getHealth();
            var arrow = new net.minecraft.world.entity.projectile.Arrow(level, stranger, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
            cow.hurt(level.damageSources().arrow(arrow, stranger), 2);
            helper.assertTrue(cow.getHealth() == full, "A stranger's arrow does nothing there");
            helper.assertTrue(!dev.primordia.neoforge.form.SpitGlob.mayHitFor(stranger, cow) && dev.primordia.neoforge.form.SpitGlob.mayHitFor(owner, cow), "nor do spit and spears, but the owner's do");
            cow.setTarget(stranger);
            helper.assertTrue(dev.primordia.neoforge.form.SpitGlob.mayHitFor(stranger, cow), "One that has turned on them may be shot");
            cow.setTarget(null);
            cow.hurt(level.damageSources().arrow(arrow, owner), 2);
            helper.assertTrue(cow.getHealth() < full, "The owner's arrow lands");
        } finally {
            dev.primordia.neoforge.claim.Claims.unclaim(level.getServer(), at, land);
        }
        cow.discard();
        helper.succeed();
    }

    /** 0.39.0 playtest: "the chief of a town should be way more obvious". */
    @GameTest(template = "floor", batch = "rival_city_chief_look")
    public static void aCitysChiefStandsOut(GameTestHelper helper) {
        UUID folk = UUID.randomUUID();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(folk);
        dev.primordia.neoforge.species.SpeciesRegistry.get(helper.getLevel().getServer()).player(UUID.randomUUID(), folk, body, body, body.name(), "TRIBAL");
        RivalCity c = city(helper, 12000, folk);
        ServerLevel level = helper.getLevel();
        var chief = RivalCityWorld.spawn(level, c, "chief", helper.absolutePos(new BlockPos(2, 1, 2)));
        var keeper = RivalCityWorld.spawn(level, c, "keeper", helper.absolutePos(new BlockPos(5, 1, 5)));
        helper.startSequence().thenIdle(3).thenExecute(() -> { // its size is worked out as it ticks
            try {
                helper.assertTrue(chief.getScale() > keeper.getScale() * 1.4, "Larger than its people: " + chief.getScale() + " to " + keeper.getScale());
                helper.assertTrue(chief.isCustomNameVisible() && chief.isCurrentlyGlowing() && !chief.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
                        && !chief.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty(), "Named, lit and dressed");
                helper.assertTrue(!keeper.isCurrentlyGlowing(), "Its people are not");
            } finally {
                chief.discard();
                keeper.discard();
                RivalCityWorld.forget(level.getServer(), c.id());
            }
        }).thenSucceed();
    }

    /** A city's lord stands in its Hall while they are at home, talks, and is gone from it while they are on the road. */
    @GameTest(template = "floor", batch = "hall_lords", timeoutTicks = 200)
    public static void aLordAtHomeStandsInTheHall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity c = city(helper, 17400, body.id());
        int half = RivalCityLayout.maxFootprint();
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = c.x() - half >> 4; x <= c.x() + half >> 4; x++) for (int z = c.z() - half >> 4; z <= c.z() + half >> 4; z++) level.setChunkForced(x, z, on);
        };
        hold.accept(true);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 30 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        java.util.function.Supplier<List<net.minecraft.world.entity.Entity>> lords = () -> List.copyOf(RivalCityWorld.folk(server, c.id()).stream()
                .filter(e -> e.getPersistentData().getString("PrimordiaCityRole").equals("lord:" + c.id())).toList());
        RivalCityWorld.forTestsHall(level, laid);
        RivalCityWorld.forTestsHall(level, laid);
        helper.assertTrue(lords.get().size() == 1, "One lord at home, not " + lords.get().size());
        var lord = lords.get().get(0);
        int dx = lord.blockPosition().getX() - laid.x(), dz = lord.blockPosition().getZ() - laid.z();
        helper.assertTrue(dx > -10 && dx < 10 && dz > -18 && dz < -10 && level.noCollision(lord), "In the Hall and clear of the furniture: " + dx + " " + dz);
        String name = dev.primordia.neoforge.civ.war.Leaders.name(server, c.id());
        helper.assertTrue(lord.getCustomName().getString().startsWith(name), "By their own name: " + lord.getCustomName().getString());
        var p = TestPlayers.mock(helper);
        p.teleportTo(level, lord.getX() + 1, lord.getY(), lord.getZ(), 0, 0);
        helper.assertTrue(dev.primordia.neoforge.network.LookQueryPayload.answer(p, lord.getId()).orElseThrow().role().equals("lord"), "Read as a lord");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, lord.getId(), "hall:about");
        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.guests(server, c.id()).isEmpty(), "Nobody visits");
        var out = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, c.id(), laid.x() + 90, laid.z());
        RivalCityWorld.forTestsHall(level, laid);
        helper.assertTrue(lords.get().isEmpty(), "On the road, and not in the Hall");
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, out.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.SUPPLY, c.id(), laid.x(), laid.z(), 0))
                .withInside(dev.primordia.neoforge.clock.WorldClock.now(server) + 1000));
        RivalCityWorld.forTestsHall(level, laid);
        helper.assertTrue(lords.get().size() == 1, "Within the walls for food, and in the Hall again");
        dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(c.id()));
        RivalCityWorld.forTestsHide(server, c.id());
        RivalCityWorld.forget(server, c.id());
        hold.accept(false);
        helper.succeed();
    }

    /** Playtest 28 Dec ("where he tryna go"): a governor of the tallest people walks to the Hall at dusk and gets in, and no sign says it can't. */
    @GameTest(template = "floor", batch = "rival_city_tall_chief", timeoutTicks = 1300)
    public static void aTallGovernorGetsHomeAtDusk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        body = body.withSegments(body.segments().stream().map(s -> new dev.primordia.core.genome.SpineSegment(s.t(), 0.9, s.pitchDeg())).toList());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity plain = city(helper, 16600, body.id());
        // A Keep's Hall, whose doors are the lowest.
        RivalCity c = new RivalCity(plain.id(), plain.name(), plain.species(), 0, RivalTrait.MARTIAL, plain.dim(), plain.x(), plain.y(), plain.z(), 1, 1,
                plain.citizens(), plain.buildings(), plain.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        RivalCityData.get(server).put(c);
        int half = RivalCityLayout.maxFootprint();
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = c.x() - half >> 4; x <= c.x() + half >> 4; x++) for (int z = c.z() - half >> 4; z <= c.z() + half >> 4; z++) level.setChunkForced(x, z, on);
        };
        hold.accept(true);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 30 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        long was = level.getDayTime();
        java.util.function.Supplier<dev.primordia.neoforge.entity.CreatureEntity> chief = () -> (dev.primordia.neoforge.entity.CreatureEntity) RivalCityWorld.folk(server, c.id()).stream()
                .filter(e -> "chief".equals(e.getPersistentData().getString("PrimordiaCityRole"))).findFirst().orElseThrow();
        var hall = net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(laid.x() + RivalCityLayout.CHIEF_HALL[0], laid.y() + 1, laid.z() + RivalCityLayout.CHIEF_HALL[1]));
        var by = TestPlayers.mock(helper); // the city hides its people while nobody is near
        double[] leap = {0};
        net.minecraft.world.phys.Vec3[] last = {null};
        var sign = dev.primordia.core.companion.StatusBoard.Reason.CANT_REACH;
        helper.onEachTick(() -> {
            by.moveTo(laid.x() + 0.5, laid.y() + 1, laid.z() + 5.5);
            level.setDayTime(helper.getTick() < 40 ? 6000 : 12200); // noon, then on the way home
            if (helper.getTick() < 40) return;
            var e = chief.get();
            if (last[0] != null) leap[0] = Math.max(leap[0], last[0].distanceTo(e.position()));
            last[0] = e.position();
            helper.assertTrue(!e.hasStatus(sign), "No sign over a rival city's governor");
        });
        level.setDayTime(6000);
        RivalCityWorld.forTestsWorkingFolk(level, laid);
        helper.startSequence().thenExecuteAfter(45, () -> {
            var e = chief.get();
            helper.assertTrue(e.getScale() > 1.4 && e.getBbWidth() < 1 && e.getBbHeight() < 2, "Drawn large, and fits a door: " + e.getScale() + ", " + e.getBbWidth() + " by " + e.getBbHeight());
        }).thenWaitUntil(() -> helper.assertTrue(chief.get().position().distanceTo(hall) < 2.6, "It gets into the Hall, not "
                + chief.get().position().subtract(laid.x(), laid.y(), laid.z()) + ", width " + chief.get().getBbWidth())).thenExecute(() -> {
            level.setDayTime(was);
            RivalCityWorld.forTestsHide(server, c.id());
            hold.accept(false);
            RivalCityWorld.forget(server, c.id());
            helper.assertTrue(leap[0] < 3, "On its own feet (a squeeze past an open door is up to 2 blocks), not by a leap of " + leap[0]);
        }).thenSucceed();
    }

    /** 0.24 playtest ("but i can just befriend them"): a city's creatures are won with their city, never one by one. */
    @GameTest(template = "floor", batch = "rival_city_folk")
    public static void aCitysCreaturesCantBeBefriended(GameTestHelper helper) {
        @SuppressWarnings("removal") var p = TestPlayers.mock(helper);
        for (String tag : List.of(dev.primordia.neoforge.civ.influence.Visitors.TAG, RivalCityWorld.TAG_CITY)) {
            var c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.getPersistentData().putUUID(tag, UUID.randomUUID());
            helper.assertTrue(dev.primordia.neoforge.civ.CityFolk.is(c), "city folk: " + tag);
            c.befriendBy(p);
            helper.assertFalse(c.isTame(), "won't join the player one by one: " + tag);
            c.discard();
        }
        // Nor whoever is on the road for a city or a town (0.39.0 playtest).
        for (String tag : List.of("PrimordiaCaravan", "PrimordiaRoadCrew", "PrimordiaOutpostGuard", "PrimordiaWellspringGuard", "PrimordiaTrader")) {
            var c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.addTag(tag);
            c.getPersistentData().putBoolean(tag, true);
            c.befriendBy(p);
            helper.assertFalse(c.isTame(), "Won't leave the road for the player: " + tag);
            c.discard();
        }
        // Nor whoever a tribe, an empire, pirates or a ship's crew sent, or anyone some group keeps.
        var sent = new java.util.LinkedHashMap<String, java.util.function.Consumer<net.minecraft.nbt.CompoundTag>>();
        sent.put("an ally's helper", d -> d.putBoolean("PrimordiaAllyHelper", true));
        sent.put("a rival's attacker", d -> d.putBoolean("PrimordiaAllyAttacker", true));
        sent.put("an empire's war party", d -> d.putString("PrimordiaWarParty", "x"));
        sent.put("an envoy", d -> d.putString("PrimordiaEnvoy", "x"));
        sent.put("a pirate", d -> d.putString("PrimordiaRaider", "raid"));
        sent.put("a called raider", d -> d.putBoolean("PrimordiaCalledRaider", true));
        sent.put("a soldier", d -> d.putBoolean("PrimordiaTroop", true));
        sent.put("a group's", d -> {});
        sent.forEach((who, mark) -> {
            var c = dev.primordia.neoforge.Primordia.CREATURE.get().create(helper.getLevel());
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
            mark.accept(c.getPersistentData());
            if (who.equals("a group's")) c.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(UUID.randomUUID()));
            helper.assertTrue(dev.primordia.neoforge.social.Belongs.toSomebody(c), "Somebody's: " + who);
            c.befriendBy(p);
            helper.assertFalse(c.isTame(), "Never joins the player: " + who);
        });
        var wild = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        wild.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
        helper.assertFalse(dev.primordia.neoforge.social.Belongs.toSomebody(wild), "A wild creature is nobody's, even one that raids a Nest and may be calmed");
        helper.succeed();
    }

    /** 0.24.4 playtest: no city was ever laid. The world's herd nests (and their hay rims) counted as someone's build. */
    @GameTest(template = "floor", batch = "rival_city_nests")
    public static void aWildHerdNestDoesntTurnACityAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCity c = city(helper, 11000);
        int edge = RivalCityLayout.maxFootprint() - 6;
        BlockPos nest = new BlockPos(c.x() + edge, top(level, c.x() + edge, c.z()) + 1, c.z());
        level.setBlockAndUpdate(nest, dev.primordia.neoforge.wild.HerdNests.HERD_NEST.get().defaultBlockState());
        List<BlockPos> rim = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) rim.add(nest.offset(dx, 0, dz));
        for (BlockPos r : rim) level.setBlockAndUpdate(r, Blocks.HAY_BLOCK.defaultBlockState());
        helper.assertTrue(level.getBlockEntity(nest) != null, "the herd nest has its block entity");
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "a herd nest in the woods is no one's build");
        for (BlockPos r : rim) level.setBlockAndUpdate(r, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(nest, Blocks.AIR.defaultBlockState());
        RivalCityWorld.forget(server, c.id());
        helper.succeed();
    }

    /** 0.24.6 playtest ("the people from 2 different cities look the exact same"): each city has its own people. */
    @GameTest(template = "floor", batch = "rival_city_people")
    public static void twoCitiesOnTheSameLandHaveTheirOwnPeople(GameTestHelper helper) {
        var level = helper.getLevel();
        var biome = level.getBiome(helper.absolutePos(BlockPos.ZERO));
        java.util.Set<java.util.UUID> ids = new java.util.HashSet<>();
        java.util.Set<Integer> colours = new java.util.HashSet<>();
        for (long seed = 1; seed <= 6; seed++) {
            var body = dev.primordia.neoforge.civ.rival.RivalCities.people(level, biome, seed * 7919L);
            ids.add(body.id());
            colours.add(body.paint().base());
        }
        helper.assertTrue(ids.size() == 6, "six cities in one biome have six species, saw " + ids.size());
        helper.assertTrue(colours.size() >= 3, "and they don't all share a colour, saw " + colours.size());
        var again = dev.primordia.neoforge.civ.rival.RivalCities.people(level, biome, 7919L);
        helper.assertTrue(again.id().equals(dev.primordia.neoforge.civ.rival.RivalCities.people(level, biome, 7919L).id()), "a city's people are the same every time");
        helper.succeed();
    }

    /** 0.24.6 playtest ("the cities feel largely unpopulated"): townsfolk are out by day and, but for the watch, home by night. */
    @GameTest(template = "floor", batch = "rival_city_folk_day", timeoutTicks = 400)
    public static void townsfolkAreOutByDayAndHomeByNight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity c = city(helper, 70_500, body.id());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 30 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        long was = level.getDayTime();
        int want = dev.primordia.core.civ.rival.CityRoutine.shown(laid.citizens());
        level.setDayTime(6000); // noon
        for (int i = 0; i <= want / dev.primordia.core.crowd.CrowdRules.ARRIVE; i++) RivalCityWorld.forTestsTownsfolk(level, laid); // a few arrive each pass
        long out = RivalCityWorld.folk(server, c.id()).stream().filter(e -> "citizen".equals(e.getPersistentData().getString("PrimordiaCityRole"))).count();
        helper.assertTrue(out == want, "at noon all " + want + " townsfolk are out, saw " + out);
        level.setDayTime(18000); // midnight
        RivalCityWorld.forTestsTownsfolk(level, laid);
        long night = RivalCityWorld.folk(server, c.id()).stream().filter(e -> "citizen".equals(e.getPersistentData().getString("PrimordiaCityRole"))).count();
        long watch = java.util.stream.IntStream.range(0, want).filter(dev.primordia.core.civ.rival.CityRoutine::nightWatch).count();
        helper.assertTrue(night == watch, "at midnight all but the night watch (" + watch + ") are home, saw " + night);
        // The chief and the market keeper keep hours too: the chief abed in the Hall, the keeper at its night desk.
        java.util.function.Function<String, java.util.List<net.minecraft.world.entity.Entity>> role = r -> RivalCityWorld.folk(server, c.id()).stream()
                .filter(e -> r.equals(e.getPersistentData().getString("PrimordiaCityRole"))).toList();
        level.setDayTime(6000);
        RivalCityWorld.forTestsWorkingFolk(level, laid);
        var stall = net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(laid.x() + RivalCityLayout.KEEPER[0], laid.y() + 1, laid.z() + RivalCityLayout.KEEPER[1]));
        helper.assertTrue(role.apply("chief").size() == 1, "at noon the chief is out");
        helper.assertTrue(role.apply("keeper").size() == 1 && role.apply("keeper").get(0).position().distanceTo(stall) < 3, "at noon the keeper is at the stall");
        level.setDayTime(18000);
        RivalCityWorld.forTestsWorkingFolk(level, laid);
        var desk = net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(laid.x() + RivalCityLayout.NIGHT_DESK[0], laid.y() + 1, laid.z() + RivalCityLayout.NIGHT_DESK[1]));
        var hallDoor = net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(laid.x() + RivalCityLayout.CHIEF_HALL[0], laid.y() + 1, laid.z() + RivalCityLayout.CHIEF_HALL[1]));
        helper.assertTrue(role.apply("chief").size() == 1 && role.apply("chief").get(0).position().distanceTo(hallDoor) < 7,
                "at midnight the chief stands at the Hall's door");
        helper.assertTrue(role.apply("keeper").size() == 1 && role.apply("keeper").get(0).position().distanceTo(desk) < 1.5,
                "at midnight the keeper sits at the Hall's night desk, still there to take a crate");
        level.setDayTime(was);
        RivalCityWorld.forTestsHide(server, c.id());
        RivalCityWorld.forget(server, c.id());
        helper.succeed();
    }

    /**
     * Playtest 26 Dec ("they all should not just be standing around in the square"): a city's people are all over it, walk
     * between its places by ways they share, and none of them leaves its ground or gets stuck.
     */
    @GameTest(template = "floor", batch = "rival_city_life", timeoutTicks = 1600)
    public static void aCitysPeopleLiveAllOverIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        var start = dev.primordia.core.civ.rival.RivalCityRules.start(4);
        RivalCity village = city(helper, 15300, body.id());
        RivalCity c = village.grown(4, start.citizens(), start.buildings(), start.stock()).mustered();
        RivalCityData.get(server).put(c);
        helper.assertTrue(c.size() == dev.primordia.core.civ.CitySize.CITY, "a full city: " + c.size());
        int half = RivalCityLayout.maxFootprint();
        int round = half + RivalCityLayout.WIDE_BANK + 1; // its bank is laid too before it stands
        for (int x = c.x() - round >> 4; x <= c.x() + round >> 4; x++) for (int z = c.z() - round >> 4; z <= c.z() + round >> 4; z++) level.setChunkForced(x, z, true);
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 40 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        long was = level.getDayTime();
        var by = TestPlayers.mock(helper); // the city hides its people while nobody is near
        java.util.Map<java.util.UUID, net.minecraft.world.phys.Vec3> before = new java.util.HashMap<>();
        java.util.Set<java.util.UUID> moved = new java.util.HashSet<>();
        double[] square = new double[2];
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t > 1200) return;
            level.setDayTime(2000 + t);
            by.moveTo(laid.x() + 0.5, laid.y() + 1, laid.z() + 5.5);
            if (t < 400 || t % 100 != 0) return;
            for (var e : RivalCityWorld.citizens(server, c.id())) {
                square[1]++;
                if (Math.max(Math.abs(e.getX() - laid.x()), Math.abs(e.getZ() - laid.z())) <= RivalCityLayout.SQUARE + 1) square[0]++;
                var p = before.put(e.getUUID(), e.position());
                if (p != null && p.distanceTo(e.position()) > 4) moved.add(e.getUUID());
            }
        });
        helper.runAfterDelay(1205, () -> {
            var out = RivalCityWorld.citizens(server, c.id());
            int want = dev.primordia.core.civ.rival.CityRoutine.shown(laid.citizens());
            int[] quarter = new int[4];
            // On the city's streets, which reach half a block past its footprint: beside a cell one can walk, no more than a jump off its height.
            var ground = dev.primordia.neoforge.crowd.CrowdGround.of(level, new BlockPos(laid.x(), laid.y() + 1, laid.z()), half);
            var astray = out.stream().filter(e -> {
                int[] on = ground.nearest(e.getBlockX() - laid.x(), e.getBlockZ() - laid.z(), 1);
                return on == null || Math.abs(e.getY() - ground.spot(on).getY()) > 2.5;
            }).map(e -> String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f on %s", e.getX() - laid.x(), e.getY() - laid.y(), e.getZ() - laid.z(), level.getBlockState(e.getOnPos()).getBlock())).toList();
            for (var e : out) quarter[(e.getX() > laid.x() ? 1 : 0) + (e.getZ() > laid.z() ? 2 : 0)]++;
            String how = out.size() + " out, " + Math.round(100 * square[0] / square[1]) + "% on the square, " + moved.size() + " have moved on, quarters " + java.util.Arrays.toString(quarter) + ", astray " + astray;
            LOG.info("City life: {}", how);
            var one = out.get(0);
            level.setBlock(one.blockPosition(), Blocks.SCAFFOLDING.defaultBlockState(), 2);
            boolean climbs = one.onClimbable();
            level.setBlock(one.blockPosition(), Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(one.crowd() != null && !climbs, "no citizen climbs a scaffold it walks into");
            helper.assertTrue(out.size() == want && want == 80, "everybody is out: " + how);
            helper.assertTrue(square[0] / square[1] < 0.35, "not all on the square: " + how);
            helper.assertTrue(java.util.Arrays.stream(quarter).allMatch(q -> q >= want / 12), "in every quarter: " + how);
            helper.assertTrue(moved.size() >= want * 3 / 5, "they go about: " + how);
            helper.assertTrue(astray.isEmpty(), "none astray: " + how);
            level.setDayTime(was);
            RivalCityWorld.forTestsHide(server, c.id());
            for (int x = c.x() - round >> 4; x <= c.x() + round >> 4; x++) for (int z = c.z() - round >> 4; z <= c.z() + round >> 4; z++) level.setChunkForced(x, z, false);
            RivalCityWorld.forget(server, c.id());
            helper.succeed();
        });
    }

    /** Playtest 23 Dec ("civilians just stay around the square"): on a siege's night everyone but the defenders goes in. */
    @GameTest(template = "floor", batch = "rival_city_folk_siege", timeoutTicks = 600)
    public static void citizensGoInsideOnASiegeNight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity c = city(helper, 14000, body.id());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 30 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        // Held loaded: a citizen in a chunk that unloads would look like one gone indoors.
        java.util.function.Consumer<Boolean> hold = on -> {
            int half = RivalCityLayout.maxFootprint();
            for (int x = laid.x() - half >> 4; x <= laid.x() + half >> 4; x++) for (int z = laid.z() - half >> 4; z <= laid.z() + half >> 4; z++) level.setChunkForced(x, z, on);
        };
        hold.accept(true);
        java.util.function.LongSupplier out = () -> RivalCityWorld.folk(server, c.id()).stream()
                .filter(e -> "citizen".equals(e.getPersistentData().getString("PrimordiaCityRole"))).count();
        long was = level.getDayTime();
        level.setDayTime(18000);
        RivalCityWorld.forTestsTownsfolk(level, laid);
        helper.assertTrue(out.getAsLong() > 0, "On a quiet night the watch is out");
        var town = new dev.primordia.core.civ.Town(UUID.randomUUID(), UUID.randomUUID(), "Farhold",
                new dev.primordia.core.civ.Town.Hall(laid.dim(), laid.x() + 400, 64, laid.z()), dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        dev.primordia.neoforge.civ.TownSavedData.get(server).put(town);
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, c.id(), town.id(), laid.dim(), new BlockPos(laid.x(), laid.y() + 1, laid.z() - 60));
        RivalCityWorld.forTestsTownsfolk(level, laid);
        helper.assertTrue(out.getAsLong() > 0, "Declared only: the watch stays out until the assault");
        dev.primordia.neoforge.civ.war.Storm.forTestsAssault(server, c.id());
        helper.onEachTick(() -> { if (helper.getTick() % 20 == 0 && helper.getTick() < 340) RivalCityWorld.forTestsTownsfolk(level, laid); });
        helper.runAfterDelay(345, () -> {
            helper.assertTrue(out.getAsLong() == 0, "Everyone is indoors, still out: " + out.getAsLong());
            dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, c.id());
            RivalCityWorld.forTestsTownsfolk(level, laid);
            helper.assertTrue(out.getAsLong() > 0, "And out again after it");
            level.setDayTime(was);
            dev.primordia.neoforge.civ.TownSavedData.get(server).remove(town.id());
            RivalCityWorld.forTestsHide(server, c.id());
            hold.accept(false);
            RivalCityWorld.forget(server, c.id());
            helper.succeed();
        });
    }

    /** Taken by force, at midnight: its people still come to the square, and bow to whoever is there. */
    @GameTest(template = "floor", batch = "rival_city_give_up", timeoutTicks = 1200)
    public static void aCityTakenByForceGivesItselfUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity c = city(helper, 14600, body.id());
        helper.assertTrue(RivalCityWorld.lay(level, c) == RivalCityLayout.Site.GOOD, "laid");
        RivalCity laid = RivalCityData.get(server).get(c.id()).orElseThrow();
        for (int i = 0; i < 30 && RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        java.util.function.Consumer<Boolean> hold = on -> {
            int half = RivalCityLayout.maxFootprint();
            for (int x = laid.x() - half >> 4; x <= laid.x() + half >> 4; x++) for (int z = laid.z() - half >> 4; z <= laid.z() + half >> 4; z++) level.setChunkForced(x, z, on);
        };
        hold.accept(true);
        var p = TestPlayers.mock(helper);
        long was = level.getDayTime();
        var town = new dev.primordia.core.civ.Town(UUID.randomUUID(), UUID.randomUUID(), "Farhold",
                new dev.primordia.core.civ.Town.Hall(laid.dim(), laid.x() + 400, 64, laid.z()), dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        dev.primordia.neoforge.civ.TownSavedData.get(server).put(town);
        RivalCityData.get(server).put(dev.primordia.core.civ.rival.CityStanding.fresh(c.id(), town.id(), 0).withLoyalty(100).withHeld(java.util.Optional.of(
                new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 0, true, true))));
        dev.primordia.neoforge.civ.rival.CityLooks.wreck(server, c.id());
        dev.primordia.neoforge.civ.rival.CityLooks.dress(level, laid);
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.CityLooks.rubble(server, laid).isEmpty(), "It lies in rubble");
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean[] rubble = new boolean[1];
        helper.onEachTick(() -> {
            p.moveTo(laid.x() + 0.5, laid.y() + 1, laid.z() + 5.5);
            level.setDayTime(18000);
            if (helper.getTick() % 20 == 0) RivalCityWorld.forTestsTownsfolk(level, laid);
            dev.primordia.neoforge.civ.TownScenes.playing(c.id()).stream().filter(s -> s.begun()).forEach(s -> seen.add(s.id));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!seen.isEmpty(), "Nobody has given up yet; out: " + RivalCityWorld.citizens(server, c.id()).size() + ", called: " + dev.primordia.neoforge.civ.TownScenes.surrendering(c.id()));
            // Later, with everyone at the square again, some go to look at the rubble: by themselves, if they get there first.
            rubble[0] |= seen.remove("primordia:rubble_silence");
            helper.assertTrue(java.util.Set.of("primordia:giving_up", "primordia:laid_down").containsAll(seen), "Only that is played: " + seen);
            helper.assertTrue(!seen.isEmpty(), "They went to the rubble and nobody has given up yet");
            helper.assertTrue(rubble[0] || (rubble[0] = dev.primordia.neoforge.civ.TownScenes.forTestsPut(server, laid, "primordia:rubble_silence")), "Nobody goes to the rubble");
            dev.primordia.neoforge.civ.TownScenes.playing(c.id()).stream().filter(s -> s.id.endsWith("rubble_silence")).forEach(s ->
                    helper.assertTrue(level.getBlockState(s.at).isAir(), "They stand beside it: " + s.at));
            dev.primordia.neoforge.civ.TownSavedData.get(server).remove(town.id());
            level.setDayTime(was);
            RivalCityWorld.forTestsHide(server, c.id());
            hold.accept(false);
            RivalCityWorld.forget(server, c.id());
        });
    }

    /** 0.24.10 playtest: a raised city stood on a sheer dirt cliff. The ground round it now slopes down to the land. */
    @GameTest(template = "floor", batch = "rival_city_taper")
    public static void theGroundRoundACitySlopesIntoTheLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RivalCity c = city(helper, 17000);
        int land = top(level, c.x(), c.z());
        RivalCity raised = c.at(c.x(), land + 8, c.z()); // as if levelled 8 above the land
        int half = 10;
        RivalCityWorld.forTestsTaper(level, raised, half);
        int near = top(level, c.x() + half + 1, c.z()), mid = top(level, c.x() + half + 6, c.z()), far = top(level, c.x() + half + RivalCityLayout.TAPER, c.z());
        helper.assertTrue(near >= land + 6 && mid < near && mid > land && far <= land + 1, "a bank: " + near + " > " + mid + " > " + far + " (land " + land + ")");
        helper.assertTrue(level.getBlockState(new BlockPos(c.x() + half + 1, near, c.z())).is(Blocks.GRASS_BLOCK), "grassed over");
        for (int dx = -half - RivalCityLayout.TAPER; dx <= half + RivalCityLayout.TAPER; dx++)
            for (int dz = -half - RivalCityLayout.TAPER; dz <= half + RivalCityLayout.TAPER; dz++)
                for (int y = land + 1; y <= land + 10; y++) level.setBlock(new BlockPos(c.x() + dx, y, c.z() + dz), Blocks.AIR.defaultBlockState(), 2);
        RivalCityWorld.forget(level.getServer(), c.id());
        helper.succeed();
    }

    /** 0.24.6 playtest ("a tribe can just spawn halfway hanging off a cliff"): a camp's slope is measured and its edge graded. */
    @GameTest(template = "floor", batch = "rival_camp_taper")
    public static void aTribeCampSlopesIntoTheLand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 0, 3)).offset(21000, 0, -5000); // clear of the town that TownLookGameTests founds 21000 out
        for (int x = (c.getX() - 40) >> 4; x <= (c.getX() + 40) >> 4; x++)
            for (int z = (c.getZ() - 40) >> 4; z <= (c.getZ() + 40) >> 4; z++) level.getChunk(x, z);
        int land = top(level, c.getX(), c.getZ());
        helper.assertTrue(dev.primordia.neoforge.tribe.Rivals.spread(level, c.getX(), c.getZ()) <= 1, "flat land is level");
        // A bank 12 high over the east half of the clearing: too steep to choose, and the pad goes in between.
        for (int dx = 1; dx <= 16; dx++)
            for (int dz = -16; dz <= 16; dz++)
                for (int y = land + 1; y <= land + 12; y++) level.setBlock(new BlockPos(c.getX() + dx, y, c.getZ() + dz), Blocks.DIRT.defaultBlockState(), 2);
        int spread = dev.primordia.neoforge.tribe.Rivals.spread(level, c.getX(), c.getZ()), pad = dev.primordia.neoforge.tribe.Rivals.padY(level, c.getX(), c.getZ());
        helper.assertTrue(spread == 12, "a 12-block bank across the clearing: " + spread);
        helper.assertTrue(pad == land + 1 || pad == land + 13, "the pad is at one of the two levels the clearing mostly stands on: " + pad);
        for (int dx = -40; dx <= 40; dx++)
            for (int dz = -40; dz <= 40; dz++)
                for (int y = land + 1; y <= land + 13; y++) level.setBlock(new BlockPos(c.getX() + dx, y, c.getZ() + dz), Blocks.AIR.defaultBlockState(), 2);
        // A camp floor 8 above the land: the ring round it banks down to the land, not a sheer wall.
        int half = dev.primordia.core.tribe.CampPlan.RADIUS;
        dev.primordia.neoforge.tribe.Rivals.taper(level, new BlockPos(c.getX(), land + 9, c.getZ()), half);
        int near = top(level, c.getX() + half + 1, c.getZ()), mid = top(level, c.getX() + half + 4, c.getZ()), far = top(level, c.getX() + half + 8, c.getZ());
        helper.assertTrue(near >= land + 6 && mid < near && mid > land && far <= land + 1, "a bank: " + near + " > " + mid + " > " + far + " (land " + land + ")");
        for (int dx = -40; dx <= 40; dx++)
            for (int dz = -40; dz <= 40; dz++)
                for (int y = land + 1; y <= land + 10; y++) level.setBlock(new BlockPos(c.getX() + dx, y, c.getZ() + dz), Blocks.AIR.defaultBlockState(), 2);
        helper.succeed();
    }
}
