package dev.primordia.core.civ.clan;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How the families of a side decide who gets a place they took (docs/clans.md, "Who gets a place"): the best claims stand, every family backs one
 * with its sway, and the ruler has the last word, for a price. Pure.
 */
public final class VoteRules {
    private VoteRules() {}

    /** A place taken in war that is still to be voted on, or, where the place is the side itself, who rules it. {@code took} is what the lord who took it went by, and {@code day} when. */
    public record Vote(UUID place, UUID side, UUID took, long day) {
        /** That lord goes by another id now. */
        public Vote renamed(UUID was, UUID now) {
            return took.equals(was) ? new Vote(place, side, now, day) : this;
        }

        /** Whether it is about who rules the side. */
        public boolean crown() {
            return place.equals(side);
        }

        public boolean due(long today) {
            return today > day;
        }
    }

    /** How many stand. */
    public static final int STAND = 3;
    /** What a vote costs by how strongly it is meant, which is also how many points it counts. */
    private static final int[] COSTS = {0, 20, 60, 100};
    /** A family spends no more than this share of its sway on one vote, or else only the least a vote can cost. */
    private static final double SPENDS = 0.5;
    /** How far ahead the one it backs has to be of the next, in its own eyes, for a vote to be meant, and to be meant fully. */
    private static final double MEANT = 1.15, FULLY = 1.6;
    /** What anyone sees in their own claim. */
    private static final double SELF = 1.5;
    /** A ruler goes against the vote only for one worth this many times as much to them, and each point costs them. */
    private static final double AGAINST = 1.5;
    public static final int POINT = 20;
    /** From so many places up, no family is to hold more than a third of a side's. */
    private static final int MANY = 6;

    /** One who stands, and how good their claim is. */
    public record Stand(UUID family, double merit) {}

    /** A family that votes: its sway, and what it thinks of the others, 1 for no opinion. */
    public record Voter(UUID family, double sway, Map<UUID, Double> likes) {}

    /**
     * How it went.
     *
     * @param best    who had the best claim, and {@code most} who had the most votes
     * @param paid    what it cost whom
     */
    public record Result(UUID winner, UUID best, UUID most, Map<UUID, Double> paid) {
        public boolean overruled() {
            return !winner.equals(most);
        }
    }

    /** Whether somebody with so many places may stand for one more, of the {@code all} that the side has with it. */
    public static boolean may(int holds, int all) {
        return all < MANY || (holds + 1) * 3 <= all;
    }

    /** The best claims, the very best first. */
    public static List<Stand> stand(List<Stand> all) {
        return all.stream().sorted(Comparator.comparingDouble(Stand::merit).reversed().thenComparing(Stand::family)).limit(STAND).toList();
    }

    /** What somebody sees in one who stands. */
    private static double sees(Voter v, Stand s) {
        return s.merit() * (s.family().equals(v.family()) ? SELF : v.likes().getOrDefault(s.family(), 1.0));
    }

    private static Stand favourite(Voter v, List<Stand> stand) {
        return stand.stream().max(Comparator.comparingDouble(s -> sees(v, s))).orElseThrow();
    }

    /** How strongly a family backs its favourite, 0 to 3: by how far ahead it is, and by what the family can spare. */
    static int strength(Voter v, List<Stand> stand) {
        double first = sees(v, favourite(v, stand)), second = stand.stream().mapToDouble(s -> sees(v, s)).sorted().skip(Math.max(0, stand.size() - 2)).findFirst().orElse(0);
        int n = first < MEANT * second ? 1 : first < FULLY * second ? 2 : 3;
        while (n > 1 && COSTS[n] > SPENDS * v.sway()) n--;
        return COSTS[n] > v.sway() ? 0 : n;
    }

