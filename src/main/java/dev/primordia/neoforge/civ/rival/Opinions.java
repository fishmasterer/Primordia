package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.faction.Side;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.faction.RelationsData;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What nations think of a town: one number for each pair, -100 to 100, 10 for a point of Spore's (the Civilization remaster's
 * "Standing"). A civilization is one nation however many cities it has, and is known by its own id, which stays when its capital
 * moves. A city in none is a nation of one, as is one that a town holds. A castle thinks what its lord's city does.
 *
 * <p>What a single city adds to it, such as its trait or that the town holds land close by, is {@link RivalCities#standing}.
 */
public final class Opinions {
    private Opinions() {}

    /** The nation a city, castle, lord or civilization speaks for. */
    static UUID nation(MinecraftServer server, UUID who) {
        return Races.nation(server, dev.primordia.neoforge.civ.war.Clans.place(server, Civilizations.lordly(server, who)));
    }

    /** Whether two cities think as one. */
    public static boolean same(MinecraftServer server, UUID a, UUID b) {
        return nation(server, a).equals(nation(server, b));
    }

    /** What the nation of {@code who}, a city's id or a civilization's, thinks of a town. */
    public static int of(MinecraftServer server, UUID who, UUID town) {
        gather(server);
        return Relations.get(server, Side.town(town), Side.nation(nation(server, who))).meter();
    }

    /** It thinks so much more of a town, or less. */
    public static void change(MinecraftServer server, UUID who, UUID town, int by) {
        gather(server);
        Relations.change(server, Side.town(town), Side.nation(nation(server, who)), by);
    }

    /** One of these cities for each nation, in their order, and none of the nation of {@code but}: a deed counts once with each. */
    public static List<UUID> apiece(MinecraftServer server, Collection<UUID> cities, UUID but) {
        Set<UUID> had = new HashSet<>(Set.of(nation(server, but)));
        return cities.stream().filter(c -> had.add(nation(server, c))).toList();
    }

    /**
     * Before 0.46 every city had a number of its own. A nation starts with the average of those its cities had, those that never met
     * the town left out. It happens the first time anybody asks, since who is in which civilization is another file.
     */
    static void gather(MinecraftServer server) {
        RelationsData data = Relations.data(server);
        if (!data.perCity()) return;
        data.gathered(); // first: who a nation is may ask what it thinks
        Map<UUID, List<Side>> nations = new LinkedHashMap<>();
        for (Side s : data.sides(Side.CITY)) nations.computeIfAbsent(nation(server, UUID.fromString(s.id())), k -> new ArrayList<>()).add(s);
        nations.forEach((n, cities) -> {
            data.gather(Side.nation(n), cities, false);
            cities.forEach(c -> Relations.forget(server, c));
        });
    }

    /**
     * Cities have gone from one civilization to another. One that is on its own from now on, or in a new civilization, thinks what the
     * one it left did; several that make a new one think the average. A civilization that was there already keeps its own mind.
     */
    static void moved(MinecraftServer server, List<Civilization> before, List<Civilization> now) {
        RelationsData data = Relations.data(server);
        Map<UUID, UUID> was = in(before), is = in(now);
        Set<UUID> cities = new java.util.LinkedHashSet<>(was.keySet());
        cities.addAll(is.keySet());
        Map<UUID, Set<Side>> from = new LinkedHashMap<>();
        List<UUID> joined = new ArrayList<>();
        for (UUID c : cities) {
            UUID a = was.getOrDefault(c, c), b = is.getOrDefault(c, c);
            if (a.equals(b)) continue;
            from.computeIfAbsent(b, k -> new java.util.LinkedHashSet<>()).add(Side.nation(a));
            if (a.equals(c)) joined.add(c);
        }
        from.forEach((n, sides) -> data.gather(Side.nation(n), List.copyOf(sides), cities.contains(n)));
        joined.forEach(c -> Relations.forget(server, Side.nation(c)));
    }

    private static Map<UUID, UUID> in(List<Civilization> all) {
        Map<UUID, UUID> out = new LinkedHashMap<>();
        for (Civilization c : all) for (UUID city : c.cities()) out.putIfAbsent(city, c.id());
        return out;
    }

    /** A castle has lost its lord to a town: it thinks what they did, from here on for itself. */
    static void apart(MinecraftServer server, UUID castle) {
        gather(server);
        Relations.data(server).gather(Side.nation(castle), List.of(Side.nation(nation(server, castle))), true);
    }

    /** These cities had a number of their own each, as in a world from before (tests). */
    public static void forTestsOld(MinecraftServer server, UUID town, Map<UUID, Integer> cities) {
        cities.forEach((c, n) -> Relations.change(server, Side.town(town), Side.city(c), n));
        Relations.data(server).forTestsPerCity();
    }
}
