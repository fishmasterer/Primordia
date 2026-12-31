package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.moment.SquareShow;
import dev.primordia.core.moment.SquareShow.Kind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.SquarePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws a town's square at a street party, a protest and a riot, and the dawn that pays for one ({@link SquareShow}). No block is placed and
 * nothing burns, so nothing is left behind.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SquareScene {
    private SquareScene() {}

    /** Ticks without word from the server after which it is over, and how far off it is still drawn. */
    private static final int SILENT = 260;
    private static final double SEEN = 96;
    private static final int LIT = 0xF000F0, ROPE = 0x4A3524, POST = 0x7A5A38, BOARD = 0xF2E6C8, INK = 0xB03A2A;
    /** None of them the light of a way to win a city. */
    private static final int[] FLAGS = {0xF2A23A, 0xE86A9A, 0xF7E36B, 0x36B3A6, 0xF4EDE0, 0x9A62C8};

    private static final class Show {
        final ClientLevel level;
        final BlockPos hall;
        final Kind kind;
        final long from;
        long heard, ended = -1;

        Show(ClientLevel level, BlockPos hall, Kind kind) {
            this.level = level;
            this.hall = hall;
            this.kind = kind;
            from = heard = level.getGameTime();
        }

        double since(float pt) { return (level.getGameTime() - from + pt) / 20; }

        double ended(float pt) { return ended < 0 ? -1 : (level.getGameTime() - ended + pt) / 20; }

        void end() { if (ended < 0) ended = level.getGameTime(); }

        boolean over() { return kind.brief() ? since(0) > kind.seconds() : SquareShow.over(SquareShow.STRINGS * SquareShow.LANTERNS, ended(0)); }
    }

    private static final List<Show> shows = new ArrayList<>();

    /** The server says what goes on round this Hall. */
    public static void told(SquarePayload m) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Kind kind = Kind.of(m.kind());
        boolean on = false;
        for (Show s : shows) if (s.hall.equals(m.hall()) && s.level == level && s.ended < 0 && s.kind.brief() == kind.brief()) {
            if (s.kind == kind) {
                s.heard = level.getGameTime();
                on = true;
            } else s.end();
        }
        if (!on && kind != Kind.NONE) shows.add(new Show(level, m.hall(), kind));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (shows.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        shows.removeIf(s -> s.level != mc.level || s.over());
        if (mc.isPaused() || mc.player == null) return;
        for (Show s : shows) {
            if (!s.kind.brief() && s.level.getGameTime() - s.heard > SILENT) s.end();
            if (s.ended < 0 && mc.player.blockPosition().closerThan(s.hall, 48)) bits(s, mc);
        }
    }

    /** Sparks and smoke of the barrels, and scraps of paper and notes over a party. */
    private static void bits(Show s, Minecraft mc) {
        ParticleStatus how = mc.options.particles().get();
        RandomSource r = s.level.random;
        if (how == ParticleStatus.MINIMAL && r.nextInt(3) > 0) return;
        Vec3 hall = Vec3.atBottomCenterOf(s.hall);
        if (s.kind == Kind.RIOT) for (Vec3 at : round(s, SquareShow.FIRES, SquareShow.FIRES_FAR, 0.5)) {
            if (r.nextInt(2) == 0) s.level.addParticle(ParticleTypes.FLAME, at.x + (r.nextDouble() - 0.5) * 0.7, at.y + 1, at.z + (r.nextDouble() - 0.5) * 0.7, 0, 0.03 + r.nextDouble() * 0.03, 0);
            if (r.nextInt(5) == 0) s.level.addParticle(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.3, at.z, 0, 0.06, 0);
            if (r.nextInt(16) == 0) s.level.addParticle(ParticleTypes.LAVA, at.x, at.y + 1, at.z, 0, 0, 0);
        }
        if (s.kind == Kind.PARTY && r.nextInt(3) == 0) {
            double a = r.nextDouble() * Math.PI * 2, d = 2 + r.nextDouble() * 7;
            s.level.addParticle(r.nextInt(3) == 0 ? ParticleTypes.NOTE : ParticleTypes.CHERRY_LEAVES, hall.x + Math.cos(a) * d, hall.y + 3 + r.nextDouble() * 2, hall.z + Math.sin(a) * d, r.nextDouble(), 0, 0);
        }
    }

    // ---- where things stand ------------------------------------------------------------------------------------------

    /** The top of whatever is there, within reach of the Hall's own ground. */
    private static double top(Show s, double x, double z) {
        return Math.clamp(s.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)), s.hall.getY() - 4, s.hall.getY() + 12);
    }

    /** Spots on open ground round the Hall. One where a house stands is left out. */
    private static List<Vec3> round(Show s, int n, double far, double turn) {
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = SquareShow.way(i, n, turn), x = s.hall.getX() + 0.5 + Math.cos(a) * far, z = s.hall.getZ() + 0.5 + Math.sin(a) * far, y = top(s, x, z);
            if (Math.abs(y - s.hall.getY()) <= 2.5) out.add(new Vec3(x, y, z));
        }
        return out;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (shows.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = e.getPoseStack();
        boolean any = false;
        for (Show s : shows) {
            if (s.level != mc.level || cam.distanceTo(Vec3.atCenterOf(s.hall)) > SEEN) continue;
            any = true;
            pose.pushPose();
            pose.translate(-cam.x, -cam.y, -cam.z);
            switch (s.kind) {
                case PARTY -> party(s, pose, buffers, pt);
                case PROTEST -> signs(s, pose, buffers, pt);
                case RIOT -> {
                    signs(s, pose, buffers, pt);
                    fires(s, pose, buffers, pt);
                }
                case COINS -> coins(s, pose, buffers, pt);
                case CHEST -> chest(s, pose, buffers, pt);
                case NONE -> {}
            }
            pose.popPose();
        }
        if (any) buffers.endBatch();
    }

    /** A colour as bright as the place is, or in its own light. */
    private static int lit(Show s, int rgb, double least) {
        double k = Math.max(least, Math.max(s.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, s.hall.above(3)) / 15.0,
                s.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, s.hall.above(12)) / 15.0 * Math.clamp(1.1 - s.level.getSkyDarken() / 12.0, 0.2, 1)));
        return 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
    }

    private static void party(Show s, PoseStack pose, MultiBufferSource buffers, float pt) {
        double x = s.hall.getX() + 0.5, z = s.hall.getZ() + 0.5, base = top(s, x, z), high = Math.max(base + 2.5, s.hall.getY() + 7), since = s.since(pt), ended = s.ended(pt);
        List<double[]> ends = new ArrayList<>();
        for (int i = 0; i < SquareShow.STRINGS; i++) {
            double a = SquareShow.way(i, SquareShow.STRINGS, 0.5), ex = x + Math.cos(a) * SquareShow.FAR, ez = z + Math.sin(a) * SquareShow.FAR, ground = top(s, ex, ez);
            ends.add(new double[]{ex, Math.max(ground + 0.3, s.hall.getY() + 3.8), ez, ground});
        }
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        double all = s.ended < 0 || !SquareShow.over(SquareShow.STRINGS * SquareShow.LANTERNS - 2, ended) ? 1 : 0;
        int rope = lit(s, ROPE, 0.25), post = lit(s, POST, 0.3);
        if (all > 0) {
            post(quads, pose, x, base, z, high, 0.09, post);
            for (double[] to : ends) if (to[3] < to[1] - 0.5) post(quads, pose, to[0], to[3], to[2], to[1], 0.06, post); // no house to hang it from
        }
        for (int i = 0; i < ends.size(); i++) {
            double[] to = ends.get(i);
            Vec3 from = new Vec3(x, high - 0.1, z), end = new Vec3(to[0], to[1], to[2]);
            int steps = 16;
            for (int n = 0; all > 0 && n < steps; n++) rope(quads, pose, on(from, end, n / (double) steps), on(from, end, (n + 1) / (double) steps), rope);
            for (int n = 0; n < SquareShow.FLAGS; n++) {
                double up = SquareShow.up(i * SquareShow.LANTERNS + n / 3, since, ended);
                if (up > 0) flag(quads, pose, on(from, end, (n + 0.6) / SquareShow.FLAGS), end.subtract(from), 0.42 * up, Math.sin(since * 3 + n * 1.3 + i) * 0.25, lit(s, FLAGS[(i * 5 + n) % FLAGS.length], 0.45));
            }
        }
        for (int i = 0; i < ends.size(); i++) for (int n = 0; n < SquareShow.LANTERNS; n++) {
            double up = SquareShow.up(i * SquareShow.LANTERNS + n, since, ended);
            if (up <= 0) continue;
            double[] to = ends.get(i);
            Vec3 at = on(new Vec3(x, high - 0.1, z), new Vec3(to[0], to[1], to[2]), (n + 0.9) / (SquareShow.LANTERNS + 0.4));
            block(pose, buffers, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true), at.add(0, -0.95 * up, 0), 0.95 * up, 0, 0, LIT);
        }
        // The cake stands by the Hall, where the first open spot is.
        List<Vec3> open = round(s, 8, 4.5, 0.25);
        double up = SquareShow.up(0, since, ended);
        if (open.isEmpty() || up <= 0) return;
        Vec3 at = open.getFirst();
        int light = LevelRenderer.getLightColor(s.level, BlockPos.containing(at.x, at.y + 0.5, at.z));
        BlockState cake = Blocks.CAKE.defaultBlockState();
        for (int n = 0; n < 3; n++) block(pose, buffers, cake, at.add(0, (n == 0 ? 0 : n == 1 ? 0.95 : 1.6) * up, 0), (n == 0 ? 1.9 : n == 1 ? 1.3 : 0.75) * up, 0, 0, light);
    }

    /** A spot on a string: straight between its ends, less what it hangs through. */
    private static Vec3 on(Vec3 a, Vec3 b, double u) { return a.lerp(b, u).add(0, -0.9 * SquareShow.sag(u), 0); }

    /** Signs planted in the ground, facing out. They fall one after another once they have been heard. */
    private static void signs(Show s, PoseStack pose, MultiBufferSource buffers, float pt) {
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        int i = 0;
        for (Vec3 at : round(s, SquareShow.SIGNS, SquareShow.SIGNS_FAR, 0)) {
            double up = SquareShow.up(i * 4, s.since(pt), s.ended(pt));
            i++;
            if (up <= 0) continue;
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(at.x - s.hall.getX() - 0.5, at.z - s.hall.getZ() - 0.5)));
            pose.mulPose(Axis.XP.rotationDegrees((float) (90 * (1 - up))));
            pose.mulPose(Axis.ZP.rotationDegrees(i % 2 == 0 ? 6 : -8));
            post(quads, pose, 0, 0, 0, 1.6, 0.05, lit(s, POST, 0.3));
            for (int side = -1; side <= 1; side += 2) {
                board(quads, pose, -0.5, 1.15, 0.5, 1.85, side * 0.07, lit(s, BOARD, 0.35));
                board(quads, pose, -0.06, 1.42, 0.06, 1.77, side * 0.08, lit(s, INK, 0.4));
                board(quads, pose, -0.06, 1.24, 0.06, 1.35, side * 0.08, lit(s, INK, 0.4));
            }
            pose.popPose();
        }
    }

    /** Barrels in heaps, with fire on them that burns nothing. */
    private static void fires(Show s, PoseStack pose, MultiBufferSource buffers, float pt) {
        int i = 0;
        for (Vec3 at : round(s, SquareShow.FIRES, SquareShow.FIRES_FAR, 0.5)) {
            double up = SquareShow.up(i * 4, s.since(pt), s.ended(pt));
            float turn = i++ * 73;
            if (up <= 0) continue;
            BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP);
            block(pose, buffers, barrel, at, 0.8 * up, turn, 0, LIT);
            block(pose, buffers, barrel, at.add(0.75, 0, 0.3), 0.7 * up, turn + 40, 78, LIT);
            block(pose, buffers, Blocks.FIRE.defaultBlockState(), at.add(0, 0.75 * up, 0), 0.9 * up, turn, 0, LIT);
        }
    }

    private static void coins(Show s, PoseStack pose, MultiBufferSource buffers, float pt) {
        double t = s.since(pt), x = s.hall.getX() + 0.5, z = s.hall.getZ() + 0.5;
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        for (int i = 0; i < SquareShow.COINS; i++) {
            double[] c = SquareShow.coin(i, t);
            if (c[2] <= 0) continue;
            double a = i * 2.39996, cx = x + Math.cos(a) * c[0], cz = z + Math.sin(a) * c[0], r = 0.16 * c[2];
            pose.pushPose();
            pose.translate(cx, Math.min(top(s, cx, cz), s.hall.getY() + 1.5) + 0.2 + c[1], cz);
            pose.mulPose(Axis.YP.rotation((float) (t * 9 + i)));
            for (int side = -1; side <= 1; side += 2) {
                board(quads, pose, -r, -r * 0.6, r, r * 0.6, side * 0.03, 0xFFF0C040);
                board(quads, pose, -r * 0.6, -r, r * 0.6, r, side * 0.03, 0xFFF0C040);
                board(quads, pose, -r * 0.3, -r * 0.5, r * 0.3, r * 0.5, side * 0.035, 0xFFFFE890);
            }
            pose.popPose();
        }
    }

    /** A chest has no block model, so it is a barrel with bands across it and a lock. */
    private static void chest(Show s, PoseStack pose, MultiBufferSource buffers, float pt) {
        List<Vec3> open = round(s, 8, 3.2, 0.25);
        double t = s.since(pt), up = Math.min(1, t / 0.4) * Math.min(1, Math.max(0, Kind.CHEST.seconds() - t) / 0.4);
        if (open.isEmpty() || up <= 0) return;
        Vec3 at = open.getFirst();
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(at.x - s.hall.getX() - 0.5, at.z - s.hall.getZ() - 0.5)));
        pose.scale((float) up, (float) up, (float) up);
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        box(quads, pose, -0.45, 0, -0.3, 0.45, 0.6, 0.3, lit(s, POST, 0.3));
        for (double x : new double[]{-0.3, 0.3}) box(quads, pose, x - 0.05, -0.01, -0.32, x + 0.05, 0.62, 0.32, lit(s, 0x3A3A40, 0.3));
        box(quads, pose, -0.1, 0.28, 0.28, 0.1, 0.5, 0.36, lit(s, 0xE0B84A, 0.5));
        pose.popPose();
    }

    // ---- shapes ------------------------------------------------------------------------------------------------------

    /** A block with the middle of its foot there, turned and tipped, as large as asked. */
    private static void block(PoseStack pose, MultiBufferSource buffers, BlockState state, Vec3 at, double size, float turn, float tip, int light) {
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        if (tip != 0) {
            pose.translate(0, size / 2, 0);
            pose.mulPose(Axis.XP.rotationDegrees(tip));
            pose.translate(0, -size / 2, 0);
        }
        pose.scale((float) size, (float) size, (float) size);
        pose.translate(-0.5, 0, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }

    private static void corner(VertexConsumer to, PoseStack pose, double x, double y, double z, int argb) {
        to.addVertex(pose.last(), (float) x, (float) y, (float) z).setColor(argb);
    }

    private static int shade(int argb, double k) {
        return argb & 0xFF000000 | (int) ((argb >> 16 & 255) * k) << 16 | (int) ((argb >> 8 & 255) * k) << 8 | (int) ((argb & 255) * k);
    }

    private static void box(VertexConsumer to, PoseStack pose, double x0, double y0, double z0, double x1, double y1, double z1, int argb) {
        int side = shade(argb, 0.8), end = shade(argb, 0.65);
        for (double z : new double[]{z0, z1}) board(to, pose, x0, y0, x1, y1, z, side);
        for (double x : new double[]{x0, x1}) {
            corner(to, pose, x, y0, z0, end);
            corner(to, pose, x, y0, z1, end);
            corner(to, pose, x, y1, z1, end);
            corner(to, pose, x, y1, z0, end);
        }
        corner(to, pose, x0, y1, z0, argb);
        corner(to, pose, x0, y1, z1, argb);
        corner(to, pose, x1, y1, z1, argb);
        corner(to, pose, x1, y1, z0, argb);
    }

    private static void post(VertexConsumer to, PoseStack pose, double x, double y, double z, double high, double r, int argb) {
        box(to, pose, x - r, y, z - r, x + r, high, z + r, argb);
    }

    /** An upright board across the way it faces. */
    private static void board(VertexConsumer to, PoseStack pose, double x0, double y0, double x1, double y1, double z, int argb) {
        corner(to, pose, x0, y0, z, argb);
        corner(to, pose, x1, y0, z, argb);
        corner(to, pose, x1, y1, z, argb);
        corner(to, pose, x0, y1, z, argb);
    }

    private static void rope(VertexConsumer to, PoseStack pose, Vec3 a, Vec3 b, int argb) {
        corner(to, pose, a.x, a.y, a.z, argb);
        corner(to, pose, b.x, b.y, b.z, argb);
        corner(to, pose, b.x, b.y + 0.05, b.z, argb);
        corner(to, pose, a.x, a.y + 0.05, a.z, argb);
    }

    /** A pointed flag under a string, that swings a little. */
    private static void flag(VertexConsumer to, PoseStack pose, Vec3 at, Vec3 along, double size, double swing, int argb) {
        double l = Math.max(0.001, Math.hypot(along.x, along.z)), x = along.x / l * size / 2, z = along.z / l * size / 2, sx = -z * swing * 2, sz = x * swing * 2;
        corner(to, pose, at.x - x, at.y, at.z - z, argb);
        corner(to, pose, at.x + x, at.y, at.z + z, argb);
        corner(to, pose, at.x + sx + x * 0.1, at.y - size, at.z + sz + z * 0.1, argb);
        corner(to, pose, at.x + sx - x * 0.1, at.y - size, at.z + sz - z * 0.1, argb);
    }
}
