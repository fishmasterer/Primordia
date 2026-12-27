package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.moment.Sleep;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.SleepClient.Show;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** The sleeper's sky: night comes on, its stars are drawn out into circles, and a pale winter day passes. Only on their screen. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SleepSky {
    private SleepSky() {}

    public static final Vec3 PALE = new Vec3(0.80, 0.86, 0.95), NIGHT = new Vec3(0.055, 0.075, 0.21);
    private static final float[][] TINTS = {{0.80f, 0.86f, 1}, {1, 0.90f, 0.80f}, {0.72f, 0.76f, 1}, {1, 1, 1}};
    private static final int STARS = 760;

    /** The film second of the local player's own sleep, or -1 when it isn't on their screen. */
    private static double film(float partial) {
        Show s = SleepClient.mine();
        return s == null || !SleepMoment.shown() ? -1 : s.film(partial);
    }

    /** The time of day to draw, for a world at {@code real}. */
    public static long hour(long real) {
        double t = film(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        if (t < 0) return real;
        double h = Sleep.hour(t, real);
        return Double.isNaN(h) ? real : (long) h;
    }

    /** How much of the game's own still stars is left. */
    public static float stars(float partial) {
        double t = film(partial);
        return t < 0 ? 1 : (float) (1 - Sleep.trails(t));
    }

    /** How pale the sky is, 0 to 1. */
    public static float pale(float partial) {
        double t = film(partial);
        return t < 0 ? 0 : (float) Sleep.winter(t);
    }

    /** How far the night is lit, 0 to 1. */
    public static float starlight(float partial) {
        double t = film(partial);
        return t < 0 ? 0 : (float) Sleep.starlight(t);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fogColour(ViewportEvent.ComputeFogColor e) {
        float k = pale((float) e.getPartialTick()), night = starlight((float) e.getPartialTick());
        if (night > 0) {
            e.setRed(Mth.lerp(night, e.getRed(), Math.max(e.getRed(), 0.19f)));
            e.setGreen(Mth.lerp(night, e.getGreen(), Math.max(e.getGreen(), 0.20f)));
            e.setBlue(Mth.lerp(night, e.getBlue(), Math.max(e.getBlue(), 0.36f)));
        }
        if (k <= 0) return;
        e.setRed(Mth.lerp(k, e.getRed(), 0.86f));
        e.setGreen(Mth.lerp(k, e.getGreen(), 0.90f));
        e.setBlue(Mth.lerp(k, e.getBlue(), 0.95f));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fog(ViewportEvent.RenderFog e) {
        float k = pale((float) e.getPartialTick());
        if (k <= 0) return;
        e.setNearPlaneDistance(Mth.lerp(k, e.getNearPlaneDistance(), Math.min(e.getNearPlaneDistance(), 14)));
        e.setFarPlaneDistance(Mth.lerp(k, e.getFarPlaneDistance(), Math.min(e.getFarPlaneDistance(), 150)));
        e.setCanceled(true);
    }

    /** The circles: every star drags a line of light round one point ahead, a little to the right. */
    @SubscribeEvent
    public static void circles(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double t = film(pt), k = Sleep.trails(t);
        if (t < 0 || k < 0.01) return;
        Show s = SleepClient.mine();
        // Up in the picture's right half, clear of the hills.
        var camera = e.getCamera();
        Vec3 pole = new Vec3(camera.getLookVector()).add(new Vec3(camera.getLeftVector()).scale(-0.36)).add(new Vec3(camera.getUpVector()).scale(0.27)).normalize(), u = pole.cross(new Vec3(0, 1, 0)).normalize(), v = u.cross(pole);
        double gone = Sleep.wheeled(t), tail = Math.min(gone, 0.8);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.dragonRays());
        for (int i = 0; i < STARS; i++) {
            double off = 0.02 + 1.5 * Math.pow(OpeningArt.random(i, 11), 0.75), a0 = OpeningArt.random(i, 13) * Math.PI * 2 + gone;
            double len = tail * (0.6 + 0.4 * OpeningArt.random(i, 14)), half = 0.0022 + 0.0042 * OpeningArt.random(i, 15);
            float[] c = TINTS[i & 3];
            float bright = (float) (k * (0.4 + 0.6 * OpeningArt.random(i, 16)));
            int n = Math.max(1, (int) Math.ceil(len / 0.07));
            for (int j = 0; j < n; j++) {
                double a = a0 - len * j / n, b = a0 - len * (j + 1) / n;
                float ka = bright * (1 - 0.8f * j / n), kb = bright * (1 - 0.8f * (j + 1) / n);
                Vec3 p0 = on(pole, u, v, off - half, a), p1 = on(pole, u, v, off + half, a), p2 = on(pole, u, v, off + half, b), p3 = on(pole, u, v, off - half, b);
                if (p0.y < -0.05 && p2.y < -0.05) continue;
                OpeningArt.quad(out, c, (float) p0.x, (float) p0.y, (float) p0.z, ka, (float) p1.x, (float) p1.y, (float) p1.z, ka,
                        (float) p2.x, (float) p2.y, (float) p2.z, kb, (float) p3.x, (float) p3.y, (float) p3.z, kb);
            }
        }
        OpeningArt.endOnSky(buffers, e);
    }

    private static Vec3 on(Vec3 pole, Vec3 u, Vec3 v, double off, double a) {
        double c = Math.cos(off) * 100, r = Math.sin(off) * 100;
        return pole.scale(c).add(u.scale(r * Math.cos(a))).add(v.scale(r * Math.sin(a)));
    }
}
