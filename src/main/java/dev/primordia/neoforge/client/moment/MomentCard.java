package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Turn;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.Hud;
import dev.primordia.neoforge.client.Turns;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * The one small card a big moment ends on: a word in the moment's colour, a name and a line. A moment with a view of its own draws it
 * over its lower bar; {@link #show} puts the same card up over play, for a moment that leaves the controls alone or is turned off.
 *
 * @param kick   the word over the name, "Befriended", or empty
 * @param colour the kick's and the edges', RGB
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public record MomentCard(String kick, String name, String line, int colour) {
    private static final int HIGH = 42;
    private static final double SHOWN = 5;

    private static MomentCard up;
    private static double seconds;

    public static boolean up() { return up != null; }

    /** Puts it up over play for five seconds. A later one takes its place. */
    public static void show(MomentCard c) {
        up = c;
        seconds = 0;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (up == null || Minecraft.getInstance().isPaused() || !Turns.may(Turn.MOMENT)) return; // it waits until it can be read
        seconds += 0.05;
        if (seconds >= SHOWN || Minecraft.getInstance().level == null) up = null;
    }

    @SubscribeEvent
    public static void over(RenderGuiEvent.Post e) {
        if (up == null || !Turns.may(Turn.MOMENT) || Minecraft.getInstance().options.hideGui) return;
        GuiGraphics g = e.getGuiGraphics();
        double t = seconds + e.getPartialTick().getGameTimeDeltaPartialTick(false) / 20, k = Ease.soft(0, 0.35, t) * (1 - Ease.soft(SHOWN - 0.5, SHOWN - 0.1, t));
        up.at(g, Math.max(g.guiHeight() / 5, Hud.cardTop()) - (int) Math.round(8 * (1 - Ease.out(0, 0.35, t))), k);
    }

    /** Over a moment's lower bar, from the second it comes to the end of the moment. */
    void draw(GuiGraphics g, double comes, double ends, double t) {
        double k = Ease.soft(comes, comes + 0.35, t) * (1 - Ease.soft(ends - 0.45, ends - 0.1, t));
        int h = g.guiHeight(), bar = (int) Math.round(h * 0.105);
        at(g, h - bar - HIGH - 6 + (int) Math.round(8 * (1 - Ease.out(comes, comes + 0.35, t))), k);
    }

    private void at(GuiGraphics g, int y, double k) {
        if (k < 0.03) return;
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), room = w - 48;
        Component title = Tidepool.title(Tidepool.fitTitle(font, name, room));
        String says = Tidepool.fit(font, line, room);
        int wide = Math.min(room, Math.max(font.width(title), Math.max(font.width(says), font.width(kick))) + 24), alpha = Math.max(5, (int) (255 * k)) << 24;
        back(g, (w - wide) / 2, y, wide, HIGH, k, colour);
        g.drawString(font, kick, (w - font.width(kick)) / 2, y + 5, alpha | colour & 0xFFFFFF);
        g.drawString(font, title, (w - font.width(title)) / 2, y + 17, alpha | 0xFFE9C4);
        g.drawString(font, says, (w - font.width(says)) / 2, y + 29, alpha | 0xF1EBDD);
    }

    /** The dark it is written on, which goes out to both sides, with a line of its colour above and below. */
    static void back(GuiGraphics g, int x, int y, int wide, int high, double k, int colour) {
        for (int i = 0; i < wide + 40; i++) {
            int a = (int) (200 * k * Math.min(1, Math.min(i, wide + 39 - i) / 34.0));
            if (a < 1) continue;
            g.fill(x - 20 + i, y, x - 19 + i, y + high, a << 24 | 0x100906);
            int edge = Math.min(255, (int) (a * 1.15)) << 24 | colour & 0xFFFFFF;
            g.fill(x - 20 + i, y, x - 19 + i, y + 1, edge);
            g.fill(x - 20 + i, y + high - 1, x - 19 + i, y + high, edge);
        }
    }
}
