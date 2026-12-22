package dev.primordia.core.voyage.talk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Chooses what an empire's speaker says. Pure. */
public final class TalkLines {
    private TalkLines() {}

    /** A choice is made among at least this many lines when there are that many, so the same words don't come round at once. */
    public static final int POOL = 3;

    /**
     * Who is speaking and to whom.
     *
     * @param temperament the speaker's temperament id
     * @param stance      neutral, allied or war
     * @param regard      "liked" or "disliked" if the speaker's temperament has a view of the pilot's philosophy, else ""
     */
    public record Who(String temperament, Mood mood, String stance, String regard) {}

    /** Every set in every loaded file. */
    public static List<LineSet> all() {
        List<LineSet> out = new ArrayList<>();
        for (LineSet.Book b : LineSet.REGISTRY.all().values()) out.addAll(b.sets());
        return out;
    }

    /**
     * The lines to choose among: those of the sets that fit and name the most conditions, then the next most, until
     * there are {@link #POOL}.
     */
    public static List<String> pool(Collection<LineSet> sets, Say say, Who who) {
        List<LineSet> fit = sets.stream().filter(s -> s.say().equals(say.id) && s.fits(who)).sorted(Comparator.comparingInt(LineSet::weight).reversed()).toList();
        List<String> out = new ArrayList<>();
        int weight = -1;
        for (LineSet s : fit) {
            if (s.weight() != weight && out.size() >= POOL) break;
            weight = s.weight();
            for (String line : s.lines()) if (!out.contains(line)) out.add(line);
        }
        return out;
    }

    /**
     * One line for the occasion with its names filled in: never the one said {@code last} if there is another, and never
     * one that names something there is no name for. Empty if no set fits.
     */
    public static Optional<String> pick(Collection<LineSet> sets, Say say, Who who, long seed, String last, Map<String, String> names) {
        List<String> pool = new ArrayList<>();
        for (String line : pool(sets, say, who)) if (sayable(line, names)) pool.add(fill(line, names));
        if (pool.size() > 1) pool.remove(last);
        if (pool.isEmpty()) return Optional.empty();
        return Optional.of(pool.get((int) Math.floorMod(seed, (long) pool.size())));
    }

    /** The names in braces in a line. */
    public static List<String> placeholders(String line) {
        List<String> out = new ArrayList<>();
        for (int i = line.indexOf('{'); i >= 0; i = line.indexOf('{', i + 1)) {
            int end = line.indexOf('}', i);
            if (end < 0) { out.add(line.substring(i + 1)); break; }
            out.add(line.substring(i + 1, end));
        }
        return out;
    }

    /** A line with its names filled in. One with nothing to fill it is left out with its braces, which the tests look for. */
    public static String fill(String line, Map<String, String> names) {
        String out = line;
        for (var e : names.entrySet()) out = out.replace("{" + e.getKey() + "}", e.getValue());
        return out;
    }

    /** Whether a line can be said with these names: every one it uses is there and not blank. */
    public static boolean sayable(String line, Map<String, String> names) {
        for (String p : placeholders(line)) if (names.getOrDefault(p, "").isBlank()) return false;
        return true;
    }
}
