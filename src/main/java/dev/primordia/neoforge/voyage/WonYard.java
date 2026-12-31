package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.headquarters.HomeRules;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The Yard of a headquarters a town took by force: all its empire's maker sold, for whoever is of that town, at half the price ({@link HomeRules#yard}). */
public final class WonYard {
    private WonYard() {}

    private static final String BUY = "won_yard:", BYE = "won_yard_bye";

    /** What is for sale: a module's licence by its id, or a ship by its place in the maker's list. */
    private record Offer(String id, String name, int price, Optional<String> no, Runnable gives) {}

    private static List<Offer> offers(ServerPlayer p, String empire, Empire e) {
        Set<String> found = Voyage.found(p);
        List<Offer> out = new ArrayList<>();
        for (String id : Makers.line(EmpireYards.maker(e))) {
            ModuleVariant v = Modules.get(id).orElse(null);
            if (v == null || found.contains(v.unlock())) continue;
            boolean rank = !Yards.rank(id).isEmpty() && !found.contains(Yards.rank(id));
            out.add(new Offer(id, v.name(), HomeRules.yard(EmpireYards.licencePrice(p, v)), rank ? Optional.of("yard_rank") : Optional.empty(), () -> {
                Voyage.Data.get(p.server).addDrive(p.getUUID(), v.unlock());
                Notify.chat(p, Notify.Tone.NEWS, "voyage.yard.licence", v.name());
            }));
        }
        List<ShipLayout> ships = EmpireYards.offers(p.server, empire, e);
        for (int i = 0; i < ships.size(); i++) {
            ShipLayout l = ships.get(i);
            Optional<String> no = !found.containsAll(Yards.ranks(l)) ? Optional.of("yard_rank") : !Hangars.room(p) ? Optional.of("yard_hangar") : Optional.empty();
            out.add(new Offer("ship" + i, l.name(), HomeRules.yard(Yards.shipPrice(l)), no, () -> EmpireYards.deliver(p, e, l)));
        }
        return out;
    }

    public static void talk(ServerPlayer p, HqVisits.Here h, Entity keeper) {
        Empire e = Empires.get(h.empire()).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        UUID has = Homes.conqueror(p.server, h.empire()).orElse(null);
        if (e == null || has == null) return;
        if (town == null || !town.id().equals(has)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.won_yard.others");
            return;
        }
        int money = Money.balance(p);
        List<CityTalkPayload.Action> acts = new ArrayList<>(List.of(YardTalk.fit(p)));
        for (Offer o : offers(p, h.empire(), e)) {
            Optional<String> no = o.no.isPresent() ? o.no : money < o.price ? Optional.of("no_money") : Optional.empty();
            acts.add(new CityTalkPayload.Action(BUY + o.id, (o.id.startsWith("ship") ? Notify.text("voyage.won_yard.ship", o.name, Money.text(o.price)) : Notify.text("voyage.won_yard.licence", o.name, Money.text(o.price))).getString(),
                    no.map(x -> Notify.text("voyage.hail.no." + x, e.name())).orElse(Notify.text("voyage.won_yard.half")).getString(), no.isEmpty()));
        }
        acts.add(new CityTalkPayload.Action(BYE, Notify.text("voyage.commission.bye").getString(), "", true));
        Component title = keeper.getCustomName() == null ? HqVisits.name(h.kind(), HqPlace.YARD) : keeper.getCustomName(), said = Notify.text("voyage.won_yard.said");
        if (!Net.send(p, new CityTalkPayload(keeper.getId(), "headquarters:" + h.star(), title, said, List.of(), acts))) p.sendSystemMessage(said);
    }

    /** A button on that talk was pressed: checked again here. Whether it was one of these. */
    public static boolean act(ServerPlayer p, Entity keeper, String action) {
        if (action.equals(BYE)) return true;
        if (!action.startsWith(BUY)) return false;
        HqVisits.Here h = HqVisits.here(p).filter(HqVisits.Here::taken).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        Empire e = h == null ? null : Empires.get(h.empire()).orElse(null);
        if (e == null || town == null || HqVisits.keeps(h, keeper).filter(HqPlace.YARD::equals).isEmpty() || Homes.conqueror(p.server, h.empire()).filter(town.id()::equals).isEmpty()) return true;
        String id = action.substring(BUY.length());
        offers(p, h.empire(), e).stream().filter(o -> o.id.equals(id) && o.no.isEmpty()).findFirst().ifPresent(o -> {
            if (Money.pay(p, o.price, id.startsWith("ship") ? MoneyRules.SHIP : MoneyRules.LICENCE)) o.gives.run();
        });
        talk(p, h, keeper);
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Buys the first thing there is. What it cost. */
    public static int forTestsBuy(ServerPlayer p, Entity keeper) {
        HqVisits.Here h = HqVisits.here(p).orElseThrow();
        Offer o = offers(p, h.empire(), Empires.get(h.empire()).orElseThrow()).stream().filter(x -> x.no.isEmpty()).findFirst().orElseThrow();
        act(p, keeper, BUY + o.id);
        return o.price;
    }
}
