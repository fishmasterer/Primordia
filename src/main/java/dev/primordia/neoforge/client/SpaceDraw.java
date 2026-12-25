package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.SplittableRandom;

/**
 * Draws the galaxy map's space: glows that add light, planets lit by their star, and lines on the disc, all placed by a
 * {@link MapCamera} and drawn from the back forward. Call {@link #begin}, draw, then {@link #end} before ordinary
 * interface drawing.
 */
final class SpaceDraw {
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/galaxy/glow.png");

    private final MapCamera camera;
    private Matrix4f pose;
    private double cx, cy;
    /** What is being gathered to draw: glows, or flat shapes. */
    private BufferBuilder glows, shapes;

    SpaceDraw(MapCamera camera) {
        this.camera = camera;
    }

    /** Starts drawing with the camera's middle at (cx, cy). */
    void begin(GuiGraphics g, double cx, double cy) {
        g.flush();
        this.pose = new Matrix4f(g.pose().last().pose());
        this.cx = cx;
        this.cy = cy;
        resume();
    }

    /** Goes on after something else was drawn in between. */
    void resume() {
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /** Draws what has been gathered, so whatever is drawn next goes over it. */
    void flush() {
        if (glows != null) {
            MeshData m = glows.build();
            glows = null;
            if (m != null) {
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, GLOW);
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
                BufferUploader.drawWithShader(m);
                RenderSystem.defaultBlendFunc();
            }
        }
        if (shapes != null) {
            MeshData m = shapes.build();
            shapes = null;
            if (m != null) {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.defaultBlendFunc();
                BufferUploader.drawWithShader(m);
            }
        }
    }

