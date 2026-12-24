package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.OpenEditorPayload;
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
 * Sharing designs, the Minecraft way. A blank Species Card (paper + ink sac) records your current body when
 * you right-click with it. Give the card to someone; when they right-click it at their Nest, the editor opens
 * with that design loaded, and they pay DNA and need the parts unlocked like any other edit.
 */
public class SpeciesCardItem extends Item {
    public SpeciesCardItem(Properties props) {
        super(props);
    }

    public static ItemStack of(Genome g, String designer) {
        ItemStack s = new ItemStack(Primordia.SPECIES_CARD.get());
        s.set(Primordia.CARD_GENOME.get(), g);
        s.set(Primordia.CARD_DESIGNER.get(), designer);
        return s;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
        Genome recorded = stack.get(Primordia.CARD_GENOME.get());
        if (recorded == null) {
            var mine = Forms.genome(sp);
            if (mine.isEmpty()) {
                sp.displayClientMessage(Notify.text("progress.species_card_item.hatch_at_nest_first"), true);
                return InteractionResultHolder.fail(stack);
            }
            ItemStack written = of(mine.get(), sp.getName().getString());
            stack.shrink(1);
            if (stack.isEmpty()) return InteractionResultHolder.success(written);
            if (!sp.getInventory().add(written)) sp.drop(written, false);
            sp.displayClientMessage(Notify.text("progress.species_card_item.recorded_on_species_card", mine.get().name()), true);
            return InteractionResultHolder.success(stack);
        }
        if (!dev.primordia.neoforge.stage.Stages.allows(sp, dev.primordia.core.stage.StageRules.Feature.LAND_EDITOR) || !NestBlock.nestNear(sp.level(), sp.blockPosition())) {
            sp.displayClientMessage(Notify.text("progress.species_card_item.use_this_card_at"), true);
            return InteractionResultHolder.fail(stack);
        }
        Net.send(sp, new OpenEditorPayload(sp.getId(), java.util.Optional.of(recorded)));
        return InteractionResultHolder.success(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        Genome g = stack.get(Primordia.CARD_GENOME.get());
        return g == null ? Component.translatable("item.primordia.species_card.blank")
                : Component.translatable(getDescriptionId(stack)).append(": " + g.name());
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return stack.has(Primordia.CARD_GENOME.get());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        Genome g = stack.get(Primordia.CARD_GENOME.get());
        if (g == null) {
            lines.add(Notify.text("progress.species_card_item.right_click_record_body").withStyle(ChatFormatting.GRAY));
            return;
        }
        String by = stack.get(Primordia.CARD_DESIGNER.get());
        lines.add(Notify.text("progress.species_card_item.designed_by_generation", (by == null ? "?" : by), g.generation()).withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("progress.species_card_item.parts", g.parts().size()).withStyle(ChatFormatting.DARK_GRAY));
        lines.add(Notify.text("progress.species_card_item.right_click_at_nest").withStyle(ChatFormatting.GRAY));
        lines.add(Notify.text("progress.species_card_item.display_and_copy").withStyle(ChatFormatting.DARK_GRAY));
    }
}
