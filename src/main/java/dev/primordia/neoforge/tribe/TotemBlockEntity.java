package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import javax.annotation.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * The Totem's lower half. Holds who placed it (the only one who may found here), once founded the tribe id, and the
 * tribe's 27-slot material store, which hoppers fill and empty like a chest's. Food put in the store (by hand or by
 * hopper) goes into the tribe's food at full value. The tribe itself lives in {@link TribeSavedData}, so breaking the
 * Totem never loses it; the store's items drop.
 */
public class TotemBlockEntity extends BaseContainerBlockEntity implements net.minecraft.world.WorldlyContainer {
    public static final int SIZE = 27;
    /** How often food in the store is moved into the tribe's food, in ticks. */
    static final int FOOD_SWEEP = 20;
    /** How often the pole's rival carvings are checked against the rivals won, in ticks. */
    static final int TROPHY_SWEEP = 100;

    @Nullable private UUID placer;
    @Nullable private UUID tribe;
    /** What the camp has put out round this Totem ({@link CampLand}). */
    static final class Camp {
        /** Where its things stand, and where a player took one away. */
        final it.unimi.dsi.fastutil.longs.LongSet placed = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet(), refused = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
        /** The way its gate looks (a quarter turn count from north), -1 until there is a rival to look toward. */
        int front = -1;
        /** What its chief said about levelling its ground ({@link CampLeveller}). */
        int level = CampLeveller.UNASKED;
        /** What of the camp's plan is level, by name: it isn't dug a second time. */
        final it.unimi.dsi.fastutil.longs.LongSet levelled = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();
    }

    final Camp camp = new Camp();
    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);

    public TotemBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.TOTEM_ENTITY.get(), pos, state);
    }

    public Optional<UUID> placer() { return Optional.ofNullable(placer); }

    public Optional<UUID> tribe() { return Optional.ofNullable(tribe); }

    public void setPlacer(UUID p) {
        placer = p;
        setChanged();
    }

    public void setTribe(@Nullable UUID t) {
        tribe = t;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (placer != null) tag.putUUID("Placer", placer);
        if (tribe != null) tag.putUUID("Tribe", tribe);
        if (!camp.placed.isEmpty()) tag.putLongArray("CampThings", camp.placed.toLongArray());
        if (!camp.refused.isEmpty()) tag.putLongArray("CampRefused", camp.refused.toLongArray());
        if (camp.front >= 0) tag.putInt("CampFront", camp.front);
        if (camp.level != CampLeveller.UNASKED) tag.putInt("CampLevel", camp.level);
        if (!camp.levelled.isEmpty()) tag.putLongArray("CampLevelled", camp.levelled.toLongArray());
        ContainerHelper.saveAllItems(tag, items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        placer = tag.hasUUID("Placer") ? tag.getUUID("Placer") : null;
        tribe = tag.hasUUID("Tribe") ? tag.getUUID("Tribe") : null;
        camp.placed.clear();
        for (long p : tag.getLongArray("CampThings")) camp.placed.add(p);
        camp.refused.clear();
        for (long p : tag.getLongArray("CampRefused")) camp.refused.add(p);
        camp.front = tag.contains("CampFront") ? tag.getInt("CampFront") & 3 : -1;
        camp.level = tag.getInt("CampLevel");
        camp.levelled.clear();
        for (long p : tag.getLongArray("CampLevelled")) camp.levelled.add(p);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
    }

    // ---- the store --------------------------------------------------------------------------------------------

    @Override
    protected Component getDefaultName() {
        return Component.translatable("container.primordia.totem");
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

    /** The store is a tribe's: nothing goes in or out before founding. */
    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return tribe != null;
    }

    private static final int[] ALL = java.util.stream.IntStream.range(0, SIZE).toArray();

    @Override
    public int[] getSlotsForFace(net.minecraft.core.Direction side) {
        return ALL;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable net.minecraft.core.Direction side) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, net.minecraft.core.Direction side) {
        return true;
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return new ChestMenu(Primordia.TOTEM_STORES_MENU.get(), id, inv, this, 3);
    }

    /** Open from beside the Totem, or from beside the Town Hall through its Stores tab (HallDoors). */
    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) || player instanceof net.minecraft.server.level.ServerPlayer sp && dev.primordia.neoforge.civ.HallDoors.covers(sp, worldPosition);
    }

    /** Only players who may live in the tribe open its store. */
    @Override
    public boolean canOpen(Player player) {
        return tribe != null && player instanceof net.minecraft.server.level.ServerPlayer sp && TotemBlock.mayLive(sp, this) && super.canOpen(player);
    }

    /** Moves food from the store into the tribe's food, as far as its cap allows. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, TotemBlockEntity t) {
        if (t.tribe == null || level.getGameTime() % FOOD_SWEEP != 0 || !(level instanceof ServerLevel server)) return;
        level.updateNeighbourForOutputSignal(pos, state.getBlock()); // the food signal follows the store
        // The pole wears one carving for each rival tribe won (and catches up in worlds saved before carvings).
        if (level.getGameTime() % TROPHY_SWEEP == 0) {
            TotemBlock.setTrophies(level, pos, Rivals.of(server.getServer(), t.tribe).stream().filter(dev.primordia.core.tribe.RivalTribe::won).map(dev.primordia.core.tribe.RivalTribe::index).toList());
            TotemBlock.alert(level, pos, RivalRaids.raidOn(t.tribe).isPresent());
        }
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = t.items.get(i);
            int value = Tribes.foodValue(stack);
            if (value <= 0) continue;
            // Hopper food counts toward the daily intake cap; what doesn't fit waits in the store for tomorrow.
            while (!stack.isEmpty() && Tribes.foodRoom(server.getServer(), t.tribe) >= value
                    && Tribes.feedTotem(server.getServer(), t.tribe, value) > 0) {
                stack.shrink(1);
            }
            t.setChanged();
        }
    }
}
