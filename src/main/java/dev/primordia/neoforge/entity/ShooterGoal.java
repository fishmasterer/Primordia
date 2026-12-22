package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.PackPlaces;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.progress.StageGoals;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * How a companion or an ordinary wild creature with a ranged part ({@link Shot}) stands in a fight: 6 to 10 blocks off,
 * stepping sideways until nothing friendly is in the way, backing off when its target comes within 4, and biting when it
 * is cornered. {@link CreatureMoves} looses the shot itself. Prey that can't fight back is simply bitten, unless it is
 * up in the air. Bosses have their own places.
 */
final class ShooterGoal extends Goal {
    /** How long it can't get away before it turns and bites, and how long it keeps at it (ticks). */
    private static final int STUCK_TICKS = 15, BITE_TICKS = 40;
    private final CreatureEntity c;
    private int stuck, biteUntil, repath;
    private boolean left;

    ShooterGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity t = c.getTarget();
        return t != null && t.isAlive() && c.canAttack(t) && !c.isBaby() && !c.isDowned() && c.tickCount >= biteUntil
                && (c.isTame() || c.rank() == StageGoals.Rank.NORMAL && !c.getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG))
                && Shot.isRanged(c.abilities()) && (fightsBack(t) || t.getY() - c.getY() > 2.5);
    }

    private static boolean fightsBack(LivingEntity t) {
        return t instanceof Player || t instanceof net.minecraft.world.entity.monster.Enemy || t instanceof Mob m && m.getTarget() != null;
    }

    @Override
    public void start() {
        stuck = 0;
        repath = 0;
        left = (c.getId() & 1) == 0;
    }

    @Override
    public void stop() { c.getNavigation().stop(); }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        LivingEntity t = c.getTarget();
        if (t == null || c.combat().busy() || c.combat().pinned()) return; // the tell and the recovery own the body
        c.getLookControl().setLookAt(t, 30, 30);
        double d = c.distanceTo(t);
        if (d < Shot.CORNERED) {
            if (++stuck >= STUCK_TICKS || c.horizontalCollision) { // no way out: the melee goal takes over for a while
                biteUntil = c.tickCount + BITE_TICKS;
                return;
            }
        } else stuck = 0;
        if (--repath > 0 && !c.getNavigation().isDone()) return;
        Vec3 to = standSpot(t);
        if (to == null) {
            c.getNavigation().stop();
            return;
        }
        repath = 10;
        if (!c.getNavigation().moveTo(to.x, to.y, to.z, d < Shot.BACK_OFF ? 1.3 : 1.1)) left = !left;
    }

    /**
     * Where to stand against {@code t} now, or null to stay: the one place that decides it. Against a boss it keeps
     * behind a Bruiser of the same pack, a little to one side so its line stays clear.
     */
    @org.jetbrains.annotations.Nullable
    private Vec3 standSpot(LivingEntity t) {
        Vec3 off = c.position().subtract(t.position()).multiply(1, 0, 1);
        if (off.lengthSqr() < 1e-4) off = new Vec3(1, 0, 0);
        double d = off.length();
        Vec3 out = off.scale(1 / d);
        double hold = (Shot.HOLD_MIN + Math.min(Shot.HOLD_MAX, Shot.of(c.abilities()).map(s -> s.range).orElse(Shot.HOLD_MAX))) / 2;
        double[] cover = behindBruiser(t, off, hold);
        if (cover != null) return t.position().add(cover[0], 0, cover[1]);
        return switch (Shot.step(d)) {
            case -1, 1 -> t.position().add(out.scale(hold));
            default -> {
                if (c.getSensing().hasLineOfSight(t) && !friendInTheWay(t)) yield null;
                // A step round, a sixth of a circle, always the same way until that way is shut.
                yield t.position().add(out.yRot((float) (left ? Math.PI / 6 : -Math.PI / 6)).scale(hold));
            }
        };
    }

    private double[] behindBruiser(LivingEntity t, Vec3 off, double hold) {
        CreatureEntity boss = c.packFight().placeBoss();
        if (boss == null) return null;
        return c.level().getEntitiesOfClass(CreatureEntity.class, boss.getBoundingBox().inflate(4),
                        o -> o != c && o.isAlive() && o.packFight().boss() == boss && c.isAlliedTo(o) && o.packFight().place() == PackPlaces.Place.FRONT)
                .stream().findFirst().map(o -> PackPlaces.shooter(off.x, off.z, o.getX() - t.getX(), o.getZ() - t.getZ(), hold)).orElse(null);
    }

    private boolean friendInTheWay(LivingEntity t) {
        return !c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().minmax(t.getBoundingBox()),
                e -> e != c && e != t && e.isAlive() && (e == c.getOwner() || c.isAlliedTo(e))
                        && Shot.blocks(c.getX(), c.getZ(), t.getX(), t.getZ(), e.getX(), e.getZ(), e.getBbWidth() / 2 + 0.3)).isEmpty();
    }

}
