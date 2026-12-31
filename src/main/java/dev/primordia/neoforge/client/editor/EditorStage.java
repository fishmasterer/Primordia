package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.anim.EditorPops;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.PracticeDummy;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.diorama.Backdrop;
import dev.primordia.core.diorama.Country;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Diorama;
import dev.primordia.core.diorama.Glows;
import dev.primordia.core.diorama.GroundShadow;
import dev.primordia.core.diorama.NestBed;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.diorama.Stage;
import dev.primordia.core.diorama.StageLight;
import dev.primordia.core.diorama.StageSet;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.NestFrame;
import dev.primordia.neoforge.client.look.CreatureLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Draws the creature editor's stage behind its controls: a painted sky, a slice of the country the player stands in, and the
 * creature under three lamps with its own shadow. The colours come from {@link StageLight}, worked out for every corner, so the
 * game's own lighting is not used at all. What to draw comes from {@code core.diorama}; this turns it into triangles.
 */
public final class EditorStage {
    private static final ResourceLocation SKY = at("editor_sky"), LAND = at("editor_skyline"), SHADOW = at("editor_shadow"), HALO = at("editor_halo"),
            WASH = at("editor_wash");
    /** No tint. */
    static final int WHITE = 0xFFFFFF;
    /** What a dark shape's own colours are dimmed by. */
    private static final int SHAPE = 0xFF0C0E11;

