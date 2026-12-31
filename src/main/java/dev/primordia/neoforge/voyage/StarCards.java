package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.neoforge.voyage.people.PeopleStars;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.people.PlanetPeoplesData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the galaxy map says of winning a star ({@link StarBars}): the bars with each empire, how many ships the player
 * has at their side, and the stars whose cities or people are partly won. Part of {@link Empires#chart}; the client
 * works out each door from the standing it is sent. Only what this player's own town has done is told.
 */
public final class StarCards {
    private StarCards() {}

    /** The bars with an empire the town has met. Trade is -1 without a pact, and Home while its star isn't on the map. */
    static void empire(MinecraftServer server, Map<Integer, Charting.State> known, UUID town, String id, CompoundTag e) {
        e.putInt("Trade", EmpireHails.pact(server, town, id) ? EmpireDeals.bar(server, town, id) : -1);
        e.putInt("Influence", (int) StarInfluence.value(server, town, id));
        e.putBoolean("Gave", StarInfluence.gave(server, town, id));
        EmpireGen.Realm r = EmpireRealms.realms(server).get(id);
        e.putInt("Home", r == null || !known.containsKey(r.home()) ? -1 : r.home());
    }

    /** The rest: ships, cities beaten by star, and peoples won by star. */
    static void rest(ServerPlayer p, CompoundTag t) {
        MinecraftServer server = p.server;
        t.putInt("Ships", ships(p));
        String team = PlanetPeoples.team(server, p.getUUID());
        CompoundTag force = new CompoundTag(), people = new CompoundTag();
        Map<Integer, int[]> cities = new HashMap<>(); // beaten and all, of every world at the star
        var known = Galaxies.known(p);
        for (var of : List.copyOf(PlanetPeoplesData.get(server).get().values())) {
            int star = StarWars.star(server, of.planet());
            if (star < 0 || known.get(star) != Charting.State.CHARTED) continue;
            if (StarWars.builder(server, of.planet()).isPresent()) {
                var all = of.cities().map(c -> c.cities()).orElse(List.of());
                // A city in ruins counts for whoever is there; one that gave up, for the town it gave up to.
                int beaten = (int) all.stream().filter(c -> c.book().ruin() || c.book().owner().filter(team::equals).isPresent()).count();
                cities.merge(star, new int[]{beaten, all.size()}, (a, b) -> new int[]{a[0] + b[0], a[1] + b[1]});
            } else PeopleStars.bar(server, of.planet(), team).filter(n -> n > 0).ifPresent(n -> people.putInt("" + star, Math.max(n, people.getInt("" + star))));
        }
        cities.forEach((star, n) -> { if (n[0] > 0) force.putInt("" + star, StarBars.cities(n[0], n[1])); });
        t.put("Force", force);
        t.put("People", people);
    }

    /** The one number for a player's ships: their own, the allies' that fly with it, and teammates flying at the same star. */
    public static int ships(ServerPlayer p) {
        var mine = Voyage.flown(p).orElse(null);
        if (mine == null) return 0;
        int engineer = 0, gunner = 0;
        if (p.getVehicle() instanceof ShipEntity s) {
            engineer = Berths.pips(s, CrewWork.Job.ENGINEER);
            gunner = Berths.pips(s, CrewWork.Job.GUNNER);
        }
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        int at = Galaxies.at(p).address();
        int mates = town == null ? 0 : (int) EmpireHails.online(p.server, town).stream()
                .filter(q -> q != p && Jumps.piloting(q).isPresent() && Galaxies.at(q).address() == at).count();
        return StarBars.ships(StarBars.strong(mine.design().shipClass(), mine.design().paired(), engineer, gunner), EmpireShips.lent(p).size() + mates);
    }
}
