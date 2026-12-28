package dev.primordia.neoforge.client;

import dev.primordia.core.text.Keeps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * The Journal's News page: the last {@value #KEEP} things Primordia told this player this session (every toast,
 * alert and logged action-bar line), newest first. It is the scroll-back that used to be chat, so messages can live in
 * toasts and on the action bar without being lost. Cleared when the player leaves the world.
 */
public final class ClientNews {
    private ClientNews() {}

    public static final int KEEP = 50;

    /** One line of news: a short title, the full text, whether it was an alert, and when it came (client millis). */
    public record Entry(Component title, Component detail, boolean alert, long at) {}

    private static final Deque<Entry> entries = new ArrayDeque<>();
    /** Whether news came in since the page was last looked at. */
    private static boolean unread;

    /** News that stays at the edge of the screen until the page is looked at ({@link Keeps}), and since when. */
    public record Waiting(Keeps.Kind kind, String says, long at) {}

    private static final List<Waiting> waiting = new ArrayList<>();
    /** More than this many are no use one by one. */
    private static final int WAIT = 20;

    /** The oldest first. */
    public static List<Waiting> waiting() {
        return List.copyOf(waiting);
    }

    private static Optional<Keeps.Kind> kind(Component c) {
        if (c.getContents() instanceof TranslatableContents t) {
            var k = Keeps.of(t.getKey());
            if (k.isPresent()) return k;
        }
        return c.getSiblings().stream().map(ClientNews::kind).flatMap(Optional::stream).findFirst();
    }

    public static void add(Component title, Component detail, boolean alert) {
        entries.addFirst(new Entry(title, detail == null ? Component.empty() : detail, alert, net.minecraft.Util.getMillis()));
        while (entries.size() > KEEP) entries.removeLast();
        unread = true;
        Component says = detail == null || detail.getString().isEmpty() ? title : detail;
        kind(says).ifPresent(k -> {
            String text = says.getString();
            if (waiting.stream().anyMatch(w -> w.says.equals(text))) return;
            waiting.add(new Waiting(k, text, net.minecraft.Util.getMillis()));
            if (waiting.size() > WAIT) waiting.removeFirst();
        });
    }

    /** Newest first. */
    public static List<Entry> entries() {
        return new ArrayList<>(entries);
    }

    public static boolean unread() {
        return unread;
    }

    public static void markRead() {
        unread = false;
        waiting.clear();
    }

    public static void clear() {
        entries.clear();
        unread = false;
        waiting.clear();
    }
}
