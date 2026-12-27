package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.List;

/**
 * The player's own story: dated lines the journal writes as things happen for the first time (a species met, a bond
 * settled, a part found, a level gained, a new body, a milestone, a stage finished). Saved with the journal, so it
 * outlives the session, unlike the News page. Oldest first. Immutable: every change returns a new chronicle.
 *
 * <p>It holds at most {@link #KEEP} lines. When full, the oldest small line (a meeting, a first hunt, a part, a
 * level) goes first, so bonds, stages and milestones are kept for good.
 */
public record Chronicle(List<Entry> entries) {
    public static final Chronicle EMPTY = new Chronicle(List.of());

    /** How many lines are kept. */
    public static final int KEEP = 300;

    /** What a line is about. {@code small} lines are dropped first when the chronicle is full. */
    public enum Kind {
        /** Subject: the species' name; detail: its id. */
        MET("met", true),
        BEFRIENDED("befriended", true),
        HUNTED("hunted", true),
        ALLIED("allied", false),
        DOMINATED("dominated", false),
        /** Subject: the part id; detail: the {@link PartFind} id. */
        PART("part", true),
        /** Subject: the level reached. */
        LEVEL("level", true),
        /** Subject: the body's name; detail: its generation. */
        EVOLVED("evolved", true),
        /** Subject: the advancement's path, e.g. "discover/nest". */
        MILESTONE("milestone", false),
        /** Subject: the stage finished; detail: the mark it earned. */
        STAGE("stage", false),
        /** The player died. Subject: what they fell to. Written every time. */
        FELL("fell", true, true),
        /** A companion died. Subject: its name; detail: its species' name. Written every time. */
        LOST("lost", false, true),
        /** A tribe or town founded. Subject: its name; detail: "tribe" or "town". */
        FOUNDED("founded", false),
        /** A rival tribe won. Subject: its name; detail: the route ("raid", "trade", "trials"). */
        RIVAL("rival", false),
        /** A rival city that joined the town. Subject: its name; detail: how ("won by trade"). */
        CITY("city", false),
        /** An alpha, a giant or an apex dealt with. Subject: its name; detail: "alpha", "giant" or "apex". */
        BEAST("beast", false, true);

        public final String id;
        public final boolean small;
        /** Whether the same line may be written again (a death), or only once (a first). */
        public final boolean repeats;

        Kind(String id, boolean small) {
            this(id, small, false);
        }

        Kind(String id, boolean small, boolean repeats) {
            this.id = id;
            this.small = small;
            this.repeats = repeats;
        }

        public static java.util.Optional<Kind> parse(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return java.util.Optional.of(k);
            return java.util.Optional.empty();
        }
    }

    /** What the Chronicle page can be narrowed to. */
    public enum Group {
        ALL("all"), SPECIES("species"), BODY("body"), DEEDS("deeds"), LOSSES("losses");

        public final String id;

        Group(String id) { this.id = id; }

        public boolean holds(Kind k) {
            return switch (this) {
                case ALL -> true;
                case SPECIES -> k == Kind.MET || k == Kind.BEFRIENDED || k == Kind.HUNTED || k == Kind.ALLIED || k == Kind.DOMINATED;
                case BODY -> k == Kind.PART || k == Kind.LEVEL || k == Kind.EVOLVED;
                case DEEDS -> k == Kind.MILESTONE || k == Kind.STAGE || k == Kind.FOUNDED || k == Kind.RIVAL || k == Kind.CITY || k == Kind.BEAST;
                case LOSSES -> k == Kind.FELL || k == Kind.LOST;
            };
        }
    }

    /** The lines of one group, in the order given. */
    public static List<Entry> only(List<Entry> lines, Group group) {
        if (group == null || group == Group.ALL) return lines;
        List<Entry> out = new ArrayList<>();
        for (Entry e : lines) if (group.holds(e.kind())) out.add(e);
        return out;
    }

