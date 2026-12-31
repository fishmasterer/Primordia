package dev.primordia.core;

import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.MarketTuning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.TradeRace;
import dev.primordia.core.civ.rival.TradeRoute;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What selling crates to one city brings, day by day, with real stock and under the rules before them (100 a crate, 150 for the
 * first of a want each day, half from the third in a row of one good). Neutral trait, all of a crate's pay, and the wants change
 * every three days. Run its {@code main} for the table; {@code CivTests} holds its pace.
 */
public final class TradePriceSim {
    private TradePriceSim() {}

    /** The keeper's cut. */
    static final double CUT = dev.primordia.core.civ.IncomeTuning.USUAL.markUp();

    static RivalCity city(int level, int rotation) {
        var start = RivalCityRules.start(level);
        List<String> goods = RivalCityRules.GOODS;
        List<String> wants = List.of(goods.get(rotation * 3 % 15), goods.get((rotation * 3 + 1) % 15), goods.get((rotation * 3 + 2) % 15));
        return new RivalCity(new UUID(7, 7), "Ash", new UUID(1, 1), 0, RivalTrait.HERMIT, "minecraft:overworld", 0, 64, 0, level, level,
                start.citizens(), start.buildings(), start.stock(), 0, -1, wants, "minecraft:string", 0, 0, true);
    }

    /** A run: days until the bar is full, credits in all, credits a day in the last 6 days, and what the last crate paid. */
    record Run(int days, int credits, int late, int last) {}

    /** {@code perDay} crates a day of the first {@code goods} of its wants in turn, or of one unwanted good if 0. */
    static Run now(int level, int perDay, int goods, int length) {
        Map<String, Double> stock = new HashMap<>(), supply = new HashMap<>();
        int bar = 0, full = 0, sum = 0, late = 0, last = 0, k = 0;
        for (int day = 1; day <= length; day++) {
            RivalCity c = city(level, (day - 1) / RivalCityRules.WANTS_ROTATE);
            if (day == 1) for (String item : RivalCityRules.GOODS) stock.put(item, CityGoods.rest(c, item, List.of())); // a new want is only short of it after a while
            if (day == 1) supply.putAll(stock);
            stock.replaceAll((item, n) -> {
                CityGoods.Held then = after(c, item, n, supply.get(item), 1);
                supply.put(item, then.supply());
                return then.stock();
            });
            for (int i = 0; i < perDay; i++) {
                String item = goods == 0 ? "minecraft:dirt" : c.wants().get(k++ % goods);
                CityGoods.Good g = good(c, item, stock.computeIfAbsent(item, x -> CityGoods.rest(c, x, List.of())),
                        supply.computeIfAbsent(item, stock::get), CUT, CivDifficulty.NORMAL);
                stock.merge(item, 1.0, Double::sum);
                if (TradeRoute.worth(item, g.band(), c.speciality()).loyalty() > 0) bar += TradeRace.hundredths(TradeRace.value(g.band()), 1, 0);
                last = g.pays(0);
                sum += last;
                if (day > length - 6) late += last;
            }
            if (bar >= 100 * CityRace.POINT && full == 0) full = day;
        }
        return new Run(full, sum, late / 6, last);
    }

    static CityGoods.Good good(RivalCity c, String item, double stock, double supply, double markUp, CivDifficulty d) {
        return new CityGoods.Good(item, stock, supply, CityGoods.need(c.citizens()), d.pays(TownIncome.crate(item)), markUp);
    }

    static CityGoods.Held after(RivalCity c, String item, double stock, double supply, int days) {
        return CityGoods.after(stock, supply, CityGoods.need(c.citizens()), CityGoods.makes(c, item, List.of()), days);
    }

    /** The most a trader makes a trip, in the long run, going every so many days: the best of taking few crates or many. */
    static int steady(int level, int every) {
        int best = 0;
        for (int load = 1; load <= 16; load++) best = Math.max(best, trader(level, load, 30, every));
        return best;
    }

