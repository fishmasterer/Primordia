package dev.primordia.neoforge.client;

import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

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

    public static void add(Component title, Component detail, boolean alert) {
        entries.addFirst(new Entry(title, detail == null ? Component.empty() : detail, alert, net.minecraft.Util.getMillis()));
        while (entries.size() > KEEP) entries.removeLast();
        unread = true;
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
    }

    public static void clear() {
        entries.clear();
        unread = false;
    }
}
