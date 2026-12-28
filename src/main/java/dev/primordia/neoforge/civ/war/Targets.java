package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.TargetRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.rival.Castles;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What lords think of the places they could raid or besiege ({@link TargetRules}). Each is looked up when a lord first asks and kept for a
 * minute, for every lord of a war asks about the same ones.
 */
final class Targets {
    private static final int KEPT = 60 * 20;
    private static final ServerScoped<Targets[]> NOW = ServerScoped.of(() -> new Targets[1]); // memory-only: looked up again

    private final MinecraftServer server;
    private final long since;
    private double cities = -1, castles, tribes;
    private final Map<UUID, Double> rich = new HashMap<>();
    private final Map<UUID, List<UUID>> round = new HashMap<>();
    private record Pair(UUID of, UUID on) {}
    private final Map<Pair, Integer> opinions = new HashMap<>();

    private Targets(MinecraftServer server) {
        this.server = server;
        since = WorldClock.now(server);
    }

    static Targets of(MinecraftServer server) {
        Targets[] t = NOW.get();
        long now = WorldClock.now(server);
        if (t[0] == null || now < t[0].since || now - t[0].since > KEPT) t[0] = new Targets(server);
        return t[0];
    }

    static void forget() {
        NOW.get()[0] = null;
    }

    private void averages() {
        if (cities >= 0) return;
        List<RivalCity> all = RivalCityData.get(server).places();
        cities = all.stream().filter(c -> !c.castle()).mapToDouble(c -> Castles.worth(server, c)).average().orElse(0);
        castles = all.stream().filter(RivalCity::castle).mapToDouble(c -> Castles.worth(server, c)).average().orElse(0);
        tribes = all.stream().flatMap(c -> Villages.of(server, c.id()).stream()).mapToInt(RivalTribe::members).average().orElse(0);
    }

    private double rich(RivalCity c) {
        averages();
        return rich.computeIfAbsent(c.id(), k -> TargetRules.rich(Castles.worth(server, c), c.castle() ? castles : cities));
    }

    /** How a place lies for a side that has these lands. */
    private double border(RivalCity c, Collection<UUID> lands) {
        List<UUID> near = round.computeIfAbsent(c.id(), k -> RivalCityData.get(server).places().stream().filter(o -> !o.id().equals(c.id()) && o.dim().equals(c.dim()))
                .sorted(Comparator.comparingDouble((RivalCity o) -> o.distanceTo(c.x(), c.z())).thenComparing(RivalCity::id)).limit(TargetRules.ROUND).map(RivalCity::id).toList());
        return TargetRules.border((int) near.stream().filter(lands::contains).count(), near.size());
    }

    /** What a city thinks of whoever owns another: the players' town that holds it, or its ruler. */
    private int opinion(RivalCity of, RivalCity on) {
        return opinions.computeIfAbsent(new Pair(of.id(), on.id()), k -> RivalActs.holder(server, on.id()).map(t -> RivalCities.relation(server, of, t))
                .orElseGet(() -> RivalMinds.opinion(server, of, on)));
    }

    /** What besieging a place counts for a lord of this city, beside any other as strong and as far off. */
    double siege(RivalCity home, RivalCity c, Collection<UUID> lands) {
        return border(c, lands) * rich(c) * TargetRules.siegeLiking(opinion(home, c)) * TargetRules.temper(home.trait());
    }

    /** The same for raiding one of its tribes, which counts for more to a hungry city. */
    double raid(RivalCity home, RivalCity c, RivalTribe t) {
        averages();
        return TargetRules.richTribe(t.members(), tribes) * TargetRules.poor(home.amount(Resource.FOOD), RivalCityRules.upkeep(home)) * raids(home, c);
    }

    /** And for raiding the city itself, where it has no tribes. */
    double raid(RivalCity home, RivalCity c) {
        return rich(c) * raids(home, c);
    }

    private double raids(RivalCity home, RivalCity c) {
        return TargetRules.raidLiking(opinion(home, c)) * TargetRules.temper(home.trait());
    }
}
