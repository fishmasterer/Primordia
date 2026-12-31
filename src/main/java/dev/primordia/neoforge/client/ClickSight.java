package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.Tags;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What the Nightbellow's Click finds: the ores round its player and the floors of the caves, seen through the rock as the sound gets to them. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ClickSight extends RenderType {
    private ClickSight(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbles, boolean sorts, Runnable on, Runnable off) {
        super(name, format, mode, size, crumbles, sorts, on, off);
    }

    private static final RenderType THROUGH = create("primordia_click", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, false,
            CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    /** Blocks the sound gets on in a tick, and how long it all takes to fade. */
    private static final double SPEED = 1.2, FADES = 30;
    private static final int MOST_ORES = 400, MOST_FLOORS = 1600;

    private record Found(BlockPos at, double far, int colour, boolean ore) {}

    private static List<Found> found = List.of();
    private static ClientLevel in;
    private static long from;

    static void start(Minecraft mc) {
        in = mc.level;
        from = in.getGameTime();
        int r = (int) ApexMove.CLICK_ROUND;
        Vec3 eye = mc.player.getEyePosition();
        BlockPos at = mc.player.blockPosition();
        List<Found> ores = new ArrayList<>(), floors = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) {
            var s = in.getBlockState(b);
            if (s.is(Tags.Blocks.ORES)) add(ores, b, eye, colour(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath()), true);
            else if (s.isAir() && in.getBrightness(LightLayer.SKY, b) == 0 && in.getBlockState(b.below()).isSolidRender(in, b.below())) add(floors, b, eye, 0x6FD8E8, false);
        }
        found = new ArrayList<>(nearest(floors, MOST_FLOORS));
        found.addAll(nearest(ores, MOST_ORES)); // over the floors
    }

    private static void add(List<Found> to, BlockPos b, Vec3 eye, int colour, boolean ore) {
        double far = Math.sqrt(b.distToCenterSqr(eye));
        if (far <= ApexMove.CLICK_ROUND) to.add(new Found(b.immutable(), far, colour, ore));
    }

    private static List<Found> nearest(List<Found> all, int most) {
        all.sort(Comparator.comparingDouble(Found::far));
        return all.size() > most ? all.subList(0, most) : all;
    }

    private static int colour(String ore) {
        return ore.contains("coal") ? 0x7A8088 : ore.contains("iron") ? 0xE8B898 : ore.contains("copper") ? 0xE77C56 : ore.contains("gold") ? 0xFCE04B : ore.contains("redstone") ? 0xFF3A2A
                : ore.contains("lapis") ? 0x4A7CF0 : ore.contains("diamond") ? 0x5DECF5 : ore.contains("emerald") ? 0x2FE872 : ore.contains("quartz") ? 0xF4ECE4 : ore.contains("debris") ? 0xB07860 : 0xD8A8FF;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || found.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        double age = mc.level == null ? 0 : mc.level.getGameTime() - from + e.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (mc.level != in || age > ApexMove.CLICK_LASTS) {
            found = List.of();
            in = null;
            return;
        }
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f to = pose.last().pose();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(THROUGH);
        double end = Math.min(1, (ApexMove.CLICK_LASTS - age) / FADES);
        for (Found f : found) {
            double since = age - f.far / SPEED;
            if (since < 0) continue;
            double shine = end * Math.min(1, since / 5);
            float x = f.at.getX(), y = f.at.getY(), z = f.at.getZ();
            if (!f.ore) flat(out, to, x + 0.08f, y + 0.02f, z + 0.08f, 0.84f, colour(f.colour, 0.16 * shine));
            else if (mc.level.getBlockState(f.at).is(Tags.Blocks.ORES)) box(out, to, x + 0.14f, y + 0.14f, z + 0.14f, 0.72f, f.colour, 0.55 * shine);
        }
        pose.popPose();
        buffers.endBatch(THROUGH);
    }

    private static int colour(int rgb, double alpha) { return (int) (255 * Math.clamp(alpha, 0, 1)) << 24 | rgb; }

    private static void flat(VertexConsumer out, Matrix4f to, float x, float y, float z, float w, int c) { quad(out, to, c, x, y, z, x + w, y, z, x + w, y, z + w, x, y, z + w); }

    private static void box(VertexConsumer out, Matrix4f to, float x, float y, float z, float w, int rgb, double alpha) {
        float a = x + w, b = y + w, c = z + w;
        int side = colour(rgb, alpha * 0.55), top = colour(rgb, alpha);
        quad(out, to, top, x, b, z, a, b, z, a, b, c, x, b, c);
        quad(out, to, side, x, y, z, a, y, z, a, y, c, x, y, c);
        quad(out, to, side, x, y, z, a, y, z, a, b, z, x, b, z);
        quad(out, to, side, x, y, c, a, y, c, a, b, c, x, b, c);
        quad(out, to, side, x, y, z, x, y, c, x, b, c, x, b, z);
        quad(out, to, side, a, y, z, a, y, c, a, b, c, a, b, z);
    }

    private static void quad(VertexConsumer out, Matrix4f to, int c, float... v) { for (int i = 0; i < 12; i += 3) out.addVertex(to, v[i], v[i + 1], v[i + 2]).setColor(c); }
}
