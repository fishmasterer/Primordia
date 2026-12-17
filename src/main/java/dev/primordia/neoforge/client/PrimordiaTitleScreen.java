package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ModListScreen;

/**
 * Primordia's main menu: the Star Core logo over "the long climb", a pixel scene from tide pool to rocket that pans
 * slowly from side to side, with the title skin's cream buttons. It stands in for vanilla's title screen whenever
 * that opens (it extends it, so code that checks {@code instanceof TitleScreen} still works), and draws none of
 * vanilla's own menu. Art: {@code tools/art/make_title_screen.py}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public class PrimordiaTitleScreen extends TitleScreen {
    private static final ResourceLocation LOGO = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/title/logo.png");
    private static final ResourceLocation SCENE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/title/scene.png");
    private static final int LOGO_W = 101, LOGO_H = 30, SCENE_W = 400, SCENE_H = 180;
    /** The logo's art rows that hold anything: sparkles from the top, letters and shadow down to here. */
    private static final int LOGO_INK_H = 22;
    /** Seconds for one sweep of the scene from the tide pool to the rocket and back. */
    private static final double PAN_PERIOD = 120.0;
    private static final Theme T = Theme.TITLE;
    private static final Component COPYRIGHT = Component.translatable("title.credits");
    /** The first title screen of a session fades in from black, as vanilla's does. */
    private static boolean shownOnce;

    private long fadeStart = -1;
    private int logoScale = 1, logoY, copyrightX;

    @SubscribeEvent
    public static void opening(ScreenEvent.Opening e) {
        // Only vanilla's own class: another mod's menu, or this one, is left alone. Demo worlds keep vanilla's
        // demo buttons.
        if (e.getNewScreen() != null && e.getNewScreen().getClass() == TitleScreen.class && !Minecraft.getInstance().isDemo()) {
            e.setNewScreen(new PrimordiaTitleScreen());
        }
    }

    public PrimordiaTitleScreen() {
        super(false);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        // The logo at the largest whole scale that fits, no wider than about twice the button column.
        logoScale = Math.max(1, Math.min(Math.min((int) (width * 0.6), 440) / LOGO_W, (height / 3) / LOGO_H));
        int bw = 200, bh = Tidepool.BUTTON_H, step = 24;
        int menuH = 3 * step + bh;
        int block = LOGO_INK_H * logoScale + 12;   // logo plus the tagline under it
        int top = Math.max(block + 8, (height - menuH) / 2 + 18);
        top = Math.min(top, height - menuH - 22);
        logoY = Math.max(2, (top - block) / 2);
        int x = (width - bw) / 2;

        addRenderableWidget(TidepoolButton.tide(Component.translatable("menu.singleplayer"),
                b -> minecraft.setScreen(new SelectWorldScreen(this))).bounds(x, top, bw, bh).theme(T).primary().build());
        TidepoolButton multi = TidepoolButton.tide(Component.translatable("menu.multiplayer"), b -> minecraft.setScreen(
                        minecraft.options.skipMultiplayerWarning ? new JoinMultiplayerScreen(this) : new SafetyScreen(this)))
                .bounds(x, top + step, bw, bh).theme(T).build();
        if (!minecraft.allowsMultiplayer()) {
            multi.active = false;
            multi.setTooltip(Tooltip.create(Component.translatable("title.multiplayer.disabled")));
        }
        addRenderableWidget(multi);
        addRenderableWidget(TidepoolButton.tide(Component.translatable("fml.menu.mods"),
                b -> minecraft.setScreen(new ModListScreen(this))).bounds(x, top + 2 * step, bw, bh).theme(T).build());
        int half = (bw - 4) / 2;
        addRenderableWidget(TidepoolButton.tide(Component.translatable("menu.options"),
                b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))).bounds(x, top + 3 * step, half, bh).theme(T).build());
        addRenderableWidget(TidepoolButton.tide(Component.translatable("menu.quit"),
                b -> minecraft.stop()).bounds(x + bw - half, top + 3 * step, half, bh).theme(T).build());

        copyrightX = width - minecraft.font.width(COPYRIGHT) - 2;
    }

    // Vanilla's realms notifications are never set up here (no super.init), and its hooks for them skip a null.
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (mx > copyrightX && my > height - 10) {
            minecraft.setScreen(new CreditsAndAttributionScreen(this));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        drawScene(g, width, height);
    }

    /**
     * The scene at a whole number of screen pixels per art pixel, as small as still covers the window, panned
     * along its extra width, its ground on the bottom edge.
     */
    private static void drawScene(GuiGraphics g, int width, int height) {
        var window = Minecraft.getInstance().getWindow();
        int winW = window.getWidth(), winH = window.getHeight();
        double gui = window.getGuiScale();
        int px = Math.max(1, Math.max(Mth.ceil(winH / (double) SCENE_H), Mth.ceil(winW / (double) SCENE_W)));
        int spare = SCENE_W * px - winW;
        double t = (Util.getMillis() / 1000.0) % PAN_PERIOD / PAN_PERIOD;
        int offX = -(int) Math.round(spare * (0.5 - 0.5 * Math.cos(t * Math.PI * 2)));
        int offY = winH - SCENE_H * px;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(offX / gui, offY / gui, 0);
        pose.scale((float) (px / gui), (float) (px / gui), 1);
        g.blit(SCENE, 0, 0, 0, 0, SCENE_W, SCENE_H, SCENE_W, SCENE_H);
        pose.popPose();
        // Darken the edges a touch so the menu and the small print read on any part of the scene.
        g.fillGradient(0, 0, width, 24, 0x40000000, 0x00000000);
        g.fillGradient(0, height - 28, width, height, 0x00000000, 0x60000000);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);

        int lw = LOGO_W * logoScale, lh = LOGO_H * logoScale;
        int lx = (width - lw) / 2;
        RenderSystem.enableBlend();
        g.blit(LOGO, lx, logoY, lw, lh, 0, 0, LOGO_W, LOGO_H, LOGO_W, LOGO_H);
        RenderSystem.disableBlend();
        String tagline = Tidepool.tr("title.tagline");
        g.drawString(font, tagline, (width - font.width(tagline)) / 2, logoY + LOGO_INK_H * logoScale + 3, 0xFFF4EAD0, true);

        for (Renderable r : renderables) r.render(g, mx, my, pt);

        String version = ModList.get().getModContainerById(Primordia.MODID)
                .map(c -> c.getModInfo().getVersion().toString()).orElse("");
        g.drawString(font, Tidepool.tr("title.version", version), 3, height - 20, 0xFFF4EAD0, true);
        g.drawString(font, "Minecraft " + SharedConstants.getCurrentVersion().getName() + " · NeoForge", 3, height - 10, 0xFFC9B892, true);
        g.drawString(minecraft.font, COPYRIGHT, copyrightX, height - 10, mx > copyrightX && my > height - 10 ? 0xFFFFFF55 : 0xFFC9B892, true);

        if (!shownOnce) {
            if (fadeStart < 0) fadeStart = Util.getMillis();
            float k = (Util.getMillis() - fadeStart) / 1200f;
            if (k >= 1) shownOnce = true;
            else g.fill(0, 0, width, height, ((int) ((1 - k) * 255) << 24));
        }
    }
}
