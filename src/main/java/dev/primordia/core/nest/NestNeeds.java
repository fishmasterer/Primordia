package dev.primordia.core.nest;

import java.util.Optional;

/**
 * A Nest's three needs (Nest system design, step 5): Food, Beds and Safety. When all are met at dawn the Nest is
 * Thriving that day and its residents work a quarter faster. Falling short costs only that: nothing decays.
 */
public final class NestNeeds {
    private NestNeeds() {}

    /** How much faster residents work while the Nest is Thriving. */
    public static final double THRIVING_SPEED = 1.25;

    public enum Need { FOOD, BEDS, SAFETY }

    /**
     * How a Nest stands. {@code guards} is its Guards' work pips together, so one good Guard counts for more than a poor
     * one; {@code raiders} is how many the raid it can draw would bring, 0 for a Nest no raid comes to.
     */
    public record Look(int residents, int working, int food, int beds, int guards, int raiders) {
        /** Food points one day of meals takes. */
        public int meals() { return working * NestWork.MEAL; }

        /** Whole days of meals in store; with nobody working, as many as one worker would have. */
        public int days() { return food / Math.max(NestWork.MEAL, meals()); }

        public int have(Need n) {
            return switch (n) {
                case FOOD -> food;
                case BEDS -> beds;
                case SAFETY -> guards;
            };
        }

        public int wants(Need n) {
            return switch (n) {
                case FOOD -> meals();
                case BEDS -> residents;
                case SAFETY -> raiders;
            };
        }

        public boolean met(Need n) { return have(n) >= wants(n); }

        /** The first need that falls short. */
        public Optional<Need> shortOf() {
            for (Need n : Need.values()) if (!met(n)) return Optional.of(n);
            return Optional.empty();
        }

        /** All three met, with somebody living here to enjoy it. */
        public boolean thrives() { return residents > 0 && shortOf().isEmpty(); }
    }

    public static double speed(boolean thriving) {
        return thriving ? THRIVING_SPEED : 1;
    }
}
