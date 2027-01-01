package dev.primordia.neoforge.util;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * A blow goes through grass and crops to whoever stands behind them. A small body's eyes are down among the plants, and the game
 * would have every blow cut those instead.
 */
public final class ThroughPlants {
    private ThroughPlants() {}

    /**
     * Whom a blow along {@code way} lands on behind the plant it meets first, or null if it meets none or nobody is behind it.
     * Crops outside an arena are there to be harvested, so only somebody who fights is struck through them.
     *
     * @param first what the game says is ahead
     * @param reach how far the player strikes
     * @param spared who is never struck this way
     */
    @Nullable
    public static EntityHitResult struck(Player p, Vec3 eye, Vec3 way, double reach, HitResult first, Predicate<Entity> spared) {
        if (first instanceof EntityHitResult) return null;
        Level level = p.level();
        Vec3 end = eye.add(way.scale(reach));
        // An arm can be longer for blows than for blocks: then the game doesn't tell of the plant.
        if (first.getType() == HitResult.Type.MISS && reach > p.blockInteractionRange()) first = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        if (first.getType() != HitResult.Type.BLOCK || !(first instanceof BlockHitResult at)) return null;
        BlockPos pos = at.getBlockPos();
        BlockState plant = level.getBlockState(pos);
        boolean grass = plant.canBeReplaced();
        if (!grass && !(plant.getBlock() instanceof BushBlock || plant.getBlock() instanceof GrowingPlantBlock || plant.getBlock() instanceof SugarCaneBlock)
                || !plant.getCollisionShape(level, pos).isEmpty()) return null;
        boolean anybody = grass || ArenaLevel.borrowed(level);
        BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        double far = eye.distanceToSqr(wall.getLocation());
        return ProjectileUtil.getEntityHitResult(p, eye, wall.getLocation(), p.getBoundingBox().expandTowards(way.scale(reach)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator() && e.getRootVehicle() != p.getRootVehicle()
                        && (fights(e) || anybody && !(e instanceof ArmorStand || e instanceof AbstractVillager)) && !spared.test(e), far);
    }

    private static boolean fights(Entity e) {
        return e instanceof Enemy || e instanceof Mob m && m.isAggressive() || e instanceof CreatureEntity c && c.combatPhase() != MoveRules.Phase.NONE;
    }
}
