package dev.primordia.neoforge.voyage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import dev.primordia.neoforge.util.Notify;

/**
 * Storage aboard that isn't the hold (interiors brief R1): a Locker shows each player their own 18 slots, the same in every
 * locker of that ship, kept with the ship's inside ({@link RoomStore}); and the Galley's Larder, 9 slots of food. Nothing
 * placed by one player is ever seen or taken by another.
 */
public final class Lockers {
    private Lockers() {}

    public static final DeferredBlock<LockerBlock> LOCKER = Voyage.BLOCKS.register("ship_locker",
            () -> new LockerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2f, 6f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredItem<BlockItem> LOCKER_ITEM = Voyage.ITEMS.register("ship_locker", () -> new BlockItem(LOCKER.get(), new Item.Properties()));

    static void register() {
        // Loads this class, so the block and its item are registered with the rest.
    }

    /** Opens a player's own locker of the ship they are inside. */
    static void open(ServerPlayer p, int plot) {
        Voyage.Data d = Voyage.Data.get(p.server);
        NonNullList<ItemStack> mine = d.rooms(plot).locker(p.getUUID());
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new StoreMenu(MenuType.GENERIC_9x2, id, inv, new Store(mine, d), 2, plot, false),
                Component.translatable("block.primordia.ship_locker")));
    }

    /**
     * Gives back the lockers of everyone who may no longer furnish this ship (a right taken back, a lock, a team left). An open
     * locker is shut first, so nothing is both handed back and still in it. Online, it goes to their pockets, and what won't
     * fit lies at their own feet for them alone; offline, it waits for them and comes when they next join. Nobody else ever
     * holds it, not the owner either.
     */
    static void handBack(MinecraftServer server, java.util.UUID owner, int plot) {
        if (plot == 0) return;
        Voyage.Data d = Voyage.Data.get(server);
        RoomStore store = d.rooms.get(plot);
        if (store == null) return;
        for (java.util.UUID who : java.util.List.copyOf(store.lockers.keySet())) {
            if (Hangars.mayFurnish(server, who, owner)) continue;
            ServerPlayer them = server.getPlayerList().getPlayer(who);
            if (them != null && them.containerMenu instanceof StoreMenu m && m.plot == plot) them.closeContainer();
            java.util.List<ItemStack> items = new java.util.ArrayList<>();
            NonNullList<ItemStack> locker = store.lockers.remove(who);
            for (int i = 0; i < locker.size(); i++) {
                if (!locker.get(i).isEmpty()) items.add(locker.get(i));
                locker.set(i, ItemStack.EMPTY);
            }
            d.setDirty();
            if (items.isEmpty()) continue;
            if (them == null) d.returns.computeIfAbsent(who, k -> new java.util.ArrayList<>()).addAll(items);
            else give(them, items, "voyage.inside.locker_back");
        }
    }

    /** What waited for a player who was away when their locker was taken back. */
    static void welcome(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        java.util.List<ItemStack> items = d.returns.remove(p.getUUID());
        if (items == null) return;
        d.setDirty();
        give(p, items, "voyage.inside.locker_returned");
    }

    private static void give(ServerPlayer p, java.util.List<ItemStack> items, String told) {
        for (ItemStack st : items) {
            p.getInventory().add(st);
            if (st.isEmpty()) continue;
            net.minecraft.world.entity.item.ItemEntity left = new net.minecraft.world.entity.item.ItemEntity(p.serverLevel(), p.getX(), p.getY() + 0.5, p.getZ(), st);
            left.setTarget(p.getUUID());
            left.setUnlimitedLifetime();
            left.setNoPickUpDelay();
            p.serverLevel().addFreshEntity(left);
        }
        Notify.bar(p, Notify.Tone.NOTE, told);
    }

    /** Opens the Galley's larder: food only. */
    static void openLarder(ServerPlayer p, int plot) {
        Voyage.Data d = Voyage.Data.get(p.server);
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new StoreMenu(MenuType.GENERIC_9x1, id, inv, new Store(d.rooms(plot).larder(), d), 1, plot, true),
                Component.translatable("block.primordia.ship_larder")));
    }

    /** A store's slots, saved with the plot as they change. */
    static final class Store implements Container {
        private final NonNullList<ItemStack> items;
        private final Voyage.Data data;

        Store(NonNullList<ItemStack> items, Voyage.Data data) {
            this.items = items;
            this.data = data;
        }

        @Override
        public int getContainerSize() {
            return items.size();
        }

        @Override
        public boolean isEmpty() {
            return items.stream().allMatch(ItemStack::isEmpty);
        }

        @Override
        public ItemStack getItem(int slot) {
            return items.get(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int n) {
            ItemStack out = net.minecraft.world.ContainerHelper.removeItem(items, slot, n);
            if (!out.isEmpty()) setChanged();
            return out;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack out = items.get(slot);
            items.set(slot, ItemStack.EMPTY);
            setChanged();
            return out;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            items.set(slot, stack);
            setChanged();
        }

        @Override
        public void setChanged() {
            data.setDirty();
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < items.size(); i++) items.set(i, ItemStack.EMPTY);
            setChanged();
        }
    }

    /** A store's menu: open while its user stays inside that ship. A larder takes only food. */
    static final class StoreMenu extends ChestMenu {
        final int plot;
        private final Container store;

        StoreMenu(MenuType<?> type, int id, net.minecraft.world.entity.player.Inventory inv, Container store, int rows, int plot, boolean food) {
            super(type, id, inv, store, rows);
            this.plot = plot;
            this.store = store;
            if (food) for (int i = 0; i < store.getContainerSize(); i++) {
                net.minecraft.world.inventory.Slot was = slots.get(i);
                net.minecraft.world.inventory.Slot only = new net.minecraft.world.inventory.Slot(store, i, was.x, was.y) {
                    @Override
                    public boolean mayPlace(ItemStack st) {
                        return st.has(net.minecraft.core.component.DataComponents.FOOD);
                    }
                };
                only.index = i;
                slots.set(i, only);
            }
        }

        @Override
        public boolean stillValid(Player player) {
            if (!(player instanceof ServerPlayer p) || Interiors.plotOf(p) != plot) return false;
            Interiors.Plot x = Voyage.Data.get(p.server).plots.get(plot);
            return x != null && Hangars.mayFurnish(p.server, p.getUUID(), x.owner()); // shut when the right goes
        }
    }

    /** A locker: in a ship's rooms it opens its user's own 18 slots; anywhere else it is only furniture. */
    public static class LockerBlock extends HorizontalDirectionalBlock {
        public static final com.mojang.serialization.MapCodec<LockerBlock> CODEC = simpleCodec(LockerBlock::new);

        public LockerBlock(Properties props) {
            super(props);
            registerDefaultState(defaultBlockState().setValue(FACING, net.minecraft.core.Direction.NORTH));
        }

        @Override
        protected com.mojang.serialization.MapCodec<? extends HorizontalDirectionalBlock> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
            int plot = Interiors.plotOf(p);
            if (plot == 0 || plotAt(pos) != plot) Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.locker_aboard");
            else if (Interiors.furnishes(p, pos)) open(p, plot);
            return InteractionResult.CONSUME;
        }

        private static int plotAt(BlockPos pos) {
            return dev.primordia.core.voyage.ship.Rooms.plotAt(pos.getX(), pos.getZ());
        }
    }
}
