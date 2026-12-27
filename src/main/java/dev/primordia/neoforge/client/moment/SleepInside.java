package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Sleep;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.moment.SleepClient.Show;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

import static dev.primordia.neoforge.client.moment.OpeningMoment.art;

/** The inside of the shell: light through woven roots, the giant's shadow on the wall, and two hands that change. */
final class SleepInside {
    private SleepInside() {}

    private static final int W = 384, H = 216;
    private static final ResourceLocation LIGHT = art("sleep_light"), ROOTS = art("sleep_roots"), SEAMS = art("sleep_seams");
    /** The wall whole, with a first hole, and with a hole wide enough for a face; and the cracks round each hole. */
    private static final ResourceLocation[] WALL = {art("sleep_wall_0"), art("sleep_wall_1"), art("sleep_wall_2")}, CRACKS = {null, art("sleep_cracks_1"), art("sleep_cracks_2")};
    private static final float[] SHINE = {1, 0.78f, 0.36f};
    private static final int SHADOW = 0xFF2A130B;

    static void draw(GuiGraphics g, Show s, double t, float partial) {
        double beat = beat(t), jolt = s.jolt(partial);
        int broken = s.broken(t);
        float w = g.guiWidth(), h = g.guiHeight(), wide = (float) (Math.max(w, h * 16 / 9.0) * (1.05 + 0.05 * jolt)), high = wide * 9 / 16;
        float x = (float) ((w - wide) / 2 + wide * 0.008 * Math.sin(t * 0.7)), y = (float) ((h - high) / 2 + high * 0.012 * Math.sin(t * 1.1));
        float k = (float) (0.80 + 0.20 * beat);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        double shadow = Sleep.shadow(t);
        if (broken == 0 && !Double.isNaN(shadow) && s.giant != null && s.open) {
            picture(g, LIGHT, x, y, wide, high, k, 1);
            g.flush();
            shadow(g, s, t, x + wide * (0.5 + 0.5 * shadow), y + high * 0.93, high * 0.80);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ZERO);
            picture(g, ROOTS, x, y, wide, high, 1, 1);
            RenderSystem.defaultBlendFunc();
        } else picture(g, WALL[broken], x, y, wide, high, k, 1);
        picture(g, SEAMS, x, y, wide, high, 1, (float) (broken == 0 ? 0.35 + 0.65 * beat : 0.35 * beat));
        if (broken > 0) picture(g, CRACKS[broken], x, y, wide, high, 1, (float) (0.75 + 0.25 * beat));
        g.setColor(1, 1, 1, 1);
        g.flush();
        hands(s, t, k, jolt);
    }

    private static double beat(double t) {
        double x = Math.max(0, t - Sleep.INSIDE - 0.8), n = 0.75 * x + 0.024 * x * x;
        return Math.exp(-(n - Math.floor(n)) * 3);
    }

    private static void picture(GuiGraphics g, ResourceLocation tex, float x, float y, float wide, float high, float light, float alpha) {
        g.setColor(light, light, light, alpha);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(wide / W, high / H, 1);
        g.blit(tex, 0, 0, 0, 0, W, H, W, H);
        g.pose().popPose();
    }

    /** The giant as it goes by outside, seen from its side: flat and dark. */
    private static void shadow(GuiGraphics g, Show s, double t, double x, double y, double high) {
        var look = CreatureLooks.get(s.giant, s.bones);
        if (look == null || look.look() == null) return;
        var motion = new CreatureRig.Motion(t * 0.55, t, 0, 1);
        var mesh = look.look().mesh(dev.primordia.neoforge.data.PartDataLoader.INSTANCE, s.bones, s.bones.pose(motion, CreatureRig.FLAT), motion, 0,
                new dev.primordia.core.look.FaceInput(0, 0, 0, false, false));
        List<OrientedBox> boxes = mesh.boxes();
        double top = 0.1, front = 0.1;
        for (OrientedBox b : boxes) for (int c = 0; c < 8; c++) {
            top = Math.max(top, b.corner(c).y());
            front = Math.max(front, Math.abs(b.corner(c).z()));
        }
        double size = Math.min(high / top, high * 0.75 / front);
        Matrix4f m = g.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.disableCull();
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (OrientedBox b : boxes) for (int[] face : OrientedBox.FACES) for (int c : face) {
            var p = b.corner(c);
            v.addVertex(m, (float) (x + p.z() * size), (float) (y - p.y() * size), 0).setColor(SHADOW);
        }
        var built = v.build();
        if (built != null) BufferUploader.drawWithShader(built);
        RenderSystem.enableCull();
    }

    // ---- the hands ----------------------------------------------------------------------------------------------------------------

    /** Two arms before the eyes: the player's own, which go a speck at a time and leave the creature's. */
    private static void hands(Show s, double t, float light, double jolt) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        var window = Minecraft.getInstance().getWindow();
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setPerspective((float) Math.toRadians(70), (float) window.getWidth() / window.getHeight(), 0.05f, 20), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        PlayerSkin skin = p.getSkin();
        // The creature's own colours, once it has them.
        int[] paint = ClientForms.self().map(f -> new int[]{f.genome.paint().base(), f.genome.paint().accent()}).orElse(new int[]{0x8A5A3C, 0x6A3A30});
        double push = Sleep.canPush(t) ? jolt : 0;
        for (int side = -1; side <= 1; side += 2) {
            double gone = Sleep.changed(side > 0, t);
            Matrix4f m = new Matrix4f()
                    .translate((float) (side * (0.42 - 0.07 * push)), (float) (-0.50 + 0.03 * Math.sin(t * 1.2 + side) + 0.12 * push), (float) (-0.80 - 0.22 * push))
                    .rotateY((float) (side * (0.34 + 0.08 * Math.sin(t * 0.8 + side)))).rotateX((float) (2.72 + 0.08 * Math.sin(t * 1.0 + side) - 0.35 * push)).rotateZ(side * 0.26f)
                    .scale(0.9375f / 16);
            if (gone > 0) claw(m, paint, light * 0.8f, (float) gone);
            if (gone >= 1) continue;
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, skin.texture());
            BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            OpeningArt.arm(v, m, skin.model() == PlayerSkin.Model.SLIM ? 3 : 4, side > 0 ? 40 : 32, side > 0 ? 16 : 48, (float) gone, light * 0.85f, new float[]{1, 0.80f, 0.64f}, SHINE);
            var built = v.build();
            if (built != null) BufferUploader.drawWithShader(built);
        }
        RenderSystem.enableCull();
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.disableDepthTest();
    }

    private static void claw(Matrix4f m, int[] paint, float light, float grown) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // The arm, a wrist and a broad paw, a ridge of horn down the back, and three claws that push out last.
        box(v, m, -1.8f, -8, -1.8f, 1.8f, 1.9f, 1.8f, paint[0], light);
        box(v, m, -2.3f * grown, -10.5f, -1.9f, 2.3f * grown, -7.5f, 1.9f, paint[1], light);
        for (int i = 0; i < 4; i++) box(v, m, -0.6f, -7 + i * 2.2f, -1.8f - 0.9f * grown, 0.6f, -5.9f + i * 2.2f, -1.7f, 0xD9BE92, light * 0.9f);
        float out = (float) Ease.soft(0.4, 1, grown);
        for (int i = -1; i <= 1; i++) {
            float x = i * 1.55f;
            box(v, m, x - 0.6f, -10.5f - 2.4f * out, -1.0f, x + 0.6f, -10.4f, 0.5f, 0xE4CFA6, light);
            box(v, m, x - 0.35f + i * 0.2f, -10.5f - 5.2f * out, -0.3f, x + 0.35f + i * 0.2f, -10.5f - 2.4f * out, 0.7f, 0xF4E8CC, light);
        }
        BufferUploader.drawWithShader(v.buildOrThrow());
    }

    private static void box(BufferBuilder v, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, float light) {
        float[][] c = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
        float[] shade = {0.92f, 0.62f, 0.72f, 0.78f, 1, 0.6f};
        for (int f = 0; f < 6; f++) {
            float k = light * shade[f];
            Vector3f lit = new Vector3f((rgb >> 16 & 255) / 255f * k, (rgb >> 8 & 255) / 255f * k * 0.84f, (rgb & 255) / 255f * k * 0.68f);
            for (int i : faces[f]) v.addVertex(m, c[i][0], c[i][1], c[i][2]).setColor(lit.x, lit.y, lit.z, 1);
        }
    }
}
