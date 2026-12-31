package dev.primordia.neoforge.client.moment;

import dev.primordia.core.civ.SkyfallRules;
import dev.primordia.core.moment.Ease;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.network.FallingStarPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** The star a town is given at the end of its Civilization stage crosses the whole sky before it falls. The player keeps the controls: its sound sets out a second before it, for whoever looks the other way. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class FallingStar {
    private FallingStar() {}

    /** Seconds from the sound to the star, that it takes across, and that its light stays on the horizon once it has landed. */
    private static final double HEARD = 1, CROSSES = 3, GLOWS = 2.5;
    private static final double LANDS = (SkyfallRules.CROSS_TICKS + SkyfallRules.FALL_TICKS) / 20.0;
    /** How far off it is drawn. */
    private static final double FAR = 140;

    private static FallingStarPayload star;
    private static ClientLevel level;
    private static long from;
    /** Second, from the star's own start, that the lamps began to sink. */
    private static double began;

    public static void told(FallingStarPayload m) {
        ClientLevel now = Minecraft.getInstance().level;
        boolean waited = star != null && level == now && star.over().equals(m.over());
        level = now;
        if (!waited || m.in() > 0) began = -m.in() / 20.0;
        star = level == null ? null : m;
        from = level == null ? 0 : level.getGameTime() + m.in();
    }

    /** The lamps near the Spire burn low while the town waits, and come up again once the star is down. */
    @SubscribeEvent
    public static void dim(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (star == null || mc.level != level || mc.player == null || mc.isPaused()) return;
        double t = (level.getGameTime() - from) / 20.0, far = Math.sqrt(mc.player.blockPosition().distSqr(star.over()));
        double k = Ease.soft(began, began + 3, t) * (1 - Ease.soft(LANDS, LANDS + GLOWS, t)) * (1 - Ease.soft(96, 160, far));
        // A lamp's light is this and one and a half times its brightness (LightTexture), and the game lets it drift back by itself.
        if (k > 0) mc.gameRenderer.lightTexture().blockLightRedFlicker = (float) (-1.5 * SkyfallRules.DIM * k);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (star == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        double t = level == null ? 99 : (level.getGameTime() - from + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20;
        if (level != Minecraft.getInstance().level || t > LANDS + GLOWS) {
            star = null;
            level = null;
            return;
        }
        if (t < HEARD) return;
        Vec3 cam = e.getCamera().getPosition(), lands = Vec3.atCenterOf(star.lands()).subtract(cam), way = Vec3.atCenterOf(star.over()).subtract(Vec3.atCenterOf(star.lands())).multiply(1, 0, 1).normalize();
        // Sixty degrees up behind the Spire at first, and at the end where it will land.
        Vec3 high = way.scale(0.5).add(0, 0.866, 0), low = lands.normalize();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        boolean few = Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL;
        double u = (t - HEARD) / CROSSES, gone = 1 - Ease.soft(1, 1.25, u);
        if (gone > 0.01) GrantLight.night(buffers, 0xBFD8FF, 0.07 * Ease.soft(0, 0.3, u) * gone); // the land is lit as it passes
        GrantLight.begin(buffers, e.getCamera());
        if (gone > 0.01) {
            int n = few ? 90 : 260;
            for (int i = n - 1; i >= 0; i--) {
                double v = u - 0.42 * i / n, k = 1 - (double) i / n;
                if (v < 0 || v > 1) continue;
                double shake = 1.6 * i / n;
                Vec3 p = place(high, low, v).add(shake * Math.sin(i * 12.9), shake * Math.sin(i * 7.3), shake * Math.sin(i * 4.1));
                GrantLight.spark(p, 0.4 + 1.8 * k * k, GrantLight.mix(0x5A9AFF, 0xFFFFFF, k), 0x6FA8FF, gone * k);
            }
            Vec3 head = place(high, low, Math.min(1, u));
            GrantLight.glow(head, 12, 0x9CC4FF, 0.5 * gone);
            GrantLight.glow(head, 3.4, 0xFFFFFF, gone);
        }
        double after = t - LANDS;
        if (after >= 0) {
            Vec3 p = lands.length() > FAR ? lands.normalize().scale(FAR) : lands;
            double k = 1 - Ease.soft(0, GLOWS, after);
            GrantLight.glow(p.add(0, 4, 0), 30, 0xDCEBFF, 0.8 * k);
            GrantLight.pillar(p, 6, 90, 0xDCEBFF, 0.7 * k);
        }
        GrantLight.end();
    }

    private static Vec3 place(Vec3 high, Vec3 low, double u) { return high.lerp(low, u * u * 0.4 + u * 0.6).normalize().scale(FAR); }
}
