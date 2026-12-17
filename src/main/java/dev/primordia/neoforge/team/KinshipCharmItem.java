package dev.primordia.neoforge.team;

import dev.primordia.neoforge.util.Notify;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Forms teams without commands. Use it on another player to offer them a place in your team; they use theirs
 * on you to accept. It is not used up. The team screen (K by default) lists your team and has a leave button.
 */
public class KinshipCharmItem extends Item {
    public KinshipCharmItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (!(target instanceof Player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer from && target instanceof ServerPlayer to) {
            Teams.useCharm(from, to);
            from.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Notify.text("team.kinship_charm_item.use_on_player_invite").withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(Notify.text("team.kinship_charm_item.they_use_theirs_on").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
