package dev.primordia.neoforge.test;

import dev.primordia.core.wild.Reefs;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.wild.ReefLife;
import dev.primordia.neoforge.worldgen.ReefsFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** In-game checks for the reefs (docs/habitats.md, "Reefs"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ReefGameTests {
    private ReefGameTests() {}

    private static final int DEEP = 14;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** One chunk of sea with a wreck in it: the reef goes round what stands there, writes only in water, and everything on it can live. */
    @GameTest(template = "floor", batch = "reefs")
    public static void aReefGrowsInOneChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 60, 3)), low = new BlockPos(at.getX() & ~15, at.getY(), at.getZ() & ~15), high = low.offset(15, DEEP, 15);
        BlockPos wall = low.offset(-1, 0, -1), roof = high.offset(1, 0, 1), plank = low.offset(3, 1, 3);
        for (Reefs.Kind kind : Reefs.Kind.values()) {
            fill(level, wall, roof, Blocks.GLASS.defaultBlockState());
            fill(level, low, low.offset(15, 0, 15), Blocks.SAND.defaultBlockState());
            fill(level, low.above(), high, Blocks.WATER.defaultBlockState());
            level.setBlock(plank, Blocks.OAK_PLANKS.defaultBlockState(), 2);
            var wreck = new BoundingBox(plank.getX() - 1, plank.getY(), plank.getZ() - 1, plank.getX() + 1, plank.getY() + 2, plank.getZ() + 1);
            // The mound of a reef is off its middle, so the middle stands at a corner of the chunk.
            boolean laid = ReefsFeature.lay(level, new Reefs.Reef(977, kind, DEEP), low.offset(15, 0, 8), low.getX(), low.getZ(), List.of(wreck));
            int rock = 0, own = 0, grown = 0;
            for (BlockPos p : BlockPos.betweenClosed(low, high)) {
                BlockState s = level.getBlockState(p);
                if (s.is(Blocks.WATER) || s.is(Blocks.SAND) || p.equals(plank)) continue;
                helper.assertTrue(!wreck.isInside(new BlockPos(p.getX(), plank.getY(), p.getZ())), "Nothing over the wreck: " + s + " at " + p);
                if (s.isSolidRender(level, p)) {
                    rock++;
                    helper.assertTrue(p.getY() < low.getY() + DEEP - Reefs.OVER, "Under the surface: " + p);
                    continue;
                }
                grown++;
                helper.assertTrue(s.canSurvive(level, p) && s.getFluidState().getType() == Fluids.WATER, "It lives, in water: " + s + " at " + p);
                if (s.getBlock() instanceof ReefLife.Growth) own++;
                if (s.is(ReefLife.TEAL_ANEMONE.get())) helper.assertTrue(s.getLightEmission(level, p) > 0, "It glows");
            }
            helper.assertTrue(laid && rock > 60 && grown > 15 && own > 0, kind + " has rock, life and some of ours: " + rock + ", " + grown + ", " + own);
            helper.assertTrue(level.getBlockState(plank).is(Blocks.OAK_PLANKS), "The wreck is whole");
            for (int i = 0; i <= DEEP; i++) for (int j = -1; j <= 16; j++)
                helper.assertTrue(level.getBlockState(low.offset(-1, i, j)).is(Blocks.GLASS) && level.getBlockState(low.offset(16, i, j)).is(Blocks.GLASS)
                        && level.getBlockState(low.offset(j, i, -1)).is(Blocks.GLASS) && level.getBlockState(low.offset(j, i, 16)).is(Blocks.GLASS), "Nothing outside its chunk");
        }
        fill(level, wall, roof, Blocks.AIR.defaultBlockState());
        helper.succeed();
    }
}
