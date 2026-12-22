package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** A ship design drawn on a screen, the same faces and textures as the ship in the world: the Ship Editor's and the galaxy map's. */
public final class ShipPreview {
    private ShipPreview() {}

    /**
     * Draws {@code d} framed in the box, turned {@code yaw} degrees and tipped {@code pitch} degrees down, its trim in
     * {@code paint}. Returns the transform from ship space (blocks) to the screen, for marking spots on it.
     */
    public static org.joml.Matrix4f draw(GuiGraphics g, ShipDesign d, int x0, int y0, int x1, int y1, float yaw, float pitch, int paint) {
        return draw(g, d, x0, y0, x1, y1, yaw, pitch, paint, 1);
    }

    /** As {@link #draw}, {@code zoom} times as large. */
    public static org.joml.Matrix4f draw(GuiGraphics g, ShipDesign d, int x0, int y0, int x1, int y1, float yaw, float pitch, int paint, float zoom) {
        ShipMesh.Frame f = ShipMesh.frame(d.hull());
        double reach = Math.hypot(f.hl() + 0.6, f.hw() + 0.3), high = 1.7;
        double rad = Math.toRadians(pitch);
        double tall = high * Math.cos(rad) + reach * Math.sin(rad) * 2;
        float scale = (float) Math.min((x1 - x0) * 0.92 / (2 * reach), (y1 - y0) * 0.8 / Math.max(1, tall)) * zoom;
        int cx = (x0 + x1) / 2;
        // The ship's middle sits at the middle of the box, whatever the zoom.
        float groundY = (float) ((y0 + y1) / 2.0 + 0.7 * scale * Math.cos(rad));

        g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, groundY, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Lighting.setupForEntityInInventory();
        ShipClient.ShipRenderer.draw(d, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, paint);
        g.flush();
        Lighting.setupFor3DItems();
        org.joml.Matrix4f m = new org.joml.Matrix4f(ps.last().pose());
        ps.popPose();
        g.disableScissor();
        return m;
    }

    /**
     * Draws {@code d} about {@code length} pixels long with its middle at a spot, seen from {@code pitch} degrees above,
     * its nose {@code bearing} degrees round to the right from straight away and rolled {@code bank} degrees.
     */
    static void fly(GuiGraphics g, ShipDesign d, double x, double y, float length, float bearing, float pitch, float bank, int paint) {
        float scale = (float) (length / (2 * ShipMesh.frame(d.hull()).hl()));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 200);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(-bearing));
        ps.mulPose(Axis.ZP.rotationDegrees(bank));
        ps.scale(-1, 1, 1);
        ps.translate(0, -0.7, 0);
        Lighting.setupForEntityInInventory();
        ShipClient.ShipRenderer.draw(d, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, paint);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }
}
