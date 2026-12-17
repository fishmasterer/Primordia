package dev.primordia.neoforge.goods;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * The Barter Stump's five slots, shown in a hopper-sized menu to the owner:
 * {@link #LOT} is what one trade sells, {@link #PRICE} what it costs, {@link #STOCK} refills the lot after a sale,
 * and {@link #TAKINGS_FIRST}.. hold what buyers paid. Hoppers and pipes can't reach the slots from any side.
 */
public class BarterStumpBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int LOT = 0, PRICE = 1, STOCK = 2, TAKINGS_FIRST = 3, SIZE = 5;
    /** Meter change between buyer and seller (and their tribes) for each trade. */
    public static final int TRADE_METER = 1;
    private static final int[] NO_SLOTS = new int[0];

    private NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    @Nullable private UUID owner;
    private String ownerName = "";

    public BarterStumpBlockEntity(BlockPos pos, BlockState state) {
        super(Goods.BARTER_STUMP_ENTITY.get(), pos, state);
    }

    public void setOwner(Player p) {
        owner = p.getUUID();
        ownerName = p.getScoreboardName();
        setChanged();
    }

    @Nullable public UUID owner() { return owner; }

    /** The owner, or anyone at all while nobody owns it (a stump placed by a command). */
    public boolean isOwner(Player p) {
        return owner == null || owner.equals(p.getUUID());
    }

    public ItemStack lot() { return items.get(LOT); }
    public ItemStack price() { return items.get(PRICE); }

    /** Tells a visitor what's for sale. */
    public void describe(ServerPlayer p) {
        if (lot().isEmpty() || price().isEmpty()) {
            p.displayClientMessage(Component.literal(ownerName + "'s Barter Stump has nothing for sale."), true);
            return;
        }
        p.displayClientMessage(Component.literal(ownerName + " sells " + words(lot()) + " for " + words(price())
                + ". Hold the price and use the stump to trade."), true);
    }

    private static String words(ItemStack s) {
        return s.getCount() + " " + s.getHoverName().getString();
    }

    public enum Sale { DONE, NOTHING_FOR_SALE, WRONG_ITEM, NOT_ENOUGH, FULL }

    /** A visitor holding {@code held} buys one lot. */
    public Sale buy(ServerPlayer buyer, ItemStack held) {
        Sale s = trade(buyer, held);
        switch (s) {
            case NOTHING_FOR_SALE, WRONG_ITEM -> describe(buyer);
            case NOT_ENOUGH -> buyer.displayClientMessage(Component.literal("You need " + words(price()) + "."), true);
            case FULL -> buyer.displayClientMessage(Component.literal("The stump is full. " + ownerName + " must collect their takings first."), true);
            case DONE -> {
                buyer.displayClientMessage(Component.literal("You bought " + words(lastSold) + " from " + ownerName + "."), true);
                ServerPlayer seller = owner == null ? null : buyer.server.getPlayerList().getPlayer(owner);
                if (seller != null) seller.sendSystemMessage(Component.literal(buyer.getScoreboardName() + " bought " + words(lastSold)
                        + " at your Barter Stump.").withStyle(ChatFormatting.GREEN));
            }
        }
        return s;
    }

    private ItemStack lastSold = ItemStack.EMPTY;

    private Sale trade(ServerPlayer buyer, ItemStack held) {
        ItemStack lot = lot(), price = price();
        if (lot.isEmpty() || price.isEmpty()) return Sale.NOTHING_FOR_SALE;
        if (!ItemStack.isSameItemSameComponents(held, price)) return Sale.WRONG_ITEM;
        if (held.getCount() < price.getCount()) return Sale.NOT_ENOUGH;
        if (!roomForTakings(price)) return Sale.FULL;
        // Pay, hand over the lot, refill it from stock.
        storeTakings(held.split(price.getCount()));
        lastSold = lot.copy();
        ItemStack bought = lot.copy();
        items.set(LOT, ItemStack.EMPTY);
        if (!buyer.getInventory().add(bought)) buyer.drop(bought, false);
        restock();
        setChanged();
        level.playSound(null, worldPosition, PrimordiaSounds.TRADE_DEAL.get(), SoundSource.BLOCKS, 0.7f, 1.1f);
        if (owner != null && !owner.equals(buyer.getUUID())) {
            Relations.change(buyer.server, Side.player(buyer.getUUID()), Side.player(owner), TRADE_METER);
            var a = Tribes.ledBy(buyer);
            var b = dev.primordia.neoforge.tribe.TribeSavedData.get(buyer.server).ledBy(owner);
            if (a.isPresent() && b.isPresent() && !a.get().id().equals(b.get().id()))
                Relations.change(buyer.server, Side.tribe(a.get().id()), Side.tribe(b.get().id()), TRADE_METER);
        }
        return Sale.DONE;
    }

    /** Moves the next lot's worth from stock into the lot slot, if the stock is the same item. */
    private void restock() {
        ItemStack stock = items.get(STOCK);
        if (lastSold.isEmpty() || !ItemStack.isSameItemSameComponents(stock, lastSold) || stock.getCount() < lastSold.getCount()) return;
        items.set(LOT, stock.split(lastSold.getCount()));
    }

    private boolean roomForTakings(ItemStack pay) {
        int room = 0;
        for (int i = TAKINGS_FIRST; i < SIZE; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) room += pay.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(s, pay)) room += s.getMaxStackSize() - s.getCount();
        }
        return room >= pay.getCount();
    }

    private void storeTakings(ItemStack pay) {
        for (int i = TAKINGS_FIRST; i < SIZE && !pay.isEmpty(); i++) {
            ItemStack s = items.get(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, pay)) {
                int n = Math.min(pay.getCount(), s.getMaxStackSize() - s.getCount());
                s.grow(n);
                pay.shrink(n);
            }
        }
        for (int i = TAKINGS_FIRST; i < SIZE && !pay.isEmpty(); i++) {
            if (items.get(i).isEmpty()) items.set(i, pay.split(pay.getMaxStackSize()));
        }
    }

    // ---- container plumbing --------------------------------------------------------------------------------

    @Override
    protected Component getDefaultName() {
        return Component.translatable("container.primordia.barter_stump");
    }

    @Override
    protected NonNullList<ItemStack> getItems() { return items; }

    @Override
    protected void setItems(NonNullList<ItemStack> items) { this.items = items; }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) {
        return new HopperMenu(id, inv, this);
    }

    @Override
    public int getContainerSize() { return SIZE; }

    @Override
    public boolean stillValid(Player player) {
        return isOwner(player) && super.stillValid(player);
    }

    @Override
    public int[] getSlotsForFace(Direction side) { return NO_SLOTS; }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) { return false; }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) { return false; }

    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", ownerName);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
    }

    /** Clients get the lot and price (for the renderer) and the owner's name. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
