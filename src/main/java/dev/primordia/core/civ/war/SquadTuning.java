package dev.primordia.core.civ.war;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers of squads, in a player's town and in a rival city alike: the {@code squads} section of {@code civ_tuning.json}.
 * Ranks, prices and what soldiers learn follow Mount & Blade II: Bannerlord ({@link Squad.Rank}); the rest is ours. So are the wages: at
 * Bannerlord's, better troops here lost to as many Levies as the same pay keeps. These make it an even fight ({@code BattleTests}).
 *
 * @param size            members of a rival city's full squad
 * @param levyStrength    how strong a Levy is, a Guard being 1
 * @param veteranStrength a Veteran's strength
 * @param eliteStrength   an Elite's strength; the next two are a Champion's and a Paragon's
 * @param hire            what hiring a Levy costs; what better soldiers and their parts cost, and all wages, follow from it by Bannerlord's figures
 * @param wage            a Levy's wage a day, as a share of that
 * @param toGuard         what one soldier has to learn as a Levy to become a Guard; the next four are for the ranks above
 * @param drill           what a day of drill teaches a Levy, and {@code drillBetter} a Guard or a Veteran
 * @param worthyFoe       how strong the foes must have been against the town for a fight to teach all it can
 * @param weakFoe         how much of that a fight against weaker foes teaches
 * @param guardHire       a Guard's hire, in the price of a Levy; the next four are the ranks' above
 * @param guardWage       a Guard's wage, in the wage of a Levy; the next four are the ranks' above
 * @param hit             what a hit teaches for each hundredth of a foe's health, and {@code hitLeast} what is added to the power of both for it
 * @param unseen          how much of its lessons a fight nobody saw teaches
 * @param edge            damage to the kind a troop is good against, from the front
 * @param flank           damage from the side or behind, whatever the kinds
 * @param hurtDays        days a beaten member is out
 * @param healedDays      the same with a healer in town
 * @param lostShare       the share of the fallen that is gone for good when the fight is lost
 * @param militiaShare    militia for each citizen of a city whose Order is 50
 * @param militiaStrength a militia member's strength
 * @param levyPrice       what a recruit costs to hire, by tier: a Levy, and the next five are the ranks' above
 * @param eats            the food a troop eats a day, at home from its town's store and on the road from its party's
 * @param fieldHealth     how many times its health a troop has on a battlefield, so that lines grind and don't melt
 * @param fieldShots      how many times 24 shots a shooter has there, and 6 a thrower
 * @param fieldShotHurts  how many times as much each shot hurts there: with the health troops have, shooters would count for little
 * @param fieldPlayerHurts how many times as much a player's own blow hurts a troop there, for the same reason
 * @param fieldHurtsPlayer how many times as much a troop's blows and shots hurt a player there, whose health is plain while fights last longer
 * @param fieldWaitsHeld  ticks a soldier there waits for its foe to open up before it strikes anyway, in a held line
 * @param fieldWaitsAdvance the same in an advance
 * @param armyCost        how many times Bannerlord's figures an army costs here, where a Works earns hundreds a day: wages, recruits and upgrades
 */
