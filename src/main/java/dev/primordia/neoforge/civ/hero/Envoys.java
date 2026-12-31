package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.ErrandTuning;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroErrand;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Races;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.vehicle.Preaching;
import dev.primordia.neoforge.civ.war.Defences;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Heroes who are sent to a city to trade, to perform or to guard it (docs/heroes.md, "Sent to a city"). Like a captain they are in their
 * player's Storage meanwhile. What they do there happens once at each dawn of their town's, which is also when it is paid for. The rules
 * are {@link HeroErrand}'s.
 */
final class Envoys {
    private Envoys() {}

    // ---- who is out -------------------------------------------------------------------------------------------------

    /** The heroes of a town who are away on an errand, those on their way home with them. */
    static Stream<Hero> out(MinecraftServer server, UUID town) {
        return Heroes.book(server).heroes().values().stream()
                .filter(h -> h.duty().errand().isPresent() && RivalCities.townOf(server, h.owner()).filter(t -> t.id().equals(town)).isPresent());
    }

    /** Those who are at work at a city now. */
    static Stream<Hero> at(MinecraftServer server, UUID town, UUID city) {
        return Heroes.book(server).heroes().values().stream().filter(h -> h.duty().of().equals(city) && h.duty().x() > 0 && h.duty().errand().isPresent())
                .filter(h -> RivalCities.townOf(server, h.owner()).filter(t -> t.id().equals(town)).isPresent());
    }

    static int most(MinecraftServer server, Town t) { return HeroErrand.most(1 + RivalCities.held(server, t)); }

    static int pay() { return CivTuning.money(ErrandTuning.now().pay()); }

    // ---- whether they can -------------------------------------------------------------------------------------------

    /** Why nobody can do this for a town at a city now, whoever they are: a key under {@code civ.heroes.duty.stop}, or "". {@code who} is there already, or null. */
    static String shut(MinecraftServer server, Town t, RivalCity c, HeroErrand e, UUID who) {
        RivalCityData data = RivalCityData.get(server);
        boolean holds = Governance.holds(server, t, c.id());
        if (!holds && !data.atlas(t.id()).contains(c.id())) return "unknown_city";
        if (e == HeroErrand.KEEP) return holds ? "" : "not_held";
        if (Sieges.on(server, c.id()).isPresent()) return "besieged";
        if (!holds && RivalCities.relation(server, c, t) <= RivalCityRules.HOSTILE) return "hostile";
        if (e == HeroErrand.TRADE) {
            if (!holds && !TradeRoutes.isOpen(server, c.id(), t.id())) return "no_route";
            return Dealings.paused(server, c.id(), t.id()) ? "paused" : "";
        }
        if (!holds && Preaching.deaf(server, c, t) != null) return "deaf";
        long busy = out(server, t.id()).filter(h -> h.duty().kind() == Duty.Kind.PERFORM && !h.id().equals(who)).count();
        return Defences.vehicles(server, t, FrameStats.Purpose.MISSIONARY) > busy ? "" : "no_stage";
    }

    /** Why a hero can't be sent now, or "". */
    static String stop(ServerPlayer p, Town t, Hero h, RivalCity c, HeroErrand e) {
        MinecraftServer server = p.server;
        if (!Money.spends(p, t.id())) return "steward";
        Duty.Kind now = h.duty().kind();
        if (now.leads()) return "leads";
        if (now == Duty.Kind.CARAVAN) return "caravan";
        if (now == Duty.Kind.HELP) return "helps";
        if (now == Duty.Kind.GOVERN) return "governs";
        if (h.duty().errand().isPresent()) return h.duty().x() > 0 ? "sent" : "walks_home";
        if (Fainting.recovers(server, p.getUUID(), h.id())) return "hurt";
        int most = most(server, t);
        if (most == 0) return "one_city";
        if (out(server, t.id()).count() >= most) return "all_out";
        String no = shut(server, t, c, e, null);
        if (!no.isEmpty()) return no;
        if (e == HeroErrand.TRADE && TradeRoutes.load(server, c, t, e.worth(level(server, h, e))).isEmpty()) return "no_goods";
        if (e == HeroErrand.PERFORM && does(server, t, h, c, e) <= 0) return "no_gain";
        if (Money.fund(server, t.id()) < pay()) return "fund";
        return Captains.away(server, h) || Governance.body(p, h) != null ? "" : "not_with_you";
    }

    // ---- what they do -----------------------------------------------------------------------------------------------

    static Skill skill(MinecraftServer server, Hero h, HeroErrand e) {
        return switch (e) {
            case TRADE -> Skill.TRADING;
            case PERFORM -> Skill.BEFRIENDING;
            case KEEP -> Heroes.fights(server, h);
        };
    }

    private static int level(MinecraftServer server, Hero h, HeroErrand e) { return h.level(skill(server, h, e)); }

    /** What a day of a hero's would do: hundredths of a point of the bar, or for {@link HeroErrand#KEEP} what they count for among the Defenders. */
    static int does(MinecraftServer server, Town t, Hero h, RivalCity c, HeroErrand e) {
        double worth = e.worth(level(server, h, e));
        return switch (e) {
            case TRADE -> TradeRoutes.load(server, c, t, worth).map(TradeRoutes.Load::moves).orElse(0);
            case PERFORM -> Preaching.heroMoves(server, c, t, worth);
            case KEEP -> (int) Math.round(worth);
        };
    }

