package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.EditorStatusPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;
import java.util.Set;

/** Players this client knows are editing their own body: their name tag reads "Name · evolving…". */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class EditingPlayers {
    private EditingPlayers() {}

    /** Entity ids, cleared on logout (ids are reused between worlds). */
    private static final Set<Integer> EDITING = new HashSet<>();

    public static void status(EditorStatusPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (msg.editing()) EDITING.add(msg.entityId());
            else EDITING.remove(msg.entityId());
        });
    }

    public static boolean isEditing(Player p) {
        return EDITING.contains(p.getId());
    }

    @SubscribeEvent
    public static void nameTag(RenderNameTagEvent e) {
        if (e.getEntity() instanceof Player p && isEditing(p)) {
            e.setContent(e.getContent().copy().append(Component.literal(" \u00B7 ").withStyle(ChatFormatting.GRAY))
                    .append(Component.translatable("primordia.ui.editor.status").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC)));
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        EDITING.clear();
    }
}