    /** The vote. {@code stand} is as {@link #stand} gives it, and not empty; {@code voters} are the others of the side, without its ruler. */
    public static Result hold(List<Stand> stand, List<Voter> voters, Voter ruler) {
        Map<UUID, Integer> points = new HashMap<>();
        Map<UUID, Double> paid = new HashMap<>();
        if (stand.size() > 1) for (Voter v : voters) {
            int n = strength(v, stand);
            if (n == 0) continue;
            points.merge(favourite(v, stand).family(), n, Integer::sum);
            paid.put(v.family(), (double) COSTS[n]);
        }
        Stand best = stand.get(0), most = best;
        for (Stand s : stand) if (points.getOrDefault(s.family(), 0) > points.getOrDefault(most.family(), 0)) most = s;
        Stand own = favourite(ruler, stand), winner = most;
        double price = POINT * (points.getOrDefault(most.family(), 0) - points.getOrDefault(own.family(), 0));
        if (!own.equals(most) && sees(ruler, own) >= AGAINST * sees(ruler, most) && price <= ruler.sway()) {
            winner = own;
            if (price > 0) paid.merge(ruler.family(), price, Double::sum);
        }
        return new Result(winner.family(), best.family(), most.family(), Map.copyOf(paid));
    }

    // ---- who rules ----------------------------------------------------------------------------------------------------

    /** What a vote on that costs, by its points. */
    private static final int[] CROWN = {0, 20, 60, 150};
    /** The strongest of a side is worth so much to all, and the weakest as much less; and what the family that ruled is worth, from the least to the most. */
    private static final double SCALE = 3, RULED = 1, RULES = 3;

    /**
     * A ruler has died and the lords of the side choose the next, one of the strongest three. Nobody has the last word.
     *
     * @param power how strong each of them who has a city is
     * @param old   the family that ruled, which may stand like any other and is worth something for it
     * @param voters {@link Voter#likes} says only what a voter makes of the old family, 0 to 1
     */
    public static Result crown(Map<UUID, Double> power, UUID old, List<Voter> voters) {
        List<Stand> stand = stand(power.entrySet().stream().map(e -> new Stand(e.getKey(), e.getValue())).toList());
        double most = stand.get(0).merit(), least = power.values().stream().mapToDouble(x -> x).min().orElse(0);
        Map<UUID, Integer> points = new HashMap<>();
        Map<UUID, Double> paid = new HashMap<>();
        for (Voter v : voters) {
            List<Stand> seen = stand.stream().map(s -> new Stand(s.family(), (most > least ? SCALE * (2 * (s.merit() - least) / (most - least) - 1) : 0)
                    + (s.family().equals(old) ? RULED + (RULES - RULED) * v.likes().getOrDefault(old, 0.5) : 0) + (s.family().equals(v.family()) ? SCALE : 0)))
                    .sorted(Comparator.comparingDouble(Stand::merit).reversed()).toList();
            double ahead = seen.size() < 2 ? 0 : seen.get(0).merit() - seen.get(1).merit();
            int n = ahead < 1 ? 1 : ahead < SCALE ? 2 : 3;
            while (n > 1 && CROWN[n] > SPENDS * v.sway()) n--;
            if (seen.size() < 2 || CROWN[n] > v.sway()) continue;
            points.merge(seen.get(0).family(), n, Integer::sum);
            paid.put(v.family(), (double) CROWN[n]);
        }
        // With as many votes the family that ruled goes on, and else the strongest.
        Stand won = stand.stream().max(Comparator.<Stand>comparingInt(s -> points.getOrDefault(s.family(), 0)).thenComparing(s -> s.family().equals(old)).thenComparingDouble(Stand::merit)).orElseThrow();
        return new Result(won.family(), stand.get(0).family(), won.family(), Map.copyOf(paid));
    }

    /** What one lord thinks of another: more of one with the same temperament, and a little by nothing anyone could name. */
    public static double likes(boolean alike, double luck) {
        return (alike ? 1.15 : 1) * (0.85 + 0.3 * luck);
    }
}