    /** The soldiers that the heroes who guard a city count for. */
    static int guarding(MinecraftServer server, UUID town, UUID city) {
        return at(server, town, city).filter(h -> h.duty().kind() == Duty.Kind.KEEP).mapToInt(h -> (int) Math.round(HeroErrand.KEEP.worth(level(server, h, HeroErrand.KEEP)))).sum();
    }

    static boolean send(ServerPlayer p, Hero h, Town t, Duty d) {
        HeroErrand e = d.errand().orElse(null);
        RivalCity c = RivalCityData.get(p.server).get(d.of()).orElse(null);
        if (e == null || c == null || !stop(p, t, h, c, e).isEmpty() || !Governance.leaves(p, h)) return false;
        int days = ErrandTuning.now().days();
        Heroes.duty(p.server, h.id(), Duty.errand(e, c.id(), days));
        Notify.event(p, "town", "civ.heroes.sent." + e.id(), h.name(), c.name(), days);
        return true;
    }

    /** A dawn of a town's: everybody it has out does a day's work, or comes home. */
    static void dawn(MinecraftServer server, UUID town) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t != null) for (Hero h : out(server, town).toList()) if (Captains.away(server, h)) dawn(server, t, h);
    }

    private static void dawn(MinecraftServer server, Town t, Hero h) {
        HeroErrand e = h.duty().errand().orElseThrow();
        if (h.duty().x() <= 0) {
            Captains.back(server, h, t.hall().dim(), t.hall().x(), t.hall().z());
            return;
        }
        RivalCity c = RivalCityData.get(server).get(h.duty().of()).orElse(null);
        String no = c == null ? "unknown_city" : shut(server, t, c, e, h.id());
        if (no.isEmpty() && !Money.charge(server, t.id(), pay(), MoneyRules.MISSION)) no = "fund";
        if (!no.isEmpty()) {
            tell(server, h, "civ.heroes.sent.ends", h.name(), Notify.text("civ.heroes.duty.stop." + no));
            Heroes.duty(server, h.id(), Duty.errand(e, h.duty().of(), 0));
            return;
        }
        if (!Governance.holds(server, t, c.id()) && HeroErrand.cutShort(RivalCities.relation(server, c, t), server.overworld().getRandom().nextDouble())) {
            if (e == HeroErrand.TRADE) TradeRoutes.lose(server, c, t, e.worth(level(server, h, e)));
            tell(server, h, "civ.heroes.sent.hurt", h.name(), c.name());
            Heroes.duty(server, h.id(), Duty.NONE);
            Fainting.hurt(server, h.owner(), h.id());
            return;
        }
        int left = h.duty().x() - 1;
        double worth = e.worth(level(server, h, e));
        boolean nothing = false;
        int moved = 0;
        switch (e) {
            case TRADE -> {
                var done = TradeRoutes.hero(server, c, t, worth);
                nothing = done.isEmpty();
                moved = done.orElse(0);
                if (!nothing) dev.primordia.neoforge.civ.CivLessons.carried(server, t.id(), c.name(), 0);
            }
            case PERFORM -> moved = Preaching.hero(server, c, t, worth);
            case KEEP -> {}
        }
        Heroes.duty(server, h.id(), Duty.errand(e, c.id(), left));
        if (!nothing) Heroes.learn(server, h.id(), skill(server, h, e), HeroRules.DAY);
        if (nothing) tell(server, h, "civ.heroes.sent.idle", h.name(), c.name());
        else if (e == HeroErrand.PERFORM && moved <= 0) tell(server, h, "civ.heroes.sent.none", h.name(), c.name());
        else if (e != HeroErrand.KEEP) {
            String who = RivalCityData.get(server).race(c.id()).lead(e.bar).map(CityRace.Lead::who).filter(w -> !w.equals(t.id())).flatMap(w -> Races.name(server, w)).orElse("");
            int now = Races.stands(server, c.id(), t.id(), e.bar), by = Math.round(Math.abs(moved) / (float) CityRace.POINT);
            if (now < 0) tell(server, h, "civ.heroes.sent.back." + e.id(), h.name(), c.name(), who, by, -now / CityRace.POINT);
            else tell(server, h, "civ.heroes.sent.day." + e.id(), h.name(), c.name(), by);
        }
        if (left == 0) tell(server, h, "civ.heroes.sent.done", h.name(), c.name());
    }

    private static void tell(MinecraftServer server, Hero h, String key, Object... args) {
        ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
        if (p != null) Notify.event(p, "town", key, args);
    }

    /** They stop what they do there and start for home. */
    static void callBack(MinecraftServer server, Hero h) {
        Heroes.duty(server, h.id(), Duty.errand(h.duty().errand().orElseThrow(), h.duty().of(), 0));
    }

    /** Every few seconds, for a hero whose player is on: one who was taken out of Storage is on no errand. */
    static void look(MinecraftServer server, Hero h) {
        if (h.duty().errand().isPresent() && !Captains.away(server, h)) Heroes.duty(server, h.id(), Duty.NONE);
    }

    /** Whether a town could send somebody to a city now, whoever of its heroes it is. */
    static boolean open(MinecraftServer server, Town t, RivalCity c) {
        return out(server, t.id()).count() < most(server, t) && List.of(HeroErrand.values()).stream().anyMatch(e -> shut(server, t, c, e, null).isEmpty());
    }
}
