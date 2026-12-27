package dev.primordia.neoforge.tribe;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A spear a tribe member throws from its rack's weapon (brief T1): straight and quick, it hits one body and is gone. It
 * never lands as an item, so nobody can pick the tribe's spears up, and it never touches the thrower's own side.
 */
public class ThrownSpear extends ThrowableItemProjectile {
    /** Blocks a tick it leaves the hand at. */
    static final float SPEED = 1.6f;
    private float damage = 2;

    public ThrownSpear(EntityType<? extends ThrownSpear> type, Level level) {
        super(type, level);
    }

    /** Thrown by {@code by} at {@code at}, doing {@code damage}. */
    public static void launch(LivingEntity by, LivingEntity at, double damage) {
        launch(by, at, (float) Math.max(1, damage));
    }

    /** Thrown at something it can't harm (a ship): it clatters off and does nothing. */
    public static void harmless(LivingEntity by, LivingEntity at) {
        launch(by, at, 0f);
    }

    private static void launch(LivingEntity by, LivingEntity at, float damage) {
        ThrownSpear s = new ThrownSpear(TribeTools.THROWN_SPEAR.get(), by.level());
        s.setOwner(by);
        s.damage = damage;
        Vec3 eye = by.getEyePosition();
        Vec3 aim = at.position().add(0, at.getBbHeight() * 0.6, 0);
        Vec3 to = aim.subtract(eye);
        // A little high for the drop over the distance.
        to = to.add(0, to.horizontalDistance() * 0.04, 0);
        s.setPos(eye.add(to.normalize().scale(0.2 + by.getBbWidth() * 0.5)));
        s.shoot(to.x, to.y, to.z, SPEED, 1.0f);
        by.level().addFreshEntity(s);
        by.level().playSound(null, by.blockPosition(), SoundEvents.TRIDENT_THROW.value(), SoundSource.NEUTRAL, 0.7f, 1.2f);
    }

    /** Thrown on a battlefield, from as far as 24 blocks: in the arc that comes down on where {@code at} will be, give or take. */
    public static void launchFar(LivingEntity by, LivingEntity at, double damage, double strays) {
        ThrownSpear s = new ThrownSpear(TribeTools.THROWN_SPEAR.get(), by.level());
        s.setOwner(by);
        s.damage = (float) damage;
        Vec3 from = by.getEyePosition(), aim = at.position().add(0, at.getBbHeight() * 0.6, 0);
        double ticks = Math.max(1, aim.subtract(from).horizontalDistance() / SPEED);
        aim = aim.add(at.getDeltaMovement().multiply(ticks, 0, ticks));
        Vec3 to = aim.subtract(from).add(0, s.getDefaultGravity() * ticks * ticks / 2, 0);
        s.setPos(from.add(to.normalize().scale(0.2 + by.getBbWidth() * 0.5)));
        s.shoot(to.x, to.y, to.z, SPEED, (float) (1.5 * strays));
        by.level().addFreshEntity(s);
        by.level().playSound(null, by.blockPosition(), SoundEvents.TRIDENT_THROW.value(), SoundSource.NEUTRAL, 0.7f, 1.2f);
    }

    public float damage() { return damage; }

    @Override
    protected Item getDefaultItem() { return TribeHuts.tool(dev.primordia.core.tribe.Weapon.SPEAR.tool()); }

    @Override
    protected double getDefaultGravity() { return 0.03; }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && dev.primordia.neoforge.form.SpitGlob.mayHitFor(getOwner(), e);
    }

    @Override
    protected void onHitEntity(EntityHitResult r) {
        super.onHitEntity(r);
        Entity owner = getOwner();
        if (damage > 0) r.getEntity().hurt(damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), damage);
    }

    @Override
    protected void onHit(HitResult r) {
        super.onHit(r);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.NEUTRAL, 0.6f, 1.3f);
            discard();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > 60) discard();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("Damage", damage);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Damage")) damage = tag.getFloat("Damage");
    }
}
