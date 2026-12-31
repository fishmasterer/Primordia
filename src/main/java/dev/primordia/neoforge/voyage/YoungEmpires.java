package dev.primordia.neoforge.voyage;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.PeopleLook;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.mind.Means;
import dev.primordia.core.voyage.mind.Quirk;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Empires that begin in this world ({@link YoungEmpire}): a planet's people reach space, by themselves or by a
 * town's Monolith, and take a star. They are neutral to every town but the one that raised them, which is their ally.
 */
public final class YoungEmpires {
    private YoungEmpires() {}

    /**
     * Whether somebody else has a colony or claimed land on a planet, whom a player's town may not do this to: a town
     * at war with theirs doesn't count while the server's PvP is on.
     */
    public static boolean othersLive(ServerPlayer p, UUID town, String planet) {
        MinecraftServer server = p.server;
        boolean fights = PrimordiaConfig.creaturePvp() && server.isPvpAllowed();
        Predicate<UUID> other = t -> !t.equals(town) && !(fights && Relations.atWar(server, Side.town(town), Side.town(t)));
        if (Climates.colonies(server, planet).stream().anyMatch(o -> other.test(o.town()))) return true;
        var map = Claims.map(server);
        return map.owners().stream().filter(o -> !o.kind().equals(Claimant.SETTLEMENT) || other.test(o.id())).flatMap(o -> map.chunksOf(o).stream())
                .anyMatch(c -> c.dim().equals(planet) && !Claims.may(server, p.getUUID(), c, ClaimAction.PLACE));
    }

    /**
     * A planet's people begin their empire, once.
     *
     * @param raised the side of the town whose Monolith it was, or ""
     */
    public static Optional<YoungEmpire> found(MinecraftServer server, PlanetPeople p, City from, Cities.Nation nation, String raised) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.young.stream().anyMatch(y -> y.planet().equals(p.planet()))) return Optional.empty();
        Galaxy g = Galaxies.galaxy(server);
        OptionalInt star = PlanetId.ofDimension(p.planet()).map(StarPlanets::star).orElse(OptionalInt.empty());
        StarWars.peopleRise(server, p.planet());
        Set<Integer> taken = new HashSet<>(EmpireRealms.holders(server).keySet());
        EmpireRealms.colonies(server, (at, town) -> taken.add(at));
        Optional<Integer> home = YoungEmpire.home(g, star.orElse(g.home().address()), taken);
        if (home.isEmpty()) return Optional.empty(); // every star is somebody's: they stay on their planet
        Set<String> names = EmpireRealms.everyone(server).values().stream().map(Empire::name).collect(Collectors.toSet());
        int colour = DyeColor.byName(nation.colour(), DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        YoungEmpire y = YoungEmpire.of(p.planet(), p.seed(), from.name(), nation.trait(), colour, home.get(), raised, WorldClock.day(server), names);
        EmpireRealms.land(server).put(home.get(), y.id());
        d.began(y);
        // Its first ships are the smallest there are.
        d.means.put(y.id(), Means.withArms(Quirk.roll(Empires.seed(server), y.id()), Means.ARMS_MIN, p.seed()));
        d.setDirty();
        Empires.addNews(server, new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_SETTLED, y.id(), "", EmpireLand.STAR + home.get(), WorldClock.day(server)));
        Side.parse(raised).filter(s -> s.is(Side.TOWN)).ifPresent(s -> ally(server, UUID.fromString(s.id()), y));
        // Every town its people had all come to count a friend begins as its ally too (docs/planet-peoples.md, "Dealing with a city").
        for (String team : p.allies())
            if (!team.equals(raised)) Side.parse(team).filter(s -> s.is(Side.TOWN)).ifPresent(s -> friend(server, UUID.fromString(s.id()), y));
        return Optional.of(y);
    }

    /** A town the people were all Friendly with is the young empire's ally from its first day. */
    private static void friend(MinecraftServer server, UUID town, YoungEmpire y) {
        Side a = Side.town(town), e = Empire.side(y.id());
        Empires.relation(server, town, y.id());
        Relation r = Relations.get(server, a, e);
        Relations.restore(server, a, e, r.withStance(Stance.ALLIED, Math.max(1, WorldClock.now(server))));
    }

    /** The town that raised them is their ally from the first day, and every empire it has met hears of it. */
    private static void ally(MinecraftServer server, UUID town, YoungEmpire y) {
        EmpireHails.deed(server, town, EmpireDeeds.UPLIFTED);
        Side a = Side.town(town), e = Empire.side(y.id());
        Empires.relation(server, town, y.id());
        Standing.feel(server, town, y.id(), EmpireDeeds.RAISED_US);
        Relation r = Relations.get(server, a, e);
        Relations.restore(server, a, e, r.withStance(Stance.ALLIED, Math.max(1, WorldClock.now(server))));
        String star = Galaxies.galaxy(server).star(y.home()).map(dev.primordia.core.galaxy.Star::name).orElse("?");
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.monolith.space", y.name(), star);
    }

    /** The body its people have: the ones that live on their planet. */
    static Optional<Genome> body(MinecraftServer server, String empireId) {
        return EmpireRealms.Data.get(server).young.stream().filter(y -> y.id().equals(empireId)).findFirst()
                .flatMap(y -> RuntimePlanets.recipe(server, y.planet()))
                .flatMap(r -> r.character().people().flatMap(pp -> PeopleLook.of(r, pp, PartDataLoader.INSTANCE)));
    }

    /** The young empires of a world, the oldest first. */
    public static java.util.List<YoungEmpire> all(MinecraftServer server) {
        return EmpireRealms.Data.get(server).young;
    }

    /** Undoes one, as if its people had never left. */
    public static void forTestsForget(MinecraftServer server, String planet) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String id = YoungEmpire.id(planet);
        d.young = d.young.stream().filter(y -> !y.planet().equals(planet)).toList();
        d.means.remove(id);
        EmpireRealms.land(server).values().removeIf(id::equals);
        d.setDirty();
    }
}
