package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.civ.rival.AtlasLand;
import dev.primordia.core.civ.rival.atlas.Ground;
import dev.primordia.core.civ.rival.atlas.Lens;
import dev.primordia.core.civ.rival.atlas.Mesh;
import dev.primordia.core.civ.rival.atlas.Models;
import dev.primordia.core.civ.rival.atlas.Site;
import dev.primordia.core.civ.rival.atlas.Skin;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * Draws the Atlas's land and what stands on it ({@link Ground}, {@link Models}) behind the Atlas's words, seen through a {@link Lens}.
 * Every tile and model is laid once, on another thread, and then lies on the graphics card until the screen closes.
 */
final class AtlasLandView implements AutoCloseable {
    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    /** Tiles being laid at once, those kept that are out of sight, and the nanoseconds of a frame that are spent on bringing them to the graphics card. */
    private static final int AT_ONCE = 16, KEPT = 260;
    private static final long A_FRAME = 3_000_000;
    /** The sky, which far land fades into. */
    private static final int SKY = 0xFFB4D0F0;

    /** Something that stands on the land with no ground of its own: where in blocks, which way it is turned, and how large it is, 1 as a rule. */
    record Token(Models.Token what, int colour, double x, double z, float yaw, double size) {}

    /** Somebody who stands on the land: where, in columns, which way they look, and how tall they are, in columns. */
    record Body(CreatureEntity who, double x, double y, double z, float yaw, double tall) {}

    private record Spot(int level, int x, int z) {}

    private record Laid(ByteBufferBuilder room, @Nullable MeshData mesh, float low, float high) {
        void close() {
            if (mesh != null) mesh.close();
            room.close();
        }
    }

    /** One thing on the graphics card, or on its way there. */
    private static final class Piece {
        @Nullable CompletableFuture<Laid> work;
        @Nullable VertexBuffer buffer;
        boolean ready;
        float low, high;
        long used;

        /** One that is done, and that nobody has looked at since, keeps nobody waiting. */
        boolean laying() { return work != null && !work.isDone(); }

        /** Takes it from the thread that laid it. */
        void take() {
            Laid laid = work.join();
            work = null;
            ready = true;
            if (laid == null) return;
            low = laid.low;
            high = laid.high;
            if (laid.mesh != null) {
                buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind();
                buffer.upload(laid.mesh); // which closes it
                VertexBuffer.unbind();
            }
            laid.room.close();
        }

        void close() {
            if (work != null) work.thenAccept(l -> { if (l != null) l.close(); });
            work = null;
            if (buffer != null) buffer.close();
            buffer = null;
        }
    }

    @Nullable private Ground ground;
    @Nullable private CompletableFuture<Ground> making;
    private final Map<Spot, Piece> tiles = new HashMap<>();
    private final Map<Object, Piece> models = new HashMap<>();
    private final int[] u = new int[Skin.values().length], v = new int[u.length];
    private int grain = 16;
    /** The level on show. It changes once the one that suits the view has been laid. */
    private int level = -1;
    private int busy;
    private long spent;
    /** What was on show before the land that is being laid now: it stays until the tiles in sight of the new are ready. */
    @Nullable private Ground next;
    private final Map<Spot, Piece> nextTiles = new HashMap<>();

    AtlasLandView() {
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        for (Skin s : Skin.values()) {
            TextureAtlasSprite at = atlas.apply(ResourceLocation.withDefaultNamespace("block/" + s.picture));
            u[s.ordinal()] = at.getX();
            v[s.ordinal()] = at.getY();
            if (s == Skin.GRASS) grain = at.contents().width();
        }
    }

    /** Shows other land from now on. What was there stays until the new is ready. */
    void show(Supplier<Ground> land) {
        making = CompletableFuture.supplyAsync(land, Util.backgroundExecutor()).exceptionally(t -> {
            LOG.warn("The Atlas's land can't be laid", t);
            return null;
        });
    }

    /** The land on show, or null while the first is being worked out. */
    @Nullable
    Ground ground() {
        if (making != null && making.isDone()) {
            Ground now = making.join();
            making = null;
            if (now != null) {
                nextTiles.values().forEach(Piece::close);
                nextTiles.clear();
                if (ground == null) ground = now;
                else next = now;
            }
        }
        return ground;
    }

