package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.EndingBeats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.SpireLightPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/** The small light at the top of a Unity Spire after dark, in the colour of how its town's Civilization stage ended. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SpireLight {
    private SpireLight() {}

    /** Ticks one stays without word of it: a little over two of the server's rounds. */
    private static final int KEEPS = 450;

    private record Lit(int rgb, long until) {}

    private static final Map<BlockPos, Lit> lights = new HashMap<>();
    private static ClientLevel level;

    public static void told(SpireLightPayload m) {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) lights.clear();
        level = now;
        if (now != null) lights.put(m.stone(), new Lit(m.rgb(), now.getGameTime() + KEEPS));
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (lights.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level || now == null) {
            lights.clear();
            level = null;
            return;
        }
        lights.values().removeIf(l -> now.getGameTime() > l.until);
        double dark = Math.clamp((0.8 - now.getSkyDarken(1)) / 0.4, 0, 1); // 1 by day, 0.2 at midnight
        if (dark < 0.01 || EndingMoment.on()) return;
        Vec3 cam = e.getCamera().getPosition();
        double t = (now.getGameTime() % 24000 + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20, k = dark * (0.9 + 0.1 * Math.sin(t * 1.6));
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        lights.forEach((stone, l) -> {
            Vec3 at = Vec3.atBottomCenterOf(stone).add(0, EndingBeats.SPIRE_TOP, 0).subtract(cam);
            GrantLight.glow(at, 3.2, l.rgb, 0.55 * k);
            GrantLight.glow(at, 0.9, 0xFFFFFF, 0.8 * k);
        });
        GrantLight.end();
    }
}
