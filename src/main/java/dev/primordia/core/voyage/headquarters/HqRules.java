package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.faction.Stance;

/** Which of a headquarters' places are open to a town, by its Standing with the empire (docs/headquarters.md). */
public final class HqRules {
    private HqRules() {}

    /** The lowest Standing there is. */
    private static final int ANY = -100;
    /** Standing from which the leader receives a town, and the Yard and Envoys' Row are open to it. */
    public static final int RECEIVED = 0;
    /** Standing from which the place only this kind has is open. */
    public static final int OWN = 40;

    /** The Standing a place opens at. */
    public static int opens(HqPlace place) {
        return switch (place) {
            case DOCK, EXCHANGE -> ANY;
            case SEAT, YARD, ROW -> RECEIVED;
            case OWN -> OWN;
        };
    }

    /** Whether a place is open: at war none is, and to an ally every one. */
    public static boolean open(HqPlace place, int standing, Stance stance) {
        return stance == Stance.ALLIED || stance != Stance.WAR && standing >= opens(place);
    }
}
