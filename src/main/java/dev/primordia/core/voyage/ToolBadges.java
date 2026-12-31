package dev.primordia.core.voyage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * The ship tools a badge opens rather than a rank, as Spore's badges do. Each names two badges, and either is enough.
 * Our badges aren't Spore's, so each of Spore's is answered by ours for the same deeds (docs/planet-tools.md has the
 * list), and its five levels by our three tiers: 1 and 2 by the first, 3 and 4 by the second, 5 by the third.
 */
public final class ToolBadges {
    private ToolBadges() {}

    /** What a tool opened by badges asks for in place of a rank: this and its id ({@link ShipPart#unlock}). */
    public static final String UNLOCK = "badge:";

    /** A badge at a tier, and what players call it. */
    public record Need(String badge, String title, int tier) {}

    private static final Need DIPLOMAT_1 = new Need("alliance", "Common cause", 1), DIPLOMAT_2 = new Need("alliance", "Common cause", 2), DIPLOMAT_3 = new Need("alliance", "Common cause", 3),
            ECONOMIST_1 = new Need("spice_sold", "Spice runner", 1), ECONOMIST_2 = new Need("spice_sold", "Spice runner", 2), ECONOMIST_3 = new Need("spice_sold", "Spice runner", 3);

    /** Every tool opened by badges, and the badges that open it. */
    public static final Map<String, List<Need>> NEEDS;

    static {
        Map<String, List<Need>> m = new LinkedHashMap<>();
        // Spore: Diplomat or Economist 2, 3 and 4, each after the last; three tiers in a row keep that order.
        m.put("small_cheer_ray", List.of(DIPLOMAT_1, ECONOMIST_1));
        m.put("cheer_ray", List.of(DIPLOMAT_2, ECONOMIST_2));
        m.put("grand_cheer_ray", List.of(DIPLOMAT_3, ECONOMIST_3));
        // Missionista 2 or Traveler 2.
        m.put("fireworks", List.of(new Need("job_done", "Hired hand", 1), new Need("star_charted", "Stargazer", 1)));
        // Zoologist 1 or Traveler 1.
        m.put("crop_circler", List.of(new Need("species_surveyed", "Naturalist", 1), new Need("star_charted", "Stargazer", 1)));
        // Brain Surgeon or Cleaner 1 and 3.
        m.put("mind_wipe", List.of(new Need("people_raised", "Maker of peoples", 1), new Need("creature_lifted", "Beam me up", 1)));
        m.put("world_wipe", List.of(new Need("people_raised", "Maker of peoples", 2), new Need("creature_lifted", "Beam me up", 2)));
        // Zoologist 4 or Eco Hero 4.
        m.put("enlarger", List.of(new Need("species_surveyed", "Naturalist", 2), new Need("world_raised", "Groundbreaker", 2)));
        // Cleaner 3 or Missionista 4.
        m.put("species_ender", List.of(new Need("creature_lifted", "Beam me up", 2), new Need("job_done", "Hired hand", 2)));
        // Creature Tweaker and Creature Creator: Traveler 2 or Cleaner 3.
        m.put("species_shaper", List.of(new Need("star_charted", "Stargazer", 1), new Need("creature_lifted", "Beam me up", 2)));
        m.put("species_maker", List.of(new Need("star_charted", "Stargazer", 1), new Need("creature_lifted", "Beam me up", 2)));
        // Planet Buster: Conqueror 5 or Colonist 5.
        m.put("world_breaker", List.of(new Need("war_party_beaten", "Stood your ground", 3), new Need("colony_founded", "Founder", 3)));
        // Not a ship tool, but opened the same way: an Embassy. Spore asked for Diplomat 5 or Traveler 5; here the first
        // alliance is enough, since a star an ally lives at counts as the town's only while an embassy stands with it.
        m.put("embassy", List.of(DIPLOMAT_1, new Need("star_charted", "Stargazer", 3)));
        NEEDS = java.util.Collections.unmodifiableMap(m);
    }

    /** Whether someone whose badges stand at these tiers may fit a tool. One that no badge opens is not for this to say. */
    public static boolean open(String tool, ToIntFunction<String> tier) {
        return NEEDS.getOrDefault(tool, List.of()).stream().anyMatch(n -> tier.applyAsInt(n.badge()) >= n.tier());
    }

    /** One line on how a tool is opened. */
    public static String how(String tool) {
        StringBuilder out = new StringBuilder("Opens with the badge ");
        List<Need> needs = NEEDS.getOrDefault(tool, List.of());
        for (int i = 0; i < needs.size(); i++) out.append(i == 0 ? "" : " or ").append(needs.get(i).title()).append(", tier ").append(needs.get(i).tier());
        return out.append('.').toString();
    }
}
