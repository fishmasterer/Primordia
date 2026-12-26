package dev.primordia.core;

import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TradeRoute;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What selling crates to one city brings, day by day, under city prices and under the rules before them (100 a crate, 150 for the
 * first of a want each day, half from the third in a row of one good). Neutral trait, all of a crate's pay, and the wants change
 * every three days. Run its {@code main} for the table; {@code CivTests} holds its pace.
 */
public final class TradePriceSim {
    private TradePriceSim() {}

    private static RivalCity city(int level, int rotation) {
        var start = RivalCityRules.start(level);
        List<String> goods = RivalCityRules.GOODS;
        List<String> wants = List.of(goods.get(rotation * 3 % 15), goods.get((rotation * 3 + 1) % 15), goods.get((rotation * 3 + 2) % 15));
        return new RivalCity(new UUID(7, 7), "Ash", new UUID(1, 1), 0, RivalTrait.HERMIT, "minecraft:overworld", 0, 64, 0, level, level,
                start.citizens(), start.buildings(), start.stock(), 0, 0, 0, -1, wants, "minecraft:string", 0, 0, true);
    }

    /** A run: days until the bar is full, credits in all, credits a day in the last 6 days, and what the last crate paid. */
    record Run(int days, int credits, int late, int last) {}

    /** {@code perDay} crates a day of the first {@code goods} of its wants in turn, or of one unwanted good if 0. */
    static Run now(int level, int perDay, int goods, int length) {
        Map<String, Integer> over = new HashMap<>();
        int bar = 0, full = 0, sum = 0, late = 0, last = 0, k = 0;
        for (int day = 1; day <= length; day++) {
            RivalCity c = city(level, (day - 1) / RivalCityRules.WANTS_ROTATE);
            over.replaceAll((item, n) -> CityPrices.after(n, 1, false));
            for (int i = 0; i < perDay; i++) {
                String item = goods == 0 ? "minecraft:dirt" : c.wants().get(k++ % goods);
                PriceBand band = CityPrices.band(c, item, CityPrices.kind(item, false), Set.of(), over.getOrDefault(item, 0));
                over.merge(item, 1, (a, b) -> CityPrices.hold(a + b, level));
                bar += TradeRoute.worth(item, band, c.speciality()).loyalty();
                last = TownIncome.crate(band);
                sum += last;
                if (day > length - 6) late += last;
            }
            if (bar >= 100 && full == 0) full = day;
        }
        return new Run(full, sum, late / 6, last);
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
        // Buying: every lot a keeper sells in a day, day after day, and what each brings where the good is wanted.
        for (CivDifficulty d : CivDifficulty.values())
            for (int level : new int[]{2, 4}) {
                StringBuilder line = new StringBuilder(d + ", level " + level + ": four lots a day cost");
                int over = 0;
                for (int day = 1; day <= 4; day++) {
                    RivalCity c = city(level, 0);
                    over = CityPrices.after(over, 1, true);
                    line.append("  day ").append(day).append(':');
                    for (int lot = 0; lot < MarketRules.LOTS_PER_DAY; lot++) {
                        over = CityPrices.hold(over - 1, level);
                        int pays = d.pays(TownIncome.crate(CityPrices.band(c, c.speciality(), CityPrices.Kind.OTHER, Set.of(), over)));
                        line.append(' ').append(MarketRules.price(pays, 0.2, 0, Optional.empty()).getAsInt());
                    }
                }
                System.out.println(line + " | sells for " + d.pays(TownIncome.crate(PriceBand.SHORT)) + " where it is wanted, " + d.pays(TownIncome.crate(PriceBand.SCARCE)) + " at best");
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
