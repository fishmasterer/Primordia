package dev.primordia.neoforge.client.ui;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.text.Notice;
import dev.primordia.core.text.PopUps;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.network.NotifyToastPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * One pop-up ({@link Toasts}): a few words and a small round picture of what they are about, on a soft shade without edges.
 * At the side the picture is at the right and the shade fades out to the left; in the middle it fades out both ways. It
 * fades in and out in its place and does nothing else. Everything is in {@link Fine} pixels.
 */
final class PopUp {
    private static final int LINE = 10, HEADLINE = 15, PAD = 4, MARGIN = 6, SHADE = 0xA8100E10;
    /** How far the shade reaches past the words, where it fades out. */
    private static final int FADE = 34;
    private static final int SOFT = 0xFFFFFAEA;

    /** How the group of an advancement begins. Then its kind (task, goal or challenge), and its id. It shows as an entry of the Journal: pinned on a scrap of hide, with its name written as you look on. */
    static final String ENTRY = "advancement:";
    private static final int SCRAP = 30;
    /** Milliseconds to a letter as it is written, and when the line under it follows. */
    private static final int PEN = 32;

    private final Notice.Rank rank;
    /** The kind of an entry, or "" for any other pop-up. */
    private final String entry;
    private final NotifyToastPayload msg;
    private final List<String> head, rest;
    private final boolean small;
    private final int words, wide, high;

    /** {@code small}: over an open screen, where only the headline of a danger shows. */
    PopUp(NotifyToastPayload msg, Notice.Rank rank, int count, int room, boolean small) {
        this.msg = msg;
        this.rank = rank;
        this.small = small;
        entry = !small && msg.group().startsWith(ENTRY) ? msg.group().substring(ENTRY.length()).split(":")[0] : "";
        String title = msg.title().getString().strip(), detail = msg.detail().getString().strip();
        boolean plain = msg.group().equals("alert") || Notice.NEWS.contains(msg.group()); // these are titled for their group only
        if (plain && !detail.isEmpty() && title.equals(own(msg.group()))) {
            if (rank == Notice.Rank.DANGER) {
                String[] parts = Notice.headline(detail);
                title = parts[0];
                detail = parts[1];
            } else title = "";
        }
        if (rank == Notice.Rank.NEWS && detail.endsWith(".") && !detail.contains(". ")) detail = detail.substring(0, detail.length() - 1);
        if (count > 1) {
            if (title.isEmpty()) detail += " \u00d7" + count;
            else title += " \u00d7" + count;
        }
        head = wrap(line(title), room, 2);
        rest = small ? List.of() : wrap(Component.literal(detail), room, rank == Notice.Rank.NEWS ? 4 : 5);
        int most = 0;
        for (String s : head) most = Math.max(most, Tidepool.font().width(line(s)));
        for (String s : rest) most = Math.max(most, Tidepool.font().width(s));
        if (!entry.isEmpty()) most = Math.max(most, Tidepool.font().width(kind()));
        if (counts()) most = Math.max(most, Tidepool.font().width(arrives(msg.scene().seconds())));
        words = most;
        wide = most + (pictured() ? picture() + PAD : 0);
        high = Math.max(lines(), pictured() ? picture() + 1 : 0) + 2 * PAD - 2 + (counts() ? 8 : 0);
    }

    private static String own(String group) {
        return Component.translatable(group.equals("alert") ? "primordia.msg.alert.title" : "primordia.msg.toast.group." + group).getString();
    }

    /** Whether it stands in the middle of the screen, with a headline in large letters. */
    private boolean middle() { return rank == Notice.Rank.DANGER || rank == Notice.Rank.LEVEL; }

    /** Whether its headline is in the title's large letters. */
    private boolean large() { return middle() || !entry.isEmpty(); }

    private int picture() { return entry.isEmpty() ? Fine.MEDAL : SCRAP; }

    private int lines() { return (entry.isEmpty() ? 0 : LINE + 3) + head.size() * (large() ? HEADLINE : LINE) + (rest.size() + (counts() ? 1 : 0)) * LINE; }

    private String kind() { return Tidepool.tr("hud.entry." + entry); }

    private boolean counts() { return !small && msg.scene().seconds() > 0; }

    private static String arrives(int left) { return Component.translatable("primordia.msg.toast.arrives", left).getString(); }

    private Component line(String s) { return large() ? Tidepool.title(s) : Component.literal(s); }

