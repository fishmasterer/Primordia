package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.progress.DnaRewards;
import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Found in chests (see "loot" unlocks). Right-click to unlock the part it holds; a sample of a part you
 * already have turns into DNA instead.
 */
public class GeneticSampleItem extends Item {
    public GeneticSampleItem(Properties props) {
        super(props);
    }

    public static ItemStack of(String partId) {
        ItemStack s = new ItemStack(Primordia.GENETIC_SAMPLE.get());
        s.set(Primordia.SAMPLE_PART.get(), partId);
        return s;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        String part = stack.get(Primordia.SAMPLE_PART.get());
        if (part == null) return InteractionResultHolder.pass(stack);
        if (!dev.primordia.neoforge.form.Forms.isEvolved(player)) {
            // Kept for later: a sample only means something to a creature's body.
            if (!level.isClientSide) player.displayClientMessage(net.minecraft.network.chat.Component.translatable("primordia.sample.hatch_first"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer sp) {
            if (!Progression.unlockPart(sp, part, dev.primordia.core.journal.PartFind.SAMPLE)) Progression.giveDna(sp, DnaRewards.DUPLICATE_SAMPLE, "duplicate sample");
            stack.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        String part = stack.get(Primordia.SAMPLE_PART.get());
        if (part != null) {
            lines.add(Notify.text("progress.genetic_sample_item.part", Progression.prettyPart(part)).withStyle(ChatFormatting.YELLOW));
            lines.add(Notify.text("progress.genetic_sample_item.right_click_unlock").withStyle(ChatFormatting.GRAY));
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        String part = stack.get(Primordia.SAMPLE_PART.get());
        return part == null ? super.getName(stack)
                : Component.translatable(getDescriptionId(stack)).append(": " + Progression.prettyPart(part));
    }
}
