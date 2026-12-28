package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.rival.RivalTrait;

import java.util.List;
import java.util.UUID;

/**
 * Leaders who fall in battle and who follows them (docs/leaders.md), after Bannerlord's sums as far as we have what they ask for.
 * Nobody dies of age. None of the numbers is playtested.
 */
public final class LeaderRules {
    private LeaderRules() {}

    /** A leader who goes down dies one time in this many, before what keeps them safe. A common troop has no such number: this is why leaders seldom die. */
    public static final double DIES = 51;
    /** A beaten leader in hiding is back with this chance each dawn. */
    public static final double BACK = 0.3;
    /** How often the one who follows is of the fallen leader's family. Ours: theirs goes by points that kin nearly always win. */
    public static final double FAMILY = 0.75;
    /** The share of what towns thought of the fallen leader's city that the heir keeps, good and bad. */
    public static final double CARRIES = 0.7;

    /** How strong a leader is themselves, whatever their troops are: a lord as a Champion, a ruler as the best there are. */
    public static dev.primordia.core.civ.war.Squad.Rank rank(boolean ruler) {
        return ruler ? dev.primordia.core.civ.war.Squad.Rank.PARAGON : dev.primordia.core.civ.war.Squad.Rank.CHAMPION;
    }

    /** What a leader's look varies by when nothing was saved for them yet: from their city's id, as before there were leaders. */
    public static long firstSeed(UUID city) {
        return city.getMostSignificantBits() ^ city.getLeastSignificantBits();
    }

    /**
     * Whether a leader goes down in a fight nobody sees. One whose party is broken does. Otherwise by the share of their own who
     * fell, squared (half fell: 1 in 4): theirs counts health lost blow by blow, which ours don't have, so light fights seldom do it.
     */
    public static boolean down(int had, int left, boolean broken, double luck) {
        double fell = had > 0 ? (had - left) / (double) had : 0;
        return broken || luck < fell * fell;
    }

    /** What keeps a leader who went down alive: 1, and more for a greater city, which stands for their level and armour. */
    public static double safety(int cityLevel) {
        return 1 + 0.1 * Math.max(0, cityLevel);
    }

    /** The chance that a leader who went down dies of it: 1.3 in 100 for a great city's, 1.8 for a village's. */
    public static double dies(int cityLevel) {
        return 1 / (DIES * safety(cityLevel));
    }

    /** What a town thinks of a city once its leader has fallen and another leads it: {@link #CARRIES} of it, towards 0. */
    public static int carried(int relation) {
        return (int) Math.round(relation * CARRIES);
    }

    /**
     * Who follows. Of the family three times in four: such an heir keeps the temperament and, by {@code parentSeed}, something of
     * the look. Anyone else brings a temperament of their own, never a hermit's.
     *
     * @param family 0 to 1, by chance: under {@link #FAMILY} the heir is kin
     * @param temper 0 to 1, by chance: which temperament one who isn't kin brings
     */
    public static Leader heir(Leader fallen, UUID id, String name, long lookSeed, long day, double family, double temper) {
        boolean kin = family < FAMILY;
        RivalTrait trait = fallen.trait();
        if (!kin) {
            List<RivalTrait> others = java.util.Arrays.stream(RivalTrait.values()).filter(t -> t != fallen.trait() && t != RivalTrait.HERMIT).toList();
            trait = others.get(Math.min(others.size() - 1, (int) (temper * others.size())));
        }
        return new Leader(id, fallen.city(), name, lookSeed == 0 ? 1 : lookSeed, kin ? (fallen.lookSeed() == 0 ? 1 : fallen.lookSeed()) : 0, trait, day, false);
    }
}
