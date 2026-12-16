package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.blit(TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, LABEL, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
    }
}
