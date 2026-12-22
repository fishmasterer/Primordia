package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.HealerRules;
import dev.primordia.neoforge.form.Shaken;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * Whom a wild boss has marked for healing in its sight (rules in {@link HealerRules}): it turns to them, warns, and comes
 * for them. If that lands they are {@link Shaken}. A taunt during the warning pulls it off. Not saved.
 */
public final class HealerMark {
    private final CreatureEntity boss;
    private final Map<LivingEntity, HealerRules.Counter> heals = new HashMap<>();
    @Nullable private LivingEntity marked, struckAt;
    private long markedAt, nextMark, comesAt;
    private boolean warning;

    HealerMark(CreatureEntity boss) { this.boss = boss; }

    private long now() { return boss.level().getGameTime(); }

    /** Whom it is about to go for. */
    @Nullable public LivingEntity marked() { return marked; }

    /** {@code by} ate, healed or got someone up in its sight. */
    void healed(LivingEntity by) {
        if (!boss.brain().runs() || boss.isCalm() || marked != null || now() < nextMark) return;
        heals.values().removeIf(c -> c.over(now()));
        if (!heals.computeIfAbsent(by, w -> HealerRules.heals()).add(now())) return;
        heals.clear();
        marked = by;
        markedAt = now();
        nextMark = now() + HealerRules.AGAIN_TICKS;
    }

    /** It lets the healer be: taunted off, or no way to them. */
    void clear() {
        marked = null;
        warning = false;
    }

    /** Every server tick, before it picks a move: turned to its healer, it stands and stares. */
    void tick() {
        if (marked == null) return;
        if (!warning && now() - markedAt > HealerRules.GIVES_UP_TICKS || !boss.threat().canFight(marked)) {
            clear();
            return;
        }
        if (!warning) return;
        if (boss.combat().busy()) { // stunned out of it
            warning = false;
            return;
        }
        boss.getNavigation().stop();
        boss.getLookControl().setLookAt(marked, 60, 60);
        if (Ticks.every(boss, 4) && boss.level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, marked.getX(), marked.getY() + marked.getBbHeight() + 0.4, marked.getZ(), 1, 0.15, 0.1, 0.15, 0);
    }

    /** With its target settled and free to act: whether the healer has it busy. Starts the warning if there was none. */
    boolean holds(LivingEntity target) {
        if (marked == null || target != marked) return false;
        if (!warning) {
            if (!boss.bossUnstick().canReach(marked)) {
                clear();
                return false;
            }
            warning = true;
            comesAt = now() + HealerRules.WARNING_TICKS;
            boss.snort();
        }
        return now() < comesAt;
    }

    /** The warning is over: it is coming. */
    boolean comes(LivingEntity target) { return warning && target == marked && now() >= comesAt; }

    void struckOut() {
        struckAt = marked;
        clear();
    }

    /** Its move is over. */
    void moveOver() { struckAt = null; }

    /** It hurt {@code who}. */
    void landed(LivingEntity who) {
        if (who != struckAt) return;
        struckAt = null;
        Shaken.shake(who, boss);
    }
}
