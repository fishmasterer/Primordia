package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TracksPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The tracks this player has found (docs/scouting.md): footprints on the ground, and what they tell while the player stands by them. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TracksClient {
    private TracksClient() {}

    /** Half the length of the stretch that shows, how far off it is drawn, and from how near it is read; all in blocks. */
    private static final double HALF = 14, DRAWN = 64, READ = 6;
    /** The tallest tree that tracks are looked for under. */
    private static final int TREE = 32;
    /** One foot after the other, and how far apart those who walked side by side are. */
    private static final double STRIDE = 0.9, ABREAST = 1.1;

    /** One foot: where, and how large. */
    private record Foot(double x, double z, double size) {}

    private record Shown(TracksPayload.Print print, List<Foot> feet) {}

    private static List<Shown> shown = List.of();

    static void set(TracksPayload msg) {
        shown = msg.prints().stream().map(p -> new Shown(p, feet(p))).toList();
    }

    static void clear() { shown = List.of(); }

    /** More of them where more went, up to six abreast. The same each time, for each track. */
    private static List<Foot> feet(TracksPayload.Print p) {
        Random r = new Random(Double.doubleToLongBits(p.x()) * 31 + Double.doubleToLongBits(p.z()));
        double yaw = Math.toRadians(p.yaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        int abreast = Math.max(1, Math.min(6, (int) Math.round(Math.sqrt(p.size()))));
        List<Foot> out = new ArrayList<>();
        for (int i = 0; i < abreast; i++) {
            double size = 0.16 + 0.08 * r.nextDouble(), row = (i - (abreast - 1) / 2.0) * ABREAST + 0.4 * (r.nextDouble() - 0.5), from = -HALF + STRIDE * r.nextDouble();
            int step = 0;
            for (double d = from; d < HALF; d += STRIDE, step++) {
                double side = row + (step % 2 == 0 ? 0.16 : -0.16), on = d + 0.15 * r.nextDouble();
                if (r.nextInt(6) != 0) out.add(new Foot(p.x() + fx * on + fz * side, p.z() + fz * on - fx * side, size));
            }
        }
        return out;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || shown.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = null;
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (Shown s : shown) {
            double far = Math.hypot(s.print.x() - cam.x, s.print.z() - cam.z);
            if (far > DRAWN) continue;
            if (out == null) out = buffers.getBuffer(RenderType.debugQuads());
            double yaw = Math.toRadians(s.print.yaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
            int alpha = (int) (170 * Math.min(1, (DRAWN - far) / 16));
            for (Foot f : s.feet) foot(out, pose.last().pose(), level, f, fx, fz, alpha << 24 | s.print.colour());
        }
        pose.popPose();
        if (out != null) buffers.endBatch(RenderType.debugQuads());
    }

    /** A pad and three toes, flat on the ground. */
    private static void foot(VertexConsumer out, Matrix4f at, ClientLevel level, Foot f, double fx, double fz, int colour) {
        // The game is told of no height that leaves the leaves out, so it is a few steps down from the top of a tree.
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(f.x), (int) Math.floor(f.z));
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos((int) Math.floor(f.x), y - 1, (int) Math.floor(f.z));
        for (int i = 0; i < TREE && over(level, below); i++) below.move(0, -1, 0);
        var ground = level.getBlockState(below);
        if (!ground.getFluidState().isEmpty()) return;
        var shape = ground.getCollisionShape(level, below);
        if (shape.isEmpty()) return;
        float h = (float) (below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + 0.015);
        quad(out, at, f.x, h, f.z, fx, fz, f.size, f.size, colour);
        for (int t = -1; t <= 1; t++) {
            double on = f.size * (t == 0 ? 1.75 : 1.5), side = t * f.size * 0.75;
            quad(out, at, f.x + fx * on + fz * side, h, f.z + fz * on - fx * side, fx, fz, f.size * 0.5, f.size * 0.25, colour);
        }
    }

    private static boolean over(ClientLevel level, BlockPos at) {
        var s = level.getBlockState(at);
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.getFluidState().isEmpty() && s.getCollisionShape(level, at).isEmpty();
    }

    private static void quad(VertexConsumer out, Matrix4f at, double x, float y, double z, double fx, double fz, double along, double across, int colour) {
        double ax = fx * along, az = fz * along, bx = fz * across, bz = -fx * across;
        out.addVertex(at, (float) (x - ax - bx), y, (float) (z - az - bz)).setColor(colour);
        out.addVertex(at, (float) (x - ax + bx), y, (float) (z - az + bz)).setColor(colour);
        out.addVertex(at, (float) (x + ax + bx), y, (float) (z + az + bz)).setColor(colour);
        out.addVertex(at, (float) (x + ax - bx), y, (float) (z + az - bz)).setColor(colour);
    }

    // ---- reading them -----------------------------------------------------------------------------------------------

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tracks"), TracksClient::hud);
        }
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (shown.isEmpty() || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        TracksPayload.Print near = null;
        double best = READ;
        for (Shown s : shown) {
            double yaw = Math.toRadians(s.print.yaw()), dx = mc.player.getX() - s.print.x(), dz = mc.player.getZ() - s.print.z();
            double along = Math.max(-HALF, Math.min(HALF, -Math.sin(yaw) * dx + Math.cos(yaw) * dz));
            double far = Math.hypot(dx + Math.sin(yaw) * along, dz - Math.cos(yaw) * along);
            if (far < best) {
                best = far;
                near = s.print;
            }
        }
        if (near == null || near.line().isEmpty()) return;
        try (Fine f = Fine.open(g)) {
            double y = f.h / 2 + 18;
            for (FormattedText line : Tidepool.font().getSplitter().splitLines(near.line(), 200, Style.EMPTY)) f.say(Component.literal(line.getString().strip()), f.w / 2, y += 11, Tidepool.TEXT, 0.5);
        }
    }
}
