package dev.primordia.core.civ.war;

import dev.primordia.core.companion.CombatRules;

/**
 * Vanilla gear on town guards (vanilla bridges audit, idea 9, after MineColonies; Fable review 24 Dec 2026). A
 * player hands their own town's guard a helmet, a chestplate or a sword. Gear counts for less than on a player, so it
 * helps a guard hold against raiders and monsters without making guards the answer to everything:
 *
 * <ul>
 *   <li>Armour: helmet and chestplate only, their points summed and capped at iron's (8), and then counted against the
 *       body's own defence as worn armour is for a player ({@link CombatRules#bodyBonusWithGear}).</li>
 *   <li>Swords: +1 attack for wood, stone or gold, +2 for iron and better, whatever the sword's own number. Bows do
 *       nothing.</li>
 *   <li>Every blow taken wears each piece by {@link #WEAR_PER_BLOW}.</li>
 *   <li>Gear never counts against a player or a creature, so it changes nothing in a town war or a fight with a
 *       neighbour; only raiders and monsters feel it.</li>
 * </ul>
 */
public final class GuardGear {
    private GuardGear() {}

    /** Armour points that count at most: an iron helmet and chestplate. */
    public static final int ARMOUR_CAP = 8;
    public static final int WEAR_PER_BLOW = 3;
    /** A sword's attack, by tier. */
    public static final int SWORD_LOW = 1, SWORD_HIGH = 2;

    /** The armour points worn gear counts for. */
    public static int armour(int helmet, int chestplate) {
        return Math.min(ARMOUR_CAP, Math.max(0, helmet) + Math.max(0, chestplate));
    }

    /** What worn gear adds on top of the body's own defence: the bigger counts in full, half the smaller. */
    public static double armourBonus(double body, int gear) {
        return CombatRules.bodyBonusWithGear(gear, body, CombatRules.ARMOUR_OVERLAP);
    }

    /** A sword's attack bonus: {@code ironOrBetter} for iron, diamond, netherite and the like. */
    public static int swordBonus(boolean ironOrBetter) {
        return ironOrBetter ? SWORD_HIGH : SWORD_LOW;
    }
}
