package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * A Relic Case (Spore parity C2): a glass case on a dark plinth that shows one relic, turning slowly. Use it with a relic
 * to put it in; use it empty-handed to take it out. It works anywhere: in a town, or in a ship's room.
 */
public class RelicCaseBlock extends BaseEntityBlock {
    public static final MapCodec<RelicCaseBlock> CODEC = simpleCodec(RelicCaseBlock::new);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 15, 14);

    public RelicCaseBlock(Properties props) {
        super(props);
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return SHAPE;
    }

    @Nullable @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Entity(pos, state); }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (RelicHunt.RelicItem.id(stack).isEmpty() || !(level.getBlockEntity(pos) instanceof Entity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!be.shown.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            be.set(stack.copyWithCount(1));
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof Entity be) || be.shown.isEmpty()) return InteractionResult.PASS;
        if (!level.isClientSide) {
            ItemStack back = be.shown;
            be.set(ItemStack.EMPTY);
            if (!player.getInventory().add(back)) player.drop(back, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof Entity be && !be.shown.isEmpty())
            Block.popResource(level, pos, be.shown.copy());
        super.onRemove(state, level, pos, newState, moved);
    }

    /** The relic on show. */
    public static class Entity extends BlockEntity {
        ItemStack shown = ItemStack.EMPTY;

        public Entity(BlockPos pos, BlockState state) {
            super(Voyage.RELIC_CASE_ENTITY.get(), pos, state);
        }

        public ItemStack shown() { return shown; }

        void set(ItemStack s) {
            shown = s;
            setChanged();
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.saveAdditional(tag, reg);
            if (!shown.isEmpty()) tag.put("Shown", shown.save(reg));
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
            super.loadAdditional(tag, reg);
            shown = tag.contains("Shown") ? ItemStack.parse(reg, tag.getCompound("Shown")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider reg) { return saveWithoutMetadata(reg); }

        @Override
        public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    }
}
