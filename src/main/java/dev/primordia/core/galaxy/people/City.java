package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;

import java.util.ArrayList;
import java.util.HashMap;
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
 * @param engines  wall engines standing, up to {@link CityRules#ENGINES}
 * @param wall     how much of its wall stands, 0 to {@link CityRules#WHOLE}
 * @param y        the ground of its square once it is built, or {@link #UNBUILT}
 * @param rows     how many rows of its plan are down while it is being built, or {@link #DONE}
 * @param seen     teams that have seen it
 * @param memories what it remembers of each team, oldest first
 */
public record City(int index, int x, int z, int founder, int nation, String name, CitySize size, int wealth, int garrison, int engines,
                   int wall, int y, int rows, List<String> seen, Map<String, List<Memory>> memories) {
    /** {@link #y} of a city with no blocks yet, and {@link #rows} of one that is all there. */
    public static final int UNBUILT = Integer.MIN_VALUE, DONE = -1;

    public City {
        seen = List.copyOf(seen);
        memories = Map.copyOf(memories);
    }

    public boolean started() {
        return y != UNBUILT;
    }

    public boolean built() {
        return started() && rows == DONE;
    }

    public City builtTo(int groundY, int rowsDown) {
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, groundY, rowsDown, seen, memories);
    }

    /** The same city in another nation's hands: it is painted over in that nation's colour, so its rows are laid again. */
    public City withNation(int n) {
        return new City(index, x, z, founder, n, name, size, wealth, garrison, engines, wall, y, started() ? 0 : rows, seen, memories);
    }

    /** The same city under another number, of nations numbered afresh. */
    City numbered(int i, int founder, int nation) {
        return new City(i, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, seen, memories);
    }

    /** The same city with these numbers, each kept within what a city can have. */
    public City with(int wealth, int garrison, int engines, int wall) {
        return new City(index, x, z, founder, nation, name, size, clamp(wealth, CityRules.MOST_WEALTH), clamp(garrison, CityRules.garrison(size)),
                clamp(engines, CityRules.ENGINES), clamp(wall, CityRules.WHOLE), y, rows, seen, memories);
    }

    public City seenBy(String team) {
        if (seen.contains(team)) return this;
        List<String> s = new ArrayList<>(seen);
        s.add(team);
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, s, memories);
    }

    /** Remembers something a team did; one of a kind a day, so staying over a city is one panic and not many. */
    public City remember(String team, Memory m) {
        List<Memory> had = memories.getOrDefault(team, List.of());
        if (had.stream().anyMatch(o -> o.kind().equals(m.kind()) && o.day() == m.day())) return this;
        List<Memory> now = new ArrayList<>(had);
        now.add(m);
        while (now.size() > CityRules.REMEMBERED) now.remove(0);
        Map<String, List<Memory>> all = new HashMap<>(memories);
        all.put(team, List.copyOf(now));
        return new City(index, x, z, founder, nation, name, size, wealth, garrison, engines, wall, y, rows, seen, all);
    }

    public boolean remembers(String team, String kind) {
        return memories.getOrDefault(team, List.of()).stream().anyMatch(m -> m.kind().equals(kind));
    }

    /** How the city feels about a team: everything it remembers of it, together. */
    public int mood(String team) {
        return memories.getOrDefault(team, List.of()).stream().mapToInt(Memory::weight).sum();
    }

    private static int clamp(int v, int most) {
        return Math.max(0, Math.min(most, v));
    }
}
