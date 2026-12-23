package dev.primordia.core.civ.war;

import java.util.Optional;

/**
 * Sieges between player towns at war (rival multiplayer design, step 8). A town raid with players as the raiders:
 * declared by day, fought at the next dusk after a defender was online at midday, won by holding the square until its
 * meter fills, lost at dawn. Only the war's aim is at stake, and one siege settles the war. The siege of a held city a
 * war was declared for follows the same clock. Pure rules.
 */
public final class PlayerSiegeRules {
    private PlayerSiegeRules() {}

    /** A declarer stands this close to the defender's Hall (blocks). */
    public static final int DECLARE_RANGE = 160;
    /** After a siege it lost, nobody may war on the defender for this many of its online days. */
    public static final int IMMUNE_ANY = 3;
    /** After any siege, the same attacker waits this many of the defender's online days. */
    public static final int IMMUNE_SAME = 7;
    /** Days with no defender online at midday before the siege is fought against the guards alone, at half stakes. */
    public static final int ABSENT_DAYS = 3;
    /** Days a declared war must stand before its siege can be declared. */
    public static final int WARNING_DAYS = 1;
    /** A fighter knocked out in a siege between towns doesn't count in the square for this long (ticks). */
    public static final int BENCHED = 20 * 20;
    /** What a town that lost a city in a war keeps there, as after a rebellion. */
    public static final int CITY_LOST = 25;

    /** Whether a war declared on {@code since} has stood long enough on {@code today} for a siege. */
    public static boolean warned(long since, long today) {
        return today - since >= WARNING_DAYS;
    }

    /** Why the defender is safe from a new war or siege by this attacker, or empty. */
    public static Optional<String> safe(long defenderOnline, long immuneUntil, long sameAttackerUntil) {
        if (defenderOnline < immuneUntil) return Optional.of("That town lost a siege lately. It is safe for " + (immuneUntil - defenderOnline) + " more of its days.");
        if (defenderOnline < sameAttackerUntil)
            return Optional.of("You besieged that town lately. Wait " + (sameAttackerUntil - defenderOnline) + " more of its days.");
        return Optional.empty();
    }

    /** Why a siege can't be declared now, or empty. */
    public static Optional<String> refusal(boolean atWar, boolean warned, boolean byDay, double distanceToHall, boolean pending, long defenderOnline,
                                           long immuneUntil, long sameAttackerUntil) {
        if (!atWar) return Optional.of("Your town isn't at war with that town.");
        if (!warned) return Optional.of("The war was declared today. Sieges start tomorrow.");
        if (!byDay) return Optional.of("A siege is declared by day.");
        if (distanceToHall > DECLARE_RANGE) return Optional.of("Go within " + DECLARE_RANGE + " blocks of their Hall to declare.");
        if (pending) return Optional.of("A siege on that town is already set.");
        return safe(defenderOnline, immuneUntil, sameAttackerUntil);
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
