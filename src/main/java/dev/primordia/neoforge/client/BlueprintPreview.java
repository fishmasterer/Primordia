package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.work.Building;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.Optional;

/**
 * A finished building drawn in 3D inside a screen, from its blueprint's real blocks, for building and hut cards
 * (Sky: "show a preview of how the actual building will look like first"). It turns slowly by itself; dragging turns
 * it by hand ({@link #yaw}).
 */
public final class BlueprintPreview {
    private BlueprintPreview() {}

    /** The turn a card shows: a slow spin plus whatever the player dragged. */
    public static float yaw(float dragged) {
        long ms = net.minecraft.Util.getMillis();
        return dragged + (ms % 24000L) / 24000f * 360f;
    }

    /** Draws {@code bp} fitted into the box at {@code (x, y, w, h)}, turned {@code yawDeg}. */
    public static void render(GuiGraphics g, Blueprint bp, int x, int y, int w, int h, float yawDeg) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Blueprint.Placement p : bp.cells()) {
            if (p.isAir()) continue;
            minX = Math.min(minX, p.x()); maxX = Math.max(maxX, p.x());
            minY = Math.min(minY, p.y()); maxY = Math.max(maxY, p.y());
            minZ = Math.min(minZ, p.z()); maxZ = Math.max(maxZ, p.z());
        }
        if (minX > maxX) return;
        float sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        float span = (float) Math.sqrt(sx * sx + sz * sz);
        float scale = Math.min(w / (span * 1.05f), h / ((sy + span * 0.5f) * 1.05f));
        Minecraft mc = Minecraft.getInstance();
        var blocks = mc.getBlockRenderer();
        var buffers = g.bufferSource();
        PoseStack pose = g.pose();
        g.enableScissor(x, y, x + w, y + h);
        pose.pushPose();
        pose.translate(x + w / 2f, y + h / 2f, 150);
        pose.scale(scale, -scale, scale);
        pose.mulPose(Axis.XP.rotationDegrees(25));
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));
        pose.translate(-(minX + sx / 2f), -(minY + sy / 2f), -(minZ + sz / 2f));
        Lighting.setupFor3DItems();
        for (Blueprint.Placement p : bp.cells()) {
            if (p.isAir()) continue;
            Optional<BlockState> state = Building.stateOf(p.block());
            if (state.isEmpty()) continue;
            pose.pushPose();
            pose.translate(p.x(), p.y(), p.z());
            blocks.renderSingleBlock(dev.primordia.neoforge.tribe.Land.of(mc.level, mc.player.blockPosition(), state.get()), pose, buffers, 0xF000F0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
            pose.popPose();
        }
        g.flush();
        Lighting.setupForFlatItems();
        pose.popPose();
        g.disableScissor();
    }
}
