package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the player does with the book itself, kept with the {@link Journal}: which entries are new to them, the notes
 * they wrote, the pages they pinned, and a few running counts for the Records page. Immutable: every change returns
 * a new value, or this one when nothing changed.
 *
 * <p>An entry's key is its kind and id, "species:primordia:grazer" or "part:primordia:fangs"; "chronicle" stands for
 * the Chronicle page.
 *
 * @param unread  entries with something new since the player last looked at them
 * @param notes   the player's own words, by entry key
 * @param pins    entry keys pinned to the You page, in the order pinned
 * @param tallies running counts by name ({@link #DEATHS} and the like)
 */
public record JournalExtras(Set<String> unread, Map<String, String> notes, List<String> pins, Map<String, Integer> tallies) {
    public static final JournalExtras EMPTY = new JournalExtras(Set.of(), Map.of(), List.of(), Map.of());

    /** The Chronicle page's unread key. */
    public static final String CHRONICLE = "chronicle";
    public static final String DEATHS = "deaths", COMPANIONS_LOST = "companions_lost";
    /** Deeds a Nest's level goals ask for ({@code NestGrowth}). */
    public static final String FOSSILS = "fossils", MIGRATIONS = "migrations", BORN_FRIENDS = "born_friends";
    /** What the badges of the earlier stages count and nothing else keeps ({@link dev.primordia.core.progress.StageBadges}). */
    public static final String POOL_HUNTS = "pool_hunts", RAIDS_HELD = "raids_held", VEHICLES_BUILT = "vehicles_built";

    /** The longest note, in characters, and how many notes and pins are kept. */
    public static final int NOTE_MAX = 160, NOTES_MAX = 200, PINS_MAX = 6;

    public JournalExtras {
        unread = unread == null ? Set.of() : Set.copyOf(unread);
        notes = notes == null ? Map.of() : Map.copyOf(notes);
        pins = pins == null ? List.of() : List.copyOf(pins);
        tallies = tallies == null ? Map.of() : Map.copyOf(tallies);
    }

    public static String speciesKey(String id) { return "species:" + id; }

    public static String partKey(String id) { return "part:" + id; }

    public boolean isUnread(String key) {
        return unread.contains(key);
    }

    /** How many unread keys start with this prefix ("species:"). */
    public int unreadOf(String prefix) {
        int n = 0;
        for (String k : unread) if (k.startsWith(prefix)) n++;
        return n;
    }

    public JournalExtras markUnread(String key) {
        if (key == null || key.isEmpty() || unread.contains(key)) return this;
        Set<String> u = new HashSet<>(unread);
        u.add(key);
        return new JournalExtras(u, notes, pins, tallies);
    }

    /** The player looked at an entry. */
    public JournalExtras read(String key) {
        if (!unread.contains(key)) return this;
        Set<String> u = new HashSet<>(unread);
        u.remove(key);
        return new JournalExtras(u, notes, pins, tallies);
    }

    /** The player's note on an entry, or empty. */
    public String note(String key) {
        return notes.getOrDefault(key, "");
    }

    /**
     * Writes the player's note on an entry: trimmed, control characters dropped, cut at {@link #NOTE_MAX}. An empty
     * note removes it. A new note past {@link #NOTES_MAX} is not kept.
     */
    public JournalExtras withNote(String key, String text) {
        if (key == null || key.isEmpty()) return this;
        String clean = clean(text);
        if (clean.equals(note(key))) return this;
        if (clean.isEmpty()) {
            Map<String, String> n = new HashMap<>(notes);
            n.remove(key);
            return new JournalExtras(unread, n, pins, tallies);
        }
        if (!notes.containsKey(key) && notes.size() >= NOTES_MAX) return this;
        Map<String, String> n = new HashMap<>(notes);
        n.put(key, clean);
        return new JournalExtras(unread, n, pins, tallies);
    }

    static String clean(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length() && out.length() < NOTE_MAX; i++) {
            char c = text.charAt(i);
            if (c >= ' ' && c != 127 && c != '\u00a7') out.append(c);
        }
        return out.toString().trim();
    }

    public boolean pinned(String key) {
        return pins.contains(key);
    }

    /** Pins an entry, or unpins a pinned one. A new pin past {@link #PINS_MAX} pushes the oldest out. */
    public JournalExtras togglePin(String key) {
        if (key == null || key.isEmpty()) return this;
        List<String> p = new ArrayList<>(pins);
        if (!p.remove(key)) {
            p.add(key);
            while (p.size() > PINS_MAX) p.remove(0);
        }
        return new JournalExtras(unread, notes, p, tallies);
    }

    public int tally(String name) {
        return tallies.getOrDefault(name, 0);
    }

    public JournalExtras count(String name, int by) {
        if (name == null || name.isEmpty() || by == 0) return this;
        Map<String, Integer> t = new HashMap<>(tallies);
        t.merge(name, by, (a, b) -> (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, (long) a + b)));
        return new JournalExtras(unread, notes, pins, t);
    }
}
