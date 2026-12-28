package dev.primordia.core.civ.clan;

import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Families of lords (docs/clans.md): who keeps riding for their side once their city is gone, and who is given one. As in Bannerlord a lord
 * outlives the loss of their city. How many of them a side feeds is ours. Pure.
 */
public final class ClanRules {
    private ClanRules() {}

    /** The most families without a city that one side feeds: in the Civilization stage, and in the conquest of the world. */
    public static final int STAGE = 2, CONQUEST = 3;

    /**
     * Whether a lord whose city was taken goes on for their side. If not they bend the knee and lead the city for the victors.
     *
     * @param left    how many cities their side has without this one
     * @param without the families of their side that have none already
     */
    public static boolean goesOn(int left, int without, boolean conquest) {
        return left > 0 && without < (conquest ? CONQUEST : STAGE);
    }

    /** Which of a side's families without a city gets this one: the one it was taken from, else the greatest, and of two the one that has waited longer. */
    public static Optional<Clan> gets(Collection<Clan> waiting, UUID city) {
        return waiting.stream().min(Comparator.comparing((Clan c) -> c.lost().filter(city::equals).isEmpty()).thenComparing(Comparator.comparingInt(Clan::level).reversed())
                .thenComparingLong(Clan::since).thenComparing(Clan::id));
    }

    /** The side that takes in a family whose own is gone: the one with the fewest cities. */
    public static Optional<UUID> takesIn(Map<UUID, Integer> cities) {
        return cities.entrySet().stream().filter(e -> e.getValue() > 0).min(Map.Entry.<UUID, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey);
    }
}
