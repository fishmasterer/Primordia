package dev.primordia.core.civ.act;

import dev.primordia.core.civ.rival.Bar;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Who may call a {@link GrandAct}, and when. */
public final class GrandActRules {
    private GrandActRules() {}

    /** The Atlas cities a town holds: how many, and how many it won each way (one that surrendered counts by its banner, or not at all). */
    public record Held(int all, Map<Bar, Integer> by) {
        public Held {
            by = Map.copyOf(by);
        }

        public static Held of(Collection<Optional<Bar>> cities) {
            Map<Bar, Integer> by = new EnumMap<>(Bar.class);
            for (Optional<Bar> c : cities) c.ifPresent(b -> by.merge(b, 1, Integer::sum));
            return new Held(cities.size(), by);
        }

        public int by(Bar route) {
            return by.getOrDefault(route, 0);
        }

        /** Whether no other route has won it more. */
        public boolean most(Bar route) {
            for (Bar b : Bar.values()) if (by(b) > by(route)) return false;
            return by(route) > 0;
        }
    }

    public enum Need { CITIES, ROUTE, MOST }

    /** What the town still lacks for an act: cities, one won by its route, or, for a last act, that route leading. */
    public static Optional<Need> lacks(GrandAct act, Held held) {
        if (held.all() < act.cities()) return Optional.of(Need.CITIES);
        if (held.by(act.route) == 0) return Optional.of(Need.ROUTE);
        if (act.last() && !held.most(act.route)) return Optional.of(Need.MOST);
        return Optional.empty();
    }

    /** Whether a member may call the vote on a last act: a steward may not while nobody else of the town is on to answer, since it can be used only once. */
    public static boolean mayCallVote(boolean leader, int members, int online) {
        return leader || members <= 1 || online > 1;
    }

    /** What a last act costs for this many cities. */
    public static int lastPrice(GrandAct act, int cities) {
        return (int) Math.min(Integer.MAX_VALUE, (long) act.price() * cities);
    }

    /** The town's online day an act may be called again. */
    public static long readyAgain(GrandAct act, long today) {
        return today + act.rest();
    }

    public static List<GrandAct> of(Bar route) {
        return java.util.Arrays.stream(GrandAct.values()).filter(a -> a.route == route).toList();
    }
}
