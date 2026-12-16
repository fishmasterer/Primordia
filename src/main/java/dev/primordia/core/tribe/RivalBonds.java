package dev.primordia.core.tribe;

import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.tribe.RivalTribe.Route;

/**
 * The numbers behind rival feuds and living alliances (docs/rival-relations.md, Fable design, 16 Dec 2026). Plain
 * Java so they can be tested without Minecraft. All numbers invented, test at checkpoint.
 *
 * <p>Feuds: each pair of a tribe's rivals has its own meter in the relations ledger. Helping or hurting one rival
 * ripples to the others it feuds with or is friends with. Alliances: a rival won by Trade or Trials stays a live ally
 * that defends you, joins your raids, calls for help, and can be armed.
 */
public final class RivalBonds {
    private RivalBonds() {}

    // ---- feuds ------------------------------------------------------------------------------------------------

    public enum Bond {
        FEUD("Feud with"), FRIENDS("Friends with"), NONE("");
        public final String words;
        Bond(String words) { this.words = words; }
    }

    /** The three pair meters dealt to every tribe's rivals: one feud, one wary pair, one friendship. */
    public static final int FEUD_START = -60, WARY_START = -20, FRIENDS_START = 30;
    /** Bond bands: at or below this is a feud, at or above this are friends. */
    public static final int FEUD_AT = -50, FRIENDS_AT = 10;

    public static Bond bond(int pairMeter) {
        if (pairMeter <= FEUD_AT) return Bond.FEUD;
        if (pairMeter >= FRIENDS_AT) return Bond.FRIENDS;
        return Bond.NONE;
    }

    /** Pair number {@code k} in pair order: (0,1), (0,2), (1,2), (0,3), (1,3), (2,3), ... (each new rival pairs with the older ones). */
    public static int pairIndex(int i, int j) {
        int lo = Math.min(i, j), hi = Math.max(i, j);
        return hi * (hi - 1) / 2 + lo;
    }

    /**
     * The starting meter for the pair of rivals {@code i} and {@code j} (their {@link RivalTribe#index}s): the three
     * values above in an order shuffled by the player tribe's {@code seed}, cycling for pairs beyond the third.
     */
    public static int pairStart(int i, int j, long seed) {
        int[] values = {FEUD_START, WARY_START, FRIENDS_START};
        int[][] orders = {{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        int[] order = orders[(int) Math.floorMod(mix(seed), 6L)];
        return values[order[pairIndex(i, j) % 3]];
    }

    /**
     * How the player's meter with rival B moves when their meter with rival A moved by {@code delta} through a
     * deliberate act, given A and B's pair meter: half the opposite for a feud, a third the same for friends.
     */
    public static int ripple(int pairMeter, int delta) {
        return switch (bond(pairMeter)) {
            case FEUD -> -delta / 2;
            case FRIENDS -> delta / 3;
            case NONE -> 0;
        };
    }

    /** One-off meter change for rival B when rival A is won by {@code route}. */
    public static int winRipple(int pairMeter, Route route) {
        boolean ally = route != Route.RAID;
        return switch (bond(pairMeter)) {
            case FEUD -> ally ? -15 : 20;
            case FRIENDS -> ally ? 15 : -25;
            case NONE -> 0;
        };
    }

    // ---- who is an ally ---------------------------------------------------------------------------------------

    /** Whether a won rival can become an ally: won by Trade or Trials. */
    public static boolean allyRoute(RivalTribe r) {
        return r.wonBy().map(w -> w != Route.RAID).orElse(false);
    }

    /** A live ally: won by Trade or Trials and the ledger stance is Allied. */
    public static boolean isAlly(RivalTribe r, Stance stance) {
        return allyRoute(r) && stance == Stance.ALLIED;
    }

    /** Whether a broken alliance should re-form now. */
    public static boolean reforms(RivalTribe r, Stance stance, int meter) {
        return allyRoute(r) && stance != Stance.ALLIED && meter >= RelationRules.ALLY_MIN;
    }

    // ---- a) defending you ---------------------------------------------------------------------------------------

    public static final int HELPER_DELAY_TICKS = 10 * 20, HELPERS = 2, HELPERS_CLOSE = 3, HELPERS_CLOSE_METER = 85;

    /** Fighters an ally sends when its friend is not the raider: 2, or 3 at meter 85+, never more than it has. */
    public static int helpers(int meter, int members, boolean friendsWithRaider) {
        if (friendsWithRaider) return 0;
        return Math.max(0, Math.min(members, meter >= HELPERS_CLOSE_METER ? HELPERS_CLOSE : HELPERS));
    }

    // ---- b) joining your raid -----------------------------------------------------------------------------------

    public static final int WAR_PARTY = 3, WAR_PARTY_COST = 10;
    public static final long WAR_PARTY_TICKS = 12_000;
    public static final double HORN_RANGE = 16;

    public enum PartyAnswer { SENT, NOT_CLOSE_ENOUGH, ALREADY_TODAY, NO_MEMBERS }

    /** Whether an ally sends a war party when the chief blows the horn at its Totem. */
    public static PartyAnswer warParty(int meter, int members, long lastPartyDay, long today) {
        if (meter < RelationRules.ALLY_MIN) return PartyAnswer.NOT_CLOSE_ENOUGH;
        if (lastPartyDay == today) return PartyAnswer.ALREADY_TODAY;
        if (members <= 0) return PartyAnswer.NO_MEMBERS;
        return PartyAnswer.SENT;
    }

    // ---- c) calling for help ------------------------------------------------------------------------------------

    public static final double CALL_CHANCE = 0.25;
    public static final int CALL_GAP_DAYS = 3, CALL_REACH = 48, ATTACKERS_MIN = 3, ATTACKERS_MAX = 4;
    public static final int ANSWERED_METER = 10, ANSWERED_DNA = 30, IGNORED_METER = -15;
    public static final double CHIEF_RANGE = RivalRaidRules.CHIEF_RANGE;

    /**
     * Whether an ally may roll for a call for help at dawn: none open for the tribe, none from this ally in the last
     * {@link #CALL_GAP_DAYS} days, the chief online and home, and no raid on the tribe.
     */
    public static boolean callEligible(boolean enabled, boolean anyOpen, long lastCallDay, long today, boolean chiefHome, boolean raidOn) {
        return enabled && !anyOpen && chiefHome && !raidOn && (lastCallDay < 0 || today - lastCallDay >= CALL_GAP_DAYS);
    }

    public static boolean callRolls(double random) {
        return random < CALL_CHANCE;
    }

    /** Members an ally keeps after an ignored call: one fewer, never its last. */
    public static int afterIgnored(int members) {
        return members > 1 ? members - 1 : members;
    }

    // ---- d) arming --------------------------------------------------------------------------------------------

    public static final int WEAPONS_PER_LEVEL = 4, MAX_ARMS = 3;
    public static final double ARMS_STEP = 0.15;

    public static int armsLevel(int weaponsGiven) {
        return Math.min(MAX_ARMS, Math.max(0, weaponsGiven) / WEAPONS_PER_LEVEL);
    }

    /** Whether one more weapon still counts (below the top level). */
    public static boolean takesWeapon(int weaponsGiven) {
        return Math.max(0, weaponsGiven) < MAX_ARMS * WEAPONS_PER_LEVEL;
    }

    /** Extra share of health and damage for an arms level (0.15 a level). */
    public static double armsBonus(int level) {
        return ARMS_STEP * Math.max(0, Math.min(MAX_ARMS, level));
    }

    private static long mix(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
