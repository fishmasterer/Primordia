package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A planet a town keeps for creatures of other worlds, as Spore's zoo planets do: the creatures living there that were
 * brought from elsewhere, by their own id. Each different species counts once, however many of it there are. Pure; the
 * game side is {@code neoforge.voyage.Sanctuaries}.
 *
 * @param planet  the planet's id
 * @param since   the day it was declared
 * @param visited the last day visitors were counted
 * @param living  every brought creature living on the planet, in the order they came
 */
public record Sanctuary(String planet, long since, long visited, Map<String, Resident> living) {
    /** Different species a milestone needs. */
    public static final List<Integer> MILESTONES = List.of(5, 10, 20);
    /** The most species first brought from one world that count toward the milestones. */
    public static final int FROM_ONE_WORLD = 5;
    /** The most brought creatures a planet keeps, sanctuary or not, and the most of one species. */
    public static final int ROOM = 48, ROOM_FOR_ONE = 12;
    /** The last this many of a species are safe from everything but a player's hand. */
    public static final int PAIR = 2;
    /** The most empires that come to look in one day. */
    public static final int VISITORS = 4;
    /** What each visiting empire pays, for each milestone the sanctuary has reached. */
    public static final int VISIT_PAYS = 100;
    /** The temperaments whose empires come to look. */
    public static final Set<String> CURIOUS = Set.of("scholar", "warden");

    /** One creature living there: its species' id and name, and the planet it came from ("" for the home world). */
    public record Resident(String species, String name, String from) {}

    /** One species on the board. */
    public record Kind(String species, String name, String from, int count) {}

    /** Why a planet keeps no more brought creatures. */
    public enum Full { PLANET, SPECIES }

    /** Whether a planet these live on has room to keep one more of a species, or why not. */
    public static Optional<Full> full(Map<String, Resident> living, String species) {
        if (living.size() >= ROOM) return Optional.of(Full.PLANET);
        return living.values().stream().filter(r -> r.species().equals(species)).count() >= ROOM_FOR_ONE ? Optional.of(Full.SPECIES) : Optional.empty();
    }

    /** Why a planet can't be declared. */
    public enum Refusal { NOT_LEAD, HAS_ONE, TAKEN, NOT_LIVING }

    public Sanctuary {
        living = Collections.unmodifiableMap(new LinkedHashMap<>(living));
    }

    public static Sanctuary declare(String planet, long day) {
        return new Sanctuary(planet, day, day, Map.of());
    }

    /**
     * Why a town may not make this planet its sanctuary, or empty.
     *
     * @param lead  whether the player may decide for their town
     * @param has   whether the town keeps a sanctuary anywhere
     * @param taken whether another town keeps this planet as its own
     */
    public static Optional<Refusal> refusal(boolean lead, boolean has, boolean taken, TerraRules.Stage stage) {
        if (has) return Optional.of(Refusal.HAS_ONE);
        if (taken) return Optional.of(Refusal.TAKEN);
        if (stage != TerraRules.Stage.LIVING) return Optional.of(Refusal.NOT_LIVING);
        return lead ? Optional.empty() : Optional.of(Refusal.NOT_LEAD);
    }

    /** This with a creature living in it; the same object if it already does. */
    public Sanctuary with(String id, Resident r) {
        if (r.equals(living.get(id))) return this;
        Map<String, Resident> next = new LinkedHashMap<>(living);
        next.put(id, r);
        return new Sanctuary(planet, since, visited, next);
    }

    /** This without a creature; the same object if it wasn't there. */
    public Sanctuary without(String id) {
        if (!living.containsKey(id)) return this;
        Map<String, Resident> next = new LinkedHashMap<>(living);
        next.remove(id);
        return new Sanctuary(planet, since, visited, next);
    }

    /** The board: every species living there, the first to come first. */
    public List<Kind> kinds() {
        Map<String, Kind> out = new LinkedHashMap<>();
        for (Resident r : living.values())
            out.merge(r.species(), new Kind(r.species(), r.name(), r.from(), 1), (a, b) -> new Kind(a.species(), a.name(), a.from(), a.count() + 1));
        return new ArrayList<>(out.values());
    }

    public int species() {
        return (int) living.values().stream().map(Resident::species).distinct().count();
    }

    /** The species on the board that were first brought from this world. */
    public int from(String world) {
        return (int) kinds().stream().filter(k -> k.from().equals(world)).count();
    }

    /** The species that count toward the milestones: up to {@link #FROM_ONE_WORLD} from each world. */
    public int counted() {
        return kinds().stream().map(Kind::from).distinct().mapToInt(w -> Math.min(FROM_ONE_WORLD, from(w))).sum();
    }

    public int count(String species) {
        return (int) living.values().stream().filter(r -> r.species().equals(species)).count();
    }

    /** Whether nature may not take this creature: it is one of the last pair of its species here. */
    public boolean spared(String id) {
        Resident r = living.get(id);
        return r != null && count(r.species()) <= PAIR;
    }

    /** The milestones this many species reach, 0 to 3. */
    public static int tier(int species) {
        int t = 0;
        for (int need : MILESTONES) if (species >= need) t++;
        return t;
    }

    /** The species the next milestone needs, or the last one's once all are reached. */
    public static int next(int species) {
        return MILESTONES.get(Math.min(tier(species), MILESTONES.size() - 1));
    }

    /** What one day's visitors pay between them. */
    public static int takings(int species, int empires) {
        return tier(species) * VISIT_PAYS * Math.min(VISITORS, Math.max(0, empires));
    }
}
