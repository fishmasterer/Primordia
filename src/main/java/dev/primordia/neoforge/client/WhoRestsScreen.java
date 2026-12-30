package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.BeastTile;
import dev.primordia.neoforge.client.ui.BodyStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import dev.primordia.neoforge.network.WhoRestsPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A new friend stands before a player whose party is full, and they pressed Swap ({@link FriendPopUp}): tap who rests in the box instead, or send the friend there. */
public final class WhoRestsScreen extends Screen implements Busy {
    private final WhoRestsPayload.Ask ask;
    private final String name;
    private boolean answered;
    private double w, h;
    private FinePress box;
    private static final int GAP = 9;

    WhoRestsScreen(WhoRestsPayload.Ask ask, String name) {
        super(Component.literal(Tidepool.tr("who_rests.title", name)));
        this.ask = ask;
        this.name = name;
    }

    @Override
    protected void init() {
        w = Fine.from(width);
        h = Fine.from(height);
        box = addRenderableWidget(FinePress.plaque(Tidepool.tr("who_rests.box", Tidepool.fit(Tidepool.font(), name, 90)), () -> answer(null)));
        box.at((w - box.wide()) / 2, h - 24);
    }

    private double tile() {
        int n = ask.party().size();
        return Math.floor(Math.min((w - 20 + GAP) / n - GAP, Math.clamp(h * 0.22, 40, 94)));
    }

    private double tileX(int i) {
        int n = ask.party().size();
        return (w - n * (tile() + GAP) + GAP) / 2 + i * (tile() + GAP);
    }

    private double tileY() { return h - 34 - tile(); }

    private int tileAt(double x, double y) {
        for (int i = 0; i < ask.party().size(); i++) if (x >= tileX(i) - 2 && x < tileX(i) + tile() + 2 && y >= tileY() - 2 && y < tileY() + tile() + 2) return i;
        return -1;
    }

    private void answer(UUID rests) {
        if (answered) return;
        answered = true;
        PacketDistributor.sendToServer(new WhoRestsPayload(ask.friend().id(), Optional.ofNullable(rests)));
        onClose();
    }

    /** Closed without a word, the friend goes to the box. */
    @Override
    public void onClose() {
        if (!answered) answer(null);
        else super.onClose();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.level.getEntity(ask.creature()) == null) {
            answered = true;
            onClose();
        } else if (minecraft.player.hurtTime > 0 && !answered) { // they have to see to that first: it asks at the side again
            answered = true;
            onClose();
            FriendPopUp.again(ask, name);
        }
    }

    @Override
    public void busy(Places to) {
        for (int i = 0; i < ask.party().size(); i++) to.fine(tileX(i), tileY(), tile(), tile());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        int at = tileAt(Fine.from(mx), Fine.from(my));
        if (at < 0) return false;
        Tidepool.click();
        answer(ask.party().get(at).id());
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        BodyStills.frame();
        List<Row> party = ask.party();
        int hot = tileAt(Fine.from(mouseX), Fine.from(mouseY));
        try (Fine f = Fine.open(g)) {
            double y = tileY() - 30;
            f.shade(0, y - 40, w, 40, 0xF018110C, true);
            f.box(0, y, w, h - y, 0xF018110C);
            f.say(Tidepool.title(Tidepool.fitTitle(font, title.getString(), (int) w - 16)), w / 2, y, 0xFFF0C766, 0.5);
            f.say(Component.literal(Tidepool.fit(Tidepool.font(), Tidepool.tr("who_rests.how"), (int) w - 16)), w / 2, y + 14, 0xFFF7EDD6, 0.5);
            for (int i = 0; i < party.size(); i++)
                BeastTile.draw(f, g, party.get(i), party.get(i).name(), tileX(i), tileY(), tile(), tile(), i == hot ? BeastTile.How.HOT : BeastTile.How.PLAIN, 1, false, "");
        }
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
