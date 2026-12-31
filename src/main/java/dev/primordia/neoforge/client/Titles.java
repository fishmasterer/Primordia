package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.text.TitleFit;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Draws the large words across the middle where Minecraft's own place won't do ({@link TitleFit}): the line under them in several when it
 * is too long, and all of it over the chat and the action bar and left of the pop-ups. Otherwise Minecraft draws them.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Titles {
    private Titles() {}

    /** The title these were found for, and the least room there was since it came: it moves aside once, and not back. */
    private static Component of;
    private static int room, floor;

    @SubscribeEvent
    public static void draw(RenderGuiLayerEvent.Pre e) {
        if (!e.getName().equals(VanillaGuiLayers.TITLE)) return;
        var gui = Minecraft.getInstance().gui;
        if (gui.title == null || gui.titleTime <= 0) {
            of = null;
            return;
        }
        if (draw(e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(false))) e.setCanceled(true);
    }

    private static boolean draw(GuiGraphics g, float partial) {
        var gui = Minecraft.getInstance().gui;
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), h = g.guiHeight(), middle = w / 2;
        if (of != gui.title) {
            of = gui.title;
            room = w - 24;
            floor = h;
        }
        room = Math.min(room, w - 24);
        if (Toasts.sideBottom() > h / 2 - 40) room = Math.min(room, Math.max(200, 2 * (Toasts.sideLeft() - 8 - middle)));
        int title = font.width(gui.title), sub = gui.subtitle == null ? 0 : font.width(gui.subtitle);
        int half = Math.min(room, Math.max(title * 4, sub * 2)) / 2;
        floor = Math.min(floor, Math.min(Hud.chatRows().clear(h, middle - half), Hud.overLine(h)));
        TitleFit fit = TitleFit.of(h, room, title, wide -> sub == 0 ? 0 : font.split(gui.subtitle, wide).size(), Hud.cardTop(), floor);
        if (fit.big() == 4 && fit.lines() < 2 && fit.y() == h / 2 - 40) return false;
        float left = gui.titleTime - partial;
        int alpha = 255;
        if (gui.titleTime > gui.titleFadeOutTime + gui.titleStayTime) alpha = (int) ((gui.titleFadeInTime + gui.titleStayTime + gui.titleFadeOutTime - left) * 255 / Math.max(1, gui.titleFadeInTime));
        if (gui.titleTime <= gui.titleFadeOutTime) alpha = (int) (left * 255 / Math.max(1, gui.titleFadeOutTime));
        alpha = Math.clamp(alpha, 0, 255);
        if (alpha <= 8) return true;
        int ink = alpha << 24 | 0xFFFFFF;
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(middle, fit.y(), 0);
        g.pose().scale(fit.big(), fit.big(), 1);
        g.drawString(font, gui.title, -title / 2, 0, ink, true);
        g.pose().popPose();
        if (sub > 0) {
            g.pose().pushPose();
            g.pose().translate(middle, fit.subY(), 0);
            g.pose().scale(fit.small(), fit.small(), 1);
            int y = 0;
            for (var line : font.split(gui.subtitle, fit.wide())) {
                g.drawString(font, line, -font.width(line) / 2, y, ink, true);
                y += TitleFit.LINE;
            }
            g.pose().popPose();
        }
        RenderSystem.disableBlend();
        return true;
    }
}
