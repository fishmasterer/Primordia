package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCityRules;

import java.util.List;

/**
 * The money a town makes by itself, all of it for the town's fund: what its Works earn, what the cities it holds pay, what
 * cities pay for its crates and what its wellsprings bring. Numbers are {@link IncomeTuning}'s.
 */
public final class TownIncome {
    private TownIncome() {}

    private static int money(double sum) {
        return CivTuning.money(sum);
    }

    /** What a new town's fund holds. */
    public static int start() {
        return money(IncomeTuning.now().start());
    }

    /** The share of a town's Works that its citizens can staff, 0 to 1. */
    public static double staffed(List<TownBuilding.Placed> placed, int citizens) {
        return staffed(placed, citizens, WardPlan.NONE);
    }

    public static double staffed(List<TownBuilding.Placed> placed, int citizens, WardPlan wards) {
        int jobs = TownEffects.jobs(placed, wards);
        return jobs == 0 ? 0 : Math.min(1, Math.max(0, citizens) / (double) jobs);
    }

    /** What the town's finished Works earn a day, before its mood: for each House beside them and the Hall, as far as there are citizens to work them. */
    public static int works(List<TownBuilding.Placed> placed, int rings, int citizens) {
        return works(placed, rings, citizens, WardPlan.NONE);
    }

    public static int works(List<TownBuilding.Placed> placed, int rings, int citizens, WardPlan wards) {
        double links = TownEffects.links(placed, rings).stream().mapToDouble(TownEffects.Link::credits).sum();
        return money(links * staffed(placed, citizens, wards));
    }

    /** What the town's Markets and Workshops earn a day by who they stand beside, and by themselves when raised. */
    public static int trade(List<TownBuilding.Placed> placed, int rings) {
        return money(TownEffects.trade(placed, rings));
    }

    /** What the town's mood makes of a day's money: held between a least and a most, so a party in a joyful town isn't both at once. */
    public static int paid(int sum, double mood) {
        IncomeTuning t = IncomeTuning.now();
        return (int) Math.round(sum * Math.max(t.payLeast(), Math.min(t.payMost(), mood)));
    }

    /** What a held city pays a day, before the town's mood and {@link #ways}. */
    public static int city(HeldKind kind, int level, long daysHeld, int overCap) {
        return city(kind, IncomeTuning.now().cityLevel() * level, daysHeld, overCap);
    }

    /** The same for a city that makes {@code base} a day by what stands in it ({@link dev.primordia.core.civ.rival.CityPlans#base}). */
    public static int city(HeldKind kind, double base, long daysHeld, int overCap) {
        IncomeTuning t = IncomeTuning.now();
        double n = base * switch (kind) {
            case PARTNER -> t.partner();
            case KINDRED -> 0.5;
            case OCCUPIED -> daysHeld < RivalCityRules.UNREST_DAYS ? 0.5 : 1;
            default -> 1;
        };
        return money(n * Math.max(0, 1 - RivalCityRules.OVER_CAP * Math.max(0, overCap)));
    }

    /** What a held city's day of money is multiplied by for being a Merchant city, and for a governor told to trade. */
    public static double ways(boolean merchant, boolean trade) {
        IncomeTuning t = IncomeTuning.now();
        return 1 + (merchant ? t.merchant() - 1 : 0) + (trade ? t.trade() - 1 : 0);
    }

    /** What a crate of a good is usually worth: what a city pays that has just as much of it as it needs. */
    public static int crate(String item) {
        return money(CityGoods.worth(item));
    }

    /** What {@code n} goods brought home from a wellspring bring besides themselves. */
    public static int goods(int n) {
        return money(IncomeTuning.now().good() * Math.max(0, n));
    }

    /** What beating a rival's raid brings, by what a dawn brings the town, in this world's money: something done in person is worth a part of a day. */
    public static int raidBeaten(double dawn) {
        IncomeTuning t = IncomeTuning.now();
        return (int) Math.max(money(t.raidLeast()), Math.round(t.raidShare() * dawn));
    }
}
