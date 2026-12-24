package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.stage.WorldStageNote;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.storage.LevelSummary;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Carries the title screen's look into the rest of the menus, without replacing any of them, so other mods' screens
 * keep working and pick up the look too:
 * <ul>
 *   <li>Vanilla widget sprites (buttons, sliders, text fields, tabs, scroll bars, list rules) are redrawn in
 *       {@code assets/minecraft/textures/gui}; the mixins in {@code dev.primordia.neoforge.mixin} switch their
 *       lettering to maroon or ink and give each screen's main action ("Done", "Back to Game") a gold face.</li>
 *   <li>Each kind of screen gets its own backdrop and header so no two menus in a row look alike. Settings: the tribe
 *       camp, a centred panel and a gold title tab. Lists (worlds, servers, packs, languages): a planet from orbit,
 *       the panel moved left and a teal tab. In-game menus: the dimmed game, a compact panel and the Star Core crest.
 *       Any other screen outside a world: the title screen's panning scene.</li>
 * </ul>
 * Art: {@code tools/art/make_title_screen.py}. Design: the "Menus in the title screen style" row of the home screen
 * canvas.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class MenuSkin {
    private MenuSkin() {}

    enum Kind { SETTINGS, LIST, INGAME, OTHER }

    static final ResourceLocation SCENE = tex("scene"), CAMP = tex("camp"), PLANET = tex("planet"), CREST = tex("crest");
    private static final ResourceLocation PRIMARY_SPRITE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "widget/button_primary");
    private static final ResourceLocation PRIMARY_HOVER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "widget/button_primary_highlighted");

    static final int INK = 0xFF2A1A0E, MAROON = 0xFF6E1F24, OFF_TEXT = 0xFF4A4334, CREAM = 0xFFF4EAD0, CARD = 0xFFF1E6C8,
            GOLD = 0xFFE8B84A, GOLD_D = 0xFFA87818, TEAL = 0xFF38B0A0, TEAL_D = 0xFF1F7A70, PANEL = 0xFF3A2616,
            WOOD = 0xFF8A5A30, WELL = 0xFF1E140A, WASH = 0x66140C06, DIM = 0x9E140C06;

    /** The one main action per screen, by its label's translation key, best first. */
    private static final List<String> PRIMARY_KEYS = List.of("menu.returnToGame", "selectWorld.select", "selectServer.select",
            "selectWorld.create", "gui.done");
    private static final Set<AbstractButton> PRIMARY = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Screen, State> STATES = new WeakHashMap<>();
    /** Widgets moved left on list screens, with the x they were given, so a layout pass that resets them is redone. */
    private static final Map<AbstractWidget, Integer> SHIFTED = new WeakHashMap<>();
    private static final Map<Screen, Integer> MOVED_BY = new WeakHashMap<>();
    private static final Map<String, String> STAGE_NOTES = new HashMap<>();

    /** What a screen's title is and where vanilla draws it when it isn't a widget. */
    private static final class State {
        StringWidget title;
        int drawnTitleY = -1;
    }

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/title/" + name + ".png");
    }

    /** Whether the menus wear the title look at all: the client setting {@code menuSkin}, on unless turned off. */
    public static boolean on() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaClientConfig.MENU_SKIN);
    }

    static Kind kind(Screen s) {
        if (s == null || !on() || s instanceof PrimordiaTitleScreen) return null;
        if (Minecraft.getInstance().level != null) {
            boolean menu = s instanceof PauseScreen || s instanceof OptionsScreen || s instanceof OptionsSubScreen
                    || s instanceof PackSelectionScreen || s instanceof ShareToLanScreen;
            return menu ? Kind.INGAME : null;
        }
        if (s instanceof SelectWorldScreen || s instanceof JoinMultiplayerScreen || s instanceof PackSelectionScreen
                || s instanceof LanguageSelectScreen) return Kind.LIST;
        if (s instanceof OptionsScreen || s instanceof OptionsSubScreen) return Kind.SETTINGS;
        return Kind.OTHER;
    }

    // ---- events -------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post e) {
        Screen s = e.getScreen();
        pickPrimary(s);
        Kind k = kind(s);
        if (k == null || k == Kind.OTHER) return;
        State st = new State();
        for (var c : s.children()) {
            if (c instanceof StringWidget sw && sw.getMessage().equals(s.getTitle())) {
                st.title = sw;
                if (k == Kind.INGAME) sw.setColor(CREAM);
                else sw.visible = false;   // the header tab carries the title instead
                break;
            }
        }
        if (k == Kind.INGAME && st.title != null) {
            // The pause menu pins its title at y 40 while its buttons sit a quarter of the way down, so on a tall
            // window the panel framed a big empty gap. Bring the title down to just above the buttons.
            int top = Integer.MAX_VALUE;
            for (var c : s.children()) {
                if (c instanceof AbstractWidget w && w.visible && w != st.title) top = Math.min(top, w.getY());
            }
            if (top != Integer.MAX_VALUE && top - st.title.getY() > 24) st.title.setY(top - 20);
        }
        if (s instanceof SelectWorldScreen) st.drawnTitleY = 8;
        if (s instanceof JoinMultiplayerScreen) st.drawnTitleY = 20;
        STATES.put(s, st);
    }

    @SubscribeEvent
    public static void beforeRender(ScreenEvent.Render.Pre e) {
        if (kind(e.getScreen()) == Kind.LIST) moveLeft(e.getScreen());
    }

    @SubscribeEvent
    public static void background(ScreenEvent.BackgroundRendered e) {
        Screen s = e.getScreen();
        Kind k = kind(s);
        if (k == null) return;
        GuiGraphics g = e.getGuiGraphics();
        backdrop(g, k, s.width, s.height);
        Box p = panel(s, k);
        if (p != null) drawPanel(g, p);
    }

    @SubscribeEvent
    public static void afterRender(ScreenEvent.Render.Post e) {
        Screen s = e.getScreen();
        Kind k = kind(s);
        State st = STATES.get(s);
        if (k == null || k == Kind.OTHER || st == null) return;
        GuiGraphics g = e.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        Box p = panel(s, k);
        if (p == null) return;
        Component title = s.getTitle();
        if (st.drawnTitleY >= 0) {
            // Vanilla draws this title itself, centred; paint over it with what lies beneath.
            // Vanilla's title text is still batched, and shadowed text sits a little above z 0 (the font lifts the
            // face over its shadow), so draw it now and paint over it from higher up; otherwise it shows through.
            g.flush();
            int tw = font.width(title);
            int x0 = s.width / 2 - tw / 2 - 2, y0 = st.drawnTitleY - 1;
            g.pose().pushPose();
            g.pose().translate(0, 0, 1);
            RenderSystem.disableDepthTest();
            g.enableScissor(x0, y0, x0 + tw + 4, y0 + 11);
            backdrop(g, k, s.width, s.height);
            drawPanel(g, p);
            g.flush();
            g.disableScissor();
            RenderSystem.enableDepthTest();
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 1);
        switch (k) {
            case SETTINGS -> tab(g, title, p.x + p.w / 2 - (font.width(title) + 24) / 2, p.y, GOLD, GOLD_D);
            case LIST -> tab(g, title, p.x + 10, p.y, TEAL, TEAL_D);
            case INGAME -> {
                if (st.title != null && st.title.visible && st.title.getY() >= 36) {
                    RenderSystem.enableBlend();
                    g.blit(CREST, s.width / 2 - 16, st.title.getY() - 36, 0, 0, 32, 32, 32, 32);
                    RenderSystem.disableBlend();
                }
            }
            default -> {}
        }
        g.pose().popPose();
    }

    /** Tooltips in the menus: ink with a teal rim. Item tooltips in game keep their own colours. */
    @SubscribeEvent
    public static void tooltip(RenderTooltipEvent.Color e) {
        Screen s = Minecraft.getInstance().screen;
        if (s == null || s instanceof AbstractContainerScreen<?> || kind(s) == null && !(s instanceof PrimordiaTitleScreen)) return;
        e.setBackground(0xF01E140A);
        e.setBorderStart(TEAL);
        e.setBorderEnd(TEAL_D);
    }

    // ---- widgets (called from the mixins) ------------------------------------------------------------------------

    private static void pickPrimary(Screen s) {
        if (!on()) {
            PRIMARY.clear();
            return;
        }
        AbstractButton best = null;
        int bestRank = PRIMARY_KEYS.size();
        for (var c : s.children()) {
            if (c instanceof AbstractButton b && b.getMessage().getContents() instanceof TranslatableContents t) {
                int rank = PRIMARY_KEYS.indexOf(t.getKey());
                if (rank >= 0 && rank < bestRank) {
                    best = b;
                    bestRank = rank;
                }
            }
        }
        if (best != null) PRIMARY.add(best);
    }

    public static ResourceLocation buttonSprite(AbstractButton b, ResourceLocation sprite) {
        if (!on() || !PRIMARY.contains(b) || !"minecraft".equals(sprite.getNamespace())) return sprite;
        return switch (sprite.getPath()) {
            case "widget/button" -> PRIMARY_SPRITE;
            case "widget/button_highlighted" -> PRIMARY_HOVER;
            default -> sprite;
        };
    }

    private static final Map<Class<?>, Boolean> OWN_LABEL = new HashMap<>();

    /**
     * Draws a vanilla-style button's label in the title look, unshadowed. Returns false (leave it to the button) when
     * the label isn't vanilla's default colour or the button draws its label itself.
     */
    public static boolean buttonLabel(AbstractButton b, GuiGraphics g, net.minecraft.client.gui.Font font, int colour) {
        int c = buttonText(b, colour);
        if (c == colour) return false;
        boolean own = OWN_LABEL.computeIfAbsent(b.getClass(), k -> {
            try {
                return k.getMethod("renderString", GuiGraphics.class, net.minecraft.client.gui.Font.class, int.class).getDeclaringClass() != AbstractButton.class;
            } catch (ReflectiveOperationException e) {
                return true;
            }
        });
        if (own) return false;
        label(g, font, b.getMessage(), b.getX() + 2, b.getY(), b.getRight() - 2, b.getBottom(), c);
        return true;
    }

    public static boolean sliderLabel(AbstractSliderButton s, GuiGraphics g, net.minecraft.client.gui.Font font, int inset, int colour) {
        int c = darkText(colour);
        if (c == colour) return false;
        label(g, font, s.getMessage(), s.getX() + inset, s.getY(), s.getRight() - inset, s.getBottom(), c);
        return true;
    }

    /** Vanilla's scrolling label (centred, or sliding to and fro when too long), without the drop shadow. */
    private static void label(GuiGraphics g, net.minecraft.client.gui.Font font, Component text, int minX, int minY, int maxX, int maxY, int colour) {
        int tw = font.width(text);
        int y = (minY + maxY - 9) / 2 + 1;
        int room = maxX - minX;
        if (tw > room) {
            int over = tw - room;
            double secs = Util.getMillis() / 1000.0;
            double period = Math.max(over * 0.5, 3.0);
            double k = Math.sin(Math.PI / 2 * Math.cos(Math.PI * 2 * secs / period)) / 2.0 + 0.5;
            g.enableScissor(minX, minY, maxX, maxY);
            g.drawString(font, text, minX - (int) Mth.lerp(k, 0.0, over), y, colour, false);
            g.disableScissor();
        } else {
            int cx = Mth.clamp((minX + maxX) / 2, minX + tw / 2, maxX - tw / 2);
            g.drawString(font, text, cx - tw / 2, y, colour, false);
        }
    }

    public static int buttonText(AbstractButton b, int colour) {
        if (!on()) return colour;
        int rgb = colour & 0xFFFFFF, a = colour & 0xFF000000;
        if (rgb == 0xFFFFFF) return a | ((PRIMARY.contains(b) && b.active ? INK : MAROON) & 0xFFFFFF);
        if (rgb == 0xA0A0A0) return a | (OFF_TEXT & 0xFFFFFF);
        return colour;
    }

    public static int darkText(int colour) {
        if (!on()) return colour;
        int rgb = colour & 0xFFFFFF, a = colour & 0xFF000000;
        if (rgb == 0xFFFFFF) return a | (INK & 0xFFFFFF);
        if (rgb == 0xA0A0A0) return a | (OFF_TEXT & 0xFFFFFF);
        return colour;
    }

    public static void sliderFill(GuiGraphics g, AbstractSliderButton s, double value) {
        if (!on()) return;
        int x = s.getX(), y = s.getY(), h = s.getHeight();
        int right = x + (int) (value * (s.getWidth() - 8)) + 4;
        if (right <= x + 1) return;
        g.fill(x + 1, y + 1, right, y + h - 2, GOLD);
        g.fill(x + 1, y + h - 2, right, y + h - 1, GOLD_D);
    }

    /** "Survival Mode, ..." becomes "Tribe stage, Survival Mode, ..." (first, so a narrow row still shows it) when the world's folder has a stage note. */
    public static Component withStage(Component info, LevelSummary summary) {
        String key = summary.getLevelId() + "@" + summary.getLastPlayed();
        String stage = STAGE_NOTES.computeIfAbsent(key, k -> readStage(summary.getLevelId()));
        if (stage.isEmpty()) return info;
        return Stage.byId(stage).filter(Stage::playable)
                .<Component>map(st -> Component.literal(Tidepool.tr("menu.stage", st.title()) + ", ").append(info))
                .orElse(info);
    }

    private static String readStage(String levelId) {
        try {
            Path file = Minecraft.getInstance().getLevelSource().getBaseDir().resolve(levelId).resolve(WorldStageNote.FILE);
            return Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8).trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    // ---- layout ---------------------------------------------------------------------------------------------------

    private record Box(int x, int y, int w, int h) {}

    /** The panel around a screen's widgets (lists by their rows), or null if there is nothing to frame. */
    private static Box panel(Screen s, Kind k) {
        if (k == Kind.OTHER) return null;
        State st = STATES.get(s);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE;
        int count = 0;
        for (var c : s.children()) {
            if (!(c instanceof AbstractWidget w) || !w.visible) continue;
            int l, t, r, b;
            if (w instanceof AbstractSelectionList<?> list) {
                l = list.getRowLeft() - 4;
                r = list.getRowRight() + 12;
                t = list.getY();
                b = list.getBottom();
            } else if (w instanceof StringWidget sw) {
                int tw = Minecraft.getInstance().font.width(sw.getMessage());
                l = sw.getX() + (sw.getWidth() - tw) / 2;
                r = l + tw;
                t = sw.getY();
                b = sw.getY() + 9;
            } else {
                l = w.getX();
                r = w.getRight();
                t = w.getY();
                b = w.getBottom();
            }
            if (st == null || w != st.title) count++;
            x0 = Math.min(x0, l);
            y0 = Math.min(y0, t);
            x1 = Math.max(x1, r);
            y1 = Math.max(y1, b);
        }
        if (count == 0) return null;
        int top = k == Kind.INGAME ? 8 : 10;
        x0 = Math.max(2, x0 - 8);
        x1 = Math.min(s.width - 2, x1 + 8);
        y0 = Math.max(k == Kind.INGAME ? 2 : 10, y0 - top);
        y1 = Math.min(s.height - 2, y1 + 6);
        return new Box(x0, y0, x1 - x0, y1 - y0);
    }

    /**
     * List screens put their panel on the left and leave the planet in view on the right, when the window is wide
     * enough. Vanilla lays them out centred, and some re-lay out on resize, so this runs every frame and redoes any
     * widget whose position was reset.
     */
    private static void moveLeft(Screen s) {
        int prevDx = MOVED_BY.getOrDefault(s, 0);
        int span = 0;
        for (var c : s.children()) {
            if (c instanceof AbstractSelectionList<?> list && (list.getWidth() >= s.width - 4 || SHIFTED.containsKey(list))) {
                span = Math.max(span, list.getRowWidth() + 24);
            } else if (c instanceof AbstractWidget w && !(c instanceof StringWidget)) {
                Integer done = SHIFTED.get(w);
                int x = done != null && w.getX() == done ? w.getX() - prevDx : w.getX();   // where vanilla put it
                span = Math.max(span, Math.abs(x + w.getWidth() / 2 - s.width / 2) * 2 + w.getWidth());
            }
        }
        int panelW = span + 16;
        // Too narrow to leave the planet in view: stay centred, but still fit the lists to the panel.
        int dx = s.width - panelW - 20 < 120 ? 0 : 12 + panelW / 2 - s.width / 2;
        MOVED_BY.put(s, dx);
        for (var c : s.children()) {
            if (!(c instanceof AbstractWidget w)) continue;
            if (w instanceof AbstractSelectionList<?> list && (list.getWidth() >= s.width - 4 || SHIFTED.containsKey(list))) {
                int lx = s.width / 2 + dx - span / 2;
                if (list.getWidth() != span || list.getX() != lx) {
                    list.setWidth(span);
                    list.setX(lx);
                }
                SHIFTED.put(list, lx);
                continue;
            }
            Integer done = SHIFTED.get(w);
            if (dx != 0 && (done == null || w.getX() != done)) {
                int nx = w.getX() + dx;
                w.setX(nx);
                SHIFTED.put(w, nx);
            }
        }
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    private static void backdrop(GuiGraphics g, Kind k, int width, int height) {
        switch (k) {
            case OTHER -> {
                cover(g, SCENE, 400, 180, width, height, 0, true);
                g.fill(0, 0, width, height, WASH);
            }
            case SETTINGS -> {
                cover(g, CAMP, 160, 90, width, height, 0.5, false);
                g.fill(0, 0, width, height, WASH);
            }
            case LIST -> cover(g, PLANET, 320, 180, width, height, 1.0, false);
            case INGAME -> g.fill(0, 0, width, height, DIM);
        }
    }

    private static void drawPanel(GuiGraphics g, Box p) {
        g.fill(p.x - 1, p.y - 1, p.x + p.w + 1, p.y + p.h + 1, WOOD);
        g.fill(p.x, p.y, p.x + p.w, p.y + p.h, INK);
        g.fill(p.x + 1, p.y + 1, p.x + p.w - 1, p.y + p.h - 1, PANEL);
    }

    /** A title tab straddling the panel's top edge: dark rim, flat face, darker shade along its bottom. */
    private static void tab(GuiGraphics g, Component title, int x, int panelTop, int face, int shade) {
        var font = Minecraft.getInstance().font;
        int w = font.width(title) + 24, h = 16, y = panelTop - 9;
        g.fill(x, y, x + w, y + h, INK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, shade);
        g.drawString(font, title, x + 12, y + 4, INK, false);
    }

    /**
     * Pixel art filling the window at a whole number of screen pixels per art pixel, ground on the bottom edge.
     * {@code anchor} picks which part shows when it is wider than the window (0 left, 1 right); {@code pan} sweeps
     * across instead, once every two minutes there and back.
     */
    static void cover(GuiGraphics g, ResourceLocation tex, int tw, int th, int width, int height, double anchor, boolean pan) {
        var window = Minecraft.getInstance().getWindow();
        int winW = window.getWidth(), winH = window.getHeight();
        double gui = window.getGuiScale();
        int px = Math.max(1, Math.max(Mth.ceil(winH / (double) th), Mth.ceil(winW / (double) tw)));
        int spare = tw * px - winW;
        double along = anchor;
        if (pan) {
            double t = (Util.getMillis() / 1000.0) % 120.0 / 120.0;
            along = 0.5 - 0.5 * Math.cos(t * Math.PI * 2);
        }
        int offX = -(int) Math.round(spare * along);
        int offY = winH - th * px;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(offX / gui, offY / gui, 0);
        pose.scale((float) (px / gui), (float) (px / gui), 1);
        g.blit(tex, 0, 0, 0, 0, tw, th, tw, th);
        pose.popPose();
    }
}
