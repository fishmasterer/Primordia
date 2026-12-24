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
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.inventory.Slot;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Town Chest (0.24.6 playtest: "the town chest should have a better ui because it's confusing what can be put
 * in"). The chest's three rows on the left; beside them a ledger page: which town it feeds, today's intake of food,
 * materials and money against the daily cap, what it takes (each good's items, with their worth on hover), and the
 * next town level's cost. Hovering any item says what it's worth here, or that the chest won't take it; a wrong
 * item simply doesn't go in.
 *
 * <p>Tribe playtest, Dec 2026 ("town chest needs better design"): drawn in the Town Hall's sandstone skin (the Totem's
 * carved wood on tribe land before a town), slots as inset wells, the page as a card, items in your inventory the
 * chest won't take dimmed, and a line saying why anything is still waiting in the chest.
 */
public final class TownChestScreen extends AbstractContainerScreen<TownChestMenu> {
    static final int PANEL_W = 156, GAP = 6, PAD = 6;
    private static final int MATERIALS = 0xFF9A6B3F, TREASURE = 0xFFC8A030, FOOD = 0xFF5E9A3A, BAD = 0xFFB0442F;
    /** The items the page shows for each good; their worth comes from the data map, so a datapack's numbers show. */
    static final List<Item> MATERIAL_ITEMS = List.of(Items.OAK_LOG, Items.OAK_PLANKS, Items.COBBLESTONE, Items.STONE, Items.BRICKS,
            Items.CLAY_BALL, Items.COPPER_INGOT, Items.IRON_INGOT);
    static final List<Item> TREASURE_ITEMS = List.of(Items.EMERALD, Items.GOLD_INGOT, Items.DIAMOND);
    static final List<Item> FOOD_ITEMS = List.of(Items.BREAD, Items.COOKED_BEEF, Items.CARROT, Items.APPLE, Items.BAKED_POTATO);

    private record Icon(ItemStack stack, int x, int y) {}
    private final List<Icon> icons = new ArrayList<>();
    /** The page's height as last drawn, so the frame grows to hold a long next-level list. */
    private int pageH = 0;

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

    /** Sandstone in a town, carved wood on tribe land, sea-stone anywhere else. */
    private Theme theme() {
        TownChestPanel p = menu.panel;
        return p.town().isEmpty() ? Theme.STONE : p.tribe() ? Theme.TRIBE : Theme.CIV;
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

    /** "Worth 4 materials", "25 money each", "Food for the town: 6", or "The Town Chest won't take this". */
    static Component worth(ItemStack stack) {
        Optional<TownGoods.Value> v = TownGoodsMap.of(stack);
        if (v.isPresent()) {
            String good = TownGoods.name(v.get().good());
            int colour = good.equals("money") ? TREASURE : MATERIALS;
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
        Theme t = theme();
        int h = Math.max(imageHeight, pageH);
        t.panel(g, leftPos - PAD, topPos - PAD, imageWidth + 2 * PAD, h + 2 * PAD);
        for (Slot slot : menu.slots) well(g, t, leftPos + slot.x - 1, topPos + slot.y - 1);
        page(g, t);
    }

    /** One inset slot well in the skin's bar colours. */
    private static void well(GuiGraphics g, Theme t, int x, int y) {
        g.fill(x, y, x + 18, y + 18, t.trough());
        g.fill(x + 1, y + 1, x + 18, y + 18, 0x40FFFFFF);
        g.fill(x + 1, y + 1, x + 17, y + 17, t.troughFill());
    }

    /** The ledger page beside the chest, as a card. */
    private void page(GuiGraphics g, Theme t) {
        icons.clear();
        TownChestPanel p = menu.panel;
        int x0 = leftPos + 176 + GAP, y0 = topPos, w = PANEL_W;
        t.card(g, x0, y0, w, Math.max(imageHeight, pageH));
        int x = x0 + 7, y = y0 + 7, right = x0 + w - 7;
        int ink = t.cardText(), muted = t.cardMuted();
        if (p.town().isEmpty()) {
            y = wrapped(g, "Not on your town's or tribe's land. Place it there and what goes in becomes your goods.", x, y, right - x, BAD);
            y += 4;
        } else {
            // A name too long for the title face is written whole in the body face, on as many lines as it needs
            // (playtest, Dec 2026: "BITCHATATTA TOWN" was cut to "TOWA").
            if (font.width(Tidepool.title(p.town())) <= right - x) {
                t.heading(g, font, p.town(), x, y, right - x);
                y += 13;
            } else {
                y = wrapped(g, p.town(), x, y, right - x, t.head()) + 3;
            }
            if (p.tribe()) {
                y = wrapped(g, "Before a town, food goes to the tribe's store. Materials and money wait for the Town Hall.", x, y, right - x, muted);
                y += 3;
            }
            // The bars stop short of the widest number, so "110/114" never runs over its bar.
            int numW = 0;
            for (OpenTownHallPayload.Good good : p.goods()) numW = Math.max(numW, font.width(good.today() + "/" + good.cap()));
            for (OpenTownHallPayload.Good good : p.goods()) {
                int colour = good.id().equals("food") ? FOOD : good.id().equals("money") ? TREASURE : MATERIALS;
                String name = Character.toUpperCase(good.id().charAt(0)) + good.id().substring(1);
                g.drawString(font, name, x, y, ink, false);
                int bx = x + 52, bw = Math.max(12, right - bx - numW - 4);
                t.bar(g, bx, y + 1, bw, good.cap() <= 0 ? 0 : Math.min(1.0, good.today() / (double) good.cap()), colour);
                String n = good.today() + "/" + good.cap();
                g.drawString(font, n, right - font.width(n), y, good.today() >= good.cap() ? BAD : ink, false);
                y += 10;
            }
            y = wrapped(g, p.tribe() ? "Today's food intake." : "Today's intake. Past the cap, a quarter value.", x, y, right - x, muted);
            if (!p.note().isEmpty()) {
                String why = switch (p.note()) {
                    case "food_full" -> "Food waits here: the store is full until the tribe eats.";
                    case "food_today" -> "Food waits here: today's intake is reached. It goes in tomorrow.";
                    default -> "";
                };
                if (!why.isEmpty()) y = wrapped(g, why, x, y + 2, right - x, BAD);
            }
            y += 3;
        }
        g.fill(x, y, right, y + 1, t.rule());
        y += 4;
        g.drawString(font, "It takes", x, y, ink, false);
        y += 10;
        if (!p.tribe()) {
            y = row(g, "Materials", MATERIALS, MATERIAL_ITEMS, x, y, right);
            y = row(g, "Money", TREASURE, TREASURE_ITEMS, x, y, right);
        }
        y = row(g, "Food", FOOD, FOOD_ITEMS, x, y, right);
        if (!p.next().isEmpty()) {
            y += 2;
            g.drawString(font, "For town level " + (p.level() + 1), x, y, ink, false);
            y += 10;
            for (OpenTownHallPayload.Check c : p.next()) {
                g.drawString(font, Tidepool.fit(font, (c.met() ? "\u2714 " : "\u2022 ") + c.label(), right - x), x, y, c.met() ? FOOD : BAD, false);
                y += 10;
            }
        }
        pageH = y + 6 - y0;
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
        Theme t = theme();
        g.drawString(font, title, titleLabelX, titleLabelY, t.text(), false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, t.text(), false);
        // Dim what the chest won't take in your inventory, so what can go in reads at a glance.
        g.pose().pushPose();
        g.pose().translate(0, 0, 250);
        for (int i = TownChestMenu.SIZE; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.hasItem() && !TownGoodsMap.accepts(slot.getItem())) g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x99201810);
        }
        g.pose().popPose();
    }
}
