package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.galaxy.EmpireSpace;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.deep.Backdrop;
import dev.primordia.core.galaxy.deep.CubeBall;
import dev.primordia.core.galaxy.deep.GalaxyPaint;
import dev.primordia.core.galaxy.deep.Pen;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * What lies behind and on the disc of the galaxy map, drawn through a true lens that matches its {@link MapCamera}: a
 * star's own nebulae, the painted spiral, the empires' space, and the sunlight on a system's plane. Everything painted is
 * made away from the game's own thread and fades in. {@link #enter} before any of it and {@link #leave} after: in between,
 * places are measured from the eye, as x, height and y.
 */
final class MapSky {
    private final MapCamera camera;
    /** The spiral out to its end, its core, its thickest light a little above that, and its glow. They are kept from one opening of the map to the next. */
    private static final Layer REACH = new Layer(), CORE = new Layer(), BLOOM = new Layer();
    private static final Layer[] ABOVE = {new Layer(), new Layer(), new Layer()};
    /** The galaxy those are of: its core's size, and how much further it goes. */
    private static double ofRadius, ofOut;
    /** A window of finer spiral round where the view is, and whose space is whose. */
    private final Layer near = new Layer(), land = new Layer();
    private double[] eye = new double[3];
    private final Matrix4f view = new Matrix4f();
    private final DeepSky.Brush brush = new DeepSky.Brush();

    MapSky(MapCamera camera) {
        this.camera = camera;
    }

    // ---- the lens ---------------------------------------------------------------------------------------------

    /** Looks through the map's camera, its middle at a screen place. */
    void enter(double midX, double midY) {
        Window window = Minecraft.getInstance().getWindow();
        double w = window.getWidth() / window.getGuiScale(), h = window.getHeight() / window.getGuiScale();
        enter(midX, midY, w, h, camera.focal(), camera.axes());
        eye = camera.eye();
    }

    private void enter(double midX, double midY, double w, double h, double focal, double[][] axes) {
        float close = 0.4f, far = 60000;
        Matrix4f lens = new Matrix4f().zero().m00((float) (2 * focal / w)).m11((float) (2 * focal / h)).m20((float) (1 - 2 * midX / w)).m21((float) (2 * midY / h - 1))
                .m22((far + close) / (close - far)).m23(-1).m32(2 * far * close / (close - far));
        double[] r = axes[0], u = axes[1], o = axes[2];
        view.identity().m00((float) r[0]).m10((float) r[1]).m20((float) r[2]).m01((float) u[0]).m11((float) u[1]).m21((float) u[2])
                .m02((float) -o[0]).m12((float) -o[1]).m22((float) -o[2]);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lens, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** Looks at one thing 60 off, straight on, its middle at a screen place, from a little above. */
    void enterPortrait(double midX, double midY) {
        Window window = Minecraft.getInstance().getWindow();
        enter(midX, midY, window.getWidth() / window.getGuiScale(), window.getHeight() / window.getGuiScale(), PORTRAIT, FRONT);
    }

    /** The lens a portrait is seen through, and the way it is looked at. */
    static final double PORTRAIT = 288;
    private static final double TIP = Math.toRadians(27);
    static final double[][] FRONT = {{1, 0, 0}, {0, Math.cos(TIP), -Math.sin(TIP)}, {0, -Math.sin(TIP), -Math.cos(TIP)}};

    void leave() {
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    /** Starts drawing bodies; {@link #done} when they are. */
    Pen pen() {
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        brush.begin(view);
        return brush;
    }

    void done() {
        brush.end();
    }

    /** Where a place in the galaxy is from the eye. */
    double[] from(double x, double y, double h) {
        return new double[]{x - eye[0], h - eye[1], y - eye[2]};
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    /** A picture on the graphics card, made anew when something else is asked for. */
    private static final class Picture {
        private DynamicTexture texture;
        private int side;
        private long since;

        void put(int[] rgb, int n) {
            if (texture != null && side != n) close();
            if (texture == null) {
                texture = new DynamicTexture(n, n, false);
                side = n;
            }
            NativeImage image = texture.getPixels();
            for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
                int c = rgb[j * n + i];
                image.setPixelRGBA(i, j, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255); // its own order: blue first
            }
            texture.upload();
            // Seen small it must not glitter, so it has smaller copies of itself.
            int smaller = 5;
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, smaller);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LOD, (float) smaller);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            since = Util.getMillis();
        }

        boolean there() { return texture != null; }

        /** It comes up out of the dark. */
        double shown() {
            return texture == null ? 0 : Math.min(1, (Util.getMillis() - since) / 500.0);
        }

        int id() { return texture.getId(); }

        void close() {
            if (texture != null) texture.close();
            texture = null;
        }
    }

