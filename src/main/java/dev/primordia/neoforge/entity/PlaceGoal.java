package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.FieldSkills;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.PackPlaces;
import dev.primordia.core.companion.PackPlaces.Place;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Takes a pack creature to its place around a boss and keeps it there ({@link PackPlaces}). When it isn't running the
 * melee goal bites: always for a Striker, once it stands in front for a Bruiser, and while the boss is open for a Runner
 * or a Flier. A Healer stays out of it.
 */
final class PlaceGoal extends Goal {
    private static final int REPATH = 10;

    private final CreatureEntity c;
    private int repath, goneIn;
    private boolean left, placed;

    PlaceGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        CreatureEntity boss = c.packFight().placeBoss();
        if (boss == null) {
            placed = false;
            goneIn = 0;
            return false;
        }
        Place place = c.packFight().place();
        LivingEntity owner = c.packFight().leader();
        if (DryFeet.keeps(c, boss) && place != Place.RANGE) {
            placed = false;
            return place == Place.FAR || c.isInWater() || !c.isWithinMeleeAttackRange(boss); // out of the water first
        }
        return switch (place) {
            case FLANK, RANGE -> false;
            case FAR -> true;
            case FRONT -> {
                double off = PackPlaces.apart(c.getX() - boss.getX(), c.getZ() - boss.getZ(), owner.getX() - boss.getX(), owner.getZ() - boss.getZ());
                placed = off <= (placed ? PackPlaces.FRONT_OFF : PackPlaces.FRONT_IN);
                yield !placed && !boss.combat().opening(); // all together on a boss that lies open
            }
            case CIRCLE, BEHIND -> !goesIn(boss, place);
        };
    }

    /** Darts in at an open boss, and out again when it winds up or after a moment. Checked once a tick. */
    private boolean goesIn(CreatureEntity boss, Place place) {
        PackPlan plan = PackPlan.of(c);
        if (plan != null && plan.covers(c)) return true; // to nip it away from a fallen packmate
        if (boss.combat().open()) {
            if (goneIn <= c.tickCount && place == Place.BEHIND && c.onGround() && c.distanceTo(boss) > 4) c.glideTo(boss.position());
            goneIn = c.tickCount + PackPlaces.DART_TICKS;
        } else if (boss.combatPhase() == Phase.TELL || boss.combatPhase() == Phase.STRIKE) goneIn = 0;
        return goneIn > c.tickCount;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        repath = 0;
        left = (c.getId() & 1) == 0;
    }

    @Override
    public void stop() { c.getNavigation().stop(); }

    @Override
    public void tick() {
        CreatureEntity boss = c.packFight().placeBoss();
        if (boss == null || c.combat().busy() || c.combat().pinned()) return;
        c.getLookControl().setLookAt(boss, 30, 30);
        if (--repath > 0 && !(c.getNavigation().isDone() && c.packFight().place() == Place.CIRCLE)) return;
        repath = REPATH;
        Vec3 to = spot(boss);
        if (to == null || to.subtract(c.position()).horizontalDistanceSqr() < (DryFeet.keeps(c, boss) && c.isInWater() ? 0.1 : 1)) {
            c.getNavigation().stop();
            return;
        }
        if (!c.getNavigation().moveTo(to.x, to.y, to.z, 1.25)) left = !left;
    }

    private Vec3 spot(CreatureEntity boss) {
        LivingEntity owner = c.packFight().leader();
        double dx = c.getX() - boss.getX(), dz = c.getZ() - boss.getZ(), edges = (boss.getBbWidth() + c.getBbWidth()) / 2;
        double[] at = switch (c.packFight().place()) {
            case FRONT -> PackPlaces.front(owner.getX() - boss.getX(), owner.getZ() - boss.getZ(), edges + 0.8);
            case CIRCLE -> PackPlaces.circle(dx, dz, edges + (PackPlaces.CIRCLE_MIN + PackPlaces.CIRCLE_MAX) / 2, left);
            case BEHIND -> PackPlaces.behind(boss.yBodyRot, edges + PackPlaces.BEHIND);
            case FAR -> far(boss, owner, dx, dz);
            default -> null;
        };
        Vec3 spot = at == null ? null : boss.position().add(at[0], 0, at[1]);
        return DryFeet.keeps(c, boss) ? DryFeet.near(c, spot == null ? boss.position() : spot) : spot;
    }

    /** The most hurt of its owner and the packmates falling back, if any is hurt. */
    private LivingEntity hurt() {
        LivingEntity owner = c.packFight().leader();
        return c.level().getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(FieldSkills.REACH),
                        e -> e.isAlive() && e.getHealth() < e.getMaxHealth() && (e == owner
                                || e != c && e instanceof CreatureEntity m && !m.isDowned() && m.packFight().fallingBack() && m.getOwner() == owner))
                .stream().min(java.util.Comparator.comparingDouble(e -> e.getHealth() / e.getMaxHealth())).orElse(null);
    }

    /** Out of the boss's sight if somewhere {@link PackPlaces#FAR} out is, else straight away from it; never far from the owner. */
    private double[] far(CreatureEntity boss, LivingEntity owner, double dx, double dz) {
        LivingEntity hurt = hurt();
        if (hurt != null && hurt.distanceTo(boss) >= PackPlaces.PATIENT_FROM) {
            // To someone who has fallen back, on the far side of them from the boss.
            if (c.distanceTo(hurt) <= PackPlaces.PATIENT_NEAR) return null;
            Vec3 at = hurt.position().subtract(boss.position()).multiply(1, 0, 1);
            Vec3 by = at.add(at.normalize().scale(PackPlaces.PATIENT_NEAR - 1));
            return new double[] {by.x, by.z};
        }
        double now = Math.hypot(dx, dz);
        if (now > PackPlaces.FAR - 2 && now < PackPlaces.FAR + 3 && !boss.hasLineOfSight(c)) return null;
        double[] best = null;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 12; i++) {
            double[] p = PackPlaces.circle(dx, dz, PackPlaces.FAR, true);
            double a = Math.toRadians(i * 30);
            double x = p[0] * Math.cos(a) - p[1] * Math.sin(a), z = p[0] * Math.sin(a) + p[1] * Math.cos(a);
            Vec3 spot = boss.position().add(x, 0, z);
            if (owner.position().distanceTo(spot) > CompanionRules.CATCH_UP_FROM + PackPlaces.FAR) continue;
            var hit = c.level().clip(new ClipContext(boss.getEyePosition(), spot.add(0, c.getBbHeight() * 0.7, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
            double cost = spot.distanceTo(c.position()) + (hit.getType() == HitResult.Type.MISS ? 20 : 0);
            if (cost < least) {
                least = cost;
                best = new double[] {x, z};
            }
        }
        // In plain sight everywhere: anywhere far enough out will do.
        if (least >= 20 && now > PackPlaces.FAR - 2 && now < PackPlaces.FAR + 3) return null;
        return best;
    }
}
