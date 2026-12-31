package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivLesson;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.look.Dress;
import dev.primordia.neoforge.civ.CivLessons;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.AtlasPlacePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** What the Atlas shows close by a city: who leads it, and what the town can do to win it. */
public final class AtlasPlaces {
    private AtlasPlaces() {}

    /** A player goes up to the city at (x, z) on their Atlas. Nothing is told of one their town hasn't met. */
    public static void look(ServerPlayer p, int x, int z) {
        view(p, x, z).ifPresent(v -> Net.send(p, v));
    }

    public static Optional<AtlasPlacePayload> view(ServerPlayer p, int x, int z) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        return t == null ? Optional.empty() : at(p.server, t, x, z).map(c -> of(p, t, c));
    }

    /** The way a player means to win the city at (x, z) by. Only the tracker goes by it. */
    public static void pick(ServerPlayer p, int x, int z, String way) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null) return;
        for (Bar b : Bar.values()) if (b.name().equals(way)) at(p.server, t, x, z).ifPresent(c -> CivLessons.pick(p, c.id(), b));
    }

    /** They have been round a city's three places, or had enough of it. */
    public static void walked(ServerPlayer p) {
        if (CivLessons.walks(p, CivLesson.CITY)) CivLessons.walked(p, CivLesson.CITY);
    }

    /** The city at (x, z) that a town has met. */
    private static Optional<RivalCity> at(MinecraftServer server, Town t, int x, int z) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || c.x() != x || c.z() != z || !c.dim().equals(t.hall().dim()) || !Civilizations.knows(data, id, t)) continue;
            return Optional.of(c);
        }
        return Optional.empty();
    }

    private static AtlasPlacePayload of(ServerPlayer p, Town t, RivalCity c) {
        MinecraftServer server = p.server;
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = RivalCityData.get(server).standing(c.id(), t.id(), online);
        int relation = RivalCities.relation(server, c, t);
        CitySheet sheet = CitySheet.of(c, WorldClock.day(server), Safety.of(server, c));
        String title = Civilizations.chief(server, c);
        AtlasView.Cap cap = AtlasView.loyaltyCap(relation, RivalCities.heldByAnother(server, c.id(), t.id()));
        return new AtlasPlacePayload(c.x(), c.z(), Leaders.name(server, c.id()), title,
                SpeciesRegistry.get(server).find(c.species()).map(k -> k.body()),
                Dress.pack(title.startsWith("Ruler") ? Dress.Job.RULER : Dress.Job.LORD, Civilizations.colour(server, c), Civilizations.look(server, c.id())),
                AtlasView.who(c.size().displayName, c.people(), under(server, t, c)),
                CitySheet.known(s, relation, online) ? AtlasView.guards(sheet.garrison()) : AtlasView.garrison(sheet.strength()),
                "Sells " + RivalCityWorld.itemName(c.speciality()).toLowerCase(Locale.ROOT),
                s.holds() ? List.of() : List.of(AtlasView.next(Bar.TRADE, s, c.people()), AtlasView.next(Bar.SWAY, s, c.people()), AtlasView.next(Bar.FORCE, s, c.people())),
                cap.value() < RivalCityRules.JOIN && !s.holds() ? AtlasView.limit(cap.value(), relation) : "",
                s.holds() ? Optional.empty() : WaysIn.doors(server, c.id(), t.id()), !s.holds() && CivLessons.walks(p, CivLesson.CITY), CivLessons.picked(p, c.id()));
    }

    /** Whom it answers to: a town that holds it, or its civilization's capital if the town has met that. */
    private static String under(MinecraftServer server, Town t, RivalCity c) {
        Optional<Town> holder = RivalActs.holder(server, c.id());
        if (holder.isPresent()) return holder.get().name();
        return Civilizations.of(server, c.id()).filter(v -> !v.alone() && !v.capital().equals(c.id())).flatMap(v -> RivalCityData.get(server).get(v.capital()))
                .filter(k -> Civilizations.knows(RivalCityData.get(server), k.id(), t)).map(RivalCity::name).orElse("");
    }
}
