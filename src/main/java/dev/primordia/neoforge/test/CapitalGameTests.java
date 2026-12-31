package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.Livery;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.headquarters.CapitalBlocks;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** The empires' capital cities as they are in the game (docs/headquarters.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CapitalGameTests {
    private CapitalGameTests() {}

    /** Everything the capitals are drawn in is in the game with the states their plans name, and what a city's market sells is what it drops. */
    @GameTest(template = "floor", batch = "headquarters_blocks", timeoutTicks = 1200)
    public static void capitalsAreBuiltOfRealBlocks(GameTestHelper helper) {
        HqModels.Dress dress = new HqModels.Dress("red", 7);
        Set<String> wrong = new TreeSet<>(), seen = new HashSet<>();
        for (HqKind kind : Livery.SETS.keySet()) HqModels.plan(kind, dress).blocks().forEach((x, y, z, b) -> {
            if (!seen.add(b)) return;
            try {
                BlockState s = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), b, false).blockState();
                BlockState round = s;
                for (int i = 0; i < 4; i++) round = round.rotate(Rotation.CLOCKWISE_90);
                if (round != s) wrong.add(b + " turned all the way round");
            } catch (CommandSyntaxException e) {
                wrong.add(b + ": " + e.getMessage());
            }
        });
        helper.assertTrue(wrong.isEmpty(), "Not blocks: " + wrong);
        for (HqKind kind : Livery.SETS.keySet()) {
            List<Item> goods = CapitalBlocks.goods(kind);
            helper.assertTrue(goods.size() == Livery.PIECES.size(), "All of " + kind + "'s blocks are for sale: " + goods);
            for (Item i : goods) {
                BlockState s = ((BlockItem) i).getBlock().defaultBlockState();
                List<ItemStack> drops = Block.getDrops(s, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, new ItemStack(Items.IRON_PICKAXE));
                helper.assertTrue(drops.size() == 1 && drops.get(0).is(i), i + " drops itself, not " + drops);
            }
        }
        helper.succeed();
    }
}