public record SquadTuning(int size, double levyStrength, double veteranStrength, double eliteStrength, double championStrength, double paragonStrength, double hire, double wage, int toGuard, int toVeteran, int toElite, int toChampion, int toParagon, double drill, double drillBetter, double worthyFoe, double weakFoe, double guardHire, double veteranHire, double eliteHire, double championHire, double paragonHire, double guardWage, double veteranWage, double eliteWage, double championWage, double paragonWage, double hit, double hitLeast, double unseen, double edge, double flank, int hurtDays, int healedDays, double lostShare, double militiaShare, double militiaStrength, double eats, double levyPrice, double guardPrice, double veteranPrice, double elitePrice, double championPrice, double paragonPrice, double fieldHealth, double fieldShots, double fieldShotHurts, double fieldPlayerHurts, double fieldHurtsPlayer, int fieldWaitsHeld, int fieldWaitsAdvance, double armyCost) {
    public static final SquadTuning USUAL = new SquadTuning(8, 0.6, 1.5, 2.25, 3.2, 4.5, 50, 0.1, 300, 550, 900, 1300, 1700, 100, 30, 0.5, 0.25, 2.5, 5, 10, 20, 30, 1.5, 2.25, 3, 3.75, 4.75, 0.4, 0.5, 0.9, 1.5, 1.25, 2, 1, 0.25, 0.1, 0.5, 1, 25, 50, 125, 250, 500, 1000, 2.5, 1.5, 1.4, 1.5, 0.65, 14, 7, 3);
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
                of(left, "hire", u.hire, 0, 100000),
                of(left, "wage", u.wage, 0, 100),
                (int) of(left, "to_guard", u.toGuard, 1, 100000),
                (int) of(left, "to_veteran", u.toVeteran, 1, 100000),
                (int) of(left, "to_elite", u.toElite, 1, 100000),
                (int) of(left, "to_champion", u.toChampion, 1, 100000),
                (int) of(left, "to_paragon", u.toParagon, 1, 100000),
                of(left, "drill", u.drill, 0, 10000),
                of(left, "drill_better", u.drillBetter, 0, 10000),
                of(left, "worthy_foe", u.worthyFoe, 0, 5),
                of(left, "weak_foe", u.weakFoe, 0, 1),
                of(left, "guard_hire", u.guardHire, 0, 1000),
                of(left, "veteran_hire", u.veteranHire, 0, 1000),
                of(left, "elite_hire", u.eliteHire, 0, 1000),
                of(left, "champion_hire", u.championHire, 0, 1000),
                of(left, "paragon_hire", u.paragonHire, 0, 1000),
                of(left, "guard_wage", u.guardWage, 0, 1000),
                of(left, "veteran_wage", u.veteranWage, 0, 1000),
                of(left, "elite_wage", u.eliteWage, 0, 1000),
                of(left, "champion_wage", u.championWage, 0, 1000),
                of(left, "paragon_wage", u.paragonWage, 0, 1000),
                of(left, "hit", u.hit, 0, 1000),
                of(left, "hit_least", u.hitLeast, 0, 1000),
                of(left, "unseen", u.unseen, 0, 1000),
                of(left, "edge", u.edge, 1, 5),
                of(left, "flank", u.flank, 1, 5),
                (int) of(left, "hurt_days", u.hurtDays, 0, 100),
                (int) of(left, "healed_days", u.healedDays, 0, 100),
                of(left, "lost_share", u.lostShare, 0, 1),
                of(left, "militia_share", u.militiaShare, 0, 5),
                of(left, "militia_strength", u.militiaStrength, 0.1, 5),
                of(left, "eats", u.eats, 0, 100),
                of(left, "levy_price", u.levyPrice, 0, 1000000),
                of(left, "guard_price", u.guardPrice, 0, 1000000),
                of(left, "veteran_price", u.veteranPrice, 0, 1000000),
                of(left, "elite_price", u.elitePrice, 0, 1000000),
                of(left, "champion_price", u.championPrice, 0, 1000000),
                of(left, "paragon_price", u.paragonPrice, 0, 1000000),
                of(left, "field_health", u.fieldHealth, 0.5, 10),
                of(left, "field_shots", u.fieldShots, 0.25, 10),
                of(left, "field_shot_hurts", u.fieldShotHurts, 0.1, 10),
                of(left, "field_player_hurts", u.fieldPlayerHurts, 0.1, 10),
                of(left, "field_hurts_player", u.fieldHurtsPlayer, 0, 10),
                (int) of(left, "field_waits_held", u.fieldWaitsHeld, 0, 200),
                (int) of(left, "field_waits_advance", u.fieldWaitsAdvance, 0, 200),
                of(left, "army_cost", u.armyCost, 0, 100));
        for (String id : left.keySet()) problems.add("unknown squads number " + id);
        return t;
    }

    private static double of(Map<String, Double> left, String id, double usual, double least, double most) {
        Double n = left.remove(id);
        return n == null || !Double.isFinite(n) ? usual : Math.max(least, Math.min(most, n));
    }

    /** What a recruit of this tier costs to hire, before the money scale. */
    public double price(int tier) {
        return armyCost * switch (tier) {
            case 1 -> levyPrice;
            case 2 -> guardPrice;
            case 3 -> veteranPrice;
            case 4 -> elitePrice;
            case 5 -> championPrice;
            default -> paragonPrice;
        };
    }

    public static SquadTuning now() {
        return now;
    }

    public static void use(SquadTuning t) {
        now = t;
    }
}
