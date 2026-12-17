package dev.primordia.core;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.remains.Keepsakes;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.core.remains.RemainsRules.Rank;

import java.util.List;
import java.util.Random;

/**
 * A rough model of creature loot per hour (Keepsakes and vanilla items) for the two routes of {@link DnaPerHourSim}:
 * the hunter and the befriender. It checks the risk named in the loot design, "hunting pulls ahead of befriending".
 *
 * <p>The play pattern is an assumption, not measured. Hunter: {@link DnaPerHourSim#HUNTER}'s 30 wild kills an hour,
 * a share of them clean, half an alpha an hour. Befriender: {@link DnaPerHourSim#PACIFIST}'s 20 impresses an hour, a
 * full pack within the first hour, every species it works on allied after {@link CreatureGoals#ALLY_AT} impresses,
 * and up to {@link #NESTS_VISITED_PER_HOUR} of their nests visited an hour. Three in-game days pass per hour.
 */
public final class LootPerHourSim {
    private LootPerHourSim() {}

    static final int DAYS_PER_HOUR = 3;
    /** Share of a hunter's kills that are clean (last hit on a soft side or while staggered). */
    static final double CLEAN_SHARE = 0.35;
    static final double ALPHAS_PER_HOUR = 0.5;
    static final int NESTS_VISITED_PER_HOUR = 3;
    static final int RUNS = 200;

    /** Per hour: Keepsakes, vanilla items. */
    public record Hour(double keepsakes, double items) {}

    /** Average vanilla items from one take, over a mix of parts. */
    static double itemsPerTake(List<PartDefinition> mix, Random rng) {
        int n = 0;
        for (int i = 0; i < RUNS; i++)
            for (PartDefinition d : mix) for (var drop : RemainsRules.drops(d, false, rng)) n += drop.count();
        return n / (double) (RUNS * mix.size());
    }

    static double itemsPerGiven(List<PartDefinition> mix, Random rng) {
        int n = 0;
        for (int i = 0; i < RUNS; i++)
            for (PartDefinition d : mix) for (var drop : Keepsakes.givenDrops(d, rng)) n += drop.count();
        return n / (double) (RUNS * mix.size());
    }

    public static Hour hunter(List<PartDefinition> mix, int hour) {
        int kills = DnaPerHourSim.HUNTER.wildKills();
        double clean = kills * CLEAN_SHARE;
        double takes = clean * RemainsRules.takes(Rank.ORDINARY, true) + (kills - clean) * RemainsRules.takes(Rank.ORDINARY, false)
                + ALPHAS_PER_HOUR * (RemainsRules.takes(Rank.ALPHA, false) - RemainsRules.takes(Rank.ORDINARY, false));
        double keepsakes = clean * RemainsRules.takes(Rank.ORDINARY, true) + ALPHAS_PER_HOUR * RemainsRules.takes(Rank.ALPHA, false);
        return new Hour(keepsakes, takes * itemsPerTake(mix, new Random(hour)));
    }

    public static Hour befriender(List<PartDefinition> mix, int hour) {
        int impresses = DnaPerHourSim.PACIFIST.impresses();
        double sheds = impresses * Keepsakes.IMPRESS_SHED_CHANCE;
        double joins = hour == 0 ? CompanionRules.MAX_PACK : 0;
        // The pack fills over the first hour, so it moults about half as often then.
        double moults = CompanionRules.MAX_PACK * DAYS_PER_HOUR / (double) Keepsakes.MOULT_DAYS * (hour == 0 ? 0.5 : 1);
        int allied = impresses / CreatureGoals.ALLY_AT * hour;
        double gifts = Math.min(NESTS_VISITED_PER_HOUR, allied) * DAYS_PER_HOUR / (double) Keepsakes.GIFT_DAYS;
        double given = sheds + joins + moults + gifts;
        return new Hour(given, given * itemsPerGiven(mix, new Random(hour)));
    }

    public static String table(List<PartDefinition> mix, int hours) {
        StringBuilder sb = new StringBuilder("hour  hunter keepsakes/items  befriender keepsakes/items\n");
        for (int h = 0; h < hours; h++) {
            Hour a = hunter(mix, h), b = befriender(mix, h);
            sb.append(String.format("%4d  %8.1f / %5.1f      %8.1f / %5.1f%n", h + 1, a.keepsakes(), a.items(), b.keepsakes(), b.items()));
        }
        return sb.toString();
    }
}
