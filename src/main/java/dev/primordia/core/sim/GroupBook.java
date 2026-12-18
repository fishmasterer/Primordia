package dev.primordia.core.sim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;

/**
 * Every simulated group in a world, by id, and the daily bookkeeping: catching groups up a few at a time and
 * letting rivals absorb each other. The mod's {@code GroupRegistry} saves it.
 */
public final class GroupBook {
    private final Map<UUID, SimGroup> groups = new LinkedHashMap<>();
    /** Round-robin position for {@link #advance}; not saved (any start is fine). */
    private int cursor;

    public Optional<SimGroup> find(UUID id) {
        return Optional.ofNullable(groups.get(id));
    }

    public Collection<SimGroup> all() {
        return Collections.unmodifiableCollection(groups.values());
    }

    public int size() {
        return groups.size();
    }

    public void put(SimGroup g) {
        groups.put(g.id(), g);
    }

    public boolean remove(UUID id) {
        return groups.remove(id) != null;
    }

    public boolean update(UUID id, UnaryOperator<SimGroup> change) {
        SimGroup before = groups.get(id);
        if (before == null) return false;
        SimGroup after = change.apply(before);
        if (after.equals(before)) return false;
        groups.put(id, after);
        return true;
    }

    /** Groups in a dimension whose home is within {@code radius} blocks (horizontally) of x, z, nearest first. */
    public List<SimGroup> near(String dimension, int x, int z, int radius) {
        List<SimGroup> out = new ArrayList<>();
        for (SimGroup g : groups.values())
            if (g.dimension().equals(dimension) && g.distanceSq(x, z) <= (double) radius * radius) out.add(g);
        out.sort((a, b) -> Double.compare(a.distanceSq(x, z), b.distanceSq(x, z)));
        return out;
    }

    /** Groups with this owner. */
    public List<SimGroup> ownedBy(dev.primordia.core.ownership.Owner owner) {
        List<SimGroup> out = new ArrayList<>();
        for (SimGroup g : groups.values()) if (g.owner().equals(owner)) out.add(g);
        return out;
    }

    /** Catches one group up now (a player came near). Returns what happened. */
    public Simulation.Report catchUp(UUID id, long today, Economy economy, RandomGenerator rng) {
        SimGroup g = groups.get(id);
        if (g == null) return null;
        Simulation.Step s = Simulation.catchUp(g, today, economy, rng);
        groups.put(id, s.group());
        return s.report();
    }

    /**
     * Catches up to {@code budget} groups that are behind {@code today}, round-robin, so thousands of far-away
     * tribes cost a fixed amount per call. Groups that have died out are removed. Returns how many it advanced.
     */
    public int advance(long today, int budget, Economy economy, RandomGenerator rng) {
        if (groups.isEmpty() || budget <= 0) return 0;
        List<UUID> ids = new ArrayList<>(groups.keySet());
        int done = 0;
        for (int seen = 0; seen < ids.size() && done < budget; seen++) {
            cursor = (cursor + 1) % ids.size();
            SimGroup g = groups.get(ids.get(cursor));
            if (g.lastDay() >= today) continue;
            SimGroup after = Simulation.catchUp(g, today, economy, rng).group();
            if (after.members().isEmpty() && after.rival()) groups.remove(after.id());
            else groups.put(after.id(), after);
            done++;
        }
        return done;
    }

    /**
     * Lets rivals take each other over: each rival, strongest first, absorbs the weaker rivals it qualifies for.
     * {@code busy} groups (currently shown to a player) are never absorbed. Returns the ids that were absorbed.
     */
    public List<UUID> absorbRivals(Predicate<SimGroup> busy) {
        List<SimGroup> rivals = new ArrayList<>();
        for (SimGroup g : groups.values()) if (g.rival()) rivals.add(g);
        rivals.sort((a, b) -> Integer.compare(b.strength(), a.strength()));
        List<UUID> gone = new ArrayList<>();
        for (SimGroup a : rivals) {
            if (gone.contains(a.id())) continue;
            for (SimGroup b : rivals) {
                if (gone.contains(b.id()) || busy.test(b)) continue;
                SimGroup big = groups.get(a.id());
                if (Simulation.absorbs(big, b)) {
                    groups.put(a.id(), Simulation.absorb(big, b));
                    groups.remove(b.id());
                    gone.add(b.id());
                }
            }
        }
        return gone;
    }

    /** A copy to change apart from this one (groups are records, so only the map is copied). */
    public GroupBook copy() {
        GroupBook out = new GroupBook();
        out.groups.putAll(groups);
        out.cursor = cursor;
        return out;
    }
}
