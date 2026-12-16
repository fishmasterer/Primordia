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

    /** Eggs take their colours from the hatchling: shell = body colour, spots = accent. */
    @SubscribeEvent
    public static void itemColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> {
            var d = stack.get(Primordia.EGG_DATA.get());
            if (d == null) return 0xFFF0E6D2;
            return 0xFF000000 | (layer == 0 ? d.shell() : d.spots());
        }, Primordia.CREATURE_EGG_ITEM.get());
    }

    @SubscribeEvent
    public static void blockColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, layer) -> {
            if (level != null && pos != null && level.getBlockEntity(pos) instanceof dev.primordia.neoforge.breeding.EggBlockEntity egg
                    && egg.data() != null) return layer == 0 ? egg.data().shell() : egg.data().spots();
            return 0xF0E6D2;
        }, Primordia.CREATURE_EGG.get());
    }
}
