package dev.primordia.neoforge.nest;

import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.companion.Saddlebags;
import dev.primordia.neoforge.breeding.Breeding;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * Vanilla items used on your own creature (Palworld audit, ideas 3 to 5): a brush makes it moult ({@link Moults}), a chest
 * puts saddlebags on a strong Hauler, shears take them off, and a golden carrot courts it whatever it eats. Each is the
 * vanilla tool's own job on a vanilla animal: the armadillo's brush, the donkey's chest, the courting food.
 */
public final class PackGear {
    private PackGear() {}

    /** Handles the click, or returns null when this item on this creature is none of these and the usual handling goes on. */
    @Nullable
    public static InteractionResult use(CreatureEntity c, Player player, InteractionHand hand, ItemStack stack) {
        if (!c.isTame() || !c.isOwnedBy(player) || c.groupOwner().isPresent() || c.genome().isEmpty() || c.isDowned()) return null;
        boolean client = c.level().isClientSide;
        if (stack.is(Items.BRUSH)) {
            if (!client && player instanceof ServerPlayer sp) Moults.brush(c, sp, stack, hand);
            return InteractionResult.sidedSuccess(client);
        }
        if (stack.is(Items.CHEST) && !c.wearsBags()) {
            if (!client && player instanceof ServerPlayer sp) putOnBags(c, sp, stack);
            return InteractionResult.sidedSuccess(client);
        }
        if (stack.is(Items.SHEARS) && c.wearsBags()) {
            if (!client) {
                c.dropBags(true);
                c.playSound(SoundEvents.DONKEY_CHEST, 1.0f, 0.8f);
                stack.hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
            }
            return InteractionResult.sidedSuccess(client);
        }
        if (stack.is(Items.GOLDEN_CARROT) && player.isShiftKeyDown() && !c.isBaby()) {
            // Any diet takes it as a courtship treat, so a meat-eater's pair can be courted for a mutation too.
            if (!client && player instanceof ServerPlayer sp) Breeding.court(c, sp, stack, BreedingRules.Courtship.GOLDEN);
            return InteractionResult.sidedSuccess(client);
        }
        return null;
    }

    /** A chest on a creature with two or more Hauler pips, while fewer than three of the owner's creatures wear bags. */
    static void putOnBags(CreatureEntity c, ServerPlayer p, ItemStack chest) {
        int pips = c.haulerPips();
        if (Saddlebags.slots(pips) == 0) {
            Notify.bar(p, Notify.Tone.DANGER, "nest.pack_gear.bags_too_weak", c.getName().getString(), Saddlebags.PIPS);
            return;
        }
        int worn = worn(p);
        if (!Saddlebags.mayWear(pips, worn)) {
            Notify.bar(p, Notify.Tone.DANGER, "nest.pack_gear.bags_three", Saddlebags.MAX_WORN);
            return;
        }
        chest.consume(1, p);
        c.setWearsBags(true);
        c.playSound(SoundEvents.DONKEY_CHEST, 1.0f, 1.0f);
        Notify.bar(p, Notify.Tone.NEWS, "nest.pack_gear.bags_on", c.getName().getString(), c.bagSlots());
    }

    /** The owner's loaded creatures that wear bags, in every world. */
    static int worn(ServerPlayer p) {
        int n = 0;
        for (ServerLevel level : p.server.getAllLevels())
            for (var e : level.getAllEntities()) if (e instanceof CreatureEntity c && c.wearsBags() && c.isOwnedBy(p)) n++;
        return n;
    }

    /** Before it faints: the bags and what is in them drop where it stood. */
    public static void fainting(CreatureEntity c) {
        if (!c.wearsBags()) return;
        c.dropBags(true);
        c.level().playSound(null, c.blockPosition(), SoundEvents.DONKEY_CHEST, SoundSource.NEUTRAL, 0.8f, 0.7f);
    }
}
