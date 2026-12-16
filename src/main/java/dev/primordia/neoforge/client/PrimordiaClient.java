package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PrimordiaClient {
    private PrimordiaClient() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Primordia.CREATURE.get(), CreatureRenderer::new);
        event.registerEntityRenderer(Primordia.MICRO_SWIMMER.get(), microRenderer());
        event.registerEntityRenderer(Primordia.SPIT.get(), net.minecraft.client.renderer.entity.LlamaSpitRenderer::new);
        event.registerEntityRenderer(Primordia.DRIFT_MORSEL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 0.12f, true));
    }

    /** Micro-swimmers are creatures, so the creature renderer draws them. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static net.minecraft.client.renderer.entity.EntityRendererProvider<dev.primordia.neoforge.tidepool.MicroSwimmer> microRenderer() {
        return ctx -> (net.minecraft.client.renderer.entity.EntityRenderer) new CreatureRenderer(ctx);
    }

    /** Hand-built part art (assets/<ns>/parts/<part>/) loads with resource packs and reloads with F3+T. */
    @SubscribeEvent
    public static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(dev.primordia.neoforge.client.look.PartArtLoader.INSTANCE);
    }
}
