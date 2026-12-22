package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A Spitfry's spine: slow enough to dodge, it flies straight through the water and breaks on kelp, seagrass and
 * blocks, so cover stops it. It only hurts Spawnlings: land players and everything else let it pass, and it breaks
 * in open air.
 */
public class SwimSpine extends Projectile implements ItemSupplier {
    private int age;

    public SwimSpine(EntityType<? extends SwimSpine> type, Level level) {
        super(type, level);
    }

    /** Fires a spine from {@code by} at {@code target}. */
    public static SwimSpine fire(LivingEntity by, LivingEntity target) {
        SwimSpine s = new SwimSpine(Primordia.SWIM_SPINE.get(), by.level());
        s.setOwner(by);
        Vec3 from = by.position().add(0, by.getBbHeight() * 0.6, 0);
        s.setPos(from);
        Vec3 to = target.position().add(0, target.getBbHeight() / 2, 0).subtract(from);
        s.setDeltaMovement(to.lengthSqr() < 1e-6 ? new Vec3(0, 0, TidePoolLife.SPINE_SPEED) : to.normalize().scale(TidePoolLife.SPINE_SPEED));
        by.level().addFreshEntity(s);
        by.level().playSound(null, by.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.HOSTILE, 0.4f, 1.9f);
        return s;
    }

    /** A spine fired along {@code velocity} from {@code at} (tests). */
    public static SwimSpine fireAlong(LivingEntity by, Vec3 at, Vec3 velocity) {
        SwimSpine s = new SwimSpine(Primordia.SWIM_SPINE.get(), by.level());
        s.setOwner(by);
        s.setPos(at);
        s.setDeltaMovement(velocity);
        by.level().addFreshEntity(s);
        return s;
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {}

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        if (!level().isClientSide) {
            if (++age > TidePoolLife.SPINE_LIFE || !isInWater() || weed(blockPosition())) {
                breakUp();
                return;
            }
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() != HitResult.Type.MISS) {
                hitTarget(hit);
                return;
            }
            if (weed(BlockPos.containing(position().add(v)))) {
                breakUp();
                return;
            }
        }
        // No drag and no sinking: a straight, slow, readable line.
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        ProjectileUtil.rotateTowardsMovement(this, 0.5f);
    }

    private boolean weed(BlockPos b) {
        return DriftFood.isFoodPlant(level().getBlockState(b));
    }

    /** Only Spawnlings are in its world. */
    @Override
    protected boolean canHitEntity(Entity e) {
        return e instanceof ServerPlayer p && TidePool.isSpawnling(p) && super.canHitEntity(e);
    }

    private void hitTarget(HitResult hit) {
        if (hit instanceof net.minecraft.world.phys.EntityHitResult eh && eh.getEntity() instanceof ServerPlayer p) {
            Entity owner = getOwner();
            p.hurt(damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), TidePoolLife.SPINE_DAMAGE);
            discard();
            return;
        }
        breakUp();
    }

    /** Snaps on kelp, a block or the open air. */
    void breakUp() {
        if (level() instanceof ServerLevel sl)
            sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.PRISMARINE_SHARD)), getX(), getY(), getZ(), 4, 0.05, 0.05, 0.05, 0.02);
        discard();
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(Items.PRISMARINE_SHARD);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
    }
}
