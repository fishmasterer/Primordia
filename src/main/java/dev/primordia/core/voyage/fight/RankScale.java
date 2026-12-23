package dev.primordia.core.voyage.fight;

import dev.primordia.core.voyage.Ranks;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What grows with rank, as in Spore, which reads nearly every number of its space fights from a table by the player's
 * level: how many ships raid, how tough every ship is, how much a ship drops, and what a raid nobody met takes. Counts
 * are drawn between a low and a high number for the level. Pure.
 *
 * <p>Spore has one player. Here the rank is the highest among the town's members who are there, so a captain can't
 * bring a beginner along to fight at a beginner's level. A stranger's rank never counts. Spore keeps its tables in data
 * files we have not seen, so the numbers are ours.
 */
public final class RankScale {
    private RankScale() {}

    private static int rank(int rank) {
        return Math.max(1, Math.min(Ranks.MAX, rank));
    }

    /** The strength step ships are met at, 0 at rank 1 to {@link DropRules#MAX_STEP} at rank 10: their hull, shield and strongbox. */
    public static int step(int rank) {
        return (int) Math.round((rank(rank) - 1) * DropRules.MAX_STEP / (double) (Ranks.MAX - 1));
    }

    /** The fewest and the most fighters in a raid on a colony. */
    public static int[] fighters(int rank) {
        int r = rank(rank);
        return new int[]{1 + r / 4, 2 + r / 5};
    }

    /** The fewest and the most bombers. */
    public static int[] bombers(int rank) {
        int r = rank(rank);
        return new int[]{r / 5, (r + 1) / 4 + (r == Ranks.MAX ? 1 : 0)};
    }

    /** The ships of a raid on a colony: fighters, one raider for the spice, and bombers. Never more than {@link FleetRules#MOST_SHIPS}. */
    public static List<ShipKind> colonyRaid(int rank, Random r) {
        List<ShipKind> out = new ArrayList<>();
        for (int i = drawn(fighters(rank), r); i > 0; i--) out.add(ShipKind.FIGHTER);
        out.add(ShipKind.RAIDER);
        for (int i = drawn(bombers(rank), r); i > 0; i--) out.add(ShipKind.BOMBER);
        return out;
    }

    private static int drawn(int[] range, Random r) {
        return range[0] + r.nextInt(range[1] - range[0] + 1);
    }

    /** How many ships of its own circle an empire's planet: two to four. */
    public static int ownShips(int rank) {
        return 2 + (rank(rank) - 1) / 4;
    }

    /** The most Corsairs that find a lone pilot, before more pilots bring more: one, and two from rank 3. */
    public static int pack(int rank) {
        return rank(rank) < 3 ? 1 : 2;
    }

    /** The share of a colony's stored spice that a raid nobody met can take: an eighth at rank 1, a quarter at the top. */
    public static double taken(int rank) {
        return 0.125 + 0.125 * (rank(rank) - 1) / (Ranks.MAX - 1);
    }
}
