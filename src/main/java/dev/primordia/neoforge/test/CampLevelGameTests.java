package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownGroundLayer;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.CampLeveller;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** The kin levelling their camp (CampLeveller): a hillside, what stays, an old camp that is asked, and a camp that becomes a town. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CampLevelGameTests {
    private CampLevelGameTests() {}

    private static final int HALF = 32, UP = 14;

    /** @param pole where the Totem stands */
    private record Camp(TownLookGameTests.Place place, ServerLevel level, BlockPos pole) {
        Tribe tribe() { return TribeSavedData.get(level.getServer()).get(place.tribe().id()).orElseThrow(); }

        TotemBlockEntity totem() { return (TotemBlockEntity) level.getBlockEntity(pole); }

        int land(int x, int z) { return TownGroundLayer.forTestsLand(level, pole.getX() + x, pole.getZ() + z) - pole.getY() + 1; }

        boolean finish() { return CampLeveller.forTestsFinish(level.getServer(), tribe()); }

        void done(GameTestHelper helper) {
            TownSavedData.get(level.getServer()).put(place.town()); // it is cleaned up as the town it was made from
            TownLookGameTests.done(helper, place);
        }
    }

    /** A hillside that climbs to the east, with a hole and a bump by the Totem. */
    private static int hill(int x, int z) {
        if (x == 0 && z == 0) return 0;
        if (Math.abs(x + 3) <= 1 && Math.abs(z + 2) <= 1) return -3;
        if (Math.abs(x - 2) <= 1 && Math.abs(z + 3) <= 1) return 3;
        return Math.round(x / 3f);
    }

    /** A camp on the hillside with a fire four blocks south of its Totem. */
    private static Camp camp(GameTestHelper helper, int offset) {
        TownLookGameTests.Place place = TownLookGameTests.place(helper, offset, HALF);
        var server = place.server();
        ServerLevel level = place.level();
        BlockPos pole = place.hall().above(UP);
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
            int top = hill(x, z);
            for (int y = -UP - 1; y <= 14; y++)
                level.setBlock(pole.offset(x, y - 1, z), (y > top ? Blocks.AIR : y == top ? Blocks.GRASS_BLOCK : y > top - 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
        }
        TownSavedData.get(server).remove(place.town().id());
        var tribes = TribeSavedData.get(server);
        tribes.put(tribes.get(place.tribe().id()).orElseThrow().withTotem(new Tribe.Totem(place.town().hall().dim(), pole.getX(), pole.getY(), pole.getZ())));
        var pillar = Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.CARVED, true);
        level.setBlock(pole, pillar, Block.UPDATE_CLIENTS);
        level.setBlock(pole.above(), pillar.setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
        level.setBlock(pole.south(4), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Block.UPDATE_CLIENTS);
        place.leader().moveTo(pole.getX() + 0.5, pole.getY() + 25, pole.getZ() + 0.5);
        Camp c = new Camp(place, level, pole);
        c.totem().setTribe(place.tribe().id());
        return c;
    }

    private static WorkOrder den(Camp c, int x, int y, int z) {
        var server = c.level.getServer();
        BlockPos site = c.pole.offset(x, y, z);
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(c.tribe().id()), HutKind.DEN.blueprint(), c.tribe().totem().dim(), site.getX(), site.getY(), site.getZ(), 0, true);
        WorkData.get(server).board().restore(o);
        Building.placeAll(c.level, Blueprints.get(o.blueprint()).orElseThrow(), site, 0);
        o.next(List.of(), step -> true);
        var works = TribeWorkData.get(server);
        works.put(works.of(c.tribe()).withHut(new HutPlan(HutKind.DEN, o.id(), true)));
        return o;
    }

    @GameTest(template = "floor", batch = "camp_level_hill", timeoutTicks = 400)
    public static void aCampOnAHillsideIsLevelledOnce(GameTestHelper helper) {
        Camp c = camp(helper, 30000);
        c.level.setBlock(c.pole.offset(-3, -3, -2), Blocks.OAK_PLANKS.defaultBlockState(), 2); // a player's floor in the hole
        int tree = c.land(4, 2);
        c.level.setBlock(c.pole.offset(4, tree, 2), Blocks.OAK_LOG.defaultBlockState(), 2);
        // Steps cut down to a mine, west of the fire, and a pool.
        for (int i = 1; i <= 5; i++) for (int y = 3; y > -i - 1; y--) if (i < 5 || y < -2) c.level.setBlock(c.pole.offset(-1 - i, y - 1, 6), Blocks.AIR.defaultBlockState(), 2);
        for (int i = 6; i <= 9; i++) for (int y = -4; y > -6; y--) c.level.setBlock(c.pole.offset(-1 - i, y - 1, 6), Blocks.AIR.defaultBlockState(), 2);
        int[] steps = new int[4];
        for (int i = 1; i <= 4; i++) steps[i - 1] = c.land(-1 - i, 6);
        BlockPos pool = c.pole.offset(4, c.land(4, -1) - 1, -1);
        c.level.setBlock(pool, Blocks.WATER.defaultBlockState(), 2);
        CampLeveller.forTestsStart(c.level, c.tribe(), true);
        helper.assertTrue(c.finish(), "The camp gets done");
        for (int i = 1; i <= 4; i++) helper.assertTrue(c.land(-1 - i, 6) == steps[i - 1], "The steps to a mine stay: step " + i + " at " + c.land(-1 - i, 6) + ", not " + steps[i - 1]);
        helper.assertTrue(c.level.getBlockState(pool).is(Blocks.WATER), "So does a pool");
        int off = 0;
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            if (Math.hypot(x, z) > 4.5 || x == 0 && z == 0 || x == 0 && z == 4 || x == -3 && z == -2 || x == 4 && z == 2 || Math.abs(x - 4) + Math.abs(z + 1) <= 1) continue;
            if (c.land(x, z) != 0) off++;
        }
        helper.assertTrue(off == 0, "The ground round the Totem is level, but for " + off);
        helper.assertTrue(c.level.getBlockState(c.pole.offset(-3, -3, -2)).is(Blocks.OAK_PLANKS), "What a player built stays");
        helper.assertTrue(c.level.getBlockState(c.pole.offset(4, tree, 2)).is(Blocks.OAK_LOG), "So does a tree");
        helper.assertTrue(c.land(20, 0) == hill(20, 0) && c.land(-20, 0) == hill(-20, 0), "and the hill further out");
        for (int x = 5; x < 20; x++) helper.assertTrue(Math.abs(c.land(x + 1, 0) - c.land(x, 0)) <= 1, "It climbs in low steps at " + x);

        // A hole dug later is the player's, and a hut set on the slope has the ground under it filled.
        for (int y = 0; y > -2; y--) c.level.setBlock(c.pole.offset(-2, y - 1, 3), Blocks.AIR.defaultBlockState(), 2);
        WorkOrder den = den(c, 14, hill(14, 0), -2), cellar = den(c, -14, -3, 8);
        List<BlockPos> dug = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(cellar).stream().filter(p -> p.getY() == cellar.y()).toList();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) for (int d = 1; d <= 3; d++) { // solid ground round it, with a cellar in the middle
            BlockPos p = new BlockPos(cellar.x() - 2 + x, cellar.y() - d, cellar.z() - 2 + z);
            c.level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
        }
        BlockPos hole = dug.stream().filter(p -> dug.contains(p.north()) && dug.contains(p.south()) && dug.contains(p.east()) && dug.contains(p.west())).findFirst().orElseThrow().below();
        c.level.setBlock(hole, Blocks.AIR.defaultBlockState(), 2);
        c.level.setBlock(hole.below(), Blocks.AIR.defaultBlockState(), 2);
        c.level.setBlock(c.pole.south(4), Blocks.AIR.defaultBlockState(), 2); // and the fire moves
        c.level.setBlock(c.pole.south(3), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), 2);
        helper.assertTrue(c.finish(), "The ground of the hut gets done");
        helper.assertTrue(c.land(-2, 3) == -2, "A hole dug later is left alone: " + c.land(-2, 3));
        helper.assertTrue(c.level.getBlockState(hole).isAir() && c.level.getBlockState(hole.below()).isAir(), "So is a cellar under a hut");
        int open = 0, foot = 0;
        for (BlockPos p : dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(den)) if (p.getY() == den.y()) {
            foot++;
            if (c.level.getBlockState(p.below()).isAir()) open++;
        }
        helper.assertTrue(foot > 0 && open == 0, "Nothing is open under the hut: " + open + " of " + foot);
        c.done(helper);
    }

    @GameTest(template = "floor", batch = "camp_level_old", timeoutTicks = 400)
    public static void anOldCampIsAskedAndATownTakesOver(GameTestHelper helper) {
        Camp c = camp(helper, 30400);
        var server = c.level.getServer();
        CampLeveller.forTestsStart(c.level, c.tribe(), false);
        helper.assertFalse(c.finish(), "Nothing is dug before the chief said yes");
        helper.assertTrue(c.land(-3, -2) == -3, "The hole is still there");
        helper.assertTrue(CampLeveller.forTestsAsks(server, c.tribe(), c.totem()), "The Totem asks");
        CampLeveller.forTestsAnswer(c.place.leader(), c.tribe(), c.totem(), false);
        helper.assertFalse(c.finish(), "Nor after a no");
        helper.assertTrue(CampLeveller.forTestsAsks(server, c.tribe(), c.totem()), "The chief may still say yes");
        CampLeveller.forTestsAnswer(c.place.leader(), c.tribe(), c.totem(), true);
        helper.assertFalse(CampLeveller.forTestsAsks(server, c.tribe(), c.totem()), "and is asked no more");

        TownSavedData.get(server).put(c.place.town());
        helper.assertFalse(c.finish(), "A town's ground is the town's to level");
        helper.assertTrue(c.land(-3, -2) == -3, "The camp's kin leave it");
        TownSavedData.get(server).remove(c.place.town().id());

        // The answer is kept with the Totem.
        var saved = c.totem().saveWithoutMetadata(c.level.registryAccess());
        c.totem().loadWithComponents(saved, c.level.registryAccess());
        helper.assertTrue(c.finish(), "With a yes it gets done");
        helper.assertTrue(c.land(-3, -2) == 0 && c.land(2, -3) == 0, "The hole is filled and the bump is cut");
        c.done(helper);
    }

    @GameTest(template = "floor", batch = "camp_level_dig", timeoutTicks = 2400)
    public static void kinWithNothingToDoDigTheirCamp(GameTestHelper helper) {
        Camp c = camp(helper, 30800);
        ServerLevel level = c.level;
        long was = level.getDayTime();
        level.setDayTime(was - was % 24000 + 3000);
        ChunkPos.rangeClosed(new ChunkPos(c.pole), 3).forEach(p -> level.setChunkForced(p.x, p.z, true));
        Tribe t = c.tribe();
        CreatureEntity kin = Primordia.CREATURE.get().create(level);
        kin.setGenome(Presets.ALL.get("starter").apply(c.place.leader().getUUID()));
        kin.moveTo(c.pole.getX() + 1.5, c.pole.getY() + 1, c.pole.getZ() + 1.5, 0, 0);
        level.addFreshEntity(kin);
        Ownership.assign(kin, Owner.settlement(t.id()));
        TribeSavedData.get(level.getServer()).put(new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 5000, List.of(new TribeMember(kin.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, 1)),
                t.dens(), t.larders(), t.finishedHuts(), t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter()));
        CampLeveller.forTestsStart(level, c.tribe(), true);
        boolean[] seen = {false};
        helper.onEachTick(() -> seen[0] |= kin.activity() == Activity.PAVE);
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0], "It digs, not " + kin.activity() + ", " + dev.primordia.neoforge.job.Activities.of(kin.getUUID()));
            helper.assertTrue(c.land(-3, -2) == 0 && c.land(2, -3) == 0, "The hole is filled and the bump is cut: " + c.land(-3, -2) + ", " + c.land(2, -3));
            level.setDayTime(was);
            kin.discard();
            ChunkPos.rangeClosed(new ChunkPos(c.pole), 3).forEach(p -> level.setChunkForced(p.x, p.z, false));
            c.done(helper);
        });
    }
}
