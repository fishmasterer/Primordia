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
    private static final Theme T = Theme.CAMP;
    private static final int W = 400, H = 226, TAB_H = 16;
    private static final String[] TABS = {"tribe", "members"};

    private OpenTotemPayload totem;
    private int tab;
    /** The Disband button was clicked once; the next click disbands. */
    private boolean confirmDisband;
    private EditBox name;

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
            }, tx, f.y() + 22, 70, TAB_H).theme(T));
            b.active = tab != i;
            tx += 74;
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
                tx, f.y() + 22, 70, TAB_H).theme(T));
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
        else renderMembers(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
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
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("tribe.card", card.name(), card.ability()), half - 12), x + 6, top + 74, T.head(), false);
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
}
