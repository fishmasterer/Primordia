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
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.screenop.ScreenProcessorProvider;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ArmScreen;
import dev.primordia.neoforge.client.HeroScreen;
import dev.primordia.neoforge.client.PartyScreen;
import dev.primordia.neoforge.client.RecruitsScreen;
import dev.primordia.neoforge.client.TakeScreen;
import dev.primordia.neoforge.client.TroopScreen;
import dev.primordia.neoforge.client.BeltClient;
import dev.primordia.neoforge.client.EvadeClient;
import dev.primordia.neoforge.client.GiveUpClient;
import dev.primordia.neoforge.client.DeepClient;
import dev.primordia.neoforge.client.HelmClient;
import dev.primordia.neoforge.client.ShipPowerClient;
import dev.primordia.neoforge.client.ActionWheelScreen;
import dev.primordia.neoforge.client.AnthemScreen;
import dev.primordia.neoforge.client.CityTalkScreen;
import dev.primordia.neoforge.client.CreaturesScreen;
import dev.primordia.neoforge.client.MoneyScreen;
import dev.primordia.neoforge.client.NestScreen;
import dev.primordia.neoforge.client.NestWorkScreen;
import dev.primordia.neoforge.client.NestsScreen;
import dev.primordia.neoforge.client.PadKeys;
import dev.primordia.neoforge.client.PlannerScreen;
import dev.primordia.neoforge.client.SiegeCampScreen;
import dev.primordia.neoforge.client.TestMenuScreen;
import dev.primordia.neoforge.client.TownHallScreen;
import dev.primordia.neoforge.client.WalkClient;
import dev.primordia.neoforge.client.WalkListScreen;
import dev.primordia.neoforge.client.AtlasScreen;
import dev.primordia.neoforge.client.HailScreen;
import dev.primordia.neoforge.client.JobWheelScreen;
import dev.primordia.neoforge.client.JournalScreen;
import dev.primordia.neoforge.client.ReadoutScreen;
import dev.primordia.neoforge.client.ShipBuilderScreen;
import dev.primordia.neoforge.client.GalaxyMapScreen;
import dev.primordia.neoforge.client.TeamScreen;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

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
 *   <li>The body editor, the Shipyard, the Vehicle Workshop and the journal get screen processors: see {@link EditorScreenProcessor},
 *       {@link ShipEditorScreenProcessor}, {@link YardScreenProcessor} and {@link JournalScreenProcessor}. The order, job and action wheels point with a stick
 *       ({@link WheelScreenProcessor}); screens with clickable lists or maps open with the virtual mouse on
 *       ({@link PointerScreenProcessor}). The rest use plain focusable widgets, which Controlify navigates on its
 *       own.</li>
 * </ul>
 */
public final class PrimordiaControlify implements ControlifyEntrypoint {
    static InputBindingSupplier editorZoomIn, editorZoomOut, deckUp, deckDown, orders, actions;
    static InputBindingSupplier walkTurn, walkFlip, walkNext, walkMirror, walkPick;
    private static InputBindingSupplier swapBelt, back, giveUp;

    /** Where the left bumper goes back a slot (a crew seat with a tool belt, and Walk mode), lying downed, and anywhere else in the game: one button can do a different job in each. */
    private static final BindContext CREW = context("crew", () -> !GiveUpClient.downed() && (BeltClient.crewing() && !ShipPowerClient.pilot() || WalkClient.on())),
            AFOOT = context("afoot", () -> !GiveUpClient.downed() && !BeltClient.crewing() && !ShipPowerClient.pilot() && !WalkClient.on()), DOWNED = context("downed", GiveUpClient::downed);
    /** At a ship's helm; sharing out its power, as the pilot and the engineer do; and each one's opposite, for what the same buttons do elsewhere. */
    private static final BindContext HELM = context("helm", ShipPowerClient::pilot), POWER = context("ship_power", ShipPowerClient::engineer),
            BELT = context("belt", () -> !GiveUpClient.downed() && BeltClient.crewing() && !ShipPowerClient.engineer()),
            NOT_ABOARD = context("not_aboard", () -> !GiveUpClient.downed() && !ShipPowerClient.aboard() && !WalkClient.on()),
            NO_POWER = context("no_ship_power", () -> !ShipPowerClient.engineer() && !WalkClient.on());
    /** Building a ship on foot. */
    private static final BindContext WALK = context("walk", WalkClient::on);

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
        api.registerBindContext(HELM);
        api.registerBindContext(POWER);
        api.registerBindContext(BELT);
        api.registerBindContext(NOT_ABOARD);
        api.registerBindContext(NO_POWER);
        api.registerBindContext(WALK);

