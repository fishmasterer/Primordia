package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.BossReach;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * A wild boss's hide closes to a fighter it has no way to (rules in {@link BossReach}): their hits do nothing until it
 * can get at them again. While an alpha walks back to its herd it is closed to everyone,
 * and an apex's is closed to anyone outside its ring ({@link LairRing}). Not saved.
 */
public final class ClosedHide {
    /** The furthest a fighter is watched. */
    private static final double RANGE = 64;
    /** Hits turned away this close together make one clang. */
    private static final int CLANG_TICKS = 5;
    private static final DustParticleOptions GREY = new DustParticleOptions(new Vector3f(0.55f, 0.55f, 0.55f), 1.2f);

    private final CreatureEntity boss;
    /** The fighters it has no way to, with the game time that began. */
    private final Map<LivingEntity, Long> noWay = new HashMap<>();
    private long lastClang;

    ClosedHide(CreatureEntity boss) { this.boss = boss; }

    private long now() { return boss.level().getGameTime(); }

    /** Every server tick, after its target is settled. */
    void tick() {
        if (!Ticks.every(boss, BossReach.LOOK_TICKS)) return;
        if (!boss.recovery().applies()) {
            noWay.clear();
            return;
        }
        noWay.keySet().removeIf(f -> !f.isAlive() || f.isRemoved() || f.level() != boss.level() || f.distanceTo(boss) > RANGE);
        var fighters = new ArrayList<>(boss.recovery().fighters().keySet());
        for (LivingEntity f : noWay.keySet()) if (!fighters.contains(f)) fighters.add(f);
        LivingEntity target = boss.getTarget();
        if (target != null && BossRecovery.playersSide(target) && !fighters.contains(target)) fighters.add(target);
        // Only so many searches a second: whoever was looked at longest ago comes first.
        fighters.sort(Comparator.comparingLong(boss.bossUnstick()::lookedAt));
        for (LivingEntity f : fighters) {
            if (hasWay(f)) noWay.remove(f);
            else noWay.putIfAbsent(f, now());
        }
    }

    private boolean hasWay(LivingEntity f) {
        if (boss.rush().swimsTo(f)) return true;
        if (f != boss.getTarget()) return boss.bossUnstick().canReach(f);
        return boss.bossUnstick().onItsWay() || boss.bossUnstick().canReach(f) && !boss.bossUnstick().noWay();
    }

    /** Whether {@code who} can't hurt it. */
    public boolean closedTo(LivingEntity who) {
        if (boss.leash().returning() || boss.bossUnstick().ring().outside(who)) return true;
        Long since = noWay.get(who);
        return since != null && BossReach.closed(now() - since) && !boss.inStrikeReach(who, 0);
    }

    boolean closedTo(@Nullable Entity by) {
        LivingEntity fighter = BossRecovery.fighter(by);
        return fighter != null && boss.recovery().applies() && closedTo(fighter);
    }

    /** Whether a hit does nothing, with a dull clang and grey sparks to say so. */
    boolean turns(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !closedTo(source.getEntity())) return false;
        if (now() - lastClang < CLANG_TICKS || !(boss.level() instanceof ServerLevel level)) return true;
        lastClang = now();
        double w = boss.getBbWidth() * 0.35;
        level.playSound(null, boss.getX(), boss.getY(0.6), boss.getZ(), PrimordiaSounds.CLANG.get(), SoundSource.HOSTILE, 0.5f, 0.6f);
        level.sendParticles(GREY, boss.getX(), boss.getY(0.6), boss.getZ(), 14, w, 0.4, w, 0);
        LivingEntity by = BossRecovery.fighter(source.getEntity());
        ServerPlayer p = by == null ? null : whoseBlow(by);
        if (p != null) Notify.bar(p, Notify.Tone.NOTE, boss.leash().returning() ? "entity.closed_hide.going_back"
                : boss.bossUnstick().ring().outside(by) ? "entity.lair_ring.too_far" : "entity.closed_hide.no_way");
        return true;
    }

    /** The player who sent {@code by}, or is it. */
    @Nullable
    private static ServerPlayer whoseBlow(LivingEntity by) {
        return by instanceof ServerPlayer p ? p : by instanceof OwnableEntity o && o.getOwner() instanceof ServerPlayer p ? p : null;
    }
}
