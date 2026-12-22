package dev.primordia.core.voyage.ship;

import java.util.Collection;
import java.util.Locale;
import java.util.Optional;

/**
 * The First ship guide in the Shipyard: the steps that teach the builder, each done by doing it. In a Starfield player's
 * order: what for, module, place, check, numbers, colour, confirm. Its words are in the lang file, {@code voyage.first.<step>}.
 */
public final class FirstShip {
    private FirstShip() {}

    public enum Step {
        /** Pick Faster under "What do you want?". */
        GOAL,
        /** Take a module from the list. */
        TAKE,
        /** Join it to the ship. */
        SNAP,
        /** Take off what the ship can't do without, to see the flight check object. */
        BREAK,
        /** Put it right with the button beside the line. */
        FIX,
        /** Point at a number to see what makes it. */
        NUMBER,
        /** Paint it. */
        PAINT,
        /** A landing deck big enough for the ship's class. Done already where there is one. */
        DECK,
        /** Press Build. */
        BUILD;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Step> byId(String id) {
            for (Step s : values()) if (s.id().equals(id)) return Optional.of(s);
            return Optional.empty();
        }
    }

    /**
     * What the Shipyard can see of the player's work.
     *
     * @param goal     something is picked under "What do you want?"
     * @param carrying a module is in the hand
     * @param added    the ship has a module more than when the step began
     * @param broken   the flight check has an error about the ship
     * @param number   a number is being pointed at
     * @param painted  its colours aren't what they were, and the paint is put away
     * @param deck     the landing deck is ready for its class
     * @param built    Build was pressed
     */
    public record Sight(boolean goal, boolean carrying, boolean added, boolean broken, boolean number, boolean painted, boolean deck, boolean built) {}

    /** The step to do next, or empty once all are done. */
    public static Optional<Step> next(Collection<String> done) {
        for (Step s : Step.values()) if (!done.contains(s.id())) return Optional.of(s);
        return Optional.empty();
    }

    public static boolean done(Step step, Sight s) {
        return switch (step) {
            case GOAL -> s.goal;
            case TAKE -> s.carrying || s.added;
            case SNAP -> s.added;
            case BREAK -> s.broken;
            case FIX -> !s.broken;
            case NUMBER -> s.number;
            case PAINT -> s.painted;
            case DECK -> s.deck;
            case BUILD -> s.built;
        };
    }

    /** The step whose words are shown: a module let go before it was placed has to be taken again. */
    public static Step shown(Step step, Sight s) {
        if (step == Step.SNAP && !s.carrying) return s.goal ? Step.TAKE : Step.GOAL;
        return step == Step.TAKE && !s.goal ? Step.GOAL : step;
    }
}
