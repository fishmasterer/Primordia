package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.people.PeopleStars;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.people.PlanetPeoplesData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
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

    /** The bars with an empire the town has met, and its headquarters. Trade is -1 without a pact, and Home while its star isn't on the map. */
    static void empire(MinecraftServer server, Map<Integer, Charting.State> known, UUID town, String id, CompoundTag e) {
        boolean pact = EmpireHails.pact(server, town, id);
        e.putInt("Trade", pact ? EmpireDeals.bar(server, town, id) : -1);
        var route = EmpireDeals.route(server, town, id);
        e.putBoolean("Route", route.isPresent());
        e.putInt("TradeDay", (int) Math.round(StarBars.dawn(route, EmpireDeals.jumps(server, id))));
        e.putInt("InfluenceDay", (int) Math.round(StarBars.alliedDay(StarInfluence.gifts(server, id))));
        e.putInt("Influence", (int) StarInfluence.value(server, town, id));
        e.putBoolean("Gave", StarInfluence.gave(server, town, id));
        Empires.get(id).ifPresent(of -> {
            e.putString("Craves", of.craves());
            ListTag fleet = new ListTag(); // the largest of its yard, and the smallest
            var yard = EmpireYards.offers(server, id, of);
            for (int i : new int[]{yard.size() - 1, 0}) fleet.add(StringTag.valueOf(yard.get(i).encode()));
            e.put("Fleet", fleet);
        });
        EmpireGen.Realm r = EmpireRealms.realms(server).get(id);
        e.putInt("Home", r == null || !known.containsKey(r.home()) ? -1 : r.home());
        if (e.getInt("Home") < 0) return;
        HqVisits.form(server, r.home(), id).ifPresent(form -> {
            e.putString("Hq", form.name().toLowerCase(java.util.Locale.ROOT));
            // A star nobody has been to has no name on the map, and its worlds are named after it.
            if (known.get(r.home()) == Charting.State.CHARTED) Galaxies.galaxy(server).star(r.home()).filter(s -> EmpireLand.raisedPlanet(s) >= 0)
                    .ifPresent(s -> e.putString("HqAt", StarPlanets.name(s, EmpireLand.raisedPlanet(s))));
        });
    }

    /** The rest: ships, cities beaten by star, and peoples won by star. */
    static void rest(ServerPlayer p, CompoundTag t) {
        MinecraftServer server = p.server;
        t.putInt("Ships", ships(p));
        t.putInt("Stars", Voyage.town(p).map(own -> SpaceGoals.stars(server, own.id()).size()).orElse(0));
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
        Voyage.town(p).ifPresent(own -> StarFollow.chart(p, own.id(), known, people, t));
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
