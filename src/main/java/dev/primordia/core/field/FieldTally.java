package dev.primordia.core.field;

import dev.primordia.core.civ.war.Troop;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What a battle came to for one side: its groups, sort by sort, and what its leader did with their own hands. Pure.
 *
 * @param felled how many of the enemy the leader felled
 */
public record FieldTally(End end, int felled, List<Row> rows) {
    public enum End { WON, LOST, DRAWN }

    public enum Fate { STANDS, HURT, DEAD, RAN }

    /**
     * One sort of troop.
     *
     * @param hurt   knocked out, and will mend
     * @param ran    got off the field alive
     * @param ready  how many have learnt enough for the next rank, if any more than before; else 0
     */
    public record Row(Troop.Group sort, int stand, int hurt, int dead, int ran, int ready) {
        public int came() {
            return stand + hurt + dead + ran;
        }
    }

    public FieldTally {
        rows = List.copyOf(rows);
    }

    /** Counts a side's soldiers one by one. Two squads of a sort make one row, and the rows go by sort. */
    public static final class Count {
        private final Map<Troop.Group, int[]> fates = new EnumMap<>(Troop.Group.class);
        private final Map<Troop.Group, Integer> ready = new EnumMap<>(Troop.Group.class);

        public void one(Troop.Group sort, Fate fate) {
            fates.computeIfAbsent(sort, s -> new int[Fate.values().length])[fate.ordinal()]++;
        }

        public void ready(Troop.Group sort, int n) {
            ready.merge(sort, n, Integer::sum);
        }

        public FieldTally end(End end, int felled) {
            return new FieldTally(end, felled, fates.entrySet().stream().map(e -> {
                int[] n = e.getValue();
                return new Row(e.getKey(), n[Fate.STANDS.ordinal()], n[Fate.HURT.ordinal()], n[Fate.DEAD.ordinal()], n[Fate.RAN.ordinal()],
                        ready.getOrDefault(e.getKey(), 0));
            }).toList());
        }
    }
}
