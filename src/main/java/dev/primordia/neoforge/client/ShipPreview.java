package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** A ship drawn on a screen, the same faces and textures as the ship in the world: the Shipyard's and the galaxy map's. */
public final class ShipPreview {
    private ShipPreview() {}

    /**
     * Draws {@code d} framed in the box, turned {@code yaw} degrees and tipped {@code pitch} degrees down, its trim in
     * {@code paint}. Returns the transform from ship space (blocks) to the screen, for marking spots on it.
     */
    public static org.joml.Matrix4f draw(GuiGraphics g, ShipLayout d, int x0, int y0, int x1, int y1, float yaw, float pitch, int paint) {
        return draw(g, d, x0, y0, x1, y1, yaw, pitch, paint, 1);
    }

    /** As {@link #draw}, {@code zoom} times as large. */
    public static org.joml.Matrix4f draw(GuiGraphics g, ShipLayout d, int x0, int y0, int x1, int y1, float yaw, float pitch, int paint, float zoom) {
        ShipMesh.Frame f = ShipMesh.model(d).frame();
        double reach = Math.hypot(f.hl() + 0.2, f.hw() + 0.2), high = f.high() * (d.vehicle() ? ShipLayout.VEHICLE_TALL : 1);
        double rad = Math.toRadians(pitch);
        double tall = high * Math.cos(rad) + reach * Math.sin(rad) * 2;
        float scale = (float) Math.min((x1 - x0) * 0.92 / (2 * reach), (y1 - y0) * 0.8 / Math.max(1, tall)) * zoom;
        int cx = (x0 + x1) / 2;
        // The ship's middle sits at the middle of the box, whatever the zoom.
        float groundY = (float) ((y0 + y1) / 2.0 + high / 2 * scale * Math.cos(rad));

        g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, groundY, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, d.vehicle() ? ShipLayout.VEHICLE_TALL : 1, 1);
        Lighting.setupForEntityInInventory();
        ShipClient.ShipRenderer.draw(d, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, paint);
        g.flush();
        Lighting.setupFor3DItems();
        org.joml.Matrix4f m = new org.joml.Matrix4f(ps.last().pose());
        ps.popPose();
        g.disableScissor();
        return m;
    }

    /** A vehicle or a ship in its own colours centred on (cx, cy) in a square of {@code size}, for a picture that is kept ({@code Pictures}). */
    static void still(GuiGraphics g, ShipLayout d, int cx, int cy, int size, int paint) {
        ShipMesh.Frame f = ShipMesh.model(d).frame();
        double tall = d.vehicle() ? ShipLayout.VEHICLE_TALL : 1, high = f.high() * tall, rad = Math.toRadians(26), a = Math.toRadians(35);
        double wide = 2 * (f.hl() * Math.sin(a) + f.hw() * Math.cos(a)), up = high * Math.cos(rad) + 2 * (f.hl() * Math.cos(a) + f.hw() * Math.sin(a)) * Math.sin(rad);
        float scale = (float) (size / Math.max(1, Math.max(wide, up)));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 300);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-26));
        ps.mulPose(Axis.YP.rotationDegrees(215));
        ps.scale(-1, (float) tall, 1);
        ps.translate(0, -f.high() / 2, 0);
        Lighting.setupForEntityInInventory();
        ShipClient.ShipRenderer.draw(d, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, paint);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }

    /** How near the viewer a step across, up and along the ship comes, seen from these angles as {@link #build} draws it. */
    static float nearness(float yaw, float pitch, float x, float y, float z) {
        var m = new org.joml.Matrix4f().scale(1, 1, -1).rotate(Axis.ZP.rotationDegrees(180)).rotate(Axis.XP.rotationDegrees(-pitch))
                .rotate(Axis.YP.rotationDegrees(yaw)).scale(-1, 1, 1);
        return m.transformDirection(new org.joml.Vector3f(x, y, z)).z();
    }

    /** A ship, or a part of one, and how solid it is drawn. */
    record Layer(ShipLayout ship, float alpha) {}

    /** A flat square of one colour in the build space: its corners, x, y and z in cells. */
    record Plate(float[] at, int argb) {
        /** Both its faces. */
        void draw(com.mojang.blaze3d.vertex.VertexConsumer to, org.joml.Matrix4f grid) {
            for (int way = 0; way < 2; way++) for (int k = 0; k < 4; k++) {
                int c = (way == 0 ? k : 3 - k) * 3;
                to.addVertex(grid, at[c], at[c + 1], at[c + 2]).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }

    /**
     * Draws ships at {@code scale} pixels a block with the point {@code focus} of their build space, in cells, at (cx, cy),
     * inside the box. A ship stays where it is on the grid whatever is added to it. Solid layers come first. Returns the transform from the build
     * space, in cells, to the screen; a larger z is nearer.
     *
     * @param tall  how much higher its cells are than a ship's: {@link ShipLayout#VEHICLE_TALL} for a vehicle, else 1
     * @param pilot draws whoever sits in it, with the pose at the build space's corner, a cell a unit; or null
     */
    static org.joml.Matrix4f build(GuiGraphics g, java.util.List<Layer> layers, java.util.List<Plate> plates, int cx, int cy, int x0, int y0, int x1, int y1, float yaw, float pitch, float scale, float[] focus, float tall, int paint, java.util.function.Consumer<PoseStack> pilot) {
        g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 200);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        float cell = (float) ShipLayout.ACROSS, up = (float) ShipLayout.UP * tall;
        ps.scale(cell, up, cell);
        ps.translate(-focus[0], -focus[1], -focus[2]);
        org.joml.Matrix4f grid = new org.joml.Matrix4f(ps.last().pose());
        Lighting.setupForEntityInInventory();
        if (pilot != null) { // before the glass
            ps.pushPose();
            pilot.accept(ps);
            ps.popPose();
            g.flush();
            Lighting.setupForEntityInInventory();
        }
        for (Layer l : layers) if (l.alpha >= 1) layer(g, l, paint);
        plates(g, grid, plates, true); // a see-through one hides whatever is drawn under it later
        plates(g, grid, plates, false);
        for (Layer l : layers) if (l.alpha < 1) layer(g, l, paint);
        Lighting.setupFor3DItems();
        ps.popPose();
        g.disableScissor();
        return grid;
    }

    private static void plates(GuiGraphics g, org.joml.Matrix4f grid, java.util.List<Plate> plates, boolean solid) {
        var sheet = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.textBackground());
        for (Plate p : plates) if (p.argb >>> 24 == 255 == solid) p.draw(sheet, grid);
        g.flush();
    }

    /** How far the gear and the ramp are folded up in the Shipyard's view, 0 to 1: the Test button plays them. */
    static float gear, ramp;

    private static void layer(GuiGraphics g, Layer l, int paint) {
        if (l.ship.modules().isEmpty()) return;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.scale(1 / (float) ShipLayout.ACROSS, 1 / (float) ShipLayout.UP, 1 / (float) ShipLayout.ACROSS);
        float[] o = ShipMesh.model(l.ship).origin();
        ps.translate(-o[0] / 16f, -o[1] / 16f, -o[2] / 16f);
        if (l.alpha >= 1) ShipClient.ShipRenderer.draw(l.ship, ps, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, paint, gear, ramp);
        else {
            // Only what is nearest of it, so that its own insides don't show through.
            com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, l.alpha);
            ShipClient.ShipRenderer.faint(l.ship, ps, g.bufferSource(), paint);
        }
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, 1);
        ps.popPose();
    }

    /**
     * Draws {@code d} about {@code length} pixels long with its middle at a spot, seen from {@code pitch} degrees above,
     * its nose {@code bearing} degrees round to the right from straight away and rolled {@code bank} degrees.
     */
    static void fly(GuiGraphics g, ShipLayout d, double x, double y, float length, float bearing, float pitch, float bank, int paint) {
        float scale = (float) (length / (2 * ShipMesh.model(d).frame().hl()));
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
