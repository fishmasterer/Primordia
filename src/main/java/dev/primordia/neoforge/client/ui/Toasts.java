package dev.primordia.neoforge.client.ui;

import dev.primordia.core.text.Notice;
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

    /** Whether a toast has to be seen at once, even over a battle. */
    public static boolean pressing(Toast t) {
        return t instanceof Card c && c.pressing();
    }

    public static void clear() {
        showing.clear();
    }

    /** How many toasts of {@code group} the showing card holds (0 if none is showing). For tests and debugging. */
    public static int count(String group) {
        Card c = showing.get(group);
        return c == null || c.gone ? 0 : c.count;
    }

    /**
     * A toast on a HUD plate in the skin of what it is about ({@link Notice.Kind}): danger on the ember rim in red,
     * a find for your body on sea-stone in DNA teal, town news on timber and iron in gilt, the voyage in sky blue.
     * The box grows to fit its words (title and detail both wrap, nothing is cut off) and stays long enough to read
     * ({@link Notice#showMs}); a thin line along the bottom shows how long it has left.
     */
    static final class Card implements Toast {
        static final int MIN_W = 150, MAX_W = 230, PAD = 7, ICON = 16, WELL = 20, LINE = 10, MAX_TITLE = 2, MAX_DETAIL = 6;

        private final String group;
        private Component title, detail;
        private ItemStack icon;
        private int count = 1;
        private boolean changed = true, gone, alert, small;
        private long since;
        /** Layout, worked out again whenever the words change. */
        private int w;
        private List<FormattedCharSequence> titleLines = List.of(), detailLines = List.of();

        Card(NotifyToastPayload msg) {
            group = msg.group();
            title = msg.title();
            detail = msg.detail();
            icon = msg.icon();
            alert = msg.alert();
            layout();
        }

        void merge(NotifyToastPayload msg) {
            alert |= msg.alert();
            title = msg.title();
            detail = msg.detail();
            if (!msg.icon().isEmpty()) icon = msg.icon();
            count++;
            changed = true;
            layout();
        }

        /** Whether it is worth showing in the middle of a battle: danger, and the battle's own news. */
        boolean pressing() {
            return alert || group.startsWith("civ.battlefield");
        }

        private Notice.Kind kind() {
            return Notice.kind(group, alert);
        }

        private String skin() {
            return switch (kind()) {
                case CIV -> "town";
                case ALERT, BODY, VOYAGE -> "";
            };
        }

        int accent() {
            return switch (kind()) {
                case ALERT -> Tidepool.BAD;
                case BODY -> Tidepool.DNA;
                case CIV -> Tidepool.SAND;
                case VOYAGE -> Tidepool.JUMP;
            };
        }

        int titleInk() {
            return switch (kind()) {
                case ALERT -> 0xFFFF8A75;
                case BODY -> Tidepool.DNA_LIGHT;
                case CIV -> Tidepool.GILT;
                case VOYAGE -> 0xFFCDEBFA;
            };
        }

        private String gem() {
            return switch (kind()) {
                case ALERT -> "coral";
                case CIV -> "sand";
                case BODY, VOYAGE -> "dna";
            };
        }

        private int textX() {
            return icon.isEmpty() ? PAD + 9 : PAD + WELL + 5;
        }

        private String badge() {
            return count > 1 ? "\u00d7" + count : "";
        }

        private void layout() {
            Font font = Tidepool.font();
            Component t = Tidepool.title(title.getString());
            int badgeW = badge().isEmpty() ? 0 : font.width(badge()) + 4;
            int natural = textX() + Math.max(font.width(t) + badgeW, detail.getString().isEmpty() ? 0 : font.width(detail)) + PAD;
            w = Math.max(MIN_W, Math.min(MAX_W, natural));
            int room = w - textX() - PAD;
            titleLines = cap(font.split(t, room - badgeW), MAX_TITLE);
            detailLines = detail.getString().isEmpty() ? List.of() : cap(font.split(detail, room), MAX_DETAIL);
        }

        private static List<FormattedCharSequence> cap(List<FormattedCharSequence> lines, int max) {
            return lines.size() > max ? lines.subList(0, max) : lines;
        }

        private long showMs() {
            return Notice.showMs(title.getString().length() + detail.getString().length(), alert);
        }

        @Override
        public Object getToken() {
            return group; // the toast component won't queue two of one group either
        }

        @Override
        public int width() {
            return w;
        }

        @Override
        public int height() {
            int text = (titleLines.size() + detailLines.size()) * LINE + (detailLines.isEmpty() ? 0 : 2);
            return Math.max(PAD * 2 + WELL, PAD * 2 + text + 2);
        }

        @Override
        public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
            // Over an open screen only its first line shows, so it doesn't cover what is being read; the rest comes when the screen closes.
            boolean over = Minecraft.getInstance().screen != null;
            if (small && !over) changed = true;
            small = over;
            if (changed) {
                since = time;
                changed = false;
            }
            Font font = Tidepool.font();
            var titleLines = small ? cap(this.titleLines, 1) : this.titleLines;
            var detailLines = small ? List.<FormattedCharSequence>of() : this.detailLines;
            int h = small ? PAD * 2 + (icon.isEmpty() ? LINE : WELL) : height(), accent = accent();
            Tidepool.hudPanel(g, skin(), 0, 0, w, h);
            if (kind() == Notice.Kind.ALERT) Tidepool.hudAlert(g, 0, 0, w, h);
            // The accent spine down the left edge, with a lighter top pixel.
            g.fill(3, 3, 5, h - 3, accent);
            g.fill(3, 3, 5, 4, Tidepool.lighten(accent));
            if (!icon.isEmpty()) {
                int wy = (h - WELL) / 2;
                g.blitSprite(Tidepool.sprite("well"), PAD, wy, WELL, WELL);
                g.renderFakeItem(icon, PAD + 2, wy + 2);
            } else {
                Tidepool.gem(g, gem(), PAD, PAD + 1);
            }
            int x = textX(), y = PAD;
            for (FormattedCharSequence line : titleLines) {
                g.drawString(font, line, x, y, titleInk(), false);
                y += LINE;
            }
            String badge = badge();
            if (!badge.isEmpty()) Tidepool.right(g, font, badge, w - PAD, PAD, accent, false);
            if (!detailLines.isEmpty()) y += 2;
            for (FormattedCharSequence line : detailLines) {
                g.drawString(font, line, x, y, Tidepool.TEXT, false);
                y += LINE;
            }
            long shown = time - since, total = showMs();
            int left = (int) Math.round((w - 8) * Math.max(0, 1 - shown / (double) total));
            if (left > 0) g.fill(4, h - 3, 4 + left, h - 2, (accent & 0x00FFFFFF) | 0x90000000);
            boolean show = shown < total;
            if (!show) gone = true;
            return show ? Visibility.SHOW : Visibility.HIDE;
        }
    }
}
