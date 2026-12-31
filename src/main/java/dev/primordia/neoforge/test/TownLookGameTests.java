package dev.primordia.neoforge.test;

import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.CityPlanning;
import dev.primordia.neoforge.civ.Planner;
import dev.primordia.core.civ.rival.CityPlans;
import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.LookTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownDressLayer;
import dev.primordia.neoforge.civ.TownWallLayer;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownRefits;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownScenes;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A town's own look: its Hall and square, raising and redressing its buildings, its palette, and held cities taking it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TownLookGameTests {
    private TownLookGameTests() {}

    /** A town on flat grass well off the test grid, with its people, and its leader standing by its Hall. */
    record Place(ServerPlayer leader, Tribe tribe, Town town, BlockPos hall, ServerLevel level) {
        MinecraftServer server() { return leader.server; }

        /** Its record as it is now, at a level. */
        Town at(int level) {
            TownSavedData data = TownSavedData.get(server());
            data.put(data.get(town.id()).orElseThrow().withLevel(level));
            return data.get(town.id()).orElseThrow();
        }

        void people(int n) {
            var tribes = TribeSavedData.get(server());
            for (int i = 0; i < n; i++) tribes.put(tribes.get(tribe.id()).orElseThrow().join(UUID.randomUUID(), TribeMember.Kind.KIN, 200));
        }

        BlockState state(int x, int y, int z) { return level.getBlockState(hall.offset(x, y - 1, z)); }
    }

    /** Flat grass {@code half} blocks round a spot, nothing on it. */
    private static void flat(ServerLevel level, BlockPos hall, int half) {
        for (int x = -half; x <= half; x++)
            for (int z = -half; z <= half; z++) {
                level.setBlock(hall.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(hall.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int y = 0; y < 30; y++) if (!level.getBlockState(hall.offset(x, y, z)).isAir()) level.setBlock(hall.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
    }

    static Place place(GameTestHelper helper, int offset) {
        return place(helper, offset, CityBuilder.WALLED_HALF + 2);
    }

    /** As above, on {@code half} blocks of flat grass each way. */
    static Place place(GameTestHelper helper, int offset, int half) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Lookmere").orElseThrow();
        ServerLevel level = helper.getLevel();
        MinecraftServer server = p.server;
        // The Hall's record moves to clean ground: only its position matters to the citizens' work.
        BlockPos hall = helper.absolutePos(new BlockPos(3, 2, 3)).offset(offset, 0, 0);
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        for (int x = (hall.getX() - half) >> 4; x <= (hall.getX() + half) >> 4; x++)
            for (int z = (hall.getZ() - half) >> 4; z <= (hall.getZ() + half) >> 4; z++) {
                level.getChunk(x, z);
                ChunkRef ref = new ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(server).ownerAt(ref).ifPresent(o -> Claims.unclaim(server, ref, o));
                Claims.claim(server, ref, land, 0, p.getUUID());
            }
        flat(level, hall, half);
        TownSavedData data = TownSavedData.get(server);
        data.put(town.withHall(new Town.Hall(town.hall().dim(), hall.getX(), hall.getY(), hall.getZ())));
        p.moveTo(hall.getX() + 0.5, hall.getY() + 25, hall.getZ() + 5.5);
        Place out = new Place(p, tribe, data.get(town.id()).orElseThrow(), hall, level);
        out.people(1);
        return out;
    }

    static void done(GameTestHelper helper, Place at) {
        for (var b : TownSavedData.get(at.server()).buildings(at.town.id())) WorkData.get(at.server()).board().get(b.order()).ifPresent(WorkOrder::retire);
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** How many of a Hall's blocks stand as planned. */
    private static double share(Place at, CityKit kit, CitySize size) {
        return share(at, kit, size, TownSavedData.get(at.server()).get(at.town.id()).orElseThrow().level());
    }

    private static double share(Place at, CityKit kit, CitySize size, int townLevel) {
        int[] n = {0, 0};
        TownDress.hall(kit, TownDress.stage(size, townLevel), dev.primordia.core.civ.TownStreets.tier(size, townLevel)).forEach((x, y, z, b) -> {
            n[0]++;
            if (Building.matches(at.level, at.hall.offset(x, y - 1, z), b)) n[1]++;
        });
        return n[1] / (double) n[0];
    }

    private static void work(Place at, int passes) {
        Town t = TownSavedData.get(at.server()).get(at.town.id()).orElseThrow();
        for (int i = 0; i < passes; i++) if (TownDressLayer.layFor(at.server(), t, 4000) == 0) return;
    }

    /** Playtest 26 Dec: a camp hut north of the Hall block kept an old town from ever getting its Hall, and nobody said so. */
    @GameTest(template = "floor", batch = "town_look_hall_hut", timeoutTicks = 200)
    public static void citizensMoveAHutOffTheHallsGround(GameTestHelper helper) {
        Place at = place(helper, 13000);
        var server = at.server();
        CityKit kit = TownForms.kit(TownBuildings.palette(server, at.town, at.level, at.hall));
        var den = dev.primordia.core.tribe.HutKind.DEN;
        BlockPos site = at.hall.offset(4, 0, -14);
        var order = new WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.settlement(at.tribe.id()), den.blueprint(), at.town.hall().dim(), site.getX(), site.getY(), site.getZ(), 0, true);
        WorkData.get(server).board().restore(order);
        Building.placeAll(at.level, Blueprints.get(order.blueprint()).orElseThrow(), site, 0);
        order.next(List.of(), step -> true);
        var works = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
        var tribes = TribeSavedData.get(server);
        works.put(works.of(tribes.get(at.tribe.id()).orElseThrow()).withHut(new dev.primordia.core.tribe.HutPlan(den, order.id(), true)));
        // A hill nine high on one corner, and that corner's chunk nobody's: old towns have both.
        for (int y = 0; y < 9; y++) for (int x = -10; x < -7; x++) at.level.setBlock(at.hall.offset(x, y, -18), Blocks.DIRT.defaultBlockState(), 2);
        Claimant land = new Claimant(Claimant.SETTLEMENT, at.town.id());
        BlockPos corner = at.hall.offset(-10, 0, -18);
        Claims.unclaim(server, Claims.chunk(at.level.dimension(), corner), land);

        work(at, 2);
        helper.assertTrue(Claims.ownerAt(server, at.level.dimension(), corner).filter(land::equals).isPresent(), "The Hall's ground joins the town's land");
        helper.assertTrue(order.status() == WorkOrder.Status.DONE
                && works.of(at.tribe).huts().get(0).order().equals(order.id()), "With no builder the hut stays where it is");
        var needs = needs(at);
        helper.assertTrue(needs.contains("town.needs.hall_hut|Den "), "and the Town page says so: " + needs);

        Tribe t = tribes.get(at.tribe.id()).orElseThrow();
        tribes.put(t.withRole(t.members().get(0).id(), dev.primordia.core.sim.Roles.BUILDER));
        // One more thing, of the player's own: nothing is moved for a Hall that couldn't go up anyway.
        BlockPos torch = at.hall.offset(-6, 0, -12);
        at.level.setBlock(torch, Blocks.CRAFTING_TABLE.defaultBlockState(), 3);
        work(at, 2);
        needs = needs(at);
        helper.assertTrue(needs.contains("town.needs.hall_built|Crafting Table " + torch.getX() + " " + torch.getY() + " " + torch.getZ())
                && works.of(at.tribe).huts().get(0).order().equals(order.id()), "It names what is in the way and where: " + needs);
        at.level.removeBlock(torch, false);

        work(at, 400);
        var moved = works.of(at.tribe).huts();
        helper.assertTrue(moved.size() == 1 && !moved.get(0).order().equals(order.id()) && moved.get(0).repairing(), "The Den is moved: " + moved);
        WorkOrder now = WorkData.get(server).board().get(moved.get(0).order()).orElseThrow();
        helper.assertTrue(now.status().open() && now.blueprint().equals(order.blueprint())
                && Math.max(Math.abs(now.x() - at.hall.getX()), Math.abs(now.z() - at.hall.getZ())) > 20 && now.y() == at.hall.getY(), "to a free plot further out");
        helper.assertTrue(share(at, kit, CitySize.VILLAGE) > 0.98, "and the Hall stands: " + share(at, kit, CitySize.VILLAGE));
        helper.assertTrue(at.state(-10, 9, -18).isAir(), "The hill is cut");
        helper.assertFalse(needs(at).contains("town.needs.hall"), "Nothing more to say");
        now.retire();
        works.put(works.of(at.tribe).withoutHut(now.id()));
        done(helper, at);
    }

    /** The Town page's "Needs you" lines, as one text. */
    private static String needs(Place at) {
        Town t = TownSavedData.get(at.server()).get(at.town.id()).orElseThrow();
        return String.join("; ", dev.primordia.neoforge.civ.HallNeeds.of(at.leader, t, List.of(), List.of(), 0, dev.primordia.neoforge.civ.Moods.view(at.leader, t)));
    }

    /** The land the wall's test town stands on: level about the Hall, down to the east, up to the north, a pond in the west. */
    private static int slope(int x, int z) {
        int far = Math.max(Math.abs(x), Math.abs(z));
        if (far < 12) return 0;
        return x > 14 ? -Math.min(7, (x - 14) / 3) : z < -14 ? Math.min(6, (-z - 14) / 4) : 0;
    }

    /**
     * A village's wall from before 0.39 stands level with the Hall, on dirt over the dips and in the hillside. It comes
     * down, dirt and all, and the new one follows the land; then it stands, and nothing more is done.
     */
    @GameTest(template = "floor", batch = "town_look_wall", timeoutTicks = 200)
    public static void anOldLevelWallGivesWayToOneThatFollowsTheLand(GameTestHelper helper) {
        Place at = place(helper, 13800);
        ServerLevel level = at.level;
        int half = CityBuilder.WALLED_HALF + 2;
        for (int x = -half; x <= half; x++) for (int z = -half; z <= half; z++) {
            int g = slope(x, z);
            for (int y = -10; y <= Math.max(0, g); y++)
                level.setBlock(at.hall.offset(x, y - 1, z), (y > g ? Blocks.AIR : y == g ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
        }
        CityKit kit = dev.primordia.core.civ.TownWall.kit(TownBuildings.palette(at.server(), at.town, level, at.hall));
        dev.primordia.core.civ.TownWall.level(kit, CitySize.VILLAGE).forEach((x, y, z, b) -> {
            int g = slope(x, z);
            if (g > 3) return; // it went round hills
            for (int d = g; d <= 0; d++) level.setBlock(at.hall.offset(x, d - 1, z), Blocks.DIRT.defaultBlockState(), 2);
            level.setBlock(at.hall.offset(x, y - 1, z), Building.stateOf(b).orElseThrow(), 2);
        });
        BlockPos bank = at.hall.offset(21, -1, 10), hill = at.hall.offset(10, 0, -21); // over a dip of 2; at the Hall's level, in a rise of 1
        helper.assertTrue(level.getBlockState(bank).is(Blocks.DIRT) && !level.getBlockState(hill).isAir(), "The old wall stands on its bank");
        BlockPos mine = at.hall.offset(-21, 0, 12);
        level.setBlock(mine, Blocks.GOLD_BLOCK.defaultBlockState(), 2);

        TownWallLayer.layFor(at.server(), at.town, 6);
        int r = CityBuilder.VILLAGE_HALF, low = slope(r, 10), high = slope(10, -r);
        String east = String.valueOf(level.getBlockState(at.hall.offset(r, low, 10))), north = String.valueOf(level.getBlockState(at.hall.offset(10, high, -r)));
        helper.assertTrue(!level.getBlockState(bank).is(Blocks.DIRT), "No bank of dirt is left");
        helper.assertTrue(low < 0 && !level.getBlockState(at.hall.offset(r, low, 10)).canBeReplaced(), "Down the slope it stands on the ground: " + east);
        helper.assertTrue(high > 0 && !level.getBlockState(at.hall.offset(10, high, -r)).canBeReplaced(), "and up the rise: " + north);
        helper.assertTrue(level.getBlockState(mine).is(Blocks.GOLD_BLOCK), "Your block is where it was");
        helper.assertTrue(TownWallLayer.layFor(at.server(), at.town, 1000) == 0, "It went up whole, and is left alone");
        // A tree grown in a gap, against the wall on both sides, is no reason to leave the gap.
        for (int y = 0; y < 12; y++) level.setBlock(at.hall.offset(r, low + y, 10), (y < 5 ? Blocks.OAK_LOG : y == 5 ? Blocks.OAK_LEAVES : Blocks.AIR).defaultBlockState(), 2 | 16);
        TownWallLayer.layFor(at.server(), at.town, 1000);
        helper.assertFalse(level.getBlockState(at.hall.offset(r, low, 10)).is(net.minecraft.tags.BlockTags.LOGS), "It is felled and the wall closed");
        // The next look goes up on the same line.
        helper.assertTrue(dev.primordia.neoforge.civ.TownDressLayer.dressing(level, at.hall.offset(r, low, 10), level.getBlockState(at.hall.offset(r, low, 10))), "Its blocks drop nothing");
        done(helper, at);
    }

    /** Each pass of a palisade's first four puts up one gatehouse, roof and all; then the wall between them, a few columns at a time, till it is done. */
    @GameTest(template = "floor", batch = "town_look_gates", timeoutTicks = 400)
    public static void gatehousesGoUpWhole(GameTestHelper helper) {
        Place at = place(helper, 15200, dev.primordia.core.civ.TownWall.farthest(CitySize.TOWN) + 2);
        TownSavedData data = TownSavedData.get(at.server());
        List<TownBuilding> kinds = List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.TEMPLE, TownBuilding.TEMPLE, TownBuilding.WORKSHOP);
        for (int i = 0; i < kinds.size(); i++)
            data.addBuilding(at.town.id(), new TownBuilding.Placed(kinds.get(i), new CityPlan.Plot(CityPlan.Quarter.values()[i % 4], 2, 2 + i / 4), UUID.randomUUID(), true));
        at.people(CitySize.TOWN.citizens);
        Town town = at.at(CitySize.TOWN.level);
        helper.assertTrue(Towns.size(at.server(), town) == CitySize.TOWN, "A Town: " + Towns.sizeState(at.server(), town));
        CityKit kit = dev.primordia.core.civ.TownWall.kit(TownBuildings.palette(at.server(), town, at.level, at.hall));
        var columns = dev.primordia.core.civ.TownWall.columns(dev.primordia.core.civ.TownWall.plan(kit, CitySize.TOWN, (x, z) -> 0));
        var gates = dev.primordia.core.civ.TownWall.gates(columns, kit, CitySize.TOWN);
        for (int pass = 1; pass <= 4; pass++) {
            TownWallLayer.layFor(at.server(), town, dev.primordia.core.civ.TownWall.COLUMNS_PER_PASS);
            int whole = 0, bare = 0;
            for (var g : gates) {
                long up = g.stream().filter(c -> stands(at, c)).count();
                if (up == g.size()) whole++;
                else if (g.stream().flatMap(c -> c.spots().stream()).filter(s -> s.y() > 5).allMatch(s -> at.state(s.x(), s.y(), s.z()).isAir())) bare++;
            }
            helper.assertTrue(whole == pass && bare == 4 - pass, "After pass " + pass + " " + whole + " gates stand and " + bare + " are not begun");
        }
        int n = TownWallLayer.layFor(at.server(), town, dev.primordia.core.civ.TownWall.COLUMNS_PER_PASS);
        helper.assertTrue(n == dev.primordia.core.civ.TownWall.COLUMNS_PER_PASS, "Then a few columns at a time: " + n);
        TownWallLayer.finish(at.server(), town);
        helper.assertTrue(TownWallLayer.layFor(at.server(), town, 1000) == 0 && columns.stream().allMatch(c -> stands(at, c)), "The Test menu's wall is whole");
        done(helper, at);
    }

    private static boolean stands(Place at, dev.primordia.core.civ.TownWall.Column c) {
        return c.spots().stream().allMatch(s -> Building.matches(at.level, at.hall.offset(s.x(), s.y() - 1, s.z()), s.block()));
    }

    /** A Great City with all a Capital asks for grows once more: its land, its wall, and its three places on level ground, round what a player built. */
    @GameTest(template = "floor", batch = "town_look_capital", timeoutTicks = 600)
    public static void aGreatCityGrowsIntoACapital(GameTestHelper helper) {
        int half = dev.primordia.core.civ.TownWall.farthest(CitySize.CAPITAL) + 2;
        Place at = place(helper, 21400, half);
        TownSavedData data = TownSavedData.get(at.server());
        List<TownBuilding> kinds = List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.TEMPLE, TownBuilding.TEMPLE, TownBuilding.WORKSHOP, TownBuilding.TEMPLE);
        for (int i = 0; i < kinds.size(); i++)
            data.addBuilding(at.town.id(), new TownBuilding.Placed(kinds.get(i), new CityPlan.Plot(CityPlan.Quarter.values()[i % 4], 2, 2 + i / 4), UUID.randomUUID(), true));
        at.people(CitySize.CAPITAL.citizens);
        Town town = at.at(5);
        helper.assertTrue(dev.primordia.neoforge.civ.GreatCities.grow(at.server(), town), "A Great City first");
        town = data.get(town.id()).orElseThrow();
        helper.assertTrue(town.great() && !town.capital() && !dev.primordia.neoforge.civ.GreatCities.grow(at.server(), town), "It has three Temples: " + CitySize.CAPITAL.blockers(Towns.sizeState(at.server(), town)));
        TownWallLayer.layFor(at.server(), town, 100_000);
        BlockPos old = at.hall.offset(12, 0, 56);
        helper.assertFalse(at.level.getBlockState(old).isAir(), "Its wall stands");
        data.addBuilding(town.id(), new TownBuilding.Placed(TownBuilding.TEMPLE, new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 2, 3), UUID.randomUUID(), true));
        ChunkRef edge = Claims.chunk(at.level.dimension(), at.hall.offset(92, 0, 0));
        Claims.unclaim(at.server(), edge, new Claimant(Claimant.SETTLEMENT, town.id()));
        helper.assertTrue(dev.primordia.neoforge.civ.GreatCities.grow(at.server(), town), "Then a Capital: " + CitySize.CAPITAL.blockers(Towns.sizeState(at.server(), town)));
        Town capital = data.get(town.id()).orElseThrow();
        helper.assertTrue(Towns.size(at.server(), capital) == CitySize.CAPITAL && Claims.map(at.server()).ownerAt(edge).filter(o -> o.id().equals(capital.id())).isPresent()
                && !dev.primordia.neoforge.civ.GreatCities.grow(at.server(), capital), "Once, with its land");
        long began = System.nanoTime();
        for (int i = 0; i < 4 && TownWallLayer.layFor(at.server(), capital, 1_000_000) > 0; i++);
        helper.assertTrue(at.level.getBlockState(old).isAir() && !at.level.getBlockState(at.hall.offset(12, 0, 90)).isAir(), "The new wall stands and the old one is gone");

        // Something a player left where a tree of the park goes keeps the citizens off it; a hill in the market is cut and a dip filled.
        BlockPos chest = at.hall.offset(58, 0, 58);
        at.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            for (int y = 0; y < 3; y++) at.level.setBlock(at.hall.offset(-70 + x, y, 58 + z), Blocks.DIRT.defaultBlockState(), 2);
            for (int y = 1; y < 3; y++) at.level.setBlock(at.hall.offset(-80 + x, -y, 58 + z), Blocks.AIR.defaultBlockState(), 2);
        }
        int first = dev.primordia.neoforge.civ.TownPlaceLayer.layFor(at.server(), capital, 48);
        helper.assertTrue(first > 0 && first <= 50, "A few blocks at a time: " + first);
        for (int i = 0; i < 20 && dev.primordia.neoforge.civ.TownPlaceLayer.layFor(at.server(), capital, Integer.MAX_VALUE) > 0; i++);
        String palette = TownBuildings.palette(at.server(), capital, at.level, at.hall);
        for (var p : dev.primordia.core.civ.CapitalPlaces.ALL) {
            var stands = dev.primordia.neoforge.civ.TownPlaceLayer.stands(at.server(), capital, p);
            if (p == dev.primordia.core.civ.CapitalPlaces.PARK) {
                helper.assertTrue(stands.isEmpty() && at.level.getBlockState(chest).is(Blocks.CHEST), "The park waits for the chest");
                continue;
            }
            helper.assertTrue(stands.equals(java.util.Optional.of(0)), p.id + " is level with the land: " + stands);
            int wrong = 0, all = 0;
            for (var s : p.spots(palette)) {
                if (dev.primordia.core.civ.TownWall.isAir(s.block())) continue;
                all++;
                if (!dev.primordia.neoforge.work.Building.matches(at.level, at.hall.offset(s.x(), s.y() - 1, s.z()), s.block())) wrong++;
            }
            helper.assertTrue(wrong * 100 <= all, p.id + " stands as drawn: " + wrong + " of " + all + " wrong");
        }
        at.level.removeBlock(chest, false);
        for (int i = 0; i < 20 && dev.primordia.neoforge.civ.TownPlaceLayer.layFor(at.server(), capital, Integer.MAX_VALUE) > 0; i++);
        helper.assertTrue(dev.primordia.neoforge.civ.TownPlaceLayer.stands(at.server(), capital, dev.primordia.core.civ.CapitalPlaces.PARK).isPresent(), "And goes up once it is gone");
        long quiet = System.nanoTime();
        helper.assertTrue(dev.primordia.neoforge.civ.TownPlaceLayer.layFor(at.server(), capital, 48) == 0, "Then they rest");
        org.slf4j.LoggerFactory.getLogger("capital").info("capital: built in {} ms, a look over takes {} ms", (quiet - began) / 1_000_000, (System.nanoTime() - quiet) / 1_000_000);
        // Its outer wards can be built in.
        CityPlan.Plot out = new CityPlan.Plot(CityPlan.Quarter.NORTH_EAST, 8, 8);
        helper.assertTrue(TownBuildings.plotAt(at.hall, at.hall.offset(out.minX() + 3, 0, out.minZ() + 3), CityPlan.MAX_RINGS).equals(java.util.Optional.of(out)), "An outer plot is found");
        done(helper, at);
    }

    /**
     * A City with all a Great City asks for takes the land round it and grows: its new wall goes up while the old one
     * still stands, then the old one comes down and its ground can be built on. It never shrinks back.
     */
    @GameTest(template = "floor", batch = "town_look_great", timeoutTicks = 400)
    public static void aCityGrowsIntoAGreatCity(GameTestHelper helper) {
        int half = dev.primordia.core.civ.TownWall.farthest(CitySize.GREAT_CITY) + 2;
        Place at = place(helper, 18600, half);
        TownSavedData data = TownSavedData.get(at.server());
        List<TownBuilding> kinds = List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.TEMPLE, TownBuilding.TEMPLE, TownBuilding.WORKSHOP);
        for (int i = 0; i < kinds.size(); i++)
            data.addBuilding(at.town.id(), new TownBuilding.Placed(kinds.get(i), new CityPlan.Plot(CityPlan.Quarter.values()[i % 4], 2, 2 + i / 4), UUID.randomUUID(), true));
        at.people(CitySize.GREAT_CITY.citizens);
        Town city = at.at(4);
        helper.assertTrue(Towns.size(at.server(), city) == CitySize.CITY, "A City first: " + Towns.sizeState(at.server(), city));
        TownWallLayer.layFor(at.server(), city, 100_000);
        CityKit kit = dev.primordia.core.civ.TownWall.kit(TownBuildings.palette(at.server(), city, at.level, at.hall), city.level());
        BlockPos old = at.hall.offset(12, 0, 39), next = at.hall.offset(12, 0, 56);
        helper.assertTrue(!at.level.getBlockState(old).isAir() && at.level.getBlockState(next).isAir(), "The City's wall stands");
        helper.assertFalse(dev.primordia.neoforge.civ.GreatCities.grow(at.server(), city), "It isn't level 5 yet");
        city = at.at(5);
        // The outermost land is nobody's until it grows.
        ChunkRef edge = Claims.chunk(at.level.dimension(), at.hall.offset(58, 0, 0));
        Claims.unclaim(at.server(), edge, new Claimant(Claimant.SETTLEMENT, city.id()));
        helper.assertTrue(at.server().getPlayerList().getPlayer(at.leader.getUUID()) != null, "Its leader is online");
        helper.assertTrue(dev.primordia.neoforge.civ.GreatCities.grow(at.server(), city), "It grows");
        Town great = data.get(city.id()).orElseThrow();
        helper.assertTrue(Towns.size(at.server(), great) == CitySize.GREAT_CITY && Claims.map(at.server()).ownerAt(edge).filter(o -> o.id().equals(great.id())).isPresent(), "and takes the land");
        helper.assertFalse(dev.primordia.neoforge.civ.GreatCities.grow(at.server(), great), "once");

        TownWallLayer.layFor(at.server(), great, 6);
        helper.assertTrue(!at.level.getBlockState(old).isAir(), "The old wall stands while the new one goes up");
        for (int i = 0; i < 40 && TownWallLayer.layFor(at.server(), great, 100_000) > 0; i++);
        helper.assertTrue(TownWallLayer.layFor(at.server(), great, 1000) == 0, "Then the work is done");
        helper.assertTrue(!at.level.getBlockState(next).isAir(), "The new wall stands");
        for (CityPlan.Plot p : CityPlan.plots(CitySize.GREAT_CITY.rings)) if (p.ring() >= 4)
            for (int x = 0; x < CityPlan.PLOT; x++) for (int z = 0; z < CityPlan.PLOT; z++) {
                BlockPos g = at.hall.offset(p.minX() + x, -1, p.minZ() + z);
                helper.assertTrue(at.level.getBlockState(g).is(Blocks.GRASS_BLOCK) && at.level.getBlockState(g.above()).isAir() && at.level.getBlockState(g.above(3)).isAir(),
                        "Plot " + p.key() + " is clear: " + at.level.getBlockState(g) + at.level.getBlockState(g.above()));
            }
        // What is built where the old wall stood is never taken for it.
        var was = dev.primordia.core.civ.TownWall.plan(kit, CitySize.CITY, (x, z) -> 0);
        BlockPos mine = at.hall.offset(12, 1, 39);
        at.level.setBlock(mine, Building.stateOf(was.get(12, 2, 39)).orElseThrow(), 2);
        TownWallLayer.layFor(at.server(), great, 1000);
        helper.assertTrue(!at.level.getBlockState(mine).isAir(), "Your block stays");
        at.level.setBlock(mine, Blocks.AIR.defaultBlockState(), 2);

        data.putLedger(great.id(), data.ledger(great.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 60, 0));
        CityPlan.Plot plot = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 4, 4);
        var order = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, at.hall.offset(plot.minX() + 3, -1, plot.minZ() + 3));
        helper.assertTrue(order.isPresent(), "A House can be planned in an outer ward");
        // It is one for good, and in the save too.
        Town small = at.at(0);
        helper.assertTrue(Towns.size(at.server(), small) == CitySize.GREAT_CITY, "It never shrinks");
        helper.assertTrue(TownSavedData.TOWN.parse(net.minecraft.nbt.NbtOps.INSTANCE, TownSavedData.TOWN.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, small).getOrThrow()).getOrThrow().equals(small), "The save keeps it");
        for (var b : data.buildings(great.id())) if (b.kind() != TownBuilding.HOUSE || b.done()) data.removeBuilding(great.id(), b.order());
        done(helper, at);
    }

    @GameTest(template = "floor", batch = "town_look_hall", timeoutTicks = 200)
    public static void theHallRisesByItselfAndNeverOverYourBlocks(GameTestHelper helper) {
        Place at = place(helper, 9000);
        Town t = at.town;
        CityKit kit = TownForms.kit(TownBuildings.palette(at.server(), t, at.level, at.hall));
        // A chest on the Hall's ground: the citizens wait.
        BlockPos chest = at.hall.offset(5, 0, -14);
        at.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        work(at, 3);
        helper.assertTrue(at.level.getBlockState(chest).is(Blocks.CHEST) && at.state(-10, 1, -10).isAir(), "Nothing goes up while something of yours is on its ground");
        at.level.removeBlock(chest, false);
        // A dip under one corner, and a player's block on the square.
        for (int y = -1; y >= -4; y--) at.level.setBlock(at.hall.offset(-10, y, -18), Blocks.AIR.defaultBlockState(), 2);
        at.level.setBlock(at.hall.offset(4, -1, 4), Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
        int first = TownDressLayer.layFor(at.server(), t, TownDress.HALL_PER_PASS);
        helper.assertTrue(first > 0 && first <= TownDress.HALL_PER_PASS + TownDress.PAVING_PER_PASS + 60, "A little at a time: " + first);
        helper.assertTrue(needs(at).contains("town.needs.hall_rising|"), "The Town page says it is going up: " + needs(at));
        work(at, 400);
        double up = share(at, kit, CitySize.VILLAGE);
        helper.assertTrue(up > 0.98, "The village's Hall stands: " + up);
        helper.assertFalse(needs(at).contains("town.needs.hall_rising"), "and the page no longer says it is going up");
        for (int y = -1; y >= -4; y--) helper.assertFalse(at.level.getBlockState(at.hall.offset(-10, y, -18)).isAir(), "on a stone base over the dip");
        helper.assertTrue(at.state(0, 1, -14).isAir() && at.state(0, 2, -14).isAir(), "Its passage is open");
        // The Hall Desk (Town Hall design, step 4): set once the ground floor stands; inside the building counts as at the Hall.
        BlockPos desk = dev.primordia.neoforge.civ.HallDesk.deskAt(at.hall);
        helper.assertTrue(at.level.getBlockState(desk).is(dev.primordia.neoforge.civ.HallDesk.HALL_DESK.get()), "The citizens set the Hall Desk: " + at.level.getBlockState(desk));
        helper.assertTrue(dev.primordia.neoforge.civ.HallDesk.inside(at.hall, desk.getX() + 0.5, desk.getY(), desk.getZ() + 0.5), "The desk stands inside the Hall");
        helper.assertFalse(dev.primordia.neoforge.civ.HallDesk.inside(at.hall, at.hall.getX() + 0.5, at.hall.getY(), at.hall.getZ() + 0.5), "The square isn't inside the Hall");
        at.level.removeBlock(desk, false);
        work(at, 2);
        helper.assertTrue(at.level.getBlockState(desk).is(dev.primordia.neoforge.civ.HallDesk.HALL_DESK.get()), "A broken desk is set again");
        helper.assertTrue(at.level.getBlockState(at.hall.offset(4, -1, 4)).is(Blocks.DIAMOND_BLOCK), "Your block on the square stays");
        helper.assertTrue(Building.matches(at.level, at.hall.offset(3, -1, 3), kit.townSquare(3, 3)), "The square round it is paved");
        BlockPos wall = at.hall.offset(-10, 1, -14);
        helper.assertTrue(Building.freeBuildingBlock(at.level, wall, at.level.getBlockState(wall)), "Its blocks drop nothing: " + at.level.getBlockState(wall));
        int lamps = 0;
        for (var o : TownDress.ornaments(kit, CitySize.VILLAGE, 1)) {
            var s = o.spots().get(0);
            if (Building.matches(at.level, at.hall.offset(s.x(), s.y() - 1, s.z()), s.block())) lamps++;
        }
        helper.assertTrue(lamps >= 4, "Lamps and the stall stand: " + lamps);

        // It grows with the town, and doesn't shrink with it.
        TownSavedData data = TownSavedData.get(at.server());
        at.people(60);
        at.at(4);
        List<TownBuilding> kinds = List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.TEMPLE);
        CityPlan.Quarter[] quarters = CityPlan.Quarter.values();
        for (int i = 0; i < kinds.size(); i++)
            data.addBuilding(t.id(), new TownBuilding.Placed(kinds.get(i), new CityPlan.Plot(quarters[i], 2, 2), UUID.randomUUID(), true));
        Town now = data.get(t.id()).orElseThrow();
        helper.assertTrue(Towns.size(at.server(), now) == CitySize.CITY, "Four districts, their people and a Temple make a City: " + Towns.sizeState(at.server(), now));
        work(at, 600);
        up = share(at, kit, CitySize.CITY);
        helper.assertTrue(up > 0.97, "The City's Hall has four storeys and its end towers: " + up);
        at.at(0);
        work(at, 20);
        helper.assertTrue(share(at, kit, CitySize.CITY, 4) > 0.97, "It stays as tall if the town shrinks");
        for (var b : data.buildings(t.id())) data.removeBuilding(t.id(), b.order());
        done(helper, at);
    }

    /** Builds an order's blueprint at once and marks it done. */
    private static void finish(Place at, UUID order) {
        WorkOrder o = WorkData.get(at.server()).board().get(order).orElseThrow();
        List<Blueprint.Placement> steps = Building.steps(Blueprints.get(o.blueprint()).orElseThrow(), o.turns());
        for (int i = 0; i < 20_000 && o.status().open(); i++) {
            Optional<Integer> next = o.next(steps, s -> Building.settled(at.level, o, s));
            if (next.isEmpty()) break;
            Building.step(at.level, o, next.get(), steps.get(next.get()), Building.storeFor(at.level, o), null);
        }
        TownBuildings.checkFinished(at.server());
    }

    private static int items(Place at) {
        return at.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at.hall).inflate(50)).size();
    }

    @GameTest(template = "floor", batch = "town_look_palette", timeoutTicks = 200)
    public static void aNewPaletteIsPaidForAndBuiltByTheCitizens(GameTestHelper helper) {
        Place at = place(helper, 9400);
        MinecraftServer server = at.server();
        TownSavedData data = TownSavedData.get(server);
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 200));
        dev.primordia.neoforge.money.Money.earnFund(server, id, 3000, "debug");
        BlockPos plot = at.hall.offset(10, 0, 14);
        CityPlan.Plot on = CityPlan.plotAt(10, 14, 2).orElseThrow();
        WorkOrder o = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot).orElseThrow();
        helper.assertTrue(TownForms.parse(o.blueprint()).orElseThrow().variant() == TownForms.variantOf(on), "Its plot says what kind of House it is: " + o.blueprint());
        finish(at, o.id());
        helper.assertTrue(data.buildings(id).get(0).done(), "Built");
        // What a player keeps in it stays.
        BlockPos chest = null;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(o.blueprint()).orElseThrow(), o.turns()))
            if (s.block().contains("chest")) chest = Building.posOf(o, s);
        helper.assertTrue(chest != null && at.level.getBlockEntity(chest) instanceof ChestBlockEntity, "It has a chest");
        ((ChestBlockEntity) at.level.getBlockEntity(chest)).setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));

        var martial = new TownDress.Choice(CityKit.Look.MARTIAL, "cyan");
        int cost = LookTuning.now().changeLook();
        long before = dev.primordia.neoforge.money.Money.fund(server, id);
        helper.assertTrue(TownLooks.choose(at.leader, martial), "The leader picks another palette");
        helper.assertTrue(before - dev.primordia.neoforge.money.Money.fund(server, id) == cost, "It costs the town " + cost + " credits");
        helper.assertTrue(TownBuildings.palette(server, at.town, at.level, at.hall).matches("martial:\\w+:cyan"), "New buildings take it");
        helper.assertFalse(TownLooks.choose(at.leader, martial), "Nothing to change");
        TownGameTests.emptyFund(server, id);
        helper.assertFalse(TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.DEVOUT, "red")), "No money left for another");
        helper.assertTrue(data.dress(id).redress(), "The citizens have work");

        int lying = items(at);
        var tick = TownLookGameTests.redress(at);
        helper.assertTrue(tick.refitting() && tick.done(), "The House is being changed, and still counts");
        helper.assertTrue(data.refitFrom(tick.order()).filter(o.blueprint()::equals).isPresent(), "from the form it stood in");
        helper.assertFalse(TownBuildings.packUp(at.leader, at.level, plot, new net.minecraft.world.item.ItemStack(TownBuildings.TOWN_BLUEPRINT.get())), "It can't be packed up meanwhile");
        finish(at, tick.order());
        var b = data.buildings(id).get(0);
        WorkOrder now = WorkData.get(server).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.done() && !b.refitting() && now.blueprint().contains("house_martial_") && now.blueprint().contains("/cyan"), "It stands in the new palette: " + now.blueprint());
        int right = 0, all = 0;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(now.blueprint()).orElseThrow(), now.turns())) {
            all++;
            if (Building.matches(at.level, Building.posOf(now, s), s.block())) right++;
        }
        helper.assertTrue(right >= all - 6, "Built as planned: " + right + " of " + all);
        helper.assertTrue(at.level.getBlockEntity(chest) instanceof ChestBlockEntity c && c.getItem(0).is(net.minecraft.world.item.Items.DIAMOND), "Your things are where you left them");
        helper.assertTrue(items(at) == lying, "Nothing dropped");
        TownLookGameTests.redress(at);
        helper.assertFalse(data.dress(id).redress(), "All done");
        done(helper, at);
    }

    @GameTest(template = "floor", batch = "town_look_land_blocks", timeoutTicks = 400)
    public static void everythingBuiltInALandsStyleIsMadeOfRealBlocks(GameTestHelper helper) {
        java.util.Set<String> blocks = new java.util.TreeSet<>();
        for (var land : dev.primordia.core.civ.Land.ALL) if (dev.primordia.core.civ.Land.SHIPPED.contains(land.name())) for (CityKit.Look look : CityKit.Look.values()) {
            String palette = TownForms.paletteOn(land.name(), look, null);
            CityKit kit = TownForms.kit(palette);
            for (CitySize size : CitySize.TOWNS) {
                for (int stage = 1; stage <= TownDress.STAGES; stage++) TownDress.hall(kit, stage, 2).forEach((x, y, z, b) -> blocks.add(b));
                for (int l = 1; l <= 5; l++) for (var o : TownDress.ornaments(kit, size, l)) o.spots().forEach(sp -> blocks.add(sp.block()));
                dev.primordia.core.civ.TownWall.plan(kit, size, (x, z) -> 0).forEach((x, y, z, b) -> blocks.add(b));
                if (size != CitySize.GREAT_CITY) CityBuilder.build(kit, size, 7).forEach((x, y, z, b) -> blocks.add(b));
            }
            for (TownBuilding kind : TownBuilding.values()) for (boolean ward : new boolean[] {false, true})
                if (ward ? TownForms.wardSized(kind) : TownForms.plotForm(kind)) {
                    var form = new TownForms.Form(kind, palette, ward, 0, TownForms.STOREYS);
                    form.blueprint().cells().forEach(c -> blocks.add(c.block()));
                    for (int l = 2; l <= 3; l++) for (int x = 0; x < 8; x++)
                        for (String p : new String[] {palette, TownForms.palette(look, "oak")})
                            Blueprints.get(BuildingLevels.id(form.in(p).id(), l, new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, x, 0))).orElseThrow().cells().forEach(c -> blocks.add(c.block()));
                }
            for (int x = 0; x < 40; x++) for (int z = 0; z < 40; z++) {
                blocks.add(land.earth().at(x, 0, z));
                blocks.add(land.pave().at(x, 0, z));
                blocks.add(kit.townSquare(x, z));
            }
            blocks.add(kit.townKerb());
        }
        List<String> wrong = new java.util.ArrayList<>();
        for (String b : blocks) {
            try {
                net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), b, false);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                wrong.add(b);
            }
        }
        helper.assertTrue(wrong.isEmpty(), "No such blocks: " + wrong);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_look_land", timeoutTicks = 200)
    public static void aTownTakesItsLandsStyleAndGivesItUpWithYourThingsLeftAlone(GameTestHelper helper) {
        Place at = place(helper, 23200);
        MinecraftServer server = at.server();
        TownSavedData data = TownSavedData.get(server);
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 200));
        helper.assertTrue(data.dress(id).land().isEmpty() && !TownBuildings.palette(server, at.town, at.level, at.hall).contains("@"), "On grassland a town has its look's own materials");
        helper.assertFalse(TownLooks.choose(at.leader, TownLooks.now(server, at.town).withLand(true)), "There is no style to turn on");
        WorkOrder o = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, at.hall.offset(10, 0, 14)).orElseThrow();
        finish(at, o.id());
        BlockPos chest = null;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(o.blueprint()).orElseThrow(), o.turns()))
            if (s.block().contains("chest")) chest = Building.posOf(o, s);
        ((ChestBlockEntity) at.level.getBlockEntity(chest)).setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
        for (int i = 0; i < 400 && dev.primordia.neoforge.civ.TownDressLayer.layFor(server, at.town, 2000) > 0; i++) { }
        // Something of yours on the square.
        BlockPos mine = at.hall.offset(3, 0, 3);
        at.level.setBlock(mine, Blocks.GOLD_BLOCK.defaultBlockState(), 2);

        data.setDress(id, "", "desert", true); // as a town founded on sand has it
        helper.assertTrue(TownLooks.now(server, at.town).land() && TownBuildings.palette(server, at.town, at.level, at.hall).equals("birch@desert"), "It builds in the desert's style, whatever grows round its Hall");
        finish(at, redress(at).order());
        String stands = WorkData.get(server).board().get(data.buildings(id).get(0).order()).orElseThrow().blueprint();
        helper.assertTrue(stands.contains("house_birch/desert"), "The House is rebuilt: " + stands);
        for (int i = 0; i < 400 && dev.primordia.neoforge.civ.TownDressLayer.layFor(server, at.town, 2000) > 0; i++) { }
        helper.assertTrue(share(at, TownForms.kit("birch@desert"), CitySize.VILLAGE) > 0.95, "The Hall too: " + share(at, TownForms.kit("birch@desert"), CitySize.VILLAGE));
        redress(at);
        helper.assertTrue(!data.dress(id).redress() && data.dress(id).land().equals("desert"), "Done, and it stays in the desert's style");

        long before = dev.primordia.neoforge.money.Money.fund(server, id);
        helper.assertTrue(TownLooks.choose(at.leader, TownLooks.now(server, at.town).withLand(false)), "The leader gives it up");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, id) == before && data.dress(id).land().isEmpty(), "for nothing");
        finish(at, redress(at).order());
        stands = WorkData.get(server).board().get(data.buildings(id).get(0).order()).orElseThrow().blueprint();
        helper.assertTrue(stands.equals(o.blueprint()), "The House is as it was: " + stands);
        helper.assertTrue(at.level.getBlockEntity(chest) instanceof ChestBlockEntity c && c.getItem(0).is(net.minecraft.world.item.Items.DIAMOND)
                && at.level.getBlockState(mine).is(Blocks.GOLD_BLOCK), "Your things are where you left them");

        // The land's style ships after the town was founded: nothing about the town changes until its leader says so.
        biome(at.level, at.hall, net.minecraft.world.level.biome.Biomes.DESERT);
        redress(at);
        helper.assertTrue(!TownBuildings.palette(server, at.town, at.level, at.hall).contains("@") && data.dress(id).land().isEmpty(), "A town with no land saved keeps its look's own materials");
        helper.assertTrue(TownLooks.choose(at.leader, TownLooks.now(server, at.town).withLand(true)) && data.dress(id).land().equals("desert")
                && TownBuildings.palette(server, at.town, at.level, at.hall).equals("birch@desert"), "until its leader picks the land's style");
        biome(at.level, at.hall, net.minecraft.world.level.biome.Biomes.PLAINS);
        done(helper, at);
    }

    /** Gives the ground round a place a biome. */
    static void biome(ServerLevel level, BlockPos at, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> biome) {
        net.minecraft.server.commands.FillBiomeCommand.fill(level, at.offset(-8, -8, -8), at.offset(8, 8, 8),
                level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getHolderOrThrow(biome));
    }

    @GameTest(template = "floor", batch = "town_look_land_city", timeoutTicks = 200)
    public static void aCityIsLaidInItsLandsStyleAndAnOlderOneTakesItABuildingADay(GameTestHelper helper) {
        landCity(helper, 19400, net.minecraft.world.level.biome.Biomes.DESERT, "desert");
    }

    @GameTest(template = "floor", batch = "town_look_land_snow", timeoutTicks = 200)
    public static void aCityInTheSnowDoesToo(GameTestHelper helper) {
        landCity(helper, 20600, net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS, "snow");
    }

    @GameTest(template = "floor", batch = "town_look_land_swamp", timeoutTicks = 200)
    public static void aCityInTheMarshDoesTooOnADeck(GameTestHelper helper) {
        landCity(helper, 25200, net.minecraft.world.level.biome.Biomes.SWAMP, "swamp");
    }

    @GameTest(template = "floor", batch = "town_look_land_taiga", timeoutTicks = 200)
    public static void aCityInTheTaigaDoesTooUnderSod(GameTestHelper helper) {
        landCity(helper, 27600, net.minecraft.world.level.biome.Biomes.TAIGA, "taiga");
    }

    @GameTest(template = "floor", batch = "town_look_land_savanna", timeoutTicks = 200)
    public static void aCityInTheSavannaDoesTooUnderThatch(GameTestHelper helper) {
        landCity(helper, 56000, net.minecraft.world.level.biome.Biomes.SAVANNA, "savanna"); // thousands of blocks from any other test
    }

    @GameTest(template = "floor", batch = "town_look_land_jungle", timeoutTicks = 200)
    public static void aCityInTheJungleDoesTooUnderMoss(GameTestHelper helper) {
        landCity(helper, 30000, net.minecraft.world.level.biome.Biomes.JUNGLE, "jungle");
    }

    @GameTest(template = "floor", batch = "town_look_land_deck", timeoutTicks = 200)
    public static void aNewCityInTheMarshStandsOnPilesWithStepsAtItsGates(GameTestHelper helper) {
        Place at = place(helper, 26400);
        ServerLevel level = at.level;
        MinecraftServer server = at.server();
        BlockPos c = at.hall.offset(400, 0, 0);
        int max = RivalCityLayout.maxFootprint() + RivalCityLayout.TAPER + 24;
        for (int x = (c.getX() - max) >> 4; x <= (c.getX() + max) >> 4; x++)
            for (int z = (c.getZ() - max) >> 4; z <= (c.getZ() + max) >> 4; z++) {
                level.getChunk(x, z);
                ChunkRef ref = new ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(server).ownerAt(ref).ifPresent(o -> Claims.unclaim(server, ref, o));
            }
        biome(level, c, net.minecraft.world.level.biome.Biomes.SWAMP);
        var s = RivalCityRules.start(2);
        RivalCity record = new RivalCity(UUID.randomUUID(), "Testholm", UUID.randomUUID(), 0, RivalTrait.MERCHANT, level.dimension().location().toString(),
                c.getX(), RivalCity.UNPLACED, c.getZ(), 2, 2, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        RivalCityData cities = RivalCityData.get(server);
        cities.put(record);
        int land = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, c.getX(), c.getZ()) - 1;
        helper.assertTrue(RivalCityWorld.lay(level, record) == RivalCityLayout.Site.GOOD, "Laid");
        RivalCity laid = cities.get(record.id()).orElseThrow();
        helper.assertTrue(laid.y() == land + 2, "Its square is two blocks over the land: " + (laid.y() - land));
        for (int i = 0; i < 120 && RivalCityWorld.builtSize(cities.shown(record.id())).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        List<String> own = CityLooks.pieces(level, laid);
        helper.assertTrue(matches(level, laid, own) > 0.97, "It stands as planned: " + matches(level, laid, own) + " " + wrong(level, laid, own));
        int half = CityBuilder.WALLED_HALF, wet = 0, spilt = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            for (int side = -2; side <= 2; side++) for (int i = 0; i < 2; i++) {
                BlockPos step = new BlockPos(laid.x(), laid.y() - i, laid.z()).relative(d, half + 1 + i).relative(d.getClockWise(), side);
                helper.assertTrue(level.getBlockState(step).is(Blocks.MANGROVE_STAIRS) && level.getBlockState(step.above()).isAir() && level.getBlockState(step.above(2)).isAir(), "Steps down from every gate: " + d + " " + level.getBlockState(step));
            }
            BlockPos edge = new BlockPos(laid.x(), laid.y() - 1, laid.z()).relative(d, half).relative(d.getClockWise(), 10);
            helper.assertTrue(level.getBlockState(edge).is(Blocks.MANGROVE_LOG) || level.getBlockState(edge).is(Blocks.MANGROVE_ROOTS), "Piles under its edge: " + level.getBlockState(edge));
        }
        for (int x = -half - 8; x <= half + 8; x++) for (int z = -half - 8; z <= half + 8; z++) {
            if (Math.max(Math.abs(x), Math.abs(z)) <= half) continue;
            var f = level.getFluidState(new BlockPos(laid.x() + x, land, laid.z() + z));
            if (f.isSource()) wet++; else if (!f.isEmpty()) spilt++;
        }
        helper.assertTrue(wet > 100 && spilt == 0, "Pools lie round it and none runs off: " + wet + ", " + spilt);
        RivalCityWorld.forTestsHide(server, record.id());
        RivalCityWorld.forget(server, record.id());
        biome(level, c, net.minecraft.world.level.biome.Biomes.PLAINS);
        done(helper, at);
    }

    private static void landCity(GameTestHelper helper, int far, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> biome, String land) {
        Place at = place(helper, far);
        MinecraftServer server = at.server();
        ServerLevel level = at.level;
        TownSavedData towns = TownSavedData.get(server);
        UUID town = at.town.id();
        RivalCityData cities = RivalCityData.get(server);
        BlockPos c = at.hall.offset(400, 0, 0);
        int max = RivalCityLayout.maxFootprint() + RivalCityLayout.TAPER + 24; // a city finishes once the ground round it is loaded
        for (int x = (c.getX() - max) >> 4; x <= (c.getX() + max) >> 4; x++)
            for (int z = (c.getZ() - max) >> 4; z <= (c.getZ() + max) >> 4; z++) {
                level.getChunk(x, z);
                ChunkRef ref = new ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(server).ownerAt(ref).ifPresent(o -> Claims.unclaim(server, ref, o));
            }
        biome(level, c, biome);
        var s = RivalCityRules.start(1);
        RivalCity record = new RivalCity(UUID.randomUUID(), "Testholm", UUID.randomUUID(), 0, RivalTrait.MARTIAL, level.dimension().location().toString(),
                c.getX(), RivalCity.UNPLACED, c.getZ(), 1, 1, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        cities.put(record);
        UUID id = record.id();
        helper.assertTrue(RivalCityWorld.lay(level, record) == RivalCityLayout.Site.GOOD, "Laid");
        RivalCity laid = cities.get(id).orElseThrow();
        List<String> own = CityLooks.pieces(level, laid);
        helper.assertTrue(CityLooks.forTestsSaved(server, id) && own.stream().allMatch(p -> TownForms.landOf(p).equals(land)), "A new city is saved in its land's style: " + own.get(0));

        // One from before the style shipped: nothing saved, and it stands in the wood alone.
        CityLooks.forTestsOld(server, id);
        List<String> now = CityLooks.pieces(level, laid);
        helper.assertTrue(now.stream().allMatch(p -> TownForms.landOf(p).isEmpty()), "An older city stands as it was built: " + now.get(0));
        for (int i = 0; i < 40 && RivalCityWorld.builtSize(cities.shown(id)).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        helper.assertTrue(CityLooks.pieces(level, laid).equals(now) && matches(level, laid, now) > 0.97, "and grows by its old plan: " + matches(level, laid, now));
        cities.put(CityStanding.fresh(id, town, 0).withLoyalty(100).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, true, true))));
        CityLooks.dress(level, laid);
        helper.assertTrue(CityLooks.pieces(level, laid).stream().allMatch(p -> TownForms.landOf(p).isEmpty()), "Nothing is rebuilt the first day");
        towns.tickOnlineDay(town);
        helper.assertTrue(CityLooks.dress(level, laid), "The next day one building is");
        now = CityLooks.pieces(level, laid);
        long done = now.stream().filter(p -> TownForms.landOf(p).equals(land)).count();
        helper.assertTrue(done >= 1 && done < now.size() && matches(level, laid, now) > 0.97, "in its land's style: " + done + ", " + matches(level, laid, now) + " " + wrong(level, laid, now));
        for (int i = 0; i < 40; i++) { towns.tickOnlineDay(town); CityLooks.dress(level, laid); }
        now = CityLooks.pieces(level, laid);
        helper.assertTrue(now.stream().allMatch(p -> TownForms.landOf(p).equals(land)) && matches(level, laid, now) > 0.97, "In the end all of it: " + matches(level, laid, now) + " " + wrong(level, laid, now));
        helper.assertTrue(RivalCityWorld.wall(server, laid) == RivalCityLayout.Wall.NONE, "A village has no wall");
        int[] village = cities.shown(id);
        cities.setShown(id, 0, dev.primordia.core.civ.CitySize.TOWN.ordinal() + 1);
        RivalCityLayout.Wall wall = RivalCityWorld.wall(server, laid);
        helper.assertTrue(wall == (land.equals("desert") ? RivalCityLayout.Wall.STONE : RivalCityLayout.Wall.PALISADE), "A siege meets the wall that a town there has: " + wall);
        cities.setShown(id, village[0], village[1]);
        if (land.equals("swamp")) {
            // It was laid on the ground, so it stays there as it grows, whatever its wall is built in now.
            var bigger = RivalCityRules.start(2);
            cities.put(laid.grown(2, bigger.citizens(), bigger.buildings(), bigger.stock()).mustered());
            laid = cities.get(id).orElseThrow();
            for (int i = 0; i < 120 && RivalCityWorld.builtSize(cities.shown(id)).filter(laid.size()::equals).isEmpty(); i++) RivalCityWorld.grow(level, laid);
            helper.assertTrue(laid.size() != dev.primordia.core.civ.CitySize.VILLAGE && RivalCityWorld.builtSize(cities.shown(id)).equals(Optional.of(laid.size())), "It grows: " + laid.size());
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int side : new int[] {0, 10}) {
                BlockPos by = new BlockPos(laid.x(), laid.y(), laid.z()).relative(d, CityBuilder.WALLED_HALF + 1).relative(d.getClockWise(), side);
                helper.assertTrue(level.getBlockState(by).isSolidRender(level, by) && level.getBlockState(by.above()).isAir(), "The land round it is level with its streets: " + d + " " + level.getBlockState(by));
            }
        }
        int[] floating = {0};
        for (int x = -24; x <= 24; x++) for (int z = -24; z <= 24; z++) for (int y = 1; y < 24; y++) {
            BlockPos p = c.atY(laid.y()).offset(x, y, z);
            if (level.getBlockState(p).is(Blocks.SNOW) && level.getBlockState(p.below()).isAir()) floating[0]++;
        }
        helper.assertTrue(floating[0] == 0, "No snow hangs in the air: " + floating[0]);

        RivalCityWorld.forTestsHide(server, id);
        RivalCityWorld.forget(server, id);
        biome(level, c, net.minecraft.world.level.biome.Biomes.PLAINS);
        done(helper, at);
    }

    /** One pass of the citizens' redressing; returns the town's first building. */
    private static TownBuilding.Placed redress(Place at) {
        TownRefits.forTestsTick(at.server());
        return TownSavedData.get(at.server()).buildings(at.town.id()).get(0);
    }

    @GameTest(template = "floor", batch = "town_look_raise", timeoutTicks = 200)
    public static void aHouseIsRaisedOnlyWhenYouAskInACity(GameTestHelper helper) {
        Place at = place(helper, 9800);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 200));
        dev.primordia.neoforge.money.Money.earnFund(helper.getLevel().getServer(), id, 3000, "debug");
        BlockPos plot = at.hall.offset(10, 0, 14);
        WorkOrder o = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot).orElseThrow();
        finish(at, o.id());
        helper.assertTrue(TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.HOUSE) && TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.HOUSE)
                && data.buildings(id).get(0).order().equals(o.id()), "A village raises no House");
        at.people(60);
        at.at(4);
        List<TownBuilding> kinds = List.of(TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.TEMPLE);
        CityPlan.Quarter mine = data.buildings(id).get(0).plot().quarter();
        int n = 0;
        for (CityPlan.Quarter q : CityPlan.Quarter.values())
            if (q != mine) data.addBuilding(id, new TownBuilding.Placed(kinds.get(n++), new CityPlan.Plot(q, 2, 2), UUID.randomUUID(), true));
        long before = data.ledger(id).amount(Resource.MATERIALS);
        helper.assertTrue(TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.HOUSE) && data.buildings(id).get(0).order().equals(o.id())
                && data.ledger(id).amount(Resource.MATERIALS) == before, "The first use only asks");
        helper.assertTrue(TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.HOUSE), "The second raises it");
        helper.assertTrue(before - data.ledger(id).amount(Resource.MATERIALS) == LookTuning.now().raiseHouse(), "for its price");
        var b = data.buildings(id).get(0);
        helper.assertTrue(b.refitting() && !b.order().equals(o.id()) && o.status() == WorkOrder.Status.CANCELLED, "under a new order; the old one is closed as it was");
        finish(at, b.order());
        helper.assertTrue(WorkData.get(at.server()).board().get(data.buildings(id).get(0).order()).orElseThrow().blueprint().contains("/s3"), "Three storeys");
        for (var x : data.buildings(id)) if (x.kind() != TownBuilding.HOUSE) data.removeBuilding(id, x.order());
        done(helper, at);
    }

    /** Uses the blueprint, set to House, on the plot. */
    private static boolean use(Place at, BlockPos plot) {
        return TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.HOUSE);
    }

    @GameTest(template = "floor", batch = "town_building_levels", timeoutTicks = 200)
    public static void aHouseIsRaisedToLevelTwoWithIronAndKeepsItWhenMoved(GameTestHelper helper) {
        Place at = place(helper, 10600);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 200));
        BlockPos plot = at.hall.offset(10, 0, 14);
        WorkOrder o = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot).orElseThrow();
        finish(at, o.id());
        var cost = BuildingLevels.next(TownBuilding.HOUSE, 1).orElseThrow();
        var iron = net.minecraft.world.item.Items.IRON_INGOT;
        helper.assertTrue(use(at, plot) && use(at, plot) && data.buildings(id).get(0).order().equals(o.id()), "Not before the iron age");
        helper.assertFalse(TownRefits.raiseClick(at.leader, at.level, plot, TownBuilding.MARKET), "Another kind's blueprint does nothing to it");
        at.at(cost.town());
        long before = data.ledger(id).amount(Resource.MATERIALS);
        helper.assertTrue(use(at, plot) && use(at, plot) && data.buildings(id).get(0).order().equals(o.id())
                && data.ledger(id).amount(Resource.MATERIALS) == before, "Nor without iron, and nothing is paid");
        at.leader.getInventory().add(new net.minecraft.world.item.ItemStack(iron, cost.items() + 3));
        helper.assertTrue(use(at, plot) && data.buildings(id).get(0).order().equals(o.id()), "The first use only asks");
        helper.assertTrue(use(at, plot), "The second raises it");
        var b = data.buildings(id).get(0);
        helper.assertTrue(b.refitting() && b.level() == 1 && TownEffects.extraCitizens(data.buildings(id)) == 4, "It counts as it was while they work");
        helper.assertTrue(before - data.ledger(id).amount(Resource.MATERIALS) == cost.materials() && at.leader.getInventory().countItem(iron) == 3, "for its price");
        helper.assertTrue(use(at, plot) && use(at, plot) && data.buildings(id).get(0).order().equals(b.order()) && at.leader.getInventory().countItem(iron) == 3, "It is paid for once");
        int lying = items(at);
        finish(at, b.order());
        b = data.buildings(id).get(0);
        WorkOrder now = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.level() == 2 && !b.refitting() && now.blueprint().startsWith(o.blueprint() + "/g2"), "Level 2: " + now.blueprint());
        helper.assertTrue(TownEffects.extraCitizens(data.buildings(id)) == 6, "Room for six");
        int right = 0, all = 0;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(now.blueprint()).orElseThrow(), now.turns())) {
            all++;
            if (Building.matches(at.level, Building.posOf(now, s), s.block())) right++;
        }
        helper.assertTrue(right >= all - 6 && items(at) == lying, "Built as planned: " + right + " of " + all);

        // Another palette keeps the level.
        dev.primordia.neoforge.money.Money.earnFund(helper.getLevel().getServer(), id, 3000, "debug");
        helper.assertTrue(TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.MARTIAL, "cyan")), "Another palette");
        finish(at, redress(at).order());
        b = data.buildings(id).get(0);
        now = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.level() == 2 && now.blueprint().contains("martial") && BuildingLevels.levelOf(now.blueprint()) == 2, "The palette changes, the level stays: " + now.blueprint());

        // Wrecked in a raid it does nothing, and the repair puts back level 2.
        for (BlockPos p : dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(now)) at.level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        TownBuildings.checkIntact(at.server());
        helper.assertTrue(data.buildings(id).get(0).repairing() && TownEffects.extraCitizens(data.buildings(id)) == 0, "Wrecked");
        finish(at, now.id());
        b = data.buildings(id).get(0);
        helper.assertTrue(b.done() && b.level() == 2 && b.order().equals(now.id()) && BuildingLevels.levelOf(now.blueprint()) == 2, "Repaired at level 2: " + now.blueprint());

        // Packed up and placed again, it is what it was, if the town may hold it.
        var blueprint = new net.minecraft.world.item.ItemStack(TownBuildings.TOWN_BLUEPRINT.get());
        helper.assertTrue(TownBuildings.packUp(at.leader, at.level, plot, blueprint) && TownBuildings.packedLevel(blueprint) == 2, "The blueprint carries its level");
        at.at(cost.town() - 1);
        WorkOrder low = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot, true, 0, 2).orElseThrow();
        helper.assertTrue(BuildingLevels.levelOf(low.blueprint()) == 1 && data.buildings(id).get(0).level() == 1, "A town below the iron age holds no level 2");
        TownBuildings.cancel(at.leader, at.level, plot, new net.minecraft.world.item.ItemStack(TownBuildings.TOWN_BLUEPRINT.get()));
        at.at(cost.town());
        WorkOrder again = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot, true, 0, TownBuildings.packedLevel(blueprint)).orElseThrow();
        helper.assertTrue(BuildingLevels.levelOf(again.blueprint()) == 2 && TownEffects.extraCitizens(data.buildings(id)) == 0, "Going up again");
        finish(at, again.id());
        helper.assertTrue(data.buildings(id).get(0).level() == 2 && TownEffects.extraCitizens(data.buildings(id)) == 6, "at level 2");
        done(helper, at);
    }

    /** A House raised before raised Houses had a look of their own is rebuilt by the citizens, for nothing; what a player put in it or beside it stays. */
    @GameTest(template = "floor", batch = "town_building_regrow", timeoutTicks = 200)
    public static void aHouseRaisedLongAgoGrowsIntoItsNewLook(GameTestHelper helper) {
        Place at = place(helper, 21400);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 200));
        BlockPos plot = at.hall.offset(10, 0, 14);
        WorkOrder o = TownBuildings.place(at.leader, at.level, TownBuilding.HOUSE, plot).orElseThrow();
        finish(at, o.id());
        at.at(5);
        var b = data.buildings(id).get(0);
        String old = o.blueprint() + "/l3";
        helper.assertTrue(BuildingLevels.plain(old) && TownRefits.forTestsStart(at.server(), at.town, b, old), "Raised as it once was");
        finish(at, data.buildings(id).get(0).order());
        b = data.buildings(id).get(0);
        WorkOrder was = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.level() == 3 && was.blueprint().equals(old), "Level 3 in the old look: " + was.blueprint());
        BlockPos mine = new BlockPos(was.x(), was.y() + 1, was.z()).above(1);
        at.level.setBlock(mine, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        long before = data.ledger(id).amount(Resource.MATERIALS);
        TownRefits.forTestsTick(at.server());
        b = data.buildings(id).get(0);
        helper.assertTrue(b.refitting() && b.level() == 3 && TownEffects.extraCitizens(data.buildings(id)) == 8 && data.ledger(id).amount(Resource.MATERIALS) == before, "They set to it, for nothing, and it goes on counting");
        finish(at, b.order());
        b = data.buildings(id).get(0);
        WorkOrder now = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.level() == 3 && !b.refitting() && now.blueprint().startsWith(o.blueprint() + "/g3"), "The new look: " + now.blueprint());
        int right = 0, all = 0;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(now.blueprint()).orElseThrow(), now.turns())) {
            all++;
            if (Building.matches(at.level, Building.posOf(now, s), s.block())) right++;
        }
        helper.assertTrue(right >= all - 8, "Built as planned: " + right + " of " + all);
        helper.assertTrue(at.level.getBlockState(mine).is(Blocks.GOLD_BLOCK), "Your block stays");
        TownRefits.forTestsTick(at.server());
        helper.assertTrue(data.buildings(id).get(0).order().equals(now.id()), "Once is enough");
        // The street under its bay window is still laid.
        int street = 0;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(now.blueprint()).orElseThrow(), now.turns())) {
            BlockPos over = Building.posOf(now, s);
            if (Math.max(Math.abs(s.x()), Math.abs(s.z())) <= CityPlan.PLOT / 2) continue;
            helper.assertTrue(s.y() >= 3, "People walk under it: " + s);
            street++;
        }
        helper.assertTrue(street > 10, "It hangs over the street");
        done(helper, at);
    }

    /** At level 5 a town's Hall has its towers and its square its fountains, over what stood there before. */
    @GameTest(template = "floor", batch = "town_look_towers", timeoutTicks = 400)
    public static void theHallGetsItsTowersAsTheTownRises(GameTestHelper helper) {
        Place at = place(helper, 22600);
        CityKit kit = TownForms.kit(TownBuildings.palette(at.server(), at.town, at.level, at.hall));
        TownDressLayer.finish(at.server(), at.town);
        helper.assertTrue(share(at, kit, CitySize.VILLAGE) > 0.95, "A village's Hall: " + share(at, kit, CitySize.VILLAGE));
        BlockPos mine = at.hall.offset(-6, 0, -5);
        at.level.setBlock(mine, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        Town high = at.at(5);
        TownDressLayer.finish(at.server(), high);
        helper.assertTrue(share(at, kit, CitySize.VILLAGE) > 0.95 && TownDressLayer.hallStands(at.server(), high), "Its towers stand: " + share(at, kit, CitySize.VILLAGE));
        helper.assertTrue(at.state(5, 1, -5).is(Blocks.WATER) && at.state(6, 3, -5).is(Blocks.SEA_LANTERN), "A fountain plays on the square");
        helper.assertTrue(at.level.getBlockState(mine).is(Blocks.GOLD_BLOCK) && !at.state(-5, 1, -5).is(Blocks.WATER), "but not where you built");
        BlockPos water = at.hall.offset(5, 0, -5), rim = at.hall.offset(4, 0, -5);
        helper.assertTrue(TownDressLayer.dressing(at.level, rim, at.level.getBlockState(rim)) && TownDressLayer.dressing(at.level, water, at.level.getBlockState(water)), "Its blocks drop nothing");
        done(helper, at);
    }

    /** From the planner a building is moved, turned, raised and taken down, and one that can't go where it is sent stays as it was. */
    @GameTest(template = "floor", batch = "town_planner_changes", timeoutTicks = 200)
    public static void aBuildingIsChangedFromThePlanner(GameTestHelper helper) {
        Place at = place(helper, 14600);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 400));
        at.level.setBlock(at.hall, dev.primordia.neoforge.Primordia.TOWN_HALL.get().defaultBlockState(), 2);
        ((dev.primordia.neoforge.civ.TownHallBlockEntity) at.level.getBlockEntity(at.hall)).setTown(id);
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        act(at, "place", "house SOUTH_EAST 1 1");
        WorkOrder o = WorkData.get(at.server()).board().get(data.buildings(id).get(0).order()).orElseThrow();
        helper.assertTrue(o.y() == at.hall.getY(), "It goes on the ground, not into it: " + o.y() + " at " + at.hall.getY());
        act(at, "change", "move SOUTH_EAST 1 1 SOUTH_WEST 1 1");
        helper.assertTrue(data.buildings(id).get(0).order().equals(o.id()), "One still going up isn't moved");
        finish(at, o.id());
        helper.assertTrue(data.buildings(id).get(0).done(), "The House stands");
        long stock = data.ledger(id).amount(Resource.MATERIALS);

        // A chest in the way, a plot past the edge, somebody who isn't of the town: nothing is touched.
        CityPlan.Plot to = new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 1, 1);
        BlockPos chest = at.hall.offset(to.minX() + CityPlan.PLOT / 2, 0, to.minZ() + CityPlan.PLOT / 2 + 1);
        at.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        act(at, "change", "move SOUTH_EAST 1 1 SOUTH_WEST 1 1");
        at.level.removeBlock(chest, false);
        act(at, "change", "move SOUTH_EAST 1 1 SOUTH_WEST 5 5");
        act(at, "change", "move SOUTH_EAST 1 1 SOUTH_EAST 1 1");
        act(at, "change", "move SOUTH_EAST 1 1 NOWHERE 1 1");
        helper.assertTrue(data.buildings(id).size() == 1 && data.buildings(id).get(0).order().equals(o.id()) && data.buildings(id).get(0).done() && stands(at, o) > 0.97, "It stays as it was: " + stands(at, o));

        act(at, "change", "move SOUTH_EAST 1 1 SOUTH_WEST 1 1");
        var b = data.buildings(id).get(0);
        helper.assertTrue(data.buildings(id).size() == 1 && !b.done() && b.plot().equals(to) && stands(at, o) < 0.3, "Moved: " + b + ", " + stands(at, o));
        helper.assertTrue(TownEffects.extraCitizens(data.buildings(id)) == 0, "It counts for nothing on the way");
        finish(at, b.order());
        WorkOrder moved = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(data.buildings(id).get(0).done() && stands(at, moved) > 0.97, "It stands on its new plot: " + stands(at, moved));

        act(at, "change", "turn SOUTH_WEST 1 1");
        b = data.buildings(id).get(0);
        WorkOrder turned = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(!b.order().equals(moved.id()) && b.plot().equals(to) && turned.blueprint().equals(moved.blueprint()) && (turned.turns() - moved.turns() & 3) == 1, "A quarter turn: " + moved.turns() + " to " + turned.turns());
        finish(at, b.order());
        helper.assertTrue(stands(at, turned) > 0.97 && data.ledger(id).amount(Resource.MATERIALS) == stock, "Both are free");

        var cost = BuildingLevels.next(TownBuilding.HOUSE, 1).orElseThrow();
        at.at(cost.town());
        act(at, "change", "raise SOUTH_WEST 1 1");
        helper.assertTrue(data.buildings(id).get(0).order().equals(b.order()), "Not raised without iron");
        at.leader.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, cost.items()));
        act(at, "change", "raise SOUTH_WEST 1 1");
        b = data.buildings(id).get(0);
        helper.assertTrue(b.refitting() && data.ledger(id).amount(Resource.MATERIALS) == stock - cost.materials(), "Raised in one click, for its price");
        act(at, "change", "down SOUTH_WEST 1 1");
        helper.assertTrue(data.buildings(id).size() == 1, "Not taken down while they work on it");
        finish(at, b.order());
        b = data.buildings(id).get(0);
        WorkOrder raised = WorkData.get(at.server()).board().get(b.order()).orElseThrow();
        helper.assertTrue(b.level() == 2 && (raised.turns() - turned.turns() & 3) == 0, "Level 2, still turned");
        act(at, "change", "move SOUTH_WEST 1 1 SOUTH_EAST 1 1");
        b = data.buildings(id).get(0);
        finish(at, b.order());
        helper.assertTrue(data.buildings(id).get(0).level() == 2, "It keeps its level when it moves");

        stock = data.ledger(id).amount(Resource.MATERIALS);
        int[] back = dev.primordia.neoforge.civ.SellBack.worth(TownBuilding.HOUSE, 2, dev.primordia.neoforge.civ.SellBack.difficulty(at.server()));
        act(at, "change", "down SOUTH_EAST 1 1");
        helper.assertTrue(data.buildings(id).isEmpty() && data.ledger(id).amount(Resource.MATERIALS) == stock + back[0], "Taken down, and paid for: " + back[0]);
        at.level.removeBlock(at.hall, false);
        done(helper, at);
    }

    /** A draft costs nothing; its queue pays for each building when it starts, in order, and waits when the stockpile is short. */
    @GameTest(template = "floor", batch = "town_draft", timeoutTicks = 200)
    public static void aDraftIsBuiltInOrderAsThePriceComesIn(GameTestHelper helper) {
        Place at = place(helper, 14200);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.level.setBlock(at.hall, dev.primordia.neoforge.Primordia.TOWN_HALL.get().defaultBlockState(), 2);
        ((dev.primordia.neoforge.civ.TownHallBlockEntity) at.level.getBlockEntity(at.hall)).setTown(id);
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        int house = TownBuilding.HOUSE.materials;
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 2 * house));
        long stock = data.ledger(id).amount(Resource.MATERIALS);
        data.putLedger(id, data.ledger(id).spend(java.util.Map.of(Resource.MATERIALS, stock - house)));
        act(at, "draft", "add garden SOUTH_EAST 3 3");
        act(at, "draft", "add house SOUTH_EAST 1 1");
        act(at, "draft", "add house SOUTH_WEST 1 1");
        act(at, "draft", "add house SOUTH_WEST 1 1");
        act(at, "draft", "add house NOWHERE 1 1");
        act(at, "draft", "add house");
        act(at, "draft", "up SOUTH_WEST 1 1");
        var draft = dev.primordia.neoforge.civ.TownDrafts.of(at.server(), id);
        helper.assertTrue(draft.entries().size() == 3 && draft.entries().get(0).kind() == TownBuilding.HOUSE && data.buildings(id).isEmpty()
                && data.ledger(id).amount(Resource.MATERIALS) == house, "Three pencilled in, for nothing: " + draft);
        act(at, "draft", "start");
        var b = data.buildings(id);
        helper.assertTrue(b.size() == 1 && b.get(0).plot().equals(new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1)) && data.ledger(id).amount(Resource.MATERIALS) == 0, "The first is paid for and started: " + b);
        helper.assertTrue(WorkData.get(at.server()).board().get(b.get(0).order()).orElseThrow().y() == at.hall.getY(), "on the ground");
        dev.primordia.neoforge.civ.TownDrafts.tick(at.server());
        var own = Planner.screen(at.leader, data.get(id).orElseThrow(), at.hall, "", null).getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(data.buildings(id).size() == 1 && own.getBoolean("Drafting") && own.getString("Waits").contains("" + house), "The second waits, and the planner says for what: " + own.getString("Waits"));
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, house));
        act(at, "draft", "pause");
        dev.primordia.neoforge.civ.TownDrafts.tick(at.server());
        helper.assertTrue(data.buildings(id).size() == 1, "Paused, it starts nothing");
        act(at, "draft", "start");
        dev.primordia.neoforge.civ.TownDrafts.tick(at.server());
        draft = dev.primordia.neoforge.civ.TownDrafts.of(at.server(), id);
        helper.assertTrue(data.buildings(id).size() == 2 && draft.entries().size() == 1 && draft.building(), "Then the second; the Garden waits for the town to grow: " + draft);
        act(at, "draft", "clear");
        helper.assertTrue(dev.primordia.neoforge.civ.TownDrafts.of(at.server(), id).equals(dev.primordia.core.civ.TownDraft.NONE), "Rubbed out");
        at.level.removeBlock(at.hall, false);
        done(helper, at);
    }

    /** With all the work they can take, the planner says the builders are busy, not that something is in the way. */
    @GameTest(template = "floor", batch = "town_planner_busy", timeoutTicks = 200)
    public static void thePlannerSaysTheBuildersAreBusy(GameTestHelper helper) {
        Place at = place(helper, 15000);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 1000));
        var board = WorkData.get(at.server()).board();
        for (int i = 0; i < dev.primordia.core.work.JobRules.ORDERS_PER_OWNER; i++)
            helper.assertTrue(board.add(new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.settlement(id), "none", at.town.hall().dim(),
                    at.hall.getX() + 40 + 8 * i, at.hall.getY(), at.hall.getZ() + 40, 0, true), 3).isEmpty(), "Work " + i);
        String says = Planner.build(at.leader, data.get(id).orElseThrow(), TownBuilding.HOUSE, new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 1, 1)).getString();
        helper.assertTrue(data.buildings(id).isEmpty() && says.equals(dev.primordia.neoforge.util.Notify.text("civ.planner.builders_full", dev.primordia.core.work.JobRules.ORDERS_PER_OWNER).getString()), "Said: " + says);
        board.open(dev.primordia.core.ownership.Owner.settlement(id)).forEach(dev.primordia.core.work.WorkOrder::retire);
        done(helper, at);
    }

    /** Citizens fill a painted ward one building after the other, keep the reserve, and leave alone what a player placed or took away. */
    @GameTest(template = "floor", batch = "town_wards", timeoutTicks = 200)
    public static void citizensFillAPaintedWard(GameTestHelper helper) {
        Place at = place(helper, 15000);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.level.setBlock(at.hall, dev.primordia.neoforge.Primordia.TOWN_HALL.get().defaultBlockState(), 2);
        ((dev.primordia.neoforge.civ.TownHallBlockEntity) at.level.getBlockEntity(at.hall)).setTown(id);
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        at.at(2);
        at.people(24);
        for (CityPlan.Quarter q : List.of(CityPlan.Quarter.NORTH_EAST, CityPlan.Quarter.NORTH_WEST, CityPlan.Quarter.SOUTH_WEST))
            data.addBuilding(id, new TownBuilding.Placed(TownBuilding.HOUSE, new CityPlan.Plot(q, 1, 1), UUID.randomUUID(), true));
        helper.assertTrue(Towns.size(at.server(), data.get(id).orElseThrow()) == CitySize.TOWN, "A town");
        int house = TownBuilding.HOUSE.materials, before = data.buildings(id).size();
        data.putLedger(id, data.ledger(id).receive(Resource.MATERIALS, 1000));
        java.util.function.LongConsumer stock = n -> data.putLedger(id, data.ledger(id).spend(java.util.Map.of(Resource.MATERIALS, data.ledger(id).amount(Resource.MATERIALS))).receive(Resource.MATERIALS, (int) n));
        Runnable tick = () -> dev.primordia.neoforge.civ.TownWards.tick(at.server());

        act(at, "ward", "paint homes mine SOUTH_EAST 3 1");
        act(at, "ward", "paint homes fill SOUTH_EAST 1 1");
        act(at, "ward", "paint homes");
        act(at, "ward", "paint homes fill NOWHERE 2 0");
        var wards = dev.primordia.neoforge.civ.TownWards.of(at.server(), id);
        helper.assertTrue(wards.wards().size() == 1 && wards.wards().containsKey(new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 0)), "One ward painted: " + wards);
        stock.accept(1000);
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before, "Theirs to fill only when told");
        act(at, "ward", "paint homes fill SOUTH_EAST 2 0");
        act(at, "ward", "reserve 150");
        stock.accept(150 + house - 1);
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before, "They keep the reserve");
        stock.accept(150 + house);
        tick.run();
        var b = data.buildings(id);
        helper.assertTrue(b.size() == before + 1 && b.get(before).kind() == TownBuilding.HOUSE && wards.at(b.get(before).plot()).isPresent()
                && data.ledger(id).amount(Resource.MATERIALS) == 150, "The first House, for its price: " + b);
        var own = Planner.screen(at.leader, data.get(id).orElseThrow(), at.hall, "", null).getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(own.getList("Wards", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getBoolean("Fill") && own.getInt("Reserve") == 150 && own.getInt("Citizens") >= 24, "The planner is told");

        stock.accept(1000);
        tick.run();
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before + 2, "Two at once at most");
        for (var x : data.buildings(id)) if (!x.done()) finish(at, x.order());
        act(at, "draft", "add statue SOUTH_EAST 3 1");
        tick.run();
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before + 3, "A pencilled plot is left free: " + data.buildings(id));
        act(at, "change", "down SOUTH_EAST 2 0");
        tick.run();
        wards = dev.primordia.neoforge.civ.TownWards.of(at.server(), id);
        helper.assertTrue(data.buildings(id).size() == before + 2 && !wards.at(new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 0)).orElseThrow().fill(), "They don't put back what was taken down");

        act(at, "ward", "paint homes fill SOUTH_EAST 0 2");
        act(at, "ward", "paint homes fill SOUTH_WEST 2 2");
        for (int x = 0; x < 2; x++) for (int z = 2; z < 4; z++) {
            var p = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, x, z);
            for (int dx = 0; dx < CityPlan.PLOT; dx++) at.level.setBlock(at.hall.offset(p.minX() + dx, 0, p.minZ() + CityPlan.PLOT / 2), Blocks.CHEST.defaultBlockState(), 2);
        }
        int now = data.buildings(id).size();
        for (var x : data.buildings(id)) if (!x.done()) finish(at, x.order());
        tick.run();
        b = data.buildings(id);
        helper.assertTrue(b.size() == now + 1 && b.get(now).plot().quarter() == CityPlan.Quarter.SOUTH_WEST, "A ward full of chests holds up no other: " + b);
        own = Planner.screen(at.leader, data.get(id).orElseThrow(), at.hall, "", null).getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(own.getList("Wards", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().anyMatch(x -> !((net.minecraft.nbt.CompoundTag) x).getString("Waits").isEmpty()), "And the planner says what is wrong there");
        act(at, "ward", "clear SOUTH_WEST 2 2");
        act(at, "ward", "clear SOUTH_EAST 0 2");
        act(at, "ward", "clear SOUTH_EAST 3 0");
        helper.assertTrue(dev.primordia.neoforge.civ.TownWards.of(at.server(), id).wards().isEmpty(), "Cleared");
        at.level.removeBlock(at.hall, false);
        done(helper, at);
    }

    /** A Workshop's pad reaches into a planted ward: nobody plants there again, and the builders clear the field, its water and a garden. Nor is a ward planted that somebody builds in. */
    @GameTest(template = "floor", batch = "town_pads", timeoutTicks = 200)
    public static void farmersLeaveAPadAndItsBuildersClearTheField(GameTestHelper helper) {
        Place at = place(helper, 21000);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.people(24);
        for (CityPlan.Quarter q : List.of(CityPlan.Quarter.NORTH_EAST, CityPlan.Quarter.NORTH_WEST, CityPlan.Quarter.SOUTH_WEST))
            data.addBuilding(id, new TownBuilding.Placed(TownBuilding.HOUSE, new CityPlan.Plot(q, 1, 1), UUID.randomUUID(), true));
        int side = 2 * CityPlan.PLOT;
        for (var look : dev.primordia.core.civ.TownGardens.Look.values()) {
            int lvl = look == dev.primordia.core.civ.TownGardens.Look.FIELD ? 2 : 3;
            at.at(lvl);
            Town t = data.get(id).orElseThrow();
            for (int i = 0; i < 20 && dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE) > 0; i++);
            var key = dev.primordia.core.civ.TownGardens.nearest(4).stream()
                    .filter(k -> dev.primordia.core.civ.TownGardens.look(k, lvl) == look).findFirst().orElseThrow();
            BlockPos corner = at.hall.offset(key.wardMin()[0], -1, key.wardMin()[1]), shop = corner.offset(6, 0, 1); // set a block into the ground
            for (int up = 0; up < 6; up++) at.level.setBlock(shop.above(up), Blocks.AIR.defaultBlockState(), 2);
            at.level.setBlock(shop, dev.primordia.neoforge.civ.vehicle.Vehicles.WORKSHOP.get().defaultBlockState().setValue(dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock.FACING, net.minecraft.core.Direction.SOUTH), 2);
            var pad = dev.primordia.neoforge.civ.vehicle.Pads.of(at.level, shop);
            BlockPos bare = corner.offset(side - 2, 0, side - 3);
            if (lvl == 2) helper.assertTrue(at.level.getBlockState(bare).is(Blocks.FARMLAND), "A field was there");
            at.level.setBlock(bare.above(), Blocks.AIR.defaultBlockState(), 2);
            at.level.setBlock(bare, Blocks.DIRT.defaultBlockState(), 2);
            dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE);
            helper.assertTrue(at.level.getBlockState(bare).is(Blocks.DIRT) && at.level.getBlockState(bare.above()).isAir(), "They leave the ward to the builders: " + look);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Pads.forTestsClear(at.level, shop, t), "The builders clear it all: " + look);
            dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE);
            var lies = dev.primordia.neoforge.civ.vehicle.Pads.survey(at.level, pad);
            helper.assertTrue(lies.clear(), look + ", in the way: " + lies.inTheWay().stream().map(b -> b + " " + at.level.getBlockState(b)).toList() + ", holes " + lies.holes());
            for (var c : pad.columns()) helper.assertTrue(at.level.getFluidState(new BlockPos(c.x(), shop.getY(), c.z())).isEmpty(), "And no water runs in: " + c);
            at.level.setBlock(shop, Blocks.AIR.defaultBlockState(), 2);
            if (lvl > 2) continue;

            // The field comes back once the Workshop is gone, but not where somebody's own building goes up.
            for (var c : pad.columns()) at.level.setBlock(new BlockPos(c.x(), shop.getY(), c.z()), Blocks.DIRT.defaultBlockState(), 2);
            var order = new dev.primordia.core.work.WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(at.leader.getUUID()), dev.primordia.neoforge.work.Blueprints.ids().get(0),
                    at.level.dimension().location().toString(), bare.getX() - 4, bare.getY() + 1, bare.getZ() - 4, 0, true);
            var board = dev.primordia.neoforge.work.WorkData.get(at.server()).board();
            board.restore(order);
            dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE);
            boolean left = at.level.getBlockState(bare).is(Blocks.DIRT);
            order.cancel();
            dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE);
            helper.assertTrue(left, "Nor do they plant where somebody builds");
            helper.assertTrue(at.level.getBlockState(bare).is(Blocks.FARMLAND), "And they come back when that is over");
        }
        done(helper, at);
    }

    /** From town level 3 the citizens start homes in an empty ward nobody painted, out of plenty only, until told not to; other wards become gardens a building clears. */
    @GameTest(template = "floor", batch = "town_wards", timeoutTicks = 200)
    public static void citizensChooseAnEmptyWardForHomes(GameTestHelper helper) {
        Place at = place(helper, 17000);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.level.setBlock(at.hall, dev.primordia.neoforge.Primordia.TOWN_HALL.get().defaultBlockState(), 2);
        ((dev.primordia.neoforge.civ.TownHallBlockEntity) at.level.getBlockEntity(at.hall)).setTown(id);
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        at.at(2);
        at.people(24);
        for (CityPlan.Quarter q : List.of(CityPlan.Quarter.NORTH_EAST, CityPlan.Quarter.NORTH_WEST, CityPlan.Quarter.SOUTH_WEST))
            data.addBuilding(id, new TownBuilding.Placed(TownBuilding.HOUSE, new CityPlan.Plot(q, 1, 1), UUID.randomUUID(), true));
        int house = TownBuilding.HOUSE.materials, before = data.buildings(id).size();
        java.util.function.IntConsumer stock = n -> data.putLedger(id, data.ledger(id).spend(java.util.Map.of(Resource.MATERIALS, data.ledger(id).amount(Resource.MATERIALS))).receive(Resource.MATERIALS, n));
        Runnable tick = () -> dev.primordia.neoforge.civ.TownWards.tick(at.server());
        stock.accept(900);
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before, "Not in a town of level 2");
        at.at(3);
        dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), data.get(id).orElseThrow(), Integer.MAX_VALUE); // a field where the House goes
        stock.accept(500 + house - 1);
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before, "Only out of plenty");
        act(at, "ward", "own off");
        stock.accept(900);
        tick.run();
        helper.assertTrue(data.buildings(id).size() == before, "Not when told not to");
        act(at, "ward", "own on");
        tick.run();
        var b = data.buildings(id);
        var wards = dev.primordia.neoforge.civ.TownWards.of(at.server(), id);
        helper.assertTrue(b.size() == before + 1 && b.get(before).kind() == TownBuilding.HOUSE && data.ledger(id).amount(Resource.MATERIALS) == 900 - house, "A House, for its price: " + b);
        var ward = b.get(before).plot();
        helper.assertTrue(wards.at(ward).equals(java.util.Optional.of(new dev.primordia.core.civ.WardPlan.Ward(dev.primordia.core.civ.WardPlan.Purpose.HOMES, true))), "They painted it: " + wards);
        act(at, "ward", "clear " + ward.quarter() + " " + ward.ex() + " " + ward.ez());
        dev.primordia.neoforge.civ.TownWards.set(at.server(), id, dev.primordia.neoforge.civ.TownWards.of(at.server(), id).own(false));
        for (var x : data.buildings(id)) if (!x.done()) finish(at, x.order());
        act(at, "ward", "own on");
        act(at, "change", "down " + ward.quarter() + " " + ward.ex() + " " + ward.ez());
        helper.assertTrue(dev.primordia.neoforge.civ.TownWards.of(at.server(), id).at(ward).filter(w -> !w.fill()).isPresent(), "What was taken down there isn't put back");

        // A garden: laid once, on a field too, and no building minds it.
        Town t = data.get(id).orElseThrow();
        for (int i = 0; i < 20 && dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE) > 0; i++);
        helper.assertTrue(dev.primordia.neoforge.civ.TownGardenLayer.plantFor(at.server(), t, Integer.MAX_VALUE) == 0, "Laid once");
        var seen = java.util.EnumSet.noneOf(dev.primordia.core.civ.TownGardens.Look.class);
        for (var k : dev.primordia.core.civ.TownGardens.nearest(4)) {
            var look = dev.primordia.core.civ.TownGardens.look(k, 3);
            var plots = k.ward().orElseThrow();
            if (look == dev.primordia.core.civ.TownGardens.Look.FIELD || data.buildings(id).stream().anyMatch(x -> plots.contains(x.plot()))) continue;
            int trunks = 0, wrong = 0;
            for (var p : dev.primordia.core.civ.TownGardens.pieces(plots, look)) for (var s : p.spots()) {
                BlockState is = at.level.getBlockState(at.hall.offset(p.x() + s.dx(), s.dy() - 1, p.z() + s.dz()));
                if (!dev.primordia.core.civ.TownWall.id(s.block()).equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(is.getBlock()).toString())) wrong++;
                if (is.is(net.minecraft.tags.BlockTags.LOGS)) trunks++;
                else if (!dev.primordia.neoforge.tribe.TribeHuts.clearable(is)) helper.fail(look + " has something in a builder's way: " + is);
            }
            helper.assertTrue(wrong == 0 && trunks > 0, look + " stands as drawn: " + wrong + " wrong");
            stock.accept(900);
            if (seen.add(look)) act(at, "ward", "paint homes fill " + k.quarter() + " " + k.ex() + " " + k.ez());
        }
        helper.assertTrue(seen.size() == 3, "All three: " + seen);
        int now = data.buildings(id).size();
        for (int i = 0; i < 3; i++) {
            tick.run();
            for (var x : data.buildings(id)) if (!x.done()) finish(at, x.order());
        }
        helper.assertTrue(data.buildings(id).size() == now + 3, "Houses go up in a garden: " + data.buildings(id));
        at.level.removeBlock(at.hall, false);
        done(helper, at);
    }

    /** A complete ward gets its name and sign once, helps the town by its purpose, and loses its sign when it becomes something else. */
    @GameTest(template = "floor", batch = "town_wards", timeoutTicks = 200)
    public static void aCompleteWardHelpsTheTown(GameTestHelper helper) {
        Place at = place(helper, 16000);
        TownSavedData data = TownSavedData.get(at.server());
        UUID id = at.town.id();
        at.level.setBlock(at.hall, dev.primordia.neoforge.Primordia.TOWN_HALL.get().defaultBlockState(), 2);
        ((dev.primordia.neoforge.civ.TownHallBlockEntity) at.level.getBlockEntity(at.hall)).setTown(id);
        at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5);
        at.at(2);
        at.people(24);
        long was = at.server().overworld().getDayTime();
        try {
            var arms = new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 2, 0);
            var fun = new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 2, 0);
            act(at, "ward", "paint arms mine SOUTH_EAST 2 0");
            act(at, "ward", "paint leisure mine SOUTH_WEST 2 0");
            at.server().overworld().setDayTime((was / 24_000 + 1) * 24_000 + 1_000);
            dev.primordia.neoforge.civ.TownWards.tick(at.server());
            helper.assertFalse(dev.primordia.neoforge.civ.TownWards.of(at.server(), id).at(arms).orElseThrow().named(), "Nothing stands there yet");
            data.addBuilding(id, new TownBuilding.Placed(TownBuilding.BARRACKS, arms, UUID.randomUUID(), true, true));
            data.addBuilding(id, new TownBuilding.Placed(TownBuilding.PLAYHOUSE, fun, UUID.randomUUID(), true, true));
            dev.primordia.neoforge.civ.TownWards.tick(at.server());
            helper.assertTrue(dev.primordia.neoforge.civ.TownWards.of(at.server(), id).at(arms).orElseThrow().named(), "It has its name");
            helper.assertTrue(dev.primordia.neoforge.civ.war.GuardPosts.cap(at.server(), at.town) == 4 + dev.primordia.core.civ.WardPlan.POSTS, "And two more Guard Posts");
            helper.assertTrue(signs(at, arms) == 1 && signs(at, fun) == 1, "A sign by each front: " + signs(at, arms) + ", " + signs(at, fun));
            act(at, "ward", "paint arms fill SOUTH_EAST 2 0");
            helper.assertTrue(dev.primordia.neoforge.civ.TownWards.of(at.server(), id).at(arms).orElseThrow().named() && signs(at, arms) == 1, "The same ward in other hands keeps it");

            // The show: from dusk for a minute, and nothing is left lying at its end.
            long dusk = (was / 24_000 + 1) * 24_000 + dev.primordia.core.job.DayRoutine.DUSK_FROM;
            at.leader.moveTo(at.hall.getX() + fun.wardMin()[0] + 14.5, at.hall.getY() + 1, at.hall.getZ() + fun.wardMin()[1] + 7.5);
            at.server().overworld().setDayTime(dusk + 20);
            dev.primordia.neoforge.civ.TownWards.tick(at.server());
            at.server().overworld().setDayTime(dusk + dev.primordia.neoforge.civ.WardLife.SHOW_TICKS);
            dev.primordia.neoforge.civ.TownWards.tick(at.server());
            dev.primordia.neoforge.civ.TownWards.tick(at.server());
            helper.assertTrue(cheer(at) == 0, "Its thanks are only to be seen: " + cheer(at));

            at.leader.moveTo(at.hall.getX() + 0.5, at.hall.getY() + 5, at.hall.getZ() + 0.5); // the planner is used at the Hall
            act(at, "ward", "paint craft mine SOUTH_EAST 2 0");
            int posts = dev.primordia.neoforge.civ.war.GuardPosts.cap(at.server(), at.town);
            helper.assertTrue(signs(at, arms) == 0 && posts == 4, "Another purpose, and the sign and the help are gone: " + signs(at, arms) + " signs, " + posts + " posts");
            act(at, "ward", "clear SOUTH_WEST 2 0");
            helper.assertTrue(signs(at, fun) == 0, "Cleared, the sign goes");
        } finally {
            at.server().overworld().setDayTime(was);
            at.level.removeBlock(at.hall, false);
        }
        done(helper, at);
    }

    private static int cheer(Place at) {
        return at.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at.hall).inflate(40),
                e -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getPath().equals("cheer")).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static int signs(Place at, CityPlan.Plot ward) {
        int[] min = ward.wardMin();
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.hall.offset(min[0] - 1, -3, min[1] - 1), at.hall.offset(min[0] + 14, 5, min[1] + 14)))
            if (at.level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.SignBlockEntity) n++;
        return n;
    }

    private static void act(Place at, String act, String arg) {
        Planner.act(at.leader, at.hall, "", act, arg);
    }

    /** How much of an order's building stands, 0 to 1. */
    private static double stands(Place at, WorkOrder o) {
        int right = 0, all = 0;
        for (Blueprint.Placement s : Building.steps(Blueprints.get(o.blueprint()).orElseThrow(), o.turns())) {
            if (s.isAir()) continue;
            all++;
            if (Building.matches(at.level, Building.posOf(o, s), s.block())) right++;
        }
        return right / (double) all;
    }

    /** A Watchtower at level 3 shoots 40 blocks: its arrows get there, and hurt as much as at level 1. */
    @GameTest(template = "floor", batch = "town_tower_range", timeoutTicks = 200)
    public static void aRaisedWatchtowerHitsWhatItSees(GameTestHelper helper) {
        Place at = place(helper, 11000);
        BlockPos foot = at.hall.offset(-20, 0, 25), top = foot.above(8);
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = foot.getX() - 16 >> 4; x <= foot.getX() + 56 >> 4; x++)
                for (int z = foot.getZ() - 16 >> 4; z <= foot.getZ() + 16 >> 4; z++) at.level.setChunkForced(x, z, on);
        };
        hold.accept(true);
        at.level.setBlock(top.below(), Blocks.STONE.defaultBlockState(), 2);
        var tower = new dev.primordia.neoforge.tribe.HutLife.Place(foot, foot, top, 2.5, List.of(), 3);
        int range = TownEffects.towerRange(3);
        var husk = net.minecraft.world.entity.EntityType.HUSK.create(at.level);
        husk.moveTo(foot.getX() + 0.5 + range - 2, foot.getY(), foot.getZ() + 0.5);
        husk.setNoAi(true);
        husk.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        husk.setHealth(200);
        helper.runAtTickTime(3, () -> at.level.addFreshEntity(husk));
        helper.runAtTickTime(10, () -> helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.shootFrom(at.level, tower, TownEffects.towerRange(1), 5).isEmpty(), "Too far for level 1"));
        for (int i = 0; i < 6; i++)
            helper.runAtTickTime(12 + i * 15, () -> helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.shootFrom(at.level, tower, range, 5).isPresent(), "It shoots"));
        helper.runAtTickTime(130, () -> {
            float hurt = 200 - husk.getHealth();
            helper.assertTrue(hurt >= 8 && hurt <= 36, "Most arrows hit, about 5 each: " + hurt);
            husk.discard();
            hold.accept(false);
            done(helper, at);
        });
    }

    @GameTest(template = "floor", batch = "town_look_adopt", timeoutTicks = 200)
    public static void aHeldCityFliesYourColourAndTakesYourLookADayAtATime(GameTestHelper helper) {
        Place at = place(helper, 22000); // its city stands 400 further on, on ground no other test builds on
        MinecraftServer server = at.server();
        ServerLevel level = at.level;
        TownSavedData towns = TownSavedData.get(server);
        UUID town = at.town.id();
        RivalCityData cities = RivalCityData.get(server);
        BlockPos c = at.hall.offset(400, 0, 0);
        int max = RivalCityLayout.maxFootprint() + RivalCityLayout.WIDE_BANK + 1; // its bank is laid too before it stands
        for (int x = (c.getX() - max) >> 4; x <= (c.getX() + max) >> 4; x++)
            for (int z = (c.getZ() - max) >> 4; z <= (c.getZ() + max) >> 4; z++) {
                level.getChunk(x, z);
                ChunkRef ref = new ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(server).ownerAt(ref).ifPresent(o -> Claims.unclaim(server, ref, o));
            }
        var s = RivalCityRules.start(1);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        RivalCity record = new RivalCity(UUID.randomUUID(), "Testholm", body.id(), 0, RivalTrait.MARTIAL, level.dimension().location().toString(),
                c.getX(), RivalCity.UNPLACED, c.getZ(), 1, 1, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        cities.put(record);
        UUID id = record.id();
        helper.assertTrue(RivalCityWorld.lay(level, record) == RivalCityLayout.Site.GOOD, "Laid");
        RivalCity laid = cities.get(id).orElseThrow();
        for (int i = 0; i < 40 && RivalCityWorld.builtSize(cities.shown(id)).isEmpty(); i++) RivalCityWorld.grow(level, laid);
        List<String> own = CityLooks.pieces(level, laid);
        helper.assertTrue(own.equals(CityDress.whole(CityLooks.own(level, laid))), "It stands in its own look");
        helper.assertFalse(CityLooks.dress(level, laid), "Nobody holds it: nothing changes");

        TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.HEARTH, "cyan"));
        dev.primordia.neoforge.money.Money.earnFund(server, town, 5000, "debug");
        helper.assertTrue(TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.DEVOUT, "cyan")), "The town's palette");
        cities.put(CityStanding.fresh(id, town, 0).withLoyalty(100).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, true, true))));
        // A player's block in place of one of its own is left alone.
        CityGrid.Lot lot = CityGrid.LOTS.get(0);
        BlockPos mine = new BlockPos(laid.x() + lot.x0(), laid.y() + 2, laid.z() + lot.z0());
        level.setBlock(mine, Blocks.DIAMOND_BLOCK.defaultBlockState(), 2);
        helper.assertTrue(CityLooks.dress(level, laid), "It changes at once");
        List<String> now = CityLooks.pieces(level, laid);
        helper.assertTrue(now.stream().allMatch(p -> TownForms.look(p) == CityKit.Look.MARTIAL && "cyan".equals(TownForms.colourOf(p))), "to your colour, in its own look: " + now.get(0));
        helper.assertTrue(matches(level, laid, now) > 0.97, "and so it stands: " + matches(level, laid, now));
        helper.assertFalse(CityLooks.dress(level, laid), "No building the same day");
        towns.tickOnlineDay(town);
        helper.assertTrue(CityLooks.dress(level, laid), "The next day its citizens rebuild one");
        now = CityLooks.pieces(level, laid);
        helper.assertTrue(now.stream().filter(p -> TownForms.look(p) == CityKit.Look.DEVOUT).count() >= 1 && TownForms.look(now.get(CityDress.HALL)) == CityKit.Look.MARTIAL, "one building, not the Hall yet");
        helper.assertTrue(matches(level, laid, now) > 0.97, "and it stands so: " + matches(level, laid, now) + " " + wrong(level, laid, now));
        helper.assertTrue(level.getBlockState(mine).is(Blocks.DIAMOND_BLOCK), "Your block is still there");

        helper.assertTrue(CityLooks.toggleKeep(at.leader, id) && CityLooks.keeps(server, id), "The leader tells it to keep its look");
        towns.tickOnlineDay(town);
        helper.assertFalse(CityLooks.dress(level, laid), "It stops there");
        helper.assertTrue(CityLooks.toggleKeep(at.leader, id) && !CityLooks.keeps(server, id), "and goes on when told");
        for (int i = 0; i < 40; i++) { towns.tickOnlineDay(town); CityLooks.dress(level, laid); }
        now = CityLooks.pieces(level, laid);
        helper.assertTrue(now.stream().allMatch(p -> TownForms.look(p) == CityKit.Look.DEVOUT), "In the end it is all in your look");
        helper.assertTrue(level.getBlockState(new BlockPos(laid.x(), laid.y() + 1, laid.z())).is(RivalCityWorld.RIVAL_HALL.get()), "Its bell stone is untouched");

        // Force wrecks it, and its people put it up again, seen or not.
        CityLooks.wreck(server, id);
        int down = CityLooks.ruins(server, id).size();
        helper.assertTrue(down > 3 && CityLooks.standing(server, laid) == 0, "Every building is down: " + down);
        helper.assertTrue(TownScenes.surrendering(id), "Its people are called out to give themselves up");
        RivalCityWorld.forTestsTownsfolk(level, laid);
        helper.assertTrue(RivalCityWorld.citizens(server, id).size() >= 3, "and come at any hour: " + RivalCityWorld.citizens(server, id).size());
        helper.assertTrue(CityLooks.rubble(server, laid).isEmpty() && !TownScenes.forTestsMoment(server, laid).orElseThrow().after().contains("ruins"), "No rubble to see yet");
        helper.assertTrue(CityLooks.dress(level, laid) && matches(level, laid, now) < 0.92, "and the world shows it: " + matches(level, laid, now));
        helper.assertTrue(CityLooks.rubble(server, laid).size() == down && TownScenes.forTestsMoment(server, laid).orElseThrow().after().contains("ruins"), "for its citizens to look at");
        for (BlockPos r : CityLooks.rubble(server, laid).keySet())
            helper.assertTrue(CityLooks.ruins(server, id).contains(CityDress.pieceAt(r.getX() - laid.x(), r.getZ() - laid.z())), "Each at its own piece: " + r);
        helper.assertTrue(level.getBlockState(new BlockPos(laid.x(), laid.y() + 1, laid.z())).is(RivalCityWorld.RIVAL_HALL.get()), "but for the Hall");
        helper.assertTrue(level.getBlockState(mine).is(Blocks.DIAMOND_BLOCK), "and your block");
        towns.tickOnlineDay(town);
        towns.tickOnlineDay(town);
        helper.assertTrue(CityLooks.ruins(server, id).size() == down - 2 && CityLooks.dress(level, laid) && CityLooks.ruins(server, id).size() == down - 2, "Two days, two buildings");
        for (int i = 0; i < down; i++) towns.tickOnlineDay(town);
        helper.assertTrue(CityLooks.standing(server, laid) == 1 && CityLooks.dress(level, laid) && matches(level, laid, now) > 0.97, "In the end it stands whole: " + matches(level, laid, now));

        RivalCityWorld.forTestsHide(server, id);
        RivalCityWorld.forget(server, id);
        helper.assertTrue(CityLooks.pieces(level, laid).equals(own), "A city that is gone leaves nothing behind");
        done(helper, at);
    }

    /** A big city that changes hands: its old town goes by the piece as any city's, and all round it follows its wall's piece, a strip at a time, also over a restart. */
    @GameTest(template = "floor", batch = "town_look_big_city", timeoutTicks = 12_000)
    public static void aBigCityTakesItsHoldersColourAndLook(GameTestHelper helper) {
        Place at = place(helper, 90_000);
        MinecraftServer server = at.server();
        ServerLevel level = at.level;
        TownSavedData towns = TownSavedData.get(server);
        UUID town = at.town.id(), id = UUID.randomUUID();
        RivalCityData cities = RivalCityData.get(server);
        BlockPos c = at.hall.offset(600, 0, 0);
        level.getChunk(c);
        var s = RivalCityRules.start(4);
        cities.put(new RivalCity(id, "Testholm", UUID.randomUUID(), 0, RivalTrait.MARTIAL, level.dimension().location().toString(), c.getX(), RivalCity.UNPLACED, c.getZ(), 4, 4,
                s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false)
                .on(dev.primordia.core.civ.rival.CityGround.on(dev.primordia.core.civ.CityShape.HARBOUR_FORT, 1)));
        TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.HEARTH, "cyan"));
        dev.primordia.neoforge.money.Money.earnFund(server, town, 5000, "debug");
        helper.assertTrue(TownLooks.choose(at.leader, new TownDress.Choice(CityKit.Look.DEVOUT, "cyan")), "The town's palette");
        int[] stage = {0};
        long[] strips = {0, 0};
        BlockPos[] none = new BlockPos[2];
        helper.onEachTick(() -> {
            RivalCity now = cities.get(id).orElse(null);
            if (now == null || stage[0] > 3) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            if (!now.placed()) {
                RivalCityWorld.lay(level, now);
                return;
            }
            if (RivalCityWorld.builtSize(cities.shown(id)).isEmpty() || cities.work(id).from().isPresent()) {
                for (int i = 0; i < 40; i++) {
                    long from = System.nanoTime();
                    dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsStrip(level, now);
                    if (stage[0] > 0) {
                        strips[0]++;
                        strips[1] = Math.max(strips[1], System.nanoTime() - from);
                    }
                }
                if (stage[0] == 1 && cities.shown(id)[0] > 40 && none[1] == null) {
                    helper.assertTrue(RivalCityData.forTestsAgain(cities, level.registryAccess()).work(id).equals(cities.work(id)), "How far it is is saved");
                    dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsRestart(server, id);
                    none[1] = c;
                }
                return;
            }
            for (int x = now.x() - CityBuilder.WALLED_HALF >> 4; x <= now.x() + CityBuilder.WALLED_HALF >> 4; x++) for (int z = now.z() - CityBuilder.WALLED_HALF >> 4; z <= now.z() + CityBuilder.WALLED_HALF >> 4; z++) level.getChunk(x, z);
            switch (stage[0]) {
                case 0 -> {
                    BigCityGameTests.check(helper, level, now, dev.primordia.core.civ.CitySize.CITY, new BlockPos[2]);
                    helper.assertTrue(CityLooks.dress(level, now), "Its own Playhouse goes up");
                    helper.assertFalse(CityLooks.dress(level, now), "Nobody holds it: nothing else changes");
                    cities.put(CityStanding.fresh(id, town, 0).withLoyalty(100).withHeld(Optional.of(new CityStanding.Held(HeldKind.OCCUPIED, 0, true, true))));
                    helper.assertTrue(CityLooks.dress(level, now) && cities.work(id).from().isPresent(), "It changes at once, its wall and the rest strip by strip");
                    helper.assertFalse(CityLooks.dress(level, now) || dev.primordia.neoforge.civ.rival.BigCityWorld.building(server, now), "It isn't asked again until that is done, and may be besieged meanwhile");
                }
                case 1 -> {
                    helper.assertTrue(CityLooks.pieces(level, now).stream().allMatch(p -> TownForms.look(p) == CityKit.Look.MARTIAL && "cyan".equals(TownForms.colourOf(p))), "In your colour, in its own look");
                    BigCityGameTests.check(helper, level, now, dev.primordia.core.civ.CitySize.CITY, new BlockPos[2]);
                    CityLooks.wreck(server, id);
                    int down = CityLooks.ruins(server, id).size();
                    helper.assertTrue(down > 15 && CityLooks.dress(level, now) && CityLooks.rubble(server, now).size() == down, "Force brings its old town down: " + down);
                    for (int i = 0; i < down; i++) towns.tickOnlineDay(town);
                    helper.assertTrue(CityLooks.dress(level, now) && CityLooks.standing(server, now) == 1, "and it is put up again, a building a day");
                }
                case 2 -> {
                    for (int i = 0; i < 60 && cities.work(id).from().isEmpty(); i++) { towns.tickOnlineDay(town); CityLooks.dress(level, now); }
                    helper.assertTrue(cities.work(id).from().isPresent(), "Last of all, its wall and what is round the old town");
                }
                default -> {
                    helper.assertTrue(CityLooks.pieces(level, now).stream().allMatch(p -> TownForms.look(p) == CityKit.Look.DEVOUT), "In the end it is all in your look");
                    BigCityGameTests.check(helper, level, now, dev.primordia.core.civ.CitySize.CITY, new BlockPos[2]);
                    helper.assertFalse(CityLooks.dress(level, now), "and stays so");
                    com.mojang.logging.LogUtils.getLogger().info("A big city was restyled in {} strips, the longest {} us", strips[0], strips[1] / 1000);
                }
            }
            stage[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stage[0] == 4, "All of it done: " + stage[0] + ", " + java.util.Arrays.toString(cities.shown(id)));
            RivalCityWorld.forTestsHide(server, id);
            RivalCityWorld.forget(server, id);
            towns.remove(town);
        });
    }

    @GameTest(template = "floor", batch = "town_plan", timeoutTicks = 200)
    public static void aHeldCityIsPlannedFromTheHall(GameTestHelper helper) {
        Place at = place(helper, 24000);
        MinecraftServer server = at.server();
        ServerLevel level = at.level;
        TownSavedData towns = TownSavedData.get(server);
        UUID town = at.town.id();
        RivalCityData cities = RivalCityData.get(server);
        BlockPos c = at.hall.offset(400, 0, 0);
        int max = RivalCityLayout.maxFootprint() + RivalCityLayout.TAPER + 24;
        for (int x = (c.getX() - max) >> 4; x <= (c.getX() + max) >> 4; x++)
            for (int z = (c.getZ() - max) >> 4; z <= (c.getZ() + max) >> 4; z++) {
                level.getChunk(x, z);
                ChunkRef ref = new ChunkRef(level.dimension().location().toString(), x, z);
                Claims.map(server).ownerAt(ref).ifPresent(o -> Claims.unclaim(server, ref, o));
            }
        var s = RivalCityRules.start(2);
        RivalCity record = new RivalCity(UUID.randomUUID(), "Testholm", UUID.randomUUID(), 0, RivalTrait.MERCHANT, level.dimension().location().toString(),
                c.getX(), RivalCity.UNPLACED, c.getZ(), 2, 2, s.citizens(), s.buildings(), s.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false);
        cities.put(record);
        UUID id = record.id();
        helper.assertTrue(RivalCityWorld.lay(level, record) == RivalCityLayout.Site.GOOD, "Laid");
        RivalCity laid = cities.get(id).orElseThrow();
        for (int i = 0; i < 120 && RivalCityWorld.builtSize(cities.shown(id)).isEmpty(); i++) {
            // In a long run some of its ground can be let go again while the rest loads, and a city only grows on loaded ground.
            for (int x = (c.getX() - max) >> 4; x <= (c.getX() + max) >> 4; x++) for (int z = (c.getZ() - max) >> 4; z <= (c.getZ() + max) >> 4; z++) level.getChunk(x, z);
            RivalCityWorld.grow(level, laid);
        }
        helper.assertTrue(laid.size() == CitySize.TOWN && RivalCityWorld.builtSize(cities.shown(id)).isPresent(), "A town stands: " + laid.size() + ", " + java.util.Arrays.toString(cities.shown(id)));
        towns.putLedger(town, towns.ledger(town).receive(Resource.MATERIALS, 200));
        long had = towns.ledger(town).amount(Resource.MATERIALS);
        CityPlanning.place(at.leader, id, 0, TownBuilding.WORKS);
        helper.assertTrue(CityPlanning.placed(server, id).isEmpty(), "Not before the city is yours");
        cities.put(CityStanding.fresh(id, town, 0).withLoyalty(100).withHeld(Optional.of(new CityStanding.Held(HeldKind.JOINED, 0, true, true))));
        cities.addToAtlas(town, id);
        CityLooks.dress(level, laid);
        CityLooks.toggleKeep(at.leader, id);
        int homes = CityPlanning.homes(server, laid);
        CityPlanning.place(at.leader, id, 0, TownBuilding.WORKS);
        CityPlanning.place(at.leader, id, 2, TownBuilding.HOUSE);
        helper.assertTrue(had - towns.ledger(town).amount(Resource.MATERIALS) == TownBuilding.WORKS.materials + TownBuilding.HOUSE.materials, "The stockpile pays for both");
        helper.assertTrue(CityPlanning.placed(server, id).size() == 2 && CityPlanning.built(server, id).isEmpty() && homes == 0, "Both are going up");
        CityPlanning.place(at.leader, id, 1, TownBuilding.WORKS);
        helper.assertTrue(CityPlanning.placed(server, id).size() == 2, "A level 2 city has room for one Works");
        CityPlanning.place(at.leader, id, 1, TownBuilding.BARRACKS);
        CityPlanning.clear(at.leader, id, 1);
        helper.assertTrue(had - towns.ledger(town).amount(Resource.MATERIALS) == TownBuilding.WORKS.materials + TownBuilding.HOUSE.materials && CityPlanning.placed(server, id).size() == 2, "Called off, its price is back");
        towns.tickOnlineDay(town);
        helper.assertTrue(CityPlanning.built(server, id).size() == 1, "One a day");
        towns.tickOnlineDay(town);
        helper.assertTrue(CityPlanning.built(server, id).size() == 2, "and then the next");
        var stand = CityPlans.wards(CityPlanning.built(server, id));
        helper.assertTrue(CityLooks.dress(level, laid) && matches(level, laid, CityLooks.pieces(level, laid), stand) > 0.97, "The world shows them: " + matches(level, laid, CityLooks.pieces(level, laid), stand));
        helper.assertFalse(CityLooks.dress(level, laid), "and is done");
        var places = Planner.screen(at.leader, towns.get(town).orElseThrow(), at.hall, id.toString(), null).getList("Places", net.minecraft.nbt.Tag.TAG_COMPOUND);
        var shown = places.getCompound(1);
        helper.assertTrue(places.size() == 2 && shown.getString("Id").equals(id.toString()) && shown.getInt("Makes") >= 800, "The planner shows the town and the city: " + shown.getInt("Makes"));
        CityPlanning.clear(at.leader, id, 0);
        CityPlanning.clear(at.leader, id, 2);
        helper.assertTrue(CityLooks.dress(level, laid) && matches(level, laid, CityLooks.pieces(level, laid)) > 0.97, "Given back, the city's own stand again");
        helper.assertTrue(CityPlanning.toggleGovernor(at.leader, id), "The governor is told to build");
        RivalCities.payStock(server, id, Resource.MATERIALS, 200);
        long mine = towns.ledger(town).amount(Resource.MATERIALS);
        CityPlanning.forTestsGovernor(server, id, towns.get(town).orElseThrow());
        helper.assertTrue(CityPlanning.placed(server, id).size() == 1 && towns.ledger(town).amount(Resource.MATERIALS) == mine, "It places one, from the city's own stores");

        RivalCityWorld.forget(server, id);
        helper.assertTrue(CityPlanning.placed(server, id).isEmpty(), "A city that is gone leaves nothing behind");
        done(helper, at);
    }

    /** What stands instead of what the plan has, and how often. */
    private static java.util.Map<String, Integer> wrong(ServerLevel level, RivalCity c, List<String> pieces) {
        java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        CityDress.plan(pieces, c.size(), (int) c.id().getLeastSignificantBits()).forEach((x, y, z, b) -> {
            BlockPos p = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
            if (!Building.matches(level, p, b)) out.merge(b + " is " + level.getBlockState(p), 1, Integer::sum);
        });
        return out;
    }

    /** How much of a city stands as its pieces' looks plan it. */
    private static double matches(ServerLevel level, RivalCity c, List<String> pieces) {
        return matches(level, c, pieces, java.util.Map.of());
    }

    private static double matches(ServerLevel level, RivalCity c, List<String> pieces, java.util.Map<Integer, dev.primordia.core.civ.CityWards.Kind> placed) {
        int[] n = {0, 0};
        CityDress.plan(pieces, c.size(), (int) c.id().getLeastSignificantBits(), placed).forEach((x, y, z, b) -> {
            if (CityPlanning.forTestsPlaced(level.getServer(), c.id(), x, z).filter(i -> !placed.containsKey(i)).isPresent()) return; // its tavern and its back street
            n[0]++;
            if (Building.matches(level, new BlockPos(c.x() + x, c.y() + y, c.z() + z), b)) n[1]++;
        });
        return n[1] / (double) n[0];
    }

    /** A player saw a flat clump of leaves in the air over a town's hedge: the crown of a tree whose trunk went with a plot, by a wall whose posts are logs. */
    @GameTest(template = "floor", batch = "town_look_leaves", timeoutTicks = 200)
    public static void noLeavesHangWhereATreeWas(GameTestHelper helper) {
        Place at = place(helper, 30000, 48);
        ServerLevel level = at.level;
        TownWallLayer.finish(at.server(), at.town);
        // Leaves that grew against the hedge, on nothing but its posts.
        int r = CityBuilder.VILLAGE_HALF;
        BlockPos post = null;
        for (int z = 5; z < r && post == null; z++) if (at.state(r, 2, z).is(net.minecraft.tags.BlockTags.LOGS) && at.state(r, 3, z).is(Blocks.LANTERN)) post = at.hall.offset(r, 1, z);
        helper.assertTrue(post != null, "The hedge has a post");
        BlockPos beside = post.offset(1, 0, 0), past = beside.offset(1, 0, 0);
        for (BlockPos b : List.of(beside, past)) level.setBlock(b, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        // Oaks at the outer edge of every plot, one well outside, and what a player made of leaves.
        for (int a = -8; a <= 8; a += 16) for (int[] c : new int[][] {{17, a}, {-17, a}, {a, 17}, {a, -17}}) oak(helper, level, at.hall.offset(c[0], 0, c[1]));
        BlockPos whole = at.hall.offset(27, 0, -10), mine = at.hall.offset(20, 6, 0), hut = at.hall.offset(26, 0, 10);
        oak(helper, level, whole);
        level.setBlock(mine, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 3);
        level.setBlock(hut, Blocks.OAK_LOG.defaultBlockState(), 3);
        level.setBlock(hut.above(), Blocks.OAK_LEAVES.defaultBlockState(), 3);
        long crown = grown(level, whole);

        // Every plot has an oak at its outer edge, and one is levelled as the Test menu does for a pad.
        BlockPos open = dev.primordia.neoforge.civ.CivTests.openPlot(at.server(), at.town).orElseThrow();
        helper.assertTrue(level.getBlockState(open).isAir(), "The plot is level");
        helper.assertTrue(BlockPos.betweenClosedStream(open.offset(-5, 0, -5), open.offset(5, 9, 5)).map(BlockPos::immutable).noneMatch(b -> loose(level, b)), "No crown is left in the air round it");
        // A trunk on the line of a crown, dug away as a plot is: its leaves are left in the air till the town is looked over.
        BlockPos cut = at.hall.offset(-17, 0, -8);
        for (int y = 0; y < 12; y++) if (level.getBlockState(cut.above(y)).is(net.minecraft.tags.BlockTags.LOGS)) level.setBlock(cut.above(y), Blocks.AIR.defaultBlockState(), 2);
        long left = grown(level, cut);
        helper.assertTrue(left > 10, "Its crown hangs there: " + left);
        int fell = dev.primordia.neoforge.civ.TownLeaves.finish(at.server(), at.town);
        helper.assertTrue(fell >= left && grown(level, cut) == 0, "It falls: " + fell + " of " + left);
        helper.assertTrue(level.getBlockState(beside).isAir() && level.getBlockState(past).isAir(), "The hedge's posts hold up no leaves but its own");
        helper.assertTrue(crown > 10 && grown(level, whole) == crown, "A tree that stands keeps its crown");
        helper.assertTrue(level.getBlockState(mine).is(Blocks.OAK_LEAVES), "Leaves somebody placed stay");
        helper.assertTrue(level.getBlockState(hut.above()).is(Blocks.OAK_LEAVES), "and so do those on somebody's log");
        helper.assertTrue(TownWallLayer.layFor(at.server(), at.town, 1000) == 0, "The hedge is whole");
        helper.assertTrue(dev.primordia.neoforge.civ.TownLeaves.finish(at.server(), at.town) == 0, "Nothing more falls");
        done(helper, at);
    }

    /** A leaf that grew, with no log within its crown's reach. */
    private static boolean loose(ServerLevel level, BlockPos b) {
        BlockState s = level.getBlockState(b);
        return s.is(Blocks.OAK_LEAVES) && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                && BlockPos.betweenClosedStream(b.offset(-3, -3, -3), b.offset(3, 3, 3)).noneMatch(n -> level.getBlockState(n).is(Blocks.OAK_LOG));
    }

    private static void oak(GameTestHelper helper, ServerLevel level, BlockPos foot) {
        level.setBlock(foot, Blocks.AIR.defaultBlockState(), 2);
        var oak = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).getOrThrow(net.minecraft.data.worldgen.features.TreeFeatures.OAK);
        helper.assertTrue(oak.place(level, level.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(7), foot), "An oak grows at " + foot);
    }

    /** The leaves that grew round a trunk's place. */
    private static long grown(ServerLevel level, BlockPos foot) {
        return BlockPos.betweenClosedStream(foot.offset(-2, 0, -2), foot.offset(2, 9, 2)).map(level::getBlockState)
                .filter(s -> s.is(Blocks.OAK_LEAVES) && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)).count();
    }
}
