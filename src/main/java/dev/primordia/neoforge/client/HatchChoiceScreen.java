package dev.primordia.neoforge.client;

import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.HatchChoicePayload;
import dev.primordia.neoforge.network.OpenHatchChoicePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The first use of a Nest: begin in the sea as a tiny Spawnling (the Tide Pool) or on land as a starter creature.
 * The sea card is greyed out, with the reason, when the stage isn't available or there is no water by the Nest.
 */
public class HatchChoiceScreen extends Screen {
    private final OpenHatchChoicePayload msg;
    private static final Theme T = Theme.CREATURE;
    /** A card's width, and how far down it its text starts (under the picture and heading). */
    private static final int CARD_W = 128, TEXT_TOP = 56, GOLD = 0xFFFFE0A0;

    public HatchChoiceScreen(OpenHatchChoicePayload msg) {
        super(Component.literal("Hatch"));
        this.msg = msg;
    }

    static void open(OpenHatchChoicePayload msg) {
        Minecraft.getInstance().setScreen(new HatchChoiceScreen(msg));
    }

    /** The two choices as focusable cards, so the keyboard and controllers can pick one. */
    private final dev.primordia.neoforge.client.ui.FocusCard[] choices = new dev.primordia.neoforge.client.ui.FocusCard[2];

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        for (int i = 0; i < 2; i++) {
            boolean sea = i == 0;
            choices[i] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(card(f, i),
                    Component.literal(Tidepool.tr(sea ? "hatch.sea" : "hatch.land")), () -> {
                PacketDistributor.sendToServer(new HatchChoicePayload(msg.pos(), sea, MomentPlayer.length()));
                onClose();
            }));
            choices[i].active = !sea || msg.sea();
        }
        addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(openingRow(f), Component.literal(openingLine()), () -> {
            var all = Opening.Length.values();
            PrimordiaClientConfig.STAGED_MOMENTS.set(all[(MomentPlayer.length().ordinal() + 1) % all.length]);
            PrimordiaClientConfig.STAGED_MOMENTS.save();
        }));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, 300, 30 + cardHeight() + 42 + seen());
    }

    /** Room for the line on what the ship saw them do, if it saw anything. */
    private int seen() { return msg.habit().isEmpty() ? 0 : 13; }

    /** Under the cards: how much to see of the opening either choice has. */
    private static Tidepool.Rect openingRow(Tidepool.Rect f) {
        return new Tidepool.Rect(f.x() + 14, f.bottom() - 36, f.w() - 28, 13);
    }

    private static String openingLine() {
        return Tidepool.tr("hatch.ship", Tidepool.tr("hatch.ship." + MomentPlayer.length().name().toLowerCase(java.util.Locale.ROOT)));
    }

    /** What a card says under its heading: what the choice is, or why the sea is closed. */
    private String line(boolean sea) {
        return sea && !msg.sea() ? reason(msg.seaReason()) : Tidepool.tr(sea ? "hatch.sea.line" : "hatch.land.line");
    }

    private List<net.minecraft.util.FormattedCharSequence> wrapped(boolean sea) {
        return font.split(Component.literal(line(sea)), CARD_W - 12);
    }

    /** Both cards are as tall as the longer text needs, so no reason runs over the edge. */
    private int cardHeight() {
        return Math.max(92, TEXT_TOP + 10 * Math.max(wrapped(true).size(), wrapped(false).size()) + 5);
    }

    private Tidepool.Rect card(Tidepool.Rect f, int i) {
        int x = i == 0 ? f.x() + 14 : f.right() - 14 - CARD_W;
        return new Tidepool.Rect(x, f.y() + 30, CARD_W, cardHeight());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("hatch.title"), f.cx(), f.y() + 4);
        List<String> tip = null;
        int tipX = mouseX, tipY = mouseY;
        for (int i = 0; i < 2; i++) {
            boolean sea = i == 0;
            boolean enabled = !sea || msg.sea();
            Tidepool.Rect r = card(f, i);
            boolean focused = choices[i].isFocused() && !r.contains(mouseX, mouseY);
            boolean hot = enabled && (r.contains(mouseX, mouseY) || focused);
            if (hot) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            if (!enabled) g.setColor(0.55f, 0.6f, 0.6f, 0.7f);
            Tidepool.glyphLarge(g, sea ? "nest_food" : "nest_home", r.x() + r.w() / 2 - 16, r.y() + 6);
            g.setColor(1, 1, 1, 1);
            String title = Tidepool.tr(sea ? "hatch.sea" : "hatch.land");
            var heading = Tidepool.title(title);
            g.drawString(font, heading, r.cx() - font.width(heading) / 2, r.y() + 42, enabled ? GOLD : T.cardMuted(), false);
            int y = r.y() + TEXT_TOP;
            for (var part : wrapped(sea)) {
                g.drawString(font, part, r.cx() - font.width(part) / 2, y, T.cardMuted(), false);
                y += 10;
            }
            if (focused) { tipX = r.right() - 8; tipY = r.y() + 8; }
            if (r.contains(mouseX, mouseY) || focused) tip = List.of(title, Tidepool.tr(sea ? "hatch.sea.tip" : "hatch.land.tip"));
        }
        Tidepool.Rect row = openingRow(f);
        boolean over = row.contains(mouseX, mouseY) || getFocused() != null && getFocused() != choices[0] && getFocused() != choices[1];
        Tidepool.centred(g, font, openingLine(), f.cx(), row.y() + 3, over ? T.text() : T.cardMuted(), false);
        if (over) tip = List.of(openingLine(), Tidepool.tr("hatch.ship.tip"));
        if (seen() > 0) Tidepool.centred(g, font, Tidepool.tr("hatch.habit." + msg.habit()), f.cx(), f.bottom() - 47, GOLD, false);
        Tidepool.centred(g, font, Tidepool.tr("hatch.foot"), f.cx(), f.bottom() - 18, T.text(), false);
        if (tip != null) T.tooltip(g, font, tip, tipX, tipY, width, height);
    }

    /** The server's reason, a lang key with any arguments after "|" ("hatch.sea.water_at|34|north-east"). */
    static String reason(String coded) {
        String[] parts = coded.split("\\|");
        return Tidepool.tr(parts[0], (Object[]) java.util.Arrays.copyOfRange(parts, 1, parts.length));
    }
}
