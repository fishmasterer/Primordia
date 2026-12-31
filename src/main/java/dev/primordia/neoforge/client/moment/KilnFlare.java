package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Somewhere far off the Kiln was lit: for whoever isn't there, a gold star flares in the sky ahead of them and goes out. Over play, and nothing waits for it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class KilnFlare {
    private KilnFlare() {}

    private static final double LASTS = 6;
    private static ClientLevel level;
    private static Vec3 way;
    private static int ticks = -1;

    static void told() {
        Minecraft mc = Minecraft.getInstance();
        level = mc.level;
        double yaw = Math.toRadians(mc.player.getYRot() + 8), up = Math.toRadians(32);
        way = new Vec3(-Math.sin(yaw) * Math.cos(up), Math.sin(up), Math.cos(yaw) * Math.cos(up));
        ticks = 0;
        VoyageMoment.sound(PrimordiaSounds.VOYAGE_GALAXY_LIGHT.get(), 0.35f);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (ticks < 0 || Minecraft.getInstance().isPaused()) return;
        if (++ticks > LASTS * 20 || Minecraft.getInstance().level != level) ticks = -1;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (ticks < 0 || MomentPlayer.holding() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || Minecraft.getInstance().level != level) return;
        double t = (ticks + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20, k = Ease.soft(0, 0.8, t) * (1 - Ease.soft(1.6, LASTS, t));
        double far = Minecraft.getInstance().gameRenderer.getRenderDistance() * 0.95, big = far / 100;
        Vec3 at = way.scale(far);
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        GrantLight.glow(at, (3 + 9 * k) * big, 0xFFC84A, 0.55 * k);
        GrantLight.glow(at, 2.4 * big, 0xFFF0B0, k);
        for (int i = 0; i < 2; i++) { // a cross of light through it
            Vec3 side = i == 0 ? new Vec3(0, 1, 0) : new Vec3(-way.z, 0, way.x).normalize();
            GrantLight.line(at.add(side.scale(-10 * k * big)), at.add(side.scale(10 * k * big)), 0.5 * big, 0xFFF0B0, 0.6 * k);
        }
        GrantLight.end();
    }
}
