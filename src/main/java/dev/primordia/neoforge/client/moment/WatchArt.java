package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Watch;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ground.PackSky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws the ship that watches ({@link WatchClient}): its hull and star with the sky, so that hills and clouds pass before it and the game's own fog doesn't
 * hide it, and its light and shadow on the land.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WatchArt {
    private WatchArt() {}

    private static final float[] WARM = {1, 0.86f, 0.62f}, LIGHT = {1, 0.72f, 0.42f};
    /** How far off its star is drawn: light further off than the game's fog isn't drawn at all. */
    private static final double STAR = 60;
    private static final double[] AMBER = {1, 0.58, 0.20};

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        boolean sky = e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY;
        if (!sky && e.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Watch.Stand s = WatchClient.stand(pt);
        ClientLevel level = Minecraft.getInstance().level;
        if (s == null || level == null) return;
        if (!sky) land(e, level, s, pt);
        else if (PackSky.on()) PackSky.paint(PackSky.Over.SKY, () -> ship(e, level, s, pt));
        else ship(e, level, s, pt);
    }

    private static void ship(RenderLevelStageEvent e, ClientLevel level, Watch.Stand s, float pt) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition(), d = WatchClient.at(pt).subtract(cam);
        double far = d.length(), most = mc.gameRenderer.getDepthFar() * 0.85, near = Math.min(1, most / far);
        d = d.scale(near);
        double t = (level.getGameTime() + pt) / 20.0, answer = WatchClient.answer(pt), sway = Math.sin(t * 0.8) * 0.25 * near;
        Place place = new Place(0, 0, 0, -Math.sin(WatchClient.turn(pt)), 0, -Math.cos(WatchClient.turn(pt)), 0);
        var buffers = mc.renderBuffers().bufferSource();

        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().set(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        float[] fog = RenderSystem.getShaderFogColor().clone();
        // The air between takes its colours: the horizon's low down, the sky's own higher up.
        Vec3 high = level.getSkyColor(cam, pt);
        double up = Ease.soft(0.1, 0.6, d.y / d.length());
        RenderSystem.setShaderFogStart(-2);
        RenderSystem.setShaderFogEnd(-1);
        RenderSystem.setShaderFogColor((float) Mth.lerp(up, fog[0], high.x), (float) Mth.lerp(up, fog[1], high.y), (float) Mth.lerp(up, fog[2], high.z), (float) Watch.haze(far));
        Lighting.setupLevel();
        double reveal = Math.max(s.reveal(), 1.15 * answer);
        Opening.Ship hull = new Opening.Ship(cam.x + d.x, cam.y + d.y + sway, cam.z + d.z, 0, 0, 0.02 * Math.sin(t * 0.5), reveal, 0.9 + 0.5 * answer, s.beam(), 1.25 * s.beam(), AMBER);
        OpeningArt.skin(buffers, cam, place, hull, (float) near);
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
        RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], fog[3]);
        OpeningArt.door(buffers, cam, place, hull, (float) near); // light isn't lost in the air as paint is
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();

        double dark = level.getStarBrightness(pt) * 2, star = Watch.star(s, dark) * (1 - 0.8 * level.getRainLevel(pt)), shine = Math.min(1, star + answer * 0.8);
        if (shine < 0.02) return;
        VertexConsumer v = buffers.getBuffer(RenderType.dragonRays());
        Vec3 at = d.scale(Math.min(0.97, STAR / d.length()));
        double size = at.length() * (0.011 + 0.008 * dark + 0.016 * answer);
        OpeningArt.glint(v, e.getCamera(), at, (float) size, WARM, (float) shine);
        cross(v, e.getCamera(), at, (float) (size * (1.6 + 0.3 * Math.sin(t * 2.3))), (float) (shine * (0.35 + 0.65 * Math.min(1, dark + answer))));
        OpeningArt.endOnSky(buffers, e);
    }

    /** Four thin rays, which no other star has. */
    private static void cross(VertexConsumer v, net.minecraft.client.Camera camera, Vec3 at, float size, float k) {
        var l = camera.getLeftVector();
        var u = camera.getUpVector();
        float x = (float) at.x, y = (float) at.y, z = (float) at.z, thin = size * 0.07f;
        for (int i = 0; i < 4; i++) {
            float a = i % 2 == 0 ? (i == 0 ? size : -size) : 0, b = i % 2 == 1 ? (i == 1 ? size * 1.5f : -size * 1.5f) : 0, ta = i % 2 == 0 ? 0 : thin, tb = i % 2 == 0 ? thin : 0;
            float[][] p = {{ta, tb}, {a, b}, {-ta, -tb}};
            for (int n : new int[]{0, 1, 2, 2, 1, 0})
                v.addVertex(x + l.x * p[n][0] + u.x * p[n][1], y + l.y * p[n][0] + u.y * p[n][1], z + l.z * p[n][0] + u.z * p[n][1]).setColor(WARM[0], WARM[1], WARM[2], n == 1 ? 0 : k);
        }
    }

    // ---- on the land --------------------------------------------------------------------------------------------------

    private static void land(RenderLevelStageEvent e, ClientLevel level, Watch.Stand s, float pt) {
        Vec3 cam = e.getCamera().getPosition();
        BlockPos spot = WatchClient.spot();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        double t = (level.getGameTime() + pt) / 20.0;
        if (s.beam() > 0.01) {
            float x = (float) (spot.getX() + 0.5 - cam.x), y = (float) (spot.getY() - cam.y), z = (float) (spot.getZ() + 0.5 - cam.z), top = (float) (s.up() - Opening.KEEL);
            VertexConsumer v = buffers.getBuffer(RenderType.dragonRays());
            double k = s.beam() * (1 + 0.5 * WatchClient.answer(pt)), inside = Ease.soft(2, 5, Math.hypot(x, z)); // stood in, it is a glow and not a wall
            OpeningArt.column(v, x, y, z, top, 2.5f, 2.9f, LIGHT, (float) (k * Mth.lerp(inside, 0.14, 0.5)), t);
            OpeningArt.column(v, x, y, z, top, 1.3f, 1.6f, LIGHT, (float) (k * Mth.lerp(inside, 0.08, 0.38)), t + 7);
            int r = (int) Math.ceil(Watch.LIGHT);
            ground(level, spot.getX(), spot.getZ(), r, spot.getY(), cam, (px, pz) -> Watch.pool(Math.hypot(px - spot.getX() - 0.5, pz - spot.getZ() - 0.5)) * 0.42 * k,
                    (q, a) -> OpeningArt.quad(v, LIGHT, q[0], q[1], q[2], a[0], q[3], q[4], q[5], a[1], q[6], q[7], q[8], a[2], q[9], q[10], q[11], a[3]));
            buffers.endBatch(RenderType.dragonRays());
        }
        double[] shade = Watch.shadow(level.getDayTime(), s);
        double clear = shade[1] * (1 - level.getRainLevel(pt));
        Vec3 over = WatchClient.at(pt);
        double mx = over.x + shade[0], mz = over.z;
        if (clear < 0.01 || Math.hypot(mx - cam.x, mz - cam.z) > 160) return;
        double turn = WatchClient.turn(pt), fx = -Math.sin(turn), fz = -Math.cos(turn);
        VertexConsumer v = buffers.getBuffer(RenderType.debugQuads());
        ground(level, Mth.floor(mx), Mth.floor(mz), (int) Watch.SHADOW_LONG, spot.getY(), cam, (px, pz) -> {
            double dx = px - mx, dz = pz - mz;
            return clear * Watch.shade(dx * fx + dz * fz, dx * fz - dz * fx);
        }, (q, a) -> {
            for (int i = 0; i < 4; i++) v.addVertex(q[i * 3], q[i * 3 + 1], q[i * 3 + 2]).setColor(0.03f, 0.04f, 0.10f, a[i]);
        });
        buffers.endBatch(RenderType.debugQuads());
    }

    private interface Strength { double at(double x, double z); }

    private interface Quad { void draw(float[] corners, float[] strengths); }

    /** Lays something on the top of every column within reach, whatever shape the land has. */
    private static void ground(ClientLevel level, int cx, int cz, int r, int about, Vec3 cam, Strength k, Quad to) {
        int[][] way = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            float[] q = new float[12], a = new float[4];
            float most = 0;
            for (int i = 0; i < 4; i++) most = Math.max(most, a[i] = (float) k.at(x + way[i][0], z + way[i][1]));
            if (most < 0.01f) continue;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (Math.abs(top - about) > 48) continue;
            for (int i = 0; i < 4; i++) {
                q[i * 3] = (float) (x + way[i][0] - cam.x);
                q[i * 3 + 1] = (float) (top + 0.04 - cam.y);
                q[i * 3 + 2] = (float) (z + way[i][1] - cam.z);
            }
            to.draw(q, a);
        }
    }
}