        icon(api, "ability_lunge");
        icon(api, "ability_roar");
        icon(api, "ability_dash");
        icon(api, "ability_style");
        icon(api, "stance_social");
        icon(api, "display_glow");
        icon(api, "team");
        icon(api, "nest_evolve");

        bind(api, category, "ability_1", PlayerFormClient.ABILITY[0], iconId("ability_lunge"), NOT_ABOARD);
        bind(api, category, "ability_2", PlayerFormClient.ABILITY[1], iconId("ability_roar"), NOT_ABOARD);
        bind(api, category, "ability_3", PlayerFormClient.ABILITY[2], iconId("ability_dash"), NOT_ABOARD);
        key(api, category, "style_ability", PlayerFormClient.STYLE_ABILITY, "ability_style");
        key(api, category, "stance", PlayerFormClient.STANCE, "stance_social");
        bind(api, category, "glow", PlayerFormClient.GLOW, iconId("display_glow"), NOT_ABOARD);
        icon(api, "ability_heavy");
        key(api, category, "heavy", PlayerFormClient.HEAVY, "ability_heavy");
        icon(api, "trophy_skull");
        key(api, category, "apex_move", PlayerFormClient.APEX_MOVE, "trophy_skull");
        icon(api, "power_fuse");
        key(api, category, "mob_power", PlayerFormClient.MOB_POWER, "power_fuse");
        bind(api, category, "burrow", PlayerFormClient.BURROW, iconId("ability_heavy"), NOT_ABOARD);
        key(api, category, "team_menu", PlayerFormClient.TEAM, "team");
        key(api, category, "ship_power", PlayerFormClient.SHIP_POWER, "display_glow");
        orders = bind(api, category, "orders", PlayerFormClient.ORDERS, iconId("team"), NO_POWER);
        actions = key(api, category, "actions", PlayerFormClient.ACTIONS, "ability_style");
        keyWithIcon(api, category, "journal", PlayerFormClient.JOURNAL, ResourceLocation.withDefaultNamespace("item/writable_book"));
        keyWithIcon(api, category, "galaxy_map", DeepClient.MAP, ResourceLocation.withDefaultNamespace("item/filled_map"));
        ResourceLocation pip = ResourceLocation.withDefaultNamespace("item/glowstone_dust");
        bind(api, category, "power_left", ShipPowerClient.LEFT, pip, POWER);
        bind(api, category, "power_right", ShipPowerClient.RIGHT, pip, POWER);
        bind(api, category, "power_more", ShipPowerClient.MORE, pip, POWER);
        bind(api, category, "power_less", ShipPowerClient.LESS, pip, POWER);
        keyWithIcon(api, category, "next_seat", ShipPowerClient.SEAT, ResourceLocation.withDefaultNamespace("item/saddle"));
        keyWithIcon(api, category, "go_inside", ShipPowerClient.INSIDE, ResourceLocation.withDefaultNamespace("item/iron_door"));
        bind(api, category, "look_around", HelmClient.LOOK, ResourceLocation.withDefaultNamespace("item/spyglass"), HELM);
        bind(api, category, "cut_throttle", HelmClient.CUT, ResourceLocation.withDefaultNamespace("item/barrier"), HELM);
        bind(api, category, "boost", HelmClient.BOOST, ResourceLocation.withDefaultNamespace("item/blaze_powder"), HELM);
        keyWithIcon(api, category, "autopilot", HelmClient.AUTO, ResourceLocation.withDefaultNamespace("item/compass_00"));
        keyWithIcon(api, category, "dock", ShipPowerClient.DOCK, ResourceLocation.withDefaultNamespace("item/lead"));

