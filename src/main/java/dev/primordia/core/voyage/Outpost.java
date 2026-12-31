package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A town's colony on a planet (plan section 7), founded in person with an Outpost Kit. How many a planet holds depends
 * on its level ({@link TerraRules}). It is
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
 * @param number    which of the town's colonies on this planet it is, from 1
 * @param founded   the world day it was founded; 0 for one from before days were kept. The oldest stay awake
 * @param sells     the planet whose Trade Post its route sells spice to, or "" to keep the spice
 * @param threat    the last world day something struck it
 * @param also      the second planet its route may sell at, or "". It counts while the colony has a Market
 */
public record Outpost(UUID town, String planet, String dim, int x, int y, int z, List<TownBuilding.Placed> buildings,
                      List<UUID> colonists, int waiting, long day, int number, long founded, String sells, long threat, String also) {
    public Outpost {
        buildings = List.copyOf(buildings);
        colonists = List.copyOf(colonists);
        waiting = Math.max(0, waiting);
        number = Math.max(1, number);
    }

    public static Outpost found(UUID town, String planet, String dim, int x, int y, int z, long day) {
        return new Outpost(town, planet, dim, x, y, z, List.of(), List.of(), 0, day, 1, day, "", 0, "");
    }

    /** What its town's records call it: the planet's id for the first there, then {@code <planet>#2} and on. */
    public String key() {
        return key(planet, number);
    }

    public static String key(String planet, int number) {
        return number <= 1 ? planet : planet + "#" + number;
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
        return new Outpost(town, planet, dim, x, y, z, b, colonists, waiting, day, number, founded, sells, threat, also);
    }

    public Outpost add(TownBuilding.Placed b) {
        List<TownBuilding.Placed> next = new ArrayList<>(buildings);
        next.add(b);
        return withBuildings(next);
    }

    public Outpost withColonists(List<UUID> c) {
        return new Outpost(town, planet, dim, x, y, z, buildings, c, waiting, day, number, founded, sells, threat, also);
    }

    public Outpost worked(int waitingNow, long today) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waitingNow, today, number, founded, sells, threat, also);
    }

    public Outpost withNumber(int n) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waiting, day, n, founded, sells, threat, also);
    }

    public Outpost withSells(String post) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waiting, day, number, founded, post, threat, also.equals(post) ? "" : also);
    }

    /** With its second post, which is never the same as the first. */
    public Outpost withAlso(String post) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waiting, day, number, founded, sells, threat, post.equals(sells) ? "" : post);
    }

    /** The posts its route may sell at: one, or two once a Market stands. It sells at the one that pays more that dawn. */
    public List<String> buyers() {
        List<String> out = new ArrayList<>(2);
        if (!sells.isEmpty()) out.add(sells);
        if (!also.isEmpty() && has(TownBuilding.MARKET)) out.add(also);
        return out;
    }

    public Outpost struck(long today) {
        return new Outpost(town, planet, dim, x, y, z, buildings, colonists, waiting, day, number, founded, sells, today, also);
    }

    public double distanceSq(double px, double pz) {
        return (px - x) * (px - x) + (pz - z) * (pz - z);
    }
}
