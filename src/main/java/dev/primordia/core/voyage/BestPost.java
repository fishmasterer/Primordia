package dev.primordia.core.voyage;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Which Trade Post pays best today for the spice a pilot has, among the prices they already know. The galaxy map marks it
 * (docs/galaxy-map.md). Pure.
 */
public final class BestPost {
    private BestPost() {}

    /** What a post pays for a lot of a spice today. */
    public record Price(String post, Spice spice, int pays) {}

    /**
     * The post to fly to.
     *
     * @param post  where
     * @param spice what earns most there of all that is held
     * @param pays  what a lot of it brings
     * @param worth what everything held would bring there at today's prices, before selling lowers them
     */
    public record Pick(String post, Spice spice, int pays, int worth) {}

    /**
     * @param lots  whole lots held of each spice
     * @param known the prices the pilot could know; for the same worth the earlier one is kept
     */
    public static Optional<Pick> of(Map<Spice, Integer> lots, List<Price> known) {
        Pick best = null;
        for (String post : known.stream().map(Price::post).distinct().toList()) {
            int worth = 0, most = 0, pays = 0;
            Spice spice = null;
            for (Price p : known) {
                int sum = p.post().equals(post) ? Math.max(0, p.pays()) * Math.max(0, lots.getOrDefault(p.spice(), 0)) : 0;
                worth += sum;
                if (sum > most) {
                    most = sum;
                    spice = p.spice();
                    pays = p.pays();
                }
            }
            if (spice != null && (best == null || worth > best.worth())) best = new Pick(post, spice, pays, worth);
        }
        return Optional.ofNullable(best);
    }
}
