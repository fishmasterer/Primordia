package dev.primordia.neoforge.client.ground;

import dev.primordia.core.wild.Currents;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.wild.SeaCurrents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Shows a current: pale streaks that run the way the water does, and a few on the surface for who looks from above. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CurrentsClient {
    private CurrentsClient() {}

    private static final int PER_TICK = 4, REACH = 18;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        int sea = mc.level.getSeaLevel();
        if (eye.y > sea + 24 || eye.y < sea - Currents.DEEP - REACH) return;
        var r = mc.level.random;
        for (int i = 0; i < PER_TICK; i++) {
            double x = eye.x + (r.nextDouble() * 2 - 1) * REACH, z = eye.z + (r.nextDouble() * 2 - 1) * REACH;
            double y = eye.y >= sea ? sea - 0.3 : eye.y + (r.nextDouble() * 2 - 1) * REACH / 2;
            Vec3 way = SeaCurrents.at(mc.level, BlockPos.containing(x, y, z));
            if (way == null) continue;
            double v = 0.16 + r.nextDouble() * 0.1;
            MoteParticle.ambient(r.nextInt(3) == 0 ? Motes.BUBBLE : Motes.STREAK, x, y, z, way.x * v, 0, way.z * v, 0xD8F4F2);
        }
    }
}
