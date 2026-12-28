package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.diorama.Country;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Diorama;
import dev.primordia.core.diorama.NestBed;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.diorama.StageLight;
import dev.primordia.core.diorama.StageSet;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws {@link Country}, and the Nest in it, for {@link EditorStage}'s wide scenes. All that never changes lies ready on the
 * graphics card; only the plants close by, which make way for the view, and the Nest are sent each frame.
 */
final class WideGround implements AutoCloseable {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /** The shade of a side that shines by itself. */
    private static final float OWN_LIGHT = -1;

    /** A plant close to the creature. */
    private record Plant(Diorama.Prop prop, List<EditorStage.Corner> corners) {}

    final Country country;
    private final Setting setting;
    private final boolean shore;
    private final List<EditorStage.Corner> still = new ArrayList<>(), water = new ArrayList<>();
    private final List<Plant> plants = new ArrayList<>();
    private final List<EditorStage.Corner> nest = new ArrayList<>();
    /** The Nest's twigs and eggs, which throw a shadow. */
    final List<OrientedBox> solid = new ArrayList<>();
    private VertexBuffer land, sea;
    private Daylight lit;

    WideGround(EditorStage stage, Setting setting, Country country, List<NestBed.Piece> bed, List<NestBed.Piece> set, boolean shore) {
        this.country = country;
        this.setting = setting;
        this.shore = shore;
        still.addAll(stage.bakeSides(country.ground()));
        for (Diorama.Prop p : country.props()) {
            List<EditorStage.Corner> c = new ArrayList<>(stage.bakeSides(Diorama.sides(p)));
            for (Diorama.Block b : p.blocks()) if (!Diorama.full(b.id())) stage.bakePlant(b, p.blocks().get(0).y(), c);
            if (p.tall() == 1 && Math.hypot(p.x(), p.z()) < country.clear() + 5) plants.add(new Plant(p, c));
            else still.addAll(c);
        }
        for (NestBed.Piece p : bed) {
            boolean flat = p.box().hy() < 0.02;
            if (!flat) solid.add(p.box());
            box(nest, p, EditorStage.picture(p.block()), flat);
        }
        for (NestBed.Piece p : set) box(still, p, EditorStage.picture(p.block()), p.box().hy() < 0.02);
        if (!country.liquid().isEmpty()) {
            TextureAtlasSprite s = stage.surface(country.liquid());
            int tint = stage.waterTint(country.liquid());
            for (int[] p : country.pool()) flat(water, p[0], -0.12f, p[1], 1, s, 1, tint);
            TextureAtlasSprite sand = EditorStage.picture("sand");
            for (Country.Far f : country.far()) {
                flat(still, f.x(), f.sea() ? -4 : 0, f.z(), Country.TILE, sand, 1, EditorStage.WHITE);
                if (f.sea()) flat(water, f.x(), -0.12f, f.z(), Country.TILE, s, 1, tint);
            }
        }
    }

    private static void flat(List<EditorStage.Corner> out, float x, float y, float z, int wide, TextureAtlasSprite s, float shade, int tint) {
        for (int[] c : Diorama.CORNERS[1]) out.add(new EditorStage.Corner(x + c[0] * wide, y, z + c[2] * wide, c[0] == 0 ? s.getU0() : s.getU1(), c[2] == 0 ? s.getV0() : s.getV1(), shade, tint));
    }

    /** A twig or straw: a block's side as long and wide as the box is, so its pixels keep their size. */
    private static void box(List<EditorStage.Corner> out, NestBed.Piece p, TextureAtlasSprite s, boolean flat) {
        OrientedBox b = p.box();
        double[] half = {b.hx(), b.hy(), b.hz()};
        for (int f = 0; f < 6; f++) {
            Vec3 n = b.faceNormal(f);
            if (flat && n.y() < 0.5) continue;
            int[] corners = OrientedBox.FACES.get(f);
            // The side's two long ways, and how much of the picture each takes.
            int across = -1, down = -1;
            for (int k = 0; k < 3; k++) if ((corners[0] >> k & 1) != (corners[2] >> k & 1)) { if (across < 0) across = k; else down = k; }
            float shade = (p.tint() & StageSet.LIT) != 0 ? OWN_LIGHT : (float) (0.66 + 0.34 * n.y()) * (n.y() > 0.5 ? 1 : 0.95f);
            for (int c : corners) {
                Vec3 at = b.corner(c);
                float u = (float) Math.min(1, half[across] * 2) * (c >> across & 1), v = (float) Math.min(1, half[down] * 2) * (c >> down & 1);
                out.add(new EditorStage.Corner((float) at.x(), (float) at.y(), (float) at.z(), s.getU(0.02f + u * 0.96f), s.getV(0.02f + v * 0.96f), shade, p.tint() & 0xFFFFFF));
            }
        }
    }

    /** Lays out everything that stays put, in the light of the hour. */
    private void light(StageLight light, Daylight hour) {
        if (lit == hour) return;
        lit = hour;
        land = load(land, still, light, 0xFF000000);
        sea = load(sea, water, light, country.liquid().equals("lava") ? 0xFF000000 : 0xC4000000);
    }