    private static ResourceLocation at(String path) { return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path); }

    /** One corner of a baked block side: where it is, its texture spot, its shade and its tint. */
    record Corner(float x, float y, float z, float u, float v, float shade, int tint) {}

    /** A prop with its corners baked, and the boxes it throws a shadow with. */
    private record Baked(Diorama.Prop prop, List<Corner> corners, List<OrientedBox> boxes) {}

    private final Setting setting;
    /** The block underfoot on a planet or in a modded dimension, "" where the setting has its own ground. */
    private final String cover;
    /** The sky's daytime colours. */
    private final int top, low;
    private final BlockPos here;
    private final long seed;

    private Diorama slice;
    private List<Corner> ground = List.of();
    private List<Baked> props = List.of();
    private GroundShadow shadow;
    private DynamicTexture shadowTexture, skyTexture, landTexture, haloTexture, washTexture;
    private Daylight painted;
    /** Whether the slice was laid for the test pen, and how far that one reaches: past every corner the creature can walk to. */
    private boolean forPen;
    private static final int PEN_RADIUS = 11;

    /** The land's own colours for grass, leaves and water: those round the player, or a named setting's. */
    private final BlockAndTintGetter colours;
    /** The creature is only a dark shape: a kind that isn't known yet. */
    private boolean dark;

    /** A setting of its own, wherever the player is, such as the home of a species. */
    public EditorStage(Setting setting) {
        var mc = Minecraft.getInstance();
        this.setting = setting;
        here = BlockPos.ZERO;
        seed = setting.ordinal() * 31L + 5;
        cover = "";
        top = setting.top();
        low = setting.horizon();
        colours = new Tints(mc.level, mc.level.registryAccess().registryOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(setting.biome()))));
    }

    /** What the creature stands in. */
    public enum Scene {
        /** The editor's round slice of country, sized to the creature. */
        SLICE,
        /** Open country all round, out to the horizon. */
        WIDE,
        /** The same, in a Nest of twigs on bare ground, with two eggs. */
        NEST,
        /** Bare ground before a tribe's Totem and tents, or a town's square before its Hall. */
        CAMP, TOWN,
        /** A beach by the open sea, which lies behind the creature as it is first seen. */
        SHORE
    }

    private Scene scene = Scene.SLICE;
    private WideGround wide;
    private double ring;
    /** Which way is away from the viewer as they first saw the creature: where the sea lies. */
    private Vec3 seaward;

    /**
     * Stands the creature in another scene, and returns this. Scenes other than {@link Scene#SLICE} are seen through a lens, so
     * what is far off is small: the middle of the creature's ground is where {@code draw}'s view puts it, and the horizon is
     * where that view's pitch leaves it. The viewer has to look down a little, or the ground isn't drawn.
     */
    public EditorStage scene(Scene s) {
        if (s != scene && wide != null) {
            wide.close();
            wide = null;
        }
        scene = s;
        return this;
    }

    /** Whether the scene is the sea floor, with water all round. */
    public boolean underWater() { return setting == Setting.SEABED; }

    /** Draws the creature as a dark shape with no light of its own, or as it is. */
    public void dark(boolean on) { dark = on; }

    /** A level whose grass, leaves and water have one biome's colours everywhere. */
    private record Tints(Level level, Biome biome) implements BlockAndTintGetter {
        @Override public float getShade(Direction side, boolean shade) { return level.getShade(side, shade); }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Override public int getBlockTint(BlockPos at, ColorResolver colour) { return colour.getColor(biome, at.getX(), at.getZ()); }
        @Override public BlockEntity getBlockEntity(BlockPos at) { return null; }
        @Override public BlockState getBlockState(BlockPos at) { return Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos at) { return Fluids.EMPTY.defaultFluidState(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    /** @param afloat a body that lives in water, which always stands on the sea floor */
    public EditorStage(net.minecraft.world.entity.Entity who, boolean afloat) {
        var mc = Minecraft.getInstance();
        Level level = mc.level;
        here = who.blockPosition();
        colours = level;
        seed = here.getX() / 64 * 31L + here.getZ() / 64;
        String dimension = level.dimension().location().toString();
        var biome = level.getBiome(here);
        boolean own = !dimension.startsWith("minecraft:");
        if (afloat || who.isUnderWater()) setting = Setting.SEABED;
        else if (!own && dimension.equals("minecraft:overworld") && level.getBrightness(LightLayer.SKY, here) == 0 && here.getY() < level.getSeaLevel()) setting = Setting.CAVES;
        else setting = Setting.of(NestFrame.land(dimension, biome.unwrapKey().map(k -> k.location().toString()).orElse("")));
        cover = own && setting != Setting.SEABED ? underfoot(level) : "";
        top = own && setting.open() ? biome.value().getSkyColor() : setting.top();
        low = own && setting.open() ? biome.value().getFogColor() : setting.horizon();
    }

    /** The whole block a body stands on, looking a little way down; "" for none that can be laid as ground. */
    private String underfoot(Level level) {
        for (int d = 1; d < 5; d++) {
            BlockState s = level.getBlockState(here.below(d));
            if (s.isAir()) continue;
            return s.getRenderShape() == RenderShape.MODEL && Block.isShapeFullBlock(s.getShape(level, here.below(d))) ? BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString() : "";
        }
        return "";
    }

    /**
     * Draws all of it over the whole screen.
     *
     * @param view  the creature's own space to the screen; its ground is at y 0
     * @param scale screen pixels a block
     * @param size  how big the creature is, in blocks
     * @param atX   how far the creature has walked from the middle of the slice, with {@code atZ}, in the test {@code pen}
     */
    public void draw(GuiGraphics g, int w, int h, Matrix4f view, float scale, float yaw, float pitch, double size, boolean pen, double atX, double atZ, Daylight hour,
              List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, double time, PracticeDummy dummy) {
        g.flush();
        if (scene != Scene.SLICE) {
            wide(w, h, view, scale, yaw, pitch, size, hour, boxes, look, genome, time);
            return;
        }
        double x = pen ? atX : 0, z = pen ? atZ : 0;
        // The skyline stands on the far edge of the slice, however near the creature is.
        backdrop(w, h, yaw, (float) Stage.horizon(h, pitch, view.transformPosition(new Vector3f()).y - Stage.radius(size) * scale * Math.sin(Math.toRadians(pitch))), hour);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        // The viewer's right and near sides over the ground, and the lamps' frame.
        Vec3 right = row(view, 0, 1 / scale), near = right.cross(Vec3.UP).normalize();
        Vec3 toward = row(view, 2, 1 / scale);
        if (near.dot(toward) < 0) near = near.scale(-1);
        StageLight light = StageLight.of(setting, hour);
        List<StageLight.Glow> glows = dark || look.glow() == null || look.look() == null ? List.of() : Glows.of(boxes, look.look().glow());
        boolean above = pitch > 1; // from below, the ground would hide the belly
        if (above) {
            lay(pen ? PEN_RADIUS : Stage.radius(size), pen);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
            BufferBuilder b = begin();
            for (Corner c : ground) put(b, view, c, -x, -z, 1, light, glows);
            List<OrientedBox> cast = new ArrayList<>(boxes);
            for (Guest q : guests) cast.addAll(q.boxes());
            for (Baked p : props) {
                double px = p.prop.x() - x, pz = p.prop.z() - z;
                double k = Diorama.shown(px * near.x() + pz * near.z(), px * right.x() + pz * right.z(), p.prop.tall(), pitch, size / 2);
                if (pen && p.prop.tall() <= 2) k = 1; // it can be stood on, so it has to be seen
                if (k <= 0) continue;
                boolean leans = p.prop == slice.dummy() && dummy != null && dummy.lean() != 0;
                for (Corner c : p.corners) put(b, view, leans ? leant(c, p.prop, dummy) : c, -x, -z, (float) k, light, glows);
                if (!leans) for (OrientedBox o : p.boxes) cast.add(new OrientedBox(new Vec3(o.center().x() - x, o.center().y() * k, o.center().z() - z), o.ax(), o.ay(), o.az(), o.hx(), o.hy() * k, o.hz(), o.paint()));
            }
            end(b);
            shade(view, cast, Stage.sun(right, near), light, x, z, slice.radius() + 1, slice::firm);
        }
        if (dark) flatCreature(view, boxes, look, genome, SHAPE);
        else creature(view, boxes, look, genome, light, glows, right, near);
        if (!dark) for (Guest q : guests) creature(view, q.boxes(), q.look(), q.genome(), light, List.of(), right, near);
        if (above) pool(view, x, z, light, glows);
        halos(view, scale, glows, light);
        motes(view, scale, time, hour, size);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
    }

    /** How far off the viewer's eye is in the wide scenes, in screen heights: a view 32 degrees tall. */
    private static final float EYE = 1.74f;

    /** Somebody else in the scene, whose boxes are already where they stand. */
    public record Guest(List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome) {}

    private List<Guest> guests = List.of();
    /** How far from the middle the guests stand, with room round them; 0 without any. */
    private double reach;

    /** Who else is in the scene, all within {@code reach} blocks of its middle. The creature itself may then be nobody, with no boxes. */
    public void guests(List<Guest> all, double reach) {
        guests = all;
        this.reach = reach;
    }

    /** Where a spot of a wide scene is on the screen, 0 to 1 each way, or null when it is behind the viewer. */
    public static double[] on(int w, int h, Matrix4f view, double x, double y, double z) {
        float eye = EYE * h, middle = view.transformPosition(new Vector3f()).z;
        Vector3f p = view.transformPosition(new Vector3f((float) x, (float) y, (float) z));
        double off = 1 + (middle - p.z) / eye;
        return off < 0.02 ? null : new double[]{0.5 + (p.x / w - 0.5) / off, 0.5 + (p.y / h - 0.5) / off};
    }

    private void wide(int w, int h, Matrix4f view, float scale, float yaw, float pitch, double size, Daylight hour, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, double time) {
        float eye = EYE * h, middle = view.transformPosition(new Vector3f()).z;
        Vec3 right = row(view, 0, 1 / scale), near = right.cross(Vec3.UP).normalize();
        if (near.dot(row(view, 2, 1 / scale)) < 0) near = near.scale(-1);
        float horizon = h * 0.5f - eye * (float) Math.tan(Math.toRadians(Math.max(-60, Math.min(60, pitch))));
        lay(size, eye / scale, near);
        int haze = Backdrop.haze(setting, hour, low, scene == Scene.SHORE);
        far(w, h, yaw, horizon, eye, hour);
        StageLight light = StageLight.of(setting, hour);
        List<StageLight.Glow> glows = dark || look == null || look.glow() == null || look.look() == null ? List.of() : Glows.of(boxes, look.look().glow());
        // How high over the creature's ground the eye is.
        boolean above = new Matrix4f(view).invert().transformPosition(new Vector3f(w / 2f, h / 2f, middle + eye)).y > 0.15f;
        Matrix4f lens = lens(w, h, middle, eye, scale), plain = new Matrix4f();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lens, com.mojang.blaze3d.vertex.VertexSorting.DISTANCE_TO_ORIGIN);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(plain);
        RenderSystem.applyModelViewMatrix();
        if (above) {
            wide.ground(view, lens, light, hour, glows, haze, right, near, size / 2, eye / scale);
            List<OrientedBox> cast = new ArrayList<>(boxes);
            cast.addAll(wide.solid);
            for (Guest q : guests) cast.addAll(q.boxes());
            shade(view, cast, Stage.sun(right, near), light, 0, 0, Math.max(Math.max(Stage.radius(size), (int) Math.ceil(ring) + 1), (int) Math.ceil(reach)) + 1, wide.country::firm);
        }
        if (dark) flatCreature(view, boxes, look, genome, SHAPE);
        else if (look != null) creature(view, boxes, look, genome, light, glows, right, near);
        for (Guest q : guests) creature(view, q.boxes(), q.look(), q.genome(), light, List.of(), right, near);
        if (above) wide.water(view, lens, haze);
        halos(view, scale, glows, light);
        motes(view, scale, time, hour, size);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.clear(256, Minecraft.ON_OSX); // depths through the lens mean nothing to what is drawn next
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
    }

    /** Lays the wide country, again when the viewer has moved back among its trees or the Nest has to grow. */
    private void lay(double size, double eye, Vec3 near) {
        int clear = Math.min(28, (int) Math.ceil((eye + 2) / 4) * 4);
        boolean set = scene == Scene.CAMP || scene == Scene.TOWN;
        double nest = scene == Scene.NEST ? NestBed.radius(size) : set ? StageSet.bare(size) : 0;
        if (wide != null && wide.country.clear() >= clear && ring == nest) return;
        long from = System.nanoTime();
        if (wide != null) wide.close();
        ring = nest;
        if (seaward == null) seaward = near.scale(-1);
        Country c = scene == Scene.SHORE ? Country.shore(setting, cover, clear, size / 2 + 0.8, seaward.x(), seaward.z(), seed) : Country.land(setting, cover, clear, nest > 0 ? Math.max(nest + 1.9, reach) : 0, seed);
        wide = new WideGround(this, setting, c, set || nest <= 0 ? List.of() : NestBed.of(nest, seaward, seed),
                scene == Scene.CAMP ? StageSet.camp(size, seaward) : scene == Scene.TOWN ? StageSet.town(size, seaward) : List.of(), scene == Scene.SHORE);
        com.mojang.logging.LogUtils.getLogger().debug("Laid {} {} in {} ms", setting, scene, (System.nanoTime() - from) / 1_000_000);
    }

    /**
     * From the screen's space to what the eye sees: a point as far off as the creature's middle stays where it is, and others
     * draw toward the middle of the screen, or away from it, by how far off they are.
     */
    private static Matrix4f lens(int w, int h, float middle, float eye, float scale) {
        float first = 0.05f, last = (500 * scale + eye) / eye, a = (last + first) / (last - first), b = -first * (1 + a);
        return new Matrix4f().zero().m00(2f / w).m30(-1).m11(-2f / h).m31(1).m22(-a / eye).m32(a * (1 + middle / eye) + b).m23(-1 / eye).m33(1 + middle / eye);
    }

    /** The sky down to the horizon, and what stands on it. */
    private void far(int w, int h, float yaw, float horizon, float eye, Daylight hour) {
        paint(hour);
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        Matrix4f m = new Matrix4f();
        float line = 0.46f, up = Math.max(0, line - horizon / h);
        if (horizon > 0) flat(m, SKY, 0, 0, w, horizon, 0, up, 1, line);
        flat(m, SKY, 0, Math.max(0, horizon), w, h, 0, line, 1, line);
        if (scene != Scene.SHORE) {
            // As big as it is at that distance: the skyline goes round twice.
            float px = eye * (float) Math.PI / Backdrop.LAND_W, across = w / px / Backdrop.LAND_W, turn = yaw / 180;
            RenderSystem.setShaderColor(1, 1, 1, setting.open() ? 0.4f : 0.65f); // deep in the haze, behind land that is in it already
            flat(m, LAND, 0, horizon - Backdrop.HORIZON * px, w, horizon, turn, 0, turn + across, Backdrop.HORIZON / (float) Backdrop.LAND_H);
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }

    /** Draws a few boxes of a creature over a picture that is done, near the viewer and in the same light. */
    void held(Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, Daylight hour) {
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        Vec3 right = row(view, 0, 1);
        creature(view, boxes, look, genome, StageLight.of(setting, hour), List.of(), right, right.cross(Vec3.UP).normalize());
        RenderSystem.enableCull();
    }

    /** The dummy's corner as it leans, turning about its foot on the side it leans to. */
    private static Corner leant(Corner c, Diorama.Prop p, PracticeDummy dummy) {
        double a = dummy.lean(), dx = Math.sin(dummy.away()), dz = Math.cos(dummy.away()), foot = Math.signum(a) * 0.5;
        double along = (c.x - p.x()) * dx + (c.z - p.z()) * dz, off = along - foot, to = foot + off * Math.cos(a) + c.y * Math.sin(a);
        return new Corner((float) (c.x + (to - along) * dx), (float) (c.y * Math.cos(a) - off * Math.sin(a)), (float) (c.z + (to - along) * dz), c.u, c.v, c.shade, c.tint);
    }

    /** Where the dummy's head is, or null when there is none. */
    Vec3 dummyHead() { return slice == null || slice.dummy() == null ? null : new Vec3(slice.dummy().x(), 2.3, slice.dummy().z()); }

    /** How high a body stands at a place in the test pen. */
    double floor(double x, double z) { return slice == null || !forPen ? 0 : slice.floor(x, z); }

    /** Which way in the creature's space a screen axis (0 right, 1 up, 2 toward the viewer) points. */
    private static Vec3 row(Matrix4f m, int axis, float k) {
        Vector3f r = new Vector3f(axis == 0 ? m.m00() : m.m02(), axis == 0 ? m.m10() : m.m12(), axis == 0 ? m.m20() : m.m22()).mul(k);
        return new Vec3(r.x, r.y, r.z).normalize();
    }

    // ---- the sky ---------------------------------------------------------------------------------------------

    private void paint(Daylight hour) {
        if (painted == hour) return;
        skyTexture = upload(SKY, skyTexture, Backdrop.sky(setting, hour, top, low));
        landTexture = upload(LAND, landTexture, Backdrop.land(setting, hour, low, setting.hills()));
        painted = hour;
    }

    private void backdrop(int w, int h, float yaw, float horizon, Daylight hour) {
        paint(hour);
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f m = new Matrix4f(); // the screen's own space: the creature's transform is already on the stack
        RenderSystem.disableCull();
        flat(m, SKY, 0, 0, w, h, 0, 0, 1, 1);
        // The skyline is drawn as wide as the sky, twice round for a whole turn, and what is under it is its last row drawn out.
        float px = h / (float) Backdrop.SKY_H, wide = Math.max(w / px, 1) / Backdrop.LAND_W, y0 = horizon - Backdrop.HORIZON * px;
        float turn = yaw / 360, y1 = y0 + Backdrop.LAND_H * px, last = 1 - 0.5f / Backdrop.LAND_H;
        flat(m, LAND, 0, y0, w, y1, turn, 0, turn + wide, 1);
        if (y1 < h) flat(m, LAND, 0, y1, w, h, turn, last, turn + wide, last);
    }

    private static void flat(Matrix4f m, ResourceLocation texture, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder b = begin();
        b.addVertex(m, x0, y0, 0).setUv(u0, v0).setColor(-1);
        b.addVertex(m, x0, y1, 0).setUv(u0, v1).setColor(-1);
        b.addVertex(m, x1, y1, 0).setUv(u1, v1).setColor(-1);
        b.addVertex(m, x1, y0, 0).setUv(u1, v0).setColor(-1);
        end(b);
    }

    // ---- the slice -------------------------------------------------------------------------------------------

    /** Bakes the slice again when it must grow; but not when it could shrink, so a drag doesn't rebuild it back and forth. */
    private void lay(int radius, boolean pen) {
        if (slice != null && forPen == pen && slice.radius() >= radius) return;
        forPen = pen;
        slice = Diorama.of(setting, cover, radius, seed, pen);
        ground = bakeSides(slice.ground());
        props = new ArrayList<>();
        for (Diorama.Prop p : slice.props()) {
            List<Corner> c = new ArrayList<>(bakeSides(Diorama.sides(p)));
            List<OrientedBox> boxes = new ArrayList<>();
            for (Diorama.Block b : p.blocks()) {
                if (!Diorama.full(b.id())) bakePlant(b, 0, c);
                else if (p.tall() > 1) boxes.add(new OrientedBox(new Vec3(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.5, 0.5, 0.5, OrientedBox.Paint.WHITE));
            }
            props.add(new Baked(p, c, boxes));
        }
    }

    private static BlockState state(String id) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private int tint(BlockState s, int index) {
        var mc = Minecraft.getInstance();
        return index < 0 ? WHITE : mc.getBlockColors().getColor(s, colours, here, index) & WHITE;
    }

    /** The game's own picture of each side: whatever quads the block's model has facing that way. */
    List<Corner> bakeSides(List<Diorama.Face> faces) {
        List<Corner> out = new ArrayList<>(faces.size() * 4);
        var shaper = Minecraft.getInstance().getBlockRenderer();
        Map<String, BlockState> states = new java.util.HashMap<>();
        for (Diorama.Face f : faces) {
            Diorama.Block b = f.block();
            BlockState s = states.computeIfAbsent(b.id(), EditorStage::state);
            RandomSource random = RandomSource.create(b.x() * 31L + b.y() * 17L + b.z() * 131L);
            for (var q : shaper.getBlockModel(s).getQuads(s, Direction.from3DDataValue(f.side()), random, ModelData.EMPTY, null)) {
                int tint = tint(s, q.getTintIndex());
                for (int i = 0; i < 4; i++) {
                    float[] v = vertex(q.getVertices(), i);
                    out.add(new Corner(b.x() + v[0], b.y() + v[1], b.z() + v[2], v[3], v[4], shadeAt(f, v), tint));
                }
            }
        }
        return out;
    }

    /** The shade of whichever corner of the side a vertex is nearest to: models go round their corners their own way. */
    private static float shadeAt(Diorama.Face f, float[] v) {
        int best = 0;
        double near = 9;
        for (int c = 0; c < 4; c++) {
            int[] k = Diorama.CORNERS[f.side()][c];
            double d = Math.abs(k[0] - v[0]) + Math.abs(k[1] - v[1]) + Math.abs(k[2] - v[2]);
            if (d < near) { near = d; best = c; }
        }
        return f.shade()[best];
    }

    /** All of a plant's quads, lit as its top is and a little darker at the foot, which is {@code foot} up. */
    void bakePlant(Diorama.Block b, int foot, List<Corner> out) {
        var mc = Minecraft.getInstance();
        BlockState s = state(b.id());
        var model = mc.getBlockRenderer().getBlockModel(s);
        var nudge = s.getOffset(mc.level, new BlockPos(b.x(), 0, b.z()));
        java.util.Set<List<Integer>> seen = new java.util.HashSet<>();
        for (int d = -1; d < 6; d++) {
            Direction side = d < 0 ? null : Direction.from3DDataValue(d);
            for (var q : model.getQuads(s, side, RandomSource.create(b.x() * 31L + b.z()), ModelData.EMPTY, null)) {
                // A leaf is two sides in one place, which would flicker into each other here, where both are drawn: one is enough.
                double mx = 0, my = 0, mz = 0, skew = 0;
                for (int i = 0; i < 4; i++) {
                    float[] v = vertex(q.getVertices(), i);
                    mx += v[0];
                    my += v[1];
                    mz += v[2];
                    skew += v[0] * v[2];
                }
                if (!seen.add(List.of((int) Math.round(mx * 256), (int) Math.round(my * 256), (int) Math.round(mz * 256), (int) Math.round(skew * 256)))) continue;
                int tint = tint(s, q.getTintIndex());
                for (int i = 0; i < 4; i++) {
                    float[] v = vertex(q.getVertices(), i);
                    out.add(new Corner(b.x() + v[0] + (float) nudge.x, b.y() + v[1], b.z() + v[2] + (float) nudge.z, v[3], v[4], b.y() == foot ? 0.7f + 0.3f * Math.min(1, v[1]) : 1, tint));
                }
            }
        }
    }

    /** x, y, z, u and v of a baked quad's vertex. */
    private static float[] vertex(int[] data, int i) {
        int at = i * (data.length / 4);
        return new float[]{Float.intBitsToFloat(data[at]), Float.intBitsToFloat(data[at + 1]), Float.intBitsToFloat(data[at + 2]),
                Float.intBitsToFloat(data[at + 4]), Float.intBitsToFloat(data[at + 5])};
    }

    private static void put(BufferBuilder b, Matrix4f view, Corner c, double dx, double dz, float tall, StageLight light, List<StageLight.Glow> glows) {
        float x = (float) (c.x + dx), y = c.y > 0 ? c.y * tall : c.y, z = (float) (c.z + dz);
        b.addVertex(view, x, y, z).setUv(c.u, c.v).setColor(times(light.land(new Vec3(x, y, z), c.shade, glows), c.tint));
    }

    static int times(int argb, int rgb) {
        if (rgb == WHITE) return argb;
        return argb & 0xFF000000 | (argb >> 16 & 255) * (rgb >> 16 & 255) / 255 << 16 | (argb >> 8 & 255) * (rgb >> 8 & 255) / 255 << 8 | (argb & 255) * (rgb & 255) / 255;
    }

    /** The picture of what a pool holds. */
    TextureAtlasSprite surface(String liquid) {
        boolean lava = liquid.equals("lava");
        if (!lava && !liquid.equals("water")) return picture(liquid);
        var fluid = lava ? Fluids.LAVA : Fluids.WATER;
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions.of(fluid).getStillTexture());
    }

    int waterTint(String liquid) { return liquid.equals("water") ? BiomeColors.getAverageWaterColor(colours, here) & WHITE : WHITE; }

    /** A block's main picture, which is its side where the sides differ. */
    static TextureAtlasSprite picture(String id) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(state(id)).getParticleIcon(ModelData.EMPTY);
    }

    /** The pool's surface, just under the ground's. */
    private void pool(Matrix4f view, double x, double z, StageLight light, List<StageLight.Glow> glows) {
        if (slice == null || slice.pool().isEmpty()) return;
        boolean lava = slice.liquid().equals("lava");
        TextureAtlasSprite s = surface(slice.liquid());
        int tint = waterTint(slice.liquid()), alpha = lava ? 0xFF000000 : 0xB8000000;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        BufferBuilder b = begin();
        for (int[] p : slice.pool()) for (int i = 0; i < 4; i++) {
            int[] c = Diorama.CORNERS[1][i];
            Vec3 at = new Vec3(p[0] + c[0] - x, -0.12, p[1] + c[2] - z);
            int colour = lava ? -1 : times(light.land(at, 1, glows), tint) & WHITE | alpha;
            b.addVertex(view, (float) at.x(), (float) at.y(), (float) at.z()).setUv(c[0] == 0 ? s.getU0() : s.getU1(), c[2] == 0 ? s.getV0() : s.getV1()).setColor(colour);
        }
        end(b);
    }

    // ---- the creature and its shadow ---------------------------------------------------------------------------

    private void shade(Matrix4f view, List<OrientedBox> boxes, Vec3 sun, StageLight light, double x, double z, int reach, Diorama.Firm ground) {
        int size = reach * 2 * GroundShadow.PX;
        if (shadow == null || shadow.size() != size) {
            shadow = new GroundShadow(reach);
            shadowTexture = new DynamicTexture(new NativeImage(size, size, true));
            Minecraft.getInstance().getTextureManager().register(SHADOW, shadowTexture); // lets go of the one before
        }
        shadow.cast(boxes, sun);
        NativeImage px = shadowTexture.getPixels();
        // Only where there is ground to fall on: not over the slice's edge, nor on the pool.
        int ox = (int) Math.round(x * GroundShadow.PX) - size / 2, oz = (int) Math.round(z * GroundShadow.PX) - size / 2;
        for (int j = 0; j < size; j++) {
            int bz = Math.floorDiv(j + oz, GroundShadow.PX);
            for (int i = 0; i < size; ) {
                int bx = Math.floorDiv(i + ox, GroundShadow.PX), to = Math.min(size, (bx + 1) * GroundShadow.PX - ox);
                boolean firm = ground.at(bx, bz);
                for (; i < to; i++) px.setPixelRGBA(i, j, firm ? (int) (shadow.at(i, j) * light.shadow() * 255) << 24 : 0);
            }
        }
        shadowTexture.upload();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, SHADOW);
        BufferBuilder b = begin();
        for (int i = 0; i < 4; i++) {
            int[] c = Diorama.CORNERS[1][i];
            b.addVertex(view, (c[0] * 2 - 1) * reach, 0.01f, (c[2] * 2 - 1) * reach).setUv(c[0], c[2]).setColor(-1);
        }
        end(b);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void creature(Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, StageLight light, List<StageLight.Glow> glows, Vec3 right, Vec3 near) {
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        for (int pass = 0; pass < 2; pass++) {
            BufferBuilder b = begin();
            for (OrientedBox box : boxes) {
                if (box.skin() == null != (pass == 0)) continue;
                int tint = pass == 0 ? CreatureRenderer.colour(genome, box.paint()) & WHITE : WHITE;
                for (int f = 0; f < 6; f++) {
                    if (box.skin() != null && box.skin().bare(f)) continue;
                    int[] corners = OrientedBox.FACES.get(f);
                    Vec3 n = box.faceNormal(f), seen = new Vec3(n.dot(right), n.y(), n.dot(near));
                    for (int k = 0; k < 4; k++) corner(b, view, box, f, corners[k], k, look, times(light.body(seen, box.corner(corners[k]), glows), tint));
                }
            }
            if (pass == 1 && look.skin() != null) glints(b, view, boxes, look, light, glows, right, near);
            RenderSystem.setShaderTexture(0, pass == 0 ? CreatureRenderer.SKIN : look.atlas());
            end(b);
        }
        if (look.glow() == null) return;
        // What glows is added on top, whatever the hour.
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.setShaderTexture(0, look.glow());
        BufferBuilder b = begin();
        for (OrientedBox box : boxes) if (box.skin() != null && box.skin().glow())
            for (int f = 0; f < 6; f++) for (int k = 0; k < 4 && !box.skin().bare(f); k++) corner(b, view, box, f, OrientedBox.FACES.get(f)[k], k, look, -1);
        end(b);
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** The light in the eyes, on the side of the brightest lamp however the creature is turned. The rich skin has none of its own. */
    private static void glints(BufferBuilder b, Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, StageLight light, List<StageLight.Glow> glows, Vec3 right, Vec3 near) {
        PoseStack at = new PoseStack();
        at.mulPose(view);
        Vec3 way = right.scale(StageLight.KEY.x()).add(Vec3.UP.scale(StageLight.KEY.y())).add(near.scale(StageLight.KEY.z()));
        for (var g : look.skin().glints(boxes, way)) {
            OrientedBox eye = g.eye();
            Vec3 n = eye.az();
            CreatureRenderer.eyePixel(b, at.last(), eye, g.at(), LivingSkin.WHITE_U / look.width(), (look.height() - 0.5f) / look.height(),
                    0, 0, light.body(new Vec3(n.dot(right), n.y(), n.dot(near)), eye.center(), glows));
        }
    }

    static void corner(BufferBuilder b, Matrix4f view, OrientedBox box, int face, int corner, int k, CreatureLooks.Entry look, int argb) {
        corner(b, view, box, face, corner, k, look.width(), look.height(), argb);
    }

    /** A corner of a box whose picture is this many pixels wide and high. */
    static void corner(BufferBuilder b, Matrix4f view, OrientedBox box, int face, int corner, int k, int width, int height, int argb) {
        Vec3 c = box.corner(corner);
        float u = k == 1 || k == 2 ? 1 : 0, v = k >= 2 ? 1 : 0;
        if (box.skin() != null) {
            float[] uv = box.skin().corner(face, (corner & 1) != 0 ? 1 : -1, (corner & 2) != 0 ? 1 : -1, (corner & 4) != 0 ? 1 : -1);
            u = uv[0] / width;
            v = uv[1] / height;
        }
        b.addVertex(view, (float) c.x(), (float) c.y(), (float) c.z()).setUv(u, v).setColor(argb);
    }

    // ---- light and life in the air ------------------------------------------------------------------------------

    /** A soft light round each glowing part, brighter the darker it is. */
    private void halos(Matrix4f view, float scale, List<StageLight.Glow> glows, StageLight light) {
        if (glows.isEmpty() || light.glow() < 0.3) return;
        List<float[]> spots = new ArrayList<>();
        for (StageLight.Glow l : glows) spots.add(new float[]{(float) l.at().x(), (float) l.at().y(), (float) l.at().z(), 0.8f, (float) l.r(), (float) l.g(), (float) l.b(), (float) light.glow() * 0.45f});
        spots(view, scale, spots, 0.4f);
    }

    /**
     * Small lights and specks drifting round the creature: seeds by day, fireflies by night, bubbles under water, sparks in the
     * Nether. Each goes its own slow way by the clock, so nothing has to be kept.
     */
    private void motes(Matrix4f view, float scale, double time, Daylight hour, double size) {
        List<float[]> out = new ArrayList<>();
        double wide = Math.max(3.5, size * 1.6), tall = Math.max(2.5, size * 1.2);
        boolean night = hour == Daylight.NIGHT;
        int rgb = switch (setting) { case SEABED -> 0xBFEFFF; case CAVES -> 0x7FE8D8; case NETHER -> 0xFF9A40; case END -> 0xC79BFF; default -> night ? 0xE8F07A : 0xFFFBE0; };
        double rise = setting == Setting.SEABED || setting == Setting.NETHER ? 0.35 : 0;
        for (int i = 0; i < 18; i++) {
            double a = i * 2.399 + Math.sin(time * 0.13 + i) * 0.4, r = wide * (0.45 + 0.55 * ((i * 0.618) % 1));
            double y = ((i * 0.377) % 1 * tall + time * rise * (0.6 + 0.8 * ((i * 0.29) % 1))) % tall + 0.25 + Math.sin(time * 0.7 + i * 1.7) * 0.12;
            double lit = setting.open() && night || setting == Setting.CAVES ? Math.max(0, Math.sin(time * 1.3 + i * 2.1)) : 0.55;
            if (lit <= 0.02) continue;
            out.add(new float[]{(float) (Math.cos(a) * r), (float) y, (float) (Math.sin(a) * r), night && setting.open() ? 0.11f : 0.045f, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, (float) lit});
        }
        spots(view, scale, out, 0);
    }

    /** Round lights facing the viewer: x, y, z, half their width in blocks, red, green, blue and strength. */
    private void spots(Matrix4f view, float scale, List<float[]> spots, float nearer) { spots(view, scale, spots, nearer, true); }

    /** @param add whether they are light, added to what is behind, or colour laid over it */
    private void spots(Matrix4f view, float scale, List<float[]> spots, float nearer, boolean add) {
        if (haloTexture == null) {
            Img soft = new Img(32, 32);
            for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
                double d = Math.max(0, 1 - Math.hypot(x - 15.5, y - 15.5) / 16);
                soft.set(x, y, (int) (d * d * 255) << 24 | WHITE);
            }
            haloTexture = upload(HALO, null, soft);
        }
        RenderSystem.enableBlend();
        if (add) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        else RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, HALO);
        Matrix4f still = new Matrix4f();
        for (float[] s : spots) {
            Vector3f p = view.transformPosition(new Vector3f(s[0], s[1], s[2]));
            float half = s[3] * scale, z = p.z + nearer * scale;
            // The plain shader drops anything fainter than a tenth, so the strength goes in the colour of each light instead.
            RenderSystem.setShaderColor(s[4], s[5], s[6], Math.min(1, s[7]));
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            b.addVertex(still, p.x - half, p.y - half, z).setUv(0, 0);
            b.addVertex(still, p.x - half, p.y + half, z).setUv(0, 1);
            b.addVertex(still, p.x + half, p.y + half, z).setUv(1, 1);
            b.addVertex(still, p.x + half, p.y - half, z).setUv(1, 0);
            end(b);
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
    }

    /** Soft specks in the air, each in its own colour: puffs of paint. Only where nothing hides them. */
    void specks(Matrix4f view, float scale, List<EditorPops.Speck> specks) {
        if (specks.isEmpty()) return;
        List<float[]> out = new ArrayList<>();
        for (var s : specks) out.add(new float[]{(float) s.at().x(), (float) s.at().y(), (float) s.at().z(), (float) s.half(), (s.rgb() >> 16 & 255) / 255f, (s.rgb() >> 8 & 255) / 255f, (s.rgb() & 255) / 255f, (float) s.alpha()});
        RenderSystem.enableDepthTest();
        spots(view, scale, out, 0.3f, false);
        RenderSystem.disableBlend();
    }

    /** Lights over the whole screen, by its own coordinates. */
    void lights(List<float[]> spots) {
        RenderSystem.disableDepthTest();
        spots(new Matrix4f(), 1, spots, 0, true);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }

    /** Parts that have come off, in the colours of the creature they were on. */
    void parts(Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, Daylight hour) {
        Vec3 right = row(view, 0, 1), near = right.cross(Vec3.UP).normalize();
        if (near.dot(row(view, 2, 1)) < 0) near = near.scale(-1);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        creature(view, boxes, look, genome, StageLight.of(setting, hour), List.of(), right, near);
        RenderSystem.enableCull();
    }

    /** The far one of a pair being dragged, seen through the body. It draws over everything there is, so it comes last. */
    void twin(Matrix4f view, List<OrientedBox> twin, CreatureLooks.Entry look, Genome genome) {
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        // Its nearest sides first, unseen, so that what is behind them doesn't show through.
        RenderSystem.colorMask(false, false, false, false);
        flatCreature(view, twin, look, genome, 0xFFFFFFFF);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        flatCreature(view, twin, look, genome, 0x70D8F4FF);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /**
     * The creature in one colour on another over the whole screen, to judge its outline alone.
     *
     * @param view the creature's own space to the screen
     */
    static void outline(GuiGraphics g, int w, int h, Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, int ground, int ink) {
        // The pose here is the creature's own, turned and scaled: the ground is the screen's.
        g.pose().pushPose();
        g.pose().setIdentity();
        g.fill(0, 0, w, h, ground);
        g.flush();
        g.pose().popPose();
        // The ground is behind all of the creature, however far back its tail reaches.
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        for (boolean skinned : new boolean[]{false, true}) {
            // Takes only the cut-out from the texture, and the colour from the corners.
            RenderSystem.setShader(GameRenderer::getRendertypeOutlineShader);
            RenderSystem.setShaderTexture(0, skinned ? look.atlas() : CreatureRenderer.SKIN);
            BufferBuilder b = begin();
            for (OrientedBox box : boxes) {
                if (box.skin() != null != skinned) continue;
                for (int f = 0; f < 6; f++) for (int k = 0; k < 4 && (box.skin() == null || !box.skin().bare(f)); k++) corner(b, view, box, f, OrientedBox.FACES.get(f)[k], k, look, ink);
            }
            end(b);
        }
        RenderSystem.enableCull();
    }

    /** Boxes in the creature's own colours with no light on them, all tinted alike. */
    private static void flatCreature(Matrix4f view, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, int tint) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        for (int pass = 0; pass < 2; pass++) {
            BufferBuilder b = begin();
            for (OrientedBox box : boxes) {
                if (box.skin() == null != (pass == 0)) continue;
                int colour = pass == 0 ? times(tint, CreatureRenderer.colour(genome, box.paint()) & WHITE) : tint;
                for (int f = 0; f < 6; f++) for (int k = 0; k < 4 && (box.skin() == null || !box.skin().bare(f)); k++) corner(b, view, box, f, OrientedBox.FACES.get(f)[k], k, look, colour);
            }
            RenderSystem.setShaderTexture(0, pass == 0 ? CreatureRenderer.SKIN : look.atlas());
            end(b);
        }
    }

    /** A skin that is on no creature yet, such as paint half way over: the look with it on. */
    CreatureLooks.Entry wearing(CreatureLooks.Entry look, Img skin) {
        washTexture = upload(WASH, washTexture, skin);
        return new CreatureLooks.Entry(look.look(), WASH, look.glow(), look.width(), look.height(), look.skin());
    }

    // ---- drawing helpers ---------------------------------------------------------------------------------------

    static BufferBuilder begin() {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    static void end(BufferBuilder b) {
        var mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /** Puts a picture in a texture, the one it had if that still fits. */
    private static DynamicTexture upload(ResourceLocation as, DynamicTexture was, Img img) {
        NativeImage px = was == null ? null : was.getPixels();
        boolean fits = px != null && px.getWidth() == img.w() && px.getHeight() == img.h();
        if (!fits) px = new NativeImage(img.w(), img.h(), false);
        for (int y = 0; y < img.h(); y++) for (int x = 0; x < img.w(); x++) {
            int c = img.get(x, y);
            px.setPixelRGBA(x, y, c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255);
        }
        if (fits) {
            was.upload();
            return was;
        }
        DynamicTexture t = new DynamicTexture(px);
        Minecraft.getInstance().getTextureManager().register(as, t);
        return t;
    }

    /** Lets go of its textures. Their names are fixed, so only one stage can be open at a time. */
    public void close() {
        var textures = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation r : List.of(SKY, LAND, SHADOW, HALO, WASH)) textures.release(r);
        skyTexture = landTexture = shadowTexture = haloTexture = washTexture = null;
        shadow = null;
        painted = null;
        if (wide != null) wide.close();
        wide = null;
    }
}
