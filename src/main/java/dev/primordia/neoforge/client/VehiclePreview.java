package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.List;

/** A design drawn in a GUI box, the same boxes and textures as the vehicle in the world, for the Workshop. */
public final class VehiclePreview {
    private VehiclePreview() {}

    /**
     * Draws {@code d} framed in the box, turned {@code yaw} degrees and tipped {@code pitch} degrees down. Returns the
     * transform from vehicle space to the screen, for marking spots on it.
     */
    public static org.joml.Matrix4f draw(GuiGraphics g, VehicleDesign d, int x0, int y0, int x1, int y1, float yaw, float pitch) {
        if (d.frame() != null) return ShipPreview.draw(g, d.frame().layout(), x0, y0, x1, y1, yaw, pitch, dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT.accent());
        double t = Util.getMillis() / 50.0;
        List<VehicleMesh.Piece> pieces = VehicleMesh.pieces(d, t, true, 0);
        // Frame on the reach of the boxes from the middle, so it fits at any turn.
        double reach = 0.5, high = 1;
        for (VehicleMesh.Piece p : pieces) {
            double r = Math.max(p.hx(), Math.max(p.hy(), p.hz()));
            reach = Math.max(reach, Math.hypot(Math.abs(p.x()) + r, Math.abs(p.z()) + r));
            high = Math.max(high, p.y() + r);
        }
        double rad = Math.toRadians(pitch);
        double tall = high * Math.cos(rad) + reach * Math.sin(rad) * 2;
        float scale = (float) Math.min((x1 - x0) * 0.92 / (2 * reach), (y1 - y0) * 0.8 / Math.max(1, tall));
        int cx = (x0 + x1) / 2;
        float groundY = (float) (y1 - (y1 - y0) * 0.1 - reach * Math.sin(rad) * scale);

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
        VehicleRenderer.drawAll(d, pieces, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, t);
        g.flush();
        Lighting.setupFor3DItems();
        org.joml.Matrix4f m = new org.joml.Matrix4f(ps.last().pose());
        ps.popPose();
        g.disableScissor();
        return m;
    }
}
