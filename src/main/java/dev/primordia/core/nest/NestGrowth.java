package dev.primordia.core.nest;

import java.util.List;

/**
 * What must be done before a Nest can grow a level, beside the level's cost in {@link NestLevels}: mostly its owner's own
 * deeds out in the world as a creature, with at most one goal at home a level. A Nest keeps the level it has; goals only
 * stand before the next one, and what was done earlier counts.
 */
public final class NestGrowth {
    private NestGrowth() {}

    /** Nights a Guard keeps watch that count as much as holding off a raid. */
    public static final int GUARD_NIGHTS = 5;
    /** Pips in one role that make a creature worth going out for. */
    public static final int BORN_TO_IT = 3;

    /**
     * What the owner has done, anywhere.
     *
     * @param friends    creatures befriended, and {@code kinds} of how many species
     * @param met        species met
     * @param alphas     alphas, giants and apexes beaten or calmed
     * @param migrations migrations finished
     * @param nests      Nests they have now
     * @param fossils    Fossils dug
     * @param born       whether they befriended a creature with {@link #BORN_TO_IT} pips in a role
     */
    public record Deeds(int friends, int kinds, int met, int alphas, int migrations, int nests, int fossils, boolean born) {}

    /** What this Nest has now and has seen. */
    public record Home(NestNeeds.Look now, int raidsHeld, int guardNights, int hatched, int leads) {}

    /** One goal: its text is {@code primordia.ui.nest.goal.<key>}. */
    public record Goal(String key, int have, int need) {
        public boolean met() { return have >= need; }
    }

    /** The goals before {@code level}; none for level 1 or past the highest. */
    public static List<Goal> goals(int level, Deeds d, Home h) {
        return switch (level) {
            case 2 -> List.of(new Goal("befriend", d.friends, 2), new Goal("meet", d.met, 3));
            case 3 -> List.of(new Goal("kinds", d.kinds, 2), new Goal("alpha", d.alphas, 1), new Goal("beds", h.now.beds(), Math.max(1, h.now.residents())));
            case 4 -> List.of(new Goal("migrate", d.nests >= 2 ? 1 : d.migrations, 1), new Goal("fossils", d.fossils, 3),
                    new Goal("guard", h.raidsHeld > 0 ? GUARD_NIGHTS : h.guardNights, GUARD_NIGHTS));
            case 5 -> List.of(new Goal("lead", h.leads, 1), new Goal("born", d.born ? 1 : 0, 1), new Goal("hatch", h.hatched, 1));
            default -> List.of();
        };
    }

    public static boolean met(int level, Deeds d, Home h) {
        return goals(level, d, h).stream().allMatch(Goal::met);
    }
}
