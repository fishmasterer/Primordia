package dev.thumbwise.client;

import dev.thumbwise.Settings;
import dev.thumbwise.Thumbwise;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** The game's own auto-jump, on while somebody plays by touch and as it was after. Whoever turns it off in the game's options keeps it off until the next time. */
@EventBusSubscriber(modid = Thumbwise.ID, value = Dist.CLIENT)
public final class AutoJump {
    private AutoJump() {}

    private static boolean was, mine;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var option = Minecraft.getInstance().options.autoJump();
        boolean on = Settings.SPEC.isLoaded() && Phone.on() && Settings.AUTO_JUMP.get();
        if (on == was) return;
        was = on;
        if (on && !option.get()) {
            option.set(true);
            mine = true;
        } else if (!on && mine) {
            option.set(false);
            mine = false;
        }
    }
}
