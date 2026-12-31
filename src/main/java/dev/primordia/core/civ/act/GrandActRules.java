package dev.primordia.core.civ.act;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.lineage.LineageRules.Mark;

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

    public enum Need { PAST, CITIES, ROUTE, MOST }

    /**
     * What the town still lacks for an act: the mark that gives it, on any of its people, or enough cities. A last act
     * needs no mark, but its route must have won the town more cities than any other. The town itself counts as a city,
     * as a nation's first does in Spore.
     */
    public static Optional<Need> lacks(GrandAct act, Held held, Collection<Mark> marks) {
        if (!act.last() && act.past.stream().noneMatch(marks::contains)) return Optional.of(Need.PAST);
        if (held.all() + 1 < act.cities()) return Optional.of(Need.CITIES);
        if (act.last() && held.by(act.route) == 0) return Optional.of(Need.ROUTE);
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

    /**
     * How many days a town has to wait for an act: for its own rest, and for a big one after any other big one too.
     * {@code ready} is the online day each act may be called again.
     */
    public static long rest(GrandAct act, Map<GrandAct, Long> ready, long today) {
        long left = ready.getOrDefault(act, 0L) - today;
        if (act.big()) for (var e : ready.entrySet())
            if (e.getKey().big()) left = Math.max(left, e.getValue() - e.getKey().rest() + GrandActTuning.now().whole("big_act_one_in_days") - today);
        return Math.max(0, left);
    }

    /** The acts the tracker may name, the most pressing first (docs/grand-acts.md, "When one would help"). */
    public static final List<GrandAct> PRESSING = List.of(GrandAct.HARD_HULLS, GrandAct.STONEFALL, GrandAct.DEAD_CALM, GrandAct.QUIET_DAY, GrandAct.FAT_PURSE,
            GrandAct.GOOD_WORD, GrandAct.BROKEN_GATES, GrandAct.DARK_SKY, GrandAct.GOLDEN_WEEK);

    /** How many days a rival has to lead at one of the town's cities before the tracker names a Fat Purse. */
    public static final int LED_DAYS = 2;

    /** The acts its earlier stages gave a town, those for the fewest cities first. */
    public static List<GrandAct> given(Collection<Mark> marks) {
        return java.util.Arrays.stream(GrandAct.values()).filter(a -> !a.last() && a.past.stream().anyMatch(marks::contains))
                .sorted(java.util.Comparator.comparingInt(GrandAct::cities).thenComparing(a -> a)).toList();
    }

    /** The last acts whose way won a town its cities, once it has enough of them; none before. */
    public static List<GrandAct> lasts(Held held) {
        return java.util.Arrays.stream(GrandAct.values()).filter(a -> a.last() && lacks(a, held, List.of()).isEmpty()).toList();
    }

    public static List<GrandAct> of(Bar route) {
        return java.util.Arrays.stream(GrandAct.values()).filter(a -> a.route == route).toList();
    }
}
