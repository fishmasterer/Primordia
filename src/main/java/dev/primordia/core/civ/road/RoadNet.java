package dev.primordia.core.civ.road;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Which road a rival side builds next (docs/roads.md, "The roads of a civilization"): first its own cities and castles, each to the
 * nearest that already has a way to the capital; then a dirt path from each city to its tribes; then to neighbours it is on good terms
 * with, and to free tribes. Within each step the busiest comes first. Pure.
 */
public final class RoadNet {
    private RoadNet() {}

    /** The steps, in the order they are done. */
    public enum Step { OWN, TRIBES, ABROAD }

    /** A place of the side: a city or a castle, or (with a {@code home}) a tribe of that city's. */
    public record Place(UUID id, int x, int z, int people, UUID home) {
        double dist(Place o) {
            return Math.hypot(o.x - x, o.z - z);
        }
    }

    /**
     * Somebody else on good terms: a neighbour with all its cities, or a free tribe by itself, which gets a dirt path. {@code trades}: the two have an
     * agreement, so there is more to carry.
     */
    public record Friend(List<Place> places, boolean tribe, boolean trades) {}

    /** A road to build. {@code path}: a narrow one of dirt. */
    public record Link(UUID from, UUID to, Step step, boolean path) {}

    /** The longest road between two places of one side, to a neighbour and to a free tribe, as the usual rings reckon. */
    public static final int OWN_REACH = 1200, NEIGHBOUR_REACH = 768, TRIBE_REACH = 448;
    /** Columns a crew paves a day: a road, and a dirt path. */
    public static final int PACE = 48, PATH_PACE = 96;
    /** How much more a road counts that carries the goods of a trade agreement. */
    private static final double TRADE = 2;

    /** How many roads a side works on at once: a crew for each city. */
    public static int crews(int cities) {
        return Math.max(1, Math.min(4, cities));
    }

    /**
     * The next road of a side, or empty if there is none to build. {@code linked} says whether a road joins two places already, begun or done;
     * {@code barred} whether none can be built between them. {@code scale} is how much wider than usual this world's distances are.
     */
    public static Optional<Link> next(UUID capital, List<Place> cities, List<Place> tribes, List<Friend> friends,
                                      BiPredicate<UUID, UUID> linked, BiPredicate<UUID, UUID> barred, double scale) {
        Optional<Place> seat = cities.stream().filter(c -> c.id.equals(capital)).findFirst().or(() -> cities.stream().findFirst());
        if (seat.isEmpty()) return Optional.empty();
        Set<UUID> joined = joined(seat.get(), cities, linked);
        Best best = new Best(barred);
        // The whole tree of roads as it will be, each place on the nearest one that is in it by then; of those that can begin now, the busiest.
        List<Place> in = new ArrayList<>(cities.stream().filter(c -> joined.contains(c.id)).toList()), out = new ArrayList<>(cities);
        out.removeAll(in);
        while (true) {
            Place from = null, to = null;
            for (Place c : out) {
                Place o = nearest(c, in, barred, OWN_REACH * scale);
                if (o != null && (from == null || o.dist(c) < from.dist(to))) {
                    from = o;
                    to = c;
                }
            }
            if (from == null) break;
            if (joined.contains(from.id)) best.offer(new Link(from.id, to.id, Step.OWN, false), from, to, 1);
            in.add(to);
            out.remove(to);
        }
        if (best.link != null) return Optional.of(best.link);
        for (Place t : tribes)
            for (Place c : cities) if (c.id.equals(t.home) && !linked.test(c.id, t.id)) best.offer(new Link(c.id, t.id, Step.TRIBES, true), c, t, 1);
        if (best.link != null) return Optional.of(best.link);
        for (Friend f : friends) {
            if (f.places.stream().anyMatch(o -> cities.stream().anyMatch(c -> linked.test(c.id, o.id)))) continue;
            Place from = null, to = null;
            for (Place o : f.places) {
                Place c = nearest(o, cities, barred, (f.tribe ? TRIBE_REACH : NEIGHBOUR_REACH) * scale);
                if (c != null && (from == null || c.dist(o) < from.dist(to))) {
                    from = c;
                    to = o;
                }
            }
            if (from != null) best.offer(new Link(from.id, to.id, Step.ABROAD, f.tribe), from, to, f.trades ? TRADE : 1);
        }
        return Optional.ofNullable(best.link);
    }

    /** The places that have a way to the capital over the side's own roads. */
    static Set<UUID> joined(Place seat, Collection<Place> cities, BiPredicate<UUID, UUID> linked) {
        Set<UUID> in = new HashSet<>(Set.of(seat.id));
        Deque<Place> look = new ArrayDeque<>(List.of(seat));
        while (!look.isEmpty()) {
            Place at = look.poll();
            for (Place c : cities) if (!in.contains(c.id) && linked.test(at.id, c.id)) {
                in.add(c.id);
                look.add(c);
            }
        }
        return in;
    }

    private static Place nearest(Place from, List<Place> to, BiPredicate<UUID, UUID> barred, double reach) {
        Place best = null;
        for (Place o : to) if (from.dist(o) <= reach && !barred.test(from.id, o.id) && (best == null || from.dist(o) < from.dist(best))) best = o;
        return best;
    }

    /** The busiest of those offered: many people at both ends, and not far apart. */
    private static final class Best {
        private final BiPredicate<UUID, UUID> barred;
        private Link link;
        private double busy;

        Best(BiPredicate<UUID, UUID> barred) {
            this.barred = barred;
        }

        void offer(Link l, Place a, Place b, double times) {
            if (barred.test(l.from, l.to)) return;
            double b0 = busy(a.people, b.people, a.dist(b)) * times;
            if (link == null || b0 > busy) {
                link = l;
                busy = b0;
            }
        }
    }

    /** How busy a road between two places would be. */
    public static double busy(int people, int others, double distance) {
        return Math.max(1, people) * (double) Math.max(1, others) / Math.max(64, distance);
    }
}
