package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** Tells {@link CreatureRenderer}'s detail budget where one frame ends and the next begins. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CreatureDetail {
    private CreatureDetail() {}

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre e) {
        CreatureRenderer.frame();
    }
}
