package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.people.CityDeals;
import dev.primordia.core.galaxy.people.PeopleMood;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.neoforge.voyage.StarWars;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A planet's own people win their star for a town (space-remaster stars.md, section 3): once every camp or city of
 * theirs is Allied with it (the top band, {@code FRIENDLY} in the code), a star no empire and no other town holds is the town's, for as long as they live there.
 */
public final class PeopleStars {
    private PeopleStars() {}

    /** How far a team has won a planet's own people, 0 to 100; empty where there are none, or only an empire's. */
    public static Optional<Integer> bar(MinecraftServer server, String planet, String team) {
        PlanetPeople p = PlanetPeoples.of(server, planet).orElse(null);
        if (p == null || StarWars.builder(server, planet).isPresent()) return Optional.empty();
        if (p.allies().contains(team)) return Optional.of(StarBars.FULL);
        if (p.cities().filter(c -> !c.cities().isEmpty()).isPresent()) {
            var all = p.cities().get().cities();
            return Optional.of(StarBars.people((int) all.stream().filter(c -> CityDeals.band(c, team).atLeast(PeopleMood.Band.FRIENDLY)).count(), all.size()));
        }
        if (p.camps().isEmpty()) return Optional.empty();
        return Optional.of(StarBars.people((int) p.camps().stream().filter(c -> PeopleMood.band(c, team).atLeast(PeopleMood.Band.FRIENDLY)).count(), p.camps().size()));
    }

    /** Whether a planet's own people still live there. */
    public static boolean live(MinecraftServer server, String planet) {
        return PlanetPeoples.of(server, planet).filter(p -> p.camps().stream().anyMatch(c -> c.population() > 0)
                || p.cities().filter(all -> all.cities().stream().anyMatch(c -> !c.book().ruin())).isPresent()).isPresent();
    }

    /** At dawn: every people that is a town's friend for good brings it their star, where nobody has it. */
    public static void dawn(MinecraftServer server) {
        for (PlanetPeople p : List.copyOf(PlanetPeoplesData.get(server).get().values())) if (!p.allies().isEmpty()) join(server, p);
        StarWars.peopleGone(server);
    }

    /** The first of a people's friends that may have their star gets it. */
    static void join(MinecraftServer server, PlanetPeople p) {
        if (!live(server, p.planet()) || StarWars.builder(server, p.planet()).isPresent()) return;
        for (String team : p.allies()) {
            UUID town = Side.parse(team).filter(s -> s.is(Side.TOWN)).map(s -> UUID.fromString(s.id())).orElse(null);
            if (town != null && StarWars.peopleJoin(server, town, p.planet())) return;
        }
    }
}
