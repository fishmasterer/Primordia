package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Fine;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** A camp's Stores page: the Totem's three rows, over the Nest at its foot. */
public final class TotemStoresScreen extends StoresScreen<ChestMenu> {
    /** The Nest under the Totem these are the stores of, when they were opened from its row of pages and it is still at hand. */
    private BlockPos nest;

    public TotemStoresScreen(ChestMenu menu, Inventory inv, Component title) { super(menu, inv, title); }

    @Override
    protected void init() {
        var at = NestFrame.totem;
        nest = !TownTabs.on() && at != null && minecraft.player != null && at.closerToCenterThan(minecraft.player.position(), 12)
                && minecraft.level.getBlockEntity(at) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity
                && minecraft.level.getBlockEntity(at.below()) instanceof dev.primordia.neoforge.entity.NestBlockEntity ? at.below() : null; // the row goes by way of the Nest
        super.init();
    }

    @Override
    BlockPos nest() { return nest; }

    @Override
    boolean camp() { return true; }

    @Override
    int open() { return menu.getRowCount() * 9; }

    @Override
    int rows() { return menu.getRowCount(); }

    @Override
    String heading() { return title.getString(); }

    @Override
    List<ItemStack> beside() { return List.of(); }

    @Override
    void say(Fine f, double y) {}
}
