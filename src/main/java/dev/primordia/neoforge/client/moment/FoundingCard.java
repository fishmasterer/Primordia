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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.List;

/**
 * What came along when a tribe became a town: six lines, each with its picture, on the backing the town's other big moments use
 * ({@link MomentCard}). It comes after the founding's own scene and the small card that scene ends on, and leaves the controls alone.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class FoundingCard {
    private FoundingCard() {}

    /** Seconds the founding's small card may still be up for, seconds this one is, and between one line and the next. */
    private static final double AFTER = 5, SHOWN = 14, EACH = 0.35;
    private static final int GOLD = 0xE9B65A, ROW = 18, TOP = 22;
    private static final List<String> LINES = List.of("kin", "huts", "fighters", "food", "bell", "totem");

    private static boolean up;
    private static double seconds;

    public static void show() {
        up = true;
        seconds = -AFTER;
    }

    /** Whether it is up, or would be if nothing went before it. */
    public static boolean wants() { return up && seconds >= 0; }

    private static ItemStack picture(int line) {
        return switch (line) {
            case 0 -> new ItemStack(Primordia.TOWN_HALL_ITEM.get());
            case 1 -> new ItemStack(Items.WHITE_BED);
            case 2 -> new ItemStack(Items.SHIELD);
            case 3 -> new ItemStack(Items.BREAD);
            case 4 -> new ItemStack(Items.BELL);
            default -> new ItemStack(Primordia.TOTEM_ITEM.get());
        };
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!up || Minecraft.getInstance().isPaused() || MomentPlayer.holding() || seconds >= 0 && !Turns.may(Turn.FOUNDING)) return; // it waits until it can be read
        seconds += 0.05;
        if (seconds >= SHOWN || Minecraft.getInstance().level == null) up = false;
    }

    @SubscribeEvent
    public static void over(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!wants() || !Turns.may(Turn.FOUNDING) || mc.options.hideGui || mc.screen != null) return;
        draw(e.getGuiGraphics(), seconds + e.getPartialTick().getGameTimeDeltaPartialTick(false) / 20);
    }

    static void draw(GuiGraphics g, double t) {
        var font = Minecraft.getInstance().font;
        int w = g.guiWidth(), room = w - 48, row = g.guiHeight() < 300 ? 14 : ROW, high = TOP + LINES.size() * row + 6; // closer on a phone, clear of the words over the hotbar
        double out = 1 - Ease.soft(SHOWN - 0.6, SHOWN - 0.1, t), k = Ease.soft(0, 0.35, t) * out;
        if (k < 0.03) return;
        Component title = Tidepool.title(Tidepool.fitTitle(font, Tidepool.tr("founding.title"), room));
        List<String> says = LINES.stream().map(l -> Tidepool.fit(font, Tidepool.tr("founding." + l), room - 22)).toList();
        int wide = Math.min(room, Math.max(font.width(title), 22 + says.stream().mapToInt(font::width).max().orElse(0)) + 24);
        int x = (w - wide) / 2, y = Math.max(Hud.cardTop(), g.guiHeight() / 6);
        MomentCard.back(g, x, y, wide, high, k, GOLD);
        g.drawString(font, title, (w - font.width(title)) / 2, y + 7, alpha(k) | 0xFFE9C4);
        for (int i = 0; i < says.size(); i++) {
            double line = Ease.soft(0.3 + i * EACH, 0.6 + i * EACH, t) * out;
            if (line < 0.03) continue;
            g.pose().pushPose();
            g.pose().translate(x + 12, y + TOP + i * row, 0);
            g.pose().scale(row / (float) ROW, row / (float) ROW, 1);
            g.renderItem(picture(i), 0, 0);
            g.pose().popPose();
            g.drawString(font, says.get(i), x + 34, y + TOP + (row - 10) / 2 + i * row, alpha(line) | 0xF1EBDD);
        }
    }

    private static int alpha(double k) { return Math.max(5, (int) (255 * k)) << 24; }
}
