package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.air.Flock;
import dev.primordia.core.air.HomeAir;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The flocks and shoals near the camera ({@link Flock}): they come by themselves, on this client only. */
final class Flocks {
    private Flocks() {}

    /** The most groups at once, how often one more may come, and how far off they are let go. */
    private static final int MOST = 4, EVERY = 120, FAR = 130;
    /** Back and belly of the birds of a land, by the order of {@link HomeAir.Land}. */
    private static final int[][] BIRDS = {{0x5C4A3A, 0xC8B090}, {0x3A3230, 0xD87848}, {0x6A5A48, 0xE8D8B8}, {0x2A7A58, 0xE8C040}, {0x5A6470, 0xB8C0C0}, {0x4A4038, 0xC87848},
            {0x9AA4B0, 0xF4F4F4}, {0x3C3C44, 0x88909C}, {0x40302C, 0xB06040}, {0x8C98A4, 0xF0F0F0}};

    private record Group(Flock flock, int back, int belly, double size) {}

    private static final List<Group> ALL = new ArrayList<>();

    static void clear() { ALL.clear(); }

    static int count() { return ALL.size(); }

    static void tick(ClientLevel level, Vec3 eye, long now) {
        if (now % EVERY == 0 && ALL.size() < MOST) come(level, eye);
        if (ALL.isEmpty()) return;
        List<Flock.Threat> threats = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof CreatureEntity) && !(e instanceof Player) || e.isSpectator() || e.distanceToSqr(eye) > FAR * FAR) continue;
            double fast = Math.hypot(e.getX() - e.xo, e.getZ() - e.zo);
            boolean hunts = e instanceof CreatureEntity c ? c.isAggressive() && fast > 0.1 : e.isSprinting();
            threats.add(new Flock.Threat(e.getX(), e.getY(), e.getZ(), 3 + e.getBbWidth() + Math.min(5, fast * 22), hunts));
        }
        ALL.removeIf(g -> {
            Flock f = g.flock;
            f.tick(threats);
            if (f.startled() && f.kind == Flock.Kind.GROUND)
                level.playLocalSound(f.x(), f.y(), f.z(), SoundEvents.PARROT_FLY, SoundSource.AMBIENT, 0.6f, 0.9f + level.random.nextFloat() * 0.3f, false);
            return f.over() || Math.hypot(f.x() - eye.x, f.z() - eye.z) > FAR;
        });
    }

    private static void come(ClientLevel level, Vec3 eye) {
        RandomSource r = level.random;
        double a = r.nextDouble() * Math.PI * 2, far = 16 + r.nextDouble() * 24, x = eye.x + Math.cos(a) * far, z = eye.z + Math.sin(a) * far;
        BlockPos at = BlockPos.containing(x, 0, z);
        if (!level.hasChunkAt(at)) return;
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
        if (level.getFluidState(at.atY(top - 1)).is(FluidTags.WATER)) {
            int deep = 1;
            while (deep < 6 && level.getFluidState(at.atY(top - 1 - deep)).is(FluidTags.WATER)) deep++;
            if (deep >= 2 && Math.abs(top - eye.y) < 24) add(level, Flock.Kind.FISH, 3 + r.nextInt(5), at.getX() + 0.5, top - 0.1, at.getZ() + 0.5, a, 1);
            return;
        }
        if (HomeAir.night(level.getDayTime()) || level.isRaining() || eye.y < top - 24) return;
        int solid = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        var ground = level.getBlockState(at.atY(solid - 1));
        if (r.nextInt(3) > 0 && Math.abs(solid - eye.y) < 16 && (ground.is(BlockTags.DIRT) || ground.is(BlockTags.SAND) || ground.is(BlockTags.SNOW)) && flat(level, at, solid))
            add(level, Flock.Kind.GROUND, 4 + r.nextInt(6), x, solid, z, a, 0.8);
        else { // from beyond, across the view
            double from = 100;
            Vec3 start = new Vec3(eye.x + Math.cos(a) * from, Math.max(eye.y, top) + 16 + r.nextInt(16), eye.z + Math.sin(a) * from);
            double to = Math.atan2(start.x - eye.x, eye.z - start.z) + (r.nextDouble() - 0.5) * 0.7;
            add(level, Flock.Kind.SKY, 5 + r.nextInt(8), start.x, start.y, start.z, to, 1.5);
        }
    }

    static int show(ClientLevel level, Entity me, boolean fish) {
        Vec3 way = Vec3.directionFromRotation(0, me.getYRot());
        for (int far = 3; far < 26 && ALL.size() < MOST; far += fish ? 2 : 4) {
            BlockPos at = BlockPos.containing(me.getX() + way.x * far, 0, me.getZ() + way.z * far);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
            boolean wet = level.getFluidState(at.atY(top - 1)).is(FluidTags.WATER);
            if (fish && wet) add(level, Flock.Kind.FISH, 6, at.getX(), top - 0.1, at.getZ(), 0, 1);
            if (!fish && !wet && far > 8 && flat(level, at, top)) add(level, Flock.Kind.GROUND, 7, at.getX(), top, at.getZ(), 0, 0.8);
        }
        if (!fish) add(level, Flock.Kind.SKY, 11, me.getX() + way.x * 26 - way.z * 14, me.getY() + 9, me.getZ() + way.z * 26 + way.x * 14, Math.toRadians(me.getYRot() + 90), 1.5);
        return ALL.size();
    }

    /** Whether the ground is near enough level for a few blocks round. */
    private static boolean flat(ClientLevel level, BlockPos at, int top) {
        for (int dx = -4; dx <= 4; dx += 2) for (int dz = -4; dz <= 4; dz += 2)
            if (Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + dx, at.getZ() + dz) - top) > 2) return false;
        return true;
    }

    static void add(ClientLevel level, Flock.Kind kind, int many, double x, double y, double z, double yaw, double size) {
        int[] c = BIRDS[Air.land(level.getBiome(BlockPos.containing(x, y, z))).ordinal()];
        Flock f = new Flock(kind, level.random.nextLong(), many, x, y, z, yaw);
        if (kind == Flock.Kind.GROUND) for (Flock.One o : f.all) o.oy = o.y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(o.x), Mth.floor(o.z));
        ALL.add(new Group(f, c[0], c[1], size));
    }

    /** Fish show through the water as dark shapes, so they are drawn on its surface once it is there: under it they could not be told from the deep. */
    static void shoals(MultiBufferSource.BufferSource buffers, Vec3 cam, float partial) {
        if (ALL.stream().noneMatch(g -> g.flock.kind == Flock.Kind.FISH)) return;
        RenderType type = RenderType.entityShadow(GroundTypes.plain());
        VertexConsumer vc = buffers.getBuffer(type);
        for (Group g : ALL) {
            if (g.flock.kind != Flock.Kind.FISH || cam.y < g.flock.y()) continue;
            for (Flock.One o : g.flock.all) {
                Pen p = new Pen(vc, Mth.lerp(partial, o.ox, o.x) - cam.x, o.y - cam.y, Mth.lerp(partial, o.oz, o.z) - cam.z, o.yaw, g.size, LightTexture.FULL_BRIGHT);
                double wag = Math.sin(o.flap + partial * 0.4) * 0.06;
                p.flat(-0.1, -0.2, 0.1, 0.22, 0, 0x5C06121C);
                p.flat(-0.05 + wag, -0.38, 0.05 + wag, -0.2, 0, 0x4806121C);
            }
        }
        buffers.endBatch(type);
    }

    /** From this far off a bird is a body and wings. */
    private static final double PLAIN = 40;

    static void draw(ClientLevel level, MultiBufferSource.BufferSource buffers, Vec3 cam, net.minecraft.client.renderer.culling.Frustum sees, float partial) {
        if (ALL.isEmpty()) return;
        RenderType type = RenderType.entityCutoutNoCull(GroundTypes.plain());
        VertexConsumer vc = buffers.getBuffer(type);
        for (Group g : ALL) {
            if (g.flock.kind == Flock.Kind.FISH) continue;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(g.flock.x(), g.flock.y() + 1, g.flock.z()));
            for (Flock.One o : g.flock.all) {
                if (!sees.isVisible(new net.minecraft.world.phys.AABB(o.x - 1, o.y - 1, o.z - 1, o.x + 1, o.y + 1, o.z + 1))) continue;
                bird(new Pen(vc, Mth.lerp(partial, o.ox, o.x) - cam.x, Mth.lerp(partial, o.oy, o.y) - cam.y, Mth.lerp(partial, o.oz, o.z) - cam.z, o.yaw, g.size, light), g, o, partial, cam.distanceToSqr(o.x, o.y, o.z) > PLAIN * PLAIN);
            }
        }
        buffers.endBatch(type);
    }

    private static void bird(Pen p, Group g, Flock.One o, float partial, boolean plain) {
        bird(p, g.back, g.belly, o, Math.sin(o.flap + partial * 0.6) * 0.26, plain);
    }

    /** @param up how high its wings are held */
    static void bird(Pen p, int backRgb, int bellyRgb, Flock.One o, double up, boolean plain) {
        int back = 0xFF000000 | backRgb, belly = 0xFF000000 | bellyRgb;
        double low = o.sits ? 0.08 : 0;
        p.box(-0.07, low, -0.16, 0.07, low + 0.13, 0.12, back, belly);
        if (!plain) {
            p.box(-0.05, low + 0.08, 0.1, 0.05, low + 0.19, 0.21, back, belly);
            p.box(-0.05, low + 0.07, -0.3, 0.05, low + 0.09, -0.16, back, back);
            p.box(-0.015, low + 0.11, 0.21, 0.015, low + 0.14, 0.27, 0xFFE0A030, 0xFFE0A030);
        }
        if (o.sits) {
            if (plain) return;
            p.box(-0.05, 0, -0.02, -0.03, low, 0, 0xFFE0A030, 0xFFE0A030);
            p.box(0.03, 0, -0.02, 0.05, low, 0, 0xFFE0A030, 0xFFE0A030);
            return;
        }
        for (int s = -1; s <= 1; s += 2) {
            p.quad(s * 0.07, 0.11, -0.12, s * 0.07, 0.11, 0.1, s * 0.27, 0.11 + up * 0.6, 0.09, s * 0.27, 0.11 + up * 0.6, -0.11, back);
            p.quad(s * 0.27, 0.11 + up * 0.6, -0.11, s * 0.27, 0.11 + up * 0.6, 0.09, s * 0.46, 0.11 + up * 0.8, 0.02, s * 0.46, 0.11 + up * 0.8, -0.12, back);
        }
    }

    /** Draws in an animal's own space: x to its left, y up, z ahead. */
    record Pen(VertexConsumer vc, double x, double y, double z, double sin, double cos, double size, int light) {
        Pen(VertexConsumer vc, double x, double y, double z, double yaw, double size, int light) { this(vc, x, y, z, Math.sin(yaw), Math.cos(yaw), size, light); }

        private void at(double px, double py, double pz, int argb, float ny) {
            vc.addVertex((float) (x + (px * cos - pz * sin) * size), (float) (y + py * size), (float) (z + (px * sin + pz * cos) * size)).setColor(argb).setUv(0.5f, 0.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ny == 0 ? 1 : 0, ny, 0);
        }

        void quad(double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, double dx, double dy, double dz, int argb) {
            at(ax, ay, az, argb, 1);
            at(bx, by, bz, argb, 1);
            at(cx, cy, cz, argb, 1);
            at(dx, dy, dz, argb, 1);
        }

        void flat(double x0, double z0, double x1, double z1, double h, int argb) { quad(x0, h, z0, x0, h, z1, x1, h, z1, x1, h, z0, argb); }

        void box(double x0, double y0, double z0, double x1, double y1, double z1, int top, int side) {
            flat(x0, z0, x1, z1, y1, top);
            flat(x0, z0, x1, z1, y0, side);
            double[][] round = {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}, {x0, z0}};
            for (int i = 0; i < 4; i++) {
                double[] a = round[i], b = round[i + 1];
                double mid = (y0 + y1) / 2;
                for (int half = 0; half < 2; half++) {
                    double lo = half == 0 ? y0 : mid, hi = half == 0 ? mid : y1;
                    int c = half == 0 ? side : top;
                    at(a[0], lo, a[1], c, 0);
                    at(a[0], hi, a[1], c, 0);
                    at(b[0], hi, b[1], c, 0);
                    at(b[0], lo, b[1], c, 0);
                }
            }
        }
    }
}
