package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.ControlifyBindApi;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.api.entrypoint.ControlifyEntrypoint;
import dev.isxander.controlify.api.entrypoint.InitContext;
import dev.isxander.controlify.api.entrypoint.PreInitContext;
import dev.isxander.controlify.api.event.ControlifyEvents;
import dev.isxander.controlify.bindings.BindContext;
import dev.isxander.controlify.screenop.ScreenProcessorProvider;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.BeltClient;
import dev.primordia.neoforge.client.EvadeClient;
import dev.primordia.neoforge.client.GiveUpClient;
import dev.primordia.neoforge.client.DeepClient;
import dev.primordia.neoforge.client.HelmClient;
import dev.primordia.neoforge.client.ShipPowerClient;
import dev.primordia.neoforge.client.ActionWheelScreen;
import dev.primordia.neoforge.client.AtlasScreen;
import dev.primordia.neoforge.client.HailScreen;
import dev.primordia.neoforge.client.JobWheelScreen;
import dev.primordia.neoforge.client.JournalScreen;
import dev.primordia.neoforge.client.ReadoutScreen;
import dev.primordia.neoforge.client.ShipEditorScreen;
import dev.primordia.neoforge.client.GalaxyMapScreen;
import dev.primordia.neoforge.client.TeamScreen;
import dev.primordia.neoforge.client.TotemScreen;
import dev.primordia.neoforge.client.TownsScreen;
import dev.primordia.neoforge.client.VehicleEditorScreen;
import dev.primordia.neoforge.client.TownWheelScreen;
import dev.primordia.neoforge.client.WhistleOrdersScreen;
import dev.primordia.neoforge.client.PlayerFormClient;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Optional Controlify support. Controlify finds this class through
 * {@code META-INF/services/dev.isxander.controlify.api.entrypoint.ControlifyEntrypoint}; nothing else in Primordia
 * refers to this package, so without Controlify it is never loaded.
 *
 * <ul>
 *   <li>Every Primordia key gets a controller binding that presses the key, under a "Primordia" category in
 *       Controlify's controls, and can be put on Controlify's radial menu. Default buttons are data-driven, in
 *       {@code assets/controlify/controllers/default_bind/default.json}.</li>
 *   <li>The body editor, the Shipyard and the journal get screen processors: see {@link EditorScreenProcessor},
 *       {@link ShipEditorScreenProcessor} and {@link JournalScreenProcessor}. The order, job and action wheels point with a stick
 *       ({@link WheelScreenProcessor}); screens with clickable lists or maps open with the virtual mouse on
 *       ({@link PointerScreenProcessor}). The rest use plain focusable widgets, which Controlify navigates on its
 *       own.</li>
 * </ul>
 */
public final class PrimordiaControlify implements ControlifyEntrypoint {
    static InputBindingSupplier editorZoomIn, editorZoomOut, deckUp, deckDown, orders, actions;
    private static InputBindingSupplier swapBelt, beltBack, giveUp;

    /** In a crew seat with a tool belt, lying downed, and anywhere else in the game: one button can do a different job in each. */
    private static final BindContext CREW = context("crew", () -> !GiveUpClient.downed() && BeltClient.crewing()),
            AFOOT = context("afoot", () -> !GiveUpClient.downed() && !BeltClient.crewing()), DOWNED = context("downed", GiveUpClient::downed);

