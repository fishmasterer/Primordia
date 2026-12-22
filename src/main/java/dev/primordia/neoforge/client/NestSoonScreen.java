package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenNestTabPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import static dev.primordia.neoforge.client.NestFrame.T;

/** The Work and Stores tabs until the Nest's roles and its item store arrive: the frame, and a card on what will be here. */
public class NestSoonScreen extends Screen {
    private final OpenNestTabPayload view;

    public NestSoonScreen(OpenNestTabPayload view) {
        super(Component.literal("Nest"));
        this.view = view;
    }

    static void open(OpenNestTabPayload msg) {
        Minecraft.getInstance().setScreen(new NestSoonScreen(msg));
    }

    private int tab() {
        return view.tab() == NestActionPayload.WORK ? NestFrame.TAB_WORK : NestFrame.TAB_STORES;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render, under the panel.
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = view.shell().camp();
        return NestFrame.clickTab(font, NestFrame.frame(width, height), mx, my, tab(), view.pos()) || super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        Tidepool.Rect f = NestFrame.frame(width, height);
        NestFrame.camp = view.shell().camp();
        NestFrame.draw(g, font, f, view.shell().ownerName(), tab(), view.shell().home(), mouseX, mouseY);
        int w = 240, x = f.cx() - w / 2, y = f.y() + 90;
        NestFrame.card(g, x, y, w, 64, false);
        boolean work = tab() == NestFrame.TAB_WORK;
        g.drawString(font, Tidepool.title(NestFrame.tabName(tab())), x + 10, y + 9, NestFrame.CARD_TITLE, false);
        int ly = NestFrame.wrapped(g, font, Tidepool.tr(work ? "nest.work.soon" : "nest.stores.soon"), x + 10, y + 23, w - 20, T.cardText());
        if (!work) g.drawString(font, Tidepool.tr("nest.stores.food", view.food(), view.foodCapacity()), x + 10, ly + 2, T.cardMuted(), false);
        super.render(g, mouseX, mouseY, partialTick);
    }
}
