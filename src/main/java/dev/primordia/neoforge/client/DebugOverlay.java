package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.List;

/**
 * The op debug overlay ({@code /primordia debug}): plain lines from the server, drawn top right over a dark panel.
 * Lines starting with "#" are headings. Hidden while F3 is open or the list is empty.
 */
public final class DebugOverlay {
    private DebugOverlay() {}

    private static volatile List<String> lines = List.of();

    public static void set(List<String> next) {
        lines = List.copyOf(next);
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void render(RenderGuiEvent.Post e) {
            List<String> now = lines;
            Minecraft mc = Minecraft.getInstance();
            if (now.isEmpty() || mc.player == null || mc.getDebugOverlay().showDebugScreen() || mc.options.hideGui) return;
            draw(e.getGuiGraphics(), mc.font, now);
        }
    }

    static void draw(GuiGraphics g, Font font, List<String> now) {
        int width = 0;
        for (String l : now) width = Math.max(width, font.width(text(l)));
        // One step smaller than the game's own size where that still reads well, so it covers less of the play.
        double gui = Minecraft.getInstance().getWindow().getGuiScale();
        float scale = gui >= 3 ? (float) ((gui - 1) / gui) : 1;
        int right = (int) (g.guiWidth() / scale), x = right - width - 6, y = 4, h = now.size() * 10 + 4;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.pose().scale(scale, scale, 1);
        g.fill(x - 4, y - 2, right - 2, y + h, 0xB0000000);
        for (String l : now) {
            boolean head = l.startsWith("#");
            g.drawString(font, text(l), x, y, head ? 0xFFFFD24A : 0xFFE0E0E0, false);
            y += 10;
        }
        g.pose().popPose();
    }

    private static String text(String l) {
        return l.startsWith("#") ? l.substring(1).trim() : l;
    }
}