    /** A square of the disc with a picture on it: its middle and half its width, in the galaxy's units. */
    private static final class Layer {
        final Picture picture = new Picture();
        double x, y, half;
        private CompletableFuture<Runnable> next;
        private boolean asked;

        /** Has it made on another thread, then shown. Nothing else is started until it is. */
        void make(double x, double y, double half, int n, Supplier<int[]> paint) {
            asked = true;
            next = CompletableFuture.supplyAsync(() -> {
                int[] rgb = paint.get();
                return () -> {
                    boolean first = !picture.there();
                    long since = picture.since;
                    picture.put(rgb, n);
                    if (!first) picture.since = since; // one window follows another without a blink
                    this.x = x;
                    this.y = y;
                    this.half = half;
                };
            }, Util.backgroundExecutor());
        }

        boolean busy() {
            if (next == null || !next.isDone()) return next != null;
            if (!next.isCompletedExceptionally()) next.join().run();
            next = null;
            return false;
        }

        /** How much of this layer there is at a place: none at its edge. */
        double weight(double px, double py) {
            double out = Math.max(Math.abs(px - x), Math.abs(py - y)) / half;
            return picture.shown() * Math.max(0, Math.min(1, (1 - out) / 0.2));
        }

        /** Whether what it shows still does for a view of this place, {@code want} to each side. */
        boolean serves(double px, double py, double want) {
            return picture.there() && Math.hypot(px - x, py - y) < half * 0.35 && want < half * 1.35 && want > half * 0.5;
        }

        void close() {
            if (next != null) next.cancel(false);
            next = null;
            asked = false;
            picture.close();
        }
    }

    /** Whether everything asked for has been painted. */
    boolean ready() {
        return painting == null && CORE.next == null && REACH.next == null && BLOOM.next == null && near.next == null && land.next == null
                && ABOVE[0].next == null && ABOVE[1].next == null && ABOVE[2].next == null;
    }

    void close() {
        near.close();
        land.close();
        for (Picture p : faces) p.close();
        any = false;
        painting = null;
        stale = true;
        brush.close();
    }

    // ---- behind it all ----------------------------------------------------------------------------------------

    /** Pixels along a face of the backdrop, and its tones: finer than a ship's window, as it is looked at for longer. */
    private static final int SIDE = 640, TONES = 34;
    private final Picture[] faces = {new Picture(), new Picture(), new Picture(), new Picture(), new Picture(), new Picture()};
    private List<CompletableFuture<int[]>> painting;
    private long shown, making;
    private boolean any;
    /** The band of the galaxy stands across the map, not flat behind it. */
    private static final double TILT = Math.toRadians(27), LEAN = Math.toRadians(24);