    /** What the last of so many trips makes, one {@code every} so many days, for a trader who takes up to {@code load} crates from a city that makes the good to one of the same size that wants it. */
    static int trader(int level, int load, int trips, int every) {
        RivalCity c = city(level, 0);
        String item = "minecraft:leather";
        RivalCity from = c.withWants(c.wants(), item, 0), to = c.withWants(List.of(item, "minecraft:sand", "minecraft:wheat"), c.speciality(), 0);
        double has = CityGoods.rest(from, item, List.of()), lacks = CityGoods.rest(to, item, List.of());
        double had = has, lacked = lacks;
        int made = 0, purse = (int) CityGoods.purse(level);
        for (int trip = 1; trip <= trips; trip++) {
            CityGoods.Good a = good(from, item, has, had, CUT, CivDifficulty.NORMAL), b = good(to, item, lacks, lacked, CUT, CivDifficulty.NORMAL);
            made = 0;
            int n = 0, spent = 0;
            while (n < Math.min(load, a.whole()) && b.pays(n) > a.asks(n) && spent + b.pays(n) <= purse) {
                spent += b.pays(n);
                made += b.pays(n) - a.asks(n);
                n++;
            }
            purse = CityGoods.refill(purse - spent, (int) CityGoods.purse(level), every);
            CityGoods.Held f = after(from, item, has - n, had, every), b2 = after(to, item, lacks + n, lacked, every);
            has = f.stock();
            had = f.supply();
            lacks = b2.stock();
            lacked = b2.supply();
        }
        return made;
    }

    /** The same under the rules before city prices. */
    static Run before(int perDay, int goods, int length) {
        int bar = 0, full = 0, sum = 0, late = 0, last = 0, k = 0, streak = 0;
        String was = "";
        for (int day = 1; day <= length; day++) {
            RivalCity c = city(1, (day - 1) / RivalCityRules.WANTS_ROTATE);
            Set<String> filled = new java.util.HashSet<>();
            for (int i = 0; i < perDay; i++) {
                String item = goods == 0 ? "minecraft:dirt" : c.wants().get(k++ % goods);
                boolean wanted = goods > 0 && filled.add(item), half = item.equals(was) && streak >= 2;
                streak = item.equals(was) ? streak + 1 : 1;
                was = item;
                int loyalty = wanted ? 6 : 3;
                bar += half ? (loyalty + 1) / 2 : loyalty;
                last = (wanted ? 150 : 100) / (half ? 2 : 1);
                sum += last;
                if (day > length - 6) late += last;
            }
            if (bar >= 100 && full == 0) full = day;
        }
        return new Run(full, sum, late / 6, last);
    }

    static int daysToFill(int level, int perDay, int goods) {
        return now(level, perDay, goods, 120).days();
    }

    static int lastPay(int level, int perDay, int goods) {
        return now(level, perDay, goods, 3).last();
    }

    public static void main(String[] args) {
        System.out.println("crates/day  goods      | before: days to 100, credits in 24 days | village and town     | stone city");
        for (int perDay : new int[]{1, 2, 3, 5})
            for (int goods : new int[]{3, 1, 0}) {
                Run b = before(perDay, goods, 24), n = now(2, perDay, goods, 24), big = now(4, perDay, goods, 24);
                System.out.printf("%6d      %-10s | %4s %7d | %4s %7d | %4s %7d%n", perDay, goods == 3 ? "3 wants" : goods == 1 ? "1 want" : "1 unwanted",
                        day(b), b.credits(), day(n), n.credits(), day(big), big.credits());
            }
        System.out.println("level  people | crates needed  used a day | made a day: speciality, land, other, want | purse | one good: first trip, every day, every third day");
        for (int level : new int[]{1, 2, 3, 4}) {
            RivalCity c = city(level, 0);
            double uses = CityGoods.uses(c.citizens());
            MarketTuning t = MarketTuning.now();
            System.out.printf("%5d  %6d | %13.1f  %10.2f | %.2f, %.2f, %.2f, %.2f | %.0f | %d, %d, %d%n", level, c.citizens(), CityGoods.need(c.citizens()), uses, uses * t.speciality(), uses * t.land(),
                    uses * t.other(), uses * t.want(), CityGoods.purse(level), trader(level, 16, 1, 1), steady(level, 1), steady(level, 3));
        }
        // Dumping cannot make a city grow faster than its houses allow, but food sold does feed it.
        for (int level : new int[]{1, 2, 4}) {
            RivalCity c = city(level, 0);
            System.out.printf("level %d eats %d food a day; a crate of food is %.2f days%n", level, RivalCityRules.upkeep(c), CityPrices.CRATE_FOOD / (double) RivalCityRules.upkeep(c));
        }
    }

    private static String day(Run r) {
        return r.days() == 0 ? "24+" : Integer.toString(r.days());
    }
}
