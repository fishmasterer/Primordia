package dev.primordia.core.voyage.talk;

import dev.primordia.core.content.ContentRegistry;

import java.util.List;
import java.util.Set;

/**
 * Lines for one occasion, read from {@code data/<ns>/empire_lines/<file>.json}, which holds a list of these. An empty
 * condition matches anyone, so a set with none is the fallback every case must have; the more conditions a set
 * names, the sooner it is chosen ({@link TalkLines#pick}). Datapacks add files the same way.
 *
 * <p>A line may name {@code {empire}}, {@code {town}}, {@code {player}}, {@code {spice}} (what the speaker craves),
 * {@code {star}} (where the call is) and {@code {other}} (another empire the case is about).
 *
 * @param say          the occasion (a {@link Say} id)
 * @param temperaments the temperaments that speak these, or none for all
 * @param moods        the {@link Mood} ids they are spoken in
 * @param stances      the stances (neutral, allied, war)
 * @param regard       "liked" or "disliked": only to a pilot whose philosophy the speaker's temperament likes or dislikes; "" for anyone
 * @param lines        what is said
 */
public record LineSet(String say, Set<String> temperaments, Set<String> moods, Set<String> stances, String regard, List<String> lines) {
    /** One file of line sets. */
    public record Book(List<LineSet> sets) {
        public Book {
            sets = List.copyOf(sets);
        }
    }

    public static final ContentRegistry<Book> REGISTRY = new ContentRegistry<>("empire_lines");

    public static final Set<String> PLACEHOLDERS = Set.of("empire", "town", "player", "spice", "star", "other");
    /** The longest line the speech card shows whole. */
    public static final int MAX_LENGTH = 132;

    public LineSet {
        temperaments = Set.copyOf(temperaments);
        moods = Set.copyOf(moods);
        stances = Set.copyOf(stances);
        lines = List.copyOf(lines);
    }

    /** How many conditions this set names. */
    public int weight() {
        return (temperaments.isEmpty() ? 0 : 2) + (moods.isEmpty() ? 0 : 1) + (stances.isEmpty() ? 0 : 1) + (regard.isEmpty() ? 0 : 1);
    }

    public boolean fits(TalkLines.Who who) {
        return (temperaments.isEmpty() || temperaments.contains(who.temperament())) && (moods.isEmpty() || moods.contains(who.mood().id))
                && (stances.isEmpty() || stances.contains(who.stance())) && (regard.isEmpty() || regard.equals(who.regard()));
    }

    /** What is wrong with this set, for the loader and the tests. */
    public void problems(java.util.function.Consumer<String> problem) {
        if (Say.byId(say).isEmpty()) problem.accept("unknown occasion " + say);
        if (lines.isEmpty()) problem.accept(say + " has no lines");
        for (String m : moods) if (java.util.Arrays.stream(Mood.values()).noneMatch(x -> x.id.equals(m))) problem.accept("unknown mood " + m);
        for (String s : stances) if (!Set.of("neutral", "allied", "war").contains(s)) problem.accept("unknown stance " + s);
        if (!Set.of("", "liked", "disliked").contains(regard)) problem.accept("unknown regard " + regard);
        for (String line : lines) {
            if (line.length() > MAX_LENGTH) problem.accept("too long (" + line.length() + "): " + line);
            for (String name : TalkLines.placeholders(line)) if (!PLACEHOLDERS.contains(name)) problem.accept("unknown {" + name + "} in: " + line);
        }
    }
}
