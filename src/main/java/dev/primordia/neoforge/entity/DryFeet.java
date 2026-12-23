package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.Abilities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Keeps pack creatures that can't swim on the shore and the sandbars while they fight a boss that is in the water. */
final class DryFeet {
    private DryFeet() {}

    /** It looks for dry ground this far round where it would like to stand, and this far up and down, blocks. */
    private static final int REACH = 10, UP_DOWN = 2;
    /** How much a block of its own way there counts against a block nearer to its place. */
    private static final double WAY = 0.25;
    /** It stays on dry ground unless somewhere else is better by this much. */
    private static final double STAYS = 1;

    /** Whether {@code c} stays out of the water in a fight with {@code boss}. */
    static boolean keeps(CreatureEntity c, CreatureEntity boss) {
        return boss.isInWater() && boss.rush().swims() && !c.has(Abilities.SWIM) && !c.isAmphibious();
    }

    /** Whether {@code c} is in the water and on its way out of it. Packmates let it by: one swimming at the edge would hold it in for seconds. */
    static boolean climbsOut(CreatureEntity c) {
        if (!c.isTame() || !c.isInWater()) return false;
        CreatureEntity boss = c.packFight().placeBoss();
        return boss != null && keeps(c, boss);
    }

    /** The dry spot to stand on for someone who would like to be at {@code to}; null to stay where it is. */
    static Vec3 near(CreatureEntity c, Vec3 to) {
        List<CreatureEntity> pack = c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(REACH * 2, 4, REACH * 2),
                o -> o != c && o.isTame() && o.isAlive());
        BlockPos middle = BlockPos.containing(to), here = c.blockPosition();
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (int x = -REACH; x <= REACH; x++) for (int z = -REACH; z <= REACH; z++) {
            Vec3 flat = new Vec3(middle.getX() + x + 0.5, c.getY(), middle.getZ() + z + 0.5);
            double cost = cost(c, flat, to);
            if (cost >= least) continue;
            for (int y = UP_DOWN; y >= -UP_DOWN; y--) {
                BlockPos p = new BlockPos(middle.getX() + x, here.getY() + y, middle.getZ() + z);
                if (!dry(c.level(), p)) continue;
                Vec3 spot = Vec3.atBottomCenterOf(p);
                if (pack.stream().anyMatch(o -> o.position().distanceTo(spot) < (o.getBbWidth() + c.getBbWidth()) / 2)) break;
                least = cost;
                best = spot;
                break;
            }
        }
        return best == null || !c.isInWater() && cost(c, c.position(), to) <= least + STAYS ? null : best;
    }

    private static double cost(CreatureEntity c, Vec3 spot, Vec3 to) {
        return spot.subtract(to).horizontalDistance() + WAY * spot.subtract(c.position()).horizontalDistance();
    }

    private static boolean dry(Level level, BlockPos p) {
        return level.getFluidState(p).isEmpty() && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && level.getBlockState(p.below()).isCollisionShapeFullBlock(level, p.below());
    }
}
