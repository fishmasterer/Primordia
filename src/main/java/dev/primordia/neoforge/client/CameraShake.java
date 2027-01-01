package dev.primordia.neoforge.client;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * A short, small camera kick for big moments (a lunge landing, a roar). It fades out within half a second,
 * can be turned off in the client config, and follows vanilla's Damage Tilt accessibility slider.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CameraShake {
    private CameraShake() {}

    private static double strength;
    private static long startTick;
    private static int duration;

    public static void start(double s) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE)) return;
        // A stronger shake replaces a weaker one still running.
        long now = mc.level.getGameTime();
        double current = now < startTick ? 0 : strength * Math.max(0, 1 - (double) (now - startTick) / Math.max(1, duration));
        if (s < current) return;
        strength = s;
        startTick = now;
        duration = CombatRules.shakeTicks(s);
    }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        var mc = Minecraft.getInstance();
        if (strength <= 0 || mc.level == null) return;
        double age = mc.level.getGameTime() - startTick + e.getPartialTick();
        double deg = CombatRules.shakeDegrees(strength, (int) age, duration) * mc.options.damageTiltStrength().get();
        if (deg <= 0) { if (age < 0 || age >= duration) strength = 0; return; }
        double t = age * 2.7;
        e.setPitch((float) (e.getPitch() + Math.sin(t * 1.9) * deg * 0.6));
        e.setYaw((float) (e.getYaw() + Math.sin(t * 1.3 + 1) * deg * 0.4));
        e.setRoll((float) (e.getRoll() + Math.sin(t) * deg));
    }
}