    /** The level that is on show for a view from this far. */
    int level(double far) { return level < 0 ? Lens.level(far) : level; }

    @Override
    public void close() {
        tiles.values().forEach(Piece::close);
        models.values().forEach(Piece::close);
        nextTiles.values().forEach(Piece::close);
        tiles.clear();
        nextTiles.clear();
        models.clear();
    }

    // ---- laying ---------------------------------------------------------------------------------------------------

    private Piece piece(Map<? super Object, Piece> of, Object key, Supplier<Mesh> mesh) {
        Piece p = of.get(key);
        if (p == null) {
            // Tiles wait for each other. A model never waits: there are few kinds in sight, and each is small.
            if (of != models) {
                if (busy >= AT_ONCE) return null;
                busy++;
            }
            of.put(key, p = new Piece());
            p.work = CompletableFuture.supplyAsync(() -> lay(mesh.get()), Util.backgroundExecutor()).exceptionally(t -> {
                LOG.warn("A piece of the Atlas can't be drawn: {}", key, t);
                return null;
            });
        } else if (p.work != null && p.work.isDone() && spent < A_FRAME) {
            long from = System.nanoTime();
            p.take();
            spent += System.nanoTime() - from;
        }
        p.used = Util.getMillis();
        return p;
    }

    private Laid lay(Mesh m) {
        ByteBufferBuilder room = new ByteBufferBuilder(Math.max(1 << 12, m.faces() * 4 * FarLand.LAYOUT.getVertexSize()));
        try {
            BufferBuilder b = new BufferBuilder(room, VertexFormat.Mode.QUADS, FarLand.LAYOUT);
            for (int f = 0; f < m.faces(); f++) {
                Skin s = m.skin(f);
                // Each face of ground is a block of its own, which the shader turns its own way.
                int on = s.turns ? f * 7 & 63 : 0, down = s.turns ? f * 13 & 63 : 0, turns = s.turns ? FarLand.TURNS : 0;
                for (int i = 0; i < 4; i++) b.addVertex(m.at(f, i * 5), m.at(f, i * 5 + 1), m.at(f, i * 5 + 2)).setColor(0xFF000000 | m.rgb(f, i))
                        .setUv(m.at(f, i * 5 + 3) + on, m.at(f, i * 5 + 4) + down).setUv2(u[s.ordinal()] + turns, v[s.ordinal()]);
            }
            return new Laid(room, b.build(), m.low(), m.high());
        } catch (RuntimeException e) {
            room.close();
            throw e;
        }
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /**
     * Draws it all over the whole screen.
     *
     * @param lens  where from: its level is {@link #level}'s
     * @param shown which sites stand in full light; the others are dimmed. {@code hot} is the one that is lit up, or -1
     * @param away  sites that sink out of the way, and {@code left}: how much of them is left, 1 to 0
     */
    void draw(Lens lens, double midX, double midY, double width, double height, IntPredicate shown, int hot, Set<Integer> away, double left, List<Token> tokens, List<Body> bodies) {
        Ground g = ground();
        ShaderInstance blocks = FarLand.blocks();
        RenderSystem.clearColor((SKY >> 16 & 255) / 255f, (SKY >> 8 & 255) / 255f, (SKY & 255) / 255f, 1);
        RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        if (g == null || blocks == null) return;
        spent = 0;
        busy = 0;
        for (Piece p : tiles.values()) if (p.laying()) busy++;
        for (Piece p : nextTiles.values()) if (p.laying()) busy++;

        double f = lens.focal(height), c = Math.cos(lens.tilt()), s = Math.sin(lens.tilt());
        float close = 0.5f, far = 6000;
        Matrix4f eye = new Matrix4f().zero().m00((float) (2 * f / width)).m11((float) (2 * f / height)).m20((float) (1 - 2 * midX / width)).m21((float) (2 * midY / height - 1))
                .m22((far + close) / (close - far)).m23(-1).m32(2 * far * close / (close - far));
        // Right is east, up leans north, and backward is up and south.
        Matrix4f view = new Matrix4f().identity().m11((float) c).m21((float) -s).m12((float) s).m22((float) c);
        FrustumIntersection seen = new FrustumIntersection(new Matrix4f(eye).mul(view));

        int want = Lens.level(lens.far());
        if (level < 0) level = want;
        if (next != null) {
            Ground now = next;
            if (laid(nextTiles, now, lens, seen)) {
                tiles.values().forEach(Piece::close);
                tiles.clear();
                tiles.putAll(nextTiles);
                nextTiles.clear();
                next = null;
                g = ground = now;
            }
        } else if (want != level && laid(tiles, g, new Lens(want, lens.x(), lens.z(), lens.far(), lens.y(), lens.near(), lens.room(), lens.lean()), seen)) level = want;

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(eye, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().identity().mul(view);
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        float[] fog = RenderSystem.getShaderFogColor().clone();
        RenderSystem.setShaderFogColor((SKY >> 16 & 255) / 255f, (SKY >> 8 & 255) / 255f, (SKY & 255) / 255f, 0.85f);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).setFilter(false, true);
        blocks.safeGetUniform("Grain").set((float) grain);
        light(1);
        haze(blocks, lens, 1);
        land(g, lens, seen, view, eye, blocks);
        places(g, lens, seen, view, eye, blocks, shown, hot, away, left);
        tokens(g, lens, view, eye, blocks, tokens);
        VertexBuffer.unbind();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableCull();
        bodies(lens, bodies);
        RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the words go over it
        RenderSystem.defaultBlendFunc();
        sweep();
    }

    private static void light(double k) {
        float b = (float) (Mesh.BRIGHT * k);
        RenderSystem.setShaderColor(b, b, b, 1);
    }

    private static void haze(ShaderInstance blocks, Lens lens, double scale) {
        double off = (lens.far() / lens.wide()) / scale;
        blocks.safeGetUniform("Haze").set((float) (off * 3.6), (float) (off * 7));
    }

    private interface Each { void tile(int x, int z); }

    /** Every tile in sight, the nearest first. */
    private static void tiles(Lens lens, FrustumIntersection seen, Each each) {
        double reach = lens.far() / lens.wide() * 3 + Ground.TILE, ex = lens.eyeX(), ez = lens.eyeZ();
        int n = Ground.TILE;
        List<int[]> all = new ArrayList<>();
        for (int z = Math.floorDiv((int) Math.floor(ez - reach), n); z <= Math.floorDiv((int) Math.floor(ez) + n, n); z++)
            for (int x = Math.floorDiv((int) Math.floor(ex - reach), n); x <= Math.floorDiv((int) Math.floor(ex + reach), n); x++) {
                float x0 = (float) (x * n - ex), z0 = (float) (z * n - ez), y = (float) -lens.eyeY();
                if (seen.testAab(x0 - 1, y - 6, z0 - 1, x0 + n + 1, y + 20, z0 + n + 1)) all.add(new int[]{x, z});
            }
        all.sort(Comparator.comparingDouble(t -> Math.hypot((t[0] + 0.5) * n - lens.x() / lens.wide(), (t[1] + 0.5) * n - lens.z() / lens.wide())));
        for (int[] t : all) each.tile(t[0], t[1]);
    }

    private Piece tile(Map<Spot, Piece> of, Ground g, int at, int x, int z) {
        return piece(cast(of), new Spot(at, x, z), () -> g.tile(at, x, z));
    }

    @SuppressWarnings("unchecked")
    private static Map<? super Object, Piece> cast(Map<?, Piece> m) { return (Map<? super Object, Piece>) m; }

    /** Has a level's tiles in sight laid, and says whether they all are. */
    private boolean laid(Map<Spot, Piece> of, Ground g, Lens lens, FrustumIntersection seen) {
        boolean[] all = {true};
        tiles(lens, seen, (x, z) -> {
            Piece p = tile(of, g, lens.level(), x, z);
            all[0] &= p != null && p.ready;
        });
        return all[0];
    }

    private void land(Ground g, Lens lens, FrustumIntersection seen, Matrix4f view, Matrix4f eye, ShaderInstance blocks) {
        tiles(lens, seen, (x, z) -> {
            Piece p = tile(tiles, g, lens.level(), x, z);
            if (p == null || p.buffer == null) return;
            blocks.safeGetUniform("Offset").set((float) (x * Ground.TILE - lens.eyeX()), (float) -lens.eyeY(), (float) (z * Ground.TILE - lens.eyeZ()));
            p.buffer.bind();
            p.buffer.drawWithShader(view, eye, blocks);
        });
    }

    private void places(Ground g, Lens lens, FrustumIntersection seen, Matrix4f view, Matrix4f eye, ShaderInstance blocks, IntPredicate shown, int hot, Set<Integer> away, double left) {
        for (Ground.Stand t : g.shown(lens.level())) {
            Site s = g.sites().get(t.site());
            boolean sinks = away.contains(t.site());
            if (sinks && left < 0.02) continue;
            double k = t.size() * lens.size() * (sinks ? left : 1), room = (s.kind().room + 1) * k;
            float x = (float) (t.x() - lens.eyeX()), y = (float) (t.y() - lens.eyeY()), z = (float) (t.z() - lens.eyeZ());
            if (!seen.testAab((float) (x - room), y - 1, (float) (z - room), (float) (x + room), (float) (y + 11 * k), (float) (z + room))) continue;
            Piece p = piece(cast(models), new Model(s, t.soil()), () -> Models.of(s, t.soil()));
            if (p == null || p.buffer == null) continue;
            light(t.site() == hot ? 1.18 : shown.test(t.site()) ? 1 : 0.55);
            haze(blocks, lens, k);
            blocks.safeGetUniform("Offset").set((float) (x / k), (float) (y / k), (float) (z / k));
            p.buffer.bind();
            p.buffer.drawWithShader(new Matrix4f(view).scale((float) k), eye, blocks);
        }
        light(1);
    }

    private record Model(Site site, AtlasLand.Kind soil) {}

    private record Thing(Models.Token what, int colour) {}

    private void tokens(Ground g, Lens lens, Matrix4f view, Matrix4f eye, ShaderInstance blocks, List<Token> tokens) {
        blocks.safeGetUniform("Offset").set(0f, 0f, 0f);
        for (Token t : tokens) {
            Piece p = piece(cast(models), new Thing(t.what, t.colour), () -> Models.of(t.what, t.colour));
            if (p == null || p.buffer == null) continue;
            // You are never hidden behind a roof or a hill. You come last, so nothing that is hidden comes out.
            if (t.what == Models.Token.YOU) RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            double x = t.x / lens.wide(), z = t.z / lens.wide(), k = lens.size() * t.size;
            Matrix4f at = new Matrix4f(view).translate((float) (x - lens.eyeX()), (float) (g.high(lens.level(), x, z) - lens.eyeY()), (float) (z - lens.eyeZ()))
                    .rotateY((float) Math.toRadians(-t.yaw)).scale((float) k);
            p.buffer.bind();
            p.buffer.drawWithShader(at, eye, blocks);
        }
    }

    private static void bodies(Lens lens, List<Body> bodies) {
        if (bodies.isEmpty()) return;
        float from = RenderSystem.getShaderFogStart(), to = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        com.mojang.blaze3d.platform.Lighting.setupLevel();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        for (Body b : bodies) {
            TroopLooks.Look look = TroopLooks.of(b.who);
            if (look == null || look.rig() == null) continue;
            CreatureEntity c = b.who;
            c.yHeadRot = c.yHeadRotO = b.yaw; // its eyes go by its head
            pose.pushPose();
            pose.translate(b.x - lens.eyeX(), b.y - lens.eyeY(), b.z - lens.eyeZ());
            CreatureRenderer.renderOn(CreatureRig.FLAT, c, look.genome(), look.rig(), new CreatureRig.Motion(0, Util.getMillis() / 1000.0 + (c.getId() & 15), 0, 0), 0, b.yaw,
                    (float) (b.tall / look.rig().viewSize()), pose, buffers, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        RenderSystem.setShaderFogStart(from);
        RenderSystem.setShaderFogEnd(to);
    }

    /** Lets go of the tiles that have been out of sight the longest. */
    private void sweep() {
        if (tiles.size() <= KEPT) return;
        List<Map.Entry<Spot, Piece>> old = new ArrayList<>(tiles.entrySet());
        old.removeIf(e -> e.getValue().laying());
        old.sort(Comparator.comparingLong(e -> e.getValue().used));
        for (int i = 0; i < Math.min(old.size(), tiles.size() - KEPT); i++) {
            old.get(i).getValue().close();
            tiles.remove(old.get(i).getKey());
        }
    }
}
