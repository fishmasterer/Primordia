package dev.primordia.neoforge.form;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * A creature with one arm, or none and only its mouth, has no off hand (docs/holding.md). Whatever gets into it, by a key, the inventory, a
 * grave or a change of body, goes back into the inventory, or to the ground when that is full. A player without a creature's body keeps theirs.
 */
public final class OffHand {
    private OffHand() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LivingSwapItemsEvent.Hands e) -> {
            if (!(e.getEntity() instanceof Player p) || has(p)) return;
            e.setCanceled(true);
            if (p instanceof ServerPlayer s) tell(s);
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) empty(p); });
    }

    /** Whether this player has a hand to spare. */
    public static boolean has(Player p) {
        return Forms.genome(p).map(g -> CompanionRules.hands(g, PartDataLoader.INSTANCE) >= 2).orElse(true);
    }

    /** Takes what is in the off hand of a body without one; asked every tick. */
    public static void empty(ServerPlayer p) {
        ItemStack held = p.getOffhandItem();
        if (held.isEmpty() || !p.isAlive() || p.isSpectator() || has(p)) return;
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        p.getInventory().add(held);
        if (!held.isEmpty()) p.drop(held, false);
        tell(p);
    }

    private static void tell(ServerPlayer p) {
        p.displayClientMessage(Component.translatable("primordia.msg.form.no_off_hand"), true);
    }
}
