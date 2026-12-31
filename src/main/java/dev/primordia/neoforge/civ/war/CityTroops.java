package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.TroopTypes;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import net.minecraft.server.MinecraftServer;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** The troops of a rival city from day to day (docs/city-sheet.md). The rules are {@link dev.primordia.core.civ.rival.Garrisons}. */
public final class CityTroops {
    private CityTroops() {}

    /** A city so many dawns later: its voices fill its garrison's empty places unless it is besieged or was just beaten, and whoever is at home drills. */
    public static RivalCity dawn(MinecraftServer server, RivalCity c, long since) {
        int days = (int) Math.min(since, RivalCityRules.MAX_CATCH_UP_DAYS);
        Genome body = RivalArmies.body(server, c).orElse(null);
        boolean besieged = Sieges.shut(server, c.id());
        if (days <= 0 || body == null) return c;
        TroopTypes.Fit fit = Garrisons.fit(body, Recruits.land(server, c));
        RivalCity known = c.withGarrison(c.roster().garrison().stream().map(s -> RivalArmies.trooped(server, c, s)).toList());
        int room = HeldCities.hires(server, known, dev.primordia.core.civ.rival.Garrisons.room(known));
        if (dev.primordia.neoforge.civ.rival.RivalCities.holder(server, c.id()).isEmpty()) room = Math.max(0, Math.min(known.resting() - known.roster().size() - Roamers.patrolling(server, c.id()), days * dev.primordia.core.civ.rival.Garrisons.A_DAWN));
        return known.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(known, days, !besieged && dev.primordia.neoforge.civ.rival.RivalCities.holder(server, c.id()).isEmpty(),
                Recruits.give(server, known, room, (besieged || c.amount(dev.primordia.core.sim.Resource.FOOD) < RivalCityRules.upkeep(c) ? 0 : dev.primordia.core.civ.rival.Garrisons.hiring(known, days)) * dev.primordia.core.civ.rival.Garrisons.A_VOICE), fit::next));
    }

    /** Those of its troops who defend a city, one entry for each, the best trained first: up to {@code n} of those at home who can fight. */
    static List<Squad> defenders(MinecraftServer server, RivalCity c, int n) {
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        List<Squad> out = new java.util.ArrayList<>();
        c.roster().garrison().stream().filter(s -> !c.roster().out(s.id())).sorted(java.util.Comparator.comparing(Squad::rank).reversed())
                .forEach(s -> out.addAll(java.util.Collections.nCopies(s.fit(today), RivalArmies.trooped(server, c, s))));
        return out.subList(0, Math.min(Math.max(0, n), out.size()));
    }

    /** What a city's troops at home are worth together, a Guard being 1. */
    static double strength(MinecraftServer server, RivalCity c) {
        return defenders(server, c, Integer.MAX_VALUE).stream().mapToDouble(s -> s.rank().strength()).sum();
    }

    /** One of its troops fell in a siege: dead, or hurt until a day. */
    static void fell(MinecraftServer server, UUID city, UUID squad, boolean dead, long back) {
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> data.put(c.withRoster(c.roster().fell(squad, dead, dev.primordia.neoforge.clock.WorldClock.day(server), back))));
    }

    /** Those of these who are the city's own serve it again: it has bought them back. */
    static void back(MinecraftServer server, UUID city, Collection<Squad> who) {
        List<Squad> own = who.stream().filter(s -> s.home().equals(new Claimant(Claimant.CITY, city))).toList();
        RivalCityData data = RivalCityData.get(server);
        if (!own.isEmpty()) data.get(city).ifPresent(c -> data.put(c.withGarrison(dev.primordia.core.civ.rival.Garrisons.with(c, own))));
    }

    /** How many of a city's troops would defend it now. */
    public static int forTestsDefenders(MinecraftServer server, UUID city) {
        return defenders(server, RivalCityData.get(server).get(city).orElseThrow(), Integer.MAX_VALUE).size();
    }
}
