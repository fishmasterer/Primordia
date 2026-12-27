package dev.primordia.core;

import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.Rings;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.CaravanRules.Cargo;
import dev.primordia.core.civ.roam.CaravanRules.Norm;
import dev.primordia.core.civ.roam.CaravanRules.Shelf;
import dev.primordia.core.civ.roam.CaravanRules.Stop;
import dev.primordia.core.civ.roam.RoamRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What carrying goods between the seven cities round a first town brings, where the ways take as long as they do in the world: for a
 * player on the road, and for caravans. Made to see what wider {@link Rings} do to it. Its {@code main} prints the table.
 */
public final class RoadTradeSim {
    private RoadTradeSim() {}

    /** A day in seconds, what a player spends at a market, the crates they carry, and the money they set out with. */
    private static final double DAY = 1200, STOP = 60;
    private static final int ROOM = 16, DAYS = 60, WORLDS = 40;
    private static final double CUT = IncomeTuning.USUAL.markUp();

    private static final class City {
        final double x, z;
        final int level;
        final RivalCity rules;
        final List<String> land;
        final Map<String, Double> stock = new HashMap<>(), supply = new HashMap<>();
        double purse;

        City(Random r, double distance, double angle, int level) {
            x = Math.cos(angle) * distance;
            z = Math.sin(angle) * distance;
            this.level = level;
            var start = RivalCityRules.start(level);
            List<String> goods = new ArrayList<>(RivalCityRules.GOODS);
            Collections.shuffle(goods, r);
            rules = new RivalCity(new UUID(r.nextLong(), r.nextLong()), "Ash", new UUID(1, 1), 0, RivalTrait.HERMIT, "minecraft:overworld", 0, 64, 0, level, level,
                    start.citizens(), start.buildings(), start.stock(), 0, -1, List.copyOf(goods.subList(1, 4)), goods.get(0), 0, 0, true);
            land = List.copyOf(goods.subList(4, 6));
            for (String g : RivalCityRules.GOODS) stock.put(g, CityGoods.rest(rules, g, land));
            supply.putAll(stock);
            purse = CityGoods.purse(level);
        }

        void dawn() {
            for (String g : RivalCityRules.GOODS) {
                CityGoods.Held h = CityGoods.after(stock.get(g), supply.get(g), need(), CityGoods.makes(rules, g, land), 1);
                stock.put(g, h.stock());
                supply.put(g, h.supply());
            }
            purse = CityGoods.refill((int) purse, (int) CityGoods.purse(level), 1);
        }

        double need() {
            return CityGoods.need(rules.citizens());
        }

        double ratio(String g, double by) {
            return CityGoods.ratio(need(), stock.get(g) + by, supply.get(g));
        }

        double way(City o) {
            return Math.hypot(x - o.x, z - o.z);
        }

        Map<String, Shelf> shelves() {
            Map<String, Shelf> out = new TreeMap<>();
            for (String g : RivalCityRules.GOODS) out.put(g, new Shelf(ratio(g, 0), CityGoods.worth(g), stock.get(g), CityGoods.uses(rules.citizens()) * CityGoods.worth(g)));
            return out;
        }
    }

    private static List<City> world(Rings rings, Random r) {
        List<City> out = new ArrayList<>();
        double turn = r.nextDouble() * Math.PI * 2;
        int i = 0;
        for (RivalCityRules.Band b : rings.bands())
            for (int n = 0; n < b.share(); n++, i++) out.add(new City(r, b.from() + r.nextDouble() * (b.to() - b.from()), turn + i * 2.4 + r.nextDouble() * 0.4, b.level()));
        return out;
    }

