package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.tidepool.SeaFlora;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The sea at Spawnling size, for Spawnlings only: a garden of micro-flora on the seabed ({@link SeaFlora}), plankton
 * specks drifting past, motes of glow in deep or dark water, and bubble streams from little vents. All of it is
 * client-side decoration: nothing is a block or an entity, and players of other stages see the ordinary sea.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SeaLifeClient {
    private SeaLifeClient() {}

    static final ResourceLocation FLORA = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/misc/sea_flora.png");

    /** The first kinds have a flat card each in the picture, for a sea without shapes. */
    private static final int CARDS = 4;

    private static boolean shapes() {
        return PoolGarden.ready() && PoolWater.rich();
    }

    /** A tuft placed in the world, with its packed light. */
    record Placed(SeaFlora.Tuft tuft, float x, float y, float z, int light) {}

    private static final List<Placed> GARDEN = new ArrayList<>();
    static final List<BlockPos> VENTS = new ArrayList<>();
    private static BlockPos gardenCentre;
    private static int gardenAge;

    static boolean active(Minecraft mc) {
        return mc.player != null && mc.level != null && !mc.player.isSpectator() && Stages.isSpawnling(mc.player);
    }

    // ---- particles -------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!active(mc) || mc.isPaused()) {
            GARDEN.clear();
            VENTS.clear();
            PoolGarden.clear();
            gardenCentre = null;
            return;
        }
        Level level = mc.level;
        var rng = level.random;
        BlockPos here = mc.player.blockPosition();
        if (gardenCentre == null || ++gardenAge > 40 || here.distManhattan(gardenCentre) > 3) rebuild(level, here);
        if (!mc.player.isEyeInFluid(FluidTags.WATER)) return;
        Vec3 eye = mc.player.getEyePosition();
        // The richer sea draws its own plankton and bubbles, at a Spawnling's size (PoolMotes).
        if (PoolWater.rich() && PoolView.on()) return;
        // Plankton: pale specks hanging in the water, thickest close to your eyes.
        for (int i = 0; i < SeaFlora.PLANKTON_PER_TICK; i++) {
            double r = SeaFlora.PLANKTON_RANGE;
            double x = eye.x + (rng.nextDouble() - 0.5) * 2 * r, y = eye.y + (rng.nextDouble() - 0.5) * r, z = eye.z + (rng.nextDouble() - 0.5) * 2 * r;
            if (!level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER)) continue;
            int c = SeaFlora.PLANKTON_COLORS[rng.nextInt(SeaFlora.PLANKTON_COLORS.length)];
            level.addParticle(new DustParticleOptions(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), 0.25f + rng.nextFloat() * 0.3f),
                    x, y, z, 0, 0, 0);
            if (rng.nextInt(2) == 0) level.addParticle(ParticleTypes.UNDERWATER, x, y, z, 0, 0, 0);
        }
        // In the dark (night or deep), a few motes glow.
        if (level.getMaxLocalRawBrightness(BlockPos.containing(eye)) < 8 && rng.nextInt(4) == 0)
            level.addParticle(ParticleTypes.GLOW, eye.x + (rng.nextDouble() - 0.5) * 6, eye.y + (rng.nextDouble() - 0.5) * 3, eye.z + (rng.nextDouble() - 0.5) * 6,
                    0, 0.005, 0);
        // Vents stream bubbles.
        if (mc.player.tickCount % 3 == 0)
            for (BlockPos v : VENTS)
                level.addParticle(ParticleTypes.BUBBLE, v.getX() + 0.5 + (rng.nextDouble() - 0.5) * 0.1, v.getY() + 1.02, v.getZ() + 0.5 + (rng.nextDouble() - 0.5) * 0.1,
                        0, 0.06 + rng.nextDouble() * 0.03, 0);
    }

    /** Seabed: a solid block with a flat top, under water. */
    static boolean seabed(Level level, BlockPos pos, BlockState state) {
        if (!state.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) return false;
        BlockState above = level.getBlockState(pos.above());
        return above.is(Blocks.WATER);
    }

    static void rebuild(Level level, BlockPos centre) {
        GARDEN.clear();
        VENTS.clear();
        PoolMotes.LAMPS.clear();
        gardenCentre = centre;
        gardenAge = 0;
        boolean shapes = shapes();
        List<PoolGarden.Plot> plots = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = SeaFlora.RANGE, ry = SeaFlora.RANGE_Y;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -ry; dy <= 1; dy++) {
                    m.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    if (shapes && s.isFaceSturdy(level, m, net.minecraft.core.Direction.UP) && level.getFluidState(m.above()).is(FluidTags.WATER)) {
                        PoolGarden.Plot plot = PoolGarden.plot(level, m, s);
                        if (plot != null) plots.add(plot);
                    }
                    if (!seabed(level, m, s)) continue;
                    int light = LevelRenderer.getLightColor(level, m.above());
                    for (SeaFlora.Tuft t : SeaFlora.tufts(m.getX(), m.getY(), m.getZ()))
                        if (shapes) PoolMotes.lamp(t, m);
                        else GARDEN.add(new Placed(t, (float) (m.getX() + t.dx()), m.getY() + 1, (float) (m.getZ() + t.dz()), light));
                    if (SeaFlora.vent(m.getX(), m.getY(), m.getZ())) VENTS.add(m.immutable());
                }
            }
        if (shapes) PoolGarden.update(plots, centre);
        else PoolGarden.clear();
    }

    // ---- the garden ------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!active(mc)) return;
        if (GARDEN.isEmpty()) {
            float at = (mc.player.tickCount + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
            PoolGarden.draw(e, at, (float) (0.9 * PoolView.glow()));
            return;
        }
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        float time = (mc.player.tickCount + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20f;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(FLORA);
        VertexConsumer vc = buffers.getBuffer(type);
        ps.pushPose();
        Matrix4f mat = ps.last().pose();
        int n = CARDS;
        double zoom = PoolView.zoom(e.getPartialTick().getGameTimeDeltaPartialTick(false)), share = dev.primordia.core.tidepool.SeaZoom.share(zoom);
        for (Placed p : GARDEN) {
            SeaFlora.Tuft t = p.tuft();
            if (t.kind().ordinal() >= CARDS) continue;
            float x = (float) (p.x() - cam.x), y = (float) (p.y() - cam.y), z = (float) (p.z() - cam.z);
            if (x * x + y * y + z * z > SeaFlora.RANGE * SeaFlora.RANGE) continue;
            double grown = dev.primordia.core.tidepool.SeaZoom.grown(share, dev.primordia.core.tidepool.SeaZoom.rank(t));
            if (grown <= 0) continue;
            float h = (float) (Math.min(0.32, t.height()) * zoom * grown), w = h * (t.kind() == SeaFlora.Kind.FROND ? 0.7f : 0.9f);
            // Fronds sway most, sponges barely.
            float sway = (float) Math.sin(time * 1.3 + t.phase()) * h * (t.kind() == SeaFlora.Kind.FROND ? 0.25f : 0.08f);
            float u0 = (float) t.kind().ordinal() / n, u1 = u0 + 1f / n;
            int rgb = t.rgb();
            int cr = rgb >> 16 & 255, cg = rgb >> 8 & 255, cb = rgb & 255;
            for (int q = 0; q < 2; q++) {
                // Two crossed cards, turned by the tuft's own phase so the garden doesn't line up.
                double a = t.phase() + q * Math.PI / 2;
                float ax = (float) Math.cos(a) * w / 2, az = (float) Math.sin(a) * w / 2;
                vertex(vc, mat, x - ax, y, z - az, cr, cg, cb, u0, 1, p.light());
                vertex(vc, mat, x + ax, y, z + az, cr, cg, cb, u1, 1, p.light());
                vertex(vc, mat, x + ax + sway, y + h, z + az, cr, cg, cb, u1, 0, p.light());
                vertex(vc, mat, x - ax + sway, y + h, z - az, cr, cg, cb, u0, 0, p.light());
            }
        }
        ps.popPose();
        buffers.endBatch(type);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float z, int r, int g, int b, float u, float v, int light) {
        vc.addVertex(m, x, y, z).setColor(r, g, b, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0, 1, 0);
    }
}
