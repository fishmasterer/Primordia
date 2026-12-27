package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;

/**
 * The Totem's stores in the tribe's own look: carved wood with a bark frame instead of a plain chest (0.19.0
 * playtest: "stores not textured"). The slots are a chest's three rows.
 */
public final class TotemStoresScreen extends AbstractContainerScreen<ChestMenu> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/totem_stores.png");
    private static final int LABEL = 0xF2E2C4;

    public TotemStoresScreen(ChestMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageHeight = 114 + menu.getRowCount() * 18;
        inventoryLabelY = imageHeight - 94;
    }

    /** The Totem these are the stores of, when one was opened from its row of tabs and is still at hand. */
    private net.minecraft.core.BlockPos totem;

    @Override
    protected void init() {
        super.init();
        var at = NestFrame.totem;
        totem = !TownTabs.on() && at != null && minecraft.player != null && at.closerToCenterThan(minecraft.player.position(), 12)
                && minecraft.level.getBlockEntity(at) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity
                && minecraft.level.getBlockEntity(at.below()) instanceof dev.primordia.neoforge.entity.NestBlockEntity ? at : null; // the row goes by way of the Nest
        if (totem == null) return;
        NestFrame.camp = true;
        Tidepool.Rect f = NestFrame.frame(width, height);
        topPos = f.y() + 44;
        for (var b : NestFrame.buttons(Tidepool.font(), f, NestFrame.TAB_STORES, totem.below())) addRenderableWidget(b);
    }

    /** Letting go of a stack on the frame keeps it in hand. */
    @Override
    protected boolean hasClickedOutside(double mx, double my, int left, int top, int button) {
        return totem == null ? super.hasClickedOutside(mx, my, left, top, button) : !NestFrame.frame(width, height).contains(mx, my);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        if (totem != null) {
            Tidepool.Rect f = NestFrame.frame(width, height);
            dev.primordia.neoforge.client.ui.Theme.TRIBE.panel(g, f);
            dev.primordia.neoforge.client.ui.Theme.TRIBE.titlePlate(g, Tidepool.font(), Tidepool.tr("tribe.tab.stores"), f.cx(), f.y() + 3);
        }
        g.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, LABEL, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
    }
}
