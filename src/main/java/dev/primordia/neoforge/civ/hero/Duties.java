package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.ErrandTuning;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroErrand;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownTrade;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.Troubles;
import dev.primordia.neoforge.civ.rival.WarMaps;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.HeldCities;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.HeroPickPayload.Who;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What a player can give a hero to do, as a list to pick from, and what comes of it. The rules are {@link Captains}' and {@link Governance}'s. */
public final class Duties {
    private Duties() {}

    /** Rows that are no duty: set out with a party, change its troops, bring it home, or leave a place that is governed. */
    static final String LEAD = HeroPickPayload.LEAD, TROOPS = "troops", HOME = "home", RELIEVE = "relieve", CALL_IN = "call_in", ROUTE = "route";

    /** Shows a player what a hero of theirs could do. */
    static void show(ServerPlayer p, UUID hero) {
        own(p, hero).ifPresent(h -> Net.send(p, new HeroPickPayload(true, Notify.text("civ.heroes.duty.title", h.name()), Component.translatable("primordia.ui.hero.task." + HeroDesk.task(p, hero, HeroDesk.find(p.server, hero)),
                HeroDesk.hours(p, hero)), rows(p, h), List.of(who(p, h)), Optional.empty(), colour(p), Optional.empty(), home(p, h))));
    }

