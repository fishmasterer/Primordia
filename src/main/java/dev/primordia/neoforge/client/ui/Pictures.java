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
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small 3D pictures for the lists of the two editors. Each is drawn once into a shared texture and shown from there, so a
 * list costs the same however many parts it has and however finely they are modelled. Only pictures that were on screen are
 * made, a few a frame, so opening a list or scrolling never stops the game.
 *
 * <p>When what they are drawn with changes (the body, or a ship's colours), the old pictures stay until it has been still
 * for a moment: dragging a slider makes none.
 */
public final class Pictures implements AutoCloseable {
    /** Draws a picture centred on (cx, cy) in a square of {@code size}. */
    public interface Painter {
        void paint(GuiGraphics g, int cx, int cy, int size);
    }

    /** What is held for one key: its place in the texture, and what it was drawn with. */
    private record Tile(int slot, Object with) {}

    /** Pixels along the texture. */
    private static final int SIDE = 2048;
    /** The share of its tile a picture fills: a model that is turned can reach past its square. */
    private static final float FILL = 0.75f;
    /** Time a frame may spend making pictures, and how long a change has to be over before they are made again. */
    private static final long BUDGET_NANOS = 3_000_000, STILL_MS = 150;

    /** Pixels along one picture in it, and how many lie side by side. */
    private final int tile, row;

    public Pictures() {
        this(128);
    }

    /** With pictures this many pixels large: 128, or a larger power of two for those shown larger. */
    public Pictures(int tile) {
        this.tile = tile;
        row = SIDE / tile;
    }

    /** Oldest use first, so the one not seen for longest makes room. */
    private final Map<Object, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true);
    private final Map<Object, Painter> wanted = new LinkedHashMap<>();
    private TextureTarget texture;
    private Object with = "";
    private long changedAt;

    /**
     * Call once a frame, before anything is drawn: makes the pictures the last frame had no fresh one of.
     *
     * @param with what every picture is drawn with
     */
    public void frame(GuiGraphics g, Object with) {
        long now = Util.getMillis();
        if (!with.equals(this.with)) {
            this.with = with;
            changedAt = now;
        }
        if (wanted.isEmpty()) return;
        boolean still = now - changedAt >= STILL_MS;
        long from = System.nanoTime();
        g.flush();
        boolean any = false;
        for (Iterator<Map.Entry<Object, Painter>> it = wanted.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!still && tiles.containsKey(e.getKey())) continue;
            if (!any) begin();
            any = true;
            make(e.getKey(), e.getValue());
            if (System.nanoTime() - from > BUDGET_NANOS) break;
        }
        if (any) end();
        wanted.clear(); // those still on screen ask again
    }

    /** Shows the picture for a key in a square of {@code px} centred on (cx, cy), or nothing until it is made. */
    public void draw(GuiGraphics g, Object key, int cx, int cy, int px, Painter painter) {
        Tile t = tiles.get(key);
        if (t == null || !t.with().equals(with)) wanted.put(key, painter);
        if (t == null) return;
        float half = px / FILL / 2, u = (float) (t.slot() % row) / row, v = 1 - (float) (t.slot() / row) / row, d = 1f / row;
        Matrix4f m = g.pose().last().pose();
        RenderSystem.setShaderTexture(0, texture.getColorTextureId());
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableBlend();
        // Made over nothing, so its edges are already as faint as they should be.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, cx - half, cy - half, 0).setUv(u, v);
        b.addVertex(m, cx - half, cy + half, 0).setUv(u, v - d);
        b.addVertex(m, cx + half, cy + half, 0).setUv(u + d, v - d);
        b.addVertex(m, cx + half, cy - half, 0).setUv(u + d, v);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private void begin() {
        if (texture == null) {
            texture = new TextureTarget(SIDE, SIDE, true, Minecraft.ON_OSX);
            texture.setFilterMode(GL11.GL_LINEAR);
            texture.setClearColor(0, 0, 0, 0);
            texture.clear(Minecraft.ON_OSX);
        }
        texture.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, SIDE, SIDE, 0, 1000, ClientHooks.getGuiFarPlane()), VertexSorting.ORTHOGRAPHIC_Z);
    }

    private void make(Object key, Painter painter) {
        Tile was = tiles.get(key);
        int slot = was != null ? was.slot() : tiles.size();
        if (slot >= row * row) {
            var oldest = tiles.entrySet().iterator();
            slot = oldest.next().getValue().slot();
            oldest.remove();
        }
        int x = slot % row * tile, y = slot / row * tile;
        RenderSystem.enableScissor(x, SIDE - y - tile, tile, tile);
        RenderSystem.clearColor(0, 0, 0, 0);
        RenderSystem.clearDepth(1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        GuiGraphics g = new GuiGraphics(Minecraft.getInstance(), Minecraft.getInstance().renderBuffers().bufferSource());
        painter.paint(g, x + tile / 2, y + tile / 2, (int) (tile * FILL));
        g.flush();
        RenderSystem.disableScissor();
        tiles.put(key, new Tile(slot, with));
    }

    private void end() {
        RenderSystem.restoreProjectionMatrix();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    /** Gives the texture back. Used again, it starts over. */
    @Override
    public void close() {
        if (texture != null) texture.destroyBuffers();
        texture = null;
        tiles.clear();
        wanted.clear();
    }
}