    /**
     * One line.
     *
     * @param subject who or what it is about (a species' name, a part id, a level); see {@link Kind}
     * @param detail  a second fact, or empty
     * @param day     the world day it happened (0 is the first day)
     */
    public record Entry(Kind kind, String subject, String detail, long day) {
        public Entry {
            if (subject == null) subject = "";
            if (detail == null) detail = "";
            day = Math.max(0, day);
        }

        /** Whether this line tells the same thing as another, whatever the day. */
        boolean same(Kind k, String s, String d) {
            return kind == k && subject.equals(s) && detail.equals(d);
        }
    }

    public Chronicle {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /**
     * Writes a line. A line already written (same kind, subject and detail) is not written twice, apart from a new
     * body: that replaces the day's earlier new-body line, so a day of edits is one line.
     */
    public Chronicle add(Kind kind, String subject, String detail, long day) {
        if (kind == null || subject == null || subject.isEmpty()) return this;
        Entry e = new Entry(kind, subject, detail, day);
        List<Entry> out = new ArrayList<>(entries);
        if (kind == Kind.EVOLVED) {
            if (!out.isEmpty()) {
                Entry last = out.get(out.size() - 1);
                if (last.kind() == Kind.EVOLVED && last.day() == e.day()) out.remove(out.size() - 1);
            }
        } else if (!kind.repeats) {
            for (Entry old : out) if (old.same(kind, e.subject(), e.detail())) return this;
        }
        out.add(e);
        while (out.size() > KEEP) out.remove(oldestToDrop(out));
        return new Chronicle(out);
    }

    /** The same story with a species' lines (by its id) under another name. */
    public Chronicle renamed(String speciesId, String name) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) out.add(Group.SPECIES.holds(e.kind()) && e.detail().equals(speciesId) ? new Entry(e.kind(), name, e.detail(), e.day()) : e);
        return new Chronicle(out);
    }

    private static int oldestToDrop(List<Entry> list) {
        // The newest line is never the one dropped.
        for (int i = 0; i < list.size() - 1; i++) if (list.get(i).kind().small) return i;
        return 0;
    }

    public int size() {
        return entries.size();
    }

    /** Newest first, as the page lists them. */
    public List<Entry> newestFirst() {
        List<Entry> out = new ArrayList<>(entries);
        java.util.Collections.reverse(out);
        return out;
    }

    /** The lines about one species (by its name), oldest first. */
    public List<Entry> about(String speciesName) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries)
            switch (e.kind()) {
                case MET, BEFRIENDED, HUNTED, ALLIED, DOMINATED -> { if (e.subject().equals(speciesName)) out.add(e); }
                default -> { }
            }
        return out;
    }

    // ---- the page ----------------------------------------------------------------------------------------------

    /**
     * One line of the chronicle page: a day's heading ({@code entry} null; {@code continued} when the day runs on
     * from the page before) or one of that day's lines.
     */
    public record Line(long day, Entry entry, boolean continued) {}

    /** The lines as the page shows them: newest day first, a heading before each day, a day's lines in the order they happened. */
    public static List<Line> byDay(List<Entry> oldestFirst) {
        java.util.TreeMap<Long, List<Entry>> days = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
        for (Entry e : oldestFirst) days.computeIfAbsent(e.day(), d -> new ArrayList<>()).add(e);
        List<Line> out = new ArrayList<>();
        days.forEach((day, list) -> {
            out.add(new Line(day, null, false));
            for (Entry e : list) out.add(new Line(day, e, false));
        });
        return out;
    }

    /**
     * Cuts the page's lines into pages of {@code fit} lines. A heading is never the last line of a page, and a day
     * that runs over starts the next page under its heading again.
     */
    public static List<List<Line>> pages(List<Line> lines, int fit) {
        fit = Math.max(2, fit);
        List<List<Line>> out = new ArrayList<>();
        List<Line> page = new ArrayList<>();
        for (Line l : lines) {
            boolean heading = l.entry() == null;
            if (page.size() >= fit || (heading && page.size() == fit - 1)) {
                out.add(page);
                page = new ArrayList<>();
            }
            if (page.isEmpty() && !heading) page.add(new Line(l.day(), null, true));
            page.add(l);
        }
        if (!page.isEmpty()) out.add(page);
        return out;
    }
}
