package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.tidepool.SeaFlora;
import dev.primordia.core.tidepool.SeaSculpt;
import dev.primordia.core.tidepool.SeaZoom;
import dev.primordia.neoforge.Primordia;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The seabed at a Spawnling's size, in shapes instead of flat cards ({@link SeaSculpt}): fine sand, algae that sway and
 * lean out of the way, corals, fans, sponges, stones and shells. It is built in patches off the game's thread, kept on
 * the graphics card, and only touched again when its blocks change or it comes much closer or goes much further away.
 */
final class PoolGarden {
    private PoolGarden() {}

    private static final ResourceLocation GROUND = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/misc/pool_ground.png");
    /** Blocks along a patch's side, and how near a patch must be to be built with all its pieces. */
    private static final int PATCH = 4, FINE = 5;

    /** One block of seabed: where, what lies on it, and the light over it. {@code grows}: nothing but water stands on it. */
    record Plot(int x, int y, int z, int sand, int light, boolean grows) {}

    private static final class Patch {
        final BlockPos at;
        int made = -1, wanted;
        VertexBuffer mesh;
        CompletableFuture<float[]> work;
        int workOf;

        Patch(BlockPos at) { this.at = at; }

        void close() {
            if (mesh != null) mesh.close();
            mesh = null;
            made = -1;
        }
    }

    private static final Map<Long, Patch> PATCHES = new HashMap<>();
    private static ShaderInstance shader;

