package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.SkyBall;
import dev.primordia.core.galaxy.SkyPixels;
import dev.primordia.core.galaxy.deep.CubeBall;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/**
 * Draws the moons and the giant of a planet's sky ({@link SkyBall}) as round balls. A ball's own colours are one still
 * picture, made on another thread; the light on it is worked out at the corners of its patches each frame, so nothing is
 * drawn afresh as it turns or the sun moves. The ring's picture is kept here too.
 */
final class SkyBalls {
    private SkyBalls() {}

    /** A picture not drawn for this long is let go, in milliseconds. */
    private static final long STALE = 30_000;
    /** The six faces lie three across and two down. */
    private static final int WIDE = 3, TALL = 2;
    /** Cells a side of the picture a ball has while its own is made. */
    private static final int ROUGH = 16;

    private static final class Skin {
        DynamicTexture picture;
        int cells;
        CompletableFuture<int[][]> next;
        long used;
    }

    private static final Map<Object, Skin> SKINS = new HashMap<>();
    /** The ways out through the corners of a face's patches, by how many patches a side it is cut into. */
    private static final Map<Integer, double[][]> CORNERS = new HashMap<>();

    private static double[][] corners(int cut) {
        return CORNERS.computeIfAbsent(cut, k -> {
            int wide = cut + 1;
            double[][] out = new double[6 * wide * wide][];
            for (int f = 0; f < 6; f++) for (int j = 0; j < wide; j++) for (int i = 0; i < wide; i++) out[(f * wide + j) * wide + i] = CubeBall.way(f, i, j, cut);
            return out;
        });
    }

    private static Skin skin(SkyBall b) {
        long now = Util.getMillis();
        if (!SKINS.containsKey(b.key())) SKINS.values().removeIf(old -> {
            if (now - old.used < STALE) return false;
            if (old.picture != null) old.picture.close();
            return true;
        });
        Skin s = SKINS.computeIfAbsent(b.key(), k -> {
            Skin fresh = new Skin();
            put(fresh, IntStream.range(0, 6).mapToObj(f -> b.skin(f, ROUGH)).toArray(int[][]::new));
            int n = b.cells();
            List<CompletableFuture<int[]>> faces = IntStream.range(0, 6).mapToObj(f -> CompletableFuture.supplyAsync(() -> b.skin(f, n), Util.backgroundExecutor())).toList();
            fresh.next = CompletableFuture.allOf(faces.toArray(CompletableFuture[]::new)).thenApply(v -> faces.stream().map(CompletableFuture::join).toArray(int[][]::new));
            return fresh;
        });
        s.used = now;
        if (s.next != null && s.next.isDone()) {
            if (!s.next.isCompletedExceptionally()) put(s, s.next.join());
            s.next = null;
        }
        return s;
    }

