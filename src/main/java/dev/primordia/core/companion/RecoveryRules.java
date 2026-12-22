package dev.primordia.core.companion;

import dev.primordia.core.progress.StageGoals;

/**
 * Big creatures (alphas, giants and apexes) recover between fights, so nobody can wear one down by dying, respawning
 * at a Nest close by and coming back to the damage they left. A fight is an exchange of blows with a player's side.
 * Once a recovery starts it runs to full health whatever hits the creature: the next attempt is a new fight.
 * Pure rules; {@code neoforge.entity.BossRecovery} keeps the state.
 */
public final class RecoveryRules {
    private RecoveryRules() {}

    /** With no blow exchanged with a player's side for this long (15 s), the fight is over. */
    public static final int FIGHT_OVER_TICKS = 300;
    /**
     * A pack creature that goes down this close to such a fight never dies of it: its clock runs even with its owner
     * beside it, and when it runs out the creature gets up, whatever is near. Its owner is too busy to feed it.
     */
    public static final double PACK_SPARED_RANGE = 32;
    /** A boss that landed a blow this lately (3 s) can reach who it is fighting. */
    public static final int LANDED_TICKS = 60;
    /** From nothing to full health takes this long (10 s). */
    public static final int RECOVER_TICKS = 200;

    /** The same creatures that stagger: alphas, giants and apexes. */
    public static boolean recovers(StageGoals.Rank rank) {
        return StaggerRules.staggers(rank);
    }

    /**
     * Whether a hurt creature starts to recover: nobody is in the fight any more, and either the last of them died
     * just now or the fight has been quiet for {@link #FIGHT_OVER_TICKS}.
     *
     * @param standing   how many of the player's side exchanged blows with it lately and are still up
     * @param died       whether one of them has just died
     * @param sinceFight ticks since the last blow
     */
    public static boolean starts(int standing, boolean died, long sinceFight) {
        return sinceFight >= FIGHT_OVER_TICKS || (died && standing == 0);
    }

    /** Health given back over {@code ticks} of a recovery. */
    public static double heal(double maxHealth, int ticks) {
        return maxHealth * ticks / RECOVER_TICKS;
    }
}