    /** Shows a player which of their heroes could govern a place. */
    static void governors(ServerPlayer p, UUID place) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null || !place.equals(t.id()) && !Governance.held(p.server, t, place)) return;
        List<Row> out = new ArrayList<>();
        List<Who> who = new ArrayList<>();
        for (Hero h : Heroes.owned(p.server, p.getUUID())) {
            boolean now = h.duty().kind() == Duty.Kind.GOVERN && h.duty().of().equals(place);
            Component name = Component.literal(h.name());
            out.add(now ? new Row(h.id(), RELIEVE, RELIEVE, name, Notify.text("civ.heroes.duty.governs_now"), Notify.text("civ.heroes.duty.relieve"), true, true) : govern(p, t, h, place, name, false));
            who.add(who(p, h));
        }
        if (out.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.none");
            return;
        }
        Net.send(p, new HeroPickPayload(false, Notify.text("civ.heroes.duty.governor", Governance.name(p.server, t, place)), Notify.text("civ.heroes.duty.governor.how"), out, who, HeldCities.before(p, t, place), colour(p)));
    }

    /** Shows a player which of their heroes could go to a city and see to a trouble of its. */
    public static void helpers(ServerPlayer p, RivalCity c, CityTroubles.Kind k) {
        List<Row> out = new ArrayList<>();
        List<Who> who = new ArrayList<>();
        for (Hero h : Heroes.owned(p.server, p.getUUID())) {
            String stop = Helpers.stop(p, h, c.id(), k);
            int level = h.level(k.skill), days = CityTroubles.days(level), sure = (int) Math.round(100 * (1 - CityTroubles.fails(level)));
            Component more = stop.isEmpty() ? Notify.text("civ.heroes.duty.helps.more", Notify.text("civ.heroes.skill." + k.skill.id()), level, days, sure) : Notify.text("civ.heroes.duty.stop." + stop);
            out.add(new Row(h.id(), Duty.help(c.id(), k, 0).asked(), Duty.Kind.HELP.id(), Component.literal(h.name()), stop.isEmpty() ? Notify.text("civ.heroes.duty.helps", days, sure) : more, more, stop.isEmpty(), false));
            who.add(who(p, h));
        }
        if (out.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.none");
            return;
        }
        Net.send(p, new HeroPickPayload(false, Notify.text("civ.heroes.duty.helper", c.name()), Notify.text("civ.heroes.duty.helper.how", Money.text(Troubles.price(p.server))), out, who, Optional.empty(), colour(p)));
    }

    /** Shows a player which of their heroes could go to a city, and what each would do there. It is the one with this id, or the one on their Atlas at a {@code spot}, "x,z". */
    static void senders(ServerPlayer p, UUID id, String spot) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = spot.isEmpty() || t == null ? RivalCityData.get(server).get(id).orElse(null) : RivalCityData.get(server).atlas(t.id()).stream().map(RivalCityData.get(server)::get)
                .flatMap(Optional::stream).filter(o -> spot.equals(o.x() + "," + o.z())).findFirst().orElse(null);
        UUID city = c == null ? id : c.id();
        if (t == null || c == null || !Governance.holds(server, t, city) && !RivalCityData.get(server).atlas(t.id()).contains(city)) return;
        List<Hero> heroes = Heroes.owned(server, p.getUUID());
        if (heroes.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.none");
            return;
        }
        boolean holds = Governance.holds(server, t, city);
        var leads = dev.primordia.neoforge.civ.rival.Atlas.leads(server, city, t);
        List<Row> out = new ArrayList<>();
        List<HeroPickPayload.Way> ways = new ArrayList<>();
        for (HeroErrand e : HeroErrand.values()) {
            if (e == HeroErrand.KEEP && !holds) continue;
            var lead = leads.stream().filter(l -> l.bar() == e.bar && !l.yours()).findFirst();
            // At home there is only something to win back.
            String no = holds && e != HeroErrand.KEEP && lead.isEmpty() ? "no_lead" : Envoys.shut(server, t, c, e, null);
            ways.add(new HeroPickPayload.Way(e.id(), no.isEmpty() ? Notify.text("civ.heroes.send." + e.id() + ".under", ErrandTuning.now().days()) : Notify.text("civ.heroes.duty.stop." + no)));
            for (Hero h : heroes) out.add(errand(p, t, h, c, e, no, lead));
        }
        if (holds) {
            ways.add(new HeroPickPayload.Way(Duty.Kind.GOVERN.id(), Notify.text("civ.heroes.send.govern.under")));
            for (Hero h : heroes) out.add(govern(p, t, h, city, Component.literal(h.name()), false));
        }
        Component under = leads.stream().filter(l -> !l.yours()).max(java.util.Comparator.comparingInt(l -> l.points())).map(l -> Notify.text("civ.heroes.send.back", l.who())).orElseGet(() -> Notify.text("civ.heroes.send.how"));
        Net.send(p, new HeroPickPayload(false, Notify.text(holds ? "civ.heroes.duty.helper" : "civ.heroes.send.title", c.name()), under, out, heroes.stream().map(h -> who(p, h)).toList(),
                HeldCities.before(p, t, holds ? city : t.id()), colour(p), Optional.of(new HeroPickPayload.City(ways, leads)), Optional.empty()));
    }

    /** What a hero would do at a city, or what stops them. {@code no} is what stops everybody. */
    private static Row errand(ServerPlayer p, Town t, Hero h, RivalCity c, HeroErrand e, String no, Optional<dev.primordia.core.civ.rival.AtlasRace.Lead> lead) {
        MinecraftServer server = p.server;
        boolean there = h.duty().kind() == e.duty && h.duty().of().equals(c.id()) && h.duty().x() > 0;
        String stop = there ? "" : Envoys.stop(p, t, h, c, e);
        // What a hero does already says more than what nobody could do there.
        if (!no.isEmpty() && h.duty().kind() == Duty.Kind.NONE) stop = no;
        String duty = there ? RELIEVE : Duty.errand(e, c.id(), 0).asked();
        Component name = Component.literal(h.name());
        if (there) return new Row(h.id(), duty, e.id(), name, Notify.text("civ.heroes.send.there", h.duty().x()), Notify.text("civ.heroes.duty.call_errand.more"), true, true);
        if (!stop.isEmpty()) {
            Component why = Notify.text("civ.heroes.duty.stop." + stop);
            return new Row(h.id(), duty, e.id(), name, why, why, false, false);
        }
        int days = ErrandTuning.now().days(), does = Envoys.does(server, t, h, c, e);
        Component costs = Money.text(Envoys.pay()), brief, more;
        if (e == HeroErrand.KEEP) {
            var now = dev.primordia.neoforge.civ.war.Defences.city(server, c.id()).orElseThrow();
            int is = now.sum(), then = now.with(now.heroes() + does).sum();
            brief = Notify.text("civ.heroes.send.keep.brief", then - is);
            more = Notify.text("civ.heroes.send.keep.more", h.name(), days, then, is);
        } else {
            int each = Math.round(does / 100f), all = Math.round(does * days / 100f);
            brief = Notify.text(lead.isPresent() ? "civ.heroes.send.less" : "civ.heroes.send.more", e.bar.displayName, each);
            more = lead.map(l -> Notify.text("civ.heroes.send." + e.id() + ".back", h.name(), days, l.who(), l.points(), Math.max(0, l.points() - all))).orElseGet(() -> Notify.text("civ.heroes.send." + e.id() + ".more", h.name(), days, all));
        }
        Component uses = e == HeroErrand.TRADE ? TradeRoutes.load(server, c, t, e.worth(h.level(Skill.TRADING))).map(l -> Notify.text("civ.heroes.send.uses", l.n(), dev.primordia.neoforge.civ.rival.RivalCityWorld.itemName(l.item()), costs)).orElseThrow()
                : Notify.text("civ.heroes.send.costs", costs);
        return new Row(h.id(), duty, e.id(), name, brief, Component.empty().append(more).append("\n").append(uses), true, false);
    }

    /** What a screen asked for a party that sets out from home: how many, and where to. */
    private static boolean leadOut(ServerPlayer p, Town t, Hero h, String[] said) {
        if (said.length < 3 || !said[1].matches("[0-9]{1,4}")) return false;
        Duty d = Duty.asked(said[2]).orElse(Duty.NONE);
        if (d.kind() == Duty.Kind.GUARD) d = inside(p.server, d);
        else if (rows(p, h).stream().noneMatch(r -> r.can() && r.duty().equals(LEAD + ":0:" + said[2]))) return false;
        if (!Captains.leadOut(p, t, h, Integer.parseInt(said[1]), d)) return false;
        Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.duty.done." + d.kind().id(), h.name());
        return true;
    }

    private static Duty inside(MinecraftServer server, Duty d) {
        var border = server.overworld().getWorldBorder();
        return Duty.guard((int) Math.max(border.getMinX(), Math.min(border.getMaxX() - 1, d.x())), (int) Math.max(border.getMinZ(), Math.min(border.getMaxZ() - 1, d.z())));
    }

    /** Who a hero could take along from home, for the picture and the count. */
    private static Optional<HeroPickPayload.Home> home(ServerPlayer p, Hero h) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        int there = t == null || h.duty().kind() != Duty.Kind.NONE || !Captains.stop(p, h).isEmpty() ? 0 : Captains.home(p, t, h);
        if (there == 0) return Optional.empty();
        List<Genome> bodies = Garrisons.of(p.server, t.id()).roster().stacks().stream().map(s -> Garrisons.look(p.server, s)).flatMap(Optional::stream).distinct().limit(3).toList();
        return Optional.of(new HeroPickPayload.Home(there, Captains.most(p.server, t.id(), h), TribeSavedData.get(p.server).get(t.id()).map(x -> x.food()).orElse(0), bodies));
    }

    private static Who who(ServerPlayer p, Hero h) { return new Who(h.id(), h.name(), Governance.body(p.server, h), true); }

    private static int colour(ServerPlayer p) { return RivalCities.townOf(p.server, p.getUUID()).map(t -> Garrisons.colour(p.server, t)).orElse(0xFFFFFF); }

    private static Optional<Hero> own(ServerPlayer p, UUID hero) {
        return Heroes.get(p.server, hero).filter(h -> h.owner().equals(p.getUUID()));
    }

    static List<Row> rows(ServerPlayer p, Hero h) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        List<Row> out = new ArrayList<>();
        if (h.duty().kind().leads()) {
            if (t != null) captain(p, t, h, out);
            return out;
        }
        if (h.duty().kind() == Duty.Kind.CARAVAN) {
            out.add(new Row(h.id(), CALL_IN, CALL_IN, Notify.text("civ.heroes.duty.call_in"), Component.empty(), dev.primordia.neoforge.civ.rival.PlayerCaravans.report(p.server, h.duty().of()),
                    !dev.primordia.neoforge.civ.rival.PlayerCaravans.ending(p.server, h.duty().of()), false));
            return out;
        }
        if (h.duty().kind() == Duty.Kind.HELP) {
            out.add(row(h, RELIEVE, "call_back", "", ""));
            return out;
        }
        if (h.duty().errand().isPresent()) {
            out.add(row(h, RELIEVE, "call_errand", h.duty().x() > 0 ? "" : "walks_home", ""));
            return out;
        }
        if (h.duty().kind() == Duty.Kind.GOVERN) out.add(row(h, RELIEVE, "relieve_row", "", ""));
        String leads = Captains.stop(p, h);
        out.add(row(h, LEAD, "lead", leads, ""));
        if (t == null) return out;
        if (leads.isEmpty() && Captains.home(p, t, h) > 0) posts(p, t, h, LEAD + ":0:", out);
        if (h.duty().kind() == Duty.Kind.NONE) out.add(new Row(h.id(), ROUTE, ROUTE, Notify.text("civ.heroes.duty.route"), Component.empty(), Notify.text("civ.heroes.duty.route.more"), false, false));
        if (h.duty().kind() == Duty.Kind.NONE && Envoys.most(p.server, t) > 0) for (UUID id : java.util.stream.Stream.concat(RivalCityData.get(p.server).citiesOf(t.id()).stream(), RivalCityData.get(p.server).atlas(t.id()).stream()).distinct().toList())
            RivalCityData.get(p.server).get(id).filter(c -> Envoys.open(p.server, t, c)).ifPresent(c -> out.add(row(h, HeroPickPayload.SEND + id, "send", "", c.name())));
        out.add(govern(p, t, h, t.id(), Notify.text("civ.heroes.duty.govern", t.name()), true));
        for (UUID c : RivalCityData.get(p.server).citiesOf(t.id())) if (Governance.holds(p.server, t, c)) out.add(govern(p, t, h, c, Notify.text("civ.heroes.duty.govern", Governance.name(p.server, t, c)), true));
        for (var o : dev.primordia.neoforge.voyage.Voyage.Data.get(p.server).outposts(t.id()).values()) {
            UUID place = dev.primordia.neoforge.voyage.ColonyGovernors.place(o);
            out.add(govern(p, t, h, place, Notify.text("civ.heroes.duty.govern", Governance.name(p.server, t, place)), true));
        }
        return out;
    }

    /** @param place what it is about, "" where there is only one of its kind */
    private static Row row(Hero h, String duty, String key, String stop, String place) {
        return new Row(h.id(), duty, duty.split(":", 2)[0], Notify.text("civ.heroes.duty." + key, place), Component.literal(place), stop.isEmpty() ? Notify.text("civ.heroes.duty." + key + ".more") : Notify.text("civ.heroes.duty.stop." + stop), stop.isEmpty(),
                h.duty().asked().equals(duty));
    }

    /** What a hero would do for a place. {@code named} is whether the place is what is chosen, and not the hero. */
    private static Row govern(ServerPlayer p, Town t, Hero h, UUID place, Component label, boolean named) {
        Duty d = Duty.of(Duty.Kind.GOVERN, place);
        String stop = Governance.stop(p, t, h, place);
        int mood = (int) HeroRules.gives(h, Boon.LOYALTY), income = (int) Math.round(100 * HeroRules.gives(h, Boon.INCOME));
        boolean nothing = mood == 0 && income == 0, town = place.equals(t.id());
        String kind = town ? "governs_town" : Governance.holds(p.server, t, place) ? "governs" : "governs_colony";
        Component more = !stop.isEmpty() ? Notify.text("civ.heroes.duty.stop." + stop) : nothing ? Notify.text("civ.heroes.duty.governs_nothing.more") : Notify.text("civ.heroes.duty." + kind + ".more", h.level(Skill.PROVIDING), mood, income),
                brief = named ? Component.literal(Governance.name(p.server, t, place)) : !stop.isEmpty() ? more : nothing ? Notify.text("civ.heroes.duty.governs_nothing") : Notify.text("civ.heroes.duty." + kind, mood, income);
        return new Row(h.id(), d.asked(), Duty.Kind.GOVERN.id(), label, brief, more, stop.isEmpty(), h.duty().equals(d));
    }

    private static void captain(ServerPlayer p, Town t, Hero h, List<Row> out) {
        posts(p, t, h, "", out);
        out.add(row(h, TROOPS, "troops", Captains.stopTroops(p, h), ""));
        out.add(row(h, HOME, "home", "", ""));
    }

    /** Where a captain could go. {@code before} stands before what is asked for. */
    private static void posts(ServerPlayer p, Town t, Hero h, String before, List<Row> all) {
        MinecraftServer server = p.server;
        List<Row> out = new ArrayList<>();
        out.add(row(h, Duty.FOLLOW.asked(), "follow", "", ""));
        out.add(row(h, HeroPickPayload.PLACE, "place", "", ""));
        out.add(row(h, Duty.guard(t.hall().x(), t.hall().z()).asked(), "guard_town", "", t.name()));
        String dim = t.hall().dim();
        for (UUID id : RivalCityData.get(server).citiesOf(t.id())) if (Governance.holds(server, t, id)) RivalCityData.get(server).get(id).filter(c -> c.dim().equals(dim))
                .ifPresent(c -> out.add(row(h, Duty.guard(c.x(), c.z()).asked(), "guard_town", "", c.name())));
        for (WarMap.Pin x : WarMaps.pins(server, t.id())) if (x.dim().equals(dim)) out.add(row(h, Duty.guard(x.x(), x.z()).asked(), "guard_plan", "", x.text()));
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) data.get(id).filter(c -> c.dim().equals(dim) && road(server, t, c))
                .ifPresent(c -> out.add(row(h, Duty.of(Duty.Kind.PATROL, id).asked(), "patrol", "", c.name())));
        for (Town o : TownSavedData.get(server).all()) if (!o.id().equals(t.id()) && o.hall().dim().equals(dim) && TownTrade.isOpen(server, t.id(), o.id()))
            out.add(row(h, Duty.of(Duty.Kind.PATROL, o.id()).asked(), "patrol", "", o.name()));
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer o = server.getPlayerList().getPlayer(m);
            if (o != null && o != p) out.add(row(h, Duty.of(Duty.Kind.ESCORT, m).asked(), "escort", "", o.getGameProfile().getName()));
        }
        for (CityMissions.Mission m : CityAsks.all(server, t.id())) if (m.active() && m.kind() == CityMissions.Kind.ESCORT)
            data.get(m.giver()).ifPresent(c -> out.add(row(h, Duty.of(Duty.Kind.ESCORT, c.id()).asked(), "escort_trader", "", c.name())));
        dev.primordia.neoforge.civ.rival.GapAsks.fetches(server, t, h).forEach((name, at) -> out.add(row(h, Duty.guard(at.getX(), at.getZ()).asked(), "fetch", "", name)));
        for (Row r : out) all.add(before.isEmpty() ? r : new Row(r.hero(), before + r.duty(), LEAD, r.label(), r.brief(), r.more(), r.can(), false));
    }

    private static boolean road(MinecraftServer server, Town t, RivalCity c) {
        return !dev.primordia.neoforge.civ.rival.LowCities.is(c) && TradeRoutes.isOpen(server, c.id(), t.id()) || Roads.line(server, t.id(), c.id()).isPresent();
    }

    /** Does what a player picked for a hero, if they may. True if the hero's page is worth showing again. */
    public static boolean give(ServerPlayer p, UUID hero, String what) {
        MinecraftServer server = p.server;
        Hero h = own(p, hero).orElse(null);
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (h == null || t == null) return false;
        Duty d = Duty.asked(what).orElse(Duty.NONE);
        boolean leads = h.duty().kind().leads();
        if (d.kind() == Duty.Kind.HELP) return Helpers.send(p, h, t, d);
        if (d.errand().isPresent()) return Envoys.send(p, h, t, d);
        if (what.startsWith(LEAD + ":")) return leadOut(p, t, h, what.split(":", 3));
        // A spot on the map can be any; whatever else is asked for has to be in the list.
        if (d.kind() != Duty.Kind.GUARD && rows(p, h).stream().noneMatch(r -> r.can() && r.duty().equals(what))) return false;
        switch (what) {
            case LEAD, TROOPS -> {
                PartyOrders.openCaptain(p, hero);
                return false;
            }
            case HOME -> {
                Captains.party(server, hero).ifPresent(x -> {
                    Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.duty.done.home", h.name());
                    Armies.sendHome(server, x);
                });
                return true;
            }
            case RELIEVE -> {
                if (h.duty().kind() == Duty.Kind.HELP) Helpers.back(server, h);
                if (h.duty().errand().isPresent()) Envoys.callBack(server, h);
                if (h.duty().kind() == Duty.Kind.GOVERN && Roles.may(server, t, p.getUUID(), TownRoles.Act.BUILD)) Governance.relieve(server, h);
                return true;
            }
            case CALL_IN -> {
                if (h.duty().kind() == Duty.Kind.CARAVAN) dev.primordia.neoforge.civ.rival.PlayerCaravans.callIn(server, h.duty().of());
                return true;
            }
            default -> {}
        }
        if (d.kind() == Duty.Kind.GOVERN) return Governance.set(p, hero, d.of());
        if (!leads || !d.kind().leads()) return false;
        if (d.kind() == Duty.Kind.GUARD) d = inside(server, d);
        Heroes.duty(server, hero, d);
        Armies.all(server).stream().filter(x -> x.leader().kind() == Party.Leader.Kind.COMPANION && x.leader().id().equals(hero)).findFirst().ifPresent(x -> Armies.start(server, x.with(Party.State.MARCH)));
        Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.duty.done." + d.kind().id(), h.name());
        return true;
    }
}
