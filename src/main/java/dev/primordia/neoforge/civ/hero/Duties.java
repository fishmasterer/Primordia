package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroGift;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.core.civ.war.Party;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownTrade;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.rival.WarMaps;
import dev.primordia.neoforge.civ.road.Roads;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.HeroPickPayload.Row;
import dev.primordia.neoforge.network.Net;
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
    static final String LEAD = "lead", TROOPS = "troops", HOME = "home", RELIEVE = "relieve", CALL_IN = "call_in";

    /** Shows a player what a hero of theirs could do. */
    static void show(ServerPlayer p, UUID hero) {
        own(p, hero).ifPresent(h -> Net.send(p, new HeroPickPayload(Notify.text("civ.heroes.duty.title", h.name()), rows(p, h))));
    }

    /** Shows a player which of their heroes could govern a place. */
    static void governors(ServerPlayer p, UUID place) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null || !place.equals(t.id()) && !Governance.holds(p.server, t, place)) return;
        List<Row> out = new ArrayList<>();
        for (Hero h : Heroes.owned(p.server, p.getUUID())) {
            boolean now = h.duty().kind() == Duty.Kind.GOVERN && h.duty().of().equals(place);
            out.add(now ? new Row(h.id(), RELIEVE, Component.literal(h.name()), Notify.text("civ.heroes.duty.relieve"), true, true) : govern(p, t, h, place, Component.literal(h.name())));
        }
        if (out.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.none");
            return;
        }
        Net.send(p, new HeroPickPayload(Notify.text("civ.heroes.duty.governor", Governance.name(p.server, t, place)), out));
    }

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
            out.add(new Row(h.id(), CALL_IN, Notify.text("civ.heroes.duty.call_in"), dev.primordia.neoforge.civ.rival.PlayerCaravans.report(p.server, h.duty().of()),
                    !dev.primordia.neoforge.civ.rival.PlayerCaravans.ending(p.server, h.duty().of()), false));
            return out;
        }
        if (h.duty().kind() == Duty.Kind.GOVERN) out.add(row(h, RELIEVE, "relieve_row", ""));
        out.add(row(h, LEAD, "lead", Captains.stop(p, h)));
        if (t == null) return out;
        out.add(govern(p, t, h, t.id(), Notify.text("civ.heroes.duty.govern", t.name())));
        for (UUID c : RivalCityData.get(p.server).citiesOf(t.id())) if (Governance.holds(p.server, t, c)) out.add(govern(p, t, h, c, Notify.text("civ.heroes.duty.govern", Governance.name(p.server, t, c))));
        return out;
    }

    private static Row row(Hero h, String duty, String key, String stop, Object... args) {
        return new Row(h.id(), duty, Notify.text("civ.heroes.duty." + key, args), stop.isEmpty() ? Notify.text("civ.heroes.duty." + key + ".more") : Notify.text("civ.heroes.duty.stop." + stop), stop.isEmpty(), h.duty().asked().equals(duty));
    }

    /** What a hero would do for a place, and who governs it now. */
    private static Row govern(ServerPlayer p, Town t, Hero h, UUID place, Component label) {
        Duty d = Duty.of(Duty.Kind.GOVERN, place);
        String stop = Governance.stop(p, t, h, place);
        Component more = !stop.isEmpty() ? Notify.text("civ.heroes.duty.stop." + stop)
                : Notify.text(place.equals(t.id()) ? "civ.heroes.duty.governs_town" : "civ.heroes.duty.governs", h.level(HeroSkill.GOVERNING), (int) HeroRules.gives(h, HeroGift.LOYALTY), (int) Math.round(100 * HeroRules.gives(h, HeroGift.INCOME)));
        return new Row(h.id(), d.asked(), label, more, stop.isEmpty(), h.duty().equals(d));
    }

    private static void captain(ServerPlayer p, Town t, Hero h, List<Row> out) {
        MinecraftServer server = p.server;
        out.add(row(h, Duty.FOLLOW.asked(), "follow", ""));
        out.add(row(h, HeroPickPayload.PLACE, "place", ""));
        out.add(row(h, Duty.guard(t.hall().x(), t.hall().z()).asked(), "guard_town", "", t.name()));
        String dim = t.hall().dim();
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
        out.add(row(h, TROOPS, "troops", Captains.stopTroops(p, h)));
        out.add(row(h, HOME, "home", ""));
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
        if (d.kind() == Duty.Kind.GUARD) {
            var border = server.overworld().getWorldBorder();
            d = Duty.guard((int) Math.max(border.getMinX(), Math.min(border.getMaxX() - 1, d.x())), (int) Math.max(border.getMinZ(), Math.min(border.getMaxZ() - 1, d.z())));
        }
        Heroes.duty(server, hero, d);
        Armies.all(server).stream().filter(x -> x.leader().kind() == Party.Leader.Kind.COMPANION && x.leader().id().equals(hero)).findFirst().ifPresent(x -> Armies.start(server, x.with(Party.State.MARCH)));
        Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.duty.done." + d.kind().id(), h.name());
        return true;
    }
}
