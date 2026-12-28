package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The journal's search: one box over everything the book holds (species, parts, How-to pages, chronicle lines,
 * lineage marks, rivals). The screen builds the items from what the player may see; this ranks them.
 *
 * <p>Every word typed must be found in an item, in its title or its text. A word that starts the title counts
 * most, then one that starts a word of the title, then one inside the title, then the text. Case and accents
 * don't matter.
 */
public final class JournalSearch {
    private JournalSearch() {}

    /** What an item is, in the order equal scores are listed. */
    public enum Kind {
        SPECIES("species"), PART("part"), GUIDE("guide"), LINEAGE("lineage"), RIVAL("rival"), CHRONICLE("chronicle"), BUILT("built"), LEADER("leader"), REALM("realm");

        public final String id;

        Kind(String id) { this.id = id; }
    }

    /**
     * One thing that can be found.
     *
     * @param id    what the screen opens: a species id, a part id, a guide page id, a row number
     * @param title the name shown in the results
     * @param text  everything else that is searched: its page's words
     */
    public record Item(Kind kind, String id, String title, String text) {
        public Item {
            if (title == null) title = "";
            if (text == null) text = "";
        }
    }

    /** A found item, its score, and a piece of its text around the first word found there (or its start). */
    public record Hit(Item item, int score, String snippet) {}

    static final int TITLE_START = 100, TITLE_WORD = 60, TITLE_INSIDE = 40, TEXT_WORD = 15, TEXT_INSIDE = 10;

    /** The longest snippet, in characters. */
    public static final int SNIPPET = 120;

    /** Lower case, accents dropped, anything but letters and digits turned into a space. */
    public static String fold(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            out.append(Character.isLetterOrDigit(c) ? Character.toLowerCase(c) : ' ');
        }
        return out.toString();
    }

    /** The words typed. */
    public static List<String> words(String query) {
        List<String> out = new ArrayList<>();
        for (String w : fold(query).trim().split(" +")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /** The best hits first, at most {@code max}. An empty query finds nothing. */
    public static List<Hit> find(String query, List<Item> items, int max) {
        List<String> words = words(query);
        List<Hit> hits = new ArrayList<>();
        if (words.isEmpty()) return hits;
        for (Item it : items) {
            String title = fold(it.title()), text = fold(it.text());
            int score = 0, firstInText = -1;
            boolean all = true;
            for (String w : words) {
                int s = score(title, text, w);
                if (s == 0) { all = false; break; }
                score += s;
                if (firstInText < 0 && s <= TEXT_WORD) firstInText = text.indexOf(w);
            }
            if (all) hits.add(new Hit(it, score, snippet(it.text(), firstInText)));
        }
        hits.sort(Comparator.comparingInt((Hit h) -> -h.score()).thenComparing(h -> h.item().kind())
                .thenComparing(h -> h.item().title().toLowerCase(Locale.ROOT)));
        return hits.size() > max ? new ArrayList<>(hits.subList(0, max)) : hits;
    }

    private static int score(String title, String text, String w) {
        if (title.startsWith(w)) return TITLE_START;
        if (title.contains(" " + w)) return TITLE_WORD;
        if (title.contains(w)) return TITLE_INSIDE;
        if (text.startsWith(w) || text.contains(" " + w)) return TEXT_WORD;
        if (text.contains(w)) return TEXT_INSIDE;
        return 0;
    }

    /**
     * A piece of the text around position {@code at} (the start when negative), cut at word ends, with "..." where
     * it was cut. Folding keeps a character a character, so a position in the folded text is good in the text
     * itself unless it held accents; then the snippet may start a letter or two off, which is harmless.
     */
    static String snippet(String text, int at) {
        if (text.length() <= SNIPPET) return text;
        int from = Math.max(0, Math.min(at, text.length()) - SNIPPET / 3);
        if (from > 0) {
            int sp = text.indexOf(' ', from);
            from = sp >= 0 && sp < from + 20 ? sp + 1 : from;
        }
        int to = Math.min(text.length(), from + SNIPPET);
        if (to < text.length()) {
            int sp = text.lastIndexOf(' ', to);
            if (sp > from + SNIPPET / 2) to = sp;
        }
        return (from > 0 ? "..." : "") + text.substring(from, to).trim() + (to < text.length() ? "..." : "");
    }
}
