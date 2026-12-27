package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.tribe.Outfits;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Who may put a Name Tag or a Lead on a creature: its keeper, or someone who commands its tribe. Vanilla handles both
 * items before {@link CreatureEntity#mobInteract} is asked, for any mob, so wild creatures and other players' could be
 * named and led away.
 */
public final class Handling {
    private Handling() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Handling::interact);
    }

    private static void interact(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof CreatureEntity c) || !c.isAlive() || c.aboard() != null) return;
        ItemStack held = e.getItemStack();
        boolean name = held.is(Items.NAME_TAG) && held.has(DataComponents.CUSTOM_NAME);
        // Whoever already holds its lead can always let go.
        boolean lead = held.is(Items.LEAD) && c.getLeashHolder() != e.getEntity();
        if (!name && !lead) return;
        if (!(e.getEntity() instanceof ServerPlayer p)) {
            // The client doesn't know who commands a tribe: leave the item alone and let the server answer.
            refuse(e, InteractionResult.SUCCESS);
            return;
        }
        if (name) {
            refuse(e, c.mobInteract(p, e.getHand())); // names it our way, or says why not
        } else if (!Outfits.mayDress(p, c)) {
            p.displayClientMessage(Notify.text(c.isTame() ? "entity.creature_entity.not_yours_to_lead" : "entity.creature_entity.wild_lead"), true);
            refuse(e, InteractionResult.FAIL);
        }
    }

    /** Stops vanilla from acting on the click. */
    private static void refuse(PlayerInteractEvent.EntityInteract e, InteractionResult result) {
        e.setCanceled(true);
        e.setCancellationResult(result);
    }
}
