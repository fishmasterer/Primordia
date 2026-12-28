package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.Pack;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.RoamRules.Want;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.StopRules;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.civ.rival.Caravans;
import dev.primordia.neoforge.civ.rival.CityMarket;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Villages;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What a lord's party does in a city, a castle or a tribe's camp (docs/roaming-parties.md, "A stop"; rules in {@link StopRules}): it sells what it took, buys food off the
 * market with its own money, has its hurt seen to and hires those who wait there. {@link Roamers} moves it, and decides where to.
 */
final class Stops {
    private Stops() {}

    /** What a lord with so many troops sets out with, on the money scale. */
    static int purse(int troops) {
        return CivTuning.money(StopRules.purse(troops));
    }

    /** Whether a gate is open to a lord: nobody besieges the place, and it is of their side or at peace and trades with them. */
    private static boolean open(MinecraftServer server, RivalCity home, RivalCity c, boolean ours) {
        if (Sieges.shut(server, c.id())) return false;
        return ours ? Roamers.stands(server, c) : !c.castle() && Roamers.stands(server, c) && Caravans.open(server, home, c);
    }

    private static boolean ours(MinecraftServer server, RivalCity home, RivalCity c) {
        return (c.castle() ? Roamers.lands(server, home.id()) : Roamers.realm(server, home.id())).contains(c.id());
    }

    private static boolean hurt(Roamer r, long today) {
        return r.roster().fit(today) < r.roster().size();
    }

    // ---- where to ---------------------------------------------------------------------------------------------------

    /** The stops a lord could make: the nearest place that feeds them, buys from them and sees to their hurt, and the nearest that has troops for them. */
    static void wants(Roamers.Work w, Roamer r, RivalCity home, List<UUID> realm, int troops, int full, List<Want> out) {
        MinecraftServer server = w.server;
        boolean laden = r.pack().laden(), army = LordArmies.of(server, r.city()).isPresent();
        double hurt = troops == 0 ? 0 : 1 - (double) r.roster().fit(w.day) / troops;
        if (r.food() <= 1 || !army && StopRules.worth(laden, hurt, 0) > 0) {
            RivalCity best = null;
            for (RivalCity c : RivalCityData.get(server).all()) {
                boolean ours = realm.contains(c.id()), atHome = c.id().equals(Clans.place(server, home.id()));
                if (!c.dim().equals(r.dim()) || best != null && r.from(c.x(), c.z()) >= r.from(best.x(), best.z())) continue;
                if (!atHome && (r.pack().stoppedAt(c.id(), w.day) || !ours && r.pack().money() == 0 || r.food() <= 1 && !spares(c)) || !open(server, home, c, ours)) continue;
                best = c;
            }
            if (best != null) {
                double far = RoamRules.far(r.from(best.x(), best.z()), w.gap);
                double[] g = Roamers.gate(best, r.x(), r.z());
                out.add(new Want(Goal.SUPPLY, best.id(), g[0], g[1], RoamRules.supply(r.food(), far) + (army || r.pack().stoppedAt(best.id(), w.day) ? 0 : StopRules.worth(laden, hurt, far))));
            }
        }
        if (RoamRules.recruit(troops, full, 0) <= 0) return;
        boolean pays = pays(r);
        Want city = null, camp = null;
        for (UUID id : realm) {
            RivalCity c = w.city(id).filter(x -> x.dim().equals(r.dim()) && open(server, home, x, true)).orElse(null);
            if (c == null) continue;
            if (!r.pack().stoppedAt(id, w.day) && (pays || id.equals(Clans.place(server, home.id())))) {
                double[] g = Roamers.gate(c, r.x(), r.z());
                city = better(city, new Want(Goal.RECRUIT, id, g[0], g[1], RoamRules.recruit(troops, full, RoamRules.far(r.from(c.x(), c.z()), w.gap))));
            }
            if (pays) for (RivalTribe t : Villages.of(server, id)) {
                if (r.pack().stoppedAt(t.id(), w.day) || !Villages.gives(server, t)) continue;
                double x = t.camp().x() + 0.5, z = t.camp().z() + 0.5;
                camp = better(camp, new Want(Goal.RECRUIT, t.id(), x, z, StopRules.CAMP * RoamRules.recruit(troops, full, RoamRules.far(r.from(x, z), w.gap))));
            }
        }
        if (city != null) out.add(city);
        if (camp != null) out.add(camp);
    }

