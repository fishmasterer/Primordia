package dev.primordia.core.galaxy.people;

import dev.primordia.core.faction.Memory;
import dev.primordia.core.tribe.RivalPersonality.Trait;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * One camp of a planet's people (docs/planet-peoples.md): where it stands, who it is, how many live there and what it has
 * to eat, and what it thinks of each team. The record is the truth; the members a player sees are a view of it.
 *
 * @param index          its place in the people's list of places (P1's {@code People.places})
 * @param x              its fire
 * @param turn           quarter turns of its plan
 * @param name           a placeholder name
 * @param trait          its temper ({@link Trait}), by seed: how it meets a ship
 * @param room           how many it can hold; babies are born up to this
 * @param population     how many live there now, young included; never below {@link PeopleRules#FLOOR} by hunger or fighting
 * @param food           its food store
 * @param huts           huts standing, of {@link PeopleRules#HUTS}; harm takes them down in the record, and they are mended
 * @param tools          tool racks standing, of {@link PeopleRules#TOOLS}
 * @param chiefDownUntil the world day its chief is back on its feet after being beaten; 0 when it is well
 * @param built          whether its blocks stand in the world
 * @param hungry         dawns in a row it has been short of food
 * @param young          how many of its population are young, who grow up over dawns ({@link PeopleSim#GROW})
 * @param harm           harm done to its huts, totem and tools, as a number, mended over dawns ({@link PeopleSim#MEND})
 * @param need           what it asks of visitors now, or {@link Need#NONE}
 * @param lifted         members a ship's beam has taken, by entity id, so one set down again is known
 * @param met            how it met each team's first ship, by team
 * @param seen           teams a player of which has come near it
 * @param memories       what it remembers of each team, by team and then by kind ({@link PeopleMemory}): the mood's parts
 * @param feared         teams that beat it in a raid and are feared until its mood climbs back to Neutral
 * @param crew           teams one of its members has joined as crew
 * @param rewarded       the best mood band each team has been rewarded for here ({@link PeopleMood.Band#ordinal})
 * @param taught         which needs of its body have taught a team a step to a part, as {@code team|kind} ({@link PeopleNeeds#teaches})
 */
public record Camp(int index, int x, int z, int turn, String name, Trait trait, int room, int population, int food, int huts, int tools,
                   long chiefDownUntil, boolean built, int hungry, int young, int harm, Need need, List<UUID> lifted,
                   Map<String, Meeting> met, List<String> seen, Map<String, Map<String, Memory>> memories, List<String> feared,
                   List<String> crew, Map<String, Integer> rewarded, List<String> taught) {
    public Camp {
        lifted = List.copyOf(lifted);
        met = Collections.unmodifiableMap(new LinkedHashMap<>(met));
        seen = List.copyOf(seen);
        Map<String, Map<String, Memory>> m = new LinkedHashMap<>();
        memories.forEach((k, v) -> {
            if (!v.isEmpty()) m.put(k, Collections.unmodifiableMap(new LinkedHashMap<>(v)));
        });
        memories = Collections.unmodifiableMap(m);
        feared = List.copyOf(feared);
        crew = List.copyOf(crew);
        rewarded = Collections.unmodifiableMap(new LinkedHashMap<>(rewarded));
        taught = List.copyOf(taught);
        need = need == null ? Need.NONE : need;
        young = Math.max(0, Math.min(young, population));
    }

    /** A new camp: as P1 placed it, with nothing done to it yet. */
    public static Camp fresh(int index, int x, int z, int turn, String name, Trait trait, int population) {
        return new Camp(index, x, z, turn, name, trait, population, population, population * 2, PeopleRules.HUTS, PeopleRules.TOOLS,
                0, false, 0, 0, 0, Need.NONE, List.of(), Map.of(), List.of(), Map.of(), List.of(), List.of(), Map.of(), List.of());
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

    /** A camp being changed: every field, to set and then {@link #done}. */
    public static final class Edit {
        public int population, food, huts, tools, hungry, young, harm;
        public long chiefDownUntil;
        public boolean built;
        public Need need;
        public List<UUID> lifted;
        public Map<String, Meeting> met;
        public List<String> seen;
        public Map<String, Map<String, Memory>> memories;
        public List<String> feared, crew, taught;
        public Map<String, Integer> rewarded;
        private final Camp from;

        Edit(Camp c) {
            from = c;
            population = c.population;
            food = c.food;
            huts = c.huts;
            tools = c.tools;
            hungry = c.hungry;
            young = c.young;
            harm = c.harm;
            chiefDownUntil = c.chiefDownUntil;
            built = c.built;
            need = c.need;
            lifted = new ArrayList<>(c.lifted);
            met = new LinkedHashMap<>(c.met);
            seen = new ArrayList<>(c.seen);
            memories = new LinkedHashMap<>();
            c.memories.forEach((k, v) -> memories.put(k, new LinkedHashMap<>(v)));
            feared = new ArrayList<>(c.feared);
            crew = new ArrayList<>(c.crew);
            rewarded = new LinkedHashMap<>(c.rewarded);
            taught = new ArrayList<>(c.taught);
        }

        Camp done() {
            return new Camp(from.index, from.x, from.z, from.turn, from.name, from.trait, from.room, Math.max(0, population), Math.max(0, food),
                    huts, tools, chiefDownUntil, built, hungry, young, Math.max(0, harm), need, lifted, met, seen, memories, feared, crew, rewarded, taught);
        }
    }

    /** The same camp with whatever {@code change} sets. */
    public Camp with(Consumer<Edit> change) {
        Edit e = new Edit(this);
        change.accept(e);
        return e.done();
    }

    public Camp withPopulation(int n) {
        return with(e -> e.population = n);
    }

    public Camp withFood(int f) {
        return with(e -> e.food = f);
    }

    public Camp withHungry(int h) {
        return with(e -> e.hungry = h);
    }

    public Camp asBuilt() {
        return with(e -> e.built = true);
    }

    public Camp withLifted(List<UUID> l) {
        return with(e -> e.lifted = new ArrayList<>(l));
    }

    public Camp withNeed(Need n) {
        return with(e -> e.need = n);
    }

    /** The same camp having met this team's ship as {@code how}. A first meeting is never replaced. */
    public Camp meeting(String team, Meeting how) {
        if (met.containsKey(team)) return this;
        return with(e -> e.met.put(team, how));
    }

    public Camp seenBy(String team) {
        if (seen.contains(team)) return this;
        return with(e -> e.seen.add(team));
    }

    /** What it remembers of a team, by kind. */
    public Map<String, Memory> of(String team) {
        return memories.getOrDefault(team, Map.of());
    }

    /** Whether it fears this team (it beat the camp in a raid and its mood hasn't climbed back). */
    public boolean fears(String team) {
        return feared.contains(team);
    }

    /** Whether its chief is down after a raid, on {@code day}. */
    public boolean chiefDown(long day) {
        return chiefDownUntil > day;
    }
}
