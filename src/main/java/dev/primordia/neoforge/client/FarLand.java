package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.LandShape;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The land seen from inside a ship, made to look like the blocks it stands for: the server's coarse model of it ({@link
 * Land}) as steps ({@link LandShape}) with the blocks' own pictures, in the light and haze of the place. Each tile is laid
 * out once, on another thread, and then lies on the graphics card. Only tiles in view are drawn.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class FarLand {
    private FarLand() {}

    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
    /** Tiles being laid out at once, and how many go to the graphics card in one frame. */
    private static final int AT_ONCE = 4, A_FRAME = 2;
    /** How far off, in blocks, about two thirds of the land's colour is lost in the haze. */
    private static final float THICK = 1300;
    /** How much of the sun water gives back, as its bed shows through it close by. */
    private static final float WATER = 0.8f;
    /** Added to where a block's picture lies if its top may be turned any way. */
    private static final int TURNS = 16384;

    /** A tile laid out, with the lowest and highest thing in it. */
    private record Laid(@Nullable ByteBufferBuilder room, @Nullable MeshData mesh, float low, float high) {
        void close() {
            if (mesh != null) mesh.close();
            if (room != null) room.close();
        }
    }

    private static final class Patch {
        Land.Tile tile;
        /** Each sample's colour from above. */
        int[] rgb;
        boolean stale = true, shown, gone;
        @Nullable CompletableFuture<Laid> work;
        @Nullable VertexBuffer buffer;
        float low, high;

        void close() {
            gone = true;
            if (work != null) work.thenAccept(l -> { if (l != null) l.close(); });
            if (buffer != null) buffer.close();
            work = null;
            buffer = null;
        }
    }

    @Nullable private static ShaderInstance shader;
    private static final Map<Land.Spot, Patch> land = new HashMap<>();
    @Nullable private static ResourceLocation over;
    /** A block's picture as it lay in the atlas when the tiles were laid out. After a resource pack change it lies elsewhere. */
    @Nullable private static TextureAtlasSprite known;

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent e) throws IOException {
        e.registerShader(new ShaderInstance(e.getResourceProvider(), ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "far_land"), FORMAT), s -> shader = s);
    }

    // ---- what is known ----------------------------------------------------------------------------------------

    static void told(VoyagePayloads.LandSeen msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || msg.ring() < 0 || msg.ring() >= Land.RINGS) return;
        Land.Tile tile;
        try {
            tile = Land.Tile.decode(msg.tile());
        } catch (IllegalArgumentException e) {
            return;
        }
        if (!msg.dim().equals(over)) {
            clear();
            over = msg.dim();
        }
        Land.Spot at = new Land.Spot(msg.ring(), msg.x(), msg.z());
        Patch p = land.computeIfAbsent(at, k -> new Patch());
        p.tile = tile;
        p.rgb = colours(level, at, tile);
        p.stale = true;
    }

    /** The world this land is in, or null while none is known. */
    @Nullable
    static ResourceLocation over() {
        return over;
    }

    static void keepNear(double x, double z) {
        for (Land.Spot at : new HashSet<>(land.keySet())) if (!at.near(x, z, 1)) {
            land.remove(at).close();
            changed(at);
        }
    }

    static void clear() {
        land.values().forEach(Patch::close);
        land.clear();
        over = null;
    }

    /** The coarser tile under this one makes way for it once it is there, and comes back when it is gone. */
    private static void changed(Land.Spot at) {
        if (at.ring() + 1 >= Land.RINGS) return;
        int wide = Land.wide(at.ring() + 1);
        Patch under = land.get(new Land.Spot(at.ring() + 1, Math.floorDiv(at.x0(), wide), Math.floorDiv(at.z0(), wide)));
        if (under != null) under.stale = true;
    }

    /** The colour of the land at a place, or -1 where none is known. */
    static int colourAt(double x, double z) {
        for (int ring = 0; ring < Land.RINGS; ring++) {
            int step = Land.step(ring), wide = Land.wide(ring);
            Land.Spot at = new Land.Spot(ring, Mth.floor(x / wide), Mth.floor(z / wide));
            Patch p = land.get(at);
            if (p == null) continue;
            int i = Mth.clamp(Mth.floor((x - at.x0()) / step), 0, Land.SIDE - 1), k = Mth.clamp(Mth.floor((z - at.z0()) / step), 0, Land.SIDE - 1);
            if (p.tile.high()[k * Land.POINTS + i] != Land.NOTHING) return p.rgb[k * Land.POINTS + i];
        }
        return -1;
    }

    private static int[] colours(ClientLevel level, Land.Spot at, Land.Tile t) {
        int[] looks = new int[t.looks().size()], out = new int[Land.ALL];
        for (int i = 0; i < looks.length; i++) {
            Land.Look l = t.looks().get(i);
            BlockState b = Block.stateById(l.top());
            MapColor c = b.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            Tints tints = new Tints(level, l);
            BlockPos pos = new BlockPos(at.x0(), 64, at.z0());
            looks[i] = c == MapColor.GRASS ? shaded(tints.getBlockTint(pos, BiomeColors.GRASS_COLOR_RESOLVER), 0.72f) : c == MapColor.PLANT ? shaded(tints.getBlockTint(pos, BiomeColors.FOLIAGE_COLOR_RESOLVER), 0.6f)
                    : c == MapColor.WATER ? shaded(tints.getBlockTint(pos, BiomeColors.WATER_COLOR_RESOLVER), 0.75f) : shaded(c.col, 0.86f);
        }
        for (int n = 0; n < Land.ALL; n++) out[n] = looks[t.tall()[n] > 0 ? t.leaf()[n] : t.look()[n]];
        return out;
    }

    static int shaded(int rgb, float k) {
        return times(rgb, k, k, k);
    }

    private static int times(int rgb, float r, float g, float b) {
        return Math.min(255, (int) ((rgb >> 16 & 255) * r)) << 16 | Math.min(255, (int) ((rgb >> 8 & 255) * g)) << 8 | Math.min(255, (int) ((rgb & 255) * b));
    }

    // ---- what blocks look like --------------------------------------------------------------------------------

    /** Asked for a block's colours, answers for the biome a look has, or with the colours it brings along. */
    private record Tints(ClientLevel level, Land.Look look) implements BlockAndTintGetter {
        @Override
        public int getBlockTint(BlockPos pos, ColorResolver what) {
            if (look.grass() >= 0) return what == BiomeColors.FOLIAGE_COLOR_RESOLVER ? look.leaves() : look.grass();
            Biome biome = level.registryAccess().registryOrThrow(Registries.BIOME).byId(look.biome());
            return biome == null ? 0xFFFFFF : what.getColor(biome, pos.getX(), pos.getZ());
        }

        @Override public float getShade(Direction way, boolean shade) { return 1; }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Nullable @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return Blocks.AIR.defaultBlockState().getFluidState(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }

    /** A block's picture: where it lies in the atlas, and its colour. */
    private record Skin(int u, int v, int rgb) {
        static Skin of(TextureAtlasSprite s, int rgb) {
            return new Skin(s.getX(), s.getY(), rgb & 0xFFFFFF);
        }
    }

    /** The pictures of all parts of a look, and of the grass that hangs over its side, if any does. */
    private record Skins(Skin[] parts, @Nullable Skin over) {}

    private static Skins skins(ClientLevel level, Land.Spot at, Land.Look l) {
        Tints tints = new Tints(level, l);
        BlockPos pos = new BlockPos(at.x0(), 64, at.z0());
        BlockState top = Block.stateById(l.top()), under = Block.stateById(l.under()), deep = Block.stateById(l.deep());
        Skin[] out = new Skin[LandShape.Part.values().length];
        List<Skin> side = skins(tints, top, Direction.NORTH, pos), up = skins(tints, top, Direction.UP, pos);
        if (!top.getFluidState().isEmpty()) {
            IClientFluidTypeExtensions of = IClientFluidTypeExtensions.of(top.getFluidState());
            int rgb = of.getTintColor(top.getFluidState(), tints, pos);
            up = side = List.of(Skin.of(Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(of.getStillTexture()), top.is(Blocks.WATER) ? shaded(rgb, WATER) : rgb));
        }
        // Snow lies on such a block as a thin sheet of its own.
        boolean snowy = top.hasProperty(BlockStateProperties.SNOWY) && top.getValue(BlockStateProperties.SNOWY);
        out[LandShape.Part.TOP.ordinal()] = snowy ? skins(tints, Blocks.SNOW_BLOCK.defaultBlockState(), Direction.UP, pos).get(0) : up.get(up.size() - 1);
        out[LandShape.Part.WATER.ordinal()] = up.get(0);
        out[LandShape.Part.LEAVES.ordinal()] = up.get(0);
        out[LandShape.Part.SIDE.ordinal()] = side.get(0);
        out[LandShape.Part.UNDER.ordinal()] = out[LandShape.Part.TRUNK.ordinal()] = skins(tints, under, Direction.NORTH, pos).get(0);
        out[LandShape.Part.DEEP.ordinal()] = skins(tints, deep, Direction.NORTH, pos).get(0);
        return new Skins(out, side.size() > 1 ? side.get(1) : null);
    }

    /** The pictures on one side of a block, the lowest first. There is always one. */
    private static List<Skin> skins(Tints tints, BlockState b, Direction way, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getBlockRenderer().getBlockModel(b);
        RandomSource random = RandomSource.create(42);
        List<Skin> out = new ArrayList<>();
        for (BakedQuad q : model.getQuads(b, way, random, ModelData.EMPTY, null))
            out.add(Skin.of(q.getSprite(), q.isTinted() ? mc.getBlockColors().getColor(b, tints, pos, q.getTintIndex()) : 0xFFFFFF));
        if (out.isEmpty()) out.add(Skin.of(model.getParticleIcon(ModelData.EMPTY), 0xFFFFFF));
        return out;
    }

    // ---- laying out -------------------------------------------------------------------------------------------

    /** Whether a finer tile that is ready lies over a square of this one. */
    private static boolean under(Land.Spot at, int i, int k) {
        if (at.ring() == 0) return false;
        int step = Land.step(at.ring()), wide = Land.wide(at.ring() - 1);
        Patch p = land.get(new Land.Spot(at.ring() - 1, Math.floorDiv(at.x0() + i * step, wide), Math.floorDiv(at.z0() + k * step, wide)));
        return p != null && p.shown;
    }

    /** Has some of the tiles that need it laid out, the nearest first, and takes those that are ready. */
    private static void work(ClientLevel level, Vec3 eye) {
        TextureAtlasSprite now = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(ResourceLocation.withDefaultNamespace("block/grass_block_top"));
        if (now != known) land.values().forEach(p -> p.stale = true);
        known = now;
        int busy = 0, taken = 0;
        List<Map.Entry<Land.Spot, Patch>> waiting = new ArrayList<>();
        for (Map.Entry<Land.Spot, Patch> e : land.entrySet()) {
            Patch p = e.getValue();
            if (p.work != null) {
                if (!p.work.isDone() || taken >= A_FRAME) {
                    busy++;
                    continue;
                }
                taken++;
                take(e.getKey(), p);
            }
            if (p.stale) waiting.add(e);
        }
        if (waiting.isEmpty() || busy >= AT_ONCE) return;
        waiting.sort(Comparator.comparingInt((Map.Entry<Land.Spot, Patch> e) -> e.getKey().ring()).thenComparingDouble(e -> {
            double half = Land.wide(e.getKey().ring()) / 2.0;
            return Math.hypot(e.getKey().x0() + half - eye.x, e.getKey().z0() + half - eye.z);
        }));
        for (int n = 0; n < Math.min(AT_ONCE - busy, waiting.size()); n++) {
            Land.Spot at = waiting.get(n).getKey();
            Patch p = waiting.get(n).getValue();
            p.stale = false;
            Land.Tile tile = p.tile;
            List<Skins> skins = tile.looks().stream().map(l -> skins(level, at, l)).toList();
            boolean[] gone = new boolean[Land.SIDE * Land.SIDE];
            for (int i = 0; i < gone.length; i++) gone[i] = under(at, i % Land.SIDE, i / Land.SIDE);
            p.work = CompletableFuture.supplyAsync(() -> lay(at, tile, skins, gone), Util.backgroundExecutor()).exceptionally(t -> {
                LOG.warn("The land at {} can't be drawn", at, t);
                return null;
            });
        }
    }

    private static void take(Land.Spot at, Patch p) {
        Laid laid = p.work.join();
        p.work = null;
        if (laid == null) return;
        try {
            if (laid.mesh == null) {
                if (p.buffer != null) p.buffer.close();
                p.buffer = null;
            } else {
                if (p.buffer == null) p.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                p.buffer.bind();
                p.buffer.upload(laid.mesh); // which closes it
                VertexBuffer.unbind();
            }
        } finally {
            laid.room.close();
        }
        p.low = laid.low;
        p.high = laid.high;
        if (!p.shown) {
            p.shown = true;
            changed(at);
        }
    }

    /** Lays a tile out. Not on the game's own thread. */
    private static Laid lay(Land.Spot at, Land.Tile tile, List<Skins> skins, boolean[] gone) {
        ByteBufferBuilder room = new ByteBufferBuilder(1 << 18);
        try {
            BufferBuilder b = new BufferBuilder(room, VertexFormat.Mode.QUADS, FORMAT);
            float[] reach = {Float.MAX_VALUE, -Float.MAX_VALUE};
            LandShape.of(at, tile, (i, k) -> gone[k * Land.SIDE + i] ? 1 : 0, (way, part, look, x0, y0, z0, x1, y1, z1) -> {
                reach[0] = Math.min(reach[0], y0);
                reach[1] = Math.max(reach[1], y1);
                Skins s = skins.get(look);
                boolean turns = way == LandShape.Way.UP && part == LandShape.Part.TOP;
                face(b, way, s.parts[part.ordinal()], 255, turns, x0, y0, z0, x1, y1, z1);
                if (part == LandShape.Part.SIDE && s.over != null) face(b, way, s.over, 0, false, x0, y0, z0, x1, y1, z1);
            });
            return new Laid(room, b.build(), reach[0], reach[1]);
        } catch (RuntimeException e) {
            room.close();
            throw e;
        }
    }

    private static void face(BufferBuilder b, LandShape.Way way, Skin s, int alpha, boolean turns, float x0, float y0, float z0, float x1, float y1, float z1) {
        // As the game shades the sides of a block.
        float k = switch (way) { case UP -> 1; case DOWN -> 0.5f; case NORTH, SOUTH -> 0.8f; case WEST, EAST -> 0.6f; };
        int argb = alpha << 24 | shaded(s.rgb, k), u = s.u + (turns ? TURNS : 0), v = s.v;
        switch (way) {
            case UP -> {
                corner(b, x0, y1, z0, x0, z0, argb, u, v);
                corner(b, x0, y1, z1, x0, z1, argb, u, v);
                corner(b, x1, y1, z1, x1, z1, argb, u, v);
                corner(b, x1, y1, z0, x1, z0, argb, u, v);
            }
            case DOWN -> {
                corner(b, x0, y0, z1, x0, z1, argb, u, v);
                corner(b, x0, y0, z0, x0, z0, argb, u, v);
                corner(b, x1, y0, z0, x1, z0, argb, u, v);
                corner(b, x1, y0, z1, x1, z1, argb, u, v);
            }
            case NORTH -> {
                corner(b, x1, y1, z0, -x1, -y1, argb, u, v);
                corner(b, x1, y0, z0, -x1, -y0, argb, u, v);
                corner(b, x0, y0, z0, -x0, -y0, argb, u, v);
                corner(b, x0, y1, z0, -x0, -y1, argb, u, v);
            }
            case SOUTH -> {
                corner(b, x0, y1, z1, x0, -y1, argb, u, v);
                corner(b, x0, y0, z1, x0, -y0, argb, u, v);
                corner(b, x1, y0, z1, x1, -y0, argb, u, v);
                corner(b, x1, y1, z1, x1, -y1, argb, u, v);
            }
            case WEST -> {
                corner(b, x0, y1, z0, z0, -y1, argb, u, v);
                corner(b, x0, y0, z0, z0, -y0, argb, u, v);
                corner(b, x0, y0, z1, z1, -y0, argb, u, v);
                corner(b, x0, y1, z1, z1, -y1, argb, u, v);
            }
            case EAST -> {
                corner(b, x1, y1, z1, -z1, -y1, argb, u, v);
                corner(b, x1, y0, z1, -z1, -y0, argb, u, v);
                corner(b, x1, y0, z0, -z0, -y0, argb, u, v);
                corner(b, x1, y1, z0, -z0, -y1, argb, u, v);
            }
        }
    }

    private static void corner(BufferBuilder b, float x, float y, float z, float across, float down, int argb, int u, int v) {
        b.addVertex(x, y, z).setColor(argb).setUv(across, down).setUv2(u, v);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** The colour the open sky lights blocks with, as the game's own light map has it for the world outside. */
    static Vector3f daylight(ClientLevel level, float partial) {
        float day = level.getSkyDarken(partial), much = level.getSkyFlashTime() > 0 ? 1 : day * 0.95f + 0.05f;
        float bright = Minecraft.getInstance().options.gamma().get().floatValue();
        Vector3f c = new Vector3f(day, day, 1).lerp(new Vector3f(1, 1, 1), 0.35f).mul(much).lerp(new Vector3f(0.75f, 0.75f, 0.75f), 0.04f);
        for (int i = 0; i < 3; i++) {
            float x = Mth.clamp(c.get(i), 0, 1), dark = 1 - x;
            c.setComponent(i, Mth.lerp(0.04f, Mth.lerp(Math.max(0, bright), x, 1 - dark * dark * dark * dark), 0.75f));
        }
        return c;
    }

    /**
     * Draws the land.
     *
     * @param view turns the world the camera's way, and {@code eye} is where in it the camera is
     */
    static void draw(ClientLevel level, Matrix4f view, Matrix4f projection, Vec3 eye, float partial) {
        if (shader == null) return;
        work(level, eye);
        Vector3f light = daylight(level, partial);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).setFilter(false, true);
        RenderSystem.setShaderColor(light.x, light.y, light.z, 1);
        shader.safeGetUniform("Haze").set(THICK, Land.END);
        shader.safeGetUniform("Grain").set((float) known.contents().width());
        FrustumIntersection seen = new FrustumIntersection(new Matrix4f(projection).mul(view));
        for (Map.Entry<Land.Spot, Patch> e : land.entrySet()) {
            Patch p = e.getValue();
            if (p.buffer == null) continue;
            float x = (float) (e.getKey().x0() - eye.x), y = (float) -eye.y, z = (float) (e.getKey().z0() - eye.z), wide = Land.wide(e.getKey().ring());
            if (!seen.testAab(x - 2, y + p.low, z - 2, x + wide, y + p.high, z + wide)) continue;
            shader.safeGetUniform("Offset").set(x, y, z);
            p.buffer.bind();
            p.buffer.drawWithShader(view, projection, shader);
        }
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }
}
