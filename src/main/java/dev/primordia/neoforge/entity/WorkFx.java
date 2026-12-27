package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.WorkMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What flies up where a creature's work lands its blow ({@link WorkMoves}), and what it then has in hand. Client only, and only for show. */
final class WorkFx {
    private WorkFx() {}

    /** How far off its work can be from its eyes. */
    private static final double REACH = 5;

    /** The blow landed this tick: water, leaves or chips fly. Returns what it plucked, if that was its work. */
    static ItemStack land(CreatureEntity c, Activity work) {
        Level level = c.level();
        if (work == Activity.DRILL) return ItemStack.EMPTY; // a thrust at nothing
        boolean fishes = work == Activity.FISH || work == Activity.CATCH;
        BlockHitResult hit = aimedAt(c, fishes);
        if (hit == null) return ItemStack.EMPTY;
        Vec3 at = hit.getLocation();
        var rng = c.getRandom();
        if (fishes) {
            if (level.getFluidState(hit.getBlockPos()).isEmpty()) return ItemStack.EMPTY;
            for (int i = 0; i < 10; i++) level.addParticle(ParticleTypes.SPLASH, at.x + rng.nextGaussian() * 0.15, at.y + 0.1, at.z + rng.nextGaussian() * 0.15, 0, 0.1, 0);
            for (int i = 0; i < 4; i++) level.addParticle(ParticleTypes.BUBBLE_POP, at.x + rng.nextGaussian() * 0.25, at.y + 0.05, at.z + rng.nextGaussian() * 0.25, 0, 0.02, 0);
            return ItemStack.EMPTY;
        }
        switch (work) {
            case DRUM -> { level.addParticle(ParticleTypes.NOTE, at.x, at.y + 0.4, at.z, rng.nextDouble(), 0, 0); return ItemStack.EMPTY; }
            case POUR -> {
                for (int i = 0; i < 10; i++) level.addParticle(ParticleTypes.SPLASH, at.x + rng.nextGaussian() * 0.2, at.y + 0.1, at.z + rng.nextGaussian() * 0.2, 0, 0.05, 0);
                return ItemStack.EMPTY;
            }
            case KINDLE -> {
                for (int i = 0; i < 3; i++) level.addParticle(ParticleTypes.SMOKE, at.x + rng.nextGaussian() * 0.15, at.y + 0.2, at.z + rng.nextGaussian() * 0.15, 0, 0.05, 0);
                for (int i = 0; i < 2; i++) level.addParticle(ParticleTypes.SMALL_FLAME, at.x + rng.nextGaussian() * 0.15, at.y + 0.1, at.z + rng.nextGaussian() * 0.15, 0, 0.02, 0);
                return ItemStack.EMPTY;
            }
            case HEAL -> { // about whoever lies or stands there
                Vec3 ahead = c.position().add(Vec3.directionFromRotation(0, c.getYHeadRot()).scale(c.getBbWidth() / 2 + 0.7));
                for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.HAPPY_VILLAGER, ahead.x + rng.nextGaussian() * 0.35, ahead.y + 0.4 + rng.nextDouble() * 0.6, ahead.z + rng.nextGaussian() * 0.35, 0, 0, 0);
                return ItemStack.EMPTY;
            }
            default -> {}
        }
        BlockState state = level.getBlockState(hit.getBlockPos());
        if (state.isAir()) return ItemStack.EMPTY;
        for (int i = 0; i < 8; i++)
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x + rng.nextGaussian() * 0.12, at.y + 0.1, at.z + rng.nextGaussian() * 0.12, 0, 0.1, 0);
        return work == Activity.HARVEST ? state.getBlock().getCloneItemStack(level, hit.getBlockPos(), state) : ItemStack.EMPTY;
    }

    /** What it looks at, or else what is on the ground before it. */
    private static BlockHitResult aimedAt(CreatureEntity c, boolean water) {
        Vec3 eye = c.getEyePosition();
        var through = water ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE;
        BlockHitResult hit = c.level().clip(new ClipContext(eye, eye.add(c.getViewVector(1).scale(REACH)), ClipContext.Block.OUTLINE, through, c));
        if (hit.getType() == HitResult.Type.BLOCK && (!water || !c.level().getFluidState(hit.getBlockPos()).isEmpty())) return hit;
        Vec3 ahead = Vec3.directionFromRotation(0, c.getYHeadRot());
        for (double far = c.getBbWidth() / 2 + 0.5; far <= REACH - 1; far += 0.5) {
            Vec3 top = c.position().add(ahead.scale(far)).add(0, 1.2, 0);
            BlockHitResult down = c.level().clip(new ClipContext(top, top.add(0, -3, 0), ClipContext.Block.OUTLINE, through, c));
            BlockPos p = down.getBlockPos();
            if (down.getType() == HitResult.Type.BLOCK && (!water || !c.level().getFluidState(p).isEmpty())) return down;
        }
        return null;
    }

    /** The fish on the spear, or what was plucked until it is over the shoulder. */
    static ItemStack inHand(RigAnimator anim, ItemStack plucked) {
        return switch (anim.toil()) {
            case CATCH -> anim.toiled() >= WorkMoves.LANDED ? new ItemStack(Items.COD) : ItemStack.EMPTY;
            case HARVEST -> WorkMoves.holds(anim.toiled()) ? plucked : ItemStack.EMPTY;
            case GIVE -> anim.toiled() <= WorkMoves.GIVEN ? new ItemStack(Items.BARREL) : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
    }
}
