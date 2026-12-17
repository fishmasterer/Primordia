package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Totem's screens, on the camp hide skin. Before founding: Found a tribe, with the founder body, what comes with
 * you and what changes, the trait from your play style and the tribe's name. After: the Totem screen with its Tribe and
 * Members tabs. Esc closes it, as vanilla container screens do.
 */
public class TotemScreen extends Screen {
    private static final Theme T = Theme.TOTEM;
    private static final int W = 400, H = 226, TAB_H = 16;
    private static final String[] TABS = {"tribe", "members", "roles", "huts", "rivals"};
    private static final int TAB_W = 58, ROW_H = 18;
    /** The Roles, Huts and Rivals data, sent just before the screen opens. */
    public static dev.primordia.neoforge.network.TotemTabsPayload tabs = dev.primordia.neoforge.network.TotemTabsPayload.EMPTY;

    private OpenTotemPayload totem;
    private int tab;
    /** The Disband button was clicked once; the next click disbands. */
    private boolean confirmDisband;
    private EditBox name;
    /** The style picked on each hut card, by hut id; kept while the game runs. */
    private static final java.util.Map<String, Integer> STYLE = new java.util.HashMap<>();
    /** Hut cards shown at once; more kinds page with the arrows under the cards (five kinds since the density check). */
    private static final int HUTS_PER_PAGE = 3;
    private static int hutPage;

    /** Rival cards shown at once on the Rivals tab; five rivals since the density check, so they page. */
    private static final int RIVALS_PER_PAGE = 2;
    private static int rivalPage;

    /** The rival cards on the current page. */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Rival> shownRivals() {
        var all = tabs.rivals();
        int pages = Math.max(1, (all.size() + RIVALS_PER_PAGE - 1) / RIVALS_PER_PAGE);
        rivalPage = Math.floorMod(rivalPage, pages);
        return all.subList(rivalPage * RIVALS_PER_PAGE, Math.min(all.size(), rivalPage * RIVALS_PER_PAGE + RIVALS_PER_PAGE));
    }

    /** The hut cards on the current page. */
    private java.util.List<dev.primordia.neoforge.network.TotemTabsPayload.Hut> shownHuts() {
        var all = tabs.huts();
        int pages = Math.max(1, (all.size() + HUTS_PER_PAGE - 1) / HUTS_PER_PAGE);
        hutPage = Math.floorMod(hutPage, pages);
        return all.subList(hutPage * HUTS_PER_PAGE, Math.min(all.size(), hutPage * HUTS_PER_PAGE + HUTS_PER_PAGE));
    }

    private static int styleOf(dev.primordia.neoforge.network.TotemTabsPayload.Hut h) {
        int n = Math.max(1, h.styles().size());
        return Math.floorMod(STYLE.getOrDefault(h.hut(), 0), n);
    }

    public TotemScreen(OpenTotemPayload totem) {
        super(Component.literal("Totem"));
        this.totem = totem;
    }

