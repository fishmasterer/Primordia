package dev.primordia.neoforge.tribe;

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
            sp.displayClientMessage(Component.literal("Hut Stake turned").withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.SUCCESS;
        }
        BlockPos at = origin(ctx.getClickedPos(), ctx.getClickedFace(), ctx.getLevel(), TribeHuts.suggestions(sp.serverLevel(), s));
        if (TribeHuts.stake(sp, s, at).isPresent()) stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, net.minecraft.world.entity.Entity holder, int slot, boolean selected) {
        if (selected && holder instanceof ServerPlayer sp && sp.tickCount % 40 == 0) {
            String hut = kindOf(stack).map(HutKind::title).orElse("hut");
            sp.displayClientMessage(Component.literal("Hut Stake: " + hut + ". Sneak-use to turn, use at the sky to flip, use on the ground to confirm.")
                    .withStyle(ChatFormatting.GOLD), true);
        }
    }

    public static java.util.Optional<HutKind> kindOf(ItemStack stack) {
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        return s == null ? java.util.Optional.empty() : s.kind();
    }

    @Override
    public Component getName(ItemStack stack) {
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        return Component.literal("Hut Stake" + kindOf(stack).map(k -> ": " + k.title() + " (" + k.style(s.style()).name() + ")").orElse(""));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        kindOf(stack).ifPresent(k -> lines.add(Component.literal(k.effect()).withStyle(ChatFormatting.GRAY)));
        lines.add(Component.literal("Use on the ground inside your tribe's land to stake it").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Sneak + use: turn it. Use at the sky: flip it").withStyle(ChatFormatting.DARK_GRAY));
        TribeHuts.Stake s = stack.get(TribeHuts.STAKE.get());
        if (s != null) s.blueprint().ifPresent(bp -> {
            lines.add(Component.literal("Builders take from the Totem's stores:").withStyle(ChatFormatting.GRAY));
            for (var e : dev.primordia.core.tribe.HutRules.paidWith(bp.cost()).entrySet())
                lines.add(Component.literal("  " + e.getValue() + " ").append(Component.translatable(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(e.getKey())).getDescriptionId()))
                        .withStyle(ChatFormatting.DARK_GRAY));
        });
    }
}