    /** Whether the shapes can be drawn: their shader loaded. */
    static boolean ready() {
        return shader != null;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Shaders {
        private Shaders() {}

        @SubscribeEvent
        static void shaders(RegisterShadersEvent e) throws IOException {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "pool_garden"), DefaultVertexFormat.NEW_ENTITY), s -> shader = s);
        }
    }

    /** The colour of fine sand on this block, or -1 for a block that keeps its own face. */
    private static int sand(BlockState s) {
        if (s.is(Blocks.SAND) || s.is(Blocks.SUSPICIOUS_SAND)) return 0xE4D6A8;
        if (s.is(Blocks.RED_SAND)) return 0xC87038;
        if (s.is(Blocks.GRAVEL) || s.is(Blocks.SUSPICIOUS_GRAVEL)) return 0x958F8C;
        return -1;
    }

    /** What the garden stands on at a block of seabed, or null if there is nothing to draw there. */
    static Plot plot(Level level, BlockPos at, BlockState bed) {
        BlockState over = level.getBlockState(at.above());
        boolean grows = over.is(Blocks.WATER);
        int sand = sand(bed);
        if (!grows && sand < 0) return null;
        return new Plot(at.getX(), at.getY(), at.getZ(), sand, LevelRenderer.getLightColor(level, at.above()), grows);
    }

    /** Takes in the seabed round the eyes: patches that changed are built again, and those left behind are let go. */
    static void update(List<Plot> plots, BlockPos eye) {
        Map<Long, List<Plot>> by = new HashMap<>();
        for (Plot p : plots) by.computeIfAbsent(BlockPos.asLong(Math.floorDiv(p.x, PATCH), Math.floorDiv(p.y, PATCH), Math.floorDiv(p.z, PATCH)), k -> new ArrayList<>()).add(p);
        PATCHES.entrySet().removeIf(e -> {
            if (by.containsKey(e.getKey())) return false;
            e.getValue().close();
            return true;
        });
        by.forEach((key, list) -> {
            Patch patch = PATCHES.computeIfAbsent(key, k -> new Patch(new BlockPos(BlockPos.getX(k) * PATCH, BlockPos.getY(k) * PATCH, BlockPos.getZ(k) * PATCH)));
            double dx = patch.at.getX() + PATCH / 2.0 - eye.getX(), dz = patch.at.getZ() + PATCH / 2.0 - eye.getZ();
            boolean fine = dx * dx + dz * dz < (FINE + 2) * (FINE + 2);
            patch.wanted = (list.hashCode() * 31 + (fine ? 1 : 0)) & 0x7FFFFFFF;
            if (patch.wanted == patch.made || patch.work != null) return;
            patch.workOf = patch.wanted;
            patch.work = CompletableFuture.supplyAsync(() -> sculpt(list, patch.at, fine), Util.backgroundExecutor());
        });
    }

    private static float[] sculpt(List<Plot> plots, BlockPos at, boolean fine) {
        SeaSculpt s = new SeaSculpt();
        // The sand first: what stands on it has roots, and it has none.
        for (Plot p : plots) {
            double x = p.x - at.getX(), y = p.y + 1 - at.getY(), z = p.z - at.getZ();
            if (p.sand >= 0) s.sand(x, y + 0.003, z, Math.floorMod(p.x * 7 + p.z * 13, 4), p.sand, p.light);
        }
        for (Plot p : plots) {
            double x = p.x - at.getX(), y = p.y + 1 - at.getY(), z = p.z - at.getZ();
            if (p.grows) for (SeaFlora.Tuft t : SeaFlora.tufts(p.x, p.y, p.z)) {
                s.root(x + t.dx(), (int) y, z + t.dz(), SeaZoom.rank(t));
                s.tuft(t, x + t.dx(), y, z + t.dz(), p.light, fine);
            }
        }
        return s.corners();
    }

    static void clear() {
        PATCHES.values().forEach(Patch::close);
        PATCHES.clear();
    }

    /** Puts at most one finished patch a frame on the graphics card. */
    private static void upload() {
        for (Patch p : PATCHES.values()) {
            if (p.work == null || !p.work.isDone()) continue;
            float[] c = p.work.isCompletedExceptionally() ? new float[0] : p.work.join();
            p.work = null;
            p.made = p.workOf;
            if (c.length == 0) {
                if (p.mesh != null) p.mesh.close();
                p.mesh = null;
                return;
            }
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            for (int i = 0; i < c.length; i += SeaSculpt.STRIDE)
                b.addVertex(c[i], c[i + 1], c[i + 2]).setColor(c[i + 3], c[i + 4], c[i + 5], 1f).setUv(c[i + 6], c[i + 7]).setUv1((int) c[i + 12], (int) c[i + 13]).setLight((int) c[i + 8]).setNormal(c[i + 9], c[i + 10], c[i + 11]);
            MeshData mesh = b.build();
            if (mesh == null) return;
            if (p.mesh == null) p.mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            p.mesh.bind();
            p.mesh.upload(mesh);
            VertexBuffer.unbind();
            return;
        }
    }

    /** Draws the garden, after the world's own bodies. {@code glow}: how much its tips shine by themselves, 0 to 1. */
    static void draw(RenderLevelStageEvent e, float seconds, float glow) {
        upload();
        Minecraft mc = Minecraft.getInstance();
        if (PATCHES.isEmpty() || shader == null || mc.player == null) return;
        Vec3 cam = e.getCamera().getPosition(), me = mc.player.getPosition(e.getPartialTick().getGameTimeDeltaPartialTick(false)).add(0, mc.player.getBbHeight() / 2, 0).subtract(cam);
        Matrix4f view = e.getModelViewMatrix(), lens = e.getProjectionMatrix();
        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, GROUND);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        shader.safeGetUniform("PoolTime").set(seconds);
        shader.safeGetUniform("Swimmer").set((float) me.x, (float) me.y, (float) me.z);
        shader.safeGetUniform("NightGlow").set(glow);
        double zoom = PoolView.zoom(e.getPartialTick().getGameTimeDeltaPartialTick(false));
        shader.safeGetUniform("Zoom").set((float) zoom, (float) SeaZoom.share(zoom));
        var seen = e.getFrustum();
        for (Patch p : PATCHES.values()) {
            if (p.mesh == null || !seen.isVisible(new net.minecraft.world.phys.AABB(p.at).expandTowards(PATCH - 1, PATCH, PATCH - 1).inflate(0.5 * zoom))) continue;
            if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set((float) (p.at.getX() - cam.x), (float) (p.at.getY() - cam.y), (float) (p.at.getZ() - cam.z));
            p.mesh.bind();
            p.mesh.drawWithShader(view, lens, shader);
        }
        VertexBuffer.unbind();
        if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0f, 0f, 0f);
        RenderSystem.enableCull();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
    }
}