    /** The nebulae round a star, {@code k} bright. */
    void backdrop(long seed, double k) {
        if ((!any || shown != seed) && painting == null && k > 0.02) {
            making = seed;
            painting = new ArrayList<>();
            for (int f = 0; f < 6; f++) {
                int face = f;
                painting.add(CompletableFuture.supplyAsync(() -> graded(Backdrop.face(seed, face, SIDE, TONES)), Util.backgroundExecutor()));
            }
        }
        if (painting != null && painting.stream().allMatch(CompletableFuture::isDone)) {
            if (painting.stream().noneMatch(CompletableFuture::isCompletedExceptionally)) {
                for (int f = 0; f < 6; f++) faces[f].put(painting.get(f).join(), SIDE);
                shown = making;
                any = true;
            }
            painting = null;
        }
        if (!any || shown != seed) return;
        k *= faces[0].shown();
        if (k < 0.01) return;
        tint();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        for (int f = 0; f < 6; f++) {
            RenderSystem.setShaderTexture(0, faces[f].id());
            BufferBuilder b = quads(true);
            for (int[] c : new int[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                double[] at = tilted(CubeBall.box(f, c[0], c[1], 1));
                // Half a pixel in from the edge, or a face's edge would show the one across from it.
                float u = (c[0] * (SIDE - 1) + 0.5f) / SIDE, v = (c[1] * (SIDE - 1) + 0.5f) / SIDE;
                b.addVertex(view, (float) at[0] * 500, (float) at[1] * 500, (float) at[2] * 500).setUv(u, v).setColor((float) k, (float) k, (float) k, 1);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        }
        RenderSystem.defaultBlendFunc();
    }

    private static double[] tilted(double[] d) {
        double x = d[0] * Math.cos(LEAN) + d[1] * Math.sin(LEAN), y = d[1] * Math.cos(LEAN) - d[0] * Math.sin(LEAN);
        return new double[]{x, y * Math.cos(TILT) + d[2] * Math.sin(TILT), d[2] * Math.cos(TILT) - y * Math.sin(TILT)};
    }

    /** Richer and a little brighter than from a ship, and never quite black. */
    private static int[] graded(int[] rgb) {
        int[] floor = {5, 7, 17}, out = new int[rgb.length];
        for (int i = 0; i < rgb.length; i++) {
            double grey = ((rgb[i] >> 16 & 255) + (rgb[i] >> 8 & 255) + (rgb[i] & 255)) / 3.0;
            for (int s = 0; s < 3; s++) out[i] |= (int) Math.max(0, Math.min(255, floor[s] + (grey + ((rgb[i] >> 16 - 8 * s & 255) - grey) * 1.35) * 1.25)) << 16 - 8 * s;
        }
        return out;
    }

    // ---- the spiral -------------------------------------------------------------------------------------------

    private static final int PIXELS = 1024;
    /** Half the width of the window of finer spiral round the view, in the galaxy's units. */
    private static final double WINDOW = 112;

    /**
     * The spiral, {@code k} bright.
     *
     * @param radius how far out the galaxy's core goes, and {@code extent} how far it goes in all
     */
    void galaxy(double radius, double extent, double k) {
        double out = extent / radius, far = camera.distance();
        if (ofRadius != radius || ofOut != out) {
            for (Layer l : new Layer[]{REACH, CORE, BLOOM, ABOVE[0], ABOVE[1], ABOVE[2]}) l.close();
            ofRadius = radius;
            ofOut = out;
        }
        if (!CORE.busy() && !CORE.asked) CORE.make(0, 0, GalaxyPaint.CORE * radius, PIXELS, () -> GalaxyPaint.sheet(0, 0, GalaxyPaint.CORE, PIXELS, out, 0));
        if (!BLOOM.busy() && !BLOOM.asked) BLOOM.make(0, 0, GalaxyPaint.CORE * radius, 128, () -> GalaxyPaint.bloom(GalaxyPaint.sheet(0, 0, GalaxyPaint.CORE, 512, out, 0), 512, 128));
        for (int i = 0; i < ABOVE.length; i++) {
            int step = i + 1;
            if (!ABOVE[i].busy() && !ABOVE[i].asked) ABOVE[i].make(0, 0, GalaxyPaint.CORE * radius, 512, () -> GalaxyPaint.above(GalaxyPaint.CORE, 512, out, step));
        }
        boolean wide = out > 1.05;
        if (wide && !REACH.busy() && !REACH.asked) REACH.make(0, 0, out * 1.05 * radius, PIXELS, () -> GalaxyPaint.sheet(0, 0, out * 1.05, PIXELS, out, 0));
        double x = camera.lookX(), y = camera.lookY();
        if (!near.busy() && far < 160 && Math.hypot(x, y) < extent * 1.2 && !near.serves(x, y, WINDOW))
            near.make(x, y, WINDOW, PIXELS, () -> GalaxyPaint.sheet(x / radius, y / radius, WINDOW / radius, PIXELS, out, 2));
        if (k < 0.01) return;
        // From near by its light is spread thin, so more of it is let in.
        double close = 1 - smooth(90, 260, far), bright = (1.05 + 0.6 * close) * k, sheets = smooth(110, 200, far);
        light();
        double base = bright * (1 - 0.24 * sheets);
        if (wide) sheet(REACH, 0, bright * (1 + 0.3 * sheets), CORE, near);
        sheet(CORE, 0, base, near);
        sheet(near, 0, base);
        if (sheets > 0.02) for (int i = 0; i < ABOVE.length; i++) sheet(ABOVE[i], 0.012 * (i + 1) * radius, bright * sheets);
        sheet(BLOOM, 0, (0.12 + 0.2 * close) * k * 1.6);
        RenderSystem.defaultBlendFunc();
    }

    private static void light() {
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }

    /** Light that also hides some of what is behind it: a tint for what is dark and no glare on what is bright. */
    private static void tint() {
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
    }

    private static BufferBuilder quads(boolean picture) {
        return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, picture ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
    }

    /** One layer added on the disc, a height over it, less where a finer one lies. Light over 1 is laid on more than once. */
    private void sheet(Layer l, double h, double bright, Layer... finer) {
        if (!l.picture.there()) return;
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, l.picture.id());
        for (double left = bright; left > 0.01; left -= 1) laid(l, h, Math.min(1, left), finer);
    }

    private void laid(Layer l, double h, double bright, Layer... finer) {
        int parts = 40;
        float[] ks = new float[(parts + 1) * (parts + 1)];
        for (int j = 0; j <= parts; j++) for (int i = 0; i <= parts; i++) {
            double x = l.x + l.half * (2.0 * i / parts - 1), y = l.y + l.half * (2.0 * j / parts - 1), k = l.weight(x, y);
            for (Layer f : finer) if (f.picture.there()) k *= 1 - f.weight(x, y);
            ks[j * (parts + 1) + i] = (float) (k * bright);
        }
        BufferBuilder b = quads(true);
        for (int j = 0; j < parts; j++) for (int i = 0; i < parts; i++) {
            int a = j * (parts + 1) + i;
            if (ks[a] + ks[a + 1] + ks[a + parts + 1] + ks[a + parts + 2] < 0.005) continue;
            corner(b, l, h, i, j, parts, ks[a]);
            corner(b, l, h, i, j + 1, parts, ks[a + parts + 1]);
            corner(b, l, h, i + 1, j + 1, parts, ks[a + parts + 2]);
            corner(b, l, h, i + 1, j, parts, ks[a + 1]);
        }
        MeshData m = b.build();
        if (m != null) BufferUploader.drawWithShader(m);
    }

    private void corner(BufferBuilder b, Layer l, double h, int i, int j, int parts, float k) {
        double u = i / (double) parts, v = j / (double) parts;
        double[] at = from(l.x + l.half * (2 * u - 1), l.y + l.half * (2 * v - 1), h);
        b.addVertex(view, (float) at[0], (float) at[1], (float) at[2]).setUv((float) u, (float) v).setColor(k, k, k, 1);
    }

    // ---- whose space it is ------------------------------------------------------------------------------------

    private EmpireSpace space = new EmpireSpace(List.of());
    private int[] colours = {};
    private boolean stale;
    private volatile EmpireSpace.Lines made = new EmpireSpace.Lines(new float[0], new int[0]);
    private EmpireSpace.Lines borders = made;
    private int[] borderColours = {};

    void empires(EmpireSpace space, int[] colours) {
        this.space = space;
        this.colours = colours;
        stale = true;
    }

    /** The empires' space, {@code k} strong. */
    void land(double extent, double k) {
        double want = Math.max(130, Math.min(extent * 1.05 + EmpireSpace.REACH, camera.distance() * 1.5)), x = camera.lookX(), y = camera.lookY();
        boolean whole = want > extent * 0.7;
        double cx = whole ? 0 : x, cy = whole ? 0 : y, half = whole ? extent * 1.05 + EmpireSpace.REACH : want;
        if (!land.busy()) {
            borders = made;
            borderColours = land.picture.there() ? painted : borderColours;
            if (stale || (whole ? land.half != half : !land.serves(cx, cy, half))) {
                stale = false;
                EmpireSpace s = space;
                int[] c = colours;
                painted = c;
                land.make(cx, cy, half, PIXELS, () -> {
                    made = s.borders(cx, cy, half, 900);
                    int[] rgb = s.paint(cx, cy, half, PIXELS, c);
                    for (int i = 0; i < rgb.length; i++) rgb[i] = SpaceDraw.shade(rgb[i], (rgb[i] >>> 24) / 255.0);
                    return rgb;
                });
            }
        }
        if (k < 0.01 || !land.picture.there()) return;
        tint();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, land.picture.id());
        laid(land, 0, k);
        RenderSystem.defaultBlendFunc();
    }

