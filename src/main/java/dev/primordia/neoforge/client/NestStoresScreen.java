package dev.primordia.neoforge.client;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.nest.NestStoresMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.T;

/**
 * The Nest's Stores tab (Nest system design, step 4): the item store with the rows its level hasn't opened yet locked, your
 * inventory under it, and a card with the food store and how many chests the Haulers can reach.
 */
public final class NestStoresScreen extends AbstractContainerScreen<NestStoresMenu> {
    private static final int GRID_W = 9 * 18, CARD_X = 186, CARD_W = 204;

    public NestStoresScreen(NestStoresMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = NestFrame.W;
        imageHeight = NestFrame.H;
    }

    @Override
    protected void init() {
        super.init();
        this.font = Tidepool.font();
        Tidepool.Rect f = NestFrame.frame(width, height);
        leftPos = f.x();
        topPos = f.y();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = false;
        NestFrame.at(menu.view.pos());
        return NestFrame.clickTab(font, NestFrame.frame(width, height), mx, my, NestFrame.TAB_STORES, menu.view.pos()) || super.mouseClicked(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Tidepool.scrim(g, width, height);
        renderBg(g, partial, mouseX, mouseY);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        NestFrame.camp = false;
        NestFrame.at(menu.view.pos());
        var shell = menu.view.shell();
        NestFrame.draw(g, font, NestFrame.frame(width, height), shell.ownerName(), NestFrame.TAB_STORES, shell.home(), mouseX, mouseY);
        int x = leftPos + NestStoresMenu.X - 1;
        int used = 0;
        for (int i = 0; i < menu.open; i++) if (menu.slots.get(i).hasItem()) used++;
        NestFrame.heading(g, font, Tidepool.tr("nest.stores.title"), Tidepool.tr("of", used, menu.open), x, topPos + NestFrame.TOP, GRID_W);
        NestFrame.heading(g, font, Tidepool.tr("nest.stores.carry"), "", x, topPos + NestStoresMenu.BAG_Y - 13, GRID_W);
        for (Slot s : menu.slots) NestFrame.well(g, leftPos + s.x - 1, topPos + s.y - 1, 18, 18, false);
        for (int row = menu.open / 9; row < NestLevels.storeSlots(NestLevels.MAX) / 9; row++) {
            int y = topPos + NestStoresMenu.STORE_Y - 1 + row * 18;
            NestFrame.slate(g, x, y, GRID_W, 17, false, true);
            Tidepool.icon(g, "lock", x + 5, y + 4);
            g.drawString(font, Tidepool.tr("nest.work.locked", row == 1 ? 3 : NestLevels.MAX), x + 18, y + 5, NestFrame.FAINT, false);
        }
        int cx = leftPos + CARD_X, cy = topPos + NestFrame.TOP, food = menu.view.food();
        NestFrame.card(g, cx, cy, CARD_W, 62, false);
        g.drawString(font, Tidepool.title(Tidepool.tr("nest.food.store")), cx + 10, cy + 8, CARD_TITLE, false);
        Tidepool.icon(g, "food", cx + 10, cy + 21);
        g.drawString(font, Tidepool.tr("of", food, NestBlockEntity.FOOD_CAPACITY), cx + 23, cy + 22, T.cardText(), false);
        NestFrame.thinBar(g, cx + 10, cy + 34, CARD_W - 20, food / (double) NestBlockEntity.FOOD_CAPACITY, NestFrame.MOSS, 0xFFD9CAA8);
        NestFrame.wrapped(g, font, Tidepool.tr("nest.stores.food_tip"), cx + 10, cy + 41, CARD_W - 20, T.cardMuted());
        NestFrame.card(g, cx, cy + 70, CARD_W, 90, false);
        int n = menu.view.chests();
        g.drawString(font, Tidepool.title(Tidepool.tr("nest.stores.chests")), cx + 10, cy + 78, CARD_TITLE, false);
        int y = NestFrame.wrapped(g, font, Tidepool.tr(n == 0 ? "nest.stores.no_chests" : n == 1 ? "nest.stores.one_chest" : "nest.stores.some_chests", n),
                cx + 10, cy + 92, CARD_W - 20, n == 0 ? NestFrame.RUST : T.cardText());
        NestFrame.wrapped(g, font, Tidepool.tr("nest.stores.raids"), cx + 10, y + 4, CARD_W - 20, T.cardMuted());
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // The headings are part of the background.
    }
}
