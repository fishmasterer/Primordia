package dev.primordia.core.battle;

import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a player has taught their troops, in a battle (docs/skills.md, "On a battlefield"). A troop's blows are none of a creature's moves, so what
 * hangs on a bite there hangs on a plain blow here, and what hangs on a tail slam or a gore sweep hangs on a sweep. The numbers are those of
 * {@link TechniqueRules}. A troop is held, pinned or tripped so once in {@link WeaponRules#SLOW_EVERY_TICKS}, whoever does it: there are many on each.
 */
public final class Lessons {
    /** Ticks one goes for whom it was sent at, and for which it keeps to whoever drew it off. */
    static final int SENT = 120;
    /** The most blocks a leap carries. */
    static final double LEAPS = 4;

    /** What a taught blow came to. */
    public enum Came { NOTHING, HELD, DOWN }

    private final Battle battle;

    Lessons(Battle battle) {
        this.battle = battle;
    }

    /**
     * A troop's blow or shot hurt another.
     *
     * @param hurtBefore who of its own player's hurt the same one last, within {@link TechniqueRules#PIN_WITHIN_TICKS}; or null
     * @param knows      what it was taught, or knows itself as a hero: {@link Talent#KIN_TRIP}, {@link Talent#KIN_HOLD}, {@link Talent#TWO_PIN}, {@link Talent#HOLD_ON}
     */
    public Came landed(Fighter by, Fighter to, @Nullable Fighter hurtBefore, Set<Talent> knows) {
        boolean plain = by.blow == null || by.blow == BlowKind.QUICK;
        if (by.blow == BlowKind.SWEEP && knows.contains(Talent.KIN_TRIP) && falls(by, to) && free(to)) return trips(to, TechniqueRules.TRIP_TICKS) ? Came.DOWN : Came.NOTHING;
        if (hurtBefore != null && hurtBefore != by && knows.contains(Talent.TWO_PIN) && (falls(by, to) || falls(hurtBefore, to)) && free(to)) return holds(to, TechniqueRules.PIN_TICKS);
        int bites = !plain ? 0 : knows.contains(Talent.HOLD_ON) ? TechniqueRules.HOLD_TICKS : knows.contains(Talent.KIN_HOLD) ? TechniqueRules.KIN_HOLD_TICKS : 0;
        return bites > 0 && falls(by, to) && free(to) ? holds(to, bites) : Came.NOTHING;
    }

    /** Whether one goes by another's size, as in {@link TechniqueRules#yields}. */
    private static boolean falls(Fighter by, Fighter to) {
        return Melee.size(to) <= Melee.size(by) * TechniqueRules.AS_BIG;
    }

    /** Whether this may be done to it now. From now on it may not for a while. Never to one who leads, and not where nobody reaches it. */
    private boolean free(Fighter to) {
        int now = battle.now();
        if (!to.up() || to.leader() || to.aloft || to.under || now < to.downUntil || now < to.sparedUntil) return false;
        to.sparedUntil = now + WeaponRules.SLOW_EVERY_TICKS;
        return true;
    }

    private Came holds(Fighter to, int ticks) {
        to.stuckUntil = battle.now() + ticks;
        return Came.HELD;
    }

    /** A player's jaws shut on a troop, or open again with {@code ticks} 0. */
    public void grips(Fighter to, int ticks) {
        if (!to.leader()) to.stuckUntil = battle.now() + ticks;
    }

    /** One goes down and can do nothing for so long. Returns whether it did: not one who leads, nor one in the air or underground. */
    public boolean trips(Fighter to, int ticks) {
        if (!to.up() || to.leader() || to.aloft || to.under) return false;
        to.downUntil = Math.max(to.downUntil, battle.now() + ticks);
        return true;
    }

    /** Troops of a player's near them who could turn on somebody now, the nearest first. */
    private List<Fighter> near(Fighter player, Predicate<Fighter> theirs) {
        int now = battle.now();
        return player.army.fighters.stream().filter(f -> !f.leader() && f.up() && f.off(player) <= TechniqueRules.TAUGHT_NEAR && theirs.test(f) && now >= f.downUntil && !f.pinned(now) && !f.crosses && !f.runs && !f.slips
                && (f.group == null || f.group.stance != Group.Stance.RUN)).sorted(Comparator.comparingDouble(player::off)).toList();
    }

    /**
     * A player's own near them go for one foe: as far as their group's orders let each of them leave its place.
     *
     * @param busy whether those too who have hurt somebody already
     */
    public int sends(Fighter player, Fighter to, Predicate<Fighter> theirs, boolean busy) {
        int n = 0;
        if (to.up() && to.army != player.army) for (Fighter f : near(player, theirs)) if (busy || f.foe == null || !f.foe.up() || f.foe.health >= f.foe.whole) {
            turns(f, to, SENT);
            n++;
        }
        return n;
    }

    private void turns(Fighter f, Fighter to, int ticks) {
        f.sent = to;
        f.sentUntil = battle.now() + ticks;
        if (f.landsAt < 0 && !to.out(f)) f.foe = to; // a blow that is on its way goes where it was meant to
    }

    /** They leap at one foe, no further than it is. Who leaps, and how far, for whoever moves the bodies: {@link Fighter#thrownX}. */
    public List<Fighter> leaps(Fighter player, Fighter to, Predicate<Fighter> theirs) {
        if (!to.up() || to.army == player.army) return List.of();
        List<Fighter> out = near(player, theirs).stream().filter(f -> f.range() <= 0 && f.landsAt < 0).limit(TechniqueRules.TAUGHT_MOST).toList();
        for (Fighter f : out) {
            turns(f, to, SENT);
            double d = f.off(to), far = Math.min(LEAPS, d - SoldierMind.gap(f, to));
            if (far <= 0) continue;
            f.thrownX += (to.x - f.x) / d * far;
            f.thrownZ += (to.z - f.z) / d * far;
            f.readyAt = Math.min(f.readyAt, battle.now() + 4); // and bite as they come down
        }
        return out;
    }

    /** Each troop near a player that is after them turns on the nearest of theirs instead, and that one on it. */
    public int drawsOff(Fighter player, Predicate<Fighter> theirs) {
        List<Fighter> own = near(player, theirs);
        int n = 0;
        if (!own.isEmpty()) for (Fighter e : player.army.enemy.fighters) {
            if (e.leader() || !e.up() || e.foe != player || e.landsAt >= 0 || e.off(player) > TechniqueRules.TAUGHT_NEAR) continue;
            Fighter f = own.stream().min(Comparator.comparingDouble(e::off)).orElseThrow();
            turns(e, f, TechniqueRules.DRAWN_OFF_TICKS);
            if (f.foe == null || !f.reaches(f.foe)) turns(f, e, TechniqueRules.DRAWN_OFF_TICKS); // one at a time
            n++;
        }
        return n;
    }
}
