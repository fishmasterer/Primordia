package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A town's colony on a planet (plan section 7): one per planet per town, founded in person with an Outpost Kit. It is
 * laid out and built the way a town is (the same plots, blueprints and kin builders), and it is saved data, so it
 * goes on making its product while nobody is there. It is never lost.
 *
 * @param town      the town it belongs to
 * @param planet    the planet's id
 * @param dim       the dimension it stands in
 * @param x         the Outpost block, the centre of its plan
 * @param buildings what stands on its plots, as a town's buildings are kept
 * @param colonists the kin living there
 * @param waiting   lots made and not yet carried home
 * @param day       the last world day it worked
 */
public record Outpost(UUID town, String planet, String dim, int x, int y, int z, List<TownBuilding.Placed> buildings,
                      List<UUID> colonists, int waiting, long day) {
    public Outpost {
        buildings = List.copyOf(buildings);
        colonists = List.copyOf(colonists);
        waiting = Math.max(0, waiting);
    }

    public static Outpost found(UUID town, String planet, String dim, int x, int y, int z, long day) {
        return new Outpost(town, planet, dim, x, y, z, List.of(), List.of(), 0, day);
    }

    /** Finished buildings of a kind. */
    public int count(TownBuilding kind) {
        int n = 0;
        for (TownBuilding.Placed b : buildings) if (b.kind() == kind && b.done()) n++;
        return n;
    }

    public boolean has(TownBuilding kind) {
        return count(kind) > 0;
    }

    public Outpost withBuildings(List<TownBuilding.Placed> b) {
        return new Outpost(town, planet, dim, x, y, z, b, colonists, waiting, day);
    }

    public Outpost add(TownBuilding.Placed b) {
        List<TownBuilding.Placed> next = new ArrayList<>(buildings);
        next.add(b);
        return withBuildings(next);
    }

    public Outpost withColonists(List<UUID> c) {
        return new Outpost(town, planet, dim, x, y, z, buildings, c, waiting, day);
    }

    public Outpost worked(int waitingNow, long today) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waitingNow, today);
    }

    public double distanceSq(double px, double pz) {
        return (px - x) * (px - x) + (pz - z) * (pz - z);
    }
}
