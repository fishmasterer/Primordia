package dev.primordia.core.civ.sheet;

import java.util.List;

/**
 * One of the numbers of a town or a city: what it is now, how much it changes by the next dawn, and what makes that change.
 *
 * @param value  what it is now
 * @param change what the next day adds to it
 * @param causes what makes it, each with its share: of {@code change} for a count, of where it is {@code heading} for one that moves part of the way each day
 * @param heading where a number that moves part of the way each day would end up, or {@link #NOWHERE} for a count
 */
public record SheetRow(Kind kind, double value, double change, double heading, List<Cause> causes) {
    public static final double NOWHERE = -1;

    public enum Kind {
        PEOPLE, FOOD, LOYALTY, SECURITY, MILITIA,
        /** What stands between a town and whoever comes to take it, in place of the two before it, which only a city has. */
        DEFENDERS;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * @param key  the end of its line's lang key
     * @param n    what it adds or takes
     * @param args the numbers its line names
     */
    public record Cause(String key, double n, List<Integer> args) {
        public static Cause of(String key, double n, int... args) {
            return new Cause(key, n, java.util.Arrays.stream(args).boxed().toList());
        }
    }

    public SheetRow {
        causes = List.copyOf(causes);
    }

    /** A count: it changes by what its causes add up to. */
    static SheetRow count(Kind kind, double value, List<Cause> causes) {
        return new SheetRow(kind, value, causes.stream().mapToDouble(Cause::n).sum(), NOWHERE, causes);
    }

    public boolean heads() {
        return heading >= 0;
    }
}
