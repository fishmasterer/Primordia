package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.ui.Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;

import java.util.ArrayList;
import java.util.List;

/** Keeps toasts back while a player is on a battlefield, where they would cover the battle's screen, and shows them afterwards. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleQuiet {
    private BattleQuiet() {}

    private static final List<Toast> kept = new ArrayList<>();

    private static boolean inside;

    private static boolean battle() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && FieldLevel.is(mc.level.dimension());
    }

    @SubscribeEvent
    public static void add(ToastAddEvent e) {
        if (!battle() || Toasts.pressing(e.getToast())) return;
        kept.add(e.getToast());
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean was = inside;
        inside = battle();
        if (inside && !was) mc.getToasts().clear(); // those already up: Minecraft's own hints stay for minutes
        if (kept.isEmpty() || mc.level == null || battle()) return;
        List<Toast> now = List.copyOf(kept);
        kept.clear();
        now.forEach(mc.getToasts()::addToast);
    }

    @SubscribeEvent
    public static void out(ClientPlayerNetworkEvent.LoggingOut e) {
        kept.clear();
    }
}
