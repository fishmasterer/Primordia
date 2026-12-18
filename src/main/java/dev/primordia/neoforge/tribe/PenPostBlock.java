package dev.primordia.neoforge.tribe;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.tribe.PenRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Raised by a chief inside a fenced Pen near their Totem. Use it to open its nine slots of gathered eggs, feathers
 * and wool (titled with how full the Pen is); sneak-use it for the Pen's whole line. See {@link PenPostBlockEntity}.
 */
public class PenPostBlock extends BaseEntityBlock {
    public static final MapCodec<PenPostBlock> CODEC = simpleCodec(PenPostBlock::new);
    private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 16, 11);

    public PenPostBlock(Properties props) { super(props); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx, java.util.List<net.minecraft.network.chat.Component> lines,
                                net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.primordia.pen_post.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Nullable @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PenPostBlockEntity(pos, state); }

    @Nullable @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, Pens.PEN_POST_ENTITY.get(), PenPostBlockEntity::serverTick);
    }

    /** The tribe a post raised by this player at this spot would serve: theirs, if its Totem is near enough. */
    static Optional<Tribe> tribeFor(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty()) return Optional.empty();
        Tribe.Totem totem = t.get().totem();
        if (!level.dimension().location().toString().equals(totem.dim())) return Optional.empty();
        double dx = pos.getX() - totem.x(), dz = pos.getZ() - totem.z();
        return dx * dx + dz * dz <= (double) PenRules.TOTEM_RANGE * PenRules.TOTEM_RANGE ? t : Optional.empty();
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(placer instanceof ServerPlayer p) || !(level instanceof ServerLevel sl) || !(level.getBlockEntity(pos) instanceof PenPostBlockEntity be)) return;
        be.keepers().set(p);
        Optional<Tribe> t = tribeFor(p, sl, pos);
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.pens.place_near_totem", PenRules.TOTEM_RANGE);
            return;
        }
        be.setTribe(t.get().id());
        be.scan();
        p.displayClientMessage(be.status(), true);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PenPostBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!be.keepers().mayUse(player)) {
            player.displayClientMessage(Notify.text("tribe.pens.not_yours", be.keepers().name()), true);
            return InteractionResult.CONSUME;
        }
        if (player instanceof ServerPlayer sp && be.tribe() == null) {
            // Raised before its keeper led a tribe, or too far from the Totem: try again now.
            tribeFor(sp, (ServerLevel) level, pos).ifPresent(t -> be.setTribe(t.id()));
        }
        be.scan();
        if (!be.enclosure().closed()) be.showLeak((ServerLevel) level);
        if (player.isShiftKeyDown()) player.displayClientMessage(be.status(), true);
        else player.openMenu(be); // titled with the short line; the full one is a sneak-use away
        return InteractionResult.CONSUME;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof PenPostBlockEntity be && !be.keepers().mayBreak(player)) return 0.0f;
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof PenPostBlockEntity be) {
            Containers.dropContents(level, pos, be);
            be.releaseAll();
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
