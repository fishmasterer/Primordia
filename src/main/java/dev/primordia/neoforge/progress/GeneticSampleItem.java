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
 * Found in chests (see "loot" unlocks) and dropped by creatures. Walking over one as a creature takes it in at once
 * ({@link #pickup}); one already in the inventory (from a chest) is used with right-click. A sample of a part you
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

    /**
     * A creature that walks over a sample takes it in at once: the part is unlocked (or refined, or paid in DNA if
     * there is nothing left to learn from it) and nothing goes into the inventory (playtest 0.25.8: "the looted
     * parts still fill up the inventory really fast"). A player who hasn't hatched picks it up as an item to keep.
     */
    static void pickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre e) {
        var item = e.getItemEntity();
        if (!item.getItem().is(Primordia.GENETIC_SAMPLE.get()) || !(e.getPlayer() instanceof ServerPlayer p)) return;
        String part = item.getItem().get(Primordia.SAMPLE_PART.get());
        if (part == null || !dev.primordia.neoforge.form.Forms.isEvolved(p)) return;
        e.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE);
        if (item.isRemoved() || item.hasPickUpDelay()) return;
        if (item.getTarget() != null && !item.getTarget().equals(p.getUUID())) return;
        int n = item.getItem().getCount();
        item.discard();
        for (int i = 0; i < n; i++)
            if (!Progression.unlockPart(p, part, dev.primordia.core.journal.PartFind.SAMPLE)) Progression.giveDna(p, DnaRewards.DUPLICATE_SAMPLE, "duplicate sample");
        p.serverLevel().playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.3f, 1.6f);
    }

    /** For game tests: a pickup with no delay. */
    public static void forTestsPickup(ServerPlayer p, net.minecraft.world.entity.item.ItemEntity e) {
        e.setNoPickUpDelay();
        pickup(new net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre(p, e));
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
