package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.CaptainGear;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Minerals in a real planet's rock, and what is crafted with them. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MineralGameTests {
    private MineralGameTests() {}

    /** Chunks each way that are looked over. */
    private static final int LOOK = 4;

    @GameTest(template = "floor", batch = "minerals", timeoutTicks = 60000)
    public static void aPlanetsMineralLiesInOpenRock(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = RuntimePlanetGameTests.look("Glow woods", "seams", 5, PlanetRecipe.Life.NONE).ofKind(Mineral.VIOLITE.world);
        PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
        helper.assertTrue(Minerals.of(level).equals(Optional.of(Mineral.VIOLITE)), "Strange highlands have violite: " + Minerals.of(level) + ", " + recipe.kind());
        int blocks = 0, chunks = 0;
        for (int cx = -LOOK; cx <= LOOK; cx++) for (int cz = -LOOK; cz <= LOOK; cz++) {
            var chunk = level.getChunk(cx, cz);
            int had = blocks;
            for (BlockPos pos : BlockPos.betweenClosed(cx << 4, level.getMinBuildHeight(), cz << 4, (cx << 4) + 15, level.getMaxBuildHeight() - 1, (cz << 4) + 15)) {
                BlockState s = chunk.getBlockState(pos);
                if (!(s.getBlock() instanceof Minerals.SeamBlock b)) continue;
                blocks++;
                helper.assertTrue(b.mineral == Mineral.VIOLITE, "Only its own mineral");
                boolean open = false;
                for (Direction d : Direction.values()) open |= !level.getBlockState(pos.relative(d)).isSolidRender(level, pos.relative(d));
                helper.assertTrue(open, "It shows, at " + pos);
                BlockPos above = pos.above();
                helper.assertFalse(level.canSeeSky(above) && level.getFluidState(above).isEmpty() && pos.getY() >= chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ()), "Never on the ground walked over, at " + pos);
            }
            if (blocks > had) chunks++;
        }
        int all = (2 * LOOK + 1) * (2 * LOOK + 1);
        System.out.println("Minerals: " + blocks + " blocks, in " + chunks + " of " + all + " chunks");
        helper.assertTrue(chunks >= all * 0.4 && blocks <= all * 15, "Seams in many chunks, and not everywhere: " + blocks + " blocks in " + chunks + " of " + all);
        var id = recipe.id();
        RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }

    private static ItemStack craft(GameTestHelper helper, Object... nine) {
        List<ItemStack> in = new ArrayList<>();
        for (Object o : nine) in.add(o instanceof ItemStack s ? s : o == null ? ItemStack.EMPTY : new ItemStack((Item) o));
        CraftingInput grid = CraftingInput.of(3, 3, in);
        return helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel()).map(r -> r.value().assemble(grid, helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }

    @GameTest(template = "floor", timeoutTicks = 100)
    public static void gearIsCraftedFromMinerals(GameTestHelper helper) {
        Item moon = Minerals.set(Mineral.MOONPEARL).piece().get(), red = Minerals.set(Mineral.CARNELITE).piece().get(), tide = Minerals.set(Mineral.TIDESTONE).piece().get();
        Item iron = Items.IRON_INGOT, gem = Items.DIAMOND;
        ItemStack one = craft(helper, tide, tide, moon, iron, Items.PISTON, iron, red, tide, tide);
        helper.assertTrue(ItemStack.isSameItemSameComponents(one, CaptainGear.of(GearRules.Kind.JUMP_PACK, 1)), "Any six pieces make a Jump Pack I: " + one + " " + one.getComponentsPatch());
        ItemStack two = craft(helper, moon, moon, moon, gem, one, gem, red, red, red);
        helper.assertTrue(ItemStack.isSameItemSameComponents(two, CaptainGear.of(GearRules.Kind.JUMP_PACK, 2)), "Three each of its two make it a II: " + two + " " + two.getComponentsPatch());
        helper.assertTrue(craft(helper, moon, moon, moon, gem, two, gem, red, red, red).isEmpty(), "And no further");
        helper.assertTrue(craft(helper, tide, tide, tide, gem, one, gem, red, red, red).isEmpty(), "Not from the wrong mineral");
        for (GearRules.Kind k : GearRules.Kind.values()) for (int t = 1; t <= 2; t++) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gear_" + k.id + "_" + t);
            ItemStack made = helper.getLevel().getRecipeManager().byKey(id).map(r -> r.value().getResultItem(helper.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
            helper.assertTrue(ItemStack.isSameItemSameComponents(made, CaptainGear.of(k, t)), id + " loads and makes it: " + made);
        }
        for (Mineral m : Mineral.values()) {
            var set = Minerals.set(m);
            Item stone = Items.COBBLESTONE, piece = set.piece().get();
            helper.assertTrue(craft(helper, stone, stone, stone, stone, piece, stone, stone, stone, stone).is(set.building().getFirst().get().asItem()), m + " makes its block");
            List<ItemStack> drops = Block.getDrops(set.seam().get().defaultBlockState(), helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, new ItemStack(Items.IRON_PICKAXE));
            helper.assertTrue(drops.size() == 1 && drops.getFirst().is(piece) && drops.getFirst().getCount() <= 2, m + "'s seam gives its pieces: " + drops);
            for (var b : set.building()) helper.assertTrue(!Block.getDrops(b.get().defaultBlockState(), helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, new ItemStack(Items.IRON_PICKAXE)).isEmpty(), b.getId() + " drops itself");
        }
        helper.succeed();
    }
}
