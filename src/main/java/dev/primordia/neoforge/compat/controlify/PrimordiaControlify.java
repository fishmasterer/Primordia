package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.ControlifyBindApi;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.api.entrypoint.ControlifyEntrypoint;
import dev.isxander.controlify.api.entrypoint.InitContext;
import dev.isxander.controlify.api.entrypoint.PreInitContext;
import dev.isxander.controlify.bindings.BindContext;
import dev.isxander.controlify.screenop.ScreenProcessorProvider;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.JournalScreen;
import dev.primordia.neoforge.client.PlayerFormClient;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Optional Controlify support. Controlify finds this class through
 * {@code META-INF/services/dev.isxander.controlify.api.entrypoint.ControlifyEntrypoint}; nothing else in Primordia
 * refers to this package, so without Controlify it is never loaded.
 *
 * <ul>
 *   <li>Every Primordia key gets a controller binding that presses the key, under a "Primordia" category in
 *       Controlify's controls, and can be put on Controlify's radial menu. Default buttons are data-driven, in
 *       {@code assets/controlify/controllers/default_bind/default.json}.</li>
 *   <li>The body editor and the journal get screen processors: see {@link EditorScreenProcessor} and
 *       {@link JournalScreenProcessor}. The other Primordia screens use plain focusable widgets, which Controlify
 *       navigates on its own.</li>
 * </ul>
 */
public final class PrimordiaControlify implements ControlifyEntrypoint {
    static InputBindingSupplier editorZoomIn, editorZoomOut;

    @Override
    public void onControlifyPreInit(PreInitContext context) {
        ControlifyBindApi api = context.bindings();
        Component category = Component.translatable("key.categories.primordia");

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
        key(api, category, "glow", PlayerFormClient.GLOW, "display_glow");
        key(api, category, "status", PlayerFormClient.STATUS, "nest_evolve");
        key(api, category, "team", PlayerFormClient.TEAM, "team");
        keyWithIcon(api, category, "journal", PlayerFormClient.JOURNAL, ResourceLocation.withDefaultNamespace("item/writable_book"));

        editorZoomIn = api.registerBinding(b -> b.id(Primordia.MODID, "editor_zoom_in").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));
        editorZoomOut = api.registerBinding(b -> b.id(Primordia.MODID, "editor_zoom_out").category(category)
                .allowedContexts(BindContext.REGULAR_SCREEN));

        // Controlify's screen-processor hook is not part of its public api package, so a future Controlify could
        // move it; Controlify catches anything thrown here and carries on, and the bindings above still work.
        ScreenProcessorProvider.registerProvider(EditorScreen.class, EditorScreenProcessor::new);
        ScreenProcessorProvider.registerProvider(JournalScreen.class, JournalScreenProcessor::new);
    }

    @Override
    public void onControlifyInit(InitContext context) {}

    @Override
    public void onControllersDiscovered(ControlifyApi controlify) {}

    private static ResourceLocation iconId(String glyph) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "radial/" + glyph);
    }

    /** A Primordia glyph (16x16 sprite) as a radial menu icon. */
    private static void icon(ControlifyBindApi api, String glyph) {
        api.registerRadialIcon(iconId(glyph), (g, x, y, tickDelta) -> Tidepool.glyph(g, glyph, x, y));
    }

    private static void key(ControlifyBindApi api, Component category, String id, KeyMapping key, String glyph) {
        keyWithIcon(api, category, id, key, iconId(glyph));
    }

    private static void keyWithIcon(ControlifyBindApi api, Component category, String id, KeyMapping key, ResourceLocation icon) {
        api.registerBinding(b -> b.id(Primordia.MODID, id)
                .name(Component.translatable(key.getName()))
                .category(category)
                .allowedContexts(BindContext.IN_GAME)
                .radialCandidate(icon)
                .keyEmulation(key));
    }
}
