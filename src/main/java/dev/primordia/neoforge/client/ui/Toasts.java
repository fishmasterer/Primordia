package dev.primordia.neoforge.client.ui;

import dev.primordia.neoforge.network.NotifyToastPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side of Primordia's toasts ({@code util.Notify.Toast}). One toast per group is on screen at a time: a toast
 * for a group that is already showing updates it in place (newest detail and icon, a count, and its timer starts
 * again) instead of queuing behind it. Pattern from creature-collector mods' toast trackers, written fresh here.
 */
public final class Toasts {
    private Toasts() {}

    private static final Map<String, Card> showing = new HashMap<>();

    public static void handle(NotifyToastPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        dev.primordia.neoforge.client.ClientNews.add(msg.title(), msg.detail(), msg.alert());
        Card card = showing.get(msg.group());
        if (card != null && !card.gone) {
            card.merge(msg);
            return;
        }
        card = new Card(msg);
        showing.put(msg.group(), card);
        mc.getToasts().addToast(card);
        String said = msg.title().getString() + ". " + msg.detail().getString();
        if (mc.getNarrator().isActive() && narration.shouldSay(said, net.minecraft.Util.getMillis()))
            mc.getNarrator().sayNow(net.minecraft.network.chat.Component.literal(said));
    }

    /** New toasts are read aloud when the narrator is on; merges into an open toast are not, to keep it quiet. */
    private static final dev.primordia.core.text.Narration narration = new dev.primordia.core.text.Narration();

    public static void clear() {
        showing.clear();
    }

    /** How many toasts of {@code group} the showing card holds (0 if none is showing). For tests and debugging. */
    public static int count(String group) {
        Card c = showing.get(group);
        return c == null || c.gone ? 0 : c.count;
    }

    /** A toast in the UI kit's banner: icon on the left, title (with a count once merged) and up to two detail lines. */
    static final class Card implements Toast {
        static final long SHOW_MS = 5000, ALERT_MS = 9000;
        /** Title ink for an alert toast: the danger red. */
        static final int ALERT_INK = 0xFFFF6A55;
        static final int WIDTH = 170, PAD = 6, ICON = 16, MAX_LINES = 2;

        private final String group;
        private Component title, detail;
        private ItemStack icon;
        private int count = 1;
        private boolean changed = true, gone, alert;
        private long since;

        Card(NotifyToastPayload msg) {
            group = msg.group();
            title = msg.title();
            detail = msg.detail();
            icon = msg.icon();
            alert = msg.alert();
        }

        void merge(NotifyToastPayload msg) {
            alert |= msg.alert();
            title = msg.title();
            detail = msg.detail();
            if (!msg.icon().isEmpty()) icon = msg.icon();
            count++;
            changed = true;
        }

        @Override
        public Object getToken() {
            return group; // the toast component won't queue two of one group either
        }

        @Override
        public int width() {
            return WIDTH;
        }

        @Override
        public int height() {
            return PAD * 2 + 10 + 10 * lines(Minecraft.getInstance().font).size();
        }

        private int textX() {
            return icon.isEmpty() ? PAD + 2 : PAD + ICON + 6;
        }

        private List<FormattedCharSequence> lines(Font font) {
            if (detail.getString().isEmpty()) return List.of();
            List<FormattedCharSequence> all = font.split(detail, WIDTH - textX() - PAD);
            return all.size() > MAX_LINES ? all.subList(0, MAX_LINES) : all;
        }

        @Override
        public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
            if (changed) {
                since = time;
                changed = false;
            }
            Font font = toasts.getMinecraft().font;
            int h = height();
            Tidepool.banner(g, 0, 0, WIDTH, h);
            if (!icon.isEmpty()) g.renderFakeItem(icon, PAD + 1, (h - ICON) / 2);
            int x = textX();
            String badge = count > 1 ? "\u00d7" + count : "";
            int titleRoom = WIDTH - x - PAD - (badge.isEmpty() ? 0 : font.width(badge) + 4);
            g.drawString(font, Tidepool.fit(font, title.getString(), titleRoom), x, PAD, alert ? ALERT_INK : Tidepool.GILT, false);
            if (!badge.isEmpty()) g.drawString(font, badge, WIDTH - PAD - font.width(badge), PAD, Tidepool.DNA_LIGHT, false);
            int y = PAD + 11;
            for (FormattedCharSequence line : lines(font)) {
                g.drawString(font, line, x, y, Tidepool.TEXT, false);
                y += 10;
            }
            boolean show = time - since < (alert ? ALERT_MS : SHOW_MS);
            if (!show) gone = true;
            return show ? Visibility.SHOW : Visibility.HIDE;
        }
    }
}
