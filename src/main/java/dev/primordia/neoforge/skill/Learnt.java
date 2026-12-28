package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.entity.Stuns;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * What a fighter has learnt and wears, on a hit: skills, talents, Prowess and the books on a weapon all go through {@link #raise}, so that
 * together they come to no more than {@link CombatRules#LEARNT_MOST_AT_BOSSES} against a rival chief, a giant or an apex.
 */
public final class Learnt {
    private Learnt() {}

    /** The hit being worked out now, and what it was raised by so far. One hit's listeners all run before the next hit's. */
    private static DamageContainer hit;
    private static double already;

    /** Multiplies a hit by {@code by}, or by what is left of the most against a boss. */
    public static void raise(LivingIncomingDamageEvent e, double by) {
        if (by > 1 && Stuns.boss(e.getEntity())) {
            if (hit != e.getContainer()) {
                hit = e.getContainer();
                already = 1;
            }
            by = CombatRules.learnt(already, by);
            already *= by;
        }
        e.setAmount((float) (e.getAmount() * by));
    }
}
