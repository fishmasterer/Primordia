package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.Troubles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * Heroes who are sent to a rival city to put a trouble of its people right (docs/city-troubles.md): they take goods along that the
 * town's fund pays for, are away for some days, and may fail. The rules are {@link CityTroubles}'.
 */
final class Helpers {
    private Helpers() {}

    /** Why a hero can't be sent now, a key under {@code civ.heroes.duty.stop}, or "". */
    static String stop(ServerPlayer p, Hero h, UUID city, CityTroubles.Kind k) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null) return "no_town";
        if (!k.goods() || Troubles.asked(p.server, city, t, k).isEmpty()) return "no_trouble";
        if (!Money.spends(p, t.id())) return "steward";
        if (h.duty().kind().leads()) return "leads";
        if (h.duty().kind() == Duty.Kind.CARAVAN) return "caravan";
        if (h.duty().kind() == Duty.Kind.HELP) return "helps";
        if (h.duty().errand().isPresent()) return "sent";
        if (h.duty().kind() == Duty.Kind.GOVERN) return "governs";
        if (Fainting.recovers(p.server, p.getUUID(), h.id())) return "hurt";
        if (Money.fund(p.server, t.id()) < Troubles.price(p.server)) return "fund";
        return Captains.away(p.server, h) || Governance.body(p, h) != null ? "" : "not_with_you";
    }

    static boolean send(ServerPlayer p, Hero h, Town t, Duty d) {
        CityTroubles.Kind k = d.trouble().orElse(null);
        RivalCity c = RivalCityData.get(p.server).get(d.of()).orElse(null);
        if (k == null || c == null || !stop(p, h, c.id(), k).isEmpty() || !Governance.leaves(p, h)) return false;
        Money.charge(p.server, t.id(), Troubles.price(p.server), MoneyRules.MISSION);
        int days = CityTroubles.days(h.level(k.skill));
        Heroes.duty(p.server, h.id(), Duty.help(c.id(), k, (int) WorldClock.day(p.server) + days));
        Notify.event(p, "town", "civ.troubles.hero.sent", h.name(), c.name(), days);
        return true;
    }

    /** Every few seconds, for a hero whose player is on: whether they are done. */
    static void look(ServerPlayer p, Hero h) {
        MinecraftServer server = p.server;
        if (h.duty().kind() != Duty.Kind.HELP || WorldClock.day(server) < h.duty().z()) return;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        CityTroubles.Kind k = h.duty().trouble().orElse(null);
        String city = RivalCityData.get(server).get(h.duty().of()).map(RivalCity::name).orElse("");
        Optional<Boolean> how = t == null || k == null ? Optional.empty() : Troubles.hero(server, h.duty().of(), k, t, h.name(), h.level(k.skill));
        if (how.isEmpty()) Notify.event(p, "town", "civ.troubles.hero.late", h.name(), city);
        else {
            if (!how.get()) Notify.event(p, "town", "civ.troubles.hero.failed", h.name(), city);
            Heroes.learn(server, h.id(), k.skill, how.get() ? HeroRules.DAY : HeroRules.DAY / 2);
        }
        Heroes.get(server, h.id()).ifPresent(x -> back(server, x));
    }

    /** They come back from there, done or not. */
    static void back(MinecraftServer server, Hero h) {
        RivalCity c = RivalCityData.get(server).get(h.duty().of()).orElse(null);
        if (c == null) Heroes.duty(server, h.id(), Duty.NONE);
        else Captains.back(server, h, c.dim(), c.x(), c.z());
    }
}
