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
 * what changes, the style from tribe play, the checklist and the town's name (mock-up 01-found-a-town.png). After: the
 * town's name, style and citizens, and renaming for its leader. Information only, as section 10 of the civilization
 * research asks; orders are given in the world, not here.
 */
public class TownHallScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226;
    /** Green and red dark enough to read on the camp's tan cards (Tidepool's are made for dark panels). */
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A;
    /** Height of the two top cards on the founded screen. */
    private static final int CARD_H = 96;

    private OpenTownHallPayload hall;
    private EditBox name;
    /** Showing the ledger of held cities instead of the town (research 13.1). */
    private boolean ledger;
    /** Showing how the citizens feel and why. */
    private boolean mood;
    /** Showing the looks and colours the town can be built in, and the ones picked so far (null: the town's own). */
    private boolean palette;
    private TownDress.Choice picked;
    /** The page shown (Town Hall design: the Hall's tabs and their pages); {@link #ledger}, {@link #mood} and {@link #palette} follow it. */
    private String page = dev.primordia.neoforge.civ.HallDoors.OVERVIEW;
    private static final int LOOK_W = 78, SWATCH = 12;
    /** The look buttons' rows on the Look page, short enough to leave the note room under the tab rows. */
    private static final int LOOK_ROW = 18;
    private static final int MOOD_ROW = 12, PARTY_W = 90;
    private static final int ROW_H = 20;
    /** The bottom row's button widths and the gap between them; the name box takes the rest (at least 84 wide). */
    static final int CITIES_W = 64, CITIZENS_W = 56, TOWNS_W = 44, BLUEPRINT_W = 58, RENAME_W = 50, GAP = 4;

    public TownHallScreen(OpenTownHallPayload hall) {
        super(Component.literal("Town Hall"));
        this.hall = hall;
        if (hall.founded()) {
            TownTabs.at(hall.pos()); // the town's tabs open from here (HallDoors)
            TownTabs.named(hall.name());
        }
    }

    /** Set by the planner: the next Hall screen opens on its looks and colours. */
    static boolean onLooks;

    /** Opens the screen, or refreshes it in place if it's already open for this Hall. */
    static void open(OpenTownHallPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownHallScreen s && s.hall.pos().equals(msg.pos()) && s.hall.founded() == msg.founded()) {
            s.hall = msg;
            s.rebuildWidgets();
        } else {
            TownHallScreen s = new TownHallScreen(msg);
            String asked = TownTabs.takeAsked(); // a page asked for from another of the town's screens
            if (onLooks && !msg.look().isEmpty()) asked = dev.primordia.neoforge.civ.HallDoors.LOOK;
            onLooks = false;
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
        ledger = p.equals(dev.primordia.neoforge.civ.HallDoors.CITIES);
        mood = p.equals(dev.primordia.neoforge.civ.HallDoors.MOOD);
        palette = p.equals(dev.primordia.neoforge.civ.HallDoors.LOOK);
        if (!palette) picked = null;
    }

    /** Opens one of the Hall's own pages in place. */
    private void show(String p) {
        TownTabs.saw(p);
        page(p);
        rebuildWidgets();
    }

    /** Where a founded town's page starts: under the tab row, and the page row when its tab has pages. */
    private int top(Tidepool.Rect f) {
        return f.y() + TownTabs.top(page);
    }

    /** The height of a page's cards, from {@link #top} to above the bottom row. */
    private int bodyH(Tidepool.Rect f) {
        return f.bottom() - 36 - top(f);
    }

    /** Held cities shown at once on the Cities page. */
    private int ledgerRows(Tidepool.Rect f) {
        return Math.max(1, (bodyH(f) - 28) / ROW_H);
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
        // Offers from saved tribes wait at the top right, only while there are some.
        if (hall.offers() > 0)
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.offers", hall.offers())), b -> send(TownHallActionPayload.OFFERS, ""))
                    .bounds(f.right() - 12 - 72, f.y() + 4, 72, 14).theme(T).primary().build()); // short: the tab row is under it
        // The town's fund at the top left, once there is money about.
        if (MoneyClient.used())
            addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("town.fund")), b -> MoneyScreen.askFund(this), f.x() + 12, f.y() + 4, 72, 14).theme(T));
        // The town's tabs (Town Hall design, Dec 2026): the Hall's own pages here, the rest through the Hall.
        for (var b : TownTabs.buttons(font, f.x() + 12, f.y(), f.w() - 24, page, k -> {
            if (!dev.primordia.neoforge.civ.HallDoors.HALL_PAGES.contains(k)) return false;
            show(k);
            return true;
        })) addRenderableWidget(b);
        int bx = f.x() + 12, by = f.bottom() - 30;
        if (palette) {
            initPalette(f, bx, by);
            return;
        }
        if (mood) {
            if (!hall.mood().shown()) return;
            if (hall.mood().rows().stream().anyMatch(r -> r.source().equals("anthem")))
                addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.anthem"), b -> send(TownHallActionPayload.ANTHEM, ""), bx, by, CITIES_W).theme(T));
            var party = addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.mood.party"), b -> send(TownHallActionPayload.PARTY, ""),
                    f.right() - 12 - PARTY_W, by, PARTY_W).theme(T));
            party.active = hall.mood().may() && hall.mood().partyWait() == 0 && !hall.mood().unrest().equals("riot");
            if (hall.mood().unrest().equals("protest")) {
                var promise = addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.mood.promise_it"), b -> send(TownHallActionPayload.PROMISE, ""),
                        f.right() - 12 - 2 * PARTY_W - GAP, by, PARTY_W).theme(T));
                promise.active = hall.mood().may();
            }
            return;
        }
        if (ledger) {
            int w = f.w() - 24, top = top(f);
            for (int i = 0; i < Math.min(ledgerRows(f), hall.held().size()); i++) {
                var h = hall.held().get(i);
                if (h.focus().isEmpty()) continue;
                addRenderableWidget(TidepoolButton.of(h.focus(), b -> send(TownHallActionPayload.FOCUS, h.id()),
                        f.x() + 12 + w - 6 - 56, top + 16 + i * ROW_H, 56).theme(T));
            }
            return;
        }
        if (page.equals(dev.primordia.neoforge.civ.HallDoors.GOODS)) return;
        // The overview: the bell's button on its card, Mood and Look on the size card, and renaming along the bottom.
        int half = (f.w() - 24 - 8) / 2, top = top(f);
        if (!hall.checks().isEmpty()) {
            var ring = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.ring")), b -> send(TownHallActionPayload.RING, ""))
                    .bounds(f.x() + 18, top + CARD_H - 24, half - 12, Tidepool.BUTTON_H).theme(T).primary().build());
            ring.active = hall.checks().stream().allMatch(OpenTownHallPayload.Check::met);
        }
        int renameX = f.right() - 12 - RENAME_W;
        name = addRenderableWidget(new EditBox(font, bx, f.bottom() - 28, renameX - GAP - bx, 16, Component.literal(Tidepool.tr("town.name"))));
        name.setMaxLength(TownRules.MAX_NAME);
        name.setValue(typed);
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.rename"), b -> send(TownHallActionPayload.RENAME, name.getValue()),
                renameX, by, RENAME_W).theme(T));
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
        T.titlePlate(g, font, hall.founded() ? hall.name() : Tidepool.tr("town.found_title"), f.cx(), f.y() + 4);
        boolean feeling = hall.founded() && !palette && mood && hall.mood().shown();
        boolean goods = hall.founded() && page.equals(dev.primordia.neoforge.civ.HallDoors.GOODS);
        if (!hall.founded()) renderFounding(g, f);
        else if (palette) renderPalette(g, f);
        else if (feeling) renderMood(g, f);
        else if (mood) Tidepool.centred(g, font, Tidepool.tr("town.mood.none"), f.cx(), top(f) + 30, T.muted(), false);
        else if (ledger) renderLedger(g, f);
        else if (goods) renderGoods(g, f);
        else renderTown(g, f, mouseX, mouseY);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (feeling) {
            var tip = moodTip(f, mouseX, mouseY);
            if (!tip.isEmpty()) T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (hall.founded() && ledger) {
            var tip = loyaltyTip(f, mouseX, mouseY);
            if (!tip.isEmpty()) T.tooltip(g, font, tip, mouseX, mouseY, width, height);
        } else if (goods) {
            String tip = goodAt(f, mouseX, mouseY);
            if (tip != null) T.tooltip(g, font, java.util.List.of(Tidepool.tr("town.tip." + tip).split("\\|")), mouseX, mouseY, width, height);
        } else if (hall.founded() && !ledger && !palette && !mood) {
            String tip = tipAt(f, mouseX, mouseY);
            if (tip != null) T.tooltip(g, font, java.util.List.of(Tidepool.tr("town.tip." + tip).split("\\|")), mouseX, mouseY, width, height);
            else for (StatBox b : statBoxes) if (b.r().contains(mouseX, mouseY)) {
                T.tooltip(g, font, b.tip(), mouseX, mouseY, width, height);
                break;
            }
        }
    }

    /**
     * Which good the mouse is over, for its "where this comes from" tooltip (0.26 playtest: "it's unclear how to build
     * wealth, and what is cheer?"): a stockpile column, or a bell line that names the good.
     */
    private String tipAt(Tidepool.Rect f, int mx, int my) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2;
        int i = (my - (top + 18)) / 10;
        if (mx >= x + 6 && mx < x + half - 6 && my >= top + 18 && i < hall.checks().size()) {
            String label = hall.checks().get(i).label().toLowerCase(java.util.Locale.ROOT);
            for (String good : java.util.List.of("cheer", "money", "materials")) if (label.contains(good)) return good;
        }
        return null;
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
        for (String para : text.split("\n"))
            for (var line : font.split(Component.literal(para), w)) {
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

    /** Rows of the "Needs you" list, and how many show. */
    private static final int NEED_ROW = 12, NEEDS_SHOWN = 6;

    /** The "Needs you" lines to show: each its page and its words; welcome lines go once their page has been opened. */
    private java.util.List<String[]> needs() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String line : hall.needs()) {
            String[] f = line.split("\\|", 3);
            if (f.length < 3 || (f[1].startsWith("town.needs.welcome.") && TownTabs.seen(f[0]))) continue;
            out.add(new String[]{f[0], f[2].isEmpty() ? Tidepool.tr(f[1]) : Tidepool.tr(f[1], f[2])});
            if (out.size() == NEEDS_SHOWN) break;
        }
        return out;
    }

    /** A click on a "Needs you" line opens its page. */
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (!hall.founded() || !page.equals(dev.primordia.neoforge.civ.HallDoors.OVERVIEW)) return false;
        Tidepool.Rect f = frame();
        int half = (f.w() - 24 - 8) / 2, rx = f.x() + 12 + half + 8, y = top(f) + 18;
        if (mx < rx || mx >= rx + half || my < y - 1) return false;
        int i = (int) ((my - y + 1) / NEED_ROW);
        var needs = needs();
        if (i >= needs.size()) return false;
        String to = needs.get(i)[0];
        if (dev.primordia.neoforge.civ.HallDoors.HALL_PAGES.contains(to)) {
            Tidepool.click();
            show(to);
        } else TownTabs.go(to);
        return true;
    }

    private void renderTown(GuiGraphics g, Tidepool.Rect f, int mouseX, int mouseY) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2;

        // Left: the bell. Its cost for the next level, each line met or not; the button sits at the card's foot.
        T.card(g, x, top, half, CARD_H);
        int y = top + 4;
        if (hall.checks().isEmpty()) {
            T.heading(g, font, Tidepool.tr("town.top_level"), x + 6, y, half - 12);
        } else {
            T.heading(g, font, Tidepool.tr("town.bell", hall.level() + 1), x + 6, y, half - 12);
            y += 14;
            for (var c : hall.checks()) {
                g.drawString(font, Tidepool.fit(font, c.label(), half - 12), x + 6, y, c.met() ? GOOD : BAD, false);
                y += 10;
            }
        }

        // Right: "Needs you" (Town Hall design, step 3): one line for each thing to fix; a click opens the page that fixes it.
        int rx = x + half + 8;
        T.card(g, rx, top, half, CARD_H);
        T.heading(g, font, Tidepool.tr("town.needs"), rx + 6, top + 4, half - 12);
        var needs = needs();
        y = top + 18;
        for (int i = 0; i < needs.size(); i++, y += NEED_ROW) {
            boolean over = mouseX >= rx && mouseX < rx + half && mouseY >= y - 1 && mouseY < y + NEED_ROW - 1;
            g.drawString(font, Tidepool.fit(font, "\u2022 " + needs.get(i)[1], half - 12), rx + 6, y, over ? T.head() : T.cardText(), false);
        }
        if (needs.isEmpty()) wrap(g, Tidepool.tr("town.needs.none"), rx + 6, y, half - 12, T.cardMuted());

        // Under the cards: the town's stats, each an icon and a short value with a tooltip that explains it (playtest,
        // Dec 2026: it was one long line that ran off the page). The stockpile has its own page under Stores.
        statBoxes.clear();
        int sx = x + 2, sy = top + CARD_H + 6, right = x + w - 2, row = 0;
        var stats = stats();
        int gap = 10;
        while (gap > 4 && !fits(stats, right - sx, gap)) gap--; // closer together before any is folded away
        for (int i = 0; i < stats.size(); i++) {
            Stat st = stats.get(i);
            int sw = 11 + font.width(st.label());
            if (sx + sw > right && sx > x + 2 && row == 0) { // the second of the two rows
                row = 1;
                sx = x + 2;
                sy += 10;
            }
            // On the last row, what doesn't fit folds into a "+N" whose tooltip lists it.
            int rest = stats.size() - i - 1, more = rest > 0 ? font.width("+" + rest) + 8 : 0;
            if (row == 1 && sx + sw + more > right && sx > x + 2) {
                java.util.List<String> lines = new java.util.ArrayList<>();
                lines.add(Tidepool.tr("town.stats_more"));
                for (Stat r : stats.subList(i, stats.size())) lines.add(r.label());
                String label = "+" + (rest + 1);
                g.drawString(font, label, sx, sy, T.muted(), false);
                statBoxes.add(new StatBox(new Tidepool.Rect(sx, sy - 1, font.width(label), 10), lines));
                break;
            }
            Tidepool.icon(g, st.icon(), sx, sy - 1);
            g.drawString(font, Tidepool.fit(font, st.label(), right - sx - 11), sx + 11, sy, T.text(), false);
            statBoxes.add(new StatBox(new Tidepool.Rect(sx, sy - 1, Math.min(sw, right - sx), 10), st.tip()));
            sx += sw + gap;
        }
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
            for (int l = 1; l < lines.length && y < wy + wh - 10; l++) y = wrap(g, lines[l], cx, y, colW - 10, T.cardText());
        }
    }

    /** Whether every stat finds room on the two rows, this far apart. */
    private boolean fits(java.util.List<Stat> stats, int width, int gap) {
        int at = 0, rows = 1;
        for (Stat s : stats) {
            int w = 11 + font.width(s.label());
            if (at > 0 && at + w > width) {
                at = 0;
                rows++;
            }
            at += w + gap;
        }
        return rows <= 2;
    }

    /** One stat on the Hall's row: its icon, its short value, and the lines of its tooltip (the first is its name). */
    private record Stat(String icon, String label, java.util.List<String> tip) {}

    private record StatBox(Tidepool.Rect r, java.util.List<String> tip) {}

    /** Where each stat was drawn this frame, for its tooltip. */
    private final java.util.List<StatBox> statBoxes = new java.util.ArrayList<>();

    /** The server's stats ({@code icon TAB label TAB tooltip} a line), then the town's style and its perk. */
    private java.util.List<Stat> stats() {
        java.util.List<Stat> out = new java.util.ArrayList<>();
        for (String line : hall.city().split("\n")) {
            String[] f = line.split("\t", 3);
            if (f.length < 3) { // an older server's plain line
                if (!line.isBlank()) out.add(new Stat("level", line, java.util.List.of(line)));
                continue;
            }
            String tip = f[2].startsWith("@") ? Tidepool.tr("town.tip." + f[2].substring(1)) : f[2];
            out.add(new Stat(f[0], f[1], java.util.List.of(tip.split("\\|"))));
        }
        out.add(new Stat("path_middle", hall.style(), java.util.List.of(Tidepool.tr("town.style_tip"), hall.perk())));
        // The town's size and citizens, and what its next size needs (they had the right card before "Needs you").
        java.util.List<String> size = new java.util.ArrayList<>(java.util.List.of(Tidepool.tr("town.size", hall.size(), hall.level())));
        if (!hall.nextSize().isEmpty()) {
            size.add(Tidepool.tr("town.next_size", hall.nextSize()));
            for (var c : hall.growth()) size.add("- " + c.label());
        }
        out.add(0, new Stat("level", hall.size() + " \u00B7 " + Tidepool.tr("town.citizens", hall.citizens()), size));
        if (hall.mood().shown()) { // the citizens' face, with what makes it
            java.util.List<String> why = new java.util.ArrayList<>(java.util.List.of(Tidepool.tr("town.mood.stat", band())));
            for (var r : hall.mood().rows()) if (r.value() != 0) why.add((r.value() > 0 ? "+" : "") + r.value() + " " + Tidepool.tr("town.mood.row." + r.source()));
            out.add(1, new Stat(face().icon, band(), why));
        }
        return out;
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

    // ---- the Mood tab -------------------------------------------------------------------------------------------

    private String band() {
        return Tidepool.tr("town.mood.band." + hall.mood().band());
    }

    private Feeling face() {
        return Feeling.values()[Math.max(0, 4 - java.util.List.of("joyful", "content", "restless", "weary", "angry").indexOf(hall.mood().band()))];
    }

    /** How far apart the lines of the mood are: closer when a small screen has no room for all of them. */
    private int moodRow(Tidepool.Rect f) {
        return Math.min(MOOD_ROW, (bodyH(f) - 22) / Math.max(1, hall.mood().rows().size()));
    }

    private static int moodColour(int v) {
        return v > 0 ? GOOD : v < 0 ? BAD : T.cardText();
    }

    /** Left: the mood, where it is heading, its face and what it does to the day's money. Right: what makes it, a line each. */
    private void renderMood(GuiGraphics g, Tidepool.Rect f) {
        var m = hall.mood();
        int top = top(f), x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2, h = bodyH(f), tw = half - 12;
        T.card(g, x, top, half, h);
        T.heading(g, font, band(), x + 6, top + 4, tw);
        // The mood is a face; its number and where it is heading are the tooltip.
        g.blitSprite(Tidepool.sprite("icon_" + face().icon), x + 6, top + 17, 18, 18);
        T.bar(g, x + 30, top + 18, tw - 24, m.mood() / 100.0, face().colour());
        String going = Tidepool.tr(m.target() == m.mood() ? "town.mood.heading_same" : m.target() > m.mood() ? "town.mood.heading_up" : "town.mood.heading_down");
        g.drawString(font, going, x + 30, top + 27, moodColour(m.target() - m.mood()), false);
        int y = wrap(g, Tidepool.tr("town.mood.pay", m.pay()), x + 6, top + 42, tw, moodColour(m.pay() - 100)) + 4;
        if (m.partying()) y = wrap(g, Tidepool.tr("town.mood.partying"), x + 6, y, tw, GOOD) + 4;
        if (!m.unrest().isEmpty())
            wrap(g, Tidepool.tr("town.mood." + m.unrest(), Tidepool.tr("town.mood.want." + m.cause())), x + 6, y, tw, m.unrest().equals("promise") ? T.head() : BAD);

        int rx = x + half + 8;
        T.card(g, rx, top, half, h);
        T.heading(g, font, Tidepool.tr("town.mood.why"), rx + 6, top + 4, tw);
        y = top + 20;
        for (var r : m.rows()) {
            String n = (r.value() > 0 ? "+" : "") + r.value();
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.mood.row." + r.source()), tw - 26), rx + 6, y, T.cardText(), false);
            g.drawString(font, n, rx + half - 6 - font.width(n), y, moodColour(r.value()), false);
            y += moodRow(f);
        }
    }

    /** What the mouse is over on the Mood tab, explained: a line's reason, or a button's price. */
    private java.util.List<String> moodTip(Tidepool.Rect f, int mx, int my) {
        var m = hall.mood();
        int half = (f.w() - 24 - 8) / 2, left = f.x() + 12;
        if (mx >= left && mx < left + half && my >= top(f) && my < top(f) + 38) return lines(Tidepool.tr("town.mood.tip_now", band(), m.mood(), m.target()));
        int rx = f.x() + 12 + half + 8, i = Math.floorDiv(my - (top(f) + 18), moodRow(f));
        if (mx >= rx && mx < rx + half && i >= 0 && i < m.rows().size()) {
            var r = m.rows().get(i);
            return lines(Tidepool.tr("town.mood.tip." + r.source(), r.have(), r.need()));
        }
        int by = f.bottom() - 30, px = f.right() - 12 - PARTY_W;
        if (my < by || my >= by + Tidepool.BUTTON_H) return java.util.List.of();
        if (mx >= px && mx < px + PARTY_W)
            return lines(!m.may() ? Tidepool.tr("town.mood.tip_rank") : m.unrest().equals("riot") ? Tidepool.tr("town.mood.tip_riot")
                    : m.partyWait() > 0 ? Tidepool.tr("town.mood.tip_wait", m.partyWait())
                    : Tidepool.tr("town.mood.tip_party", m.partyFood(), Tidepool.money(m.partyPrice()), dev.primordia.core.civ.mood.MoodValue.PARTY_GAP.whole()));
        if (m.unrest().equals("protest") && mx >= px - GAP - PARTY_W && mx < px - GAP) return lines(Tidepool.tr("town.mood.tip_promise"));
        return java.util.List.of();
    }

    private static java.util.List<String> lines(String tip) {
        return java.util.List.of(tip.split("\\|"));
    }

    /** How wide a held city's loyalty is drawn on the Cities page. */
    private static final int LOYAL_W = 50;

    /** The loyalty bar under the mouse on the Cities page, in words. */
    private java.util.List<String> loyaltyTip(Tidepool.Rect f, int mx, int my) {
        int right = f.x() + 12 + f.w() - 24 - 6 - 60, i = Math.floorDiv(my - top(f) - 16, ROW_H);
        if (mx < right - LOYAL_W || mx >= right || i < 0 || i >= Math.min(ledgerRows(f), hall.held().size()) || Math.floorMod(my - top(f) - 16, ROW_H) >= 9) return java.util.List.of();
        return java.util.List.of(Tidepool.tr("town.ledger_loyalty", hall.held().get(i).loyalty()));
    }

    /** Every city the town holds: kind, level and size, a bar for its loyalty, stock, and what needs attention; a button sets its governor's focus. */
    private void renderLedger(GuiGraphics g, Tidepool.Rect f) {
        int top = top(f), x = f.x() + 12, w = f.w() - 24, h = bodyH(f), rows = ledgerRows(f);
        T.card(g, x, top, w, h);
        T.heading(g, font, Tidepool.tr("town.ledger_title"), x + 6, top + 4, w - 12);
        if (hall.held().isEmpty()) wrap(g, Tidepool.tr("town.ledger_none"), x + 6, top + 18, w - 12, T.cardMuted());
        int textW = w - 12 - 60;
        for (int i = 0; i < Math.min(rows, hall.held().size()); i++) {
            var c = hall.held().get(i);
            int y = top + 16 + i * ROW_H;
            String head = c.name() + " · " + c.kind() + " · " + c.size() + " " + c.level();
            var path = dev.primordia.core.lineage.Path.ofName(c.kind());
            int hx = x + 6;
            if (path.hasIcon()) {
                Tidepool.icon(g, path.icon, hx, y - 1);
                hx += 11;
            }
            g.drawString(font, Tidepool.fit(font, head, textW - (hx - x - 6) - LOYAL_W - 6), hx, y, T.head(), false);
            CityBar.held(g, T, x + 6 + textW - LOYAL_W, y + 1, LOYAL_W, c.loyalty(), path);
            String sub = Tidepool.tr("town.ledger_stock", c.materials(), Tidepool.number((int) c.money()))
                    + (c.focus().isEmpty() ? "" : " · " + Tidepool.tr("town.ledger_focus"));
            boolean bad = !c.note().isEmpty();
            g.drawString(font, Tidepool.fit(font, bad ? c.note() : sub, textW), x + 6, y + 10, bad ? BAD : T.cardText(), false);
        }
        if (hall.held().size() > rows)
            g.drawString(font, Tidepool.tr("town.ledger_more", hall.held().size() - rows), x + 6, top + h - 12, T.cardMuted(), false);
    }
}
