package dev.primordia.core.nest;

import java.util.List;

/**
 * What a Nest must have done before it can grow a level (Nest system design, step 5), beside the level's cost in
 * {@link NestLevels}. Each goal is something the level before made possible. A Nest keeps the level it has; goals only
 * stand before the next one, and what it did earlier counts.
 */
public final class NestGrowth {
    private NestGrowth() {}

    /** Nights a Guard keeps watch that count as much as holding off a raid. */
    public static final int GUARD_NIGHTS = 5;

    /** What a Nest has now and has done so far. {@code nests} is how many Nests its owner has. */
    public record So(NestNeeds.Look now, int built, int thrived, int raidsHeld, int guardNights, int nests, int hatched, int leads) {}

    /** One goal: its text is {@code primordia.ui.nest.goal.<key>}. */
    public record Goal(String key, int have, int need) {
        public boolean met() { return have >= need; }
    }

    /** The goals before {@code level}; none for level 1 or past the highest. */
    public static List<Goal> goals(int level, So so) {
        return switch (level) {
            case 2 -> List.of(new Goal("settle", so.now.residents(), 2), new Goal("food_day", so.now.days(), 1));
            case 3 -> List.of(new Goal("settle", so.now.residents(), 3), new Goal("food_days", so.now.days(), 2), new Goal("beds", so.now.beds(), 3));
            case 4 -> List.of(new Goal("build", so.built, 1), new Goal("thrive", so.thrived, 3),
                    new Goal("guard", so.raidsHeld > 0 ? GUARD_NIGHTS : so.guardNights, GUARD_NIGHTS));
            case 5 -> List.of(new Goal("nests", so.nests, 2), new Goal("lead", so.leads, 1), new Goal("hatch", so.hatched, 1));
            default -> List.of();
        };
    }

    public static boolean met(int level, So so) {
        return goals(level, so).stream().allMatch(Goal::met);
    }
}
