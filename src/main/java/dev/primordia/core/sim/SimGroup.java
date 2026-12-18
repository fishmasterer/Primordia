package dev.primordia.core.sim;

import dev.primordia.core.ownership.Owner;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A tribe, camp or rival town kept as data. Its members, stores and growth live here whether or not any of its
 * creatures are loaded; entities are only spawned to show members while a player is near.
 *
 * @param id       the group's own id (a species can have several tribes)
 * @param name     display name
 * @param owner    who it belongs to: a species for wild tribes, a settlement (or player/species) for players'
 * @param species  the species new members hatch as
 * @param dimension home dimension id, e.g. {@code minecraft:overworld}
 * @param tier     0 camp, 1 village, 2 town ({@link Simulation#TIER_NAMES})
 * @param growth   progress points toward the next tier
 * @param lastDay  the last world day this group was simulated up to
 * @param rival    a wild tribe or rival town: grows, builds up and absorbs weaker rivals on its own
 */
public record SimGroup(UUID id, String name, Owner owner, UUID species, String dimension, int x, int y, int z,
                       int tier, int growth, List<SimMember> members, Stockpile stock, long lastDay, boolean rival) {
    public SimGroup {
        name = name == null || name.isBlank() ? "Tribe" : name;
        members = List.copyOf(members);
        stock = stock == null ? Stockpile.EMPTY : stock;
        tier = Math.max(0, Math.min(Simulation.TIER_NAMES.length - 1, tier));
        growth = Math.max(0, growth);
    }

    public static SimGroup found(UUID id, String name, Owner owner, UUID species, String dimension, int x, int y, int z,
                                 int members, long today, boolean rival, java.util.random.RandomGenerator rng) {
        List<SimMember> list = new ArrayList<>();
        for (int i = 0; i < members; i++) list.add(Simulation.newMember(species, list, rng));
        Stockpile start = Stockpile.EMPTY.add(Resource.FOOD, 10L * members);
        return new SimGroup(id, name, owner, species, dimension, x, y, z, 0, 0, list, start, today, rival);
    }

    public int population() {
        return members.size();
    }

    /** Fighting strength: members, weighted by tier. Used to decide who absorbs whom. */
    public int strength() {
        return members.size() * (1 + tier);
    }

    public int count(String role) {
        int n = 0;
        // A job counts as its simulation role (job system step 7): a Miner earns as a builder, a Crier as idle.
        for (SimMember m : members) if (m.role().equals(role) || dev.primordia.core.job.JobCatalogue.simRole(dev.primordia.core.job.JobCatalogue.BUILTIN, m.role()).equals(role)) n++;
        return n;
    }

    public Optional<SimMember> member(UUID memberId) {
        for (SimMember m : members) if (m.id().equals(memberId)) return Optional.of(m);
        return Optional.empty();
    }

    public double distanceSq(int ox, int oz) {
        double dx = x - ox, dz = z - oz;
        return dx * dx + dz * dz;
    }

    public SimGroup withMembers(List<SimMember> m) {
        return new SimGroup(id, name, owner, species, dimension, x, y, z, tier, growth, m, stock, lastDay, rival);
    }

    public SimGroup withMember(UUID memberId, UnaryOperator<SimMember> change) {
        List<SimMember> out = new ArrayList<>(members.size());
        for (SimMember m : members) out.add(m.id().equals(memberId) ? change.apply(m) : m);
        return withMembers(out);
    }

    public SimGroup without(UUID memberId) {
        List<SimMember> out = new ArrayList<>(members);
        out.removeIf(m -> m.id().equals(memberId));
        return withMembers(out);
    }

    public SimGroup withStock(Stockpile s) {
        return new SimGroup(id, name, owner, species, dimension, x, y, z, tier, growth, members, s, lastDay, rival);
    }

    public SimGroup withTier(int t, int g) {
        return new SimGroup(id, name, owner, species, dimension, x, y, z, t, g, members, stock, lastDay, rival);
    }

    public SimGroup withLastDay(long day) {
        return new SimGroup(id, name, owner, species, dimension, x, y, z, tier, growth, members, stock, day, rival);
    }

    public SimGroup withOwner(Owner o) {
        return new SimGroup(id, name, o, species, dimension, x, y, z, tier, growth, members, stock, lastDay, rival);
    }
}