    void end() {
        flush();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    double x(MapCamera.Spot s) { return cx + s.x(); }

    double y(MapCamera.Spot s) { return cy + s.y(); }

    // ---- light ------------------------------------------------------------------------------------------------

    /** Adds a soft round light, {@code r} pixels to where it fades out. {@code k} is how bright, up to 1. */
    void glow(double x, double y, double r, int rgb, double k) {
        k = Math.min(1, k);
        int red = (int) ((rgb >> 16 & 255) * k), green = (int) ((rgb >> 8 & 255) * k), blue = (int) ((rgb & 255) * k);
        if (red + green + blue < 3 || r <= 0) return;
        if (shapes != null) flush();
        if (glows == null) glows = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int c = 0xFF000000 | red << 16 | green << 8 | blue; // solid: the shader drops anything nearly clear
        float x0 = (float) (x - r), y0 = (float) (y - r), x1 = (float) (x + r), y1 = (float) (y + r);
        glows.addVertex(pose, x0, y0, 0).setUv(0, 0).setColor(c);
        glows.addVertex(pose, x0, y1, 0).setUv(0, 1).setColor(c);
        glows.addVertex(pose, x1, y1, 0).setUv(1, 1).setColor(c);
        glows.addVertex(pose, x1, y0, 0).setUv(1, 0).setColor(c);
    }

    // ---- shapes -----------------------------------------------------------------------------------------------

    private BufferBuilder shapes() {
        if (glows != null) flush();
        if (shapes == null) shapes = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        return shapes;
    }

    /** A straight line between two screen places. */
    void line(double x0, double y0, double x1, double y1, double wide, int argb) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-6 || argb >>> 24 == 0) return;
        float ox = (float) ((y1 - y0) / len * wide / 2), oy = (float) ((x0 - x1) / len * wide / 2);
        BufferBuilder b = shapes();
        b.addVertex(pose, (float) x0 + ox, (float) y0 + oy, 0).setColor(argb);
        b.addVertex(pose, (float) x0 - ox, (float) y0 - oy, 0).setColor(argb);
        b.addVertex(pose, (float) x1 - ox, (float) y1 - oy, 0).setColor(argb);
        b.addVertex(pose, (float) x1 + ox, (float) y1 + oy, 0).setColor(argb);
    }

    /** A straight line with soft edges, which has no steps in it. */
    void soft(double x0, double y0, double x1, double y1, double wide, int a, int b) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 1e-6 || a >>> 24 == 0 && b >>> 24 == 0) return;
        double nx = (y1 - y0) / len, ny = (x0 - x1) / len, in = wide / 2, out = in + 0.35;
        BufferBuilder q = shapes();
        int ca = a & 0xFFFFFF, cb = b & 0xFFFFFF;
        double[] at = {-out, -in, in, out};
        for (int i = 0; i < 3; i++) {
            int al = i == 0 ? ca : a, ar = i == 2 ? ca : a, bl = i == 0 ? cb : b, br = i == 2 ? cb : b;
            q.addVertex(pose, (float) (x0 + nx * at[i]), (float) (y0 + ny * at[i]), 0).setColor(al);
            q.addVertex(pose, (float) (x0 + nx * at[i + 1]), (float) (y0 + ny * at[i + 1]), 0).setColor(ar);
            q.addVertex(pose, (float) (x1 + nx * at[i + 1]), (float) (y1 + ny * at[i + 1]), 0).setColor(br);
            q.addVertex(pose, (float) (x1 + nx * at[i]), (float) (y1 + ny * at[i]), 0).setColor(bl);
        }
    }

    /** How a planet's light trails off behind it along its orbit, in radians. */
    private static final double TRAIL = 2.1;

    /**
     * An orbit: a clean line, dimmer where it is far, with the light a planet leaves along it.
     *
     * @param from the bearing the planet is at, in radians on the disc
     */
    void orbit(double[] at, double r, double from, int line, int light, double k, boolean picked) {
        int parts = 180;
        double[] was = null;
        int wasC = 0;
        double mid = camera.spot(at[0], at[1], at[2]).depth();
        for (int i = 0; i <= parts; i++) {
            double a = from - 2 * Math.PI * i / parts, trail = Math.pow(Math.max(0, 1 - 2 * Math.PI * i / parts / TRAIL), 1.6);
            MapCamera.Spot s = camera.spot(at[0] + Math.cos(a) * r, at[1] + Math.sin(a) * r, at[2]);
            double near = Math.max(0, Math.min(1, (mid + r - s.depth()) / (2 * r))), show = Math.min(1, (picked ? 0.55 : 0.26) + 0.2 * near + 0.5 * trail) * k;
            int c = (int) (255 * show) << 24 | mixed(line, light, trail);
            double[] here = s.shown() ? new double[]{x(s), y(s)} : null;
            if (was != null && here != null) soft(was[0], was[1], here[0], here[1], 0.35 + 0.5 * trail, wasC, c);
            was = here;
            wasC = c;
        }
    }

    /** A round flat shape. */
    void disc(double x, double y, double r, int argb) {
        BufferBuilder b = shapes();
        for (int i = 0; i < 24; i += 2) {
            b.addVertex(pose, (float) x, (float) y, 0).setColor(argb);
            for (int k = 0; k < 3; k++) b.addVertex(pose, (float) (x + Math.cos((i + k) * Math.PI / 12) * r), (float) (y + Math.sin((i + k) * Math.PI / 12) * r), 0).setColor(argb);
        }
    }

    /** A line between two places in the galaxy. */
    void line(double[] from, double[] to, double wide, int argb) {
        MapCamera.Spot a = camera.spot(from[0], from[1], from[2]), b = camera.spot(to[0], to[1], to[2]);
        if (a.shown() && b.shown()) line(x(a), y(a), x(b), y(b), wide, argb);
    }

    /** A circle lying on the disc, in {@code parts} pieces, every other one left out if it is {@code dotted}. */
    void ring(double[] at, double r, int parts, boolean dotted, double wide, int argb) {
        double[] last = null;
        for (int i = 0; i <= parts; i++) {
            double a = 2 * Math.PI * i / parts;
            double[] p = {at[0] + Math.cos(a) * r, at[1] + Math.sin(a) * r, at[2]};
            if (last != null && !(dotted && i % 2 == 0)) line(last, p, wide, argb);
            last = p;
        }
    }

    /** Four corners round what is picked, {@code r} to each side. */
    void bracket(double x, double y, double r, int argb) {
        double arm = Math.min(4, r / 2);
        for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            double cx = x + k[0] * r, cy = y + k[1] * r;
            line(cx + k[0] * 0.5, cy, cx - k[0] * arm, cy, 1, argb);
            line(cx, cy + k[1] * 0.5, cx, cy - k[1] * arm, 1, argb);
        }
    }

    /** A circle facing the viewer. */
    void halo(double x, double y, double r, double wide, int argb) {
        int parts = 40;
        for (int i = 0; i < parts; i++) {
            double a = 2 * Math.PI * i / parts, b = 2 * Math.PI * (i + 1) / parts;
            line(x + Math.cos(a) * r, y + Math.sin(a) * r, x + Math.cos(b) * r, y + Math.sin(b) * r, wide, argb);
        }
    }

    /** Whether a patch of a ball is land: blocks of 2 by 2, joined into larger ones. */
    static boolean patch(long seed, int i, int j) {
        long a = mix(seed + (i / 5) * 31L + (j / 4) * 1009L), b = mix(seed + 77 + (i / 2) * 131L + (j / 2) * 2003L);
        return (a >>> 8 & 255) + (b >>> 8 & 255) * 0.7 > 215;
    }

    private static int mixed(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    static long mix(long z) {
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    static int shade(int rgb, double k) {
        return 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    // ---- the galaxy's own light -------------------------------------------------------------------------------

    /** A loose star of the spiral: where, its colour, and how bright. */
    private record Grain(double x, double y, double h, int rgb, double k) {}

    private static final int GRAINS = 2600, FAR = 700;
    private static Grain[] dust;
    /** The Reach's, for a galaxy that goes {@link #beyondOut} times as far as its core. */
    private static Grain[] beyond;
    private static double beyondOut;
    private static double[][] far;

    /**
     * The spiral's far stars, for a galaxy whose core is one unit across the half. Every galaxy has the same: they
     * follow the arms that all of them have, and say nothing of where this one's unseen stars are.
     *
     * @param out how many times as far as its core the Reach round it goes; 1 for the core itself
     */
    private static Grain[] grains(double out) {
        SplittableRandom r = new SplittableRandom(out > 1 ? 17 : 11);
        Grain[] all = new Grain[GRAINS];
        for (int i = 0; i < all.length; i++) {
            double way = out > 1 ? Math.sqrt(1 + (out * out - 1) * r.nextDouble()) : Math.pow(r.nextDouble(), 0.7) * 1.05;
            double bell = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5;
            double a = r.nextDouble() < 0.25 ? r.nextDouble() * 2 * Math.PI : Galaxy.arm(r.nextInt(Galaxy.ARMS), out > 1 ? 1 + Math.log(way) : way) + bell * 0.5;
            double b = r.nextDouble();
            all[i] = new Grain(Math.cos(a) * way, Math.sin(a) * way, (r.nextDouble() - 0.4) * 0.05, way < 0.2 ? 0xFFE6C0 : 0xCFDCFF, (0.15 + 0.5 * b * b) * (1 - 0.6 * way / out));
        }
        return all;
    }

    /** The far sky, on a view {@code h} tall: so far off that only turning the view moves it. */
    void night(double h) {
        if (far == null) {
            SplittableRandom r = new SplittableRandom(5);
            far = new double[FAR][];
            for (int i = 0; i < FAR; i++) far[i] = new double[]{r.nextDouble() * 2 * Math.PI, r.nextDouble() * 2 - 1, r.nextDouble(), r.nextInt(STARLIGHT.length)};
        }
        for (double[] f : far) {
            double flat = Math.sqrt(1 - f[1] * f[1]);
            double[] d = camera.facing(Math.cos(f[0]) * flat, Math.sin(f[0]) * flat, f[1]);
            if (d[2] > -0.15) continue;
            double b = f[2] * f[2] * f[2];
            glow(cx + d[0] / -d[2] * h, cy - d[1] / -d[2] * h, 0.55 + 0.6 * b, STARLIGHT[(int) f[3]], 0.3 + 0.7 * b);
        }
    }

    private static final int[] STARLIGHT = {0xC8D6FF, 0xFFFFFF, 0xFFE2C0, 0xA9C4FF, 0xFFC79A};

    /**
     * The spiral's loose stars, {@code k} bright, on a view {@code w} by {@code h}. Its light is painted ({@link MapSky#galaxy}).
     *
     * @param radius how far out its core goes, and {@code extent} how far it goes in all, its Reach among it
     */
    void grains(double radius, double extent, double k, double w, double h) {
        if (k < 0.02) return;
        double out = extent / radius;
        if (dust == null) dust = grains(1);
        if (out > 1.05 && (beyond == null || beyondOut != out)) {
            beyond = grains(out);
            beyondOut = out;
        }
        grains(dust, radius, k, w, h);
        if (out > 1.05) grains(beyond, radius, k, w, h);
    }

    private void grains(Grain[] some, double radius, double k, double w, double h) {
        for (Grain p : some) {
            MapCamera.Spot s = camera.spot(p.x * radius, p.y * radius, p.h * radius);
            if (s.shown() && Math.abs(s.x()) < w / 2 && Math.abs(s.y()) < h / 2) glow(x(s), y(s), 0.7, p.rgb, p.k * k);
        }
    }
}
