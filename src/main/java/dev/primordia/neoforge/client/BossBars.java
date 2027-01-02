package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.look.BossBarLook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

/**
 * Each apex's own health bar ({@link BossBarLook}): a thin frame with small end pieces, as high as Minecraft's bar, and its stagger as a gold
 * line under it instead of a second bar. Every other boss bar stays as it is.
 */
final class BossBars {
    private BossBars() {}

    /** GUI pixels from one apex's bar to the next. */
    private static final int STEP = 20;
    private static final int GOLD = 0xFFDEA02C, GOLD_LIGHT = 0xFFFFE278, GOLD_EMPTY = 0xFF281F14, LINE = 0xEB100D0C, WHITE = 0xFFFFFBE8;

    /** Draws a bar if it is an apex's. How far down it reaches in GUI pixels, 0 when there is nothing of it to draw, -1 when it isn't ours. */
    static int draw(CustomizeGuiOverlayEvent.BossEventProgress e) {
        LerpingBossEvent bar = e.getBossEvent();
        String mark = mark(bar);
        var all = Minecraft.getInstance().gui.getBossOverlay().events;
        if (BossBarLook.isStagger(mark)) {
            for (LerpingBossEvent b : all.values()) if (BossBarLook.staggers(mark, b.getId()) && BossBarLook.of(BossBarLook.body(mark(b))) != null) {
                e.setIncrement(0);
                e.setCanceled(true);
                return 0;
            }
            return -1; // its health bar isn't here: a bar like any other
        }
        String body = BossBarLook.body(mark);
        BossBarLook look = BossBarLook.of(body);
        if (look == null) return -1;
        LerpingBossEvent stagger = null;
        for (LerpingBossEvent b : all.values()) if (BossBarLook.staggers(mark(b), bar.getId())) stagger = b;
        e.setIncrement(STEP);
        e.setCanceled(true);
        return bar(e.getGuiGraphics(), look, body, bar, stagger, e.getY());
    }

    /** Whether an apex's own bar is up. */
    static boolean apex() {
        for (LerpingBossEvent b : Minecraft.getInstance().gui.getBossOverlay().events.values()) if (BossBarLook.body(mark(b)) != null) return true;
        return false;
    }

    /** Whether the bar that is up is this one's: it has its name and its health already. */
    static boolean of(dev.primordia.neoforge.entity.CreatureEntity c) {
        if (!c.isApex()) return false; // nobody else has one of their own
        String name = c.getName().getString();
        for (LerpingBossEvent b : Minecraft.getInstance().gui.getBossOverlay().events.values()) if (b.getName().getString().equals(name)) return true;
        return false;
    }

    private static String mark(BossEvent b) { return b.getName().getStyle().getInsertion(); }

    private static int bar(GuiGraphics g, BossBarLook look, String body, LerpingBossEvent bar, LerpingBossEvent stagger, int y) {
        ResourceLocation art = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/boss/" + body + ".png");
        double scale = Minecraft.getInstance().getWindow().getGuiScale(), dot = BossBarLook.dot(scale) / scale;
        boolean down = stagger != null && BossBarLook.down(mark(stagger));
        int wide = BossBarLook.WIDE, high = BossBarLook.HIGH, rows = BossBarLook.ROWS, top = BossBarLook.TOP;
        // From here on in dots, from the picture's corner, which is on a whole pixel of the screen.
        double left = Math.round((g.guiWidth() - wide * dot) / 2 * scale) / scale;
        g.pose().pushPose();
        g.pose().translate(left, y - top * dot, 0);
        g.pose().scale((float) dot, (float) dot, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(art, 0, 0, 0, 0, wide, high, wide, high + rows);
        double share = bar.getProgress();
        int end = BossBarLook.fill(share), first = BossBarLook.PAD + BossBarLook.IN;
        // The pictures first: a plain fill turns blending off.
        if (share > 0) for (int r = 0; r < rows; r++) {
            int to = share >= 1 ? wide : end - look.edge()[r];
            if (to > 0) g.blit(art, 0, top + 2 + r, 0, high + r, to, 1, wide, high + rows);
        }
        if (share < 1) for (int r = 0; r < rows; r++) {
            int to = end - look.edge()[r], at = top + 2 + r;
            if (to - 2 > first + 6) g.fill(to - 2, at, to, at + 1, 0xFF000000 | look.bright());
        }
        if (stagger != null) {
            int from = BossBarLook.PAD + BossBarLook.LONG / 5, till = BossBarLook.PAD + BossBarLook.LONG * 4 / 5, under = top + BossBarLook.FRAME;
            int to = from + Math.round((till - from) * stagger.getProgress());
            boolean lit = down && Util.getMillis() / 200 % 2 == 0; // open to every blow
            g.fill(from - 1, under, till + 1, under + 3, LINE);
            g.fill(from, under, till, under + 2, GOLD_EMPTY);
            g.fill(from, under, to, under + 1, lit ? WHITE : GOLD_LIGHT);
            g.fill(from, under + 1, to, under + 2, lit ? GOLD_LIGHT : GOLD);
        }
        g.pose().popPose();
        try (Fine f = Fine.open(g)) {
            var font = Tidepool.font();
            // Its state follows the name in gold, in the same line.
            Component name = bar.getName(), says = down ? Component.literal("\u00b7 ").append(stagger.getName().getString()) : Component.empty();
            int gap = down ? font.width(" ") + 1 : 0, all = font.width(name) + gap + font.width(says);
            double at = f.w / 2 - all / 2.0, line = (y - 9) / f.unit;
            f.say(name, at, line, look.name(), 0);
            if (down) f.say(says, at + font.width(name) + gap, line, GOLD_LIGHT, 0);
        }
        RenderSystem.enableBlend();
        return y + (int) Math.ceil((BossBarLook.FRAME + 4) * dot);
    }
}
