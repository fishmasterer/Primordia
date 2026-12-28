package dev.primordia.neoforge.civ.war;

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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A War Banner (civilization-win-routes.md 4.1): planted by day within 64 blocks of a rival city's gate, it declares a
 * siege (docs/sieges.md). While it stands, a failed assault keeps half the meter; knocked down, the siege ends. Use it for
 * the siege camp ({@link SiegeCamp}), where the town sounds the assault, or during one to see how the siege stands. In a
 * war between towns the siege opens by itself at the next dusk.
 */
public class WarBannerBlock extends Block {
    public static final MapCodec<WarBannerBlock> CODEC = simpleCodec(WarBannerBlock::new);
    static final VoxelShape SHAPE = Block.box(3, 0, 6, 14, 16, 10); // pole on the left, cloth hanging to the right

    public WarBannerBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("block.primordia.war_banner.tip").withStyle(ChatFormatting.GRAY));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && !(p.isShiftKeyDown() && Sieges.takePayoff(p, pos)) && !SiegeCamp.open(p, pos) && !Storm.retreat(p, pos)) Sieges.describe(p, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (!level.isClientSide && by instanceof ServerPlayer p && !Sieges.declare(p, pos)) {
            level.removeBlock(pos, false);
            if (!p.getAbilities().instabuild) {
                ItemStack back = new ItemStack(Sieges.WAR_BANNER_ITEM.get());
                if (!p.getInventory().add(back)) p.drop(back, false);
            }
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level.getServer() != null) Sieges.bannerDown(level.getServer(), level, pos);
        super.onRemove(state, level, pos, now, moved);
    }
}
