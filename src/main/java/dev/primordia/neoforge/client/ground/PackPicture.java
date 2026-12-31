package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import java.util.List;

/**
 * Something the mod draws in its own colours while a shader pack is on. A pack gives everything drawn into the world its own light, and
 * paints its own sky over whatever is drawn as sky, so such a thing is drawn beside the world and put into it in three steps:
 *
 * <ol>
 * <li>{@link #begin} to {@link #end}: it is drawn into a picture of its own. Iris leaves that alone, as it isn't the game's picture.
 * <li>{@link #lay}: where it shows, the world is made black, by the pack's own drawing for things that shine of themselves. Black is
 *     black in every pack, however it counts light.
 * <li>{@link #hide}, once all that is solid is drawn, takes out of the picture what the world stands before, and {@link #add} lays the
 *     picture's light over the finished frame. What is drawn over it in between, glass, flames and shots, still shows.
 * </ol>
 */
public final class PackPicture {
    /** The whole screen, as far off as anything can be. */
    public static final List<float[]> FAR = screen(1);

    private RenderTarget picture;
    private boolean drawn;

    /** The whole screen, {@code z} from the eye: -1 at the near plane to 1. */
    public static List<float[]> screen(float z) {
        return List.of(new float[]{-1, -1, z}, new float[]{1, -1, z}, new float[]{1, 1, z}, new float[]{-1, 1, z});
    }

    private static RenderTarget main() {
        return Minecraft.getInstance().getMainRenderTarget();
    }

    /** Whether there is a picture this frame. */
    public boolean drawn() {
        return drawn;
    }

    /** From here on what is drawn goes into the picture, which is empty and clear. */
    public void begin() {
        RenderTarget main = main();
        if (picture == null || picture.width != main.width || picture.height != main.height || picture.isStencilEnabled() != main.isStencilEnabled()) {
            close();
            picture = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) picture.enableStencil(); // how near things are is copied from the game's, which must be kept alike
        }
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        picture.setClearColor(0, 0, 0, 0);
        picture.clear(Minecraft.ON_OSX);
        picture.bindWrite(true);
        drawn = true;
    }

    /** What is drawn goes into the world again. */
    public void end() {
        main().bindWrite(true);
    }

    /** Makes the picture solid wherever something was drawn that has a distance. While it is being drawn. */
    public static void firm() {
        flat(() -> {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_GREATER);
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.disableBlend();
            plain(FAR, 0xFF000000);
        });
    }

    /** Makes all of the picture solid, so that nothing of the pack's sky is left. While it is being drawn. */
    public static void fill() {
        flat(() -> {
            RenderSystem.disableDepthTest();
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.disableBlend();
            plain(FAR, 0xFF000000);
        });
    }

    /**
     * Blacks the world out where the picture is to show.
     *
     * @param shape the corners on the screen of where it shows; it hides what is farther off, and is hidden by what is nearer
     * @param near  whether it is a thing in the world, with a distance: else it is sky
     */
    public void lay(List<float[]> shape, boolean near) {
        if (!drawn || shape.isEmpty()) return;
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        flat(() -> {
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(near);
            RenderSystem.setShader(GameRenderer::getRendertypeEyesShader);
            RenderSystem.setShaderTexture(0, picture.getColorTextureId());
            if (!near) GL11.glDepthRange(1, 1); // to the last bit as far as the empty sky
            try {
                BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
                for (int i = 2; i < shape.size(); i++) for (float[] c : List.of(shape.get(0), shape.get(i - 1), shape.get(i)))
                    corner(b, c);
                over(b);
            } finally {
                if (!near) GL11.glDepthRange(0, 1);
                RenderSystem.setShaderFogStart(fogStart);
                RenderSystem.setShaderFogEnd(fogEnd);
            }
        });
    }

    /**
     * Draws with what is set, over what is there instead of adding to it. Iris has a pack's shining things add their light, whatever is
     * asked for, and black adds nothing, so it is told to the graphics card itself once Iris has set all else.
     */
    private static void over(BufferBuilder b) {
        ShaderInstance shader = RenderSystem.getShader();
        try (VertexBuffer shape = new VertexBuffer(VertexBuffer.Usage.DYNAMIC)) {
            shape.bind();
            shape.upload(b.buildOrThrow());
            for (int i = 0; i < 12; i++) shader.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
            shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES, RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(), Minecraft.getInstance().getWindow());
            shader.apply();
            boolean on = GL11.glIsEnabled(GL11.GL_BLEND);
            int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB), srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            GL11.glEnable(GL11.GL_BLEND);
            GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            shape.draw();
            GL14.glBlendFuncSeparate(src, dst, srcA, dstA);
            if (!on) GL11.glDisable(GL11.GL_BLEND);
            shader.clear();
            VertexBuffer.unbind();
        }
    }

    private static void corner(VertexConsumer b, float[] c) {
        b.addVertex(c[0], c[1], c[2]).setColor(0xFF000000).setUv(c[0] / 2 + 0.5f, c[1] / 2 + 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(0, 0, 1);
    }

    /** Leaves of the picture only what nothing solid in the world stands before. {@code shape} and {@code near} as they were laid. */
    public void hide(List<float[]> shape, boolean near) {
        if (!drawn) return;
        picture.copyDepthFrom(main());
        picture.bindWrite(true);
        flat(() -> {
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableBlend();
            if (near) {
                // Seen: where the shape itself is the nearest. A little is given for how packs round.
                RenderSystem.colorMask(false, false, false, true);
                RenderSystem.disableDepthTest();
                plain(FAR, 0);
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(GL11.GL_LEQUAL);
                RenderSystem.enablePolygonOffset();
                RenderSystem.polygonOffset(-4, -8);
                if (!shape.isEmpty()) plain(shape, 0xFF000000);
                RenderSystem.polygonOffset(0, 0);
                RenderSystem.disablePolygonOffset();
                RenderSystem.colorMask(true, true, true, false);
                RenderSystem.disableDepthTest();
                RenderSystem.enableBlend();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.DST_ALPHA);
                plain(FAR, 0xFF000000);
            } else {
                RenderSystem.colorMask(true, true, true, false);
                RenderSystem.depthFunc(GL11.GL_GREATER);
                plain(FAR, 0xFF000000);
            }
        });
        end();
    }

    /** Lays the picture's light over the finished frame, and is done with it. */
    public void add() {
        if (!drawn) return;
        drawn = false;
        main().bindWrite(true);
        flat(() -> {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.colorMask(true, true, true, false);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, picture.getColorTextureId());
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (float[] c : FAR) b.addVertex(c[0], c[1], 0).setUv(c[0] / 2 + 0.5f, c[1] / 2 + 0.5f);
            BufferUploader.drawWithShader(b.buildOrThrow());
        });
    }

    /** Forgets this frame's picture. */
    public void drop() {
        drawn = false;
    }

    public void close() {
        if (picture != null) picture.destroyBuffers();
        picture = null;
        drawn = false;
    }

    // ---- how it is drawn --------------------------------------------------------------------------------------

    /** Draws straight onto the screen, and leaves everything as the game's own drawing expects it. */
    private static void flat(Runnable what) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            what.run();
        } finally {
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        }
    }

    private static void plain(List<float[]> shape, int argb) {
        RenderSystem.setShader(GameRenderer::getPositionShader);
        RenderSystem.setShaderColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
        float fogStart = RenderSystem.getShaderFogStart();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        for (int i = 2; i < shape.size(); i++) for (float[] c : List.of(shape.get(0), shape.get(i - 1), shape.get(i))) b.addVertex(c[0], c[1], c[2]);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }
}
