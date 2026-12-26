package dev.primordia.core.civ;

import java.util.List;
import java.util.Optional;

/**
 * Ending the Civilization stage by alliance, as in Spore: a town of at least {@link #CITIES} cities whose every neighbour left
 * is an ally is offered a union by them. If its leader accepts, the allied cities join it and the stage is over, with no
 * banner to win from them and no Unity Spire to build. The Spire's own ending ({@link SpireRules}) stays.
 */
public final class UnionRules {
    private UnionRules() {}

    /** Cities the town needs, itself counted (Spore's). */
    public static final int CITIES = 4;

    /** Whether a city under treaty likes the town enough to join it: Friendly at least. */
    public static boolean likes(int relation) {
        return relation >= dev.primordia.core.social.Reputation.Band.FRIENDLY.floor();
    }

    /** How a city on the Atlas stands: the town's, allied to it (or held by an allied town), held by a town that isn't, or none of these. */
    public enum Stand { OWN, ALLIED, TAKEN, OUT }

    /**
     * @param cities the cities the town has, itself counted
     * @param allied how many are allied to it
     * @param taken  how many another town holds that is no ally
     * @param out    how many are neither won nor allied
     */
    public record Count(int cities, int allied, int taken, int out) {
        /** Cities other towns took are excused, no more of them than the town has won, as on the Spire. */
        public boolean ready() {
            return cities >= CITIES && allied > 0 && out == 0 && taken <= cities - 1;
        }
    }

    /** @param charters cities of the town's own founding, which are on no Atlas */
    public static Count count(List<Stand> atlas, int charters) {
        int own = 0, allied = 0, taken = 0, out = 0;
        for (Stand s : atlas)
            switch (s) {
                case OWN -> own++;
                case ALLIED -> allied++;
                case TAKEN -> taken++;
                case OUT -> out++;
            }
        return new Count(1 + own + charters, allied, taken, out);
    }

    /** Why the union can't be made, in this order. */
    public enum Refusal { NOT_LEADER, OVER, FEW_CITIES, NOT_ALL }

    public static Optional<Refusal> refusal(boolean leader, boolean raised, Count c) {
        if (raised) return Optional.of(Refusal.OVER);
        if (c.cities() < CITIES) return Optional.of(Refusal.FEW_CITIES);
        if (!c.ready()) return Optional.of(Refusal.NOT_ALL);
        return leader ? Optional.empty() : Optional.of(Refusal.NOT_LEADER);
    }
}
