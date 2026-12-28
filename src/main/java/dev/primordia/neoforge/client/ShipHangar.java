package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.civ.vehicle.PadCamera;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.HangarBay;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Draws a ship in its hangar over the whole of a screen ({@link ShipBuilderScreen}), through a lens of its own: the hall ({@link HangarBay}), the words
 * painted on its floor, and the ship. The hall never changes, so it lies ready on the graphics card. It is lit the same at any hour.
 */
final class ShipHangar implements AutoCloseable {
    private VertexBuffer hall;
    @Nullable private ShipClass builtFor;
    // All of these are eased.
    @Nullable private float[] foot, look;
    private double half, tall, away;
    @Nullable private double[] shift;

    /**
     * What there is to see.
     *
     * @param whole  what the view is fitted to
     * @param still  keeps the ship where it is, however it changes
     * @param spot   what to look at, in cells, or null for its middle
     * @param motion how far its gear and ramp are up, 0 to 1, and how bright its engines are
     * @param pilot  draws whoever sits in it, with the pose at the build space's corner, a cell a unit; or null
     */
    record Shot(ShipLayout whole, List<ShipPreview.Layer> layers, List<ShipPreview.Plate> plates, boolean still, @Nullable float[] spot, float yaw, float pitch, float zoom, HangarBay.Free free,
                float[] motion, @Nullable java.util.function.Consumer<PoseStack> pilot, int paint) {}

    /** How many pixels of a screen this high a cell takes at the ship. */
    float cell(int height) {
        return (float) (height * ShipLayout.ACROSS / (2 * Math.max(1, away) * Math.tan(Math.toRadians(HangarBay.FOV) / 2)));
    }

    /** Goes back to where the view is fitted at once. */
    void anew() {
        foot = look = null;
        shift = null;
        away = 0;
    }

    private void ease(Shot s, double aspect) {
        boolean first = foot == null;
        if (first) {
            foot = new float[]{ShipLayout.MIDDLE + 0.5f, 0, 3.5f};
            half = 9;
            tall = 5;
        }
        if (!s.whole.modules().isEmpty() && (first || !s.still)) {
            ShipMesh.Model m = ShipMesh.model(s.whole);
            float k = first ? 1 : 0.2f;
            float[] to = {-m.origin()[0] / 16f / (float) ShipLayout.ACROSS, -m.origin()[1] / 16f / (float) ShipLayout.UP, -m.origin()[2] / 16f / (float) ShipLayout.ACROSS};
            for (int i = 0; i < 3; i++) foot[i] += (to[i] - foot[i]) * k;
            half += (Math.max(4, Math.hypot(m.frame().hl(), m.frame().hw())) - half) * k;
            tall += (m.frame().high() - tall) * k;
        }
        float[] at = s.spot == null ? new float[]{0, (float) (tall * 0.5), 0}
                : new float[]{(s.spot[0] - foot[0]) * (float) ShipLayout.ACROSS, (s.spot[1] - foot[1]) * (float) ShipLayout.UP, (s.spot[2] - foot[2]) * (float) ShipLayout.ACROSS};
        double far = HangarBay.away(half, tall, aspect, s.free, s.zoom);
        double[] over = HangarBay.shift(s.free);
        if (look == null) look = at;
        else for (int i = 0; i < 3; i++) look[i] += (at[i] - look[i]) * 0.2f;
        away = away <= 0 ? far : away + (far - away) * 0.2;
        if (shift == null) shift = over;
        else for (int i = 0; i < 2; i++) shift[i] += (over[i] - shift[i]) * 0.2;
    }

    /** Draws it all. Returns the transform from the build space, in cells, to the screen, to be divided through by its w; a larger z is nearer. */
    Matrix4f draw(GuiGraphics g, int width, int height, Shot s) {
        double aspect = width / (double) Math.max(1, height);
        ease(s, aspect);
        double[] e = new PadCamera(look[0], look[1], look[2], 0).eye(s.yaw, s.pitch, away);
        e[1] = Math.max(0.6, e[1]); // never under the floor
        Matrix4f eye = new Matrix4f().setLookAt(new Vector3f((float) e[0], (float) e[1], (float) e[2]), new Vector3f(look[0], look[1], look[2]),
                s.pitch > 85 ? new Vector3f((float) Math.sin(Math.toRadians(s.yaw)), 0, (float) Math.cos(Math.toRadians(s.yaw))) : new Vector3f(0, 1, 0));
        Matrix4f lens = new Matrix4f().translation(shift[0] == 0 ? 0 : (float) shift[0], (float) shift[1], 0)
                .mul(new Matrix4f().setPerspective((float) Math.toRadians(HangarBay.FOV), (float) aspect, 0.5f, 1500));
        PoseStack ps = new PoseStack();
        ps.scale((float) ShipLayout.ACROSS, (float) ShipLayout.UP, (float) ShipLayout.ACROSS);
        ps.translate(-foot[0], -foot[1], -foot[2]);
        Matrix4f grid = new Matrix4f(ps.last().pose());

        g.fill(0, 0, width, height, 0xFF0C0A0C);
        g.flush();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lens, VertexSorting.DISTANCE_TO_ORIGIN);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(eye);
        RenderSystem.applyModelViewMatrix();
        FogRenderer.setupNoFog();

