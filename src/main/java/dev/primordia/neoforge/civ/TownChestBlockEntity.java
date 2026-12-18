package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.stream.IntStream;

/** The Town Chest's 27 slots. Which town it feeds comes from the land it stands on, so nothing else is saved. */
public class TownChestBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int SIZE = 27;
    private static final int[] ALL = IntStream.range(0, SIZE).toArray();

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public TownChestBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.TOWN_CHEST_ENTITY.get(), pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable("container.primordia.town_chest");
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> list) {
        items = list;
    }

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return ALL;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return true;
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return new TownChestMenu(id, inv, this, TownChestPanel.EMPTY); // the panel goes to the client with the open packet
    }

    /** Only what the town can use goes in, by hand or by hopper: goods and food. */
    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return TownGoodsMap.accepts(stack);
    }

    /** On town land only the town's own people and allies open it; elsewhere it is an ordinary chest. */
    @Override
    public boolean canOpen(Player player) {
        if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel)) return super.canOpen(player);
        return TownChests.mayOpen(p, this) && super.canOpen(player);
    }

    /** Every second: turn what the chest holds into the town's goods, as far as today's intake allows. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, TownChestBlockEntity chest) {
        if (level.getGameTime() % TownChests.SWEEP != 0 || !(level instanceof ServerLevel server)) return;
        if (TownChests.sweep(server, chest)) chest.setChanged();
        // Whoever has it open sees the goods change as they go in (tribe playtest, Dec 2026: the page only showed
        // what was true when the chest was opened).
        for (var p : server.players())
            if (p.containerMenu instanceof TownChestMenu m && m.shows(chest)) {
                TownChestPanel now = TownChests.panel(p, chest);
                if (!now.equals(m.panel)) {
                    m.panel = now;
                    dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.network.TownChestPanelPayload(now));
                }
            }
    }

    /** The slots, for the sweep. */
    NonNullList<ItemStack> slots() {
        return items;
    }
}