    private static void put(Skin s, int[][] faces) {
        int n = (int) Math.round(Math.sqrt(faces[0].length));
        if (s.picture != null) s.picture.close();
        s.cells = n;
        s.picture = new DynamicTexture(n * WIDE, n * TALL, false);
        NativeImage image = s.picture.getPixels();
        for (int f = 0; f < 6; f++) for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int c = faces[f][j * n + i];
            image.setPixelRGBA(f % WIDE * n + i, f / WIDE * n + j, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255); // its own order: blue first
        }
        s.picture.upload();
    }

    /** A ball, lit by the sun so that it shows its phase, and hiding the suns it passes in front of. */
    static void draw(Tesselator t, Matrix4f m, SkyBall b, double[] toSun, double day, int sky, List<SkyPixels.SunDisc> suns, float clear) {
        if (clear <= 0) return;
        Skin skin = skin(b);
        int cut = b.giant() ? 32 : 12, wide = cut + 1;
        double[][] ways = corners(cut), axes = b.axes();
        double r = Math.sin(Math.toRadians(b.degrees())) * SkyPixels.FAR;
        float[] at = new float[ways.length * 3];
        int[] light = new int[ways.length];
        boolean[] near = new boolean[ways.length], hides = new boolean[ways.length];
        boolean any = false;
        double[] out = new double[3], p = new double[3];
        for (int i = 0; i < ways.length; i++) {
            double[] w = ways[i];
            double reach = r * b.shape(w), len = 0, eye = 0;
            for (int k = 0; k < 3; k++) {
                out[k] = axes[0][k] * w[0] + axes[1][k] * w[1] + axes[2][k] * w[2];
                p[k] = b.at()[k] * SkyPixels.FAR + out[k] * reach;
                at[i * 3 + k] = (float) p[k];
                len += p[k] * p[k];
                eye -= p[k] * out[k];
            }
            eye /= Math.sqrt(len);
            near[i] = eye > -0.25; // the rest is round the back
            if (!near[i]) continue;
            light[i] = b.light(out, eye, toSun, day);
            hides[i] = SkyBall.hidesSun(p, suns, 0.03);
            any |= hides[i];
        }
        // Before a sun the plain sky is laid down first, so that the sun doesn't shine through the ball by day.
        if (any) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder q = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            int c = (int) (255 * clear) << 24 | sky & 0xFFFFFF;
            for (int f = 0; f < 6; f++) for (int j = 0; j < cut; j++) for (int i = 0; i < cut; i++) {
                int k = (f * wide + j) * wide + i;
                if (!(hides[k] || hides[k + 1] || hides[k + wide] || hides[k + wide + 1])) continue;
                for (int v : new int[]{k, k + 1, k + wide + 1, k + wide}) q.addVertex(m, at[v * 3], at[v * 3 + 1], at[v * 3 + 2]).setColor(c);
            }
            send(q);
        }
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, skin.picture.getId());
        BufferBuilder q = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        // A hair inside each face's own part of the picture, so that no cell of another face shows at its edge.
        float in = 0.02f / skin.cells;
        for (int f = 0; f < 6; f++) for (int j = 0; j < cut; j++) for (int i = 0; i < cut; i++) {
            int k = (f * wide + j) * wide + i;
            if (!(near[k] || near[k + 1] || near[k + wide] || near[k + wide + 1])) continue;
            for (int c = 0; c < 4; c++) {
                int a = c == 1 || c == 2 ? 1 : 0, d = c >= 2 ? 1 : 0, v = k + a + d * wide, l = light[v];
                float u = Math.max(in, Math.min(1 - in, (i + a) / (float) cut)), w = Math.max(in, Math.min(1 - in, (j + d) / (float) cut));
                q.addVertex(m, at[v * 3], at[v * 3 + 1], at[v * 3 + 2]).setUv((f % WIDE + u) / WIDE, (f / WIDE + w) / TALL)
                        .setColor((int) ((l >>> 24) * clear) << 24 | l & 0xFFFFFF);
            }
        }
        send(q); // what faces away is left out by the graphics card
    }

    private static void send(BufferBuilder q) {
        MeshData mesh = q.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    // ---- the ring's picture ---------------------------------------------------------------------------------------

    private static final Map<RingKind, CompletableFuture<double[]>> SHEETS = new HashMap<>();
    private static final Map<RingKind, DynamicTexture> RINGS = new HashMap<>();

    /** The picture of {@link SkyPixels#ringSheet}, in white, or null while it is made. */
    static DynamicTexture ring(RingKind kind) {
        DynamicTexture had = RINGS.get(kind);
        if (had != null) return had;
        CompletableFuture<double[]> sheet = SHEETS.computeIfAbsent(kind, k -> CompletableFuture.supplyAsync(() -> SkyPixels.ringSheet(k), Util.backgroundExecutor()));
        if (!sheet.isDone() || sheet.isCompletedExceptionally()) return null;
        int most = SkyPixels.ringReach(kind);
        DynamicTexture made = new DynamicTexture(2 * most, most, false);
        double[] alpha = sheet.join();
        for (int j = 0; j < most; j++) for (int i = 0; i < 2 * most; i++) made.getPixels().setPixelRGBA(i, j, (int) Math.round(alpha[j * 2 * most + i] * 255) << 24 | 0xFFFFFF);
        made.upload();
        SHEETS.remove(kind);
        RINGS.put(kind, made);
        return made;
    }
}
