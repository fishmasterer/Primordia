package dev.primordia.core.civ.war;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of squads, in a player's town and in a rival city alike: the {@code squads} section of {@code civ_tuning.json}.
 * Ranks, wages and garrisons follow Mount & Blade II: Bannerlord; every number is ours and a starting point.
 *
 * @param size            members of a full squad
 * @param levyStrength    how strong a Levy is, a Guard being 1
 * @param veteranStrength a Veteran's strength
 * @param eliteStrength   an Elite's strength; the next two are a Champion's and a Paragon's
 * @param levyWage        a Levy's wage a day; the next five are the ranks' above
 * @param drillDays       days of drill after which Levies can become Guards
 * @param winsToGuard     fights won that do the same; the next four are for the ranks above
 * @param worthyFoe       how strong the losers must have been against the winners for a win to count
 * @param guardCost       what one member's parts cost to become a Guard; the next four are the ranks' above
 * @param edge            damage to the kind a troop is good against, from the front
 * @param flank           damage from the side or behind, whatever the kinds
 * @param hurtDays        days a beaten member is out
 * @param healedDays      the same with a healer in town
 * @param lostShare       the share of the fallen that is gone for good when the fight is lost
 * @param militiaShare    militia for each citizen of a city whose Order is 50
 * @param militiaStrength a militia member's strength
 * @param mostShare       the most of a town's citizens that may serve
 * @param refill          empty places filled in a day
 * @param unpaidDays      days without pay after which a squad stands down
 */
public record SquadTuning(int size, double levyStrength, double veteranStrength, double eliteStrength, double championStrength, double paragonStrength, int levyWage, int guardWage, int veteranWage, int eliteWage, int championWage, int paragonWage, int drillDays, int winsToGuard, int winsToVeteran, int winsToElite, int winsToChampion, int winsToParagon, double worthyFoe, int guardCost, int veteranCost, int eliteCost, int championCost, int paragonCost, double edge, double flank, int hurtDays, int healedDays, double lostShare, double militiaShare, double militiaStrength, double mostShare, int refill, int unpaidDays) {
    public static final SquadTuning USUAL = new SquadTuning(8, 0.6, 1.5, 2.25, 3.2, 4.5, 5, 10, 20, 35, 55, 80, 3, 1, 3, 5, 7, 9, 0.5, 10, 30, 80, 180, 350, 1.5, 1.25, 2, 1, 0.25, 0.1, 0.5, 0.25, 1, 3);
    private static volatile SquadTuning now = USUAL;

    /** Reads the section by name. A name nobody knows goes into {@code problems}; what it leaves out keeps its usual value. */
    public static SquadTuning read(Map<String, Double> section, List<String> problems) {
        Map<String, Double> left = new LinkedHashMap<>(section);
        SquadTuning u = USUAL;
        SquadTuning t = new SquadTuning((int) of(left, "size", u.size, 1, 32),
                of(left, "levy_strength", u.levyStrength, 0.1, 5),
                of(left, "veteran_strength", u.veteranStrength, 0.1, 5),
                of(left, "elite_strength", u.eliteStrength, 0.1, 9),
                of(left, "champion_strength", u.championStrength, 0.1, 9),
                of(left, "paragon_strength", u.paragonStrength, 0.1, 9),
                (int) of(left, "levy_wage", u.levyWage, 0, 10000),
                (int) of(left, "guard_wage", u.guardWage, 0, 10000),
                (int) of(left, "veteran_wage", u.veteranWage, 0, 10000),
                (int) of(left, "elite_wage", u.eliteWage, 0, 10000),
                (int) of(left, "champion_wage", u.championWage, 0, 10000),
                (int) of(left, "paragon_wage", u.paragonWage, 0, 10000),
                (int) of(left, "drill_days", u.drillDays, 1, 100),
                (int) of(left, "wins_to_guard", u.winsToGuard, 1, 100),
                (int) of(left, "wins_to_veteran", u.winsToVeteran, 1, 100),
                (int) of(left, "wins_to_elite", u.winsToElite, 1, 100),
                (int) of(left, "wins_to_champion", u.winsToChampion, 1, 100),
                (int) of(left, "wins_to_paragon", u.winsToParagon, 1, 100),
                of(left, "worthy_foe", u.worthyFoe, 0, 5),
                (int) of(left, "guard_cost", u.guardCost, 0, 100000),
                (int) of(left, "veteran_cost", u.veteranCost, 0, 100000),
                (int) of(left, "elite_cost", u.eliteCost, 0, 100000),
                (int) of(left, "champion_cost", u.championCost, 0, 100000),
                (int) of(left, "paragon_cost", u.paragonCost, 0, 100000),
                of(left, "edge", u.edge, 1, 5),
                of(left, "flank", u.flank, 1, 5),
                (int) of(left, "hurt_days", u.hurtDays, 0, 100),
                (int) of(left, "healed_days", u.healedDays, 0, 100),
                of(left, "lost_share", u.lostShare, 0, 1),
                of(left, "militia_share", u.militiaShare, 0, 5),
                of(left, "militia_strength", u.militiaStrength, 0.1, 5),
                of(left, "most_share", u.mostShare, 0, 1),
                (int) of(left, "refill", u.refill, 0, 32),
                (int) of(left, "unpaid_days", u.unpaidDays, 1, 100));
        for (String id : left.keySet()) problems.add("unknown squads number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    public static SquadTuning now() {
        return now;
    }

    public static void use(SquadTuning t) {
        now = t;
    }
}