    /** What a load from one city would make in another, as bought crate by crate, and the crates. */
    private static double load(City from, City to, Map<String, Integer> crates) {
        double made = 0, purse = to.purse;
        for (int k = 0; k < ROOM; k++) {
            String best = null;
            double most = 1, takes = 0;
            for (String g : RivalCityRules.GOODS) {
                int n = crates.getOrDefault(g, 0);
                if (from.stock.get(g) - n < 1) continue;
                double cost = CityGoods.worth(g) * from.ratio(g, -n - 0.5) * (1 + CUT), gets = CityGoods.worth(g) * to.ratio(g, n + 0.5) / (1 + CUT);
                if (gets <= purse && gets - cost > most) {
                    most = gets - cost;
                    takes = gets;
                    best = g;
                }
            }
            if (best == null) break;
            crates.merge(best, 1, Integer::sum);
            made += most;
            purse -= takes;
        }
        return made;
    }

    /** What a player makes a day and the trips it takes, at so many blocks a second and {@code trips} a day at most, always to where they make most for their time. */
    static double[] player(Rings rings, double speed, int trips) {
        double made = 0;
        int gone = 0;
        for (int seed = 0; seed < WORLDS; seed++) {
            List<City> cities = world(rings, new Random(seed));
            City at = cities.get(0);
            double late = 0;
            for (int day = 0; day < DAYS; day++) {
                cities.forEach(City::dawn);
                double left = DAY - late;
                late = 0;
                for (int t = 0; t < trips && left > 0; t++) {
                    City to = null;
                    double most = 0, gain = 0;
                    Map<String, Integer> cargo = Map.of();
                    for (City c : cities) {
                        if (c == at) continue;
                        Map<String, Integer> crates = new HashMap<>();
                        double g = load(at, c, crates), rate = (g + 1) / (at.way(c) / speed + STOP);
                        if (rate > most) {
                            most = rate;
                            to = c;
                            gain = g;
                            cargo = crates;
                        }
                    }
                    for (Map.Entry<String, Integer> e : cargo.entrySet())
                        for (int n = 0; n < e.getValue(); n++) {
                            at.stock.merge(e.getKey(), -1.0, Double::sum);
                            to.purse -= CityGoods.worth(e.getKey()) * to.ratio(e.getKey(), 0.5) / (1 + CUT);
                            to.stock.merge(e.getKey(), 1.0, Double::sum);
                        }
                    left -= at.way(to) / speed + STOP;
                    made += gain;
                    gone++;
                    at = to;
                }
                late = Math.max(0, -left);
            }
        }
        return new double[]{made / WORLDS / DAYS, gone / (double) WORLDS / DAYS};
    }

    /** What each of so many caravans has made a day after {@code DAYS} days, before wages, and the cities it came to in a day. */
    static double[] caravans(Rings rings, int many) {
        double made = 0;
        int visits = 0;
        for (int seed = 0; seed < WORLDS; seed++) {
            Random r = new Random(seed);
            List<City> cities = world(rings, r);
            double gap = RoamRules.gap(cities.stream().map(c -> new double[]{c.x, c.z}).toList());
            City[] at = new City[many];
            double[] next = new double[many], home = new double[many];
            Cargo[] cargo = new Cargo[many];
            for (int i = 0; i < many; i++) {
                at[i] = cities.get(i % cities.size());
                cargo[i] = new Cargo(Map.of(), CaravanRules.START, CaravanRules.START, CaravanRules.ROOM);
            }
            Map<String, Norm> norms = Map.of();
            for (int tick = 0; tick < DAYS * 24; tick++) { // an hour of the game, 50 seconds
                if (tick % 24 == 0) {
                    cities.forEach(City::dawn);
                    norms = CaravanRules.norms(cities.stream().map(City::shelves).toList());
                    for (int i = 0; i < many; i++) {
                        double pays = CaravanRules.pays(cargo[i].money());
                        made += pays;
                        cargo[i] = new Cargo(cargo[i].crates(), cargo[i].money() - pays, CaravanRules.START, CaravanRules.ROOM);
                    }
                }
                for (int i = 0; i < many; i++) {
                    if (next[i] > tick) continue;
                    City c = at[i];
                    if (tick > 0) cargo[i] = buys(sells(cargo[i], c, norms), c, norms);
                    if (tick > 0) visits++;
                    if (c == cities.get(i % cities.size())) home[i] = tick;
                    List<Stop> stops = new ArrayList<>();
                    for (City o : cities) if (o != c) stops.add(new Stop(o.rules.id(), RoamRules.far(c.way(o), gap) / RoamRules.HALVES * CaravanRules.GAP, o == cities.get(i % cities.size()), 0, false, o.shelves()));
                    UUID to = CaravanRules.next(cargo[i], stops, norms, (tick - home[i]) / 24 * CaravanRules.AWAY).orElseThrow().id();
                    at[i] = cities.stream().filter(o -> o.rules.id().equals(to)).findFirst().orElseThrow();
                    next[i] = tick + c.way(at[i]) / RoadParties.SPEED / 50 + CaravanRules.stay(r.nextDouble()) / 1000.0;
                }
            }
        }
        return new double[]{made / WORLDS / DAYS / many, visits / (double) WORLDS / DAYS / many};
    }