    /** Opens the screen, or refreshes it in place if it's already open for this Totem. */
    static void open(OpenTotemPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TotemScreen s && s.totem.pos().equals(msg.pos()) && s.totem.founded() == msg.founded()) {
            s.totem = msg;
            s.rebuildWidgets();
        } else {
            mc.setScreen(new TotemScreen(msg));
        }
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private void send(int action, String text) {
        PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), action, text == null ? "" : text));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        String typed = name != null ? name.getValue() : totem.name();
        name = null;
        if (!totem.founded()) {
            int colX = f.x() + 8 + 2 * (f.w() - 16) / 3;
            name = addRenderableWidget(new EditBox(font, colX + 4, f.y() + 112, (f.w() - 16) / 3 - 8, 16, Component.literal(Tidepool.tr("tribe.name"))));
            name.setMaxLength(TotemActionPayload.MAX_NAME);
            name.setValue(typed);
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.not_yet"), b -> onClose(), f.right() - 12 - 90 - 6 - 110, f.bottom() - 28, 90).theme(T));
            var found = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.found")), b -> {
                send(TotemActionPayload.FOUND, name.getValue());
                onClose();
            }).bounds(f.right() - 12 - 110, f.bottom() - 28, 110, Tidepool.BUTTON_H).theme(T).primary().build());
            found.active = totem.refusal().isEmpty();
            return;
        }
        int tx = f.x() + 12;
        for (int i = 0; i < TABS.length; i++) {
            int idx = i;
            var b = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("tribe.tab." + TABS[i])), x -> {
                tab = idx;
                rebuildWidgets();
            }, tx, f.y() + 22, TAB_W, TAB_H).theme(T));
            b.active = tab != i;
            tx += TAB_W + 4;
        }
        if (tab == 0 && totem.chief()) {
            name = addRenderableWidget(new EditBox(font, f.right() - 12 - 150 - 4 - 60, f.bottom() - 28, 150, 16, Component.literal(Tidepool.tr("tribe.name"))));
            name.setMaxLength(TotemActionPayload.MAX_NAME);
            name.setValue(typed);
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.rename"), b -> send(TotemActionPayload.RENAME, name.getValue()),
                    f.right() - 12 - 60, f.bottom() - 30, 60).theme(T));
            int bx = f.x() + 12;
            if (totem.card().held()) {
                var use = addRenderableWidget(TidepoolButton.tide(Component.literal(totem.card().ability()), b -> send(TotemActionPayload.ABILITY, ""))
                        .bounds(bx, f.bottom() - 28, 100, Tidepool.BUTTON_H).theme(T).primary().build());
                use.active = totem.card().ready();
                bx += 104;
            }
            // Two clicks, as disbanding cannot be undone.
            addRenderableWidget(TidepoolButton.of(Tidepool.tr(confirmDisband ? "tribe.disband_confirm" : "tribe.disband"), b -> {
                if (confirmDisband) send(TotemActionPayload.DISBAND, "");
                else { confirmDisband = true; rebuildWidgets(); }
            }, bx, f.bottom() - 30, confirmDisband ? 110 : 70).theme(T));
        }
        addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("tribe.tab.stores")), x -> send(TotemActionPayload.STORES, ""),
                tx, f.y() + 22, TAB_W, TAB_H).theme(T));
        if (tab == 2 && tabs.command()) {
            int y = f.y() + 22 + TAB_H + 20;
            for (var r : tabs.roles()) {
                if (r.unlocked()) {
                    int bx = f.right() - 12 - 44;
                    addRenderableWidget(TidepoolButton.of(Component.literal("-"), b -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() - 1)), bx, y + 1, 20, 14).theme(T)).active = r.target() > 0;
                    addRenderableWidget(TidepoolButton.of(Component.literal("+"), b -> send(TotemActionPayload.ROLE, r.role() + ":" + (r.target() + 1)), bx + 24, y + 1, 20, 14).theme(T));
                    if (totem.chief()) { // role mastery (0.17): DNA for a better role skill
                        String label = r.nextMasteryDna() == dev.primordia.core.tribe.TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.needs_town")
                                : r.nextMasteryDna() < 0 ? Tidepool.tr("tribe.mastered") : Tidepool.tr("tribe.master", r.nextMasteryDna());
                        var m = addRenderableWidget(TidepoolButton.of(Component.literal(label), b -> send(TotemActionPayload.UPGRADE, "mastery:" + r.role()),
                                bx - 78, y + 1, 74, 14).theme(T));
                        m.active = r.nextMasteryDna() >= 0 && ClientState.dna() >= r.nextMasteryDna();
                    }
                }
                y += ROW_H;
            }
            if (totem.chief()) { // kin training (0.17)
                // Tiers past the third are citizen training and open once the tribe founds a town (0.20).
                String label = tabs.nextKinDna() == dev.primordia.core.tribe.TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.kin_needs_town")
                        : tabs.nextKinDna() < 0 ? Tidepool.tr("tribe.kin_trained")
                        : Tidepool.tr(tabs.kinTier() >= dev.primordia.core.tribe.TribeUpgrades.TRIBE_KIN_TIERS ? "tribe.train_citizens" : "tribe.train_kin",
                                tabs.kinTier() + 1, tabs.nextKinDna());
                var k = addRenderableWidget(TidepoolButton.tide(Component.literal(label), b -> send(TotemActionPayload.UPGRADE, "kin"))
                        .bounds(f.right() - 12 - 150, f.bottom() - 28, 150, Tidepool.BUTTON_H).theme(T).primary().build());
                k.active = tabs.nextKinDna() >= 0 && ClientState.dna() >= tabs.nextKinDna();
                // What the next tier gives, and the mark it puts on every kin (Fable's review, step 1).
                int next = tabs.kinTier() + 1;
                if (next <= dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS.length) {
                    long more = Math.round((dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS[next - 1]
                            - (tabs.kinTier() > 0 ? dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS[tabs.kinTier() - 1] : 0)) * 100);
                    var mark = dev.primordia.core.tribe.TribeUpgrades.KinMark.of(next);
                    k.setTooltip(net.minecraft.client.gui.components.Tooltip.create(mark.isPresent()
                            ? Component.translatable("primordia.ui.tribe.train_kin.tip_mark", more, Component.translatable("primordia.ui.tribe.kin_mark." + mark.get().name().toLowerCase(java.util.Locale.ROOT)))
                            : Component.translatable("primordia.ui.tribe.train_kin.tip", more)));
                }
            }
        }
        if (tab == 3 && tabs.huts().size() > HUTS_PER_PAGE) {
            int py = f.y() + 22 + TAB_H + 6 + 130, x = f.x() + 12;
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> { hutPage--; rebuildWidgets(); }, x, py, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> { hutPage++; rebuildWidgets(); }, x + 60, py, 14, 12).theme(T));
        }
        if (tab == 4 && totem.founded() && tabs.rivals().size() > RIVALS_PER_PAGE) {
            int py = f.bottom() - 28, x = f.right() - 12 - 74;
            addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> { rivalPage--; rebuildWidgets(); }, x, py, 14, 12).theme(T));
            addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> { rivalPage++; rebuildWidgets(); }, x + 60, py, 14, 12).theme(T));
        }
        if (tab == 3 && totem.chief()) {
            int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
            for (int i = 0; i < shownHuts().size(); i++) {
                var h = shownHuts().get(i);
                var plan = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.hut_plan")),
                                b -> send(TotemActionPayload.PLAN_HUT, h.hut() + "#" + styleOf(h)))
                        .bounds(x + i * (cw + 6) + 6, top + 104, cw - 12, Tidepool.BUTTON_H).theme(T).primary().build());
                plan.active = h.refusal().isEmpty();
                if (h.styles().size() > 1) {
                    int cx = x + i * (cw + 6);
                    addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> STYLE.put(h.hut(), styleOf(h) - 1), cx + 6, top + 49, 14, 12).theme(T));
                    addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> STYLE.put(h.hut(), styleOf(h) + 1), cx + cw - 20, top + 49, 14, 12).theme(T));
                }
            }
            if (!tabs.building().isEmpty())
                addRenderableWidget(TidepoolButton.of(Tidepool.tr("tribe.hut_cancel"), b -> send(TotemActionPayload.CANCEL_HUT, ""),
                        f.right() - 12 - 70, f.bottom() - 30, 70).theme(T));
        }
        if (tab == 1) {
            var hatch = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("tribe.hatch")), b -> send(TotemActionPayload.HATCH, ""))
                    .bounds(f.right() - 12 - 100, f.bottom() - 28, 100, Tidepool.BUTTON_H).theme(T).primary().build());
            hatch.active = totem.refusal().isEmpty();
        }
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
        T.titlePlate(g, font, totem.founded() ? totem.name() : Tidepool.tr("tribe.found_title"), f.cx(), f.y() + 4);
        if (!totem.founded()) renderFounding(g, f);
        else if (tab == 0) renderTribe(g, f);
        else if (tab == 1) renderMembers(g, f);
        else if (tab == 2) renderRoles(g, f);
        else if (tab == 3) renderHuts(g, f);
        else renderRivals(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (totem.founded() && tab == 3) {
            hutPreview(g, f, mouseX, mouseY);
            hutTooltip(g, f, mouseX, mouseY);
        }
    }

    // ---- Found a tribe ----------------------------------------------------------------------------------------

    private void renderFounding(GuiGraphics g, Tidepool.Rect f) {
        int colW = (f.w() - 16) / 3, top = f.y() + 24, colH = f.h() - 24 - 36;
        int x0 = f.x() + 8, x1 = x0 + colW, x2 = x1 + colW;

        T.card(g, x0 + 2, top, colW - 4, colH);
        T.heading(g, font, Tidepool.tr("tribe.founder"), x0 + 8, top + 4, colW - 16);
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, x0 + 8, top + 16, x0 + colW - 8, top + colH - 22,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, true,
                new dev.primordia.core.look.FaceInput(0, 0, form.genome.name().hashCode(), false, true)));
        Tidepool.centred(g, font, Tidepool.tr("tribe.kin_body"), x0 + colW / 2, top + colH - 14, T.cardMuted(), false);

        T.card(g, x1 + 2, top, colW - 4, colH);
        int y = top + 4;
        T.heading(g, font, Tidepool.tr("tribe.comes_with"), x1 + 8, y, colW - 16);
        y += 14;
        for (String line : new String[]{Tidepool.tr("tribe.with_creatures", totem.joining()), Tidepool.tr("tribe.with_food", totem.nestFood()),
                Tidepool.tr("tribe.with_body"), Tidepool.tr("tribe.with_free_kin", totem.freeLeft())}) {
            g.drawString(font, Tidepool.fit(font, line, colW - 16), x1 + 8, y, T.cardText(), false);
            y += 11;
        }
        y += 6;
        T.heading(g, font, Tidepool.tr("tribe.changes"), x1 + 8, y, colW - 16);
        y += 14;
        for (String line : Tidepool.tr("tribe.changes_list").split("\n")) {
            g.drawString(font, Tidepool.fit(font, line, colW - 16), x1 + 8, y, T.cardText(), false);
            y += 11;
        }

        T.card(g, x2 + 2, top, colW - 4, colH);
        y = top + 4;
        T.heading(g, font, Tidepool.tr("tribe.trait"), x2 + 8, y, colW - 16);
        y += 14;
        g.drawString(font, totem.style(), x2 + 8, y, T.head(), false);
        y += 11;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.ability", totem.ability()), colW - 16), x2 + 8, y, T.cardMuted(), false);
        y += 22;
        g.drawString(font, Tidepool.tr("tribe.name"), x2 + 8, y + 4, T.cardText(), false); // the name box sits under this line
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.claim"), colW - 16), x2 + 8, top + 136, T.cardMuted(), false);

        int fy = f.bottom() - 26;
        String cost = Tidepool.tr("tribe.cost", totem.cost(), totem.dna());
        g.drawString(font, cost, f.x() + 14, fy, totem.dna() >= totem.cost() ? T.text() : Tidepool.BAD, false);
        if (!totem.refusal().isEmpty())
            g.drawString(font, Tidepool.fit(font, totem.refusal(), f.w() - 250), f.x() + 14, fy + 10, Tidepool.BAD, false);
    }

    // ---- Tribe tab --------------------------------------------------------------------------------------------

    private void renderTribe(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2;
        T.card(g, x, top, half, 96);
        T.heading(g, font, Tidepool.tr("tribe.trait"), x + 6, top + 4, half - 12);
        g.drawString(font, totem.style(), x + 6, top + 18, T.head(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.ability", totem.ability()), half - 12), x + 6, top + 30, T.cardMuted(), false);
        g.drawString(font, Tidepool.tr("tribe.founded_day", totem.foundedDay() + 1), x + 6, top + 50, T.cardText(), false);
        if (totem.freeLeft() > 0) g.drawString(font, Tidepool.tr("tribe.free_left", totem.freeLeft()), x + 6, top + 62, T.cardText(), false);
        var card = totem.card();
        if (card.held()) {
            var path = dev.primordia.core.lineage.Path.ofName(card.name());
            int cx = x + 6;
            if (path.hasIcon()) {
                Tidepool.icon(g, path.icon, cx, top + 73);
                cx += 11;
            }
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.card", card.name(), card.ability()), half - 12 - (cx - x - 6)), cx, top + 74,
                    path.hasIcon() ? path.colour : T.head(), false);
            g.drawString(font, Tidepool.fit(font, card.ready() ? card.effect() : Tidepool.tr("tribe.card_used"), half - 12), x + 6, top + 84, T.cardMuted(), false);
        }

        int rx = x + half + 8;
        T.card(g, rx, top, half, 96);
        T.heading(g, font, Tidepool.tr("tribe.members_food"), rx + 6, top + 4, half - 12);
        g.drawString(font, Tidepool.tr("tribe.population", totem.population(), totem.cap()), rx + 6, top + 20, T.cardText(), false);
        T.bar(g, rx + 6, top + 31, half - 12, totem.cap() == 0 ? 0 : (double) totem.population() / totem.cap(), Tidepool.SOCIAL);
        g.drawString(font, Tidepool.tr("tribe.food", totem.food(), totem.foodCap()), rx + 6, top + 44, T.cardText(), false);
        T.bar(g, rx + 6, top + 55, half - 12, totem.foodCap() == 0 ? 0 : (double) totem.food() / totem.foodCap(), Tidepool.ATTACK);
        String upkeep = Tidepool.tr("tribe.upkeep", totem.population() * dev.primordia.core.tribe.TribeRules.UPKEEP_PER_MEMBER);
        g.drawString(font, Tidepool.fit(font, upkeep, half - 12), rx + 6, top + 66, T.cardMuted(), false);
        if (totem.starving()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.hungry"), half - 12), rx + 6, top + 78, Tidepool.BAD, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.feed_hint"), w), x, top + 104, T.muted(), false);
    }

    // ---- Members tab ------------------------------------------------------------------------------------------

    private void renderMembers(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, w = f.w() - 24, colW = (w - 6) / 2;
        int bottom = f.bottom() - 34;
        int i = 0;
        for (OpenTotemPayload.Member m : totem.members()) {
            int col = i % 2, row = i / 2;
            int cx = x + col * (colW + 6), cy = top + row * 24;
            if (cy + 22 > bottom) break;
            T.card(g, cx, cy, colW, 22);
            g.drawString(font, Tidepool.fit(font, m.name(), colW - 80), cx + 6, cy + 4, T.cardText(), false);
            T.chip(g, font, cx + colW - 70, cy + 3, Tidepool.tr(m.kin() ? "tribe.kin" : "tribe.companion"), m.kin() ? Tidepool.DNA : Tidepool.SAND);
            if (m.maxHealth() > 0) T.bar(g, cx + 6, cy + 15, colW - 12, m.health() / m.maxHealth(), Tidepool.HEALTH);
            i++;
        }
        if (totem.members().isEmpty()) Tidepool.centred(g, font, Tidepool.tr("tribe.no_members"), f.cx(), top + 30, T.muted(), false);
        int fy = f.bottom() - 26;
        g.drawString(font, Tidepool.tr("tribe.hatch_cost", totem.hatchFood(), totem.hatchDna(), totem.population(), totem.cap()), x, fy, T.text(), false);
        if (!totem.refusal().isEmpty()) g.drawString(font, Tidepool.fit(font, totem.refusal(), w - 120), x, fy + 10, Tidepool.BAD, false);
    }

    // ---- Roles, Huts and Rivals tabs --------------------------------------------------------------------------

    private void renderRoles(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, w = f.w() - 24;
        g.drawString(font, Tidepool.tr("tribe.order", tabs.order().substring(0, 1).toUpperCase() + tabs.order().substring(1), tabs.orderHint()),
                x, top + 2, T.text(), false);
        int y = top + 14;
        for (var r : tabs.roles()) {
            T.card(g, x, y, w, ROW_H - 2);
            String name = r.role().substring(0, 1).toUpperCase() + r.role().substring(1) + " " + "★".repeat(r.mastery());
            g.drawString(font, name, x + 6, y + 4, r.unlocked() ? T.cardText() : T.cardMuted(), false);
            if (r.unlocked()) g.drawString(font, Tidepool.tr("tribe.role_count", r.count(), r.target()), x + 110, y + 4, T.cardText(), false);
            else g.drawString(font, Tidepool.fit(font, r.hint(), w - 120), x + 110, y + 4, T.cardMuted(), false);
            y += ROW_H;
        }
        g.drawString(font, Tidepool.tr("tribe.idle", tabs.idle()), x, f.bottom() - 26, T.muted(), false);
        if (tabs.kinTier() > 0) Tidepool.right(g, font, Tidepool.tr("tribe.kin_tier", tabs.kinTier(), Math.round(dev.primordia.core.tribe.TribeUpgrades.KIN_TRAINING_BONUS[tabs.kinTier() - 1] * 100)),
                f.right() - 12 - 156, f.bottom() - 26, T.muted(), false);
        if (!tabs.command()) g.drawString(font, Tidepool.tr("tribe.no_command"), x, f.bottom() - 16, T.muted(), false);
    }

    private void renderHuts(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        for (int i = 0; i < shownHuts().size(); i++) {
            var h = shownHuts().get(i);
            int cx = x + i * (cw + 6);
            T.card(g, cx, top, cw, 126);
            T.heading(g, font, h.title(), cx + 6, top + 4, cw - 12);
            g.drawString(font, Tidepool.tr("tribe.hut_built", h.built(), h.limit()), cx + 6, top + 18, T.cardText(), false);
            int ly = top + 30;
            for (var line : font.split(Component.literal(h.effect()), cw - 12)) {
                if (ly > top + 39) break;
                g.drawString(font, line, cx + 6, ly, T.cardMuted(), false);
                ly += 9;
            }
            String missing = h.missing();
            if (!h.styles().isEmpty()) {
                var st = h.styles().get(styleOf(h));
                Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("tribe.hut_style", st.name()), cw - 44), cx + cw / 2, top + 51, T.cardText(), false);
                missing = st.missing();
            }
            g.drawString(font, Tidepool.tr("tribe.hut_food", h.food()), cx + 6, top + 66, T.cardText(), false);
            String lack = missing.isEmpty() ? Tidepool.tr("tribe.hut_stocked") : Tidepool.tr("tribe.hut_missing", missing);
            ly = top + 78;
            for (var line : font.split(Component.literal(lack), cw - 12)) {
                if (ly > top + 87) break;
                g.drawString(font, line, cx + 6, ly, missing.isEmpty() ? Tidepool.GOOD : Tidepool.BAD, false);
                ly += 9;
            }
            if (!h.refusal().isEmpty()) g.drawString(font, Tidepool.fit(font, h.refusal(), cw - 12), cx + 6, top + 94, Tidepool.BAD, false);
        }
        if (tabs.huts().size() > HUTS_PER_PAGE)
            Tidepool.centred(g, font, Tidepool.tr("tribe.hut_page", hutPage + 1, (tabs.huts().size() + HUTS_PER_PAGE - 1) / HUTS_PER_PAGE),
                    x + 37, top + 132, T.text(), false);
        String strip = tabs.building().isEmpty() ? Tidepool.tr("tribe.hut_none") : tabs.building();
        g.drawString(font, Tidepool.fit(font, strip, f.w() - 24 - 80), x, f.bottom() - 26, T.text(), false);
    }

    /** Turn the player dragged into the hut preview, kept while the screen is open. */
    private float hutYaw;

    /**
     * Hovering the top of a hut card (its name, effect and style) shows the finished hut in the picked style, in 3D,
     * beside the card (Sky: "show a preview of how the actual building will look like first"). It turns slowly.
     */
    private void hutPreview(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        if (my < top || my > top + 62) return;
        for (int i = 0; i < shownHuts().size(); i++) {
            int cx = x + i * (cw + 6);
            if (mx < cx || mx > cx + cw) continue;
            var h = shownHuts().get(i);
            var kind = java.util.Arrays.stream(dev.primordia.core.tribe.HutKind.values()).filter(k -> k.id().equals(h.hut())).findFirst();
            if (kind.isEmpty()) return;
            var bp = dev.primordia.neoforge.work.Blueprints.get(kind.get().style(styleOf(h)).blueprint());
            if (bp.isEmpty()) return;
            int pw = 130, ph = 120;
            int px = cx + cw + 4 + pw > width ? cx - pw - 4 : cx + cw + 4, py = Math.max(4, Math.min(height - ph - 4, my - ph / 2));
            g.pose().pushPose();
            g.pose().translate(0, 0, 300);
            T.card(g, px, py, pw, ph);
            BlueprintPreview.render(g, bp.get(), px + 4, py + 4, pw - 8, ph - 8, BlueprintPreview.yaw(hutYaw));
            g.pose().popPose();
            return;
        }
    }

    /** Hovering a hut card's food and stores lines lists every material of the picked style: in stores / needed. */
    private void hutTooltip(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, n = HUTS_PER_PAGE, cw = (f.w() - 24 - (n - 1) * 6) / n;
        if (my < top + 62 || my > top + 100) return;
        for (int i = 0; i < shownHuts().size(); i++) {
            int cx = x + i * (cw + 6);
            if (mx < cx || mx > cx + cw) continue;
            var h = shownHuts().get(i);
            if (h.styles().isEmpty()) return;
            var st = h.styles().get(styleOf(h));
            java.util.List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.literal(h.title() + ", " + st.name()));
            lines.add(Component.literal(Tidepool.tr("tribe.hut_materials")).withStyle(net.minecraft.ChatFormatting.GRAY));
            for (var m : st.mats()) {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(m.item()));
                lines.add(Component.literal(Math.min(m.have(), m.need()) + " / " + m.need() + "  ").append(Component.translatable(item.getDescriptionId()))
                        .withStyle(m.have() >= m.need() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
            }
            g.renderComponentTooltip(font, lines, mx, my);
            return;
        }
    }

    /** Room the three route how-to lines take above the tab's footer. */
    private static final int HOW_TO_H = 32;

    private void renderRivals(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 22 + TAB_H + 6, x = f.x() + 12, w = f.w() - 24;
        if (tabs.rivals().isEmpty()) Tidepool.centred(g, font, Tidepool.tr("tribe.no_rivals"), f.cx(), top + 30, T.muted(), false);
        int y = top;
        for (var r : shownRivals()) {
            T.card(g, x, y, w, 52);
            g.fill(x + 6, y + 6, x + 12, y + 12, 0xFF000000 | r.colour());
            g.drawString(font, Tidepool.fit(font, r.name(), 150), x + 16, y + 5, T.cardText(), false);
            // The same five bands and bar as species standing (docs/glossary.md, "Relationship meters").
            var band = dev.primordia.core.social.Reputation.band(r.meter());
            T.chip(g, font, x + w - 70, y + 3, r.won() ? Tidepool.tr("tribe.rival_won") : Tidepool.bandName(r.meter()), r.won() ? Tidepool.DNA : band.colour);
            if (!r.won()) Tidepool.relationBar(g, x + w - 70, y + 16, 64, r.meter());
            String trait = r.trait() + (r.hidden().isEmpty() ? "" : ", " + r.hidden());
            // Its feuds, friendships and alliance after the traits (docs/rival-relations.md).
            String line = Tidepool.tr("tribe.rival_line", r.members(), trait) + (r.bonds().isEmpty() ? "" : ". " + r.bonds());
            g.drawString(font, Tidepool.fit(font, line, w - (r.won() ? 12 : 84)), x + 6, y + 16, T.cardMuted(), false);
            // Where its camp is from here: coordinates, distance and direction.
            if (!r.where().isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.rival_where", r.where()), w - 12), x + 6, y + 27, T.cardText(), false);
            if (!r.route().isEmpty() && r.target() > 0) {
                g.drawString(font, Tidepool.tr("tribe.route." + r.route()), x + 6, y + 39, T.cardText(), false);
                T.bar(g, x + 60, y + 40, w - 70, (double) r.progress() / r.target(), r.route().equals("raid") ? Tidepool.COMBAT : Tidepool.SOCIAL);
            }
            y += 56;
            if (y + 52 > f.bottom() - 28 - HOW_TO_H) break;
        }
        // How to win a rival, one line a route (Spore's tribal stage shows its two ways on the tribe's card).
        int hy = f.bottom() - 26 - HOW_TO_H;
        for (String route : new String[]{"raid", "trade", "trials"}) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.how." + route), w), x, hy, T.muted(), false);
            hy += 10;
        }
        g.drawString(font, Tidepool.tr("tribe.rivals_won", tabs.won(), tabs.total()), x, f.bottom() - 26, T.text(), false);
        if (tabs.rivals().size() > RIVALS_PER_PAGE)
            Tidepool.centred(g, font, Tidepool.tr("tribe.hut_page", rivalPage + 1, (tabs.rivals().size() + RIVALS_PER_PAGE - 1) / RIVALS_PER_PAGE),
                    f.right() - 12 - 37, f.bottom() - 26, T.text(), false);
    }
}
