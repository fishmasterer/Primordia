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
    public static void menuScreens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) {
        event.register(Primordia.TOTEM_STORES_MENU.get(), TotemStoresScreen::new);
        event.register(Primordia.NEST_STORES_MENU.get(), NestStoresScreen::new);
        event.register(Primordia.BENCH_MENU.get(), net.minecraft.client.gui.screens.inventory.CraftingScreen::new);
        event.register(Primordia.TOWN_CHEST_MENU.get(), TownChestScreen::new);
        event.register(Primordia.HOLD_MENU.get(), HoldScreen::new);
        event.register(Primordia.PARTY_GOODS_MENU.get(), PartyGoodsScreen::new);
    }

    /** The Migration Scent's trail turns toward the Nest site, like a compass needle (vanilla's compass angle). */
    @SubscribeEvent
    public static void itemProperties(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        dev.primordia.neoforge.nest.PackSkills.clientSkill = id -> ClientState.hud.pack().stream().filter(m -> m.entityId() == id && m.near() && !m.downed())
                .findFirst().map(m -> dev.primordia.core.companion.FieldSkills.Skill.of(m.skill())).orElse(dev.primordia.core.companion.FieldSkills.Skill.NONE);
        dev.primordia.neoforge.util.Tooltips.shiftDown = () -> net.minecraft.client.gui.screens.Screen.hasShiftDown() || Touch.on();
        dev.primordia.neoforge.util.Tooltips.shiftButton = () -> PadKeys.shift.get();
        event.enqueueWork(LairMapPainter::icons);
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(Primordia.MIGRATION_SCENT.get(),
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("angle"),
                new net.minecraft.client.renderer.item.CompassItemPropertyFunction((level, stack, entity) -> {
                    var t = stack.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER);
                    return t != null ? t.target().orElse(null) : null;
                })));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(Primordia.CREATURE.get(), CreatureRenderer::new);
        event.registerEntityRenderer(Primordia.MICRO_SWIMMER.get(), microRenderer());
        event.registerEntityRenderer(Primordia.REMAINS.get(), RemainsClient.Renderer::new);
        event.registerEntityRenderer(Primordia.OLD_BONES_ENTITY.get(), OldBonesClient.Renderer::new);
        event.registerEntityRenderer(Primordia.DECOY.get(), MobPowerRenderers.DecoyRenderer::new);
        event.registerEntityRenderer(Primordia.THROWN_ROD.get(), MobPowerRenderers.RodRenderer::new);
        event.registerEntityRenderer(Primordia.SPIT.get(), net.minecraft.client.renderer.entity.LlamaSpitRenderer::new);
        event.registerEntityRenderer(Primordia.QUILL.get(), QuillRenderer::new);
        event.registerEntityRenderer(Primordia.BOLT.get(), BoltRenderer::new);
        event.registerEntityRenderer(Primordia.EARTH_CLOD.get(), c -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(c, 3f, false));
        event.registerEntityRenderer(dev.primordia.neoforge.tribe.TribeTools.THROWN_SPEAR.get(), c -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(c, 1.2f, false));
        event.registerEntityRenderer(Primordia.ACID.get(), c -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(c, 1.4f, true));
        event.registerEntityRenderer(Primordia.SWIM_SPINE.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 0.25f, true));
        event.registerEntityRenderer(Primordia.POOL_FIND.get(), PoolFindRenderer::new);
        event.registerEntityRenderer(Primordia.DRIFT_MORSEL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 0.12f, true));
        event.registerBlockEntityRenderer(Primordia.TOTEM_ENTITY.get(), TotemBeam::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.voyage.Tops.TOP.get(), TopRenderer::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.voyage.Beds.BED.get(), BedPlants::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.voyage.Interiors.PANEL.get(), PanelRenderer::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.goods.Goods.BARTER_STUMP_ENTITY.get(), BarterStumpRenderer::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.voyage.Voyage.RELIC_CASE_ENTITY.get(), RelicCaseRenderer::new);
        event.registerBlockEntityRenderer(dev.primordia.neoforge.civ.vehicle.Vehicles.WORKSHOP_ENTITY.get(), WorkshopRenderer::new);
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
    /** Species Banner cloth: tintindex 0 is the species' body colour, 1 its accent (from the placer's paint). */
    @SubscribeEvent
    public static void bannerColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (level != null && pos != null && level.getBlockEntity(pos) instanceof dev.primordia.neoforge.goods.SpeciesBannerBlockEntity be)
                return 0xFF000000 | (tint == 1 ? be.accent() : be.base());
            return 0xFF000000 | (tint == 1 ? dev.primordia.neoforge.goods.SpeciesBannerBlockEntity.DEFAULT_ACCENT
                    : dev.primordia.neoforge.goods.SpeciesBannerBlockEntity.DEFAULT_BASE);
        }, dev.primordia.neoforge.goods.Goods.SPECIES_BANNER.get());
    }

    @SubscribeEvent
    public static void totemColours(net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.Block event) {
        // A tribe's Totem wears its species' colours (accent on the paint, base on the bands); an unfounded one the old teal.
        // Tints 2 and up are the carved heads of rival tribes won, each in that rival's colour (plain hide if unknown).
        event.register((state, level, pos, tint) -> tint == 1 && state.getValue(dev.primordia.neoforge.tribe.TotemBlock.ALERT) ? EMBER_EYES : pos == null ? (tint == 1 ? 0xFF7FF0E0 : tint >= 2 ? 0xFF000000 | ClientTribes.HIDE : 0xFF3C8D93)
                : ClientTribes.totemAt(pos).map(l -> 0xFF000000 | (tint >= 2
                                ? (tint - 2 < l.trophies().size() ? l.trophies().get(tint - 2) : ClientTribes.HIDE)
                                : tint == 1 ? l.accent() : l.base()))
                        .orElse(tint == 1 ? 0xFF7FF0E0 : tint >= 2 ? 0xFF000000 | ClientTribes.HIDE : 0xFF3C8D93), Primordia.TOTEM.get());
        // A rival's: 0 the paint of its head, 1 its eyes, 3 and 4 the feathers over it.
        event.register((state, level, pos, tint) -> tint == 1 ? 0xFFFFE9A8 : ClientTribes.paint(pos, tint == 4 ? 1 : 0), Primordia.RIVAL_TOTEM.get());
        // Hut paint takes the colours of the tribe whose land it stands in, live.
        event.register((state, level, pos, tint) -> ClientTribes.paint(pos, tint),
                dev.primordia.neoforge.tribe.TribePaint.PAINTED_PLANKS.get(), dev.primordia.neoforge.tribe.TribePaint.PENNANT.get());
        event.register((state, level, pos, tint) -> ClientTribes.paint(pos, tint), dev.primordia.neoforge.tribe.CampBlocks.things());
        event.register((state, level, pos, tint) -> ClientTribes.paint(pos, tint), dev.primordia.neoforge.tribe.HutBlocks.tinted());
        event.register((state, level, pos, tint) -> level == null || pos == null ? net.minecraft.world.level.GrassColor.getDefaultColor()
                : net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(level, pos), dev.primordia.neoforge.tribe.CampBlocks.TRODDEN.get());
        event.register((state, level, pos, tint) -> dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.tint(state), dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.CLOTH.get(),
                dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.PANEL.get(), dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.BANNER.get());
        // A carved head: 0 the colour of the rival it was won from, 1 its eyes, 3 and 4 its own tribe's crest over the top one.
        event.register((state, level, pos, tint) -> {
            if (tint == 1) return state.getValue(dev.primordia.neoforge.tribe.TotemBlock.ALERT) ? EMBER_EYES : 0xFFFFE9A8;
            int number = state.getValue(dev.primordia.neoforge.tribe.CampBlocks.TotemHead.NUMBER);
            var look = pos == null ? java.util.Optional.<dev.primordia.neoforge.network.TribeViewPayload.Look>empty() : ClientTribes.totemAt(pos.below(number + 2));
            if (tint >= 3) return 0xFF000000 | (tint == 3 ? look.map(l -> l.base()).orElse(ClientTribes.HIDE) : look.map(l -> l.accent()).orElse(ClientTribes.HIDE_ACCENT));
            return 0xFF000000 | look.filter(l -> number < l.trophies().size()).map(l -> l.trophies().get(number)).orElse(ClientTribes.HIDE);
        }, dev.primordia.neoforge.tribe.CampBlocks.TOTEM_HEAD.get());
    }

    /** The pole's eyes while raiders are about. */
    private static final int EMBER_EYES = 0xFFFF7A1E;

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
        // Outfit pieces: layer 0 is the dyed hide, layer 1 the beads and fringe.
        event.register((stack, layer) -> layer == 0 ? net.minecraft.world.item.component.DyedItemColor.getOrDefault(stack, ArmourRenderer.LEATHER) | 0xFF000000 : 0xFFFFFFFF,
                dev.primordia.neoforge.tribe.Outfits.pieces().stream().map(d -> d.get()).toArray(net.minecraft.world.level.ItemLike[]::new));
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
