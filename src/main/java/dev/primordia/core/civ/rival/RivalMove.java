package dev.primordia.core.civ.rival;

import java.util.UUID;

/**
 * One move of a rival nation against a player's side: chosen days ahead, so that it can be seen coming, and carried out at the dawn it lands
 * ({@code docs/rivals-act.md}, "The next move"). Days are the town's own online days. Immutable.
 *
 * @param id     its own, the same for as long as it lasts
 * @param from   the city it sets out from
 * @param town   the side it is against
 * @param target the city it is for, or the town itself
 * @param way    by which of the three ways
 * @param chosen the day it was chosen
 * @param lands  the day it is carried out
 */
public record RivalMove(UUID id, UUID from, UUID town, UUID target, Bar way, long chosen, long lands) {
    /** How far a move has come. */
    public enum Stage {
        /** It is chosen, and nobody is told who or where. */
        EYES,
        /** The town has been warned. */
        CHOSEN,
        /** Its party has set out. */
        ROAD,
        /** Its nation leads that number there. */
        LEADING,
        /** And has nearly filled it. */
        LAST_PUSH,
        /** Over: it was turned back. */
        BEATEN,
        /** Over: it came to nothing, or was called off. */
        DROPPED;

        public boolean over() {
            return this == BEATEN || this == DROPPED;
        }
    }

    /** Whether the target is the town itself, which nobody can take. */
    public boolean firstTown() {
        return target.equals(town);
    }
}