    private static Cargo sells(Cargo has, City c, Map<String, Norm> norms) {
        Map<String, Shelf> here = c.shelves();
        double spare = c.purse * (1 - CaravanRules.LEAVES), money = has.money();
        Map<String, Integer> left = new TreeMap<>(has.crates());
        for (String g : has.crates().keySet()) {
            Cargo now = new Cargo(left, money, has.start(), has.room());
            double takes = CaravanRules.sells(now, g, here.get(g), norms.get(g)), got = 0;
            while (left.getOrDefault(g, 0) > 0) {
                double price = CityGoods.worth(g) * c.ratio(g, 0.5) / (1 + CUT);
                if (got + price > takes || price > spare) break;
                got += price;
                spare -= price;
                c.purse -= price;
                money += price;
                c.stock.merge(g, 1.0, Double::sum);
                left.computeIfPresent(g, (k, n) -> n > 1 ? n - 1 : null);
            }
        }
        return new Cargo(left, money, has.start(), has.room());
    }

    private static Cargo buys(Cargo has, City c, Map<String, Norm> norms) {
        Map<String, Shelf> here = c.shelves();
        Cargo now = has;
        for (String g : CaravanRules.picks(has, here, norms)) {
            double most = CaravanRules.spends(now, g, here.get(g), norms.get(g)), cost = 0;
            Map<String, Integer> crates = new TreeMap<>(now.crates());
            for (int room = now.room() - now.count(); room > 0 && c.stock.get(g) >= 2; room--) {
                double price = CityGoods.worth(g) * c.ratio(g, -0.5) * (1 + CUT);
                if (cost + price > most) break;
                cost += price;
                c.stock.merge(g, -1.0, Double::sum);
                crates.merge(g, 1, Integer::sum);
            }
            c.purse += cost;
            now = new Cargo(crates, now.money() - cost, now.start(), now.room());
        }
        return now;
    }

    public static void main(String[] args) {
        System.out.println("a day, over " + DAYS + " days     | usual rings | wide rings");
        for (double speed : new double[]{4.3, 7, 9})
            for (int trips : new int[]{2, 4, 99}) {
                double[] u = player(Rings.USUAL, speed, trips), w = player(Rings.WIDE, speed, trips);
                System.out.printf("player at %.1f, %2d trips | %4.0f in %.1f | %4.0f in %.1f%n", speed, trips, u[0], u[1], w[0], w[1]);
            }
        for (int many : new int[]{1, 3, 6}) {
            double[] u = caravans(Rings.USUAL, many), w = caravans(Rings.WIDE, many);
            System.out.printf("each of %d caravans      | %4.0f in %.1f | %4.0f in %.1f%n", many, u[0], u[1], w[0], w[1]);
        }
    }
}
