package dev.primordia.core.civ;

import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The tracker's lines toward the end of the Civilization stage: what is left to do for a union, and a last act that can be called (docs/guidance.md, "The end of the stage"). */
public final class EndingSteps {
    private EndingSteps() {}

    /**
     * A city that is neither the town's nor its ally yet.
     *
     * @param likes  it is Friendly or better
     * @param treaty its ruler has a treaty with the town
     */
    public record Left(String city, boolean likes, boolean treaty, double distance) {}

    /** The last act can be called now, and the fund pays for it. */
    public static Goal ready(String act) { return new Goal(act + " is ready: call the vote on the Towns page", 0, 0); }

    /** The next step toward a union: the city that needs least, and the nearest of those. */
    public static Optional<Goal> ally(List<Left> left) {
        return left.stream().min(Comparator.<Left>comparingInt(l -> l.likes ? 0 : l.treaty ? 1 : 2).thenComparingDouble(l -> l.distance)).map(l -> new Goal(
                l.likes ? "Offer the ruler of " + l.city + " a treaty: they like your town"
                        : l.treaty ? "Help " + l.city + " until it is Friendly: its ruler has a treaty with you"
                        : "Help " + l.city + " until it is Friendly, then offer a treaty", 0, 0));
    }
}