        bind(api, category, "mark", ShipPowerClient.MARK, ResourceLocation.withDefaultNamespace("item/spyglass"), HELM);
        bind(api, category, "evade", EvadeClient.EVADE, iconId("ability_dash"), AFOOT);
        giveUp = bind(api, category, "give_up", GiveUpClient.GIVE_UP, iconId("ability_dash"), DOWNED);
        // Evade takes the left bumper from Controlify's "previous slot" on foot; in a crew seat the bumper keeps that job.
        back = api.registerBinding(b -> b.id(Primordia.MODID, "belt_back")
                .name(Component.translatable("primordia.ui.voyage.belt.back_one"))
                .category(category)
                .allowedContexts(CREW));
        // Controlify's own swap-hands swaps the items without pressing the key, which the belt listens for.
        swapBelt = api.registerBinding(b -> b.id(Primordia.MODID, "swap_belt")
                .name(Component.translatable("primordia.ui.voyage.belt.swap"))
                .category(category)
                .allowedContexts(BELT)
                .keyEmulation(Minecraft.getInstance().options.keySwapOffhand));

        // Walk mode borrows keys that do other things elsewhere, so these press none: see the tick below.
        walkTurn = walk(api, category, "walk_turn");
        walkFlip = walk(api, category, "walk_flip");
        walkNext = walk(api, category, "walk_next");
        walkMirror = walk(api, category, "walk_mirror");
        walkPick = walk(api, category, "walk_pick");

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
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.editor.ShapeScreen.class, ShapeScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(ShipBuilderScreen.class, ShipEditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(VehicleEditorScreen.class, ShipEditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.YardScreen.class, YardScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.DockScreen.class, DockScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(JournalScreen.class, JournalScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(WhistleOrdersScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(TownWheelScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.BattleWheelScreen.class, s -> new WheelScreenProcessor<>(s, orders));
        ScreenProcessorProvider.registerProvider(ActionWheelScreen.class, s -> new WheelScreenProcessor<>(s, actions));
        ScreenProcessorProvider.registerProvider(JobWheelScreen.class, s -> new WheelScreenProcessor<>(s, null));
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.ApexMoveScreen.class, s -> new WheelScreenProcessor<>(s, null)); // opened from the action wheel
        ScreenProcessorProvider.registerProvider(dev.primordia.neoforge.client.MobPowerScreen.class, s -> new WheelScreenProcessor<>(s, null));
        pointer(AtlasScreen.class);
        for (Class<? extends Screen> c : java.util.List.of(CreaturesScreen.class, NestScreen.class, NestsScreen.class, NestWorkScreen.class, PlannerScreen.class,
                MoneyScreen.class, TownHallScreen.class, AnthemScreen.class, CityTalkScreen.class, dev.primordia.neoforge.client.CityTakenScreen.class, dev.primordia.neoforge.client.ActRowScreen.class, dev.primordia.neoforge.client.MarketScreen.class, dev.primordia.neoforge.client.TribeTradeScreen.class, dev.primordia.neoforge.client.BargainScreen.class, dev.primordia.neoforge.client.CityOfferScreen.class, SiegeCampScreen.class, WalkListScreen.class, TestMenuScreen.class)) pointer(c);
        pointer(ReadoutScreen.class);
        pointer(dev.primordia.neoforge.client.ColosseumScreen.class);
        pointer(dev.primordia.neoforge.client.ShipStatusScreen.class);
        pointer(dev.primordia.neoforge.client.BattleMapScreen.class);
        pointer(GalaxyMapScreen.class);
        pointer(dev.primordia.neoforge.client.WhoRestsScreen.class);
        pointer(dev.primordia.neoforge.client.GrowPartScreen.class);
        pointer(TownsScreen.class);
        pointer(dev.primordia.neoforge.client.TownSheetScreen.class);
        pointer(dev.primordia.neoforge.client.TownGoodsScreen.class);
        pointer(TeamScreen.class);
        pointer(dev.primordia.neoforge.client.TownLifeScreen.class);
        pointer(dev.primordia.neoforge.client.FoundScreen.class);
        pointer(dev.primordia.neoforge.client.CampScreen.class);
        pointer(dev.primordia.neoforge.client.KinScreen.class);
        pointer(dev.primordia.neoforge.client.ShipmatesScreen.class);
        pointer(dev.primordia.neoforge.client.GalleyScreen.class);
        pointer(dev.primordia.neoforge.client.ChartTableScreen.class);
        pointer(dev.primordia.neoforge.client.StudyScreen.class);
        pointer(dev.primordia.neoforge.client.GrowScreen.class);
        pointer(dev.primordia.neoforge.client.HoldScreen.class);
        pointer(PartyScreen.class);
        pointer(ArmScreen.class);
        pointer(TakeScreen.class);
        pointer(HeroScreen.class);
        pointer(dev.primordia.neoforge.client.HireScreen.class);
        pointer(dev.primordia.neoforge.client.HeroDutyScreen.class);
        pointer(dev.primordia.neoforge.client.HeroLineScreen.class);
        pointer(RecruitsScreen.class);
        pointer(TroopScreen.class);
        pointer(HailScreen.class);
        pointer(dev.primordia.neoforge.client.ShipHailScreen.class);
        pointer(dev.primordia.neoforge.client.WarPeaceScreen.class);
        pointer(dev.primordia.neoforge.client.ColonyScreen.class);
        pointer(dev.primordia.neoforge.client.ColonySceneScreen.class);
        pointer(dev.primordia.neoforge.client.ColonyBuildScreen.class);
    }

    @Override
    public void onControlifyInit(InitContext context) {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientTickEvent.Pre.class, e -> SplitPads.tick());
        PadKeys.names = PadNames::of;
        PadKeys.shift = () -> PadNames.of(ControlifyBindings.VMOUSE_SHIFT);
        PadKeys.type = () -> PadNames.of(ControlifyBindings.GUI_ABSTRACT_ACTION_1);
        PadKeys.before = () -> PadNames.of(ControlifyBindings.GUI_PREV_TAB);
        PadKeys.next = () -> PadNames.of(ControlifyBindings.GUI_NEXT_TAB);
        PadKeys.more = () -> PadNames.of(ControlifyBindings.GUI_ABSTRACT_ACTION_2);
        PadKeys.press = () -> PadNames.of(ControlifyBindings.GUI_PRESS);
        EvadeClient.onController = () -> ControlifyApi.get().currentInputMode().isController();
        // As Controlify's own bumper does: it moves the hotbar, and the belt follows that.
        ControlifyEvents.ACTIVE_CONTROLLER_TICKED.register(e -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || !back.on(e.controller()).justPressed()) return;
            var inventory = mc.player.getInventory();
            inventory.selected = Math.floorMod(inventory.selected - 1, 9);
        });
        ControlifyEvents.ACTIVE_CONTROLLER_TICKED.register(e -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || !WalkClient.on()) return;
            if (walkTurn.on(e.controller()).justPressed()) WalkClient.turnHeld();
            if (walkFlip.on(e.controller()).justPressed()) WalkClient.flipHeld();
            if (walkNext.on(e.controller()).justPressed()) WalkClient.nextHeld();
            if (walkMirror.on(e.controller()).justPressed()) WalkClient.mirrorBoth();
            if (walkPick.on(e.controller()).justPressed()) WalkClient.pick();
        });
        // The pilot and the engineer have their power on the d-pad, so theirs is on the action wheel.
        BeltClient.padSwap = () -> glyph(ShipPowerClient.engineer() ? actions : swapBelt);
        GiveUpClient.padButton = () -> glyph(giveUp);
    }

    private static InputBindingSupplier walk(ControlifyBindApi api, Component category, String id) {
        return api.registerBinding(b -> b.id(Primordia.MODID, id).name(Component.translatable("primordia.ui.pad." + id)).category(category).allowedContexts(WALK));
    }

    /** The picture of the button a binding is on, while a controller is in use. */
    static Optional<Component> glyph(InputBindingSupplier binding) {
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
