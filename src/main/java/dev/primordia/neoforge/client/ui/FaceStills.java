package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.TroopBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.LinkedHashMap;
import java.util.Map;

/** Small pictures of creatures' faces, round or square, each drawn once and kept: a ring needs a round picture, and a body is far too much to build every frame. */
public final class FaceStills {
    private FaceStills() {}

    /** Whose face: a body, its rig, and what it wears as a troop. */
    public record Who(Genome genome, CreatureRig rig, TroopBody body) {
        public static Who of(Genome genome) {
            return new Who(genome, CreaturePortrait.rig(genome), TroopBody.NONE);
        }
    }

    private record Key(Genome genome, TroopBody body, int size) {}

    private static final int MOST = 64, SIDES = 40;
    /** Screen pixels to one of the picture's, across: halved as it is drawn, which smooths it. */
    private static final int FINER = 2;
    private static final int TOP = 0xFF6D5A49, BOTTOM = 0xFF2B201A;

    private static final Map<Key, TextureTarget> KEPT = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, TextureTarget> e) {
            if (size() <= MOST) return false;
            e.getValue().destroyBuffers();
            return true;
        }
    };

    public static void clear() {
        KEPT.values().forEach(TextureTarget::destroyBuffers);
        KEPT.clear();
    }

    /** Draws a face as a disc in the pose's own space. {@code pixels}: how many of the screen's it covers. */
    static void disc(GuiGraphics g, Who who, double x, double y, double size, int pixels, boolean left) {
        g.flush();
        int wide = Math.clamp(pixels, 8, 256) * FINER;
        TextureTarget made = kept(who, wide);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, made.getColorTextureId());
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_TEX);
        float r = (float) size / 2, cx = (float) x + r, cy = (float) y + r;
        b.addVertex(pose, cx, cy, 0).setUv(0.5f, 0.5f);
        for (int i = 0; i <= SIDES; i++) {
            double a = -2 * Math.PI * i / SIDES;
            float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
            b.addVertex(pose, cx + dx * r, cy + dy * r, 0).setUv(0.5f + (left ? -dx : dx) / 2, 0.5f - dy / 2);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** The same as a square, looking right. */
    static void square(GuiGraphics g, Who who, double x, double y, double size, int pixels) {
        g.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, kept(who, Math.clamp(pixels, 8, 256) * FINER).getColorTextureId());
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        float x0 = (float) x, y0 = (float) y, x1 = (float) (x + size), y1 = (float) (y + size);
        b.addVertex(pose, x0, y0, 0).setUv(0, 1);
        b.addVertex(pose, x0, y1, 0).setUv(0, 0);
        b.addVertex(pose, x1, y1, 0).setUv(1, 0);
        b.addVertex(pose, x1, y0, 0).setUv(1, 1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static TextureTarget kept(Who who, int wide) {
        Key key = new Key(who.genome, who.body, wide);
        TextureTarget made = KEPT.get(key);
        if (made == null) KEPT.put(key, made = make(who, wide));
        return made;
    }

    private static TextureTarget make(Who who, int wide) {
        return paint(wide, wide, g -> {
            g.fillGradient(0, 0, wide, wide, TOP, BOTTOM);
            g.flush();
            CreaturePortrait.still(g, who, wide);
        });
    }

    /** A picture of its own, {@code wide} by {@code high} of its dots. */
    static TextureTarget paint(int wide, int high, java.util.function.Consumer<GuiGraphics> what) { return paint(wide, high, false, what); }

    /** @param bare whether what is not drawn on stays clear; it has the dark of an outline there, which smoothing mixes with */
    static TextureTarget paint(int wide, int high, boolean bare, java.util.function.Consumer<GuiGraphics> what) {
        Minecraft mc = Minecraft.getInstance();
        boolean cut = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST); // the screen's, which means nothing here
        if (cut) GlStateManager._disableScissorTest();
        float[] tint = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        TextureTarget to = new TextureTarget(wide, high, true, Minecraft.ON_OSX);
        to.setFilterMode(GL11.GL_LINEAR);
        if (bare) {
            to.setClearColor(0.078f, 0.05f, 0.043f, 0);
            to.clear(Minecraft.ON_OSX);
        }
        to.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, wide, high, 0, 1000, ClientHooks.getGuiFarPlane()), VertexSorting.ORTHOGRAPHIC_Z);
        try {
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            what.accept(g);
            g.flush();
        } finally {
            RenderSystem.restoreProjectionMatrix();
            mc.getMainRenderTarget().bindWrite(true);
            RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
            if (cut) GlStateManager._enableScissorTest();
        }
        return to;
    }
}
