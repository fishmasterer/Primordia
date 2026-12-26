package dev.primordia.core.civ.war;

import dev.primordia.core.claim.Claimant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Up to eight trained citizens who serve together: a player's town and a rival city keep their garrisons as these. What a
 * squad earns, eats and becomes is in {@link SquadRules}. Immutable. It holds nobody by name: a town that must know which
 * creature is which keeps that beside it.
 *
 * @param rank    what it has learnt
 * @param kind    how it fights; empty until its Levies become Guards and someone picks
 * @param size    its members, the hurt among them
 * @param hurt    for each hurt member, the day it is back
 * @param species the species its members are of
 * @param home    the rival city or player town they come from, which stays when another takes them in
 * @param wins    fights won at this rank
 * @param drill   days drilled at this rank
 * @param unpaid  days since it was last paid
 */
public record Squad(UUID id, Rank rank, Optional<GuardRules.Kit> kind, int size, List<Long> hurt, UUID species, Claimant home,
                    int wins, int drill, int unpaid) {
    /** What a squad has learnt, worst first. */
    public enum Rank {
        LEVY("Levy"), GUARD("Guard"), VETERAN("Veteran");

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
            };
        }

        /** What its health and its damage are each multiplied by, so that together they come to its strength. */
        public double body() {
            return Math.sqrt(strength());
        }

        /** A member's wage a day, before the money scale. */
        public int wage() {
            return switch (this) {
                case LEVY -> SquadTuning.now().levyWage();
                case GUARD -> SquadTuning.now().guardWage();
                case VETERAN -> SquadTuning.now().veteranWage();
            };
        }

        /** The rank a saved id names; a name nobody knows is a Levy. */
        public static Rank byId(String id) {
            for (Rank r : values()) if (r.name().equalsIgnoreCase(id)) return r;
            return LEVY;
        }
    }

    public Squad {
        size = Math.max(0, Math.min(SquadTuning.now().size(), size));
        hurt = List.copyOf(hurt.size() > size ? hurt.subList(0, size) : hurt);
        if (rank == Rank.LEVY) kind = Optional.empty();
        wins = Math.max(0, wins);
        drill = Math.max(0, drill);
        unpaid = Math.max(0, unpaid);
    }

    /** A new squad of Levies. */
    public static Squad levies(UUID id, int size, UUID species, Claimant home) {
        return new Squad(id, Rank.LEVY, Optional.empty(), size, List.of(), species, home, 0, 0, 0);
    }

    /** A squad that is trained already: a rival's at the start, or guards from before there were squads. */
    public static Squad trained(UUID id, Rank rank, GuardRules.Kit kind, int size, UUID species, Claimant home) {
        return new Squad(id, rank, Optional.of(kind), size, List.of(), species, home, 0, 0, 0);
    }

    /** Members who can fight on {@code day}. */
    public int fit(long day) {
        return size - (int) hurt.stream().filter(back -> back > day).count();
    }

    public boolean full() {
        return size >= SquadTuning.now().size();
    }

    /** Whether its members have become Guards and nobody has said yet what kind. */
    public boolean wantsKind() {
        return rank != Rank.LEVY && kind.isEmpty();
    }

    /** How it fights now: as its kind, and before it has one as Brawlers, who need nothing. */
    public GuardRules.Kit kit() {
        return kind.orElse(GuardRules.Kit.BRAWLER);
    }

    /** Picks its kind, once. Levies have none to pick, and a squad that has one keeps it. */
    public Squad withKind(GuardRules.Kit k) {
        return wantsKind() ? new Squad(id, rank, Optional.of(k), size, hurt, species, home, wins, drill, unpaid) : this;
    }

    public Squad withSize(int n) {
        return new Squad(id, rank, kind, n, hurt, species, home, wins, drill, unpaid);
    }

    Squad withHurt(List<Long> h) {
        return new Squad(id, rank, kind, size, h, species, home, wins, drill, unpaid);
    }

    Squad withTraining(Rank r, int w, int d) {
        return new Squad(id, r, kind, size, hurt, species, home, w, d, unpaid);
    }

    Squad withUnpaid(int days) {
        return new Squad(id, rank, kind, size, hurt, species, home, wins, drill, days);
    }

    /** Those still hurt on {@code day}. */
    List<Long> stillHurt(long day) {
        List<Long> out = new ArrayList<>();
        for (long back : hurt) if (back > day) out.add(back);
        return out;
    }
}
