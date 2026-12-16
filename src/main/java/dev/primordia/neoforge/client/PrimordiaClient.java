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

    /**
     * The Totem's painted parts are grey in the textures: tintindex 0 is the paint (band, face paint, crest), 1 the
     * eye glow. Default tribe teal for now; swap in the tribe's own colours here once the client knows them.
     */
    @SubscribeEvent
    public static void totemColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
        // A tribe's Totem wears its species' colours (accent on the paint, base on the bands); an unfounded one the old teal.
        event.register((state, level, pos, tint) -> pos == null ? (tint == 1 ? 0xFF7FF0E0 : 0xFF3C8D93)
                : ClientTribes.totemAt(pos).map(l -> 0xFF000000 | (tint == 1 ? l.accent() : l.base()))
                        .orElse(tint == 1 ? 0xFF7FF0E0 : 0xFF3C8D93), Primordia.TOTEM.get());
        // Hut paint takes the colours of the tribe whose land it stands in, live.
        event.register((state, level, pos, tint) -> ClientTribes.paint(pos, tint),
                dev.primordia.neoforge.tribe.TribePaint.PAINTED_PLANKS.get(), dev.primordia.neoforge.tribe.TribePaint.PENNANT.get());
    }

    /** Eggs take their colours from the hatchling: shell = body colour, spots = accent. */
    @SubscribeEvent
    public static void itemColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> {
            var d = stack.get(Primordia.EGG_DATA.get());
            if (d == null) return 0xFFF0E6D2;
            return 0xFF000000 | (layer == 0 ? d.shell() : d.spots());
        }, Primordia.CREATURE_EGG_ITEM.get());
        event.register((stack, layer) -> 0xFF000000 | ClientTribes.HIDE,
                dev.primordia.neoforge.tribe.TribePaint.PAINTED_PLANKS.get());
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
