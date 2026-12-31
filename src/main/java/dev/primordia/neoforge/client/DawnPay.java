package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.DawnPayPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;

/** The first pay of a player's town, over its Hall for a few seconds. It waits until they are near enough to read it. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DawnPay {
    private DawnPay() {}

    private static final int NEAR = 48, TICKS = 160;
    private static final float SIZE = 0.06f;

    @Nullable private static DawnPayPayload pay;
    @Nullable private static ClientLevel where;
    private static long from = -1;

    public static void told(DawnPayPayload m) {
        pay = m;
        where = Minecraft.getInstance().level;
        from = -1;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (pay == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.level != where) {
            pay = null;
            return;
        }
        if (from < 0) {
            if (mc.screen != null || !mc.player.blockPosition().closerThan(pay.hall(), NEAR)) return;
            from = mc.level.getGameTime();
        }
        double t = mc.level.getGameTime() - from;
        if (t < 0 || t > TICKS) {
            pay = null;
            return;
        }
        Vec3 at = Vec3.atBottomCenterOf(pay.hall()).add(0, 5 + t / TICKS, 0);
        HutStakePreview.label(e, mc, at, Tidepool.tr("town.first_pay", Tidepool.money(pay.paid())), 0xFFFFD040, SIZE);
    }
}
