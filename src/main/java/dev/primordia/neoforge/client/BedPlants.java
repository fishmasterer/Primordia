package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.neoforge.voyage.Beds;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;

/**
 * What grows in the Greenhouse's beds: the game's own plants, small, a few at first and all of them once they are ripe. A sapling is
 * drawn as the tree it is going to be. {@link GrowScreen} draws them the same way.
 */
final class BedPlants implements BlockEntityRenderer<Beds.BedEntity> {
    /** How high the soil is over the floor. */
    static final double SOIL = 9.9 / 16;

    BedPlants(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(Beds.BedEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState s = be.getBlockState();
        if (be.item().isEmpty() || !s.hasProperty(Beds.HALF)) return;
        pose.pushPose();
        pose.translate(0.5, SOIL, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - s.getValue(Interiors.PanelBlock.FACING).toYRot()));
        pose.translate(s.getValue(Beds.HALF) == GrowBeds.Half.SHIFTED ? 0.5 : 0, 0, -0.05);
        bed(pose, buffers, be.item(), be.grown(), LightTexture.pack(15, LightTexture.sky(light))); // right under its lamp
        pose.popPose();
    }

    /** The middle bed and the trees reach out of their block. */
    @Override
    public AABB getRenderBoundingBox(Beds.BedEntity be) {
        BlockPos at = be.getBlockPos();
        return new AABB(at).inflate(1, 0, 1).expandTowards(0, 1.5, 0);
    }

    /** A whole bed of one plant, from the middle of its soil: the wall is to the north. */
    static void bed(PoseStack pose, MultiBufferSource buffers, ItemStack st, double grown, int light) {
        if (tree(st)) {
            plant(pose, buffers, st, 0, 0, 0.3 + 0.7 * grown, grown, light, 0);
            return;
        }
        boolean large = large(st);
        int all = large ? 4 : GrowBeds.HARVEST, n = Math.max(1, (int) Math.round(all * (0.25 + 0.75 * grown)));
        for (int i = 0; i < n; i++) {
            // From the middle outward, in two rows, each a little out of line.
            int k = large ? new int[]{1, 2, 0, 3}[i] : new int[]{2, 5, 3, 4, 1, 6, 0, 7}[i];
            double x = large ? (k - 1.5) * 0.25 : (k / 2 - 1.5) * 0.27, z = (k % 2 == 0 ? -0.16 : 0.18) + 0.02 * (k * 7 % 3);
            plant(pose, buffers, st, x, z, (large ? 0.62 : 0.6) * (0.55 + 0.45 * grown), grown, light, k * 37 % 23 - 11);
        }
    }

    private static boolean tree(ItemStack st) {
        return st.getItem() instanceof BlockItem b && b.getBlock().defaultBlockState().is(BlockTags.SAPLINGS);
    }

    private static boolean large(ItemStack st) {
        BlockState s = shown(st, 1);
        return s.getBlock() instanceof DoublePlantBlock || s.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.AZALEA) || s.is(Blocks.FLOWERING_AZALEA);
    }

    /** How high one plant is drawn that is drawn at size 1, for a name over it. */
    static double high(ItemStack st) {
        return tree(st) ? 1.35 : shown(st, 1).getBlock() instanceof DoublePlantBlock ? 1.9 : 1;
    }

    /** The block a plant is drawn as, so far grown. */
    private static BlockState shown(ItemStack st, double grown) {
        BlockState s = st.is(Items.MELON_SLICE) ? Blocks.MELON.defaultBlockState() : st.getItem() instanceof BlockItem b ? b.getBlock().defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState();
        if (s.hasProperty(BlockStateProperties.BERRIES)) s = s.setValue(BlockStateProperties.BERRIES, grown > 0.6);
        for (Property<?> p : s.getProperties()) if (p instanceof IntegerProperty age && p.getName().equals("age") && !s.is(Blocks.CACTUS) && !s.is(Blocks.SUGAR_CANE))
            return s.setValue(age, age.getPossibleValues().stream().mapToInt(i -> i).max().orElse(0) * (int) Math.round(grown * 4) / 4);
        return s;
    }

    /** One plant with its foot at a place, so large, turned so many degrees. */
    static void plant(PoseStack pose, MultiBufferSource buffers, ItemStack st, double x, double z, double size, double grown, int light, float turn) {
        pose.pushPose();
        pose.translate(x, 0, z);
        pose.scale((float) size, (float) size, (float) size);
        if (tree(st)) tree(pose, buffers, st, light);
        else {
            BlockState s = shown(st, grown);
            boolean tall = s.getBlock() instanceof DoublePlantBlock, cube = s.isSolidRender(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (cube) pose.scale(0.55f, 0.55f, 0.55f);
            pose.mulPose(Axis.YP.rotationDegrees(turn - (tall ? 90 : 0))); // a sunflower looks to the east of its own block
            pose.translate(-0.5, 0, -0.5);
            one(pose, buffers, tall ? s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER) : s, light);
            if (tall && grown > 0.35) {
                pose.translate(0, 1, 0);
                one(pose, buffers, s.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), light);
            }
        }
        pose.popPose();
    }

    /** A small tree of the wood its sapling is: a trunk, a branch and five heaps of leaves. A wood with no leaves of its name stays a sapling. */
    private static void tree(PoseStack pose, MultiBufferSource buffers, ItemStack st, int light) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(st.getItem());
        String wood = id.getPath().replace("_sapling", "").replace("_propagule", "");
        Block log = BuiltInRegistries.BLOCK.get(id.withPath(wood + "_log")), leaves = BuiltInRegistries.BLOCK.get(id.withPath(wood + "_leaves"));
        if (log == Blocks.AIR || leaves == Blocks.AIR) {
            box(pose, buffers, ((BlockItem) st.getItem()).getBlock().defaultBlockState(), 0, 0.5, 0, 1, 1, light);
            return;
        }
        box(pose, buffers, log.defaultBlockState(), 0, 0.31, 0, 0.14, 0.62, light);
        for (double[] h : HEAPS) box(pose, buffers, leaves.defaultBlockState(), h[0], h[1], h[2], h[3], h[3], light);
    }

    /** The middle of each heap of leaves, and how large it is. */
    private static final double[][] HEAPS = {{0, 0.76, 0, 0.6}, {0.05, 1.05, 0.1, 0.44}, {0.32, 0.68, -0.05, 0.36}, {-0.32, 0.72, 0.12, 0.34}, {-0.08, 1.24, -0.04, 0.32}};

    private static void box(PoseStack pose, MultiBufferSource buffers, BlockState s, double x, double y, double z, double wide, double high, int light) {
        pose.pushPose();
        pose.translate(x - wide / 2, y - high / 2, z - wide / 2);
        pose.scale((float) wide, (float) high, (float) wide);
        one(pose, buffers, s, light);
        pose.popPose();
    }

    private static void one(PoseStack pose, MultiBufferSource buffers, BlockState s, int light) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }
}
