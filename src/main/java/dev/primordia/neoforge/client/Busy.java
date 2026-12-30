package dev.primordia.neoforge.client;

import com.google.gson.JsonArray;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A screen with places to tap that are no widgets of its own: it says where, so that the phone keeps its own buttons off them (docs/phone.md, "busy").
 * Widgets and the panel of slots are found without it, and what stands in a picture and moves with it is left out.
 */
interface Busy {
    void busy(Places to);

    /** Most places told of, and the most of the picture that a widget may fill: a map or a scene that fills it all would leave no room anywhere. */
    int MOST = 100;
    double WHOLE = 0.6;

    /** Where they are, each once. */
    final class Places {
        private final Set<String> all = new LinkedHashSet<>();
        private final JsonArray out = new JsonArray();
        private final double wide, high;

        private Places(double wide, double high) {
            this.wide = wide;
            this.high = high;
        }

        /** In GUI pixels. */
        void gui(double x, double y, double w, double h) {
            double left = Math.clamp(x / wide, 0, 1), top = Math.clamp(y / high, 0, 1), right = Math.clamp((x + w) / wide, 0, 1), foot = Math.clamp((y + h) / high, 0, 1);
            if (right <= left || foot <= top || out.size() >= MOST) return;
            JsonArray one = new JsonArray();
            for (double d : new double[] {left, top, right - left, foot - top}) one.add(Math.round(d * 1000) / 1000.0);
            if (all.add(one.toString())) out.add(one);
        }

        void gui(Tidepool.Rect r) { gui(r.x(), r.y(), r.w(), r.h()); }

        /** In {@link Fine} pixels. */
        void fine(double x, double y, double w, double h) {
            double k = 1 / Fine.from(1);
            gui(x * k, y * k, w * k, h * k);
        }
    }

    /** All that a screen has to tap, as fractions of the picture: across, down, wide and high. */
    static JsonArray of(Screen s) {
        Places to = new Places(Math.max(1, s.width), Math.max(1, s.height));
        if (s instanceof AbstractContainerScreen<?> c) to.gui(c.getGuiLeft(), c.getGuiTop(), c.getXSize(), c.getYSize());
        if (s instanceof Busy b) b.busy(to);
        widgets(s, to, 0);
        return to.out;
    }

    private static void widgets(ContainerEventHandler in, Places to, int deep) {
        for (GuiEventListener l : in.children()) {
            if (l instanceof AbstractWidget w && !w.visible) continue;
            if (l instanceof AbstractSelectionList<?> list) to.gui(list.getRowLeft(), list.getY(), list.getRowWidth(), list.getHeight());
            else if (l instanceof AbstractWidget w && (double) w.getWidth() * w.getHeight() <= WHOLE * to.wide * to.high) to.gui(w.getX(), w.getY(), w.getWidth(), w.getHeight());
            else if (l instanceof ContainerEventHandler c && !(l instanceof AbstractWidget) && deep < 4) widgets(c, to, deep + 1);
        }
    }
}
