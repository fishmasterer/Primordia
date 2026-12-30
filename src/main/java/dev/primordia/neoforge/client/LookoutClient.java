package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.anim.BodyTalk;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Lookouts;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Client side of rearing up to look ({@link Lookouts}): the key, held, and who is seen to be up. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class LookoutClient {
    private LookoutClient() {}

    /** Caps Lock: by the little finger, and used by neither Minecraft nor Primordia. */
    public static final KeyMapping LOOKOUT = new KeyMapping("key.primordia.lookout", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_CAPS_LOCK, PlayerFormClient.CATEGORY);

    private static boolean held;

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(LOOKOUT); }
    }

    /** Whether the key does anything now: the phone dims its button by this. */
    static boolean usable(Minecraft mc) {
        return mc.player != null && (Lookouts.isUp(mc.player) || Lookouts.can(mc.player));
    }

    /** Whether this client's own player is up. */
    public static boolean up() {
        var p = Minecraft.getInstance().player;
        return p != null && Lookouts.SEEN.contains(p.getId());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean now = mc.player != null && mc.screen == null && LOOKOUT.isDown() && Lookouts.can(mc.player);
        if (mc.player != null && now != held) PacketDistributor.sendToServer(new Lookouts.Held(now));
        held = now;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        Lookouts.SEEN.clear();
        held = false;
    }

    public static void told(Lookouts.Shown msg) {
        var level = Minecraft.getInstance().level;
        if (msg.up()) Lookouts.SEEN.add(msg.entity());
        else Lookouts.SEEN.remove(msg.entity());
        ClientForms.talk(msg.entity(), msg.up() ? BodyTalk.LOOKOUT : BodyTalk.NONE, msg.up() ? Integer.MAX_VALUE / 2 : 0);
        if (level != null && level.getEntity(msg.entity()) != null) level.getEntity(msg.entity()).refreshDimensions();
    }
}
