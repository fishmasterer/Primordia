package dev.primordia.core.voyage;

import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.lineage.Path;

import java.util.Optional;

/**
 * What empires make of how a town wins: what the others remember of a star taken by force, and what an empire makes
 * of how the town won Civilization, when they first meet (space-remaster stars.md, sections 2 and 4). How much each
 * temperament feels is in {@code empire_deeds}; this is which memory, and how large. Pure.
 */
public final class StarMemory {
    private StarMemory() {}

    /** What an ally of the loser's feels, whatever its temperament. */
    public static final double ALLY_OF_LOSER = -12;
    /** How much of it is left if the town stopped or spared more ships over that star than it sank. */
    public static final double MERCY = 0.5;

    /**
     * How large {@code took_their_star} is for one empire, against its own row: 1, or as much as makes it
     * {@link #ALLY_OF_LOSER} for an ally of the loser. Mercy halves a grudge, and leaves a warlike empire's praise alone.
     */
    public static double heard(DeedTuning row, boolean allyOfLoser, boolean mercy) {
        double one = row.worth(1);
        if (one == 0) return allyOfLoser ? 0 : 1; // a row that feels nothing has nothing to scale
        double worth = allyOfLoser ? ALLY_OF_LOSER : one;
        return (worth < 0 && mercy ? worth * MERCY : worth) / one;
    }

    /** What a ship over a contested star does to the town's name for mercy: stopping or sparing one is 1, sinking one -1. */
    public static final int SPARED = 1, SUNK = -1;

    /** The memory an empire starts with, by how the town won Civilization; empty if no way stands out. */
    public static Optional<String> firstMeeting(Path civilization, boolean union) {
        if (union) return Optional.of(EmpireDeeds.WON_UNION);
        return switch (civilization) {
            case AGGRESSIVE -> Optional.of(EmpireDeeds.WON_FORCE);
            case PEACEFUL -> Optional.of(EmpireDeeds.WON_INFLUENCE);
            case MIDDLE -> Optional.of(EmpireDeeds.WON_TRADE);
            case NONE -> Optional.empty();
        };
    }
}
