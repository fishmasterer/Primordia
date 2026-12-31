package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.ContestRules;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeRace;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The race for each city ({@link CityRace}): Force, Influence and Trade are one number each for the city, with one leader. What towns do
 * comes through {@link RivalCities#addLoyalty}, which knows the city's trait and the town's standing; what rival nations do comes here.
 */
public final class Races {
    private Races() {}

    /** The id a rival city's side leads by: its civilization's, which stays the same whichever city is its capital, or its own if it is in none. */
    public static UUID nation(MinecraftServer server, UUID city) {
        return Civilizations.of(server, city).map(Civilization::id).orElseGet(() -> Civilizations.lordly(server, city));
    }

    /** Who has a city, by the id they would lead by: the town that holds it, else its nation. */
    public static UUID owner(MinecraftServer server, UUID city) {
        return RivalCities.holder(server, city).orElseGet(() -> nation(server, city));
    }

    /** How a bar stands for a town, in hundredths of a point: above 0 what it leads by, below 0 what somebody else does. */
    public static int stands(MinecraftServer server, UUID city, UUID town, Bar bar) {
        return RivalCityData.get(server).race(city).lead(bar).map(l -> l.who().equals(town) ? l.at() : -l.at()).orElse(0);
    }

    /** What to call whoever leads; empty if they are gone. */
    public static Optional<String> name(MinecraftServer server, UUID who) {
        Optional<Town> t = TownSavedData.get(server).get(who);
        if (t.isPresent()) return t.map(Town::name);
        RivalCityData data = RivalCityData.get(server);
        for (Civilization c : Civilizations.all(server))
            if (c.id().equals(who)) return c.fallen() ? Optional.empty() : c.title().or(() -> data.get(c.capital()).map(RivalCity::name));
        return data.get(who).map(RivalCity::name);
    }

    /**
     * The rival nation {@code who} does something worth {@code hundredths} of a point for a bar at a city that isn't its own. What it
     * leads itself stops at {@link ContestRules#CHALLENGE_CAP}: it can bar the way to a city, but doesn't take it by this.
     */
    public static CityRace.Push push(MinecraftServer server, UUID city, Bar bar, UUID who, int hundredths) {
        RivalCityData data = RivalCityData.get(server);
        CityRace race = data.race(city);
        if (bar == Bar.TRADE && GrandActs.paidOff(server, city, who)) return new CityRace.Push(race, 0, 0, Optional.empty(), false);
        if (who.equals(owner(server, city))) {
            CityRace after = race.defend(bar, hundredths);
            data.setRace(city, after);
            return new CityRace.Push(after, race.lead(bar).map(CityRace.Lead::at).orElse(0) - after.lead(bar).map(CityRace.Lead::at).orElse(0), 0, Optional.empty(), false);
        }
        CityRace.Push p = race.push(bar, who, hundredths, ContestRules.CHALLENGE_CAP * CityRace.POINT);
        data.setRace(city, p.race());
        p.passed().ifPresent(was -> passed(server, city, bar, was, who));
        return p;
    }

    /**
     * {@code town} won over one of the {@code tribes} a city has, once each: by goods for Trade, songs for Influence or a fight for Force. All of
     * them together are about a third of a bar. It does nothing at a city the town holds.
     */
    public static CityRace.Push tribeWon(MinecraftServer server, UUID city, UUID town, Bar bar, int tribes) {
        RivalCityData data = RivalCityData.get(server);
        CityRace race = data.race(city);
        CityRace.Push none = new CityRace.Push(race, 0, 0, Optional.empty(), false);
        RivalCity c = data.get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (c == null || t == null || data.existing(city, town).filter(s -> s.holds()).isPresent() || leadsAnAlly(server, c, bar, town, true)) return none;
        int by = TradeRace.tribe(tribes);
        RivalCities.add(server, c, t, by, LoyaltySource.tribe(bar));
        CityRace after = data.race(city);
        int had = race.at(bar, town), now = after.at(bar, town);
        boolean joined = data.existing(city, town).filter(s -> s.holds()).isPresent();
        int off = race.lead(bar).filter(l -> !l.who().equals(town)).map(l -> Math.min(l.at(), by)).orElse(0);
        return new CityRace.Push(after, off, joined ? CityRace.FULL - had : now - had, race.lead(bar).map(CityRace.Lead::who).filter(w -> !w.equals(town) && now > 0), joined || now >= CityRace.FULL && had < CityRace.FULL);
    }

    /** Whether a town allied with {@code town} leads a bar at a city, so that nothing the town does there counts; with {@code tell} its members are told so. */
    static boolean leadsAnAlly(MinecraftServer server, RivalCity c, Bar bar, UUID town, boolean tell) {
        Optional<Town> ally = RivalCityData.get(server).race(c.id()).lead(bar).map(CityRace.Lead::who).filter(w -> !w.equals(town))
                .flatMap(TownSavedData.get(server)::get).filter(o -> Relations.allied(server, Side.town(o.id()), Side.town(town)));
        if (ally.isPresent() && tell) TownSavedData.get(server).get(town).ifPresent(t -> {
            for (UUID m : RivalCities.members(server, t)) {
                var p = server.getPlayerList().getPlayer(m);
                if (p != null) Notify.bar(p, Notify.Tone.NOTE, "civ.races.ally", ally.get().name(), bar.displayName, c.name());
            }
        });
        return ally.isPresent();
    }

    /** Tells a town that somebody else leads a bar it led, and a town that it leads one now. */
    static void passed(MinecraftServer server, UUID city, Bar bar, UUID was, UUID now) {
        TownSavedData towns = TownSavedData.get(server);
        String at = RivalCityData.get(server).get(city).map(RivalCity::name).orElse("?");
        towns.get(was).ifPresent(t -> Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.races.lost", name(server, now).orElse("?"), bar.displayName, at));
        towns.get(now).ifPresent(t -> Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.races.passed", name(server, was).orElse("?"), bar.displayName, at));
    }

    /** Who else leads which bar at a city, for a town's card: "Aurmark 12". */
    public static Map<Bar, String> others(MinecraftServer server, UUID city, UUID town) {
        Map<Bar, String> out = new LinkedHashMap<>();
        RivalCityData.get(server).race(city).leads().forEach((b, l) -> {
            if (!l.who().equals(town)) name(server, l.who()).ifPresent(n -> out.put(b, n + " " + l.points()));
        });
        return out;
    }

    /** A dawn: nobody who is gone, or who has the city by now, leads there. */
    static void tidy(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        CityRace race = data.race(city);
        if (race.leads().isEmpty()) return;
        UUID owner = owner(server, city);
        data.setRace(city, race.keep(who -> !who.equals(owner) && name(server, who).isPresent()));
    }

    /** Once, in a world from when each town had bars of its own: tells the leader of a town where another was further along. */
    static void tellMoved(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        Map<UUID, List<UUID>> moved = data.takeMoved();
        moved.forEach((town, cities) -> TownSavedData.get(server).get(town).ifPresent(t -> {
            String names = String.join(", ", cities.stream().map(data::get).flatMap(Optional::stream).map(RivalCity::name).toList());
            var said = Notify.text("civ.races.moved", names);
            var p = server.getPlayerList().getPlayer(t.leader());
            if (p != null) p.sendSystemMessage(said);
            else Notices.later(server, List.of(t.leader()), said);
        }));
    }
}
