package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The Town Chest's menu: a chest's three rows that only take what the town can use (goods in the
 * {@code primordia:town_goods} data map, and food), so a wrong item simply won't go in, plus the panel the screen
 * shows beside them ({@link TownChestPanel}).
 */
public final class TownChestMenu extends AbstractContainerMenu {
    public static final int ROWS = 3, SIZE = ROWS * 9;
    private final Container chest;
    /** What the screen shows beside the slots; replaced while open as the chest's goods change. */
    public TownChestPanel panel;

    /** The client's side, from the open-menu packet. */
    public TownChestMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, new SimpleContainer(SIZE), TownChestPanel.read(buf));
    }

    public TownChestMenu(int id, Inventory inv, Container chest, TownChestPanel panel) {
        super(Primordia.TOWN_CHEST_MENU.get(), id);
        checkContainerSize(chest, SIZE);
        this.chest = chest;
        this.panel = panel;
        chest.startOpen(inv.player);
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(chest, c + r * 9, 8 + c * 18, 18 + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return TownGoodsMap.accepts(stack);
                    }
                });
        int y = 18 + ROWS * 18 + 13;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, y + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, y + 58));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, SIZE, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    /** Whether this menu shows that chest (server side: the block entity it was opened on). */
    public boolean shows(Container c) {
        return chest == c;
    }

    @Override
    public boolean stillValid(Player player) {
        return chest.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        chest.stopOpen(player);
    }
}