    /** What a lord's city brings them each dawn, on the road or at home. */
    static Roamer income(Roamer r, RivalCity home) {
        return r.with(r.pack().withMoney(r.pack().money() + CivTuning.money(StopRules.INCOME * home.level())));
    }

    /** Whether they have the money for a band. */
    private static boolean pays(Roamer r) {
        return r.pack().money() >= CivTuning.money(Offers.BAND * SquadTuning.now().price(1));
    }

    private static Want better(@Nullable Want a, Want b) {
        return a == null || b.worth() > a.worth() ? b : a;
    }

    /** Whether one who has come to a city or castle for something else goes in too. */
    static boolean passes(MinecraftServer server, Roamer r, RivalCity home, RivalCity c, int full) {
        long today = WorldClock.day(server);
        boolean ours = ours(server, home, c);
        return !r.pack().stoppedAt(c.id(), today) && open(server, home, c, ours)
                && (c.castle() ? hurt(r, today) : StopRules.goesIn(r.pack().laden(), hurt(r, today), r.food(), ours && pays(r) && RoamRules.recruit(r.roster().size(), full, 0) > 0));
    }

    // ---- in a city --------------------------------------------------------------------------------------------------

    /** A lord's party has come into a city or castle: it sells its goods and captives there. */
    static Roamer arrive(MinecraftServer server, Roamer r, RivalCity c) {
        RivalCity home = Clans.home(server, r.city()).orElse(null);
        if (home == null || c.castle() || !r.pack().laden() || !open(server, home, c, ours(server, home, c))) return r;
        Pack p = r.pack();
        CityMarket m = CityMarket.of(server, c, null);
        int left = (int) (Markets.purse(server, c) * (1 - StopRules.LEAVES)), paid = 0;
        for (var e : new TreeMap<>(p.crates()).entrySet()) {
            CityGoods.Good g = m.good(e.getKey());
            int n = 0, sum = 0;
            while (n < e.getValue() && paid + sum + g.pays(n) <= left) sum += g.pays(n++);
            if (n == 0) continue;
            m.moved(e.getKey(), n);
            paid += sum;
            p = p.with(e.getKey(), -n);
        }
        Roster held = p.captives();
        for (Squad s : p.captives().stacks()) {
            int each = Math.max(1, CaptiveRules.ransom(s, 0)), n = Math.min(s.size(), (left - paid) / each);
            if (n <= 0) continue;
            CityTroops.back(server, c.id(), List.of(s.withSize(n)));
            held = held.take(s.id(), n, 0).left();
            paid += n * each;
        }
        if (paid > 0) Markets.pay(server, c, -paid);
        return r.with(p.with(held).withMoney(p.money() + paid));
    }

    /**
     * It goes on its way again: fed, its hurt a day better, and with whoever joined it. One place does that once a day. At home a lord is always
     * fed, has at least what they set out with to spend, and gets their first troops for nothing, so that nobody is beaten for good.
     */
    static Roamer leave(MinecraftServer server, Roamer r, RivalCity home, RivalCity c, int full) {
        long today = WorldClock.day(server);
        boolean ours = ours(server, home, c), atHome = c.id().equals(Clans.place(server, home.id()));
        if (r.pack().stoppedAt(c.id(), today) || !open(server, home, c, ours)) return r;
        r = r.with(r.pack().stopped(c.id(), today)).with(StopRules.eased(r.roster(), today));
        if (c.castle()) return r; // it has no market, and its troops are its own
        if (atHome) {
            int few = RoamRules.LEAST - r.roster().size();
            if (few > 0) r = r.with(Roamers.recruited(server, home, r.roster(), few));
            r = r.with(r.pack().withMoney(Math.max(r.pack().money(), purse(r.roster().size()))));
        }
        r = fed(server, r, c, ours, atHome);
        return ours ? join(r, Recruits.lord(server, c, bands(r, full, StopRules.CITY_BANDS), r.pack().money())) : r;
    }

