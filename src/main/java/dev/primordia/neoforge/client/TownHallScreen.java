package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownRules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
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
    private static final Theme T = Theme.CAMP;
    private static final int W = 400, H = 226;

    private OpenTownHallPayload hall;
    private EditBox name;

    public TownHallScreen(OpenTownHallPayload hall) {
        super(Component.literal("Town Hall"));
        this.hall = hall;
    }

    /** Opens the screen, or refreshes it in place if it's already open for this Hall. */
    static void open(OpenTownHallPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownHallScreen s && s.hall.pos().equals(msg.pos()) && s.hall.founded() == msg.founded()) {
            s.hall = msg;
            s.rebuildWidgets();
        } else {
            mc.setScreen(new TownHallScreen(msg));
        }
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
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
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.not_yet"), b -> onClose(), f.right() - 12 - 110 - 6 - 70, f.bottom() - 28, 70).theme(T));
            var found = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.found")), b -> {
                send(TownHallActionPayload.FOUND, name.getValue());
                onClose();
            }).bounds(f.right() - 12 - 110, f.bottom() - 28, 110, Tidepool.BUTTON_H).theme(T).primary().build());
            found.active = hall.refusal().isEmpty();
            return;
        }
        name = addRenderableWidget(new EditBox(font, f.right() - 12 - 150 - 4 - 60, f.bottom() - 28, 150, 16, Component.literal(Tidepool.tr("town.name"))));
        name.setMaxLength(TownRules.MAX_NAME);
        name.setValue(typed);
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.rename"), b -> send(TownHallActionPayload.RENAME, name.getValue()),
                f.right() - 12 - 60, f.bottom() - 30, 60).theme(T));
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
        if (hall.founded()) renderTown(g, f);
        else renderFounding(g, f);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    private void lines(GuiGraphics g, String text, int x, int y, int w, int colour) {
        for (String line : text.split("\n")) {
            g.drawString(font, Tidepool.fit(font, line, w), x, y, colour, false);
            y += 11;
        }
    }

    private void renderFounding(GuiGraphics g, Tidepool.Rect f) {
        int colW = (f.w() - 16) / 3, top = f.y() + 24, colH = f.h() - 24 - 36;
        int x0 = f.x() + 8, x1 = x0 + colW, x2 = x1 + colW;

        // Left: the style from tribe play.
        T.card(g, x0 + 2, top, colW - 4, colH);
        T.heading(g, font, Tidepool.tr("town.style"), x0 + 8, top + 4, colW - 16);
        g.drawString(font, hall.style(), x0 + 8, top + 18, T.head(), false);
        lines(g, Tidepool.fit(font, hall.perk(), colW - 16), x0 + 8, top + 30, colW - 16, Tidepool.GOOD);
        lines(g, Tidepool.tr("town.style_note"), x0 + 8, top + 46, colW - 16, T.cardMuted());

        // Middle: what comes with you and what changes.
        T.card(g, x1 + 2, top, colW - 4, colH);
        int y = top + 4;
        T.heading(g, font, Tidepool.tr("town.comes_with"), x1 + 8, y, colW - 16);
        y += 14;
        for (String line : new String[]{Tidepool.tr("town.with_citizens", hall.citizens()), Tidepool.tr("town.with_roles"),
                Tidepool.tr("town.with_huts", hall.huts())}) {
            g.drawString(font, Tidepool.fit(font, line, colW - 16), x1 + 8, y, T.cardText(), false);
            y += 11;
        }
        y += 6;
        T.heading(g, font, Tidepool.tr("town.changes"), x1 + 8, y, colW - 16);
        y += 14;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.with_land", hall.claimFrom(), hall.claimTo()), colW - 16), x1 + 8, y, T.cardText(), false);
        y += 11;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.with_stage"), colW - 16), x1 + 8, y, T.cardText(), false);
        y += 11;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.raids"), colW - 16), x1 + 8, y, Tidepool.BAD, false);

        // Right: the checklist and the name.
        T.card(g, x2 + 2, top, colW - 4, colH);
        y = top + 4;
        T.heading(g, font, Tidepool.tr("town.ready"), x2 + 8, y, colW - 16);
        y += 14;
        for (var c : hall.checks()) {
            g.drawString(font, Tidepool.fit(font, c.label(), colW - 46), x2 + 8, y, T.cardText(), false);
            String mark = Tidepool.tr(c.met() ? "town.yes" : "town.no");
            g.drawString(font, mark, x2 + colW - 8 - font.width(mark), y, c.met() ? Tidepool.GOOD : Tidepool.BAD, false);
            y += 11;
        }
        g.drawString(font, Tidepool.tr("town.name"), x2 + 8, top + 104, T.cardText(), false); // the name box sits under this line

        int fy = f.bottom() - 26;
        g.drawString(font, Tidepool.tr("town.cost"), f.x() + 14, fy, T.text(), false);
        if (!hall.refusal().isEmpty())
            g.drawString(font, Tidepool.fit(font, hall.refusal(), f.w() - 220), f.x() + 14, fy + 10, Tidepool.BAD, false);
    }

    private void renderTown(GuiGraphics g, Tidepool.Rect f) {
        int top = f.y() + 26, x = f.x() + 12, w = f.w() - 24, half = (w - 8) / 2;
        T.card(g, x, top, half, 96);
        T.heading(g, font, Tidepool.tr("town.style"), x + 6, top + 4, half - 12);
        g.drawString(font, hall.style(), x + 6, top + 18, T.head(), false);
        g.drawString(font, Tidepool.fit(font, hall.perk(), half - 12), x + 6, top + 30, Tidepool.GOOD, false);
        g.drawString(font, Tidepool.tr("town.founded_day", hall.foundedDay() + 1), x + 6, top + 50, T.cardText(), false);

        int rx = x + half + 8;
        T.card(g, rx, top, half, 96);
        T.heading(g, font, Tidepool.tr("town.citizens_title"), rx + 6, top + 4, half - 12);
        g.drawString(font, Tidepool.tr("town.citizens", hall.citizens()), rx + 6, top + 20, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("town.land", hall.claimTo()), half - 12), rx + 6, top + 32, T.cardText(), false);
        lines(g, Tidepool.tr("town.next"), x, top + 104, w, T.muted());
    }
}
