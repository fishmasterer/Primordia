package dev.primordia.neoforge.client;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.nest.NestStoresMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static dev.primordia.neoforge.client.NestSceneScreen.tr;

/** The Nest's Stores page: what it keeps, with the rows its level hasn't opened yet locked, how long its food lasts and the chests its Haulers fill. */
public final class NestStoresScreen extends StoresScreen<NestStoresMenu> {
    public NestStoresScreen(NestStoresMenu menu, Inventory inv, Component title) { super(menu, inv, title); }

    @Override
    BlockPos nest() { return menu.view.pos(); }

    @Override
    boolean camp() { return false; }

    @Override
    int open() { return menu.open; }

    @Override
    int rows() { return NestLevels.storeSlots(NestLevels.MAX) / 9; }

    @Override
    String locked(int row) {
        int level = 1;
        while (level < NestLevels.MAX && NestLevels.storeSlots(level) <= row * 9) level++;
        return Tidepool.tr("nest.work.locked", level);
    }

    @Override
    String heading() { return tr("stores"); }

    @Override
    List<ItemStack> beside() { return food(menu.view.food()); }

    @Override
    void say(Fine f, double y) {
        var v = menu.view;
        line(f, "", Tidepool.tr("nest.stores.raids"), y, PlaceScreen.SOFT);
        String food = v.food() <= 0 ? tr("food_none") : v.days() < 1 ? tr("food_short") : tr(v.days() == 1 ? "food_day" : "food_days", v.days());
        line(f, "food", food, y + 14, v.days() < 1 ? PlaceScreen.BAD : PlaceScreen.WHITE);
        if (v.chests().isEmpty()) {
            if (room()) line(f, "role_hauler", tr("no_chest"), y + 26, PlaceScreen.SOFT);
            return;
        }
        String chests = v.chests().size() == 1 ? tr("one_chest") : tr("chests", v.chests().size());
        if (room()) line(f, "role_hauler", tr("chests_line", chests), y + 26, PlaceScreen.WHITE);
        tag(f, v.chests().get(0).getCenter().add(0, 0.7, 0), chests, PlaceScreen.WHITE, tr("chests_fill"));
    }
}
