package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Keeps an apex's fight in its lair, and a champion's in its camp or square ({@link ArenaRules}): it goes no further than {@link ArenaRules#PAST_RING} blocks
 * past its ring, and nobody further out than that can hurt it ({@link ClosedHide}) or count as fighting it, so walking out ends the fight
 * through its recovery. An apex from before lairs were arenas has no ring saved and is left as it was.
 */
public final class LairRing {
    /** Saved in the entity's own persistent data beside its lair: the ring's middle, and how far out it stands. */
    private static final String TAG_MIDDLE = "PrimordiaRingMiddle", TAG_RING = "PrimordiaRing";
    /** With nobody to fight outside its ring, it looks for the way back this often. */
    private static final int BACK_TICKS = 20;
    /** How fast it walks back, of its own speed. */
    private static final double BACK_SPEED = 1.0;

    private final CreatureEntity boss;

    LairRing(CreatureEntity boss) {
        this.boss = boss;
    }

    /** Its ring's middle and how far out it stands. */
    public void set(BlockPos middle, int ring) {
        boss.getPersistentData().putLong(TAG_MIDDLE, middle.asLong());
        boss.getPersistentData().putInt(TAG_RING, ring);
    }

    /** How far out its ring stands, or 0 if it has none. */
    public int ring() { return boss.getPersistentData().getInt(TAG_RING); }

    /** Whether it is bound to its ring now. A calmed apex comes to its friends' defence wherever they are. */
    private boolean holds() {
        return (boss.isApex() || boss.champion().on()) && !boss.level().isClientSide && !boss.isCalm() && boss.recovery().applies() && ring() > 0;
    }

    /** The first free block over the middle of its floor, or null if it has no ring. */
    @org.jetbrains.annotations.Nullable BlockPos centre() { return ring() > 0 ? BlockPos.of(boss.getPersistentData().getLong(TAG_MIDDLE)) : null; }

    private Vec3 middle() { return Vec3.atBottomCenterOf(BlockPos.of(boss.getPersistentData().getLong(TAG_MIDDLE))); }

    private boolean out(double x, double z) {
        Vec3 m = middle();
        return ArenaRules.outside(x - m.x, z - m.z, ring());
    }

    /** Whether this spot is outside the fight. */
    public boolean outside(double x, double z) { return holds() && out(x, z); }

    boolean outside(LivingEntity e) { return outside(e.getX(), e.getZ()); }

    /** Whether it may not go here: past the end of its fight, or, at home with nobody to fight, up against its ring. */
    private boolean beyond(double x, double z) {
        if (!boss.presence()) return outside(x, z);
        Vec3 m = middle();
        double most = ring() - LairLife.OFF_RING;
        return ring() > 0 && (x - m.x) * (x - m.x) + (z - m.z) * (z - m.z) > most * most;
    }

    /** {@code move} without the part that would carry it further out past the edge. */
    Vec3 hold(Vec3 move) {
        if (move.x == 0 && move.z == 0 || !beyond(boss.getX() + move.x, boss.getZ() + move.z)) return move;
        Vec3 m = middle(), off = new Vec3(boss.getX() - m.x, 0, boss.getZ() - m.z).normalize();
        double outward = move.x * off.x + move.z * off.z;
        return outward <= 0 ? move : new Vec3(move.x - off.x * outward, move.y, move.z - off.z * outward);
    }

    /** {@code p}, or the nearest spot at least {@code margin} inside its ring and no lower than its floor. */
    Vec3 inside(Vec3 p, double margin) {
        if (!holds()) return p;
        Vec3 m = middle(), off = p.subtract(m).multiply(1, 0, 1);
        double most = Math.max(0, ring() - margin);
        if (off.length() > most) off = off.normalize().scale(most);
        return new Vec3(m.x + off.x, Math.max(p.y, m.y), m.z + off.z);
    }

    /** Every server tick: with nobody left to fight in here, it walks back inside its ring. */
    void tick() {
        if (!Ticks.every(boss, BACK_TICKS) || !holds() || boss.presence()) return; // LairLife keeps one that has nobody to fight at home
        LivingEntity t = boss.getTarget();
        if (t != null && outside(t)) boss.setTarget(t = null);
        if (t != null || boss.isNoAi() || boss.isLeashed() || boss.isAsleep() || boss.combat().busy() || boss.bossUnstick().leaping()) return;
        Vec3 m = middle();
        double dx = boss.getX() - m.x, dz = boss.getZ() - m.z;
        if (dx * dx + dz * dz > ring() * ring()) boss.getNavigation().moveTo(m.x, m.y, m.z, BACK_SPEED);
    }
}
