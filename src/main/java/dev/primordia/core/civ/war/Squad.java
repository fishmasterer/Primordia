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
 * @param kind    how its members fight, which their body decides and nobody picks; empty while it hasn't been worked out
 * @param size    its members, the hurt among them
 * @param hurt    for each hurt member, the day it is back
 * @param species the species its members are of
 * @param home    the rival city or player town they come from, which stays when another takes them in
 * @param wins    fights won at this rank, against foes worth the name
 * @param drill   days drilled at this rank
 * @param unpaid  days since it was last paid
 * @param branch  which of its kind's two branches it took when it became Veterans, 1 or 2; 0 while it has none
 */
public record Squad(UUID id, Rank rank, Optional<GuardRules.Kit> kind, int size, List<Long> hurt, UUID species, Claimant home,
                    int wins, int drill, int unpaid, int branch) {
    /** What a squad has learnt, worst first. */
    public enum Rank {
        LEVY("Levy"), GUARD("Guard"), VETERAN("Veteran"), ELITE("Elite");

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
                case ELITE -> SquadTuning.now().eliteWage();
            };
        }

        /** Its tier as it is shown, 1 to 4: the tier of the parts it wears. */
        public int tier() {
            return ordinal() + 1;
        }

        /** The next one up; the last is its own. */
        public Rank next() {
            return values()[Math.min(values().length - 1, ordinal() + 1)];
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
        wins = Math.max(0, wins);
        drill = Math.max(0, drill);
        unpaid = Math.max(0, unpaid);
        branch = rank.compareTo(Rank.VETERAN) < 0 ? 0 : Math.max(0, Math.min(2, branch));
    }

    /** A squad with no branch, or none chosen yet. */
    public Squad(UUID id, Rank rank, Optional<GuardRules.Kit> kind, int size, List<Long> hurt, UUID species, Claimant home, int wins, int drill, int unpaid) {
        this(id, rank, kind, size, hurt, species, home, wins, drill, unpaid, 0);
    }

    /** A new squad of Levies. */
    public static Squad levies(UUID id, int size, UUID species, Claimant home) {
        return new Squad(id, Rank.LEVY, Optional.empty(), size, List.of(), species, home, 0, 0, 0, 0);
    }

    /** A squad that is trained already: a rival's at the start, or guards from before there were squads. */
    public static Squad trained(UUID id, Rank rank, Optional<GuardRules.Kit> kind, int size, UUID species, Claimant home) {
        return new Squad(id, rank, kind, size, List.of(), species, home, 0, 0, 0, 0);
    }

    /** Members who can fight on {@code day}. */
    public int fit(long day) {
        return size - (int) hurt.stream().filter(back -> back > day).count();
    }

    public boolean full() {
        return size >= SquadTuning.now().size();
    }

    /** How it fights now: as its kind, and as Brawlers, who need nothing, while that hasn't been worked out. */
    public GuardRules.Kit kit() {
        return kind.orElse(GuardRules.Kit.BRAWLER);
    }

    /** The same squad, its kind worked out from its members' body. */
    public Squad withKind(GuardRules.Kit k) {
        return new Squad(id, rank, Optional.of(k), size, hurt, species, home, wins, drill, unpaid, branch);
    }

    public Squad withBranch(int b) {
        return new Squad(id, rank, kind, size, hurt, species, home, wins, drill, unpaid, b);
    }

    /** What its members are called and how they fight at its tier; as {@link #kit} while its kind hasn't been worked out. */
    public Troop troop() {
        return Troop.of(kit(), rank.tier(), branch);
    }

    public Squad withSize(int n) {
        return new Squad(id, rank, kind, n, hurt, species, home, wins, drill, unpaid, branch);
    }

    Squad withHurt(List<Long> h) {
        return new Squad(id, rank, kind, size, h, species, home, wins, drill, unpaid, branch);
    }

    Squad withTraining(Rank r, int w, int d) {
        return new Squad(id, r, kind, size, hurt, species, home, w, d, unpaid, branch);
    }

    Squad withUnpaid(int days) {
        return new Squad(id, rank, kind, size, hurt, species, home, wins, drill, days, branch);
    }

    /** Those still hurt on {@code day}. */
    List<Long> stillHurt(long day) {
        List<Long> out = new ArrayList<>();
        for (long back : hurt) if (back > day) out.add(back);
        return out;
    }
}
