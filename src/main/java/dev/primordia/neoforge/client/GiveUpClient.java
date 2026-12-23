package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.GiveUpPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;
import java.util.function.Supplier;

/** Giving up while downed: a key held for two seconds, so a stray press never costs a life, with its hint and bar on screen. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GiveUpClient {
    private GiveUpClient() {}

    /** Counts only while you are downed; {@link HelmClient} registers it with the other keys that share a letter. */
    public static final KeyMapping GIVE_UP = new KeyMapping("key.primordia.give_up", GLFW.GLFW_KEY_X, "key.categories.primordia");
    /** The controller's button for it while a controller is in use; the Controlify bridge sets it. */
    public static Supplier<Optional<Component>> padButton = Optional::empty;

    private static final int HOLD_TICKS = 40, BAR_W = 80;
    private static int held;

    /** Whether this game's own player lies downed. */
    public static boolean downed() {
        Minecraft mc = Minecraft.getInstance();
        return Forms.localDowned && mc.player != null && mc.player.isAlive();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!downed() || !GIVE_UP.isDown()) {
            held = 0;
            return;
        }
        if (++held == HOLD_TICKS) PacketDistributor.sendToServer(new GiveUpPayload()); // once a hold
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!downed() || mc.options.hideGui || mc.screen != null) return;
        GuiGraphics g = e.getGuiGraphics();
        Font font = Tidepool.font();
        Component key = padButton.get().orElseGet(GIVE_UP::getTranslatedKeyMessage);
        Component text = Component.translatable("primordia.ui.give_up", key);
        int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 24, w = Math.max(BAR_W, font.width(text));
        g.fill(cx - w / 2 - 4, y - 3, cx + w / 2 + 4, y + 17, 0x90070D10);
        g.drawString(font, text, cx - font.width(text) / 2, y, Tidepool.TEXT, true);
        float part = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double done = held == 0 ? 0 : Math.min(1, (held + part) / HOLD_TICKS);
        Tidepool.bar(g, cx - BAR_W / 2, y + 11, BAR_W, done, Tidepool.BAD);
    }
}
