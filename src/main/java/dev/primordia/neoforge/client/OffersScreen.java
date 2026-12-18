package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenOffersPayload;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Offers from saved tribes, on the Hall's skin: a card for each with what it is, how long it waits, and Accept and
 * Decline. A member who can't answer them sees the buttons greyed with the reason on hover.
 */
public class OffersScreen extends Screen {
    private static final Theme T = Theme.HALL;
    private static final int W = 320, H = 190, CARD_H = 62, MAX = 2;

    private OpenOffersPayload offers;
    private final Map<TidepoolButton, String> hints = new IdentityHashMap<>();

    public OffersScreen(OpenOffersPayload offers) {
        super(Component.literal("Offers"));
        this.offers = offers;
    }

    static void open(OpenOffersPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof OffersScreen s) {
            s.offers = msg;
            s.rebuildWidgets();
        } else {
            mc.setScreen(new OffersScreen(msg));
        }
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private void send(int action, String id) {
        PacketDistributor.sendToServer(new TownHallActionPayload(offers.pos(), action, id));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        hints.clear();
        Tidepool.Rect f = frame();
        for (int i = 0; i < Math.min(MAX, offers.offers().size()); i++) {
            var o = offers.offers().get(i);
            int y = f.y() + 26 + i * (CARD_H + 4) + CARD_H - Tidepool.BUTTON_H - 5;
            var accept = TidepoolButton.tide(Component.literal(Tidepool.tr("offers.accept")), b -> send(TownHallActionPayload.OFFER_ACCEPT, o.id()))
                    .bounds(f.right() - 18 - 60 - 4 - 60, y, 60, Tidepool.BUTTON_H).theme(T).primary().build();
            accept.active = offers.refusal().isEmpty() && o.blocked().isEmpty();
            hints.put(accept, !offers.refusal().isEmpty() ? offers.refusal() : o.blocked());
            addRenderableWidget(accept);
            var decline = TidepoolButton.of(Tidepool.tr("offers.decline"), b -> send(TownHallActionPayload.OFFER_DECLINE, o.id()), f.right() - 18 - 60, y, 60).theme(T);
            decline.active = offers.refusal().isEmpty();
            hints.put(decline, offers.refusal());
            addRenderableWidget(decline);
        }
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("offers.back"), b -> onClose(), f.right() - 12 - 50, f.bottom() - 24, 50).theme(T));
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
        T.titlePlate(g, font, Tidepool.tr("offers.title"), f.cx(), f.y() + 4);
        int x = f.x() + 12, w = f.w() - 24;
        if (offers.offers().isEmpty()) {
            T.card(g, x, f.y() + 26, w, CARD_H);
            int y = f.y() + 34;
            for (var line : font.split(Component.literal(Tidepool.tr("offers.none")), w - 16)) {
                g.drawString(font, line, x + 8, y, T.cardText(), false);
                y += 10;
            }
        }
        for (int i = 0; i < Math.min(MAX, offers.offers().size()); i++) {
            var o = offers.offers().get(i);
            int y = f.y() + 26 + i * (CARD_H + 4);
            T.card(g, x, y, w, CARD_H);
            Tidepool.icon(g, o.kind().equals("champion") ? "blade" : "coin", x + 6, y + 5);
            g.drawString(font, Tidepool.fit(font, o.title(), w - 26), x + 18, y + 5, T.head(), false);
            int ty = y + 17;
            for (var line : font.split(Component.literal(o.detail()), w - 12)) {
                if (ty > y + 17 + 20) break;
                g.drawString(font, line, x + 6, ty, T.cardText(), false);
                ty += 10;
            }
            String wait = o.daysLeft() <= 1 ? Tidepool.tr("offers.last_day") : Tidepool.tr("offers.days", o.daysLeft());
            g.drawString(font, Tidepool.fit(font, wait, w - 150), x + 6, y + CARD_H - 14, T.cardMuted(), false);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        for (var h : hints.entrySet())
            if (h.getKey().isHovered() && !h.getValue().isEmpty()) {
                List<String> lines = new java.util.ArrayList<>();
                for (var line : font.getSplitter().splitLines(h.getValue(), 190, net.minecraft.network.chat.Style.EMPTY)) lines.add(line.getString());
                T.tooltip(g, font, lines, mouseX, mouseY, width, height);
            }
    }
}
