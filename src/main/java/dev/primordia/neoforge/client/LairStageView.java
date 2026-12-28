package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.LairStage;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;

/**
 * Draws a {@link LairStage} high over the world, where nothing of it is in sight. It never changes, so it lies ready on the graphics card, and
 * is drawn as the game draws its own blocks: the hour of the day falls on it, and its fire and torches light it at night.
 */
final class LairStageView implements AutoCloseable {
    /** How far over the top of the world it is: further than anything there is drawn. */
    private static final int OVER = 260;

    private final LairStage stage;
    private final Vec3 fire;
    private final Blocky blocks;
    /** Whole blocks and those with holes, and the water. */
    @Nullable private VertexBuffer firm, water;

    /** @param near where the real fire is: the stage is right above it */
    LairStageView(Level level, BlockPos near, ArenaLand land) {
        stage = LairStage.of(land);
        fire = new Vec3(near.getX() + 0.5, level.getMaxBuildHeight() + OVER, near.getZ() + 0.5);
        blocks = new Blocky(stage, level);
    }

    /** The spot on its ground where the fire is. */
    Vec3 fire() { return fire; }

    /** The light at a spot of the world that is on it. */
    int light(Vec3 at) {
        BlockPos p = BlockPos.containing(at.subtract(fire).add(0.5, 0, 0.5));
        return LightTexture.pack(blocks.getBrightness(LightLayer.BLOCK, p), blocks.getBrightness(LightLayer.SKY, p));
    }

    void drawFirm(Vec3 cam) {
        if (firm == null) build();
        draw(firm, RenderType.cutoutMipped(), cam);
    }

    /** After everybody on it, so that they are seen through it. */
    void drawWater(Vec3 cam) { if (water != null) draw(water, RenderType.translucent(), cam); }

    private void draw(VertexBuffer what, RenderType type, Vec3 cam) {
        type.setupRenderState();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false); // with the best graphics water is kept for a picture that is not begun yet
        ShaderInstance shader = RenderSystem.getShader();
        if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set((float) (fire.x - 0.5 - cam.x), (float) (fire.y - cam.y), (float) (fire.z - 0.5 - cam.z));
        what.bind();
        what.drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), shader);
        VertexBuffer.unbind();
        if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0f, 0f, 0f);
        type.clearRenderState();
    }

    private void build() {
        var draws = Minecraft.getInstance().getBlockRenderer();
        RandomSource dice = RandomSource.create();
        try (var room = new ByteBufferBuilder(RenderType.BIG_BUFFER_SIZE); var wet = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE)) {
            BufferBuilder solid = new BufferBuilder(room, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK), fluid = new BufferBuilder(wet, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            PoseStack pose = new PoseStack();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = -LairStage.HALF; x < LairStage.HALF; x++) for (int z = -LairStage.HALF; z < LairStage.HALF; z++) for (int y = LairStage.LOW; y <= LairStage.HIGH; y++) {
                BlockState s = blocks.getBlockState(p.set(x, y, z));
                if (s.isAir()) continue;
                if (!s.getFluidState().isEmpty()) draws.renderLiquid(p, blocks, new Moved(fluid, x - (x & 15), y - (y & 15), z - (z & 15)), s, s.getFluidState());
                if (s.getRenderShape() != RenderShape.MODEL) continue;
                var model = draws.getBlockModel(s);
                pose.pushPose();
                pose.translate(x, y, z);
                long seed = s.getSeed(p);
                dice.setSeed(seed);
                for (RenderType t : model.getRenderTypes(s, dice, ModelData.EMPTY)) {
                    dice.setSeed(seed);
                    draws.renderBatched(s, p, blocks, pose, solid, true, dice, ModelData.EMPTY, t);
                }
                pose.popPose();
            }
            firm = upload(solid.build());
            water = upload(fluid.build());
            VertexBuffer.unbind();
        }
    }

    @Nullable
    private static VertexBuffer upload(@Nullable MeshData mesh) {
        if (mesh == null) return null;
        VertexBuffer b = new VertexBuffer(VertexBuffer.Usage.STATIC);
        b.bind();
        b.upload(mesh); // which closes it
        return b;
    }

    @Override
    public void close() {
        if (firm != null) firm.close();
        if (water != null) water.close();
        firm = water = null;
    }

    /** The blocks of the stage as the game asks a level for them, with the fire over the block at 0, -1, 0. */
    private static final class Blocky implements BlockAndTintGetter {
        private final LairStage stage;
        private final Level level;
        private final BlockState[] states;
        private final Biome biome;

        Blocky(LairStage stage, Level level) {
            this.stage = stage;
            this.level = level;
            states = stage.palette().stream().map(Blocky::state).toArray(BlockState[]::new);
            biome = level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, stage.land().biome())));
        }

        private static BlockState state(String name) {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name, false).blockState();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                throw new IllegalArgumentException("No block " + name, e);
            }
        }

        @Override public BlockState getBlockState(BlockPos at) { return at.getY() < LairStage.LOW ? Blocks.STONE.defaultBlockState() : states[stage.number(at.getX(), at.getY(), at.getZ())]; }
        @Override public FluidState getFluidState(BlockPos at) { return getBlockState(at).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos at) { return null; }
        @Override public float getShade(Direction side, boolean shade) { return level.getShade(side, shade); }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Override public int getBrightness(LightLayer of, BlockPos at) { return of == LightLayer.SKY ? stage.open() ? 15 : 0 : LairStage.glow(at.getX(), at.getY(), at.getZ()); }
        @Override public int getBlockTint(BlockPos at, ColorResolver colour) { return colour.getColor(biome, at.getX(), at.getZ()); }
        @Override public int getHeight() { return LairStage.HIGH - LairStage.LOW + 1; }
        @Override public int getMinBuildHeight() { return LairStage.LOW; }
    }

    /** The game lays water within the sixteen blocks of its section: this puts it where it belongs. */
    private record Moved(VertexConsumer to, float x, float y, float z) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float vx, float vy, float vz) { to.addVertex(vx + x, vy + y, vz + z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { to.setColor(r, g, b, a); return this; }
        @Override public VertexConsumer setUv(float u, float v) { to.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { to.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { to.setUv2(u, v); return this; }
        @Override public VertexConsumer setNormal(float nx, float ny, float nz) { to.setNormal(nx, ny, nz); return this; }
    }
}
