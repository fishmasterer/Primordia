package dev.primordia.core.sim;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * The rules a group lives by while it's only data: one step per world day. Income and upkeep go through the
 * stockpile; a food surplus hatches a member, hunger drives one off; growth and materials raise the tier.
 * Deterministic for a given random source, so tests and catch-up give the same answer.
 */
public final class Simulation {
    private Simulation() {}

    public static final String[] TIER_NAMES = {"camp", "village", "town"};
    /** Most members a group can have at each tier. */
    public static final int[] POP_CAP = {8, 16, 32};
    /** To reach the next tier: members, growth points and materials (spent). */
    public static final int[] TIER_UP_POP = {6, 14};
    public static final int[] TIER_UP_GROWTH = {20, 60};
    public static final long[] TIER_UP_MATERIALS = {60, 200};
    /** Food a group must have left after upkeep before a new member hatches, plus 2 per member; hatching costs it. */
    public static final long HATCH_FOOD = 15;
    /** Most days one catch-up simulates; days beyond are skipped (the group just waits). */
    public static final int MAX_CATCH_UP_DAYS = 30;
    /** A rival absorbs another within this many blocks once it's at least {@link #ABSORB_RATIO} times as strong. */
    public static final int ABSORB_RANGE = 256;
    public static final int ABSORB_RATIO = 2;

    /** What happened in one simulated day (or the sum of several). */
    public record Report(Map<Resource, Long> net, int hatched, int lost, int tierUps, int days, int skipped) {
        static Report empty() {
            return new Report(new EnumMap<>(Resource.class), 0, 0, 0, 0, 0);
        }

        Report plus(Report o) {
            Map<Resource, Long> n = new EnumMap<>(net);
            o.net.forEach((k, v) -> n.merge(k, v, Long::sum));
            return new Report(n, hatched + o.hatched, lost + o.lost, tierUps + o.tierUps, days + o.days, skipped + o.skipped);
        }
    }

    public record Step(SimGroup group, Report report) {}

    /** Simulates one day. Does not change {@code lastDay}; {@link #catchUp} does. */
    public static Step day(SimGroup g, Economy economy, RandomGenerator rng) {
        Map<Resource, Long> net = economy.daily(g);
        Stockpile stock = g.stock();
        long foodAfter = stock.amount(Resource.FOOD) + net.getOrDefault(Resource.FOOD, 0L);
        for (var e : net.entrySet()) stock = stock.add(e.getKey(), e.getValue());
        List<SimMember> members = new ArrayList<>(g.members().size());
        for (SimMember m : g.members()) members.add(m.older(1));
        int hatched = 0, lost = 0, tierUps = 0;
        int growth = g.growth();
        int tier = g.tier();

        if (foodAfter < 0 && !members.isEmpty()) {
            // Hungry: the weakest member leaves (the newest, on a tie).
            int weakest = members.size() - 1;
            for (int i = members.size() - 1; i >= 0; i--) if (members.get(i).health() < members.get(weakest).health()) weakest = i;
            members.remove(weakest);
            lost++;
        } else if (foodAfter > 0) {
            growth += 1 + g.count(Roles.BUILDER);
            if (members.size() < POP_CAP[tier] && stock.amount(Resource.FOOD) >= HATCH_FOOD + 2L * members.size()) {
                stock = stock.add(Resource.FOOD, -HATCH_FOOD);
                members.add(newMember(g.species(), members, rng));
                hatched++;
            }
        }

        if (tier < TIER_UP_POP.length && members.size() >= TIER_UP_POP[tier] && growth >= TIER_UP_GROWTH[tier]) {
            var paid = stock.take(Map.of(Resource.MATERIALS, TIER_UP_MATERIALS[tier]));
            if (paid.isPresent()) {
                stock = paid.get();
                growth = 0;
                tier++;
                tierUps++;
            }
        }

        SimGroup after = g.withMembers(members).withStock(stock).withTier(tier, growth);
        return new Step(after, new Report(net, hatched, lost, tierUps, 1, 0));
    }

    /**
     * Brings a group up to {@code today}: at most {@link #MAX_CATCH_UP_DAYS} days are simulated, the rest are
     * skipped. Used both when a player comes near and, a few groups at a time, for groups far from everyone.
     */
    public static Step catchUp(SimGroup g, long today, Economy economy, RandomGenerator rng) {
        return catchUp(g, today, economy, MAX_CATCH_UP_DAYS, rng);
    }

    public static Step catchUp(SimGroup g, long today, Economy economy, int maxDays, RandomGenerator rng) {
        long behind = today - g.lastDay();
        if (behind <= 0) return new Step(g, Report.empty());
        int days = (int) Math.min(behind, maxDays);
        Report total = Report.empty();
        SimGroup cur = g;
        for (int i = 0; i < days && !cur.members().isEmpty(); i++) {
            Step s = day(cur, economy, rng);
            cur = s.group();
            total = total.plus(s.report());
        }
        total = new Report(total.net(), total.hatched(), total.lost(), total.tierUps(), total.days(), (int) (behind - total.days()));
        return new Step(cur.withLastDay(today), total);
    }

    /** Whether rival {@code a} would absorb rival {@code b} (same dimension, in range, much stronger). */
    public static boolean absorbs(SimGroup a, SimGroup b) {
        return a.rival() && b.rival() && !a.id().equals(b.id()) && a.dimension().equals(b.dimension())
                && !b.members().isEmpty()
                && a.distanceSq(b.x(), b.z()) <= (double) ABSORB_RANGE * ABSORB_RANGE
                && a.strength() >= ABSORB_RATIO * b.strength();
    }

    /**
     * {@code big} takes in {@code small}: its members (they keep their own species) up to {@code big}'s cap, and
     * all its stores. {@code small} is gone afterwards.
     */
    public static SimGroup absorb(SimGroup big, SimGroup small) {
        List<SimMember> members = new ArrayList<>(big.members());
        for (SimMember m : small.members()) if (members.size() < POP_CAP[big.tier()]) members.add(m);
        return big.withMembers(members).withStock(big.stock().plus(small.stock()));
    }

    /** A newly hatched member: same species, the next job in {@link Roles#FILL_ORDER} that's short. */
    static SimMember newMember(UUID species, List<SimMember> existing, RandomGenerator rng) {
        String role = Roles.FILL_ORDER[existing.size() % Roles.FILL_ORDER.length];
        return new SimMember(new UUID(rng.nextLong(), rng.nextLong()), species, role, 1f, 0);
    }
}
