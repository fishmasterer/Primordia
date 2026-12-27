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

    /** A city so many dawns later: its voices fill its garrison's empty places unless it was just beaten, and whoever is at home drills. */
    public static RivalCity dawn(MinecraftServer server, RivalCity c, long since) {
        int days = (int) Math.min(since, RivalCityRules.MAX_CATCH_UP_DAYS);
        Genome body = RivalArmies.body(server, c).orElse(null);
        if (days <= 0 || body == null) return c;
        TroopTypes.Fit fit = Garrisons.fit(body, Recruits.land(server, c));
        RivalCity known = c.withGarrison(c.roster().garrison().stream().map(s -> RivalArmies.trooped(server, c, s)).toList());
        int room = dev.primordia.core.civ.rival.Garrisons.room(known);
        return known.withGarrison(dev.primordia.core.civ.rival.Garrisons.dawn(known, days,
                Recruits.give(server, known, room, dev.primordia.core.civ.rival.Garrisons.hiring(known, days) * dev.primordia.core.civ.rival.Garrisons.A_VOICE), fit::next));
    }

    /** Those of these who are the city's own serve it again: it has bought them back. */
    static void back(MinecraftServer server, UUID city, Collection<Squad> who) {
        List<Squad> own = who.stream().filter(s -> s.home().equals(new Claimant(Claimant.CITY, city))).toList();
        RivalCityData data = RivalCityData.get(server);
        if (!own.isEmpty()) data.get(city).ifPresent(c -> data.put(c.withGarrison(dev.primordia.core.civ.rival.Garrisons.with(c, own))));
    }
}
