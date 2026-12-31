package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.Doors;
import dev.primordia.core.civ.rival.MoveTuning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.war.Defences;
import net.minecraft.server.MinecraftServer;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** How open a city is to a town by each way ({@link WayIn}). */
public final class WaysIn {
    private WaysIn() {}

    /** All three ways, all shut if there is no such city or town. */
    public static Map<Bar, WayIn> of(MinecraftServer server, UUID city, UUID town) {
        Map<Bar, WayIn> out = new EnumMap<>(Bar.class);
        for (Bar b : Bar.values()) out.put(b, WayIn.SHUT);
        doors(server, city, town).ifPresent(d -> out.replaceAll((b, w) -> d.way(b)));
        return out;
    }

    /**
     * How open a place a town holds is to a rival city that would win it, by the same sums: a city, or a player's first town.
     *
     * @param sends the strength it can send there
     */
    public static Map<Bar, WayIn> toRival(MinecraftServer server, UUID target, UUID from, double sends) {
        Map<Bar, WayIn> out = new EnumMap<>(Bar.class);
        for (Bar b : Bar.values()) out.put(b, WayIn.SHUT);
        RivalCity c = RivalCityData.get(server).get(from).orElse(null);
        Town t = TownSavedData.get(server).get(target).or(() -> RivalActs.holder(server, target)).orElse(null);
        if (c == null || t == null) return out;
        int standing = RivalCities.relation(server, c, t);
        out.put(Bar.FORCE, MoveTuning.now().force(sends, RivalMoves.defenders(server, target), standing));
        out.put(Bar.SWAY, WayIn.influence(RivalMoves.lit(server, target)));
        out.put(Bar.TRADE, WayIn.trade(standing));
        return out;
    }

    /** What decides that; empty if there is no such city or town. */
    public static Optional<Doors> doors(MinecraftServer server, UUID city, UUID town) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (c == null || t == null) return Optional.empty();
        var force = Defences.against(server, t, city);
        return Optional.of(new Doors(force.defenders(), (int) force.soldiers(), force.working(), GrandActs.mood(server, c), RivalCities.relation(server, c, t)));
    }
}
