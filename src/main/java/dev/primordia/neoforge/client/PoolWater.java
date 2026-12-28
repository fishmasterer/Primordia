package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.tidepool.OpenSea;
import dev.primordia.core.tidepool.PoolLight;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ground.ShaderPack;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntBinaryOperator;

/**
 * The water a Spawnling swims in ({@link PoolLight}): murk that is lighter above and darker below, a rippling surface
 * with the sky in it, shafts of sun, and a net of light moving over the seabed. Drawn with the game's own shaders, for
 * the Spawnling and for a creature in the open sea ({@link OpenSea}); the setting {@code spawnlingSea} turns it off, and it leaves the water to a shader pack.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolWater {
    private PoolWater() {}

    /** How far around the eyes the water is looked over, and how far up and down, in blocks. */
    private static final int RANGE = 26, TALL = 24;
    /** Blocks the net of light covers before it repeats: on the seabed (two nets crossing) and on the surface. */
    private static final double NET_FINE = 1.6, NET_WIDE = 2.7, WAVES = 3.4, SWELL = 7.9;

    /** One lit block of seabed: its top's height, how much sky reaches it (0 to 1) and the water over it. */
    private record Bed(int x, float y, int z, float sky, float under) {}

    /** A square of open surface so many blocks wide, and how much water is under it. */
    private record Top(int x, float y, int z, float deep, int wide) {}

    private static final List<Bed> BED = new ArrayList<>();
    private static final List<Top> TOPS = new ArrayList<>();
    private static BlockPos centre;
    private static int age;

    /** Whether the richer sea is drawn: its setting, and no shader pack. */
    static boolean rich() {
        return PrimordiaConfig.get(PrimordiaClientConfig.POOL_GRAPHICS) == PrimordiaClientConfig.CreatureGraphics.RICH && !ShaderPack.on();
    }

    /** One of the game's own bits, made smaller for a Spawnling's eyes. Its haze of purple specks goes: {@link PoolMotes} has plankton. */
    public static Particle small(Particle made, ParticleType<?> kind) {
        if (made == null || !PoolView.under() || !rich()) return made;
        if (kind == ParticleTypes.UNDERWATER) made.remove();
        else if (!PoolView.sea() && (kind == ParticleTypes.BUBBLE || kind == ParticleTypes.GLOW || kind == ParticleTypes.DUST)) made.scale(0.35f);
        return made;
    }

    // ---- what is round the eyes -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        var p = PoolView.swimmer(mc);
        if (p == null || !PoolView.on() || !rich() || PoolView.sea() && !PoolView.under()) {
            BED.clear();
            TOPS.clear();
            centre = null;
            return;
        }
        if (nets == null) nets = CompletableFuture.supplyAsync(PoolWater::paint, Util.backgroundExecutor());
        BlockPos here = BlockPos.containing(p.getEyePosition());
        if (centre == null || ++age > 40 || here.distManhattan(centre) > 3) look(p.level(), here);
    }

    /** Finds the seabed and the surface in every column round the eyes. */
    private static void look(Level level, BlockPos eye) {
        BED.clear();
        TOPS.clear();
        centre = eye;
        age = 0;
        int r = Math.min(RANGE, (int) Math.ceil(PoolView.murk()));
        boolean sea = PoolView.sea();
        int tall = sea ? OpenSea.LOOK_UP : TALL;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = eye.getX() - r; x <= eye.getX() + r; x++)
            for (int z = eye.getZ() - r; z <= eye.getZ() + r; z++) {
                int dx = x - eye.getX(), dz = z - eye.getZ();
                if (dx * dx + dz * dz > r * r) continue;
                int y = eye.getY(), low, high;
                // Where the bottom is higher than the eyes, the water starts further up.
                while (y < eye.getY() + tall && !water(level, m.set(x, y, z))) y++;
                if (y == eye.getY() + tall) continue;
                for (low = y; low > y - TALL && water(level, m.set(x, low - 1, z)); ) low--;
                for (high = y; high < y + tall && water(level, m.set(x, high + 1, z)); ) high++;
                boolean air = level.getBlockState(m.set(x, high + 1, z)).isAir();
                float top = high + level.getFluidState(m.set(x, high, z)).getHeight(level, m);
                if (air && !(sea && cell(eye, x, z))) TOPS.add(new Top(x, top - 0.015f, z, top - low, 1));
                float sky = level.getBrightness(LightLayer.SKY, m.set(x, high + 1, z)) / 15f;
                BlockState bed = level.getBlockState(m.set(x, low - 1, z));
                if (air && sky > 0.3f && bed.isFaceSturdy(level, m, Direction.UP)) BED.add(new Bed(x, low, z, sky, top - low));
            }
        if (sea) far(level, eye);
    }

    /** Whether a column's surface is drawn as part of a wide square, being far enough from the eyes. */
    private static boolean cell(BlockPos eye, int x, int z) {
        double dx = (Math.floorDiv(x, OpenSea.CELL) + 0.5) * OpenSea.CELL - eye.getX(), dz = (Math.floorDiv(z, OpenSea.CELL) + 0.5) * OpenSea.CELL - eye.getZ();
        return dx * dx + dz * dz > (RANGE - 4) * (RANGE - 4);
    }

    /** The surface further off, in wide squares: a creature sees much more of it than a Spawnling does. */
    private static void far(Level level, BlockPos eye) {
        int c = OpenSea.CELL, r = OpenSea.SURFACE / c, ex = Math.floorDiv(eye.getX(), c), ez = Math.floorDiv(eye.getZ(), c);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = ex - r; cx <= ex + r; cx++)
            for (int cz = ez - r; cz <= ez + r; cz++) {
                int x = cx * c, z = cz * c;
                if ((cx - ex) * (cx - ex) + (cz - ez) * (cz - ez) > r * r || !cell(eye, x, z)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + c / 2, z + c / 2) - 1;
                boolean open = y >= eye.getY();
                // Open water at every corner, all at one height. By a coast the game's own surface shows instead.
                for (int k = 0; open && k < 4; k++) {
                    int at = x + (k >> 1) * (c - 1), to = z + (k & 1) * (c - 1);
                    open = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at, to) - 1 == y && water(level, m.set(at, y, to));
                }
                if (open) TOPS.add(new Top(x, y + level.getFluidState(m).getHeight(level, m) - 0.015f, z, 0, c));
            }
    }

    private static boolean water(Level level, BlockPos at) {
        return level.getFluidState(at).is(FluidTags.WATER);
    }

    // ---- pictures, made once ----------------------------------------------------------------------------------

    private static CompletableFuture<byte[][]> nets;
    private static final ResourceLocation[] NETS = new ResourceLocation[PoolLight.FRAMES];
    private static ResourceLocation shaft;

    private static byte[][] paint() {
        byte[][] all = new byte[PoolLight.FRAMES][];
        for (int i = 0; i < all.length; i++) all[i] = PoolLight.net(i);
        return all;
    }

    private static ResourceLocation net(int frame) {
        if (NETS[frame] == null) {
            byte[] net = nets.join()[frame];
            NETS[frame] = picture("pool_net_" + frame, PoolLight.NET, PoolLight.NET, false, (x, y) -> net[y * PoolLight.NET + x] & 255);
        }
        return NETS[frame];
    }

    /** A shaft of sun: soft at its sides and at both ends. */
    private static ResourceLocation shaft() {
        return shaft != null ? shaft : (shaft = picture("pool_shaft", 16, 64, true, (x, y) -> {
            double side = 1 - Math.abs(x - 7.5) / 7.5, down = (y + 0.5) / 64;
            // It comes in slowly too: a quick start shows as a round cap hanging under the surface.
            return (int) (255 * side * side * Mth.smoothstep(Math.min(1, down / 0.35)) * Math.pow(1 - down, 1.3));
        }));
    }

    /** A grey picture as bright as {@code light} says. Solid all over: the game's shader drops what is fainter than a tenth. */
    static ResourceLocation picture(String name, int w, int h, boolean soft, IntBinaryOperator light) {
        NativeImage n = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) n.setPixelRGBA(x, y, 0xFF000000 | light.applyAsInt(x, y) * 0x010101);
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "made/" + name);
        DynamicTexture made = new DynamicTexture(n);
        Minecraft.getInstance().getTextureManager().register(at, made);
        if (soft) made.setFilter(true, false);
        return at;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** After the garden ({@link SeaLifeClient}), whose sand the net of light falls on. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOW)
    public static void render(RenderLevelStageEvent e) {
        var stage = e.getStage();
        boolean back = stage == RenderLevelStageEvent.Stage.AFTER_SKY, bed = stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES,
                front = stage == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        if (!back && !bed && !front || !PoolView.inPool(e.getCamera()) || !rich()) return;
        Minecraft mc = Minecraft.getInstance();
        // Blinded eyes see the game's own short dark, and none of this.
        if (mc.player == null || mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS)) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Scene s = new Scene(e.getCamera().getPosition(), new Vec3(e.getCamera().getLookVector()), PoolView.water(), PoolView.sun(), PoolView.murk(),
                (mc.level.getGameTime() % 24000 + partial) / 20.0, PoolLight.slant(mc.level.getTimeOfDay(partial)));
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.set(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        try {
            if (back) murk(s);
            else if (nets != null && nets.isDone() && !nets.isCompletedExceptionally()) {
                if (bed) seabed(s);
                else {
                    surface(s);
                    shafts(s);
                    PoolMotes.draw(s, PoolView.glow());
                }
            }
        } finally {
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** What a frame is drawn by: the eyes and where they look, the water, the time in seconds, and the way the light falls. */
    record Scene(Vec3 cam, Vec3 look, PoolLight.Water water, double sun, double murk, double seconds, double[] slant) {
        /** Whether something about here (from the eyes) can be on the screen at all. */
        boolean ahead(double x, double y, double z) {
            return x * look.x + y * look.y + z * look.z > -1.5;
        }

        /** The cosine of the angle between a way of this length and the sun. */
        double sunward(double x, double y, double z, double length) {
            return -(x * slant[0] + y * slant[1] + z * slant[2]) / Math.max(1e-4, length);
        }

        ResourceLocation net() {
            return PoolWater.net((int) (seconds * 20 / PoolLight.FRAME_TICKS) % PoolLight.FRAMES);
        }
    }

    /** Light is added to what is behind it, so how strong it is goes into its colour ({@link #corner}). */
    static void adds() {
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
    }

    static void finish(BufferBuilder b) {
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    static BufferBuilder pictured(ResourceLocation picture) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, picture);
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    /** Behind everything: the murk's own colours all round. */
    private static void murk(Scene s) {
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int rings = 16, sides = 24;
        for (int i = 0; i < rings; i++)
            for (int k = 0; k < sides; k++) {
                sky(b, s, i, k, rings, sides);
                sky(b, s, i, k + 1, rings, sides);
                sky(b, s, i + 1, k + 1, rings, sides);
                sky(b, s, i + 1, k, rings, sides);
            }
        finish(b);
    }

    private static void sky(BufferBuilder b, Scene s, int ring, int side, int rings, int sides) {
        double up = Math.PI * ((double) ring / rings - 0.5), round = Math.PI * 2 * side / sides;
        double x = Math.cos(up) * Math.cos(round), y = Math.sin(up), z = Math.cos(up) * Math.sin(round);
        float[] c = PoolLight.murk(s.water, y, s.sunward(x, y, z, 1), s.sun);
        b.addVertex((float) x * 40, (float) y * 40, (float) z * 40).setColor(c[0], c[1], c[2], 1);
    }

    /** The net of light on the seabed, brighter the more sky reaches it. */
    private static void seabed(Scene s) {
        if (BED.isEmpty() || s.sun < 0.02) return;
        adds();
        RenderSystem.enableDepthTest();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        BufferBuilder b = pictured(s.net());
        for (Bed at : BED) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y - s.cam.y + 0.006), z = (float) (at.z - s.cam.z);
            if (y > 0 || !s.ahead(x + 0.5, y, z + 0.5)) continue;
            // Deeper beds get a softer net.
            double lit = s.sun * at.sky * Math.max(0.25, 1 - at.under / 28);
            double ox = at.x + s.slant[0] * at.under * 0.5, oz = at.z + s.slant[2] * at.under * 0.5;
            for (int layer = 0; layer < 2; layer++) {
                double tile = layer == 0 ? NET_FINE : NET_WIDE, u = wrap(ox + layer * 0.7, tile), v = wrap(oz + layer * 1.3, tile), one = 1 / tile;
                for (int k = 0; k < 4; k++) {
                    int cx = k >> 1, cz = k == 1 || k == 2 ? 1 : 0;
                    double far = Math.sqrt((x + cx) * (x + cx) + y * y + (z + cz) * (z + cz)), a = lit * (layer == 0 ? 0.6 : 0.4) * PoolLight.through(far, Math.min(s.murk, RANGE));
                    corner(b, x + cx, y, z + cz, u + cx * one, v + cz * one, s.water.sun(), a);
                }
            }
        }
        finish(b);
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
    }

    private static double wrap(double at, double tile) {
        double t = at / tile;
        return t - Math.floor(t);
    }

    /** The surface from below: the murk's colour far off, the sky overhead, and bright ripples running through it. */
    private static void surface(Scene s) {
        if (TOPS.isEmpty()) return;
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double reach = PoolView.sea() ? OpenSea.SURFACE : RANGE, range = Math.min(s.murk, reach);
        for (Top at : TOPS) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y - s.cam.y), z = (float) (at.z - s.cam.z);
            if (y < 0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5)) continue;
            // Close overhead a block fills much of the view, so it is cut finer.
            int cut = at.wide > 1 ? 1 : x * x + z * z < 16 ? 4 : x * x + z * z < 64 ? 2 : 1;
            for (int i = 0; i < cut * cut; i++)
                for (int k = 0; k < 4; k++) {
                    float px = x + (i % cut + (k >> 1)) * at.wide / (float) cut, pz = z + (i / cut + (k == 1 || k == 2 ? 1 : 0)) * at.wide / (float) cut;
                    double far = Math.sqrt(px * px + y * y + pz * pz), up = y / far, sunward = s.sunward(px, y, pz, far), near = Math.sqrt(PoolLight.through(far, Math.min(s.murk * 1.4, reach))), sky = PoolLight.window(up);
                    float[] murk = PoolLight.murk(s.water, up, sunward, s.sun), w = s.water.window(), high = s.water.up();
                    double glare = s.sun * 0.6 * Math.pow(Math.max(0, sunward), 60);
                    // Out at the edge of what was looked over it goes over into the murk behind it.
                    float solid = (float) (0.88 * Mth.clamp((range - Math.sqrt(px * px + pz * pz)) / 3, 0, 1));
                    b.addVertex(px, y, pz).setColor(lit(murk[0], high[0], w[0], sky, near, glare * s.water.sun()[0]), lit(murk[1], high[1], w[1], sky, near, glare * s.water.sun()[1]),
                            lit(murk[2], high[2], w[2], sky, near, glare * s.water.sun()[2]), solid);
                }
        }
        finish(b);

        adds();
        b = pictured(s.net());
        for (Top at : TOPS) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y - s.cam.y - 0.004), z = (float) (at.z - s.cam.z);
            if (y < 0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5)) continue;
            for (int layer = 0; layer < 2; layer++) {
                double tile = layer == 0 ? WAVES : SWELL, u = wrap(at.x + s.seconds * 0.12 * (layer == 0 ? 1 : -1), tile), v = wrap(at.z + s.seconds * 0.07, tile), one = 1 / tile;
                for (int k = 0; k < 4; k++) {
                    int cx = (k >> 1) * at.wide, cz = k == 1 || k == 2 ? at.wide : 0;
                    double far = Math.sqrt((x + cx) * (x + cx) + y * y + (z + cz) * (z + cz)), sky = PoolLight.window(y / far);
                    double a = (0.15 + 0.85 * s.sun) * (layer == 0 ? 0.55 : 0.45) * (0.5 + 0.5 * sky) * Math.sqrt(PoolLight.through(far, Math.min(s.murk * 1.3, reach)));
                    corner(b, x + cx, y, z + cz, u + cx * one, v + cz * one, s.water.sun(), a);
                }
            }
        }
        finish(b);
    }

    private static float lit(float murk, float high, float window, double sky, double near, double glare) {
        double over = high * 1.1 + (window * 0.92 - high * 1.1) * sky * 0.8;
        return (float) Mth.clamp(murk + (over - murk) * near + glare, 0, 1);
    }

    /** Shafts of sun, slanting down from the surface, turned to the eyes. */
    private static void shafts(Scene s) {
        if (TOPS.isEmpty() || s.sun < 0.05) return;
        adds();
        RenderSystem.enableDepthTest();
        BufferBuilder b = pictured(shaft());
        double range = Math.min(s.murk, RANGE), longest = PoolView.sea() ? OpenSea.SHAFT : 12;
        Vec3 way = new Vec3(s.slant[0], s.slant[1], s.slant[2]);
        for (Top at : TOPS) {
            if (at.wide > 1) continue;
            PoolLight.Shaft shaft = PoolLight.shaft(Math.floorDiv(at.x, PoolLight.SHAFT_CELL), Math.floorDiv(at.z, PoolLight.SHAFT_CELL));
            if (shaft == null || Mth.floor(shaft.x()) != at.x || Mth.floor(shaft.z()) != at.z || at.deep < 1.5) continue;
            double tall = Math.min(at.deep * 1.1, longest);
            Vec3 from = new Vec3(shaft.x() - s.cam.x, at.y - s.cam.y, shaft.z() - s.cam.z), to = from.add(way.scale(tall)), mid = from.add(way.scale(tall * 0.5));
            if (!s.ahead(mid.x, mid.y, mid.z)) continue;
            Vec3 across = way.cross(mid);
            // How near its line passes the eyes: a shaft you swim into fades instead of flashing past.
            double by = across.length(), a = 0.5 * s.sun * PoolLight.shine(shaft, s.seconds) * Mth.clamp((by - 0.4) / 1.4, 0, 1) * Math.sqrt(PoolLight.through(mid.length(), range * 1.2));
            if (a < 0.01) continue;
            across = across.scale(shaft.width() / 2 / by);
            float[] c = s.water.sun();
            corner(b, from.subtract(across), 0, 0, c, a);
            corner(b, from.add(across), 1, 0, c, a);
            corner(b, to.add(across.scale(1.6)), 1, 1, c, a);
            corner(b, to.subtract(across.scale(1.6)), 0, 1, c, a);
        }
        finish(b);
    }

    private static void corner(BufferBuilder b, Vec3 at, double u, double v, float[] c, double a) {
        corner(b, (float) at.x, (float) at.y, (float) at.z, u, v, c, a);
    }

    static void corner(BufferBuilder b, float x, float y, float z, double u, double v, float[] c, double a) {
        float strong = (float) Mth.clamp(a, 0, 1);
        b.addVertex(x, y, z).setUv((float) u, (float) v).setColor(c[0] * strong, c[1] * strong, c[2] * strong, 1);
    }
}
