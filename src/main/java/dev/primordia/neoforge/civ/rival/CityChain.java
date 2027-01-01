package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.Chain;
import dev.primordia.core.people.People;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.JobBodyData;
import dev.primordia.neoforge.tribe.LowTribes;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the peoples of cities and towns are to each other in the food chain ({@link Chain}, docs/peoples.md). A nation goes by its capital's people, as it
 * thinks as one, and a town by its leader's fighter body, or their own if none is shaped. Worked out from the bodies and never saved.
 */
public final class CityChain {
    private CityChain() {}

    private record City(UUID species, Dwelling home, Genome body, Chain.Kin kin) {}
    private record Folk(long day, Optional<Chain.Kin> kin) {}

    private static final ServerScoped<Map<UUID, City>> CITIES = ServerScoped.of(HashMap::new); // memory-only: worked out again from each capital's species
    private static final ServerScoped<Map<UUID, Folk>> TOWNS = ServerScoped.of(HashMap::new); // memory-only: worked out again from the leader's body once a day
    private static final ServerScoped<Set<UUID>> LIVE = ServerScoped.of(HashSet::new); // memory-only: the cities of game tests that are about their people's bodies

    /** On the game test server only these cities' peoples count: other tests' sums must not hang on which species a city got. */
    public static void forTestsLive(UUID city) { LIVE.get().add(city); }

    /** The town's people are read from its leader's body again now. */
    public static void forTestsForget(UUID town) { TOWNS.get().remove(town); }

    /** Whether what a city's people are like counts at all. */
    static boolean counts(MinecraftServer server, UUID city) {
        return !CityPeople.plain(city) && (!SharedTestWorld.is(server) || LIVE.get().contains(city));
    }

    /** The people a city's nation goes by. */
    public static Optional<Chain.Kin> of(MinecraftServer server, RivalCity city) {
        RivalCity c = RivalCityData.get(server).get(Civilizations.seat(server, Civilizations.lordly(server, city.id()))).orElse(city);
        if (!counts(server, c.id())) return Optional.empty();
        Genome body = SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()).orElse(null);
        if (body == null) return Optional.empty();
        City k = CITIES.get().get(c.id());
        if (k == null || k.body() != body || !k.species().equals(c.species()) || k.home() != c.dwelling())
            CITIES.get().put(c.id(), k = new City(c.species(), c.dwelling(), body, Chain.Kin.of(People.Body.of(body, PartDataLoader.INSTANCE), c.dwelling())));
        return Optional.of(k.kin());
    }

    /** A town's own people, as it was at dawn. */
    public static Optional<Chain.Kin> of(MinecraftServer server, Town t) {
        long today = WorldClock.day(server);
        Folk f = TOWNS.get().get(t.id());
        if (f == null || f.day() != today) TOWNS.get().put(t.id(), f = new Folk(today, body(server, t).map(b -> Chain.Kin.of(People.Body.of(b, PartDataLoader.INSTANCE), home(server, t)))));
        return f.kin();
    }

    private static Optional<Genome> body(MinecraftServer server, Town t) {
        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
        Optional<Genome> own = (leader == null ? Optional.<Genome>empty() : Forms.genome(leader)).or(() -> TribeSavedData.get(server).get(t.id()).map(x -> x.copy().body()));
        return own.map(chief -> JobBodyData.of(server, t.id()).body(Optional.of(JobBodies.Plan.FIGHTER), chief));
    }

    private static Dwelling home(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        return tribe == null || Tribes.levelOf(server, tribe) == null ? Dwelling.LAND : LowTribes.home(Tribes.levelOf(server, tribe), tribe);
    }

    /** How a city's nation lives, which decides how it goes to war. A winged people does it as anybody would, and so does one nothing is known of. */
    public static WayOfLife way(MinecraftServer server, RivalCity c) {
        return of(server, c).map(Chain.Kin::way).orElse(WayOfLife.WING);
    }

    /** What the second city's people is to the first's. */
    public static Chain.Link link(MinecraftServer server, RivalCity us, RivalCity them) {
        return link(of(server, us), of(server, them));
    }

    /** What a town's people is to a city's. */
    public static Chain.Link link(MinecraftServer server, RivalCity us, Town them) {
        Optional<Chain.Kin> ours = of(server, us);
        return ours.isEmpty() ? Chain.Link.NONE : link(ours, of(server, them));
    }

    private static Chain.Link link(Optional<Chain.Kin> a, Optional<Chain.Kin> b) {
        return a.isEmpty() || b.isEmpty() ? Chain.Link.NONE : Chain.between(a.get(), b.get());
    }

    /** What a city holds for or against a town for it, live: none from one the town holds. */
    static Optional<RivalCityRules.Modifier> modifier(MinecraftServer server, RivalCity c, Town t) {
        if (RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::holds).isPresent()) return Optional.empty();
        Chain.Link l = link(server, c, t);
        int feels = Chain.feels(l);
        return feels == 0 ? Optional.empty() : Optional.of(new RivalCityRules.Modifier(says(l), feels));
    }

    /** The same words as {@code primordia.ui.its_people.chain.*}, for the reasons beside a relation, which are plain text. */
    private static String says(Chain.Link l) {
        return switch (l) {
            case HUNTED -> "They fear your kind";
            case HUNTS -> "They see your kind as prey";
            case RIVALS -> "You want the same land";
            case APART -> "You live apart and want different things";
            case NONE -> "";
        };
    }
}
