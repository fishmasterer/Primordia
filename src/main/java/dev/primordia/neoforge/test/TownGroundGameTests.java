package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownGround;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.HallNeeds;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownDressLayer;
import dev.primordia.neoforge.civ.TownGroundLayer;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownStreetLayer;
import dev.primordia.neoforge.civ.TownWallLayer;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** The citizens levelling their town (TownGroundLayer): holes, bumps and slopes, what stays, and what is moved. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TownGroundGameTests {
    private TownGroundGameTests() {}

    private static final int HALF = 48;
    /** The Hall of these towns stands this far over the test land, so there is rock under it to cut. */
    private static final int UP = 14;

    /** Rolling land that climbs to the east and falls to the west, with the hollows a camp's diggers left by the Totem. */
    private static int land(int x, int z) {
        double h = 1.8 * Math.sin(x / 8.5 + 0.6) + 1.7 * Math.cos((z + 5) / 7.5) - 1.4 + x / 12.0;
        if (Math.abs(x) <= 1 && Math.abs(z) <= 1) return 0;
        if (Math.abs(x + 6) <= 1 && Math.abs(z - 6) <= 4) h -= 3; // the trench
        return (int) Math.round(h);
    }

    private static TownLookGameTests.Place hilly(GameTestHelper helper, int offset) {
        TownLookGameTests.Place flat = TownLookGameTests.place(helper, offset, HALF);
        ServerLevel level = flat.level();
        BlockPos hall = flat.hall().above(UP);
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
            int top = land(x, z);
            for (int y = -UP - 1; y <= 12; y++)
                level.setBlock(hall.offset(x, y - 1, z), (y > top ? Blocks.AIR : y == top ? Blocks.GRASS_BLOCK : y > top - 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
        }
        TownSavedData data = TownSavedData.get(flat.server());
        Town.Hall was = flat.town().hall();
        data.put(flat.at(0).withHall(new Town.Hall(was.dim(), hall.getX(), hall.getY(), hall.getZ())));
        flat.leader().moveTo(hall.getX() + 0.5, hall.getY() + 25, hall.getZ() + 0.5);
        return new TownLookGameTests.Place(flat.leader(), flat.tribe(), data.get(flat.town().id()).orElseThrow(), hall, level);
    }

    private static String needs(TownLookGameTests.Place at) {
        Town t = TownSavedData.get(at.server()).get(at.town().id()).orElseThrow();
        return String.join("; ", HallNeeds.of(at.leader(), t, List.of(), List.of(), 0, Moods.view(at.leader(), t)));
    }

    private static void builder(TownLookGameTests.Place at) {
        var tribes = TribeSavedData.get(at.server());
        Tribe t = tribes.get(at.tribe().id()).orElseThrow();
        tribes.put(t.withRole(t.members().get(0).id(), Roles.BUILDER));
    }

    /** A camp's den beside the square, as it stood before the town. */
    private static WorkOrder den(TownLookGameTests.Place at, int dx, int dz) {
        var server = at.server();
        BlockPos site = at.hall().offset(dx, 0, dz);
        site = site.atY(TownGroundLayer.forTestsLand(at.level(), site.getX(), site.getZ()) + 1);
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(at.tribe().id()), HutKind.DEN.blueprint(), at.town().hall().dim(), site.getX(), site.getY(), site.getZ(), 0, true);
        WorkData.get(server).board().restore(o);
        Building.placeAll(at.level(), Blueprints.get(o.blueprint()).orElseThrow(), site, 0);
        o.next(List.of(), step -> true);
        var works = TribeWorkData.get(server);
        works.put(works.of(TribeSavedData.get(server).get(at.tribe().id()).orElseThrow()).withHut(new HutPlan(HutKind.DEN, o.id(), true)));
        return o;
    }

    @GameTest(template = "floor", batch = "town_ground_hills", timeoutTicks = 400)
    public static void aTownOnHillsIsLevelledRoundWhatYouBuilt(GameTestHelper helper) {
        var at = hilly(helper, 27600);
        var server = at.server();
        ServerLevel level = at.level();
        BlockPos hall = at.hall();
        builder(at);
        WorkOrder den = den(at, 9, 8);
        // The player's own: a chest on a bump, and a plank wall across a street.
        BlockPos chest = hall.offset(-9, 0, -3);
        chest = chest.atY(TownGroundLayer.forTestsLand(level, chest.getX(), chest.getZ()) + 1);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        BlockPos plank = hall.offset(13, 0, 1);
        plank = plank.atY(TownGroundLayer.forTestsLand(level, plank.getX(), plank.getZ()));
        level.setBlock(plank, Blocks.OAK_PLANKS.defaultBlockState(), 3);

        // Four more dens than the camp's ward has room for with the first, a wall of stone and one of stone bricks from before, and a mound of dirt.
        for (int[] d : new int[][] {{9, -8}, {-9, 12}, {2, 15}, {17, 3}}) den(at, d[0], d[1]);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> own = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 4; i++) for (int[] c : new int[][] {{-16 + i, -4, 0}, {-16 + i, -1, 1}}) {
            BlockPos foot = hall.offset(c[0], 0, c[1]);
            foot = foot.atY(TownGroundLayer.forTestsLand(level, foot.getX(), foot.getZ()));
            for (int y = 1; y <= 3; y++) own.put(foot.above(y), (c[2] == 0 ? Blocks.STONE : Blocks.STONE_BRICKS).defaultBlockState());
        }
        own.forEach((p, s) -> level.setBlock(p, s, 3));
        Town t = at.town();
        TownGroundLayer.forTestsStart(server, t, true);
        for (int x = 11; x < 15; x++) for (int z = -5; z < -1; z++) {
            BlockPos foot = hall.offset(x, 0, z);
            foot = foot.atY(TownGroundLayer.forTestsLand(level, foot.getX(), foot.getZ()));
            for (int y = 1; y <= 3; y++) {
                own.put(foot.above(y), Blocks.DIRT.defaultBlockState());
                var before = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, foot.above(y));
                level.setBlock(foot.above(y), Blocks.DIRT.defaultBlockState(), 3);
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(before, level.getBlockState(foot), at.leader()));
            }
        }
        helper.assertTrue(TownDressLayer.layFor(server, t, 1000) == 0 && TownStreetLayer.layFor(server, t, 100) == 0 && TownWallLayer.layFor(server, t, 100) == 0,
                "The Hall, streets and wall wait for the ground");
        TownGroundLayer.finish(server, t);
        int reach = TownGround.reach(CitySize.VILLAGE), odd = 0, cells = 0;
        String first = "";
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
            int y = TownGroundLayer.forTestsLand(level, hall.getX() + x, hall.getZ() + z), to = TownGroundLayer.forTestsTarget(server, t, x, z);
            cells++;
            if (y != to && !(x == 0 && z == 0)) {
                odd++;
                if (first.isEmpty()) first = x + " " + z + " is " + (y - to) + " off, " + level.getBlockState(new BlockPos(hall.getX() + x, y, hall.getZ() + z));
            }
        }
        helper.assertTrue(odd <= 4 + 25 + own.size() / 3, "The village is level: " + odd + " of " + cells + ", " + first);
        helper.assertTrue(TownGroundLayer.forTestsLand(level, hall.getX() - 6, hall.getZ() + 6) == hall.getY() - 1, "The trench is filled");
        helper.assertTrue(level.getBlockState(chest).is(Blocks.CHEST) && level.getBlockState(plank).is(Blocks.OAK_PLANKS), "What you built stays");
        own.forEach((p, s) -> {
            helper.assertTrue(level.getBlockState(p).is(s.getBlock()), "So does what looks like ground: " + s.getBlock() + " at " + p.subtract(hall) + " is " + level.getBlockState(p).getBlock());
            helper.assertFalse(TownGroundLayer.forTestsHolds(level, at.town(), p), "Your stone bricks drop when broken");
        });
        var huts = TribeWorkData.get(server).of(TribeSavedData.get(server).get(at.tribe().id()).orElseThrow()).huts();
        helper.assertTrue(huts.size() == 5 && huts.stream().allMatch(HutPlan::done), "All five dens stand");
        helper.assertTrue(TownGroundLayer.forTestsDone(server, t) >= reach, "and the ground is done: " + TownGroundLayer.forTestsDone(server, t));
        var hut = TribeWorkData.get(server).of(TribeSavedData.get(server).get(at.tribe().id()).orElseThrow()).huts().get(0);
        WorkOrder now = WorkData.get(server).board().get(hut.order()).orElseThrow();
        var plot = CityPlan.plotAt(now.x() - hall.getX(), now.z() - hall.getZ(), CitySize.CITY.rings);
        helper.assertTrue(!hut.order().equals(den.id()) && plot.filter(TownGround.corner(CityPlan.Quarter.SOUTH_WEST)::contains).isPresent(), "The den stands in the camp's ward: " + plot);

        // A house ordered in the front row stands level with the square, wherever its plot was clicked.
        var data = TownSavedData.get(server);
        data.putLedger(t.id(), data.ledger(t.id()).takeIn(Resource.MATERIALS, 200, 0));
        CityPlan.Plot front = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 0);
        var order = TownBuildings.place(at.leader(), level, TownBuilding.HOUSE, hall.offset(front.minX() + 3, 3, front.minZ() + 3));
        helper.assertTrue(order.isPresent() && order.get().y() == hall.getY(), "A House stands on the level: " + order.map(WorkOrder::y) + " and not " + hall.getY());

        // It grows to a town: the ground goes on to its wall, streets a step at a time.
        at.people(CitySize.TOWN.citizens);
        for (var q : CityPlan.Quarter.values()) data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.HOUSE, new CityPlan.Plot(q, 1, 1), UUID.randomUUID(), true));
        t = at.at(CitySize.TOWN.level);
        helper.assertTrue(Towns.size(server, t) == CitySize.TOWN, "Setup: a town");
        helper.assertTrue(needs(at).contains("town.needs.ground|"), "The Town page says how far it is: " + needs(at));
        TownGroundLayer.finish(server, t);
        helper.assertFalse(needs(at).contains("town.needs.ground|"), "and no more once it is done: " + needs(at));
        for (int i = 21; i <= 36; i++) for (int[] c : new int[][] {{i, 0}, {-i, 0}, {0, i}, {0, -i}, {i, 19}, {19, -i}}) {
            int in = Math.abs(c[0]) == i ? 0 : 1;
            int[] before = c.clone();
            before[in] -= Integer.signum(c[in]);
            int y = TownGroundLayer.forTestsLand(level, hall.getX() + c[0], hall.getZ() + c[1]), y0 = TownGroundLayer.forTestsLand(level, hall.getX() + before[0], hall.getZ() + before[1]);
            helper.assertTrue(Math.abs(y - y0) <= 1, "The street climbs a step at a time at " + c[0] + " " + c[1] + ": " + y0 + " to " + y);
        }
        for (int i = 0; i < 60; i++) if (TownStreetLayer.layFor(server, t, 4000) == 0) break;
        for (int i = 0; i < 40; i++) if (TownDressLayer.layFor(server, t, 4000) == 0) break;
        TownWallLayer.finish(server, t);
        helper.assertTrue(TownDressLayer.hallStands(server, t), "Its Hall stands");
        helper.assertTrue(level.getBlockState(hall.offset(30, TownGroundLayer.forTestsTarget(server, t, 30, 0) - hall.getY(), 0)).is(Blocks.STONE_BRICKS), "Its streets are laid out to the gate");
        TownLookGameTests.done(helper, at);
    }

    @GameTest(template = "floor", batch = "town_ground_old", timeoutTicks = 400)
    public static void anOldTownIsAskedAndItsHousesMoveOneAtATime(GameTestHelper helper) {
        var at = hilly(helper, 28400);
        var server = at.server();
        ServerLevel level = at.level();
        Town t = at.town();
        builder(at);
        TownGroundLayer.forTestsStart(server, t, false);
        // A house where the land lay, too high or low, and the square paved down the trench.
        var data = TownSavedData.get(server);
        data.putLedger(t.id(), data.ledger(t.id()).takeIn(Resource.MATERIALS, 400, 0));
        CityPlan.Plot plot = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 0);
        int x = at.hall().getX() + plot.minX(), z = at.hall().getZ() + plot.minZ();
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 7; dz++) for (int y = -1; y < 12; y++)
            level.setBlock(new BlockPos(x + dx, at.hall().getY() + y, z + dz), (y < 2 ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
        WorkOrder was = TownBuildings.place(at.leader(), level, TownBuilding.HOUSE, new BlockPos(x + 3, at.hall().getY() + 2, z + 3)).orElseThrow();
        Building.finishNow(level, was);
        data.replaceBuilding(t.id(), was.id(), new TownBuilding.Placed(TownBuilding.HOUSE, plot, was.id(), true));
        for (int i = 0; i < 40; i++) if (TownDressLayer.layFor(server, t, 4000) == 0) break;
        int trench = TownGroundLayer.forTestsLand(level, at.hall().getX() - 6, at.hall().getZ() + 6);
        helper.assertTrue(was.y() == at.hall().getY() + 2 && trench < at.hall().getY() - 2, "Setup: a house up high and a square down low: " + was.y() + ", " + trench);

        TownGroundLayer.finish(server, t);
        helper.assertTrue(TownGroundLayer.forTestsLand(level, at.hall().getX() - 6, at.hall().getZ() + 6) == trench, "Nothing is dug before anybody said yes");
        helper.assertTrue(needs(at).contains("reshape|town.needs.reshape"), "The Hall asks: " + needs(at));
        TownGroundLayer.forTestsAnswer(at.leader(), t, false);
        helper.assertFalse(needs(at).contains("town.needs.reshape"), "and not again after a no");
        // A second one with something in a barrel.
        CityPlan.Plot full = new CityPlan.Plot(CityPlan.Quarter.NORTH_EAST, 1, 0);
        int fx = at.hall().getX() + full.minX(), fz = at.hall().getZ() + full.minZ();
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 7; dz++) for (int y = -1; y < 12; y++)
            level.setBlock(new BlockPos(fx + dx, at.hall().getY() + y, fz + dz), (y < 2 ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
        WorkOrder store = TownBuildings.place(at.leader(), level, TownBuilding.HOUSE, new BlockPos(fx + 3, at.hall().getY() + 2, fz + 3)).orElseThrow();
        Building.finishNow(level, store);
        data.replaceBuilding(t.id(), store.id(), new TownBuilding.Placed(TownBuilding.HOUSE, full, store.id(), true));
        BlockPos barrel = Building.steps(Blueprints.get(store.blueprint()).orElseThrow(), store.turns()).stream().filter(s -> !s.isAir()).map(s -> Building.posOf(store, s)).findFirst().orElseThrow();
        level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 3);
        ((net.minecraft.world.Container) level.getBlockEntity(barrel)).setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        TownGroundLayer.forTestsAnswer(at.leader(), t, true);
        helper.assertTrue(TownGroundLayer.levels(server, t), "A leader may still say yes");

        long before = data.ledger(t.id()).amount(Resource.MATERIALS);
        TownGroundLayer.finish(server, t);
        helper.assertTrue(data.buildings(t.id()).stream().anyMatch(b -> b.order().equals(store.id())) && level.getBlockState(barrel).is(Blocks.BARREL), "A House with something in its barrel stays");
        var house = data.buildings(t.id()).stream().filter(b -> b.plot().equals(plot)).findFirst().orElseThrow();
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 7; dz++) helper.assertTrue(level.getBlockState(new BlockPos(x + dx, at.hall().getY() - 2, z + dz)).blocksMotion(), "The ground under it is level too");
        WorkOrder now = WorkData.get(server).board().get(house.order()).orElseThrow();
        helper.assertTrue(!now.id().equals(was.id()) && now.y() == at.hall().getY() && now.x() == was.x() && now.z() == was.z() && now.blueprint().equals(was.blueprint()),
                "The house stands again on its own plot, level with the square: " + now.y());
        helper.assertTrue(data.ledger(t.id()).amount(Resource.MATERIALS) == before, "for nothing");
        helper.assertTrue(TownGroundLayer.forTestsLand(level, at.hall().getX() - 6, at.hall().getZ() + 6) == at.hall().getY() - 1, "The square's own paving is taken up and the trench under it filled");
        for (int i = 0; i < 40; i++) if (TownDressLayer.layFor(server, t, 4000) == 0) break;
        BlockPos over = at.hall().offset(-6, -1, 6);
        helper.assertFalse(level.getBlockState(over).is(Blocks.DIRT) || level.getBlockState(over).is(Blocks.GRASS_BLOCK), "and paved again: " + level.getBlockState(over));
        TownLookGameTests.done(helper, at);
    }

    /** One citizen, who takes breaks when it likes: mostly done in 600 to 1600 ticks. The town goes on by itself only once nobody has dug for 1200. */
    @GameTest(template = "floor", batch = "town_ground_dig", timeoutTicks = 4800)
    public static void aCitizenIsSeenDiggingAndTheHoleFills(GameTestHelper helper) {
        var at = hilly(helper, 29200);
        var server = at.server();
        ServerLevel level = at.level();
        BlockPos hall = at.hall();
        long was = level.getDayTime();
        level.setDayTime(was - was % 24000 + 3000);
        net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(hall), 4).forEach(c -> level.setChunkForced(c.x, c.z, true));
        var tribes = TribeSavedData.get(server);
        Tribe t = tribes.get(at.tribe().id()).orElseThrow();
        dev.primordia.neoforge.entity.CreatureEntity kin = Primordia.CREATURE.get().create(level);
        kin.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(at.leader().getUUID()));
        kin.setId(2000000000); // one of the half of all ids that once never came to dig: their goals are asked on the other ticks
        kin.moveTo(hall.getX() + 2.5, hall.getY() + 1, hall.getZ() + 2.5, 0, 0);
        level.addFreshEntity(kin);
        dev.primordia.neoforge.ownership.Ownership.assign(kin, Owner.settlement(t.id()));
        tribes.put(new Tribe(t.id(), t.chief(), t.name(), new Tribe.Totem(at.town().hall().dim(), hall.getX() - 3, hall.getY(), hall.getZ()), t.copy(), 5000,
                List.of(new dev.primordia.core.tribe.TribeMember(kin.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, Roles.IDLE, 1)), t.dens(), t.larders(),
                t.finishedHuts(), t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter()));
        TownGroundLayer.forTestsStart(server, at.town(), true);
        boolean[] seen = {false};
        helper.onEachTick(() -> {
            seen[0] |= kin.activity() == Activity.PAVE;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0], "It digs, not " + kin.activity() + " at " + kin.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(hall)) + ", " + dev.primordia.neoforge.job.Activities.of(kin.getUUID()));
            helper.assertTrue(TownGroundLayer.forTestsDone(server, at.town()) >= 4, "The middle of the square is level: " + TownGroundLayer.forTestsDone(server, at.town()));
            level.setDayTime(was);
            kin.discard();
            net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(hall), 4).forEach(c -> level.setChunkForced(c.x, c.z, false));
            TownLookGameTests.done(helper, at);
        });
    }
}
