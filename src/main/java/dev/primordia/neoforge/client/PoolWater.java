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
import dev.primordia.core.tidepool.SeaSurface;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ground.ShaderPack;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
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

    /** A square of surface so many blocks wide, how much water is under it (0 under a roof, or if not looked for), and how strongly each corner is lit. */
    private record Top(int x, float y, int z, float deep, int wide, float a, float b, float c, float d) {
        /** How strongly it is lit this far along it, both from 0 to 1. */
        float lit(float x, float z) {
            return a == b && b == c && c == d ? a : Mth.lerp(x, Mth.lerp(z, a, b), Mth.lerp(z, d, c));
        }
    }

    /** The surface over one cell of the sea, when it was looked over and for which height. */
    private record Cell(Top[] tops, long at, int sheet) {}

    private static final List<Bed> BED = new ArrayList<>();
    private static final List<Top> TOPS = new ArrayList<>();
    /** The sea round a creature in cells of {@link OpenSea#CELL} blocks, by their place, and the places round the eyes, nearest first. */
    private static final Long2ObjectOpenHashMap<Cell> CELLS = new Long2ObjectOpenHashMap<>();
    private static final int[][] ROUND = round();
    /** Cells looked over in a tick at most, and the ticks a cell far off and one close by stay as they were seen. */
    private static final int LOOKS = 40, OLD = 50, OLD_NEAR = 10;
    private static BlockPos centre;
    private static int age;
    private static long ticks;
    /** The height of the block that is the top of the water over the eyes, or {@link #NO_SHEET}. */
    private static final int NO_SHEET = Integer.MIN_VALUE;
    private static int sheet = NO_SHEET;
    /** Whether the game's own water is drawn thin now ({@link #thin}). Chunks are built on other threads. */
    private static volatile boolean thin;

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
        boolean now = rich() && PrimordiaConfig.get(PrimordiaClientConfig.SEA_VIEW);
        if (now != thin) {
            thin = now;
            if (mc.level != null) mc.levelRenderer.allChanged();
        }
        if (mc.isPaused()) return;
        var p = PoolView.swimmer(mc);
        boolean seen = p != null && PoolView.on() && rich();
        if (!seen || !PoolView.sea()) CELLS.clear();
        if (!seen || PoolView.sea() && !PoolView.under()) {
            BED.clear();
            TOPS.clear();
            centre = null;
            sheet = NO_SHEET;
            if (!seen) return;
        }
        if (nets == null) nets = CompletableFuture.supplyAsync(PoolWater::paint, Util.backgroundExecutor());
        BlockPos here = BlockPos.containing(p.getEyePosition());
        if (PoolView.sea()) {
            if (PoolView.under() && (centre == null || ++age > 40 || here.distManhattan(centre) > 3)) look(p.level(), here);
            cells(p.level(), here);
        } else if (centre == null || ++age > 40 || here.distManhattan(centre) > 3) look(p.level(), here);
    }

    /** Finds the seabed and the surface in every column round the eyes. */
    private static void look(Level level, BlockPos eye) {
        BED.clear();
        TOPS.clear();
        centre = eye;
        age = 0;
        int r = Math.min(RANGE, (int) Math.ceil(PoolView.murk())), n = 2 * r + 1;
        boolean sea = PoolView.sea();
        int tall = sea ? OpenSea.LOOK_UP : TALL;
        float[] height = new float[n * n], lit = new float[n * n], deep = new float[n * n];
        Arrays.fill(height, Float.NaN);
        Int2IntOpenHashMap tops = new Int2IntOpenHashMap();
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
                if (high == y + tall) continue;
                boolean air = level.getBlockState(m.set(x, high + 1, z)).isAir();
                float top = high + level.getFluidState(m.set(x, high, z)).getHeight(level, m);
                int i = (dx + r) * n + dz + r;
                height[i] = top;
                lit[i] = air ? 1 : SeaSurface.covered(level.getBrightness(LightLayer.SKY, m));
                deep[i] = air ? top - low : 0;
                if (air) tops.addTo(high, 1);
                float sky = level.getBrightness(LightLayer.SKY, m.set(x, high + 1, z)) / 15f;
                BlockState bed = level.getBlockState(m.set(x, low - 1, z));
                if (air && sky > 0.3f && bed.isFaceSturdy(level, m, Direction.UP)) BED.add(new Bed(x, low, z, sky, top - low));
            }
        // The water over the eyes is what most of the open columns have the top of.
        int most = 0;
        for (var t : tops.int2IntEntrySet()) if (t.getIntValue() > most) {
            most = t.getIntValue();
            sheet = t.getIntKey();
        }
        SeaSurface.spread(height, lit, n);
        for (int i = 0; i < n * n; i++) {
            if (Float.isNaN(height[i]) || lit[i] <= 0) continue;
            int x = i / n, z = i % n, wx = x + eye.getX() - r, wz = z + eye.getZ() - r;
            if (sea && !near(Math.floorDiv(wx, OpenSea.CELL), Math.floorDiv(wz, OpenSea.CELL))) continue;
            float y = height[i];
            TOPS.add(new Top(wx, y, wz, deep[i], 1, SeaSurface.corner(height, lit, n, x, z, y), SeaSurface.corner(height, lit, n, x, z + 1, y),
                    SeaSurface.corner(height, lit, n, x + 1, z + 1, y), SeaSurface.corner(height, lit, n, x + 1, z, y)));
        }
    }

    /** How far under the game's own surface this one is drawn, and over it from above. */
    private static final float UNDER = 0.015f;

    /** Whether a cell is near enough under water for its surface to be looked over block by block. */
    private static boolean near(int cx, int cz) {
        if (centre == null) return false;
        double dx = (cx + 0.5) * OpenSea.CELL - centre.getX() - 0.5, dz = (cz + 0.5) * OpenSea.CELL - centre.getZ() - 0.5;
        // Its furthest corner is inside what is looked over.
        return dx * dx + dz * dz < (RANGE - 6) * (RANGE - 6);
    }

    private static int[][] round() {
        int r = OpenSea.SURFACE / OpenSea.CELL + 1;
        List<int[]> all = new ArrayList<>();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (x * x + z * z <= r * r) all.add(new int[]{x, z});
        all.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        return all.toArray(int[][]::new);
    }

    /** Looks over the sea further off a few cells at a time, nearest first: a creature sees much more of it than a Spawnling does. */
    private static void cells(Level level, BlockPos eye) {
        ticks++;
        int ex = Math.floorDiv(eye.getX(), OpenSea.CELL), ez = Math.floorDiv(eye.getZ(), OpenSea.CELL), looks = 0;
        for (int i = 0; i < ROUND.length && looks < LOOKS; i++) {
            int cx = ex + ROUND[i][0], cz = ez + ROUND[i][1];
            long at = ChunkPos.asLong(cx, cz);
            Cell had = CELLS.get(at);
            // Not all of them in the same tick again.
            long old = i < 21 ? OLD_NEAR : OLD + (at * 31 & 15);
            if (had != null && had.sheet == sheet && ticks - had.at < old) continue;
            CELLS.put(at, new Cell(cell(level, cx * OpenSea.CELL, cz * OpenSea.CELL), ticks, sheet));
            looks++;
        }
        if (CELLS.size() > ROUND.length * 2) CELLS.long2ObjectEntrySet().removeIf(c -> Math.abs(ChunkPos.getX(c.getLongKey()) - ex) > 16 || Math.abs(ChunkPos.getZ(c.getLongKey()) - ez) > 16);
    }

    /** The surface in one cell: open water, and what of it goes on under a roof, such as a bank that hangs over. */
    private static Top[] cell(Level level, int x, int z) {
        int n = OpenSea.CELL, own = sheet;
        float[] height = new float[n * n], lit = new float[n * n];
        int[] high = new int[n * n];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < n * n; i++) {
            height[i] = Float.NaN;
            high[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + i / n, z + i % n) - 1;
            FluidState top = level.getFluidState(m.set(x + i / n, high[i], z + i % n));
            if (!top.is(FluidTags.WATER) || !top.isSource() || !level.getFluidState(m.move(0, 1, 0)).isEmpty()) continue;
            height[i] = high[i] + top.getOwnHeight();
            lit[i] = 1;
            if (own == NO_SHEET) own = high[i];
        }
        if (own != NO_SHEET) for (int i = 0; i < n * n; i++) {
            if (lit[i] > 0 || high[i] < own) continue;
            FluidState top = level.getFluidState(m.set(x + i / n, own, z + i % n));
            if (!top.is(FluidTags.WATER) || !top.isSource() || water(level, m.move(0, 1, 0))) continue;
            height[i] = own + top.getOwnHeight();
            lit[i] = level.getBlockState(m).isAir() ? 1 : SeaSurface.covered(level.getBrightness(LightLayer.SKY, m.move(0, -1, 0)));
        }
        SeaSurface.Piece[] pieces = SeaSurface.pieces(height, lit, n);
        Top[] out = new Top[pieces.length];
        for (int i = 0; i < out.length; i++) {
            SeaSurface.Piece p = pieces[i];
            out[i] = new Top(x + p.x(), p.y(), z + p.z(), 0, p.wide(), p.lit(), p.lit(), p.lit(), p.lit());
        }
        return out;
    }

    /** The colour the game's own water is built with in the overworld: thinner than its own, so a creature sees through the surface from both sides. */
    public static int thin(int colour, FluidState fluid) {
        Level level = Minecraft.getInstance().level;
        if (!thin || level == null || level.dimension() != Level.OVERWORLD || !fluid.is(FluidTags.WATER)) return colour;
        return colour & 0xFFFFFF | (int) ((colour >>> 24) * OpenSea.THIN) << 24;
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
        if (!back && !bed && !front || !rich()) return;
        boolean in = PoolView.inPool(e.getCamera());
        // From above a creature sees the same water, and for a moment after coming up some of the murk.
        if (!in && (bed || !PoolView.sea() || !PoolView.on() || back && !PoolView.rises(e.getCamera()) || e.getCamera().getFluidInCamera() != FogType.NONE)) return;
        Minecraft mc = Minecraft.getInstance();
        // Blinded eyes see the game's own short dark, and none of this.
        if (PoolView.swimmer(mc) == null || mc.player.hasEffect(MobEffects.BLINDNESS) || mc.player.hasEffect(MobEffects.DARKNESS)) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Scene s = new Scene(e.getCamera().getPosition(), new Vec3(e.getCamera().getLookVector()), PoolView.water(), PoolView.sun(), PoolView.murk(),
                (mc.level.getGameTime() % 24000 + partial) / 20.0, PoolLight.slant(mc.level.getTimeOfDay(partial)), PoolView.sunk(partial, in));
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
                else if (!in) above(s);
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
    record Scene(Vec3 cam, Vec3 look, PoolLight.Water water, double sun, double murk, double seconds, double[] slant, double sunk) {
        /** Whether something about here (from the eyes) can be on the screen at all. */
        boolean ahead(double x, double y, double z) {
            return ahead(x, y, z, 1);
        }

        /** The same for the middle of something so many blocks wide. */
        boolean ahead(double x, double y, double z, int wide) {
            return x * look.x + y * look.y + z * look.z > -0.75 - 0.75 * wide;
        }

        /** How clearly the world above the sea shows from below, 0 to 1, this steeply up and this far through the water. */
        double seen(double up, double far) {
            return PoolView.sea() ? OpenSea.seen(up) * Math.sqrt(PoolLight.through(far, murk * 1.4)) : 0;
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

    /** Behind everything: the murk's own colours all round, and the real sky where it shows through a creature's sea. */
    private static void murk(Scene s) {
        RenderSystem.disableDepthTest();
        RenderSystem.defaultBlendFunc();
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
        double seen = y > 0 && sheet != NO_SHEET ? s.seen(y, Math.max(0, sheet + 1 - s.cam.y) / y) : 0;
        b.addVertex((float) x * 40, (float) y * 40, (float) z * 40).setColor(c[0], c[1], c[2], (float) (s.sunk * (1 - seen)));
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

    /** The surface to draw this frame: from below what is near block by block, and the rest of the sea in its cells. */
    private static List<Top> tops(Scene s, boolean below, double reach) {
        if (!PoolView.sea()) return TOPS;
        SEEN.clear();
        if (below) SEEN.addAll(TOPS);
        double most = reach + OpenSea.CELL, half = OpenSea.CELL / 2.0;
        for (var c : CELLS.long2ObjectEntrySet()) {
            Cell cell = c.getValue();
            if (cell.tops.length == 0) continue;
            int cx = ChunkPos.getX(c.getLongKey()), cz = ChunkPos.getZ(c.getLongKey());
            double x = cx * OpenSea.CELL + half - s.cam.x, z = cz * OpenSea.CELL + half - s.cam.z;
            if (x * x + z * z > most * most || below && near(cx, cz) || !s.ahead(x, cell.tops[0].y - s.cam.y, z, OpenSea.CELL)) continue;
            Collections.addAll(SEEN, cell.tops);
        }
        return SEEN;
    }

    private static final List<Top> SEEN = new ArrayList<>();

    /** How far off the surface is drawn, in blocks. */
    private static double reach() {
        return PoolView.sea() ? Math.min(OpenSea.SURFACE, Minecraft.getInstance().gameRenderer.getRenderDistance()) : RANGE;
    }

    /** The surface from below: the murk's colour far off, the sky overhead, and bright ripples running through it. A creature sees the world above through it. */
    private static void surface(Scene s) {
        boolean sea = PoolView.sea();
        double reach = reach(), range = Math.min(s.murk, reach);
        List<Top> tops = tops(s, true, range);
        if (tops.isEmpty()) return;
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Top at : tops) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y - UNDER - s.cam.y), z = (float) (at.z - s.cam.z);
            if (y < 0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5, at.wide)) continue;
            // Close overhead a block fills much of the view, so it is cut finer.
            int cut = at.wide > 4 ? x * x + z * z < 64 * 64 ? 2 : 1 : at.wide > 1 ? 1 : x * x + z * z < 16 ? 4 : x * x + z * z < 64 ? 2 : 1;
            for (int i = 0; i < cut * cut; i++)
                for (int k = 0; k < 4; k++) {
                    float ax = (i % cut + (k >> 1)) / (float) cut, az = (i / cut + (k == 1 || k == 2 ? 1 : 0)) / (float) cut, px = x + ax * at.wide, pz = z + az * at.wide;
                    double far = Math.sqrt(px * px + y * y + pz * pz), up = y / far, sunward = s.sunward(px, y, pz, far), near = Math.sqrt(PoolLight.through(far, Math.min(s.murk * 1.4, reach))), sky = PoolLight.window(up);
                    float[] murk = PoolLight.murk(s.water, up, sunward, s.sun), w = s.water.window(), high = s.water.up();
                    double glare = s.sun * 0.6 * Math.pow(Math.max(0, sunward), 60), flat = Math.sqrt(px * px + pz * pz);
                    // Out at the edge of what was looked over it goes over into the murk behind it.
                    float solid = (float) (at.lit(ax, az) * (sea ? OpenSea.veil(s.seen(up, far)) * OpenSea.fade(flat, range) : 0.88 * Mth.clamp((range - flat) / 3, 0, 1)));
                    b.addVertex(px, y, pz).setColor(lit(murk[0], high[0], w[0], sky, near, glare * s.water.sun()[0]), lit(murk[1], high[1], w[1], sky, near, glare * s.water.sun()[1]),
                            lit(murk[2], high[2], w[2], sky, near, glare * s.water.sun()[2]), solid);
                }
        }
        finish(b);

        adds();
        b = pictured(s.net());
        for (Top at : tops) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y - UNDER - s.cam.y - 0.004), z = (float) (at.z - s.cam.z);
            if (y < 0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5, at.wide)) continue;
            ripples(b, s, at, x, y, z, sea ? range : reach, true);
        }
        finish(b);
    }

    /** The surface from above: the sea's own colour laid thinly over the game's water, and the same ripples in it. */
    private static void above(Scene s) {
        double reach = reach();
        List<Top> tops = tops(s, false, reach);
        if (tops.isEmpty()) return;
        RenderSystem.enableDepthTest();
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -4);
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[] low = s.water.level(), high = s.water.up();
        for (Top at : tops) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y + UNDER - s.cam.y), z = (float) (at.z - s.cam.z);
            if (y > -0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5, at.wide)) continue;
            for (int k = 0; k < 4; k++) {
                float ax = k >> 1, az = k == 1 || k == 2 ? 1 : 0, px = x + ax * at.wide, pz = z + az * at.wide;
                b.addVertex(px, y, pz).setColor((low[0] + high[0]) / 2, (low[1] + high[1]) / 2, (low[2] + high[2]) / 2,
                        (float) (OpenSea.TINT * at.lit(ax, az) * OpenSea.fade(Math.sqrt(px * px + y * y + pz * pz), reach)));
            }
        }
        finish(b);
        adds();
        b = pictured(s.net());
        for (Top at : tops) {
            float x = (float) (at.x - s.cam.x), y = (float) (at.y + UNDER - s.cam.y), z = (float) (at.z - s.cam.z);
            if (y > -0.02 || !s.ahead(x + at.wide * 0.5, y, z + at.wide * 0.5, at.wide)) continue;
            ripples(b, s, at, x, y, z, reach, false);
        }
        finish(b);
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
    }

    /** Two nets of light running over a square of surface, seen from below or from above. */
    private static void ripples(BufferBuilder b, Scene s, Top at, float x, float y, float z, double reach, boolean below) {
        boolean sea = PoolView.sea();
        for (int layer = 0; layer < 2; layer++) {
            double tile = layer == 0 ? WAVES : SWELL, u = wrap(at.x + s.seconds * 0.12 * (layer == 0 ? 1 : -1), tile), v = wrap(at.z + s.seconds * 0.07, tile), one = 1 / tile;
            for (int k = 0; k < 4; k++) {
                int ax = k >> 1, az = k == 1 || k == 2 ? 1 : 0, cx = ax * at.wide, cz = az * at.wide;
                double far = Math.sqrt((x + cx) * (x + cx) + y * y + (z + cz) * (z + cz)), up = Math.abs(y) / far;
                double a = (0.15 + 0.85 * s.sun) * (layer == 0 ? 0.55 : 0.45) * at.lit(ax, az);
                if (!below) a *= OpenSea.GLINT * OpenSea.fade(far, reach);
                else {
                    a *= (0.5 + 0.5 * PoolLight.window(up)) * Math.sqrt(PoolLight.through(far, Math.min(s.murk * 1.3, sea ? OpenSea.SURFACE * 1.3 : reach)));
                    if (sea) a *= OpenSea.ripples(s.seen(up, far)) * OpenSea.fade(Math.sqrt((x + cx) * (x + cx) + (z + cz) * (z + cz)), reach);
                }
                corner(b, x + cx, y, z + cz, u + cx * one, v + cz * one, s.water.sun(), a);
            }
        }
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
