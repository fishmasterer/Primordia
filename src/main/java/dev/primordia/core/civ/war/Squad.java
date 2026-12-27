package dev.primordia.core.civ.war;

import dev.primordia.core.claim.Claimant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Soldiers of one troop who serve together. A rival city's garrison is made of these, eight at most in each. In a player's
 * party and garrison they are the stacks of a {@link Roster}, of any size. What they earn, eat and become is in
 * {@link SquadRules}. Immutable. It holds nobody by name.
 *
 * @param rank    what it has learnt
 * @param troop   what its members are, which their body decides; empty while it hasn't been worked out. Its tier is the rank's
 * @param size    its members, the hurt among them
 * @param hurt    for each hurt member, the day it is back
 * @param species the species its members are of
 * @param home    the rival city or player town they come from, which stays when another takes them in
 * @param xp      what it has learnt since its last upgrade, one pool for all of it, from which one after another is raised
 * @param unpaid  days since it was last paid
 */
public record Squad(UUID id, Rank rank, Optional<Troop> troop, int size, List<Long> hurt, UUID species, Claimant home,
                    int xp, int unpaid) {
    /** What a squad has learnt, worst first. */
    public enum Rank {
        LEVY("Levy"), GUARD("Guard"), VETERAN("Veteran"), ELITE("Elite"), CHAMPION("Champion"), PARAGON("Paragon");

        public final String displayName;

        Rank(String displayName) {
            this.displayName = displayName;
        }

        /** A member's strength, a Guard being 1. */
        public double strength() {
            return switch (this) {
                case LEVY -> SquadTuning.now().levyStrength();
                case GUARD -> 1;
                case VETERAN -> SquadTuning.now().veteranStrength();
                case ELITE -> SquadTuning.now().eliteStrength();
                case CHAMPION -> SquadTuning.now().championStrength();
                case PARAGON -> SquadTuning.now().paragonStrength();
            };
        }

        /** What its health and its damage are each multiplied by, so that together they come to its strength. */
        public double body() {
            return Math.sqrt(strength());
        }

        /** What hiring one costs, in the price of a Levy. */
        public double hire() {
            return switch (this) {
                case LEVY -> 1;
                case GUARD -> SquadTuning.now().guardHire();
                case VETERAN -> SquadTuning.now().veteranHire();
                case ELITE -> SquadTuning.now().eliteHire();
                case CHAMPION -> SquadTuning.now().championHire();
                case PARAGON -> SquadTuning.now().paragonHire();
            };
        }

        /** A member's wage a day, in the wage of a Levy. */
        public double wage() {
            return switch (this) {
                case LEVY -> 1;
                case GUARD -> SquadTuning.now().guardWage();
                case VETERAN -> SquadTuning.now().veteranWage();
                case ELITE -> SquadTuning.now().eliteWage();
                case CHAMPION -> SquadTuning.now().championWage();
                case PARAGON -> SquadTuning.now().paragonWage();
            };
        }

        /** What one soldier has to learn at this rank for the next one; 0 for the last. */
        public int lesson() {
            return switch (this) {
                case LEVY -> SquadTuning.now().toGuard();
                case GUARD -> SquadTuning.now().toVeteran();
                case VETERAN -> SquadTuning.now().toElite();
                case ELITE -> SquadTuning.now().toChampion();
                case CHAMPION -> SquadTuning.now().toParagon();
                case PARAGON -> 0;
            };
        }

        /** Its tier as it is shown, 1 to 6: its troop's. */
        public int tier() {
            return ordinal() + 1;
        }

        /** The next one up; the last is its own. */
        public Rank next() {
            return values()[Math.min(values().length - 1, ordinal() + 1)];
        }

        /** The rank of a tier; past the last one, that. */
        public static Rank at(int tier) {
            return values()[Math.max(0, Math.min(values().length - 1, tier - 1))];
        }

        /** The rank a saved id names; a name nobody knows is a Levy. */
        public static Rank byId(String id) {
            for (Rank r : values()) if (r.name().equalsIgnoreCase(id)) return r;
            return LEVY;
        }
    }

    public Squad {
        size = Math.max(0, size);
        hurt = List.copyOf(hurt.size() > size ? hurt.subList(0, size) : hurt);
        xp = Math.max(0, xp);
        unpaid = Math.max(0, unpaid);
    }

    /** A new squad of Levies. */
    public static Squad levies(UUID id, int size, UUID species, Claimant home) {
        return new Squad(id, Rank.LEVY, Optional.empty(), size, List.of(), species, home, 0, 0);
    }

    /** A squad that is trained already: a rival's at the start, or guards from before there were squads. */
    public static Squad trained(UUID id, Rank rank, Optional<Troop> troop, int size, UUID species, Claimant home) {
        return new Squad(id, rank, troop, size, List.of(), species, home, 0, 0);
    }

    /** Members who can fight on {@code day}. */
    public int fit(long day) {
        return size - (int) hurt.stream().filter(back -> back > day).count();
    }

    public boolean full() {
        return size >= SquadTuning.now().size();
    }

    /** The same squad, its members these: a troop's tier is its squad's rank. */
    public Squad withTroop(Troop t) {
        return new Squad(id, Rank.at(t.tier()), Optional.of(t), size, hurt, species, home, xp, unpaid);
    }

    public Squad withSize(int n) {
        return new Squad(id, rank, troop, n, hurt, species, home, xp, unpaid);
    }

    public Squad withHurt(List<Long> h) {
        return new Squad(id, rank, troop, size, h, species, home, xp, unpaid);
    }

    public Squad withXp(int n) {
        return new Squad(id, rank, troop, size, hurt, species, home, n, unpaid);
    }

    Squad withUnpaid(int days) {
        return new Squad(id, rank, troop, size, hurt, species, home, xp, days);
    }

    /** Those still hurt on {@code day}. */
    public List<Long> stillHurt(long day) {
        List<Long> out = new ArrayList<>();
        for (long back : hurt) if (back > day) out.add(back);
        return out;
    }
}
