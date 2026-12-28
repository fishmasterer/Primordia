package dev.primordia.core.voyage;

import java.util.List;
import java.util.Optional;

/**
 * Voyage's badges (Galaxy phase 8): each counts one kind of deed, in three tiers. A tier pays DNA once and is worth
 * its number in points toward the {@link Ranks}. The ids are {@code api.event.DeedEvent}'s and are saved. Pure.
 */
public final class Badges {
    private Badges() {}

    /**
     * One badge.
     *
     * @param distinct counts different subjects (stars, planets), each once; otherwise it adds up amounts
     * @param tiers    how many each tier needs
     */
    public record Badge(String id, boolean distinct, List<Integer> tiers) {
        /** The tier a count reaches, 0 to 3. */
        public int tier(int count) {
            int t = 0;
            for (int need : tiers) if (count >= need) t++;
            return t;
        }

        /** What the next tier needs, or the last one's once all are earned. */
        public int next(int count) {
            return tiers.get(Math.min(tier(count), tiers.size() - 1));
        }

        /** Nothing past this is counted. */
        public int top() { return tiers.get(tiers.size() - 1); }
    }

    public static final int TIERS = 3;

    public static final List<Badge> ALL = List.of(
            // Finding
            once("star_charted", 5, 25, 100),
            once("first_chart", 3, 15, 60),
            once("planet_landed", 3, 10, 40),
            once("black_hole", 1, 4, 12),
            // Life
            once("species_surveyed", 5, 25, 100),
            once("planet_surveyed", 1, 5, 20),
            once("apex_dealt", 1, 4, 7),
            once("waymark_taken", 1, 3, 5),
            sum("creature_lifted", 5, 25, 100),
            sum("creature_settled", 3, 15, 50),
            once("species_studied", 3, 10, 30), // at a ship's Lab bench
            once("sanctuary_species", 5, 10, 20), // Sanctuary.MILESTONES
            // Worlds
            once("colony_founded", 1, 4, 12),
            once("world_raised", 2, 8, 24),
            once("world_living", 1, 3, 10),
            // Trade
            sum("spice_sold", 10, 100, 500),
            once("trade_post", 2, 5, 12),
            sum("job_done", 3, 15, 50),
            // Empires
            once("empire_met", 2, 8, 20),
            sum("gift_given", 5, 25, 100),
            once("alliance", 1, 3, 8),
            sum("peace_made", 1, 3, 8),
            once("people_won", 1, 3, 8),
            once("people_raised", 1, 2, 4),
            once("cities_won", 1, 3, 8),
            once("city_peace", 1, 3, 8),
            // Battle
            sum("war_party_beaten", 1, 5, 20),
            sum("gloam_beaten", 1, 5, 15),
            sum("corsair_beaten", 1, 10, 40),
            sum("hulk_claimed", 1, 3, 10),
            sum("hulk_stripped", 1, 6, 20),
            // Relics
            once("relic_set", 1, 4, 10),
            // Adventures
            once("adventure_done", 1, 4, 10),
            // The hidden home: one world to a galaxy, so a badge of its first tier only
            once("hidden_home", 1, 2, 3),
            // Every badge you hold at least one tier of
            once("all_round", 6, 12, 20));

    /** The one badge counted from the others. */
    public static final String ALL_ROUND = "all_round";

    private static Badge once(String id, int a, int b, int c) { return new Badge(id, true, List.of(a, b, c)); }

    private static Badge sum(String id, int a, int b, int c) { return new Badge(id, false, List.of(a, b, c)); }

    public static Optional<Badge> get(String id) {
        for (Badge b : ALL) if (b.id().equals(id)) return Optional.of(b);
        return Optional.empty();
    }

    /** DNA for reaching a tier, once. */
    public static int dna(int tier) {
        return switch (tier) {
            case 1 -> 20;
            case 2 -> 40;
            case 3 -> 80;
            default -> 0;
        };
    }

    /** Points for holding a badge at this tier: each tier is worth its number, so 1, 3 and 6. */
    public static int points(int tier) {
        return tier * (tier + 1) / 2;
    }
}
