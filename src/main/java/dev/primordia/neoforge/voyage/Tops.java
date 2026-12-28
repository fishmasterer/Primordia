package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * The tables and counters of a ship's rooms hold one thing each, put down by whoever may furnish and seen by everyone. It is saved
 * with the block. A refit that takes the table away brings it to the door ({@code Interiors.pack}), and a ship with something on
 * a table isn't scrapped.
 */
public final class Tops {
    private Tops() {}

    static void register() {
        // Loads this class, so the block entity is registered with the rest.
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TopEntity>> TOP = Voyage.BLOCK_ENTITIES.register("ship_top",
            () -> BlockEntityType.Builder.of(TopEntity::new, Interiors.TABLE.get(), Interiors.COUNTER.get()).build(null));

    /** What lies on one table. */
    public static class TopEntity extends BlockEntity {
        private ItemStack item = ItemStack.EMPTY;

        TopEntity(BlockPos at, BlockState s) {
            this(TOP.get(), at, s);
        }

        TopEntity(BlockEntityType<?> type, BlockPos at, BlockState s) {
            super(type, at, s);
        }

        /** Whether it is a place for this at all. */
        boolean takes(ItemStack st) {
            return true;
        }

        public ItemStack item() {
            return item;
        }

        void put(ItemStack st) {
            item = st;
            setChanged();
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }

        /** Takes what is there, leaving nothing. */
        ItemStack take() {
            ItemStack was = item;
            if (!was.isEmpty()) put(ItemStack.EMPTY);
            return was;
        }

        @Override
        protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.saveAdditional(t, reg);
            if (!item.isEmpty()) t.put("Item", item.save(reg));
        }

        @Override
        protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.loadAdditional(t, reg);
            item = t.contains("Item") ? ItemStack.parseOptional(reg, t.getCompound("Item")) : ItemStack.EMPTY;
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
            return saveCustomOnly(reg);
        }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }

    /** A table or a counter: Use with something in hand puts one of it down, and with an empty hand takes it back. */
    public static final class TopBlock extends Interiors.FurnitureBlock implements net.minecraft.world.level.block.EntityBlock {
        TopBlock(Rooms.Piece piece, Properties props, double x0, double y0, double z0, double x1, double y1, double z1) {
            super(piece, props, x0, y0, z0, x1, y1, z1);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return new TopEntity(at, s);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos at, Player player, InteractionHand hand, BlockHitResult hit) {
            if (held.isEmpty() || !Interiors.is(level) || !(level.getBlockEntity(at) instanceof TopEntity top)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(player instanceof ServerPlayer p)) return ItemInteractionResult.SUCCESS;
            if (!Interiors.mayTouch(p, at)) return ItemInteractionResult.CONSUME;
            if (!top.item().isEmpty()) {
                give(p, top);
                return ItemInteractionResult.CONSUME;
            }
            if (held.is(Interiors.SHIP_GOODS)) {
                Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.goods_back");
                return ItemInteractionResult.CONSUME;
            }
            top.put(held.copyWithCount(1));
            held.consume(1, p);
            level.playSound(null, at, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.7f, 1);
            return ItemInteractionResult.CONSUME;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            if (!Interiors.is(level) || !(level.getBlockEntity(at) instanceof TopEntity top)) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
            if (!top.item().isEmpty() && Interiors.mayTouch(p, at)) give(p, top);
            return InteractionResult.CONSUME;
        }

        private static void give(ServerPlayer p, TopEntity top) {
            ItemStack st = top.take();
            p.level().playSound(null, top.getBlockPos(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.7f, 1);
            if (!p.getInventory().add(st)) p.drop(st, false);
        }
    }
}
