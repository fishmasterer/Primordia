package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.body.BodyBar;
import dev.primordia.core.body.BodyEnds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.neoforge.client.look.CreatureLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.Objects;

/** The pictures the body over the hotbar is put together from: its trunk as {@link BodyBar} paints it, and its head and tail's end cut from the creature's own model. Each is made again only when it changes. */
public final class BodyPicture {
    private BodyPicture() {}

    /** A painted picture on the graphics card, painted again when {@code of} is no longer what it was. */
    public static final class Painted {
        private Object shown;
        private int by;
        @Nullable private DynamicTexture texture;

        /** Draws it at (x, y), two dots to a GUI pixel. */
        public void draw(GuiGraphics g, Object of, java.util.function.Supplier<Img> painter, double x, double y) {
            int scale = (int) Math.max(1, Math.round(Minecraft.getInstance().getWindow().getGuiScale())), now = scale > 1 && scale % 2 == 1 ? 3 : 1;
            if (texture == null || by != now || !Objects.equals(shown, of)) {
                upload(BodyBar.bigger(painter.get(), now));
                shown = of;
                by = now;
            }
            quad(g, texture.getId(), x, y, texture.getPixels().getWidth() / (2.0 * now), texture.getPixels().getHeight() / (2.0 * now), 0, 0, 1, 1, 1, 1, 1, 1);
        }

        private void upload(Img img) {
            NativeImage to = texture == null ? null : texture.getPixels();
            if (to == null || to.getWidth() != img.w() || to.getHeight() != img.h()) {
                clear();
                texture = new DynamicTexture(img.w(), img.h(), false);
                texture.setFilter(true, false);
                to = texture.getPixels();
            }
            for (int y = 0; y < img.h(); y++) for (int x = 0; x < img.w(); x++) {
                int c = img.get(x, y);
                // A clear dot has the outline's colour, which smoothing would otherwise mix with.
                to.setPixelRGBA(x, y, c >>> 24 == 0 ? 0x000B0D14 : c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255);
            }
            texture.upload();
        }

        public void clear() {
            if (texture != null) texture.close();
            texture = null;
            shown = null;
        }
    }

    /** One end of a body, in GUI pixels round its joint. */
    private static final int ROOM = 34;
    private static final int FINER = 2;

    /** An end of a body drawn from its model, kept until the body, its face or the screen's scale changes. */
    public static final class End {
        private record Of(Genome genome, CreatureLooks.Entry look, Object face, int pixels, boolean tail) {}

        private Of shown;
        @Nullable private TextureTarget made;
        private boolean none;

        /** Draws it with its joint at (x, y). {@code face}: what it does; the same face is not drawn twice. */
        public void draw(GuiGraphics g, Genome genome, CreatureRig rig, boolean tail, FaceInput face, double x, double y, float red, float green, float blue) {
            int pixels = (int) Math.clamp(Math.round(Minecraft.getInstance().getWindow().getGuiScale()), 1, 6) * FINER;
            var look = CreatureLooks.get(genome, rig);
            if (look.look() == null) return;
            Of now = new Of(genome, look, face, pixels, tail);
            if (!now.equals(shown)) {
                make(now, rig, face);
                shown = now;
            }
            if (none || made == null) return;
            g.flush();
            double d = 0.5, left = x - ROOM, top = y - ROOM;
            for (int i = 0; i < 8; i++) { // its own dark line, so that it stands out from any land
                double a = Math.PI * i / 4;
                quad(g, made.getColorTextureId(), left + d * Math.cos(a), top + d * Math.sin(a), 2 * ROOM, 2 * ROOM, 0, 1, 1, 0, 0.078f, 0.05f, 0.043f, 1);
            }
            quad(g, made.getColorTextureId(), left, top, 2 * ROOM, 2 * ROOM, 0, 1, 1, 0, red, green, blue, 1);
        }

        private void make(Of of, CreatureRig rig, FaceInput face) {
            clear();
            var rest = new CreatureRig.Motion(0, 0, 0, 0);
            var mesh = of.look.look().mesh(CreatureLooks.PARTS, rig, rig.pose(rest, CreatureRig.FLAT, of.look.lift()), rest, 0, face);
            BodyEnds end = of.tail ? BodyEnds.tail(of.genome, CreatureLooks.PARTS, mesh) : BodyEnds.head(of.genome, CreatureLooks.PARTS, mesh);
            none = end.boxes().isEmpty();
            if (none) return;
            double scale = (of.tail ? BodyBar.tailScale(end) : BodyBar.headScale(end)) / 2 * of.pixels; // two dots to a GUI pixel
            int wide = 2 * ROOM * of.pixels;
            made = FaceStills.paint(wide, wide, true, g -> SideBody.cut(g, end.boxes(), of.genome, of.look, end.joint(), wide / 2.0, wide / 2.0, scale, 101));
        }

        public void clear() {
            if (made != null) made.destroyBuffers();
            made = null;
            shown = null;
            none = false;
        }
    }

    private static void quad(GuiGraphics g, int texture, double x, double y, double w, double h, float u0, float v0, float u1, float v1, float red, float green, float blue, float alpha) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float[] tint = RenderSystem.getShaderColor().clone();
        RenderSystem.setShaderColor(red * tint[0], green * tint[1], blue * tint[2], alpha * tint[3]);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texture);
        Matrix4f pose = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        float x0 = (float) x, y0 = (float) y, x1 = (float) (x + w), y1 = (float) (y + h);
        b.addVertex(pose, x0, y0, 0).setUv(u0, v0);
        b.addVertex(pose, x0, y1, 0).setUv(u0, v1);
        b.addVertex(pose, x1, y1, 0).setUv(u1, v1);
        b.addVertex(pose, x1, y0, 0).setUv(u1, v0);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
    }
}
