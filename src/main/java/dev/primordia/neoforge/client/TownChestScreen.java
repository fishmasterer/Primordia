package dev.primordia.neoforge.client;

import dev.primordia.core.civ.TownGoods;
import dev.primordia.neoforge.civ.TownChestMenu;
import dev.primordia.neoforge.civ.TownChestPanel;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Town Chest (0.24.6 playtest: "the town chest should have a better ui because it's confusing what can be put
 * in"). The chest's three rows on the left; beside them a ledger page: which town it feeds, today's intake of food,
 * materials and wealth against the daily cap, what it takes (each good's items, with their worth on hover), and the
 * next town level's cost. Hovering any item says what it's worth here, or that the chest won't take it; a wrong
 * item simply doesn't go in.
 */
public final class TownChestScreen extends AbstractContainerScreen<TownChestMenu> {
    private static final ResourceLocation CHEST = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    static final int PANEL_W = 156, GAP = 4;
    private static final int PAPER = 0xFFE9DDC0, EDGE = 0xFF5A4630, INK = 0xFF3B2F22, MUTED = 0xFF7A6A55, MET = 0xFF2F7A3A, UNMET = 0xFF9A3B2E;
    private static final int MATERIALS = 0xFF9A6B3F, WEALTH = 0xFFC8A030, FOOD = 0xFF5E9A3A;
    /** The items the page shows for each good; their worth comes from the data map, so a datapack's numbers show. */
    static final List<Item> MATERIAL_ITEMS = List.of(Items.OAK_LOG, Items.OAK_PLANKS, Items.COBBLESTONE, Items.STONE, Items.BRICKS,
            Items.CLAY_BALL, Items.COPPER_INGOT, Items.IRON_INGOT);
    static final List<Item> WEALTH_ITEMS = List.of(Items.EMERALD, Items.GOLD_INGOT, Items.DIAMOND);
    static final List<Item> FOOD_ITEMS = List.of(Items.BREAD, Items.COOKED_BEEF, Items.CARROT, Items.APPLE, Items.BAKED_POTATO);

    private record Icon(ItemStack stack, int x, int y) {}
    private final List<Icon> icons = new ArrayList<>();

    public TownChestScreen(TownChestMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageHeight = 114 + TownChestMenu.ROWS * 18;
        inventoryLabelY = imageHeight - 94;
    }

    @Override
    protected void init() {
        imageWidth = 176 + GAP + PANEL_W;
        super.init();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        for (Icon i : icons)
            if (mouseX >= i.x && mouseX < i.x + 16 && mouseY >= i.y && mouseY < i.y + 16) {
                g.renderComponentTooltip(font, List.of(i.stack.getHoverName(), worth(i.stack)), mouseX, mouseY);
                return;
            }
        renderTooltip(g, mouseX, mouseY);
    }

    /** Every item's tooltip here says what the chest makes of it. */
    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> out = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        out.add(worth(stack));
        return out;
    }

    /** "Worth 4 materials", "1 wealth per 4", "Food for the town: 6", or "The Town Chest won't take this". */
    static Component worth(ItemStack stack) {
        Optional<TownGoods.Value> v = TownGoodsMap.of(stack);
        if (v.isPresent()) {
            String good = v.get().good().id();
            int colour = good.equals("wealth") ? WEALTH : MATERIALS;
            String text = v.get().per() > 1 ? v.get().amount() + " " + good + " per " + v.get().per()
                    : v.get().amount() + " " + good + " each";
            return Component.literal("Town Chest: " + text).withColor(colour & 0xFFFFFF);
        }
        int food = TownGoodsMap.foodValue(stack);
        if (food > 0) return Component.literal("Town Chest: " + food + " food each").withColor(FOOD & 0xFFFFFF);
        return Component.literal("The Town Chest won't take this").withStyle(ChatFormatting.RED);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        int rows = TownChestMenu.ROWS;
        g.blit(CHEST, leftPos, topPos, 0, 0, 176, rows * 18 + 17);
        g.blit(CHEST, leftPos, topPos + rows * 18 + 17, 0, 126, 176, 96);
        page(g);
    }

    /** The ledger page beside the chest. */
    private void page(GuiGraphics g) {
        icons.clear();
        TownChestPanel p = menu.panel;
        int x0 = leftPos + 176 + GAP, y0 = topPos, w = PANEL_W, h = Math.max(imageHeight, 178 + p.next().size() * 10);
        g.fill(x0, y0, x0 + w, y0 + h, EDGE);
        g.fill(x0 + 2, y0 + 2, x0 + w - 2, y0 + h - 2, PAPER);
        int x = x0 + 7, y = y0 + 7, right = x0 + w - 7;
        if (p.town().isEmpty()) {
            y = wrapped(g, "Not on town land. Place it on your town's land and what goes in becomes the town's goods.", x, y, right - x, UNMET);
            y += 4;
        } else {
            g.drawString(font, "Feeds " + p.town(), x, y, INK, false);
            y += 11;
            for (OpenTownHallPayload.Good good : p.goods()) {
                int colour = good.id().equals("food") ? FOOD : good.id().equals("wealth") ? WEALTH : MATERIALS;
                String name = Character.toUpperCase(good.id().charAt(0)) + good.id().substring(1);
                g.drawString(font, name, x, y, INK, false);
                int bx = x + 52, bw = right - bx - 34;
                g.fill(bx, y + 1, bx + bw, y + 7, 0xFFCDBE9C);
                int fill = good.cap() <= 0 ? 0 : (int) Math.round(bw * Math.min(1.0, good.today() / (double) good.cap()));
                g.fill(bx, y + 1, bx + fill, y + 7, colour);
                String n = good.today() + "/" + good.cap();
                g.drawString(font, n, right - font.width(n), y, good.today() >= good.cap() ? UNMET : INK, false);
                y += 10;
            }
            y = wrapped(g, "Today's intake. Past the cap, a quarter value.", x, y, right - x, MUTED);
            y += 3;
        }
        g.drawString(font, "It takes", x, y, INK, false);
        y += 10;
        y = row(g, "Materials", MATERIALS, MATERIAL_ITEMS, x, y, right);
        y = row(g, "Wealth", WEALTH, WEALTH_ITEMS, x, y, right);
        y = row(g, "Food", FOOD, FOOD_ITEMS, x, y, right);
        if (!p.next().isEmpty()) {
            y += 2;
            g.drawString(font, "For town level " + (p.level() + 1), x, y, INK, false);
            y += 10;
            for (OpenTownHallPayload.Check c : p.next()) {
                g.drawString(font, (c.met() ? "\u2714 " : "\u2022 ") + c.label(), x, y, c.met() ? MET : UNMET, false);
                y += 10;
            }
        }
    }

    /** A good's label and a row of its items (hover one for its worth). */
    private int row(GuiGraphics g, String label, int colour, List<Item> items, int x, int y, int right) {
        g.drawString(font, label, x, y, colour, false);
        y += 9;
        int ix = x;
        for (Item item : items) {
            if (ix + 16 > right) break;
            ItemStack stack = new ItemStack(item);
            g.renderItem(stack, ix, y);
            icons.add(new Icon(stack, ix, y));
            ix += 17;
        }
        return y + 18;
    }

    private int wrapped(GuiGraphics g, String text, int x, int y, int width, int colour) {
        for (var line : font.split(Component.literal(text), width)) {
            g.drawString(font, line, x, y, colour, false);
            y += 9;
        }
        return y;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelX, titleLabelY, 0x404040, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0x404040, false);
    }
}