    /** Those who were hired join, and are paid. */
    private static Roamer join(Roamer r, List<Recruits.Band> who) {
        Roster now = r.roster();
        int paid = 0;
        for (Recruits.Band b : who) {
            now = now.with(Squad.trained(dev.primordia.core.util.Ids.next(), Squad.Rank.at(b.troop().tier()), Optional.of(b.troop()), Offers.BAND, b.species(), b.home()));
            paid += b.price();
        }
        return r.with(now).with(r.pack().withMoney(r.pack().money() - paid));
    }

    private static int bands(Roamer r, int full, int most) {
        return Math.max(0, Math.min(most, (full - r.roster().size()) / Offers.BAND));
    }

    /** Whether a city has enough for its own people to sell food to an army. */
    private static boolean spares(RivalCity c) {
        return c.amount(Resource.FOOD) >= StopRules.KEEPS * RivalCityRules.upkeep(c);
    }

    /** Whether people eat it: as the market sees it ({@link CityPrices#kind}). */
    private static boolean foods(String item) {
        return CityPrices.kind(item, TownGoodsMap.foodValue(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)))) > 0) == CityPrices.Kind.FOOD;
    }

    /**
     * Food is bought off the market, crate by crate, the cheapest first, and never what the city's own people need ({@link Markets#forArmies}). On their own side a lord without money takes what
     * is there on their ruler's word, and at home they pay nothing and are fed whatever there is.
     */
    private static Roamer fed(MinecraftServer server, Roamer r, RivalCity c, boolean ours, boolean atHome) {
        int troops = r.roster().size(), want = StopRules.crates(troops, RoamRules.FOOD - r.food()), got = 0, paid = 0;
        if (atHome || spares(c)) {
            CityMarket m = CityMarket.of(server, c, null);
            for (; got < want; got++) {
                CityGoods.Good best = null;
                for (String item : RivalCityRules.GOODS) {
                    CityGoods.Good g = foods(item) ? m.good(item) : null;
                    if (g != null && Markets.forArmies(server, c, item) > 0 && (best == null || g.asks(0) < best.asks(0))) best = g;
                }
                if (best == null) break;
                boolean pays = !atHome && r.pack().money() - paid >= best.asks(0);
                if (!pays && !ours) break;
                if (pays) paid += best.asks(0);
                m.moved(best.item(), -1);
            }
        }
        if (paid > 0) Markets.pay(server, c, paid);
        int dawns = got >= want || atHome ? RoamRules.FOOD : Math.min(RoamRules.FOOD, r.food() + StopRules.dawns(got, troops));
        return r.withFood(dawns).with(r.pack().withMoney(r.pack().money() - paid));
    }

    // ---- at a tribe's camp ------------------------------------------------------------------------------------------

    /** A lord hires at the camp of a tribe of their own side, from the places a player hires from. */
    static Roamer hire(MinecraftServer server, Roamer r, RivalTribe t, int full) {
        long today = WorldClock.day(server);
        if (r.pack().stoppedAt(t.id(), today)) return r;
        r = r.with(r.pack().stopped(t.id(), today));
        return join(r, Recruits.lord(server, t, bands(r, full, StopRules.TRIBE_BANDS), r.pack().money()));
    }

    /** No more captives than so many troops can guard: the best get away first. */
    static Roster guarded(Roster captives, int troops) {
        return captives.isEmpty() ? captives : new Captives(captives, Roster.NONE).atMost(CaptiveRules.party(troops)).held();
    }
}
