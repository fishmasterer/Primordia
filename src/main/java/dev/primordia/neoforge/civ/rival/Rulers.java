package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.journal.RulersPage;
import dev.primordia.core.journal.RulersPage.Foe;
import dev.primordia.core.journal.RulersPage.Kind;
import dev.primordia.core.journal.RulersPage.Place;
import dev.primordia.core.journal.RulersPage.Whereabouts;
import dev.primordia.core.look.Dress;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who leads whom, for the Journal's Rulers tab (docs/leaders.md, "Looking them up"): read from what the leaders, civilizations, wars and
 * castles keep, and never saved. A town reads of the civilizations it has met a city of and of who leads the cities it has met. Of the rest it
 * is told only how many there are.
 */
public final class Rulers {
    private Rulers() {}

    /** The pages of the player's town; none without a town. */
    public static RulersPage page(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> page(p.server, t)).orElse(RulersPage.NONE);
    }

    static RulersPage page(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> led = WarMaps.known(data, data.atlas(t.id()), t).stream().filter(c -> leads(server, c)).toList();
        List<RulersPage.Realm> realms = new ArrayList<>();
        for (Civilization v : Civilizations.all(server)) if (met(data, v, t)) realms.add(realm(server, t, v, led));
        // A lord without a city is known with the city they live at.
        List<RulersPage.Leader> leaders = new ArrayList<>(led.stream().map(c -> leader(server, t, c)).toList());
        for (var clan : Clans.landless(server))
            if (led.stream().anyMatch(c -> c.id().equals(Clans.place(server, clan.id())))) Clans.home(server, clan.id()).ifPresent(c -> leaders.add(leader(server, t, c)));
        return new RulersPage(realms, leaders);
    }

    /** Whether a city has a lord or ruler of its own: not while a town holds it or another city took it in. */
    private static boolean leads(MinecraftServer server, RivalCity c) {
        return !c.castle() && RivalActs.free(server, c.id()) && !FreeCities.is(server, c.id()) && !RivalCityData.get(server).isCharter(c.id());
    }

    /** Whether a town knows of a civilization. One that was never more than one city is only that city. */
    private static boolean met(RivalCityData data, Civilization v, Town t) {
        return v.members().size() + v.lost().size() > 1 && !(WarMaps.known(data, v.cities(), t).isEmpty() && WarMaps.known(data, v.lost(), t).isEmpty());
    }

    private static RulersPage.Realm realm(MinecraftServer server, Town t, Civilization v, List<RivalCity> led) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> met = WarMaps.known(data, v.cities(), t);
        List<Place> places = new ArrayList<>();
        for (RivalCity c : met) places.addAll(places(server, c, c.id().equals(v.capital()), leader(led, c.id())));
        return new RulersPage.Realm(v.id().toString(), v.name(), v.colour() & 0xFFFFFF, v.fallen(), v.fallen() ? "" : leader(led, v.capital()), places, v.members().size() - met.size(),
                WarMaps.known(data, v.lost(), t).stream().map(RivalCity::name).toList(), v.fallen() ? RulersPage.Wars.NONE : wars(server, t, RealmWars.side(server, v.capital())),
                v.fallen() ? List.of() : partners(server, t, RealmWars.side(server, v.capital())),
                v.fallen() ? List.of() : dev.primordia.neoforge.civ.war.RealmPacts.ally(server, v.capital()).flatMap(a -> known(server, t, a)).map(Foe::name).stream().toList(), v.fallen() ? "" : WarMaps.agreed(server, v, met, t));
    }

    private static String leader(List<RivalCity> led, UUID city) {
        return led.stream().anyMatch(c -> c.id().equals(city)) ? city.toString() : "";
    }

    /** A city, and the castles its lord holds, which a town knows with the city as on its Atlas. */
    private static List<Place> places(MinecraftServer server, RivalCity c, boolean capital, String leader) {
        List<Place> out = new ArrayList<>(List.of(new Place(c.name(), capital ? Kind.CAPITAL : Kind.CITY, leader)));
        for (RivalCity k : Castles.of(server, c.id())) out.add(new Place(k.name(), Kind.CASTLE, leader));
        return out;
    }

    private static RulersPage.Leader leader(MinecraftServer server, Town t, RivalCity c) {
        Leader l = Leaders.of(server, c.id()).orElseThrow();
        boolean landless = Clans.of(server, c.id()).isPresent();
        Optional<Civilization> in = Civilizations.of(server, c.id()).filter(v -> v.members().size() + v.lost().size() > 1);
        String rules = in.filter(v -> v.capital().equals(c.id())).flatMap(Civilization::title).orElse("");
        var kind = SpeciesRegistry.get(server).find(c.species());
        List<String> why = RivalCities.feeling(server, c, t), agreed = new ArrayList<>(Dealings.lines(server, c, t));
        // Which cities stand together is the civilization's page.
        Civilizations.line(server, c, t).ifPresent(line -> agreed.remove(line + "."));
        return new RulersPage.Leader(c.id().toString(), l.name(), rules, c.name(), in.map(v -> v.id().toString()).orElse(""), l.trait().displayName, l.trait().description,
                kind.map(s -> s.name()).orElse(""), kind.map(s -> s.body()), Dress.pack(rules.isEmpty() ? Dress.Job.LORD : Dress.Job.RULER, Civilizations.colour(server, c), Civilizations.look(server, c.id())),
                RivalCities.relation(server, c, t), why.subList(1, why.size()), agreed, landless ? List.of() : places(server, c, !rules.isEmpty(), ""), wars(server, t, RealmWars.side(server, c.id())),
                l.hiding() ? Whereabouts.HIDING : Roamers.away(server, c.id()) ? Whereabouts.ROADS : Whereabouts.HOME, l.since() == 0 ? -1 : l.since(), l.family(),
                new RulersPage.House(landless, (int) Clans.standing(server, c.id()).sway()));
    }

    // ---- wars -------------------------------------------------------------------------------------------------------

    private static RulersPage.Wars wars(MinecraftServer server, Town t, UUID side) {
        List<Foe> foes = new ArrayList<>();
        int unmet = 0;
        for (Wars.War w : RealmWars.enabled() ? RealmWars.state(server).of(side) : List.<Wars.War>of()) {
            Optional<Foe> f = known(server, t, w.other(side));
            if (f.isPresent()) foes.add(f.get());
            else unmet++;
        }
        return new RulersPage.Wars(foes, unmet);
    }

    /** A side by name, if the town knows it: its own, another town's that it has met, a civilization or a city alone. */
    private static Optional<Foe> known(MinecraftServer server, Town t, UUID side) {
        RivalCityData data = RivalCityData.get(server);
        String name = TradeAgreements.name(server, side);
        if (TownSides.is(server, side)) {
            UUID all = TownSides.id(server, side); // allies fight as one, but each trades for itself
            if (TownSides.id(server, t.id()).equals(all)) return Optional.of(new Foe(name, "", true));
            boolean seen = TownSides.of(server, all).stream().flatMap(s -> s.towns().stream()).anyMatch(o -> data.metTowns(t.id()).contains(o.id()));
            return seen ? Optional.of(new Foe(name, "", false)) : Optional.empty();
        }
        Optional<Civilization> v = Civilizations.all(server).stream().filter(x -> x.id().equals(side)).findFirst();
        if (v.isPresent() && v.get().members().size() + v.get().lost().size() > 1) return met(data, v.get(), t) ? Optional.of(new Foe(name, side.toString(), false)) : Optional.empty();
        UUID city = v.map(Civilization::capital).orElse(side);
        return data.get(city).filter(c -> Civilizations.knows(data, city, t)).map(c -> new Foe(c.name(), city.toString(), false));
    }

    /** Whom a side trades with by agreement, of those the town knows. */
    private static List<String> partners(MinecraftServer server, Town t, UUID side) {
        return TradeAgreements.with(server, side).stream().map(o -> known(server, t, o)).flatMap(Optional::stream).map(Foe::name).toList();
    }
}
