package dev.primordia.neoforge.test;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.core.tidepool.WayOut;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tidepool.SinkCave;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** In-game checks for leaving the Tide Pool by the shore, the open sea or the sink (docs/tide-pool.md, "Leaving the pool"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WayOutGameTests {
    private WayOutGameTests() {}

    private static final BlockPos NEST = new BlockPos(3, 1, 0);

    private static void fill(GameTestHelper helper, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) helper.getLevel().setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** A pool beside a Nest, and somebody full grown in it. */
    private static ServerPlayer fullGrown(GameTestHelper helper, boolean again) {
        for (BlockPos p : BlockPos.betweenClosed(1, 1, 1, 5, 2, 5)) helper.setBlock(p, Blocks.WATER);
        helper.setBlock(NEST, Primordia.NEST.get());
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        if (again) {
            NestBlock.hatchOnLand(p, helper.absolutePos(NEST));
            ((NestBlockEntity) helper.getBlockEntity(NEST)).claim(p);
            anew(helper, p);
        } else helper.assertTrue(TidePool.startInSea(p, helper.absolutePos(NEST)), "Sea start by a pool");
        grow(p);
        return p;
    }

    /** No water is left behind: a test without a pool must not find this one. */
    private static void done(GameTestHelper helper) {
        fill(helper, helper.absolutePos(new BlockPos(-6, 1, -6)), helper.absolutePos(new BlockPos(12, 3, 12)), Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    private static void anew(GameTestHelper helper, ServerPlayer p) {
        helper.assertTrue(TidePool.startNewGeneration(p, (NestBlockEntity) helper.getBlockEntity(NEST)), "Starts a new generation");
    }

    private static void grow(ServerPlayer p) { TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.fullGrowth())); }

    private static void stand(ServerPlayer p, BlockPos at) {
        p.moveTo(Vec3.atBottomCenterOf(at));
        p.setOnGround(true);
    }

    /** Past the drop-off the seabed is a way out; the foot of a shaft as deep is not. The body that leaves there keeps its fins and is born to water. */
    @GameTest(template = "floor", batch = "way_out_sea")
    public static void theOpenSeaKeepsTheSwimmerASwimmer(GameTestHelper helper) {
        ServerPlayer p = fullGrown(helper, false);
        BlockPos bed = helper.absolutePos(new BlockPos(3, 60, 3));
        fill(helper, bed.offset(-7, -1, -7), bed.offset(7, WayOut.DROP_OFF, 7), Blocks.STONE.defaultBlockState());
        fill(helper, bed, bed.above(WayOut.DROP_OFF), Blocks.WATER.defaultBlockState());
        stand(p, bed);
        helper.assertTrue(TidePool.wayOut(p) == null, "Not at the foot of a shaft");
        fill(helper, bed.offset(-6, 0, -6), bed.offset(6, WayOut.DROP_OFF, 6), Blocks.WATER.defaultBlockState());
        helper.assertTrue(TidePool.wayOut(p) == WayOut.SEA, "The floor of the open sea: " + TidePool.wayOut(p));
        stand(p, bed.above(4));
        fill(helper, bed.offset(-6, 0, -6), bed.offset(6, 3, 6), Blocks.STONE.defaultBlockState());
        helper.assertTrue(TidePool.wayOut(p) == null, "Not where it is shallower");
        var swim = Forms.genome(p).orElseThrow();
        helper.assertTrue(TidePool.leave(p, WayOut.SEA), "Leaves");
        var body = Forms.genome(p).orElseThrow();
        helper.assertTrue(!Stages.isSpawnling(p) && Forms.get(p).stage().equals(Stage.CREATURE) && Forms.get(p).born() == Dwelling.WATER, "A creature born to water: " + Forms.get(p).born());
        helper.assertTrue(body.parts().containsAll(swim.parts()) && body.parts().stream().noneMatch(x -> x.partId().contains("leg_")), "Fins and mouth as they were");
        helper.assertTrue(body.parts().stream().anyMatch(x -> x.partId().contains("mouth_")) && Forms.get(p).founderGenome().orElseThrow().equals(body), "With a mouth, and it is the founder");
        fill(helper, bed.offset(-7, -1, -7), bed.offset(7, WayOut.DROP_OFF, 7), Blocks.AIR.defaultBlockState());
        done(helper);
    }

    /** The sink is dug whole under a pool in rock: its ledge is dry, its tunnel leads out, and whoever leaves there is born underground. */
    @GameTest(template = "floor", batch = "way_out_sink", timeoutTicks = 400)
    public static void theSinkLeadsDownToACaveWithAWayOut(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = fullGrown(helper, false);
        BlockPos pool = helper.absolutePos(new BlockPos(3, 90, 3)), low = pool.offset(-10, -24, -10), high = pool.offset(36, 0, 10);
        fill(helper, low, high, Blocks.STONE.defaultBlockState());
        fill(helper, pool.offset(-4, -3, -4), pool.offset(4, 0, 4), Blocks.WATER.defaultBlockState());
        var hole = SinkCave.dig(p, pool);
        helper.assertTrue(hole.isPresent(), "There is room for one");
        helper.assertTrue(SinkCave.dig(p, pool).isPresent(), "It is found again");
        long lit = BlockPos.betweenClosedStream(low, high).filter(b -> level.getBlockState(b).is(Blocks.SEA_PICKLE)).count();
        helper.assertTrue(lit == 4, "And not dug twice: " + lit);
        BlockPos ledge = BlockPos.betweenClosedStream(low, high.below(4)).filter(b -> level.getBlockState(b).isAir() && level.getBlockState(b.below()).is(Blocks.STONE)
                && level.getBlockState(b.above(2)).isAir()).map(BlockPos::immutable).min(java.util.Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        // The daylight that was here before the rock goes a little later.
        helper.startSequence().thenWaitUntil(() -> {
            stand(p, ledge);
            helper.assertTrue(TidePool.wayOut(p) == WayOut.SINK, "Its ledge is a way out: " + TidePool.wayOut(p));
        }).thenExecute(() -> {
            helper.assertTrue(level.getFluidState(ledge).isEmpty(), "The water stays off it");
            helper.assertTrue(climbsOut(level, ledge), "And one can walk from it into the open");
            helper.assertTrue(TidePool.leave(p, WayOut.SINK) && Forms.get(p).born() == Dwelling.UNDERGROUND, "Born underground");
            var ids = Forms.genome(p).orElseThrow().parts().stream().map(x -> x.partId()).toList();
            helper.assertTrue(ids.containsAll(WayOut.SINK.gains) && ids.stream().anyMatch(x -> x.contains("leg_")), "Legs, antennae and a lure: " + ids);
            helper.assertTrue(Evolution.get(p).unlockedParts().containsAll(WayOut.SINK.gains), "Unlocked too");
            fill(helper, low, high, Blocks.AIR.defaultBlockState());
            done(helper);
        });
    }

    /** Steps of one block up or down, with room to stand, from here to under the sky. */
    private static boolean climbsOut(net.minecraft.server.level.ServerLevel level, BlockPos from) {
        Set<BlockPos> seen = new HashSet<>(Set.of(from));
        ArrayDeque<BlockPos> next = new ArrayDeque<>(seen);
        while (!next.isEmpty() && seen.size() < 2000) {
            BlockPos b = next.poll();
            if (level.canSeeSky(b)) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) for (int up = -1; up <= 1; up++) {
                BlockPos q = b.relative(d).above(up);
                if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && level.getBlockState(q.below()).isSolid() && seen.add(q)) next.add(q);
            }
        }
        return false;
    }

    /** No sink where water or a wall somebody built is in the way: the pool stays as it was. */
    @GameTest(template = "floor", batch = "way_out_none")
    public static void noSinkWhereTheGroundWontHaveIt(GameTestHelper helper) {
        ServerPlayer p = fullGrown(helper, false);
        BlockPos pool = helper.absolutePos(new BlockPos(3, 90, 3)), low = pool.offset(-18, -24, -18), high = pool.offset(18, 0, 18);
        fill(helper, low, high, Blocks.STONE.defaultBlockState());
        fill(helper, pool.offset(-2, -3, -2), pool.offset(2, 0, 2), Blocks.WATER.defaultBlockState());
        fill(helper, pool.offset(-18, -12, -18), pool.offset(18, -12, 18), Blocks.OAK_PLANKS.defaultBlockState());
        helper.assertTrue(SinkCave.dig(p, pool).isEmpty(), "Not through somebody's floor");
        fill(helper, low, high, Blocks.AIR.defaultBlockState());
        done(helper);
    }

    /** A new generation that takes another way out changes what its species is born to, and keeps the rest. */
    @GameTest(template = "floor", batch = "way_out_again")
    public static void aNewGenerationCanChangeWhereItsSpeciesIsBorn(GameTestHelper helper) {
        ServerPlayer p = fullGrown(helper, true);
        int dna = Evolution.get(p).lifetimeDna();
        helper.assertTrue(TidePool.leave(p, WayOut.SEA) && Forms.get(p).born() == Dwelling.WATER, "Out to sea: born to water");
        var sea = Forms.genome(p).orElseThrow();
        helper.assertTrue(sea.parts().stream().anyMatch(x -> x.partId().contains("fin_")) && sea.parts().stream().anyMatch(x -> x.partId().contains("leg_")), "Its old body, with a fin");
        helper.assertTrue(Evolution.get(p).lifetimeDna() >= dna, "DNA kept");
        for (WayOut way : List.of(WayOut.SINK, WayOut.SHORE)) {
            anew(helper, p);
            grow(p);
            helper.assertTrue(TidePool.leave(p, way) && Forms.get(p).born() == way.born, "By " + way + " it is born to " + Forms.get(p).born());
        }
        done(helper);
    }
}
