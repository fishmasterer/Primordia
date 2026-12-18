package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;

/**
 * What the Vehicle Workshop and the Ship Editor share: buttons that step through choices (left click forward, right
 * click back), the lettered markers you click on the turning model, and wrapped lines on the cards.
 */
public final class EditorKit {
    private EditorKit() {}

    /** A spot on the model this frame: screen x, y, its letter, its tooltip and what clicking does. */
    public record Marker(int x, int y, String letter, String label, IntConsumer step) {
        public boolean under(double mx, double my) {
            return Math.abs(mx - x) <= 5 && Math.abs(my - y) <= 5;
        }
    }

    /** A button that steps forward on left click and back on right click. */
    public static TidepoolButton stepButton(Font font, Theme theme, int x, int y, int w, String label, IntConsumer step) {
        return new TidepoolButton(x, y, w, 15, Component.literal(Tidepool.fit(font, label, w - 8)), b -> step.accept(1)) {
            @Override
            public boolean mouseClicked(double mx, double my, int button) {
                if (button == 1 && active && visible && isMouseOver(mx, my)) {
                    playDownSound(Minecraft.getInstance().getSoundManager());
                    step.accept(-1);
                    return true;
                }
                return super.mouseClicked(mx, my, button);
            }
        }.theme(theme);
    }

    public static void drawMarkers(GuiGraphics g, Font font, List<Marker> markers, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Marker mk : markers) {
            int x = mk.x(), y = mk.y();
            g.fill(x - 5, y - 5, x + 6, y + 6, 0xFF2E1C10);
            g.fill(x - 4, y - 4, x + 5, y + 5, mk.under(mouseX, mouseY) ? 0xFFF6E2B8 : 0xFFD9A441);
            g.drawCenteredString(font, mk.letter(), x + 1, y - 3, 0xFF2E1C10);
        }
        g.pose().popPose();
    }

    /** Clicks the marker under the mouse, if any: left steps forward, right back. */
    public static boolean clickMarker(List<Marker> markers, double mx, double my, int button) {
        if (button != 0 && button != 1) return false;
        for (Marker mk : markers)
            if (mk.under(mx, my)) {
                Tidepool.click();
                mk.step().accept(button == 0 ? 1 : -1);
                return true;
            }
        return false;
    }

    /** Draws wrapped text and returns the y under it. */
    public static int line(GuiGraphics g, Font font, String text, int x, int y, int w, int colour) {
        for (var ln : font.split(Component.literal(text), w)) {
            g.drawString(font, ln, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    public static <T> T step(List<T> list, T now, int by) {
        int i = Math.max(0, list.indexOf(now));
        return list.get(Math.floorMod(i + by, list.size()));
    }
}
