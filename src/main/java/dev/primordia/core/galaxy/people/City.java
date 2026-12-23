package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Memory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One city of a planet's people (docs/planet-peoples.md, "Cities"). What it is and has is the planet's and the same for
 * every team; what it remembers is kept by team. Its blocks, its citizens and its carts are views of this.
 *
 * @param index    its place among the planet's cities, from 0
 * @param x        the middle of its square
 * @param founder  the nation that built it, an index into {@link Cities#nations}: its look, which stays
 * @param nation   the nation that holds it now: its colour, which changes with it
 * @param size     how big it is built: a nation's first city is a walled {@link CitySize#CITY}, the others towns
 * @param wealth   what its work and trade have made, up to {@link CityRules#MOST_WEALTH}
 * @param garrison its guards, up to {@link CityRules#garrison}
 * @param engines  wall engines standing, up to {@link CityRules#engines}
 * @param wall     how much of its wall stands, 0 to {@link CityRules#WHOLE}
 * @param y        the ground of its square once it is built, or {@link #UNBUILT}
 * @param rows     how many rows of its plan are down while it is being built, or {@link #DONE}
 * @param seen     teams that have seen it
 * @param memories what it remembers of each team, by team and then by kind ({@link PeopleMemory}), as a camp does
 * @param book     its dealings with each team, and tribute owed ({@link CityBook})
 */
public record City(int index, int x, int z, int founder, int nation, String name, CitySize size, int wealth, int garrison, int engines,
                   int wall, int y, int rows, List<String> seen, Map<String, Map<String, Memory>> memories, CityBook book) {
    /** {@link #y} of a city with no blocks yet, and {@link #rows} of one that is all there. */
    public static final int UNBUILT = Integer.MIN_VALUE, DONE = -1;

    public City {
        seen = List.copyOf(seen);
        memories = Map.copyOf(memories);
        if (book == null) book = CityBook.EMPTY;
    }

    public boolean started() {
        return y != UNBUILT;
    }

    public boolean built() {
        return started() && rows == DONE;
    }

    public City builtTo(int groundY, int rowsDown) {
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, groundY, rowsDown, seen, memories, book);
    }

    /** The same city in another nation's hands: it is painted over in that nation's colour, so its rows are laid again. */
    public City withNation(int n) {
        return new City(index, x, z, founder, n, name, size, wealth, garrison, engines, wall, y, started() ? 0 : rows, seen, memories, book);
    }

    /** The same city under another number, of nations numbered afresh. */
    City numbered(int i, int founder, int nation) {
        return new City(i, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, seen, memories, book);
    }

    /** The same city, bigger: it is laid again over what stands. */
    public City grown(CitySize bigger) {
        return new City(index, x, z, founder, nation, name, bigger, wealth, garrison, CityRules.engines(bigger), wall, y, started() ? 0 : rows, seen, memories, book);
    }

    /** The same city with these numbers, each kept within what a city can have. */
    public City with(int wealth, int garrison, int engines, int wall) {
        return new City(index, x, z, founder, nation, name, size, clamp(wealth, CityRules.MOST_WEALTH), clamp(garrison, CityRules.garrison(size)),
                clamp(engines, CityRules.engines(size)), clamp(wall, CityRules.WHOLE), y, rows, seen, memories, book);
    }

    public City withBook(CityBook b) {
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, seen, memories, b);
    }

    /** The same city with one team's dealings changed. */
    public City deal(String team, java.util.function.UnaryOperator<CityBook.Deal> change) {
        return withBook(book.deal(team, change));
    }

    public City seenBy(String team) {
        if (seen.contains(team)) return this;
        List<String> s = new ArrayList<>(seen);
        s.add(team);
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, s, memories, book);
    }

    /** Remembers something a team did, as far as the kind's row lets it; a kind that counts once a day does so. */
    public City remember(String team, String kind, long day) {
        return remember(team, kind, 1, day);
    }

    /** {@link #remember(String, String, long)} of an event of this size: a gift's worth, or a side taken's half of the good it answers. */
    public City remember(String team, String kind, double size, long day) {
        Map<String, Memory> m = new LinkedHashMap<>(of(team));
        Memories.add(m, kind, PeopleMemory.row(kind), size, day, "");
        return withMemories(team, m);
    }

    /** The same city with these kinds of what it remembers of a team forgotten. */
    public City forget(String team, java.util.Set<String> kinds) {
        return withMemories(team, dev.primordia.core.voyage.FriendlyTools.wiped(of(team), kinds));
    }

    /** The same city with this of a team, or nothing of it. */
    City withMemories(String team, Map<String, Memory> m) {
        Map<String, Map<String, Memory>> all = new HashMap<>(memories);
        if (m.isEmpty()) all.remove(team);
        else all.put(team, Map.copyOf(m));
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, seen, all, book);
    }

    /** What it remembers of a team, by kind. */
    public Map<String, Memory> of(String team) {
        return memories.getOrDefault(team, Map.of());
    }

    public boolean remembers(String team, String kind) {
        return of(team).containsKey(kind);
    }

    /** How the city feels about a team, -100 to 100: everything it remembers of it, together. */
    public int mood(String team) {
        return Memories.total(0, of(team).values());
    }

    private static int clamp(int v, int most) {
        return Math.max(0, Math.min(most, v));
    }
}
