package dev.primordia.core.civ.war;

import java.util.Optional;

/**
 * Sieges between player towns at war (rival multiplayer design, step 8). A town raid with players as the raiders:
 * declared by day, fought at the next dusk after a defender was online at midday, won by holding the square until its
 * meter fills, lost at dawn. Only the war's aim is at stake. Pure rules.
 */
public final class PlayerSiegeRules {
    private PlayerSiegeRules() {}

    /** A declarer stands this close to the defender's Hall (blocks). */
    public static final int DECLARE_RANGE = 160;
    /** After any siege, nobody may besiege the defender for this many of its online days. */
    public static final int IMMUNE_ANY = 3;
    /** After a siege, the same attacker waits this many of the defender's online days. */
    public static final int IMMUNE_SAME = 7;
    /** Days with no defender online at midday before the siege is fought against the guards alone, at half stakes. */
    public static final int ABSENT_DAYS = 3;
    /** A city aim: the attacker's win sets the defender's loyalty there, and the attacker's Force bar, to this. */
    public static final int CITY_OPEN = 50;
    /** A city aim: a repulsed attacker loses this much of its fullest bar there. */
    public static final int CITY_REPULSED = -25;

    /** Why a siege can't be declared now, or empty. */
    public static Optional<String> refusal(boolean atWar, boolean byDay, double distanceToHall, boolean pending, long defenderOnline,
                                           long immuneUntil, long sameAttackerUntil) {
        if (!atWar) return Optional.of("Your town isn't at war with that town.");
        if (!byDay) return Optional.of("A siege is declared by day.");
        if (distanceToHall > DECLARE_RANGE) return Optional.of("Go within " + DECLARE_RANGE + " blocks of their Hall to declare.");
        if (pending) return Optional.of("A siege on that town is already set.");
        if (defenderOnline < immuneUntil) return Optional.of("That town was besieged lately. It is safe for " + (immuneUntil - defenderOnline) + " more of its days.");
        if (defenderOnline < sameAttackerUntil)
            return Optional.of("You besieged that town lately. Wait " + (sameAttackerUntil - defenderOnline) + " more of its days.");
        return Optional.empty();
    }

    /** How the siege is fought tonight: in full, against the guards alone at half stakes, or not yet. */
    public enum Tonight { WAIT, FIGHT, GUARDS_ONLY }

    /** At dusk: fight if a defender was online at midday, guards alone after {@link #ABSENT_DAYS} days without one. */
    public static Tonight atDusk(boolean defenderSeenAtMidday, long declaredDay, long today) {
        if (defenderSeenAtMidday) return Tonight.FIGHT;
        if (today - declaredDay >= ABSENT_DAYS) return Tonight.GUARDS_ONLY;
        return Tonight.WAIT;
    }

    /** A Tribute win takes a fifth of each good (half that at half stakes). */
    public static long tribute(long stock, boolean half) {
        return Math.max(0, stock / (half ? 10 : 5));
    }

    /** A repulsed Tribute attacker pays a tenth of its wealth (half that at half stakes). */
    public static long repulsed(long wealth, boolean half) {
        return Math.max(0, wealth / (half ? 20 : 10));
    }

    /** A guards-only siege: the defender holds if its guards are at least the attackers who came. */
    public static boolean guardsHold(int guards, int attackers) {
        return guards >= attackers;
    }
}
