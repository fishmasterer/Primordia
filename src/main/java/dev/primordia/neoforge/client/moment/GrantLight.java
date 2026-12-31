package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.moment.Ease;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/** The light of a granting ({@link GrantMoment}): glows, sparks, rings on the ground and a spirit's body, all of which only add to what is behind them. Places are the world's, less the camera's. */
final class GrantLight extends RenderType {
    private GrantLight(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbles, boolean sorts, Runnable on, Runnable off) {
        super(name, format, mode, size, crumbles, sorts, on, off);
    }

    private static RenderType type(String name, TransparencyStateShard mix, DepthTestStateShard depth, WriteMaskStateShard writes) {
        return create("primordia_grant_" + name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, false,
                CompositeState.builder().setShaderState(POSITION_COLOR_SHADER).setTransparencyState(mix).setCullState(NO_CULL).setDepthTestState(depth).setWriteMaskState(writes).createCompositeState(false));
    }

    private static final RenderType LIGHT = type("light", LIGHTNING_TRANSPARENCY, LEQUAL_DEPTH_TEST, COLOR_WRITE);
    /** A body's nearest side, which is written down first, so that a spirit's far side doesn't show through it. */
    private static final RenderType VEIL = type("veil", NO_TRANSPARENCY, LEQUAL_DEPTH_TEST, DEPTH_WRITE);
    private static final RenderType NIGHT = type("night", TRANSLUCENT_TRANSPARENCY, NO_DEPTH_TEST, COLOR_WRITE);

    private static MultiBufferSource.BufferSource buffers;
    private static VertexConsumer out;
    private static double rx, ry, rz, ux, uy, uz;

    static void begin(MultiBufferSource.BufferSource to, Camera camera) {
        buffers = to;
        var l = camera.getLeftVector();
        var u = camera.getUpVector();
        rx = -l.x();
        ry = -l.y();
        rz = -l.z();
        ux = u.x();
        uy = u.y();
        uz = u.z();
        out = to.getBuffer(LIGHT);
    }

    static void end() { buffers.endBatch(LIGHT); }

    /** Night falls over all that has been drawn so far. */
    static void night(MultiBufferSource.BufferSource to, int rgb, double k) {
        if (k < 0.01) return;
        VertexConsumer vc = to.getBuffer(NIGHT);
        int argb = argb(rgb, k);
        for (int side = 0; side < 6; side++) for (int i = 0; i < 4; i++) {
            float a = i == 0 || i == 3 ? -1 : 1, b = i < 2 ? -1 : 1, c = side % 2 == 0 ? -1 : 1;
            float[] p = side < 2 ? new float[]{c, a, b} : side < 4 ? new float[]{a, c, b} : new float[]{a, b, c};
            vc.addVertex(p[0], p[1], p[2]).setColor(argb);
        }
        to.endBatch(NIGHT);
    }

    private static int argb(int rgb, double k) { return (int) Math.round(255 * Ease.clamp(k)) << 24 | rgb & 0xFFFFFF; }

    static int mix(int a, int b, double k) {
        k = Ease.clamp(k);
        int out = 0;
        for (int s = 0; s < 24; s += 8) out |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    private static void corner(Vec3 at, double r, double u, int argb) { out.addVertex((float) (at.x + rx * r + ux * u), (float) (at.y + ry * r + uy * u), (float) (at.z + rz * r + uz * u)).setColor(argb); }

    /** A soft round glow that faces the view. */
    static void glow(Vec3 at, double r, int rgb, double k) {
        if (k < 0.01 || r < 0.01) return;
        double[] far = {0, 0.22, 0.5, 1}, lit = {1, 0.62, 0.2, 0};
        int n = 20;
        for (int ring = 0; ring < 3; ring++) for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, b = Math.PI * 2 * (i + 1) / n, in = far[ring] * r, to = far[ring + 1] * r;
            int near = argb(rgb, k * lit[ring]), edge = argb(rgb, k * lit[ring + 1]);
            corner(at, Math.cos(a) * in, Math.sin(a) * in, near);
            corner(at, Math.cos(a) * to, Math.sin(a) * to, edge);
            corner(at, Math.cos(b) * to, Math.sin(b) * to, edge);
            corner(at, Math.cos(b) * in, Math.sin(b) * in, near);
        }
    }

