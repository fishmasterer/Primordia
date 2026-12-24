package dev.primordia.core.progress;

import java.util.List;

/**
 * Sea parts a fishing line can bring up (second vanilla audit, finding 6): an evolved player who lands a catch now and
 * then finds a Genetic Sample of a sea part they lack. The parts keep their own routes; this is one more way in.
 */
public final class FishingParts {
    private FishingParts() {}

    /** Chance per catch (balance guard: 3%, only for parts the player lacks). */
    public static final double CHANCE = 0.03;

    /** The sea parts fishing can teach. */
    public static final List<String> PARTS = List.of("primordia:fin_side", "primordia:fin_tail", "primordia:fin_dorsal",
            "primordia:fin_jet", "primordia:mouth_filter", "primordia:tail_fins", "primordia:ink_sac");

    /** The part to give, or null: on a roll under {@link #CHANCE}, one of {@code missing} chosen by {@code pick}. */
    public static String pick(List<String> missing, double roll, int pick) {
        return MobParts.pick(missing, roll, pick, CHANCE);
    }
}
