package dev.primordia.core.civ;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Ranks inside a town (rival-multiplayer design, step 1): the leader, stewards the leader names, and citizens. Leader,
 * officer and member is the ladder nearly every long-running team server settles on (Towny's mayor, assistant and
 * resident; the Factions plugin's leader, officer and member). A team of two or fewer has no ranks in practice: every
 * member acts as a steward, so friends playing together see no new rules.
 */
public final class TownRoles {
    private TownRoles() {}

    public enum Rank {
        LEADER("Leader"), STEWARD("Steward"), CITIZEN("Citizen");

        public final String displayName;

        Rank(String displayName) {
            this.displayName = displayName;
        }
    }

    /** What a rank may do for the town. */
    public enum Act {
        /** Place blueprints and claim posts, ring the Hall's bell: anything that spends the ledger. */
        BUILD(Rank.STEWARD),
        /** Hold festivals and the Games, invite guests of honour. */
        FESTIVAL(Rank.STEWARD),
        /** Spend the town's fund ({@code core.money.TownFund}) on something that belongs to the town. */
        FUND(Rank.STEWARD),
        /** Plant a War Banner. */
        WAR_BANNER(Rank.STEWARD),
        /** Rename the town, name stewards, pay a member from the town's fund, and (later) declare alliance, rivalry, war or peace. */
        LEAD(Rank.LEADER);

        /** The lowest rank allowed. */
        public final Rank needs;

        Act(Rank needs) {
            this.needs = needs;
        }
    }

    /** Teams this small act as stewards whatever their rank. */
    public static final int SMALL_TEAM = 2;
    /** One steward per this many members, and always at least one. */
    public static final int MEMBERS_PER_STEWARD = 3;
    /** A leader away this long (real time) may be succeeded by the longest-serving steward. */
    public static final long ABSENT_MS = 14L * 24 * 60 * 60 * 1000;

    public static Rank rank(UUID player, UUID leader, Set<UUID> stewards) {
        if (player.equals(leader)) return Rank.LEADER;
        return stewards.contains(player) ? Rank.STEWARD : Rank.CITIZEN;
    }

    /** The rank a member acts with: a citizen of a small team acts as a steward. */
    public static Rank acting(Rank r, int members) {
        return r == Rank.CITIZEN && members <= SMALL_TEAM ? Rank.STEWARD : r;
    }

    public static boolean may(Rank acting, Act a) {
        return acting.ordinal() <= a.needs.ordinal();
    }

    public static int stewardCap(int members) {
        return Math.max(1, members / MEMBERS_PER_STEWARD);
    }

    /** Why the leader can't make {@code player} a steward now, or empty. */
    public static Optional<String> appointRefusal(boolean member, boolean isLeader, boolean already, int stewards, int members) {
        if (!member) return Optional.of("Only a member of your team can be a steward.");
        if (isLeader) return Optional.of("You lead the town already.");
        if (already) return Optional.empty();
        if (stewards >= stewardCap(members))
            return Optional.of("A town of " + members + " can have " + stewardCap(members) + " steward" + (stewardCap(members) == 1 ? "" : "s") + ".");
        return Optional.empty();
    }

    public static boolean leaderAbsent(long leaderLastSeenMs, long nowMs) {
        return leaderLastSeenMs > 0 && nowMs - leaderLastSeenMs >= ABSENT_MS;
    }

    /** The longest-serving steward ({@code stewards}: steward → when named), or empty. Ties go to the lower id. */
    public static Optional<UUID> successor(Map<UUID, Long> stewards) {
        UUID best = null;
        long since = Long.MAX_VALUE;
        for (Map.Entry<UUID, Long> e : stewards.entrySet()) {
            if (e.getValue() < since || (e.getValue() == since && best != null && e.getKey().compareTo(best) < 0)) {
                best = e.getKey();
                since = e.getValue();
            }
        }
        return Optional.ofNullable(best);
    }
}
