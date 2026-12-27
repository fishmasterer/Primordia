package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.social.Feeling;
import dev.primordia.neoforge.client.ui.CityBar;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Town Hall's screen, on the camp skin like the Totem's. Before founding: "Found a town", with what comes with you,
 * what changes, the style from tribe play, the checklist and the town's name (mock-up 01-found-a-town.png). After: two
 * pages that are opened from the town's sheet ({@link TownSheetScreen}), its look and what its stores hold.
 */
public class TownHallScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226;
    /** Green and red dark enough to read on the camp's tan cards (Tidepool's are made for dark panels). */
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A;

    private OpenTownHallPayload hall;
    private EditBox name;
    /** Showing the looks and colours the town can be built in, and the ones picked so far (null: the town's own). */
    private boolean palette;
    private TownDress.Choice picked;
    /** The page shown (a page opened from the town's sheet); {@link #palette} follows it. */
    private String page = dev.primordia.neoforge.civ.HallDoors.GOODS;
    private static final int SWATCH = 12;
    /** The look buttons' rows on the Look page, short enough to leave the note room under the way back. */
    private static final int LOOK_ROW = 18;
    static final int GAP = 4;

    public TownHallScreen(OpenTownHallPayload hall) {
        super(Component.literal("Town Hall"));
        this.hall = hall;
        if (hall.founded()) {
            TownTabs.at(hall.pos()); // the town's pages open from here (HallDoors)
        }
    }

    /** Opens the screen, or refreshes it in place if it's already open for this Hall. */
    static void open(OpenTownHallPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownHallScreen s && s.hall.pos().equals(msg.pos()) && s.hall.founded() == msg.founded()) {
            s.hall = msg;
            String asked = TownTabs.takeAsked();
            if (dev.primordia.neoforge.civ.HallDoors.HALL_PAGES.contains(asked)) s.page(asked);
            s.rebuildWidgets();
        } else {
            TownHallScreen s = new TownHallScreen(msg);
            String asked = TownTabs.takeAsked(); // a page asked for from another of the town's screens
            if (dev.primordia.neoforge.civ.HallDoors.HALL_PAGES.contains(asked)) s.page(asked);
            mc.setScreen(s);
        }
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    /** Sets the page, and the views that follow it. */
    private void page(String p) {
        page = p;
        palette = p.equals(dev.primordia.neoforge.civ.HallDoors.LOOK);
        if (!palette) picked = null;
    }

    /** Where a founded town's page starts: under the way back to its sheet. */
    private int top(Tidepool.Rect f) {
        return f.y() + TownTabs.TOP;
    }

    /** The height of a page's cards, from {@link #top} to above the bottom row. */
    private int bodyH(Tidepool.Rect f) {
        return f.bottom() - 36 - top(f);
    }

    private void send(int action, String text) {
        PacketDistributor.sendToServer(new TownHallActionPayload(hall.pos(), action, text == null ? "" : text));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        String typed = name != null ? name.getValue() : hall.name();
        int colW = (f.w() - 16) / 3, colX = f.x() + 8 + 2 * colW;
        if (!hall.founded()) {
            name = addRenderableWidget(new EditBox(font, colX + 8, f.y() + 140, colW - 16, 16, Component.literal(Tidepool.tr("town.name"))));
            name.setMaxLength(TownRules.MAX_NAME);
            name.setValue(typed);
            // The look and colour the town starts in.
            TownDress.Choice c = choice();
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.look.is", c.look().displayName), b -> {
                CityKit.Look next = CityKit.Look.values()[(choice().look().ordinal() + 1) % CityKit.Look.values().length];
                pick(new TownDress.Choice(next, next.defaultColour));
            }, colX + 8, f.y() + 24 + 64, colW - 16).theme(T));
            swatches(colX + 8, f.y() + 24 + 64 + Tidepool.BUTTON_H + 4, (colW - 16) / TownForms.COLOURS.size());
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.not_yet"), b -> onClose(), f.right() - 12 - 110 - 6 - 70, f.bottom() - 28, 70).theme(T));
            var found = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.found")), b -> {
                send(TownHallActionPayload.FOUND, name.getValue() + "\t" + choice().write());
                onClose();
            }).bounds(f.right() - 12 - 110, f.bottom() - 28, 110, Tidepool.BUTTON_H).theme(T).primary().build());
            found.active = hall.refusal().isEmpty();
            return;
        }
        addRenderableWidget(TownTabs.back(f.x() + 12, f.y()));
        int bx = f.x() + 12, by = f.bottom() - 30;
        if (palette) initPalette(f, bx, by);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, hall.founded() ? TownTabs.pageLabel(page) : Tidepool.tr("town.found_title"), f.cx(), f.y() + 4);
        if (!hall.founded()) renderFounding(g, f);
        else if (palette) renderPalette(g, f);
        else renderGoods(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (!hall.founded() || palette) return;
        String tip = goodAt(f, mouseX, mouseY);
        if (tip != null) T.tooltip(g, font, java.util.List.of(Tidepool.tr("town.tip." + tip).split("\\|")), mouseX, mouseY, width, height);
    }

    /** Which good's column the mouse is over on the Goods page, for its "where this comes from" tooltip. */
    private String goodAt(Tidepool.Rect f, int mx, int my) {
        int gy = top(f), x = f.x() + 12, w = f.w() - 24;
        if (my >= gy + 14 && my < gy + 46 && mx >= x + 6 && !hall.goods().isEmpty()) {
            int i = (mx - x - 6) / Math.max(1, (w - 12) / hall.goods().size());
            if (i < hall.goods().size()) return known(hall.goods().get(i).id());
        }
        return null;
    }

    private static String known(String id) {
        return java.util.List.of("food", "materials", "money").contains(id) ? id : null;
    }

    /** Draws {@code text} wrapped to {@code w}, one line per "\n" paragraph, and returns the y under it. */
    private int wrap(GuiGraphics g, String text, int x, int y, int w, int colour) {
        return wrap(g, text, x, y, w, colour, Integer.MAX_VALUE);
    }

    /** The same, as far as the lines start above {@code bottom}. */
    private int wrap(GuiGraphics g, String text, int x, int y, int w, int colour, int bottom) {
        for (String para : text.split("\n"))
            for (var line : font.split(Component.literal(para), w)) {
                if (y >= bottom) return y;
                g.drawString(font, line, x, y, colour, false);
                y += 10;
            }
        return y;
    }

    private void renderFounding(GuiGraphics g, Tidepool.Rect f) {
        int colW = (f.w() - 16) / 3, top = f.y() + 24, colH = f.h() - 24 - 36, tw = colW - 16;
        int x0 = f.x() + 8, x1 = x0 + colW, x2 = x1 + colW;

        // Left: the style from tribe play.
        T.card(g, x0 + 2, top, colW - 4, colH);
        T.heading(g, font, Tidepool.tr("town.style"), x0 + 8, top + 4, tw);
        g.drawString(font, hall.style(), x0 + 8, top + 18, T.head(), false);
        int y = wrap(g, hall.perk(), x0 + 8, top + 30, tw, GOOD);
        wrap(g, Tidepool.tr("town.style_note"), x0 + 8, y + 6, tw, T.cardMuted());

        // Middle: what comes with you and what changes.
        T.card(g, x1 + 2, top, colW - 4, colH);
        y = top + 4;
        T.heading(g, font, Tidepool.tr("town.comes_with"), x1 + 8, y, tw);
        y += 14;
        y = wrap(g, Tidepool.tr("town.with_citizens", hall.citizens()), x1 + 8, y, tw, T.cardText());
        y = wrap(g, Tidepool.tr("town.with_roles"), x1 + 8, y, tw, T.cardText());
        y = wrap(g, Tidepool.tr("town.with_huts", hall.huts()), x1 + 8, y, tw, T.cardText());
        y += 5;
        T.heading(g, font, Tidepool.tr("town.changes"), x1 + 8, y, tw);
        y += 14;
        y = wrap(g, Tidepool.tr("town.with_land", hall.claimFrom(), hall.claimTo()), x1 + 8, y, tw, T.cardText());
        y = wrap(g, Tidepool.tr("town.with_stage"), x1 + 8, y, tw, T.cardText());
        wrap(g, Tidepool.tr("town.raids"), x1 + 8, y, tw, BAD);

        // Right: the checklist and the name.
        T.card(g, x2 + 2, top, colW - 4, colH);
        y = top + 4;
        T.heading(g, font, Tidepool.tr("town.ready"), x2 + 8, y, tw);
        y += 14;
        for (var c : hall.checks()) {
            String mark = Tidepool.tr(c.met() ? "town.yes" : "town.no");
            g.drawString(font, Tidepool.fit(font, c.label(), tw - font.width(mark) - 4), x2 + 8, y, T.cardText(), false);
            g.drawString(font, mark, x2 + colW - 8 - font.width(mark), y, c.met() ? GOOD : BAD, false);
            y += 11;
        }
        g.drawString(font, Tidepool.tr("town.name"), x2 + 8, top + 104, T.cardText(), false); // the name box sits under this line

        int fy = f.bottom() - 26;
        if (hall.refusal().isEmpty()) g.drawString(font, Tidepool.tr("town.cost"), f.x() + 14, fy + 4, T.text(), false);
        else wrap(g, hall.refusal(), f.x() + 14, fy - 1, f.w() - 220, BAD);
    }

    /**
     * The Goods page: one column per good with today's Town Chest intake as a bar against its cap, and under it where
     * each comes from (the lines of its tooltip).
     */
    private void renderGoods(GuiGraphics g, Tidepool.Rect f) {
        int x = f.x() + 12, w = f.w() - 24, gy = top(f), gh = 48;
        T.card(g, x, gy, w, gh);
        T.heading(g, font, Tidepool.tr("town.goods"), x + 6, gy + 4, w - 12);
        int n = Math.max(1, hall.goods().size()), colW = (w - 12) / n;
        for (int i = 0; i < hall.goods().size(); i++) {
            var good = hall.goods().get(i);
            int cx = x + 6 + i * colW, bw = colW - 12;
            g.drawString(font, Tidepool.tr("town.good." + good.id(), Tidepool.number((int) Math.min(good.amount(), Integer.MAX_VALUE))), cx, gy + 17, T.head(), false);
            g.fill(cx, gy + 29, cx + bw, gy + 33, 0x55000000);
            int filled = good.cap() <= 0 ? 0 : (int) Math.round(bw * Math.min(1.0, good.today() / (double) good.cap()));
            g.fill(cx, gy + 29, cx + filled, gy + 33, good.today() >= good.cap() && good.cap() > 0 ? BAD : GOOD);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.today", good.today(), good.cap()), bw), cx, gy + 37, T.cardText(), false);
        }
        int wy = gy + gh + 6, wh = f.bottom() - 12 - wy;
        T.card(g, x, wy, w, wh);
        T.heading(g, font, Tidepool.tr("town.goods_from"), x + 6, wy + 4, w - 12);
        for (int i = 0; i < hall.goods().size(); i++) {
            String id = known(hall.goods().get(i).id());
            if (id == null) continue;
            String[] lines = Tidepool.tr("town.tip." + id).split("\\|");
            int cx = x + 6 + i * colW, y = wy + 18;
            for (int l = 1; l < lines.length && y < wy + wh - 10; l++) y = wrap(g, lines[l], cx, y, colW - 10, T.cardText(), wy + wh - 9);
        }
    }

    // ---- the palette ----------------------------------------------------------------------------------------------

    /** The town's look and colour, or the usual ones before it is founded. */
    private TownDress.Choice own() {
        return TownDress.Choice.read(hall.look()).orElse(TownDress.Choice.USUAL);
    }

    private TownDress.Choice choice() {
        return picked == null ? own() : picked;
    }

    private void pick(TownDress.Choice c) {
        picked = c;
        rebuildWidgets();
    }

    /** A row of the eight colours, the picked one framed. */
    private void swatches(int x, int y, int step) {
        for (int i = 0; i < TownForms.COLOURS.size(); i++) addRenderableWidget(new Swatch(x + i * step, y, TownForms.COLOURS.get(i)));
    }

    private final class Swatch extends AbstractButton {
        private final String colour;

        Swatch(int x, int y, String colour) {
            super(x, y, SWATCH, SWATCH, Component.translatable("color.minecraft." + colour));
            this.colour = colour;
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(getMessage()));
        }

        @Override
        public void onPress() {
            pick(choice().withLook(choice().look(), colour));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean on = choice().colour().equals(colour);
            g.fill(getX(), getY(), getX() + width, getY() + height, on ? T.head() : isHoveredOrFocused() ? T.cardText() : 0xFF6E604A);
            int in = on ? 2 : 1;
            g.fill(getX() + in, getY() + in, getX() + width - in, getY() + height - in,
                    0xFF000000 | net.minecraft.world.item.DyeColor.byName(colour, net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    private void initPalette(Tidepool.Rect f, int bx, int by) {
        int half = (f.w() - 24 - 8) / 2, bw = (half - 12 - GAP) / 2, x = f.x() + 18, y = top(f) + 18;
        for (CityKit.Look l : CityKit.Look.values()) {
            int i = l.ordinal();
            var button = addRenderableWidget(TidepoolButton.of(Component.literal(l.displayName), b -> pick(choice().withLook(l, l.defaultColour)),
                    x + (i % 2) * (bw + GAP), y + (i / 2) * LOOK_ROW, bw, LOOK_ROW - 2).theme(T));
            button.active = choice().look() != l;
        }
        swatches(x, y + 3 * LOOK_ROW + 15, (half - 12) / TownForms.COLOURS.size());
        if (!land().isEmpty()) {
            boolean on = choice().land();
            addRenderableWidget(TidepoolButton.of(Component.literal((on ? "\u2611 " : "\u2610 ") + Tidepool.tr("town.look.land")), b -> pick(choice().withLand(!on)),
                    bx, by, half, Tidepool.BUTTON_H).theme(T)); // in the bottom row: the card is full on the smallest screen
        }
        int cost = own().cost(choice());
        boolean changed = !choice().equals(own());
        var go = addRenderableWidget(TidepoolButton.tide(Component.literal(!changed ? Tidepool.tr("town.look.rebuild_none") : cost == 0 ? Tidepool.tr("town.look.rebuild_free") : Tidepool.tr("town.look.rebuild", Tidepool.number(cost))), b -> {
            send(TownHallActionPayload.PALETTE, choice().write());
            picked = null;
        }).bounds(f.right() - 12 - 130, by, 130, Tidepool.BUTTON_H).theme(T).primary().build());
        go.active = hall.paints() && changed && money() >= cost;
    }

    private String biome() {
        return minecraft == null || minecraft.level == null ? "" : minecraft.level.getBiome(hall.pos()).unwrapKey().map(k -> k.location().toString()).orElse("");
    }

    /** The land whose style the town may build in, or "" where there is none. By the biome: the server goes by the name saved with the town, the same one as long as no biome changes its land. */
    private String land() {
        return minecraft == null || minecraft.level == null ? "" : dev.primordia.neoforge.civ.TownBuildings.landAt(minecraft.level, hall.pos());
    }

    private long money() {
        return hall.goods().stream().filter(g -> g.id().equals("money")).mapToLong(OpenTownHallPayload.Good::amount).findFirst().orElse(0);
    }

    /** Left: the six looks, the colours, and what a change does. Right: a House in the one picked. */
    private void renderPalette(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, half = (f.w() - 24 - 8) / 2, h = bodyH(f), rx = x + half + 8;
        T.card(g, x, top, half, h);
        T.heading(g, font, Tidepool.tr("town.look.title"), x + 6, top + 4, half - 12);
        int y = top + 18 + 3 * LOOK_ROW + 3;
        g.drawString(font, Tidepool.tr("town.look.colour", Component.translatable("color.minecraft." + choice().colour()).getString()), x + 6, y, T.head(), false);
        int cost = own().cost(choice());
        boolean poor = cost > money();
        wrap(g, !hall.paints() ? Tidepool.tr("town.look.leader") : poor ? Tidepool.tr("town.look.short", Tidepool.number(cost), Tidepool.number((int) money())) : Tidepool.tr("town.look.note"),
                x + 6, y + 12 + SWATCH + 6, half - 12, poor && hall.paints() ? BAD : T.cardText());
        T.card(g, rx, top, half, h);
        T.heading(g, font, Tidepool.tr("town.look.house", choice().look().displayName), rx + 6, top + 4, half - 12);
        String palette = choice().land() && !land().isEmpty() ? TownForms.paletteOn(land(), choice().look(), choice().colour())
                : TownForms.paletteIn(biome(), choice().look(), choice().colour());
        var form = new TownForms.Form(TownBuilding.HOUSE, palette, false, 1, TownForms.STOREYS);
        dev.primordia.neoforge.work.Blueprints.get(form.id()).ifPresent(bp -> BlueprintPreview.render(g, bp, rx + 4, top + 16, half - 8, h - 20, BlueprintPreview.yaw(0)));
    }
}