    /** One square of a picture made of light that faces the view, so far right and up from its middle. */
    static void pixel(Vec3 at, double right, double up, double size, int rgb, double k) {
        if (k < 0.01) return;
        int c = argb(rgb, k);
        corner(at, right - size / 2, up - size / 2, c);
        corner(at, right - size / 2, up + size / 2, c);
        corner(at, right + size / 2, up + size / 2, c);
        corner(at, right + size / 2, up - size / 2, c);
    }

    /** One spark: a square of light, as everything here is made of squares, with a little glow about it. */
    static void spark(Vec3 at, double size, int hot, int rgb, double k) {
        if (k < 0.01) return;
        int[][] c = {{-1, -1}, {-1, 1}, {1, 1}, {1, -1}};
        for (int[] q : c) corner(at, q[0] * size / 2, q[1] * size / 2, argb(hot, k));
        for (int[] q : c) corner(at, q[0] * size * 1.1, q[1] * size * 1.1, argb(rgb, k * 0.28));
        for (int[] q : c) corner(at, q[0] * size * 2.1, q[1] * size * 2.1, argb(rgb, k * 0.1));
    }

    /** A ring of light on the ground, which stands up a little as a wall of it. */
    static void ring(Vec3 at, double r, double wide, double high, int rgb, double k) {
        if (k < 0.01 || r < 0.02) return;
        int n = 56;
        double[] far = {r - wide, r, r + wide * 0.35}, lit = {0, 1, 0};
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, b = Math.PI * 2 * (i + 1) / n, ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
            for (int q = 0; q < 2; q++) {
                double in = Math.max(0, far[q]), to = far[q + 1];
                put(at.x + ca * in, at.y, at.z + sa * in, argb(rgb, k * lit[q]));
                put(at.x + ca * to, at.y, at.z + sa * to, argb(rgb, k * lit[q + 1]));
                put(at.x + cb * to, at.y, at.z + sb * to, argb(rgb, k * lit[q + 1]));
                put(at.x + cb * in, at.y, at.z + sb * in, argb(rgb, k * lit[q]));
            }
            put(at.x + ca * r, at.y, at.z + sa * r, argb(rgb, k * 0.5));
            put(at.x + cb * r, at.y, at.z + sb * r, argb(rgb, k * 0.5));
            put(at.x + cb * r, at.y + high, at.z + sb * r, argb(rgb, 0));
            put(at.x + ca * r, at.y + high, at.z + sa * r, argb(rgb, 0));
        }
    }

    /** Light that stands straight up from the ground, brightest in its middle. */
    static void pillar(Vec3 at, double r, double high, int rgb, double k) {
        if (k < 0.01) return;
        double flat = Math.max(0.01, Math.hypot(rx, rz)), x = rx / flat, z = rz / flat;
        double[] far = {-1, -0.4, 0, 0.4, 1}, lit = {0, 0.4, 1, 0.4, 0};
        for (int i = 0; i < 4; i++) {
            put(at.x + x * r * far[i], at.y, at.z + z * r * far[i], argb(rgb, k * lit[i]));
            put(at.x + x * r * far[i + 1], at.y, at.z + z * r * far[i + 1], argb(rgb, k * lit[i + 1]));
            put(at.x + x * r * far[i + 1] * 0.6, at.y + high, at.z + z * r * far[i + 1] * 0.6, argb(rgb, 0));
            put(at.x + x * r * far[i] * 0.6, at.y + high, at.z + z * r * far[i] * 0.6, argb(rgb, 0));
        }
    }

    /** A straight beam between two places, that turns its face to the view and is brightest along its middle. {@code kFar} is how strong it is at its second end. */
    static void beam(Vec3 a, Vec3 b, double wide, int rgb, double k, double kFar) {
        if (k < 0.01 && kFar < 0.01) return;
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5));
        if (side.lengthSqr() < 1e-8) return;
        side = side.normalize().scale(wide);
        double[] far = {-1, -0.3, 0, 0.3, 1}, lit = {0, 0.45, 1, 0.45, 0};
        for (int i = 0; i < 4; i++) {
            Vec3 p = side.scale(far[i]), q = side.scale(far[i + 1]);
            put(a.x + p.x, a.y + p.y, a.z + p.z, argb(rgb, k * lit[i]));
            put(a.x + q.x, a.y + q.y, a.z + q.z, argb(rgb, k * lit[i + 1]));
            put(b.x + q.x, b.y + q.y, b.z + q.z, argb(rgb, kFar * lit[i + 1]));
            put(b.x + p.x, b.y + p.y, b.z + p.z, argb(rgb, kFar * lit[i]));
        }
    }

    /** A piece of a curtain of light between two places on the ground, from one height to another. */
    static void wall(double ax, double az, double bx, double bz, double y, double high, int low, double kLow, int top, double kTop) {
        int l = argb(low, kLow), t = argb(top, kTop);
        put(ax, y, az, l);
        put(bx, y, bz, l);
        put(bx, y + high, bz, t);
        put(ax, y + high, az, t);
    }

    /** A piece of a ring that lies on ground of any height, between two ways out from its middle. */
    static void strip(dev.primordia.core.moment.LightRing ring, Vec3 cam, double ax, double az, double bx, double bz, double in, double out, double ya, double yb, int inner, double kIn, int outer, double kOut) {
        double x = ring.x() - cam.x, z = ring.z() - cam.z;
        int i = argb(inner, kIn), o = argb(outer, kOut);
        put(x + ax * in, ya, z + az * in, i);
        put(x + ax * out, ya, z + az * out, o);
        put(x + bx * out, yb, z + bz * out, o);
        put(x + bx * in, yb, z + bz * in, i);
    }

    /** A thin straight line of light between two places, as wide from wherever it is seen. */
    static void line(Vec3 a, Vec3 b, double wide, int rgb, double k) {
        if (k < 0.01) return;
        Vec3 side = b.subtract(a).cross(a.add(b));
        if (side.lengthSqr() < 1e-9) return;
        side = side.normalize().scale(wide / 2);
        int c = argb(rgb, k);
        put(a.x - side.x, a.y - side.y, a.z - side.z, c);
        put(a.x + side.x, a.y + side.y, a.z + side.z, c);
        put(b.x + side.x, b.y + side.y, b.z + side.z, c);
        put(b.x - side.x, b.y - side.y, b.z - side.z, c);
    }

    private static void put(double x, double y, double z, int argb) { out.addVertex((float) x, (float) y, (float) z).setColor(argb); }

    /** Takes a body as it is drawn, whatever it is drawn with, and makes it one of light: dark where it faces the view and bright along its edges. */
    static final class Spirit implements MultiBufferSource, VertexConsumer {
        private float[] at = new float[3 * 8192];
        private int[] colour = new int[8192];
        private int n;
        private float x, y, z;
        private final int hot, cold;
        private final double k, floor;

        /** @param floor the height, less the camera's, at which it goes out into the ground */
        Spirit(int hot, int cold, double k, double floor) {
            this.hot = hot;
            this.cold = cold;
            this.k = k;
            this.floor = floor;
        }

        @Override
        public VertexConsumer getBuffer(RenderType type) { return this; }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) { return this; }

        @Override
        public VertexConsumer setUv(float u, float v) { return this; }

        @Override
        public VertexConsumer setUv1(int u, int v) { return this; }

        @Override
        public VertexConsumer setUv2(int u, int v) { return this; }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            if (n == colour.length) {
                colour = Arrays.copyOf(colour, n * 2);
                at = Arrays.copyOf(at, n * 6);
            }
            double far = Math.max(0.01, Math.sqrt(x * x + y * y + z * z)), long_ = Math.max(0.01, Math.sqrt(nx * nx + ny * ny + nz * nz));
            double edge = 1 - Math.abs(nx * x + ny * y + nz * z) / far / long_, low = Ease.soft(0, 1.6, y - floor);
            at[n * 3] = x;
            at[n * 3 + 1] = y;
            at[n * 3 + 2] = z;
            colour[n++] = argb(mix(cold, hot, edge * edge * 1.1), k * low * (0.26 + 0.6 * edge * edge));
            return this;
        }

        void draw(MultiBufferSource.BufferSource to) {
            int whole = n - n % 4;
            for (RenderType t : new RenderType[]{VEIL, LIGHT}) {
                VertexConsumer vc = to.getBuffer(t);
                for (int i = 0; i < whole; i++) vc.addVertex(at[i * 3], at[i * 3 + 1], at[i * 3 + 2]).setColor(colour[i]);
                to.endBatch(t);
            }
        }
    }
}