    private static BindContext context(String id, java.util.function.BooleanSupplier here) {
        return new BindContext(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id),
                mc -> BindContext.IN_GAME.isApplicable().apply(mc) && here.getAsBoolean());
    }

    @Override
    public void onControlifyPreInit(PreInitContext context) {
        ControlifyBindApi api = context.bindings();
        Component category = Component.translatable("key.categories.primordia");

        api.registerBindContext(CREW);
        api.registerBindContext(AFOOT);
        api.registerBindContext(DOWNED);

        icon(api, "ability_lunge");
        icon(api, "ability_roar");
        icon(api, "ability_dash");
        icon(api, "ability_style");
        icon(api, "stance_social");
        icon(api, "display_glow");
        icon(api, "team");
        icon(api, "nest_evolve");

        key(api, category, "ability_1", PlayerFormClient.ABILITY[0], "ability_lunge");
        key(api, category, "ability_2", PlayerFormClient.ABILITY[1], "ability_roar");
        key(api, category, "ability_3", PlayerFormClient.ABILITY[2], "ability_dash");
        key(api, category, "style_ability", PlayerFormClient.STYLE_ABILITY, "ability_style");
        key(api, category, "stance", PlayerFormClient.STANCE, "stance_social");
        bind(api, category, "glow", PlayerFormClient.GLOW, iconId("display_glow"), AFOOT);
        icon(api, "ability_heavy");
        key(api, category, "heavy", PlayerFormClient.HEAVY, "ability_heavy");
        key(api, category, "team_menu", PlayerFormClient.TEAM, "team");
        key(api, category, "ship_power", PlayerFormClient.SHIP_POWER, "display_glow");
        orders = key(api, category, "orders", PlayerFormClient.ORDERS, "team");
        actions = key(api, category, "actions", PlayerFormClient.ACTIONS, "ability_style");
        keyWithIcon(api, category, "journal", PlayerFormClient.JOURNAL, ResourceLocation.withDefaultNamespace("item/writable_book"));
        keyWithIcon(api, category, "galaxy_map", DeepClient.MAP, ResourceLocation.withDefaultNamespace("item/filled_map"));
        ResourceLocation pip = ResourceLocation.withDefaultNamespace("item/glowstone_dust");
        keyWithIcon(api, category, "power_left", ShipPowerClient.LEFT, pip);
        keyWithIcon(api, category, "power_right", ShipPowerClient.RIGHT, pip);
        keyWithIcon(api, category, "power_more", ShipPowerClient.MORE, pip);
        keyWithIcon(api, category, "power_less", ShipPowerClient.LESS, pip);
        keyWithIcon(api, category, "next_seat", ShipPowerClient.SEAT, ResourceLocation.withDefaultNamespace("item/saddle"));
        keyWithIcon(api, category, "go_inside", ShipPowerClient.INSIDE, ResourceLocation.withDefaultNamespace("item/iron_door"));
        keyWithIcon(api, category, "look_around", HelmClient.LOOK, ResourceLocation.withDefaultNamespace("item/spyglass"));
        keyWithIcon(api, category, "cut_throttle", HelmClient.CUT, ResourceLocation.withDefaultNamespace("item/barrier"));
        keyWithIcon(api, category, "boost", HelmClient.BOOST, ResourceLocation.withDefaultNamespace("item/blaze_powder"));
        keyWithIcon(api, category, "dock", ShipPowerClient.DOCK, ResourceLocation.withDefaultNamespace("item/lead"));

        bind(api, category, "mark", ShipPowerClient.MARK, ResourceLocation.withDefaultNamespace("item/spyglass"), CREW);
        bind(api, category, "evade", EvadeClient.EVADE, iconId("ability_dash"), AFOOT);
        giveUp = bind(api, category, "give_up", GiveUpClient.GIVE_UP, iconId("ability_dash"), DOWNED);
        // Evade takes the left bumper from Controlify's "previous slot" on foot; in a crew seat the bumper keeps that job.
        beltBack = api.registerBinding(b -> b.id(Primordia.MODID, "belt_back")
                .name(Component.translatable("primordia.ui.voyage.belt.back_one"))
                .category(category)
                .allowedContexts(CREW));
        // Controlify's own swap-hands swaps the items without pressing the key, which the belt listens for.
        swapBelt = api.registerBinding(b -> b.id(Primordia.MODID, "swap_belt")
                .name(Component.translatable("primordia.ui.voyage.belt.swap"))
                .category(category)
                .allowedContexts(CREW)
                .keyEmulation(Minecraft.getInstance().options.keySwapOffhand));

        editorZoomIn = api.registerBinding(b -> b.id(Primordia.MODID, "editor_zoom_in").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));
        editorZoomOut = api.registerBinding(b -> b.id(Primordia.MODID, "editor_zoom_out").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));

        deckUp = api.registerBinding(b -> b.id(Primordia.MODID, "ship_deck_up").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));
        deckDown = api.registerBinding(b -> b.id(Primordia.MODID, "ship_deck_down").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));

        // Controlify's screen-processor hook is not part of its public api package, so a future Controlify could
        // move it; Controlify catches anything thrown here and carries on, and the bindings above still work.
        ScreenProcessorProvider.registerProvider(EditorScreen.class, EditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(ShipEditorScreen.class, ShipEditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(VehicleEditorScreen.class, ShipEditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(JournalScreen.class, JournalScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(WhistleOrdersScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(TownWheelScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.BattleWheelScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(ActionWheelScreen.class, s -> new WheelScreenProcessor<>(s, actions));
        ScreenProcessorProvider.registerProvider(JobWheelScreen.class, s -> new WheelScreenProcessor<>(s, null));
        pointer(AtlasScreen.class);
        pointer(ReadoutScreen.class);
        pointer(dev.primordia.neoforge.client.BattleMapScreen.class);
        pointer(GalaxyMapScreen.class);
        pointer(TownsScreen.class);
        pointer(TeamScreen.class);
        pointer(TotemScreen.class);
        pointer(HailScreen.class);
        pointer(dev.primordia.neoforge.client.ColonyScreen.class);
    }

    @Override
    public void onControlifyInit(InitContext context) {
        EvadeClient.onController = () -> ControlifyApi.get().currentInputMode().isController();
        // As Controlify's own bumper does: it moves the hotbar, and the belt follows that.
        ControlifyEvents.ACTIVE_CONTROLLER_TICKED.register(e -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || !beltBack.on(e.controller()).justPressed()) return;
            var inventory = mc.player.getInventory();
            inventory.selected = Math.floorMod(inventory.selected - 1, 9);
        });
        BeltClient.padSwap = () -> glyph(swapBelt);
        GiveUpClient.padButton = () -> glyph(giveUp);
    }

    /** The picture of the button a binding is on, while a controller is in use. */
    private static Optional<Component> glyph(InputBindingSupplier binding) {
        ControlifyApi controlify = ControlifyApi.get();
        if (!controlify.currentInputMode().isController()) return Optional.empty();
        return controlify.getCurrentController().map(c -> binding.on(c)).filter(b -> !b.isUnbound()).map(InputBinding::inputGlyph);
    }

    @Override
    public void onControllersDiscovered(ControlifyApi controlify) {}

    private static <T extends Screen> void pointer(Class<T> type) {
        ScreenProcessorProvider.registerProvider(type, PointerScreenProcessor::new);
    }

    private static ResourceLocation iconId(String glyph) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "radial/" + glyph);
    }

    /** A Primordia glyph (16x16 sprite) as a radial menu icon. */
    private static void icon(ControlifyBindApi api, String glyph) {
        api.registerRadialIcon(iconId(glyph), (g, x, y, tickDelta) -> Tidepool.glyph(g, glyph, x, y));
    }

    private static InputBindingSupplier key(ControlifyBindApi api, Component category, String id, KeyMapping key, String glyph) {
        return keyWithIcon(api, category, id, key, iconId(glyph));
    }

    private static InputBindingSupplier keyWithIcon(ControlifyBindApi api, Component category, String id, KeyMapping key, ResourceLocation icon) {
        return bind(api, category, id, key, icon, BindContext.IN_GAME);
    }

    private static InputBindingSupplier bind(ControlifyBindApi api, Component category, String id, KeyMapping key, ResourceLocation icon, BindContext when) {
        return api.registerBinding(b -> b.id(Primordia.MODID, id)
                .name(Component.translatable(key.getName()))
                .category(category)
                .allowedContexts(when)
                .radialCandidate(icon)
                .keyEmulation(key));
    }
}
