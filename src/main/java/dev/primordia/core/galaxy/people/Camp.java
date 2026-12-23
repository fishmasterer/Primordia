package dev.primordia.core.galaxy.people;

import dev.primordia.core.tribe.RivalPersonality.Trait;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One camp of a planet's people (docs/planet-peoples.md): where it stands, who it is, how many live there and what it has
 * to eat. The record is the truth; the members a player sees are a view of it.
 *
 * @param index          its place in the people's list of places (P1's {@code People.places})
 * @param x              its fire
 * @param turn           quarter turns of its plan
 * @param name           a placeholder name
 * @param trait          its temper ({@link Trait}), by seed: how it meets a ship
 * @param room           how many it can hold; babies are born up to this
 * @param population     how many live there now, never below {@link PeopleRules#FLOOR} by hunger or fighting
 * @param food           its food store
 * @param huts           huts standing, of {@link PeopleRules#HUTS}; harm to them is a number, mended over dawns (P5-b)
 * @param tools          tool racks standing, of {@link PeopleRules#TOOLS}
 * @param chiefDownUntil the world day its chief is back on its feet after being beaten (P5-b); 0 when it is well
 * @param built          whether its blocks stand in the world
 * @param hungry         dawns in a row it has been short of food
 * @param lifted         members a ship's beam has taken, by entity id, so one set down again is known
 * @param met            how it met each team's first ship, by team
 * @param seen           teams a player of which has come near it
 * @param memories       what it remembers each team did, by team
 */
public record Camp(int index, int x, int z, int turn, String name, Trait trait, int room, int population, int food, int huts, int tools,
                   long chiefDownUntil, boolean built, int hungry, List<UUID> lifted, Map<String, Meeting> met, List<String> seen,
                   Map<String, List<Memory>> memories) {
    public Camp {
        lifted = List.copyOf(lifted);
        met = Map.copyOf(met);
        seen = List.copyOf(seen);
        Map<String, List<Memory>> m = new LinkedHashMap<>();
        memories.forEach((k, v) -> m.put(k, List.copyOf(v)));
        memories = java.util.Collections.unmodifiableMap(m);
    }

    /** How a camp meets a team's first ship that comes down near it. */
    public enum Meeting {
        /** Members gather under the ship, bow and lay food at the ramp. */
        AWE,
        /** Members run for the huts; the chief watches from the door. */
        FEAR,
        /** Guards throw spears at the ship and at whoever walks out. */
        SPEARS;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public Camp withPopulation(int n) {
        return new Camp(index, x, z, turn, name, trait, room, Math.max(0, n), food, huts, tools, chiefDownUntil, built, hungry, lifted, met, seen, memories);
    }

    public Camp withFood(int f) {
        return new Camp(index, x, z, turn, name, trait, room, population, Math.max(0, f), huts, tools, chiefDownUntil, built, hungry, lifted, met, seen, memories);
    }

    public Camp withHungry(int h) {
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, built, h, lifted, met, seen, memories);
    }

    public Camp asBuilt() {
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, true, hungry, lifted, met, seen, memories);
    }

    public Camp withLifted(List<UUID> l) {
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, built, hungry, l, met, seen, memories);
    }

    /** The same camp having met this team's ship as {@code how}. A first meeting is never replaced. */
    public Camp meeting(String team, Meeting how) {
        if (met.containsKey(team)) return this;
        Map<String, Meeting> m = new LinkedHashMap<>(met);
        m.put(team, how);
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, built, hungry, lifted, m, seen, memories);
    }

    public Camp seenBy(String team) {
        if (seen.contains(team)) return this;
        List<String> s = new ArrayList<>(seen);
        s.add(team);
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, built, hungry, lifted, met, s, memories);
    }

    /** The same camp remembering this of a team. */
    public Camp remember(String team, Memory m) {
        Map<String, List<Memory>> all = new LinkedHashMap<>(memories);
        List<Memory> of = new ArrayList<>(all.getOrDefault(team, List.of()));
        of.add(m);
        all.put(team, of);
        return new Camp(index, x, z, turn, name, trait, room, population, food, huts, tools, chiefDownUntil, built, hungry, lifted, met, seen, all);
    }

    /** What it remembers of a team, oldest first. */
    public List<Memory> of(String team) {
        return memories.getOrDefault(team, List.of());
    }

    /** The sum of what it remembers of a team: a stand-in for P5-b's mood. */
    public int regard(String team) {
        int n = 0;
        for (Memory m : of(team)) n += m.weight();
        return n;
    }
}
