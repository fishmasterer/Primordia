package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.war.CityCaptives;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Optional;

/** What a rival city's jailer has (docs/city-folk.md): the town's own people who are held there, for a price, and a buyer for the captives it brings. */
final class CityJailDesk {
    private CityJailDesk() {}

    static final String FREE = "folk:free", SELL = "folk:sell_captives";

    /** The most lords settled about on one page, two buttons each; the next come up when these are gone. */
    private static final int LORDS = 2;

    static void page(ServerPlayer p, RivalCity c, Optional<Town> town, List<Component> notes, List<CityTalkPayload.Action> acts) {
        if (town.isEmpty()) return;
        Town t = town.get();
        int held = CityCaptives.held(p.server, c.id(), t.id());
        notes.add(held > 0 ? Notify.text("civ.jail.held", held, t.name()) : Notify.text("civ.jail.held.none", t.name()));
        if (held > 0) acts.add(CityFolk.action(FREE, Notify.text("civ.jail.free", Money.text(CityCaptives.price(p.server, c.id(), t.id()))), Notify.text("civ.jail.free.does"), CityCaptives.refusal(p, c, t)));
        acts.addAll(WarTalk.captives(p, t, LordCells.settles(p.server, c, t).stream().limit(LORDS).toList()));
        acts.add(CityFolk.action(SELL, Notify.text("civ.ransom.ask"), Notify.text("civ.ransom.ask.does"), Ransoms.has(p) ? Optional.empty() : Optional.of(Notify.text("civ.tavern.captives.none"))));
    }

    /** Buys the town's people back. What the jailer says to it; empty if it could not be done. */
    static Optional<Component> free(ServerPlayer p, RivalCity c, Town t) {
        int n = CityCaptives.ransom(p, c, t);
        return n > 0 ? Optional.of(Notify.text("civ.jail.free.said", n, t.name())) : Optional.empty();
    }

    /** Settles about a leader the town holds. What the jailer says to it; empty if it could not be done. */
    static Optional<Component> lord(ServerPlayer p, RivalCity c, Town t, String action) {
        return WarTalk.settle(p, t, action, LordCells.settles(p.server, c, t)).map(a -> RivalCities.holder(p.server, c.id()).filter(t.id()::equals).isPresent() ? Notify.text("civ.jail.lord.said") : Component.literal(a.said()));
    }

    /** Opens the sale of what the player has with them. Whether it did. */
    static boolean sell(ServerPlayer p, RivalCity c, Entity e) {
        if (!Ransoms.has(p)) return false;
        Ransoms.open(p, c, e);
        return true;
    }
}
