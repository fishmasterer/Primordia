package dev.primordia.core.companion;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * What a companion has been through and what that did to it: hunts won beside its owner make a wary one bolder, a
 * knock-out makes any of them warier for a while, and whatever did it leaves a mark that later wins wear off.
 */
public final class LivedThrough {
    /** A won hunt makes it this much bolder, up to the second. */
    public static final double WIN = 0.04, MOST = 0.4;
    /** How much warier it is after a knock-out, and for how long (a day), ticks. */
    public static final double SHAKEN = 0.4;
    public static final long SHAKEN_TICKS = 24000;
    public static final int MOST_MARKS = 3;
    /** Wins that wear one mark away, and the most that a kind which keeps knocking it out can take. */
    public static final int WEAR = 2, DEEPEST = 4;
    /** The mark of fire; any other is a kind of creature. */
    public static final String FIRE = "fire";

    private double bolder;
    private long shakenUntil;
    /** Kind to how many wins it still takes, the oldest first. */
    private final Map<String, Integer> marks = new LinkedHashMap<>();

    /** How much its life has moved its boldness by now. Wins only count for one that was wary to begin with. */
    public double shift(double bold, long now) {
        return (bold < 0 ? bolder : 0) - (now < shakenUntil ? SHAKEN : 0);
    }

    /** Knocked out by {@code kind}: {@link #FIRE}, a creature's kind, or "" for anything else. */
    public void knockedOut(String kind, long now) {
        shakenUntil = now + SHAKEN_TICKS;
        if (kind.isEmpty()) return;
        Integer had = marks.remove(kind);
        marks.put(kind, Math.min(DEEPEST, (had == null ? 0 : had) + WEAR));
        while (marks.size() > MOST_MARKS) marks.remove(marks.keySet().iterator().next());
    }

    /** Won against {@code kind} with its owner there. Any win wears at a fear of fire: there is no beating a fire. */
    public void won(String kind) {
        bolder = Math.min(MOST, bolder + WIN);
        for (String k : new String[] {kind, FIRE}) marks.computeIfPresent(k, (x, left) -> left > 1 ? left - 1 : null);
    }

    public boolean marked(String kind) { return marks.containsKey(kind); }

    public Set<String> marks() { return Set.copyOf(marks.keySet()); }

    /** "" for one that has been through nothing. */
    public String save() {
        if (bolder == 0 && shakenUntil == 0 && marks.isEmpty()) return "";
        StringBuilder s = new StringBuilder().append(Math.round(bolder * 100)).append('|').append(shakenUntil);
        marks.forEach((k, left) -> s.append('|').append(left).append('=').append(k));
        return s.toString();
    }

    /** Reads what {@link #save} wrote; anything it can't read is left out. */
    public static LivedThrough load(String saved) {
        LivedThrough l = new LivedThrough();
        String[] f = saved.split("\\|");
        if (f.length < 2) return l;
        try {
            l.bolder = Math.max(0, Math.min(MOST, Integer.parseInt(f[0]) / 100.0));
            l.shakenUntil = Long.parseLong(f[1]);
        } catch (NumberFormatException e) {
            return new LivedThrough();
        }
        for (int i = 2; i < f.length && l.marks.size() < MOST_MARKS; i++) {
            int at = f[i].indexOf('=');
            if (at != 1 || f[i].length() < 3 || f[i].charAt(0) < '1' || f[i].charAt(0) > '0' + DEEPEST) continue;
            l.marks.put(f[i].substring(2), f[i].charAt(0) - '0');
        }
        return l;
    }
}
