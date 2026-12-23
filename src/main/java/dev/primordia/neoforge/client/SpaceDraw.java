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
    /** How finely a planet's ball is cut: round it, and top to bottom. */
    private static final int ROUND = 32, TALL = 16;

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
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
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

    /** A circle facing the viewer. */
    void halo(double x, double y, double r, double wide, int argb) {
        int parts = 40;
        for (int i = 0; i < parts; i++) {
            double a = 2 * Math.PI * i / parts, b = 2 * Math.PI * (i + 1) / parts;
            line(x + Math.cos(a) * r, y + Math.sin(a) * r, x + Math.cos(b) * r, y + Math.sin(b) * r, wide, argb);
        }
    }

    /**
     * A ball {@code r} pixels across the half, its patches of two colours by {@code seed}, turned {@code spin} radians.
     * {@code light} is the way to its star as {@link MapCamera#facing} gives it; null for one that is only a shape.
     */
    void ball(double x, double y, double r, int land, int sea, double[] light, long seed, double spin) {
        ball(x, y, r, land, sea, light, seed, spin, false);
    }

    /** @param clouds banded round, as a gas giant is, not patched with land and sea */
    void ball(double x, double y, double r, int land, int sea, double[] light, long seed, double spin, boolean clouds) {
        BufferBuilder b = shapes();
        double tip = Math.toRadians(camera.tipDegrees()), ct = Math.cos(tip), st = Math.sin(tip), cl = Math.cos(0.3), sl = Math.sin(0.3);
        double len = light == null ? 1 : Math.max(1e-6, Math.sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2]));
        double[][][] at = new double[TALL + 1][ROUND + 1][];
        for (int j = 0; j <= TALL; j++) for (int i = 0; i <= ROUND; i++) at[j][i] = turned(Math.PI * j / TALL, 2 * Math.PI * i / ROUND + spin, ct, st, cl, sl);
        for (int j = 0; j < TALL; j++) for (int i = 0; i < ROUND; i++) {
            double[][] c = {at[j][i], at[j + 1][i], at[j + 1][i + 1], at[j][i + 1]};
            if (c[0][2] < 0 && c[1][2] < 0 && c[2][2] < 0 && c[3][2] < 0) continue; // the far side
            double k = 1;
            if (light != null) {
                double[] n = turned(Math.PI * (j + 0.5) / TALL, 2 * Math.PI * (i + 0.5) / ROUND + spin, ct, st, cl, sl);
                double lit = Math.max(0, (n[0] * light[0] + n[1] * light[1] + n[2] * light[2]) / len);
                // Its night side still shows its colours, a little, or half the planets would be black.
                k = 0.34 + 0.12 * n[2] + 0.54 * Math.round(Math.sqrt(lit) * 5) / 5.0;
            }
            int argb = shade(clouds ? cloud(seed, i / (double) ROUND, j / (double) TALL, land, sea) : patch(seed, i, j) ? land : sea, k);
            for (double[] v : c) {
                double out = v[2] < 0 ? 1 / Math.max(1e-6, Math.hypot(v[0], v[1])) : 1; // the rim stays round
                b.addVertex(pose, (float) (x + v[0] * out * r), (float) (y - v[1] * out * r), 0).setColor(argb);
            }
        }
    }

    /** A spot on a ball as the viewer sees it: right, up and towards them. */
    private static double[] turned(double fromTop, double round, double ct, double st, double cl, double sl) {
        double x = Math.sin(fromTop) * Math.cos(round), y = Math.cos(fromTop), z = Math.sin(fromTop) * Math.sin(round);
        double lx = x * cl + y * sl, ly = y * cl - x * sl; // leaning a little
        return new double[]{lx, ly * ct - z * st, ly * st + z * ct};
    }

    /** Whether a patch of a ball is land: blocks of 2 by 2, joined into larger ones. */
    static boolean patch(long seed, int i, int j) {
        long a = mix(seed + (i / 5) * 31L + (j / 4) * 1009L), b = mix(seed + 77 + (i / 2) * 131L + (j / 2) * 2003L);
        return (a >>> 8 & 255) + (b >>> 8 & 255) * 0.7 > 215;
    }

    /**
     * A gas giant's colour at a place: bands of its two colours, each its own mix, with ragged edges and one great storm.
     *
     * @param round,down how far round it and down it, 0 to 1
     */
    static int cloud(long seed, double round, double down, int light, int dark) {
        double a = round * 2 * Math.PI, s = (mix(seed) >>> 20 & 1023) / 1023.0 * 2 * Math.PI;
        double storm = Math.hypot(Math.sin((a - s) / 2) * 5, (down - 0.62) * 13);
        if (storm < 0.75) return mixed(light, 0xFFFFFF, 0.45);
        double wave = down + 0.012 * Math.sin(3 * a + s) + 0.008 * Math.sin(7 * a - s);
        double k = (mix(seed + 31 * (int) Math.floor(wave * 13)) >>> 16 & 255) / 255.0;
        return mixed(light, dark, Math.floorMod((int) Math.floor(wave * 13), 2) == 0 ? k * 0.35 : 0.6 + k * 0.4);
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

    /** A puff of the spiral: where, how large, its colour, and how bright. */
    private record Puff(double x, double y, double h, double r, int rgb, double k) {}

    private static final int CLOUDS = 1100, GRAINS = 1700, FAR = 260;
    private static Puff[] dust;
    /** The Reach's, for a galaxy that goes {@link #beyondOut} times as far as its core. */
    private static Puff[] beyond;
    private static double beyondOut;
    private static double[][] far;

    /**
     * The spiral itself, for a galaxy one unit across the half. Every galaxy has the same dust: it follows the arms that
     * all of them have, and says nothing of where this one's unseen stars are.
     */
    private static Puff[] dust() {
        SplittableRandom r = new SplittableRandom(11);
        Puff[] out = new Puff[CLOUDS + GRAINS];
        for (int i = 0; i < out.length; i++) {
            boolean cloud = i < CLOUDS;
            double way = Math.pow(r.nextDouble(), cloud ? 0.85 : 0.75) * 1.04;
            double bell = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5;
            boolean loose = r.nextDouble() < (cloud ? 0.1 : 0.25);
            double a = loose ? r.nextDouble() * 2 * Math.PI : Galaxy.arm(r.nextInt(Galaxy.ARMS), way) + bell * (cloud ? 0.4 : 0.55);
            double h = (r.nextDouble() - 0.5) * 0.05 * (1.3 - way);
            double pick = r.nextDouble();
            int rgb = way < 0.2 ? 0xFFC98A : pick < 0.12 ? 0xE884B8 : pick < 0.3 ? 0x9A86F0 : pick < 0.42 ? 0x6FD6D0 : 0x7FA4F4;
            double edge = 1 - 0.75 * way;
            out[i] = cloud ? new Puff(Math.cos(a) * way, Math.sin(a) * way, h, 0.05 + r.nextDouble() * 0.075, rgb, 0.19 * edge)
                    : new Puff(Math.cos(a) * way, Math.sin(a) * way, h, 0, way < 0.2 ? 0xFFE6C0 : 0xCFDCFF, (0.2 + 0.45 * r.nextDouble()) * edge);
        }
        return out;
    }

    /** The same for the Reach round it, {@code out} times as far out: thinner, along the arms as they open. */
    private static Puff[] reach(double out) {
        SplittableRandom r = new SplittableRandom(17);
        Puff[] all = new Puff[CLOUDS + GRAINS];
        for (int i = 0; i < all.length; i++) {
            boolean cloud = i < CLOUDS;
            double way = Math.sqrt(1 + (out * out - 1) * r.nextDouble()); // even over the ground it covers
            double bell = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5;
            boolean loose = r.nextDouble() < (cloud ? 0.12 : 0.35);
            double a = loose ? r.nextDouble() * 2 * Math.PI : Galaxy.arm(r.nextInt(Galaxy.ARMS), 1 + Math.log(way)) + bell * (cloud ? 0.4 : 0.55);
            double h = (r.nextDouble() - 0.5) * 0.05, pick = r.nextDouble();
            int rgb = pick < 0.12 ? 0xE884B8 : pick < 0.3 ? 0x9A86F0 : pick < 0.42 ? 0x6FD6D0 : 0x7FA4F4;
            double edge = 1 - 0.7 * way / out;
            all[i] = cloud ? new Puff(Math.cos(a) * way, Math.sin(a) * way, h, (0.035 + r.nextDouble() * 0.05) * out, rgb, 0.17 * edge)
                    : new Puff(Math.cos(a) * way, Math.sin(a) * way, h, 0, 0xCFDCFF, (0.15 + 0.4 * r.nextDouble()) * edge);
        }
        return all;
    }

    /**
     * The far sky and the spiral of a galaxy {@code k} bright, on a view {@code w} by {@code h}.
     *
     * @param radius how far out its core goes
     * @param extent how far out it goes in all, its Reach among it
     */
    void galaxy(double radius, double extent, double k, double w, double h) {
        if (dust == null) {
            dust = dust();
            SplittableRandom r = new SplittableRandom(5);
            far = new double[FAR][];
            for (int i = 0; i < FAR; i++) far[i] = new double[]{r.nextDouble() * 2 * Math.PI, r.nextDouble() * 2 - 1, r.nextDouble()};
        }
        for (double[] f : far) { // so far off that only turning the view moves them
            double flat = Math.sqrt(1 - f[1] * f[1]);
            double[] d = camera.facing(Math.cos(f[0]) * flat, Math.sin(f[0]) * flat, f[1]);
            if (d[2] > -0.15) continue;
            glow(cx + d[0] / -d[2] * h, cy - d[1] / -d[2] * h, 0.8 + f[2], 0xBFD0F0, 0.25 + 0.4 * f[2]);
        }
        double out = extent / radius;
        if (out > 1.05 && (beyond == null || beyondOut != out)) {
            beyond = reach(out);
            beyondOut = out;
        }
        puffs(dust, radius, k, w, h);
        if (out > 1.05) puffs(beyond, radius, k, w, h);
        MapCamera.Spot core = camera.spot(0, 0, 0);
        if (core.shown()) {
            double u = radius * camera.scale(core.depth());
            glow(x(core), y(core), Math.min(u * 0.42, h * 2), 0xFF9A4A, 0.4 * k);
            glow(x(core), y(core), Math.min(u * 0.2, h), 0xFFD9A0, 0.55 * k);
        }
    }

    private void puffs(Puff[] dust, double radius, double k, double w, double h) {
        for (Puff p : dust) {
            MapCamera.Spot s = camera.spot(p.x * radius, p.y * radius, p.h * radius);
            if (!s.shown()) continue;
            double size = p.r == 0 ? 1.1 : p.r * radius * camera.scale(s.depth());
            // A cloud the view is inside of would only wash it out.
            double near = p.r == 0 ? 1 : Math.max(0, 1 - size / (h * 0.8)) / (1 + 4 * size / h);
            if (near == 0 || Math.abs(s.x()) > w / 2 + size || Math.abs(s.y()) > h / 2 + size) continue;
            glow(x(s), y(s), size, p.rgb, p.k * k * near);
        }
    }
}
