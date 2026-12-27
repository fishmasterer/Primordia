package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The Nest's Stores tab: its item store, as many slots as the Nest's level opens, over your own inventory. */
public final class NestStoresMenu extends AbstractContainerMenu {
    /** What the page says beside the slots; read once when the tab opens. {@code days}: how long the food lasts. {@code chests}: those the Haulers can reach, nearest first. */
    public record View(BlockPos pos, OpenCreaturesPayload.Shell shell, int food, int days, java.util.List<BlockPos> chests) {
        void write(RegistryFriendlyByteBuf b) {
            BlockPos.STREAM_CODEC.encode(b, pos);
            OpenCreaturesPayload.Shell.CODEC.encode(b, shell);
            b.writeVarInt(food);
            b.writeVarInt(days);
            b.writeCollection(chests, BlockPos.STREAM_CODEC);
        }

        static View read(RegistryFriendlyByteBuf b) {
            return new View(BlockPos.STREAM_CODEC.decode(b), OpenCreaturesPayload.Shell.CODEC.decode(b), b.readVarInt(), b.readVarInt(), b.readList(BlockPos.STREAM_CODEC));
        }
    }

    /** Where the slots are before the screen lays them out for its window: the store, your inventory, your hotbar. */
    public static final int X = 11, STORE_Y = 51, BAG_Y = 123, HOTBAR_Y = 181;

    private final Container store;
    public final View view;
    /** Slots the Nest's level has open. */
    public final int open;

    public NestStoresMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) {
        this(id, inv, new SimpleContainer(NestLevels.storeSlots(NestLevels.MAX)), View.read(b));
    }

    private NestStoresMenu(int id, Inventory inv, Container store, View view) {
        super(Primordia.NEST_STORES_MENU.get(), id);
        this.store = store;
        this.view = view;
        this.open = NestLevels.storeSlots(view.shell().level());
        for (int i = 0; i < open; i++) addSlot(new Slot(store, i, X + i % 9 * 18, STORE_Y + i / 9 * 18));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inv, 9 + i, X + i % 9 * 18, BAG_Y + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inv, i, X + i * 18, HOTBAR_Y));
    }

    /** Opens the Stores tab of an owned Nest that isn't a camp. False if there is none to open. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        if (nest.owner() == null || nest.isCamp() || !nest.mayUse(p)) return false;
        View view = view(p, nest);
        return p.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, player) -> of(id, inv, nest, view),
                net.minecraft.network.chat.Component.translatable("primordia.ui.nest.tab.stores")), view::write).isPresent();
    }

    public static View view(ServerPlayer p, NestBlockEntity nest) {
        return new View(nest.getBlockPos(), CreatureMoves.shell(p, nest), nest.food(), NestCare.days(nest.food(), nest.residents().values()),
                NestJobs.chests(p.serverLevel(), nest).stream().map(c -> ((net.minecraft.world.level.block.entity.BlockEntity) c).getBlockPos()).toList());
    }

    public static NestStoresMenu of(int id, Inventory inv, NestBlockEntity nest, View view) {
        return new NestStoresMenu(id, inv, nest.yard().store(), view);
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().isClientSide || player.distanceToSqr(view.pos().getCenter()) <= CreatureMoves.USE_RANGE * CreatureMoves.USE_RANGE
                && player.level().getBlockEntity(view.pos()) instanceof NestBlockEntity n && !n.isCamp() && n.mayUse((ServerPlayer) player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack in = slot.getItem(), was = in.copy();
        boolean moved = index < open ? moveItemStackTo(in, open, slots.size(), true) : moveItemStackTo(in, 0, open, false);
        if (!moved) return ItemStack.EMPTY;
        if (in.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return was;
    }
}
