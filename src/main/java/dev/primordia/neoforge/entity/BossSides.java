package dev.primordia.neoforge.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Whoever has just been hurt can't be hurt again by an equal blow for half a second. On a boss each player and their
 * pack have a half second of their own, so friends' blows don't cancel each other out. Not saved.
 */
final class BossSides {
    private record Blow(long until, float amount) {}

    private final CreatureEntity boss;
    private final Map<UUID, Blow> blows = new HashMap<>();

    BossSides(CreatureEntity boss) { this.boss = boss; }

    /** The player behind a blow, or null if there is none or this isn't a boss. */
    @Nullable
    UUID of(DamageSource source) {
        if (boss.level().isClientSide || !boss.recovery().applies()) return null;
        if (source.getEntity() instanceof Player p) return p.getUUID();
        if (!(source.getEntity() instanceof CreatureEntity c) || !c.isTame()) return null;
        if (c.getOwnerUUID() != null) return c.getOwnerUUID();
        return c.packFight().leader() instanceof LivingEntity leader ? leader.getUUID() : null; // a tribe's kin strike for whom they follow
    }

    /** What is left of {@code side}'s half second, and the blow that began it, in place of everyone's. */
    void before(UUID side) {
        if (boss.invulnerableTime == 0) blows.clear(); // over for all, or lifted for this blow (a fan's next quill)
        Blow b = blows.get(side);
        boss.invulnerableTime = b == null ? 0 : left(b);
        boss.lastBlow(b == null ? 0 : b.amount);
    }

    /** Keeps {@code side}'s, and leaves the longest of all on the boss. */
    void after(UUID side) {
        blows.put(side, new Blow(now() + boss.invulnerableTime, boss.lastBlow()));
        blows.values().removeIf(b -> left(b) == 0);
        boss.invulnerableTime = blows.values().stream().mapToInt(this::left).max().orElse(0);
    }

    private int left(Blow b) { return (int) Math.max(0, b.until - now()); }

    private long now() { return boss.level().getGameTime(); }
}
