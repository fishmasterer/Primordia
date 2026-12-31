package dev.primordia.core.voyage.headquarters;

import java.util.List;
import java.util.Optional;

/**
 * What the people of a headquarters do there. A model only says where somebody stands; the place that is in and how many of
 * the same place come before give them their job, so no model has to say. Pure.
 */
public final class HqFolk {
    private HqFolk() {}

    /** How many things each kind's people have to say of their own, and how many the others' jobs have. */
    public static final int LINES = 6, JOB_LINES = 3;
    /** What a pilot asks for the way to one star. */
    public static final int CHART = 400;

    public enum Job {
        /** Keeps one of the kind's two shops ({@link HqShops}), in its Exchange. */
        SELLER,
        /** Sells the way to a star, by the ships. */
        PILOT,
        /** Works on the ships. */
        HAND,
        /** Waits on the leader, and knows what the leader thinks of a guest. */
        COURTIER,
        /** Works in the place only this kind has, or walks about. */
        LOCAL;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** What somebody does, and which of those with the same job in the same place they are, from 0. */
    public record Post(Job job, int which) {}

    /** The job at a spot of a plan, or empty where nobody of the kind's own people stands. */
    public static Optional<Post> at(HqPlan plan, int spot) {
        List<HqPlan.Spot> all = plan.spots();
        if (spot < 0 || spot >= all.size() || all.get(spot).use() != HqPlan.Use.PERSON) return Optional.empty();
        HqPlace in = place(plan, all.get(spot));
        int before = 0;
        boolean dock = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).use() != HqPlan.Use.PERSON) continue;
            HqPlace p = place(plan, all.get(i));
            dock |= p == HqPlace.DOCK;
            if (i < spot && p == in) before++;
        }
        if (in == HqPlace.EXCHANGE && before < HqShops.EACH) return Optional.of(new Post(Job.SELLER, before));
        if (in == HqPlace.DOCK || in == HqPlace.YARD) return Optional.of(before == 0 && (in == HqPlace.DOCK || !dock) ? new Post(Job.PILOT, 0) : new Post(Job.HAND, before));
        return Optional.of(new Post(in == HqPlace.SEAT ? Job.COURTIER : Job.LOCAL, before));
    }

    private static HqPlace place(HqPlan plan, HqPlan.Spot s) {
        return plan.placeAt(s.x(), s.y(), s.z()).orElse(null);
    }
}
