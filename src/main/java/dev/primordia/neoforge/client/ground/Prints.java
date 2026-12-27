package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.ground.FootStamp;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Footprints on soft ground and rings on water: the newest {@link #MOST}, each fading by itself. */
final class Prints {
    private Prints() {}

    static final int MOST = 700, LIFE = 20 * 60, RAIN_LIFE = 20 * 15, RING_LIFE = 22;
    /** How far off they are drawn, and where they start to fade. */
    static final double FAR = 48, FADE = 32;

    private static final class Print {
        double x, y, z, half;
        int u, v, rgb, life;
        float dark;
        long born;
        boolean ring;
        BlockPos on;
        BlockState ground;
        boolean gone = true;
    }

    private static final Print[] ALL = new Print[MOST];
    private static int next;

    private static Print fresh(double x, double y, double z, long now) {
        Print p = ALL[next];
        if (p == null) p = ALL[next] = new Print();
        next = (next + 1) % MOST;
        p.x = x;
        p.y = y;
        p.z = z;
        p.born = now;
        p.gone = false;
        return p;
    }

    /** One foot's print. {@code length} is the foot's, in blocks. */
    static void foot(Level level, BlockPos on, BlockState ground, Surface.Kind kind, FootStamp.Kind foot, double x, double y, double z, double yaw, double length, long now) {
        double px = Math.max(2, length * 16);
        int size = FootStamp.size(px), biggest = FootStamp.SIZES[FootStamp.SIZES.length - 1];
        double grow = px > biggest * 1.25 ? Math.round(px / biggest * 2) / 2.0 : 1, half = FootStamp.CELL / 32.0 * grow;
        // It stays on its own block, or on the next if that is as high, so that no print hangs over an edge.
        double reach = Math.min(0.5, Math.max(FootStamp.SIZES[size], 2) * grow / 32);
        x = inside(level, on, x, reach, 1, 0);
        z = inside(level, on, z, reach, 0, 1);
        Print p = fresh(Math.round(x * 16) / 16.0, y, Math.round(z * 16) / 16.0, now);
        p.half = half;
        p.u = FootStamp.column(FootStamp.heading(yaw));
        p.v = FootStamp.row(foot, size);
        p.rgb = kind.print;
        p.dark = kind.dark;
        p.life = LIFE;
        p.ring = false;
        p.on = on.immutable();
        p.ground = ground;
    }

    private static double inside(Level level, BlockPos on, double at, double reach, int dx, int dz) {
        int b = dx != 0 ? on.getX() : on.getZ();
        double in = at - b;
        if (in < reach && !level(level, on, -dx, -dz)) return b + reach;
        if (in > 1 - reach && !level(level, on, dx, dz)) return b + 1 - reach;
        return at;
    }

    private static boolean level(Level level, BlockPos on, int dx, int dz) {
        BlockPos next = on.offset(dx, 0, dz);
        BlockState a = level.getBlockState(on), b = level.getBlockState(next);
        return !b.isAir() && b.getShape(level, next).max(net.minecraft.core.Direction.Axis.Y) == a.getShape(level, on).max(net.minecraft.core.Direction.Axis.Y)
                && !level.getBlockState(next.above()).isCollisionShapeFullBlock(level, next.above());
    }

    /** A ring spreading on water, as wide as {@code grow} makes it. */
    static void ring(double x, double y, double z, double grow, long now) {
        Print p = fresh(x, y + 0.005, z, now);
        p.half = FootStamp.CELL / 32.0 * Math.max(0.75, grow);
        p.v = FootStamp.SHEET_H;
        p.rgb = 0xD9EEF6;
        p.dark = 0.6f;
        p.life = RING_LIFE;
        p.ring = true;
        p.on = BlockPos.containing(x, y - 0.1, z);
        p.ground = null;
    }

    /** Looks after a part of them each tick: a print goes with its block, or under a new one, and sooner in the rain. */
    static void tick(Level level, long now) {
        for (int i = (int) Math.floorMod(now, 20); i < MOST; i += 20) {
            Print p = ALL[i];
            if (p == null || p.gone) continue;
            if (p.ring) continue;
            if (level.getBlockState(p.on) != p.ground || level.getBlockState(p.on.above()).isCollisionShapeFullBlock(level, p.on.above())) p.gone = true;
            else if (level.isRaining() && p.life == LIFE && level.canSeeSky(p.on.above())) {
                p.life = RAIN_LIFE; // from now
                p.born = Math.max(p.born, now - RAIN_LIFE / 2);
            }
        }
    }

    static void draw(Level level, VertexConsumer vc, Vec3 cam, float partial) {
        long now = level.getGameTime();
        for (Print p : ALL) {
            if (p == null || p.gone) continue;
            float age = now - p.born + partial;
            if (age >= p.life || age < 0) {
                p.gone = true;
                continue;
            }
            double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > FAR) continue;
            float left = 1 - age / p.life, a = p.dark * (p.ring ? left : Math.min(1, left * 2)) * (float) Math.min(1, (FAR - d) / (FAR - FADE));
            int rgb = p.rgb, u = p.ring ? Math.min(GroundTypes.RINGS - 1, (int) (age / p.life * GroundTypes.RINGS)) * FootStamp.CELL : p.u;
            if (p.ring) rgb = shaded(level, p.on.above(), rgb);
            float u0 = (float) u / FootStamp.SHEET_W, u1 = (float) (u + FootStamp.CELL) / FootStamp.SHEET_W;
            float v0 = (float) p.v / GroundTypes.SHEET_H, v1 = (float) (p.v + FootStamp.CELL) / GroundTypes.SHEET_H;
            quad(vc, dx - p.half, dz - p.half, dx + p.half, dz + p.half, dy + 0.004, u0, v0, u1, v1, (int) (a * 255) << 24 | rgb);
        }
    }

    /** A light colour as bright as its place is: the shader for marks on the ground knows no light. */
    private static int shaded(Level level, BlockPos at, int rgb) {
        int light = LevelRenderer.getLightColor(level, at);
        float day = level instanceof net.minecraft.client.multiplayer.ClientLevel c ? c.getSkyDarken(1) : 1;
        float k = Math.max(0.12f, Math.max(LightTexture.block(light) / 15f, LightTexture.sky(light) / 15f * day));
        return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    static void quad(VertexConsumer vc, double x0, double z0, double x1, double z1, double y, float u0, float v0, float u1, float v1, int argb) {
        vertex(vc, x0, y, z0, u0, v0, argb);
        vertex(vc, x0, y, z1, u0, v1, argb);
        vertex(vc, x1, y, z1, u1, v1, argb);
        vertex(vc, x1, y, z0, u1, v0, argb);
    }

    private static void vertex(VertexConsumer vc, double x, double y, double z, float u, float v, int argb) {
        vc.addVertex((float) x, (float) y, (float) z).setColor(argb).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    static void clear() {
        java.util.Arrays.fill(ALL, null);
        next = 0;
    }
}
