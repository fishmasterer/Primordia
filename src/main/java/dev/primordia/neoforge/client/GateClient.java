package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.network.GatheringAnswerPayload;
import dev.primordia.neoforge.network.GatheringPayload;
import dev.primordia.neoforge.network.LeaveArenaPayload;
import dev.primordia.neoforge.client.ui.Tidepool;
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
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/** The way into an apex's arena and out of it: the screen at the gate, and the key held to leave the fight. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GateClient {
    private GateClient() {}

    /** Held for a moment, so nobody leaves by a slip. {@link HelmClient} registers it. */
    public static final KeyMapping LEAVE = new KeyMapping(Arenas.LEAVE_KEY, GLFW.GLFW_KEY_BACKSPACE, "key.categories.primordia");
    private static final int HOLD_TICKS = 40, BAR_W = 80;
    private static int held;

    public static void receive(GatheringPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            GateScreen at = mc.screen instanceof GateScreen s ? s : null;
            if (msg.now().isEmpty()) {
                if (at != null) mc.setScreen(null); // not onClose, which says that they leave
            } else if (at != null) at.refresh(msg.now().get());
            else if (msg.open()) mc.setScreen(new GateScreen(msg.fire(), new double[]{msg.x(), msg.z()}, msg.now().get(),
                    a -> PacketDistributor.sendToServer(new GatheringAnswerPayload(a.act().ordinal(), Optional.ofNullable(a.who())))));
        });
    }

    private static boolean there(Minecraft mc) { return mc.player != null && mc.level != null && ArenaLevel.borrowed(mc.level) && !GiveUpClient.downed(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!there(Minecraft.getInstance()) || !LEAVE.isDown()) held = 0;
        else if (++held == HOLD_TICKS) PacketDistributor.sendToServer(new LeaveArenaPayload());
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (held == 0 || !there(mc) || mc.options.hideGui || mc.screen != null) return;
        GuiGraphics g = e.getGuiGraphics();
        Font font = Tidepool.font();
        Component text = Component.translatable("primordia.ui.gate.leaving");
        int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 24, w = Math.max(BAR_W, font.width(text));
        g.fill(cx - w / 2 - 4, y - 3, cx + w / 2 + 4, y + 17, 0x90070D10);
        g.drawString(font, text, cx - font.width(text) / 2, y, Tidepool.TEXT, true);
        Tidepool.bar(g, cx - BAR_W / 2, y + 11, BAR_W, Math.min(1, (held + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / HOLD_TICKS), Tidepool.BAD);
    }
}