    private static List<String> wrap(Component text, int room, int most) {
        if (text.getString().isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        Font font = Tidepool.font();
        for (var line : font.getSplitter().splitLines(text, room, Style.EMPTY)) out.add(line.getString().strip());
        if (out.size() > most) { // the whole of it is in the Journal
            String last = out.get(most - 1);
            out = new ArrayList<>(out.subList(0, most));
            out.set(most - 1, Tidepool.fit(font, last + " \u2026\u2026\u2026", room).replaceAll("[\\s\u2026.]+$", "") + "\u2026");
        }
        return out;
    }

    double high() { return high; }

    double wide() { return wide; }

    /** Draws it at the right edge of the screen, or in the middle of it, with its upper edge at {@code y}. */
    void draw(Fine f, PopUps.Item<?> i, double y) { draw(f, i, middle() ? (f.w - wide) / 2 : f.w - MARGIN - wide, y); }

    /** The same with its left edge at {@code from}. */
    void draw(Fine f, PopUps.Item<?> i, double from, double y) {
        double show = i.leaving >= 0 ? 1 - i.leaving / (double) PopUps.OUT_MS : Math.min(1, i.age / 220.0);
        show = Math.clamp(show, 0, 1);
        if (show < 0.03) return;
        f.alpha(show);
        double left = Math.round(from);
        if (middle()) f.fade(left - FADE, y, wide + 2 * FADE, high, SHADE, true);
        else f.fade(left - FADE, y, f.w - left + FADE, high, SHADE, false);
        int foot = counts() ? 8 : 0, lines = lines();
        if (pictured()) picture(f, middle() ? left : left + words + PAD, y + (high - foot - picture() - 1) / 2.0, show);
        double align = middle() ? 0.5 : 1, at = middle() ? left + wide - words / 2.0 : left + words, line = y + Math.round((high - foot - lines) / 2.0) + 1;
        int ink = switch (rank) {
            case DANGER -> 0xFFFFB09A;
            case LEVEL -> 0xFF9FF5E4;
            default -> 0xFFFFE7A3;
        };
        if (!entry.isEmpty()) {
            f.say(Component.literal(kind()), at, line, entry.equals("challenge") ? 0xFFFFD86B : 0xFFC9B894, align);
            line += LINE;
        }
        int written = entry.isEmpty() || i.leaving >= 0 ? Integer.MAX_VALUE : (int) ((i.age - 200) / PEN);
        for (String s : head) {
            if (written < s.length()) f.say(line(s.substring(0, Math.max(0, written))), at - Tidepool.font().width(line(s)) * align, line, ink, 0); // it stands where it will end
            else f.say(line(s), at, line, ink, align);
            written -= Math.min(written, s.length());
            line += large() ? HEADLINE : LINE;
        }
        if (!entry.isEmpty()) { // and a stroke of bone is drawn under it
            int letters = head.stream().mapToInt(String::length).sum();
            double k = i.leaving >= 0 ? 1 : Math.clamp((i.age - 260 - letters * (double) PEN) / 350, 0, 1);
            if (k > 0) f.rule(at - words, line - 2, words * (1 - (1 - k) * (1 - k)));
            line += 3;
        }
        for (String s : rest) {
            f.say(Component.literal(s), at, line, SOFT, align);
            line += LINE;
        }
        if (counts()) { // how long there is left, in words and as a bar that empties
            double all = msg.scene().seconds(), gone = i.age / 1000.0;
            f.say(Component.literal(arrives((int) Math.ceil(Math.max(0, all - gone)))), at, line, SOFT, align);
            f.bar(4, left, y + high - 7, wide, Fine.THEM, Math.clamp(1 - gone / all, 0, 1));
        }
        f.alpha(1);
    }

    // ---- its picture ---------------------------------------------------------------------------------------------

    private Genome who() { return msg.scene().bodies().isEmpty() ? null : msg.scene().bodies().getFirst(); }

    private boolean pictured() {
        return !small && rank != Notice.Rank.LEVEL && (who() != null || !msg.scene().part().isEmpty() || !msg.icon().isEmpty());
    }

    /** Who or what it is about, in the round ring that faces have everywhere. */
    private void picture(Fine f, double x, double y, double show) {
        boolean theirs = rank == Notice.Rank.DANGER;
        if (!entry.isEmpty()) {
            f.sprite("entry_" + entry, x, y, 60, 62);
            if (show < 0.5) return;
            f.g.pose().pushPose();
            f.g.pose().translate(x + 7, y + 7, 0);
            f.g.renderFakeItem(msg.icon(), 0, 0);
            f.g.pose().popPose();
            return;
        }
        if (who() != null && msg.scene().part().isEmpty()) {
            f.medal(FaceStills.Who.of(who()), x, y, theirs);
            return;
        }
        f.sprite("ring_us", x, y, 38, 40);
        f.box(x + 3, y + 3, 12, 12, 0x78140D0B);
        if (show < 0.5) return; // a body's part or an item can't be drawn half there
        if (!msg.scene().part().isEmpty()) {
            Genome wearer = who() != null ? who() : ClientForms.self().map(s -> s.genome).orElse(null);
            if (wearer != null && SideBody.part(f.g, wearer, msg.scene().part(), x + 9, y + 9, 12, 140)) return;
        }
        ItemStack icon = msg.icon();
        if (icon.isEmpty()) return;
        f.g.pose().pushPose();
        f.g.pose().translate(x + 3, y + 3, 0);
        f.g.pose().scale(0.75f, 0.75f, 1);
        f.g.renderFakeItem(icon, 0, 0);
        f.g.pose().popPose();
    }
}
