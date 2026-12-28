package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Relief for a besieged city (civilization-win-routes.md 4.5): its allies send half their guards, who reach the gate
 * facing them four minutes after the alarm. An ally is a trade partner, a city it absorbed or that absorbed it, or a
 * city of the same species. A treaty with that ally, or holding it, keeps it out; so does winning before they arrive.
 */
public final class Relief {
    private Relief() {}

    /** The allies that would send relief to {@code c} against town {@code town}, nearest first, with how many each. */
    public static List<Sender> senders(MinecraftServer server, RivalCity c, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        RivalActs.Data acts = RivalActs.Data.get(server);
        long today = WorldClock.day(server);
        long online = TownSavedData.get(server).onlineDays(town);
        List<Sender> out = new ArrayList<>();
        for (RivalCity o : data.all()) {
            if (o.id().equals(c.id()) || !o.placed() || !o.dim().equals(c.dim()) || dev.primordia.neoforge.civ.rival.LowCities.is(o)) continue;
            boolean partners = acts.partner(c.id()).filter(o.id()::equals).isPresent() || acts.partner(o.id()).filter(c.id()::equals).isPresent();
            boolean absorbed = acts.absorbedBy(c.id()).filter(o.id()::equals).isPresent() || acts.absorbedBy(o.id()).filter(c.id()::equals).isPresent();
            if (!SiegeRules.allied(partners, absorbed, o.species().equals(c.species()))) continue;
            boolean held = data.standingsOf(o.id()).stream().anyMatch(CityStanding::holds);
            boolean treaty = dev.primordia.neoforge.civ.rival.Dealings.treaty(server, o.id(), town) || data.existing(o.id(), town).map(CityStanding::holds).orElse(false);
            double d = data.rings().neighbours(o, c);
            if (!SiegeRules.sends(held, Sieges.Data.get(server).on(o.id()).isPresent(), treaty, o.guards(today), d)) continue;
            out.add(new Sender(o, SiegeRules.relief(o.guards(today)), d));
        }
        out.sort(java.util.Comparator.comparingDouble(Sender::distance));
        List<Sender> capped = new ArrayList<>();
        int left = SiegeRules.RELIEF_CAP;
        for (Sender s : out) {
            if (left <= 0) break;
            int n = Math.min(left, s.count());
            capped.add(new Sender(s.city(), n, s.distance()));
            left -= n;
        }
        return capped;
    }

    public record Sender(RivalCity city, int count, double distance) {}

    /** The line a declaration adds: who will come to the city's aid. */
    static String warning(List<Sender> senders) {
        if (senders.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        int total = 0;
        for (Sender s : senders) { names.add(s.city().name()); total += s.count(); }
        return " Its allies " + String.join(" and ", names) + " will send " + total + " relief, "
                + SiegeRules.RELIEF_DELAY / SiegeRules.MINUTE + " minutes after the alarm. A treaty with them keeps them out.";
    }

    /** Each second of a fighting night: once the delay has passed, the relief arrives. */
    static void tick(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, long now) {
        if (n.reliefDone) return;
        if (n.reliefAt == 0) { n.reliefAt = now + SiegeRules.RELIEF_DELAY; return; }
        if (now < n.reliefAt || !level.isLoaded(g.hall())) return;
        n.reliefDone = true;
        for (Sender r : senders(server, c, t.id())) {
            SiegeRules.Gate gate = g.door(SiegeRules.gateToward(r.city().x() - c.x(), r.city().z() - c.z()));
            int came = CityGuards.relief(level, c, r.city(), g, n, gate, r.count());
            if (came > 0) Sieges.tell(server, t, Notify.text("civ.relief.relief_from_reach_gate", came, r.city().name(), gate.name().toLowerCase(), c.name()).withStyle(ChatFormatting.RED));
        }
    }
}