        hall(s.whole.shipClass());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        hall.bind();
        hall.drawWithShader(eye, lens, RenderSystem.getShader());
        VertexBuffer.unbind();
        words(s.whole.shipClass());

        Lighting.setupLevel();
        ship(ps, grid, s);

        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.clear(256, Minecraft.ON_OSX); // depths through the lens mean nothing to what is drawn next
        Lighting.setupFor3DItems();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        return new Matrix4f().scale(width, height, 1).translate(0.5f, 0.5f, 0).scale(0.5f, -0.5f, -2000).mul(lens).mul(eye).mul(grid);
    }

    private void ship(PoseStack ps, Matrix4f grid, Shot s) {
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        if (s.pilot != null) { // before the glass
            ps.pushPose();
            s.pilot.accept(ps);
            ps.popPose();
            buffers.endBatch();
        }
        ShipClient.ShipRenderer.glowLevel = s.motion[2];
        for (ShipPreview.Layer l : s.layers) if (l.alpha() >= 1) layer(ps, l, s);
        ShipClient.ShipRenderer.glowLevel = 1;
        var sheet = buffers.getBuffer(RenderType.textBackground());
        for (ShipPreview.Plate p : s.plates) p.draw(sheet, grid);
        buffers.endBatch(RenderType.textBackground());
        for (ShipPreview.Layer l : s.layers) if (l.alpha() < 1) layer(ps, l, s);
    }

    /** One of them in the build space, a cell a unit. */
    private static void layer(PoseStack ps, ShipPreview.Layer l, Shot s) {
        if (l.ship().modules().isEmpty()) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        float[] o = ShipMesh.model(l.ship()).origin();
        ps.pushPose();
        ps.scale(1 / (float) ShipLayout.ACROSS, 1 / (float) ShipLayout.UP, 1 / (float) ShipLayout.ACROSS);
        ps.translate(-o[0] / 16f, -o[1] / 16f, -o[2] / 16f);
        if (l.alpha() >= 1) ShipClient.ShipRenderer.draw(l.ship(), ps, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, s.paint, s.motion[0], s.motion[1]);
        else {
            buffers.endBatch(); // the tint is for all that is drawn next
            RenderSystem.setShaderColor(1, 1, 1, l.alpha());
            ShipClient.ShipRenderer.faint(l.ship(), ps, buffers, s.paint);
        }
        buffers.endBatch();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        ps.popPose();
    }

    /** Painted on the floor round the ship: which way it faces. Each can be read from its own side. */
    private static void words(ShipClass c) {
        float a = HangarBay.across(c) - 1.4f, b = HangarBay.along(c) - 1.4f;
        word("bow", new Vector3f(0, 0, b), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1));
        word("stern", new Vector3f(0, 0, -b), new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1));
        word("port", new Vector3f(a, 0, 0), new Vector3f(0, 0, -1), new Vector3f(1, 0, 0));
        word("starboard", new Vector3f(-a, 0, 0), new Vector3f(0, 0, 1), new Vector3f(-1, 0, 0));
    }

    private static void word(String key, Vector3f at, Vector3f right, Vector3f down) {
        float k = 0.2f;
        Component text = Tidepool.title(Tidepool.tr("voyage.editor.floor." + key));
        Matrix4f m = new Matrix4f(right.x * k, right.y * k, right.z * k, 0, down.x * k, down.y * k, down.z * k, 0, 0, k, 0, 0, at.x, 0.03f, at.z, 1);
        Font font = Tidepool.font();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        font.drawInBatch(text, -font.width(text) / 2f, -4, 0xFFFFD246, false, m, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        buffers.endBatch();
    }

    private void hall(ShipClass c) {
        if (hall != null && builtFor == c) return;
        close();
        builtFor = c;
        List<HangarBay.Quad> all = HangarBay.of(c);
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        java.util.Map<String, TextureAtlasSprite> pictures = new java.util.HashMap<>();
        try (var room = new ByteBufferBuilder(all.size() * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder b = new BufferBuilder(room, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (HangarBay.Quad q : all) {
                TextureAtlasSprite t = pictures.computeIfAbsent(q.block(), n -> atlas.apply(ResourceLocation.withDefaultNamespace("block/" + n)));
                // A little inside its edges, so that no other picture shows at them from afar.
                for (int k = 0; k < 4; k++) b.addVertex(q.at()[k * 3], q.at()[k * 3 + 1], q.at()[k * 3 + 2])
                        .setUv(t.getU(0.01f + q.uv()[k * 2] * 0.98f), t.getV(0.01f + q.uv()[k * 2 + 1] * 0.98f)).setColor(q.tint()[k]);
            }
            hall = new VertexBuffer(VertexBuffer.Usage.STATIC);
            hall.bind();
            hall.upload(b.buildOrThrow());
            VertexBuffer.unbind();
        }
    }

    @Override
    public void close() {
        if (hall != null) hall.close();
        hall = null;
        builtFor = null;
    }
}