    private int[] painted = {};

    /** Where the borders run. */
    EmpireSpace.Lines borders() { return borders; }

    int borderColour(int who) { return who < borderColours.length ? borderColours[who] : 0xFFFFFF; }

    // ---- a system ---------------------------------------------------------------------------------------------

    /** The sun's light on the plane its planets go round in. */
    void sunlight(double x, double y, double h, int rgb, double k) {
        light();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = quads(false);
        int round = 72, steps = 26;
        double most = 3.9;
        for (int s = 0; s < steps; s++) {
            double r0 = most * s * s / (steps * steps), r1 = most * (s + 1) * (s + 1) / (steps * steps);
            int c0 = 0xFF000000 | SpaceDraw.shade(rgb, k * plane(r0)), c1 = 0xFF000000 | SpaceDraw.shade(rgb, k * plane(r1));
            for (int i = 0; i < round; i++) {
                double a = 2 * Math.PI * i / round, z = 2 * Math.PI * (i + 1) / round;
                spot(b, x + Math.cos(a) * r0, y + Math.sin(a) * r0, h, c0);
                spot(b, x + Math.cos(a) * r1, y + Math.sin(a) * r1, h, c1);
                spot(b, x + Math.cos(z) * r1, y + Math.sin(z) * r1, h, c1);
                spot(b, x + Math.cos(z) * r0, y + Math.sin(z) * r0, h, c0);
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.defaultBlendFunc();
    }

    private static double plane(double r) {
        return (0.42 * Math.exp(-r / 1.15) + 0.05 * Math.min(1, (3.9 - r) / 1.2)) * smooth(0, 0.5, 3.9 - r);
    }

    private void spot(BufferBuilder b, double x, double y, double h, int argb) {
        double[] at = from(x, y, h);
        b.addVertex(view, (float) at[0], (float) at[1], (float) at[2]).setColor(argb);
    }

    private static double smooth(double from, double to, double v) {
        double t = Math.max(0, Math.min(1, (v - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }
}