    private VertexBuffer load(VertexBuffer was, List<EditorStage.Corner> corners, StageLight light, int alpha) {
        if (was != null) was.close();
        if (corners.isEmpty()) return null;
        try (var room = new com.mojang.blaze3d.vertex.ByteBufferBuilder(corners.size() * DefaultVertexFormat.PARTICLE.getVertexSize())) {
            BufferBuilder b = new BufferBuilder(room, VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            boolean own = alpha == 0xFF000000 && corners == water; // lava shines by itself
            for (EditorStage.Corner c : corners) b.addVertex(c.x(), c.y(), c.z()).setUv(c.u(), c.v())
                    .setColor(own ? -1 : c.shade() == OWN_LIGHT ? 0xFF000000 | c.tint() : EditorStage.times(light.land(new Vec3(c.x(), c.y(), c.z()), c.shade(), List.of()), c.tint()) & 0xFFFFFF | alpha).setUv2(0, 0);
            VertexBuffer out = new VertexBuffer(VertexBuffer.Usage.STATIC);
            out.bind();
            out.upload(b.buildOrThrow());
            VertexBuffer.unbind();
            return out;
        }
    }

    /** Sets the haze: how far off it starts and hides all, in blocks, and its colour. */
    private void haze(int rgb) {
        float from = 16, to = Country.RADIUS + 2, much = setting.open() ? 0.87f : 1; // far trees stay a little darker than the sky
        switch (setting) {
            case SEABED -> { from = 6; to = 42; }
            case CAVES -> { from = 9; to = 46; }
            case NETHER -> { from = 10; to = 52; }
            default -> { }
        }
        if (shore) {
            from = 24;
            to = Country.SEA_RADIUS;
            much = 0.8f;
        }
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderTexture(2, WHITE);
        RenderSystem.setShaderFogStart(from);
        RenderSystem.setShaderFogEnd(to);
        RenderSystem.setShaderFogColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, much);
    }

    /**
     * Draws the land, what grows on it and the Nest.
     *
     * @param view  the creature's space to the lens's, @param lens to the screen
     * @param clear how far the creature reaches from its middle, @param eye how far off the viewer stands
     */
    void ground(Matrix4f view, Matrix4f lens, StageLight light, Daylight hour, List<StageLight.Glow> glows, int haze, Vec3 right, Vec3 near, double clear, double eye) {
        light(light, hour);
        Air was = Air.now();
        haze(haze);
        RenderSystem.disableBlend();
        draw(land, view, lens);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        for (Plant p : plants) {
            double x = p.prop.x(), z = p.prop.z();
            float k = (float) Country.shown(x * near.x() + z * near.z(), x * right.x() + z * right.z(), clear, eye);
            if (k < 0.3f) continue;
            // It shrinks all ways, as a flattened one looks trodden on.
            float foot = p.prop.blocks().get(0).y(), px = (float) x, pz = (float) z;
            for (EditorStage.Corner c : p.corners) put(b, k == 1 ? c : new EditorStage.Corner(px + (c.x() - px) * k, foot + (c.y() - foot) * k, pz + (c.z() - pz) * k, c.u(), c.v(), c.shade(), c.tint()), light, glows);
        }
        for (EditorStage.Corner c : nest) put(b, c, light, glows);
        // These are sent in the creature's own space, which the haze is measured in, so the view goes in the game's matrix.
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(view);
        RenderSystem.applyModelViewMatrix();
        var mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        was.back();
    }

    private static void put(BufferBuilder b, EditorStage.Corner c, StageLight light, List<StageLight.Glow> glows) {
        b.addVertex(c.x(), c.y(), c.z()).setUv(c.u(), c.v()).setColor(EditorStage.times(light.land(new Vec3(c.x(), c.y(), c.z()), c.shade(), glows), c.tint())).setUv2(0, 0);
    }

    void water(Matrix4f view, Matrix4f lens, int haze) {
        if (sea == null) return;
        Air was = Air.now();
        haze(haze);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        draw(sea, view, lens);
        RenderSystem.disableBlend();
        was.back();
    }

    private static void draw(VertexBuffer what, Matrix4f view, Matrix4f lens) {
        if (what == null) return;
        what.bind();
        what.drawWithShader(view, lens, RenderSystem.getShader());
        VertexBuffer.unbind();
    }

    /** The haze the game had before. */
    private record Air(float from, float to, float[] colour) {
        static Air now() { return new Air(RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd(), RenderSystem.getShaderFogColor().clone()); }

        void back() {
            RenderSystem.setShaderFogStart(from);
            RenderSystem.setShaderFogEnd(to);
            RenderSystem.setShaderFogColor(colour[0], colour[1], colour[2], colour[3]);
        }
    }

    @Override public void close() {
        if (land != null) land.close();
        if (sea != null) sea.close();
        land = sea = null;
        lit = null;
    }
}
