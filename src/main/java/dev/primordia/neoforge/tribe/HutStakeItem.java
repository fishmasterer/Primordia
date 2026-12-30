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
 * The Hut Stake (Tribe spec, "Hut Stake placement"; design list 06). It is crafted, and packing up a hut gives one; the Totem's Huts page places a hut without it.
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
        if (s == null || player.isShiftKeyDown() && !s.paid()) {
            // A crafted stake, or sneaking: choose the hut in hand, beside the Totem's Huts tab (feel audit, finding 2).
            if (player instanceof ServerPlayer sp) pick(sp, stack, s);
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (player instanceof ServerPlayer sp) {
            stack.set(TribeHuts.STAKE.get(), s.flipped());
            sp.playNotifySound(PrimordiaSounds.STAKE.get(), SoundSource.PLAYERS, 0.8f, 0.9f);
            sp.displayClientMessage(Component.literal(dev.primordia.core.work.Blueprint.mirrored(s.flipped().turns())
                    ? "Hut Stake flipped" : "Hut Stake flipped back").withStyle(ChatFormatting.GOLD), true);
        }
        return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /**
     * Sets the stake to the next hut the chief's tribe may plan now, after the one it is for (or the first). It is paid
     * for when it is staked, as a stake from the Huts tab is. Returns whether one was found.
     */
    public static boolean pick(ServerPlayer sp, ItemStack stack, TribeHuts.Stake now) {
        java.util.Optional<dev.primordia.core.tribe.Tribe> t = Tribes.ledBy(sp);
        if (t.isEmpty()) {
            Notify.bar(sp, Notify.Tone.NOTE, "tribe.hut_stake_item.chief_only");
            return false;
        }
        var huts = TribeHuts.here(sp.server, t.get());
        List<HutKind> all = HutKind.PLANNED;
        int from = now == null ? -1 : now.kind().map(all::indexOf).orElse(-1);
        for (int i = 1; i <= all.size(); i++) {
            HutKind k = all.get(Math.floorMod(from + i, all.size()));
            boolean free = TribeHuts.waiting(sp.server, t.get(), k).isPresent();
            int helped = free ? 0 : HutHelp.ready(sp.server, t.get(), k), price = free ? 0 : TribeHuts.food(sp.server, t.get().id(), k) - dev.primordia.core.tribe.HutRules.off(k, helped);
            if (dev.primordia.core.tribe.HutRules.planRefusal(huts, k, free ? Integer.MAX_VALUE : t.get().food() + k.food() - price).isPresent()
                    || dev.primordia.neoforge.work.Blueprints.get(k.style(0).blueprint()).isEmpty()) continue;
            stack.set(TribeHuts.STAKE.get(), new TribeHuts.Stake(k.id(), t.get().id(), now == null ? 0 : now.turns(), 0));
            sp.playNotifySound(PrimordiaSounds.STAKE.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
            if (helped == 0) Notify.bar(sp, Notify.Tone.NEWS, "tribe.hut_stake_item.picked", k.title(), price);
            else Notify.bar(sp, Notify.Tone.NEWS, "tribe.hut_stake_item.picked_helped", k.title(), price, HutHelp.takes(sp.server, t.get(), k, helped));
            return true;
        }
        Notify.bar(sp, Notify.Tone.NOTE, "tribe.hut_stake_item.none_to_pick");
        return false;
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        ItemStack stack = ctx.getItemInHand();
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        if (s == null) {
            if (ctx.getPlayer() instanceof ServerPlayer sp) pick(sp, stack, null);
            return InteractionResult.SUCCESS;
        }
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
            if (stack.get(TribeHuts.STAKE.get()) == null) {
                Notify.bar(sp, Notify.Tone.NEWS, "tribe.hut_stake_item.blank");
                return;
            }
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
        if (s == null) tip.summary(Notify.text("tribe.hut_stake_item.blank"));
        else if (!s.paid()) tip.summary(Notify.text("tribe.hut_stake_item.sneak_sky_pick"));
        tip.more(Notify.text("tribe.hut_stake_item.sneak_use_turn_use"));
        tip.more(Notify.text("tribe.hut_stake_item.rooms")).done();
    }
}
