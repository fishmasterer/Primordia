package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * Life in the water, for a wild school and for an owned swimmer that is in the water with nothing else to do. A wild school's life (step 5 of the wild spawning design): it stays in the water, swims loosely after its leader
 * the way vanilla fish follow a school leader, keeps to its depth (surface niches in the top two blocks), settles
 * low at night, and a member washed onto a beach walks back in. Fights and fleeing come first.
 */
public final class WaterLifeGoal extends Goal {
    /** How far a beached swimmer looks for water, and how far a school member strays from its leader. */
    public static final int BEACH_RANGE = 16;
    static final int SCHOOL_RANGE = 8;

    private final CreatureEntity c;
    private int wait;

    public WaterLifeGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public static boolean applies(CreatureEntity c) {
        return c.isAlive() && !(c.isGiant() && c.isInWater()) && c.livesInWater() && (c.isAquatic() || c.isInWater() && c.isWithinRestriction()) && !c.isOrderedToSit() && c.getTarget() == null && !c.isDowned() && !c.isPassenger() && !c.isLeashed()
                && !c.isNoAi() && !c.impress().active();
    }

    @Override
    public boolean canUse() {
        return applies(c);
    }

    @Override
    public boolean canContinueToUse() {
        return applies(c);
    }

    @Override
    public void start() {
        wait = 0;
    }

    @Override
    public void tick() {
        if (--wait > 0 && !c.getNavigation().isDone()) return;
        ServerLevel level = (ServerLevel) c.level();
        if (!c.isInWater()) { // beached: back to the nearest water
            BlockPos w = nearestWater(level, c.blockPosition(), BEACH_RANGE);
            if (w != null) c.getNavigation().moveTo(w.getX() + 0.5, w.getY(), w.getZ() + 0.5, 1.1);
            wait = 30;
            return;
        }
        if (wait > 0) return;
        CreatureEntity lead = leader();
        if (lead != null && lead != c && c.distanceToSqr(lead) > SCHOOL_RANGE * SCHOOL_RANGE) {
            c.getNavigation().moveTo(lead, 1.0);
            wait = 40;
            return;
        }
        BlockPos to = swimSpot(level);
        if (to != null) c.getNavigation().moveTo(to.getX() + 0.5, to.getY() + 0.3, to.getZ() + 0.5, dev.primordia.core.wild.SeaLife.pace(way()));
        wait = 60 + c.getRandom().nextInt(100);
    }

    private dev.primordia.core.wild.SeaLife.Way way() {
        return c.wildMark() == null ? dev.primordia.core.wild.SeaLife.Way.SCHOOL : c.wildMark().way();
    }

    /** A water block near the leader (or itself) at this school's depth. */
    BlockPos swimSpot(ServerLevel level) {
        CreatureEntity lead = leader();
        BlockPos base = (lead != null ? lead : c).blockPosition();
        // At dawn and dusk a school goes along a current, if one runs near.
        Vec3 on = c.wildMark() == null ? null : dev.primordia.neoforge.wild.SeaCurrents.next(lead != null ? lead : c);
        int stray = on == null ? SCHOOL_RANGE : 3;
        if (on != null) base = BlockPos.containing(on.x, base.getY(), on.z);
        boolean surface = c.wildMark() != null && c.wildMark().context == Niche.Context.SURFACE;
        boolean night = !level.dimensionType().hasFixedTime() && level.isNight();
        for (int tries = 0; tries < 8; tries++) {
            int near = Math.max(1, stray >> tries / 2); // closer and closer: in a pond most of what is far off is land
            int x = base.getX() + c.getRandom().nextInt(2 * near + 1) - near;
            int z = base.getZ() + c.getRandom().nextInt(2 * near + 1) - near;
            if (!level.isLoaded(new BlockPos(x, base.getY(), z))) continue;
            // The water column here: top and bottom around our height.
            int top = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE;
            for (int y = base.getY() + 6; y >= base.getY() - 10; y--) {
                if (level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER)) {
                    top = Math.max(top, y);
                    bottom = Math.min(bottom, y);
                } else if (top != Integer.MIN_VALUE) break;
            }
            if (top == Integer.MIN_VALUE) continue;
            int y;
            if (surface) y = top - c.getRandom().nextInt(Math.min(2, top - bottom + 1)); // the top two blocks
            else if (night || dev.primordia.core.wild.SeaLife.onTheFloor(way())) y = bottom; // settle near the bottom at night
            else y = bottom + c.getRandom().nextInt(Math.max(1, top - bottom)); // anywhere below the surface
            BlockPos to = new BlockPos(x, y, z);
            if (c.isWithinRestriction(to)) return to; // one that lives at a Nest or a camp keeps near it
        }
        return null;
    }

    CreatureEntity leader() {
        Object key = HerdRhythmGoal.herdKey(c);
        if (key == null) return null;
        List<CreatureEntity> school = c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(24),
                m -> m.isAlive() && !m.isTame() && key.equals(HerdRhythmGoal.herdKey(m)));
        CreatureEntity best = null;
        for (CreatureEntity m : school) {
            if (m.isAlpha()) return m;
            if (best == null || m.getUUID().compareTo(best.getUUID()) < 0) best = m;
        }
        return best;
    }

    public static BlockPos nearestWater(ServerLevel level, BlockPos at, int r) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                double d = dx * dx + dz * dz;
                if (d > r * r || d >= bestD) continue;
                for (int dy = 2; dy >= -4; dy--) {
                    BlockPos p = at.offset(dx, dy, dz);
                    if (level.isLoaded(p) && level.getFluidState(p).is(FluidTags.WATER)) {
                        best = p;
                        bestD = d;
                        break;
                    }
                }
            }
        return best;
    }
}
