package dev.primordia.core.civ;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Ranks inside a town (rival-multiplayer design, step 1): the leader, stewards the leader names, and citizens. Leader,
 * officer and member is the ladder nearly every long-running team server settles on (Towny's mayor, assistant and
 * resident; the Factions plugin's leader, officer and member). A team of two or fewer has no ranks in practice: every
 * member acts as a steward, so friends playing together see no new rules.
 *
 * <p>The leader may also give each {@link Office} to one member: a steward's power over one area, so a citizen can be
 * trusted with the army and not the money. The deeds every city judges the whole town by ({@link Act#BREAK_WORD},
 * {@link Act#BESIEGE_FRIEND}) are the leader's or that officer's, never a steward's as such.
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

    /** One area of the town's business, held by one member the leader names. Saved by {@link #id}. */
    public enum Office {
        MARSHAL("Marshal", "plants War Banners, runs the siege camp and sounds the assault"),
        ENVOY("Envoy", "speaks, makes pacts and breaks them with other cities"),
        TREASURER("Treasurer", "spends the town's fund and buys cities");

        public final String displayName, does;

        Office(String displayName, String does) {
            this.displayName = displayName;
            this.does = does;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Optional<Office> byId(String id) {
            for (Office o : values()) if (o.id().equals(id)) return Optional.of(o);
            return Optional.empty();
        }
    }

    /** What a rank, or the officer for that area, may do for the town. */
    public enum Act {
        /** Place blueprints and claim posts, ring the Hall's bell: anything that spends the ledger. */
        BUILD(Rank.STEWARD),
        /** Hold festivals, invite guests of honour. */
        FESTIVAL(Rank.STEWARD),
        /** Spend the town's fund ({@code core.money.TownFund}) on something that belongs to the town. */
        FUND(Rank.STEWARD, Office.TREASURER),
        /** Plant a War Banner, run its camp, sound the assault. */
        WAR_BANNER(Rank.STEWARD, Office.MARSHAL),
        /** Speak for the town to a rival city's chief: words, pacts, paid raids, tribute, stopping trade. */
        DEAL(Rank.STEWARD, Office.ENVOY),
        /** Call a grand act, which takes the fund, the army and the cities' goodwill at once: no one office covers it. */
        GRAND_ACT(Rank.STEWARD),
        /** Break a pact, or a promise, the town made to a city. Marks the town's name, so it is asked twice. */
        BREAK_WORD(Rank.LEADER, Office.ENVOY),
        /** Besiege a city under treaty with the town. Marks the town's name, so it is asked twice. */
        BESIEGE_FRIEND(Rank.LEADER, Office.MARSHAL),
        /** Besiege or raid a city of a side the town is at peace with, which is a war for the town and its allies. Asked twice. */
        START_WAR(Rank.LEADER, Office.MARSHAL),
        /** Rename the town, name stewards, pay a member from the town's fund, and (later) declare alliance, rivalry, war or peace. */
        LEAD(Rank.LEADER);

        /** The lowest rank allowed. */
        public final Rank needs;
        /** The office that allows it at any rank, or null. */
        public final Office office;

        Act(Rank needs) {
            this(needs, null);
        }

        Act(Rank needs, Office office) {
            this.needs = needs;
            this.office = office;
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

    /** The offices a member acts with: all of them in a small team, which has no ranks in practice. */
    public static Set<Office> acting(Set<Office> held, int members) {
        return members <= SMALL_TEAM ? EnumSet.allOf(Office.class) : held;
    }

    /** Whether the rank alone allows it. */
    public static boolean may(Rank acting, Act a) {
        return acting.ordinal() <= a.needs.ordinal();
    }

    public static boolean may(Rank acting, Set<Office> offices, Act a) {
        return may(acting, a) || a.office != null && offices.contains(a.office);
    }

    /** Who may do it, as the end of "Only Oakmere's ... can do that." */
    public static String who(Act a) {
        return "leader" + (a.needs == Rank.LEADER ? "" : a.office == null ? " or a steward" : ", a steward") + (a.office == null ? "" : " or its " + a.office.displayName);
    }

    /** Why the leader can't give {@code player} an office now, or empty. */
    public static Optional<String> officeRefusal(boolean member, boolean isLeader) {
        if (!member) return Optional.of("Only a member of your town can hold an office.");
        if (isLeader) return Optional.of("You lead the town, so you may do all its offices do.");
        return Optional.empty();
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
