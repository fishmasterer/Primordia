package dev.primordia.neoforge.civ;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Places a Claim Post only where {@link ClaimPosts#place} allows: a town leader, under the cap, on a node. */
public class ClaimPostItem extends BlockItem {
    public ClaimPostItem(Block block, Properties props) {
        super(block, props);
    }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        if (ctx.getLevel() instanceof ServerLevel level && ctx.getPlayer() instanceof ServerPlayer p) {
            if (!canPlace(ctx, getBlock().getStateForPlacement(ctx)) || ClaimPosts.place(p, level, ctx.getClickedPos()).isEmpty()) {
                dev.primordia.neoforge.entity.NestBlock.resyncHeld(p);
                return InteractionResult.FAIL;
            }
            InteractionResult r = super.place(ctx);
            if (!r.consumesAction()) ClaimPosts.removed(level.getServer(), level, ctx.getClickedPos());
            return r;
        }
        if (ctx.getLevel().isClientSide) return super.place(ctx);
        return InteractionResult.FAIL;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.primordia.claim_post.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
