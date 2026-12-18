package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.tribe.HutKind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Hut Stake (Tribe spec, "Hut Stake placement"; design list 06). "Plan" on the Totem screen gives one for a hut.
 * Holding it shows the hut's ghost outline where you look ({@code HutStakePreview}): green over clear ground, red over
 * anything built. Sneak-use turns it, use at the sky flips it left to right; use on the ground stakes it, takes the
 * food and hands the hut to the builders. Gold markers show good spots around the Totem, and aiming near one snaps
 * the stake onto it ({@link TribeHuts#suggestions}).
 */
public class HutStakeItem extends Item {
    public HutStakeItem(Properties props) {
        super(props);
    }

    /** Where the hut's anchor goes when the player uses the stake on a block face. */
    public static BlockPos origin(BlockPos clicked, Direction face, Level level) {
        if (level.getBlockState(clicked).canBeReplaced()) return clicked;
        return face == Direction.UP ? clicked.above() : clicked.relative(face);
    }

    /** As {@link #origin}, snapped onto a suggested spot when one is close. */
    public static BlockPos origin(BlockPos clicked, Direction face, Level level, List<BlockPos> suggestions) {
        BlockPos o = origin(clicked, face, level);
        return TribeHuts.snap(o, suggestions).orElse(o);
    }

    /** Use at the sky: flip the hut left to right. */
    @Override
    public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level, net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        if (s == null) return net.minecraft.world.InteractionResultHolder.fail(stack);
        if (player instanceof ServerPlayer sp) {
            stack.set(TribeHuts.STAKE.get(), s.flipped());
            sp.playNotifySound(PrimordiaSounds.STAKE.get(), SoundSource.PLAYERS, 0.8f, 0.9f);
            sp.displayClientMessage(Component.literal(dev.primordia.core.work.Blueprint.mirrored(s.flipped().turns())
                    ? "Hut Stake flipped" : "Hut Stake flipped back").withStyle(ChatFormatting.GOLD), true);
        }
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack stack = ctx.getItemInHand();
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        if (s == null) return InteractionResult.FAIL;
        if (!(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (sp.isShiftKeyDown()) {
            stack.set(TribeHuts.STAKE.get(), s.turned());
            sp.playNotifySound(PrimordiaSounds.STAKE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
            Notify.bar(sp, Notify.Tone.NEWS, "tribe.hut_stake_item.hut_stake_turned");
            return InteractionResult.SUCCESS;
        }
        BlockPos at = origin(ctx.getClickedPos(), ctx.getClickedFace(), ctx.getLevel(), TribeHuts.suggestions(sp.serverLevel(), s));
        if (TribeHuts.stake(sp, s, at).isPresent()) stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity holder, int slot, boolean selected) {
        if (selected && holder instanceof ServerPlayer sp && dev.primordia.neoforge.util.Ticks.every(sp, 40)) {
            String hut = kindOf(stack).map(HutKind::title).orElse("hut");
            Notify.bar(sp, Notify.Tone.NEWS, "tribe.hut_stake_item.hut_stake_sneak_use", hut);
        }
    }

    public static java.util.Optional<HutKind> kindOf(ItemStack stack) {
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        return s == null ? java.util.Optional.empty() : s.kind();
    }

    @Override
    public Component getName(ItemStack stack) {
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        return Notify.text("tribe.hut_stake_item.hut_stake", kindOf(stack).map(k -> ": " + k.title() + " (" + k.style(s.style()).name() + ")").orElse(""));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        var tip = dev.primordia.neoforge.util.Tooltips.into(lines);
        kindOf(stack).ifPresent(k -> tip.summary(Component.literal(k.effect())));
        tip.summary(Notify.text("tribe.hut_stake_item.use_on_ground_inside"));
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        if (s != null && s.paid()) tip.summary(Notify.text("tribe.hut_stake_item.packed_up_costs_nothing"));
        else if (s != null) s.kind().ifPresent(k -> tip.summary(Notify.text("tribe.hut_stake_item.costs_food_from_totem", k.food())));
        tip.more(Notify.text("tribe.hut_stake_item.sneak_use_turn_use")).done();
    }
}
