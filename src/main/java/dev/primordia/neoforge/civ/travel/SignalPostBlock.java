package dev.primordia.neoforge.civ.travel;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A Signal Post: use it to pick where to go, sneak-use to ring it and go there (research 13.2). */
public class SignalPostBlock extends Block {
    public static final MapCodec<SignalPostBlock> CODEC = simpleCodec(SignalPostBlock::new);

    public SignalPostBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("block.primordia.signal_post.tip").withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) SignalPosts.used(p, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (!level.isClientSide && by instanceof ServerPlayer p && !SignalPosts.placed(p, pos)) {
            level.removeBlock(pos, false);
            if (!p.getAbilities().instabuild) {
                ItemStack back = new ItemStack(SignalPosts.SIGNAL_POST_ITEM.get());
                if (!p.getInventory().add(back)) p.drop(back, false);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level.getServer() != null) SignalPosts.removed(level.getServer(), level, pos);
        super.onRemove(state, level, pos, now, moved);
    }
}
