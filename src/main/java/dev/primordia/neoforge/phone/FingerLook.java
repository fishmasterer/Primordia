package dev.primordia.neoforge.phone;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * A finger on a phone uses things away from where the player looks (docs/phone.md), and the game tells the server of that turn just before. But the server
 * looks along the head, which follows the body only once a tick, so a whistle pointed at a creature went where the player had looked until then.
 */
public final class FingerLook {
    private FingerLook() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> follow(e.getEntity()));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> follow(e.getEntity()));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteract e) -> follow(e.getEntity()));
        bus.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.EntityInteractSpecific e) -> follow(e.getEntity()));
    }

    private static void follow(Player who) {
        if (who instanceof ServerPlayer p) p.setYHeadRot(p.getYRot());
    }
}
