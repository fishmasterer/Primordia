package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.war.Defences;
import net.minecraft.server.MinecraftServer;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** How open a city is to a town by each way ({@link WayIn}). */
public final class WaysIn {
    private WaysIn() {}

    /** All three ways, all shut if there is no such city or town. */
    public static Map<Bar, WayIn> of(MinecraftServer server, UUID city, UUID town) {
        Map<Bar, WayIn> out = new EnumMap<>(Bar.class);
        for (Bar b : Bar.values()) out.put(b, WayIn.SHUT);
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (c == null || t == null) return out;
        out.put(Bar.FORCE, WayIn.force(Defences.army(server, t), Defences.ofCity(server, city)));
        out.put(Bar.SWAY, WayIn.influence(TownMood.lit(GrandActs.mood(server, c))));
        out.put(Bar.TRADE, WayIn.trade(RivalCities.relation(server, c, t)));
        return out;
    }
}
