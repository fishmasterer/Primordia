package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * How a town wins the tribes of a rival city over (docs/villages.md, "Winning them over"): with songs, with what they are short of, or by beating
 * them, as a rival tribe is won in the Tribe stage. Each counts once for each town, on the city's bar for that way. The first step to a city. Immutable and pure.
 */
public final class PledgeRules {
    private PledgeRules() {}

    /** Good songs, or loads of what they are short of, that win a tribe over, and the items in a load. Ours: fewer than a rival of the Tribe stage takes, as a town has many of them to win. */
    public static final int SONGS = 2, LOADS = 2, LOAD = 16;

    /**
     * What a town has done for one tribe.
     *
     * @param way how it was won, by the bar that moved; empty until it is
     */
    public record Pledge(UUID tribe, UUID town, int songs, int loads, Optional<Bar> way) {
        public Pledge {
            songs = Math.max(0, Math.min(SONGS, songs));
            loads = Math.max(0, Math.min(LOADS, loads));
        }

        public boolean won() { return way.isPresent(); }

        /** A song went well. */
        public Pledge sang() {
            return won() ? this : new Pledge(tribe, town, songs + 1, loads, songs + 1 >= SONGS ? Optional.of(Bar.SWAY) : way);
        }

        /** A load was handed over. */
        public Pledge brought() {
            return won() ? this : new Pledge(tribe, town, songs, loads + 1, loads + 1 >= LOADS ? Optional.of(Bar.TRADE) : way);
        }

        /** Their camp was beaten and looted. */
        public Pledge beaten() {
            return won() ? this : new Pledge(tribe, town, songs, loads, Optional.of(Bar.FORCE));
        }
    }

    /** Every town's, at most one for each tribe and town. */
    public record State(List<Pledge> pledges) {
        public static final State NONE = new State(List.of());

        public State { pledges = List.copyOf(pledges); }

        public Pledge of(UUID tribe, UUID town) {
            return pledges.stream().filter(p -> p.tribe().equals(tribe) && p.town().equals(town)).findFirst().orElse(new Pledge(tribe, town, 0, 0, Optional.empty()));
        }

        public State change(UUID tribe, UUID town, UnaryOperator<Pledge> how) {
            Pledge was = of(tribe, town), now = how.apply(was);
            if (now.equals(was)) return this;
            List<Pledge> out = new ArrayList<>(pledges);
            out.remove(was);
            out.add(now);
            return new State(out);
        }

        /** Without a town that is gone, or a tribe that is. */
        public State without(UUID gone) {
            List<Pledge> left = pledges.stream().filter(p -> !p.tribe().equals(gone) && !p.town().equals(gone)).toList();
            return left.size() == pledges.size() ? this : new State(left);
        }

        /** How many of these tribes a town has won, by the bar each moved. */
        public Map<Bar, Integer> won(UUID town, List<UUID> tribes) {
            Map<Bar, Integer> out = new EnumMap<>(Bar.class);
            for (UUID t : tribes) of(t, town).way().ifPresent(b -> out.merge(b, 1, Integer::sum));
            return out;
        }
    }

    /** What a tribe is short of: the first of its wants that isn't the good it makes itself, or nothing. */
    public static Optional<String> lacks(List<String> wants, String makes) {
        return wants.stream().filter(w -> !w.equals(makes)).findFirst();
    }
}
