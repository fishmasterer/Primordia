package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.headquarters.HqFight;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * One of a station's four great guns, as something to aim at and be shot by: the station's model draws it. It is there only
 * while a town the empire fights is near, takes a ship's weapons and nothing else, and what it takes is counted in
 * {@link HqFights}. Never saved.
 */
public final class HqGun extends LivingEntity implements Enemy {
    String empire = "";
    int number;

    HqGun(EntityType<? extends HqGun> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    public void tick() {
        baseTick();
        if (!(level() instanceof ServerLevel deep) || tickCount < HqFight.GUN_WARNS || (tickCount + number * HqFight.GUN_EVERY / HqFight.GUNS) % HqFight.GUN_EVERY != 0) return;
        ShipEntity at = HqFights.foe(this, deep);
        if (at == null) return;
        if (random.nextDouble() < HqFight.GUN_HITS) Voids.pulse(deep, this, at, Voids.CORSAIR_TRAIL, new ShipShot(deep.damageSources().mobAttack(this), ShipPart.PULSE_CANNON), HqFight.GUN_DAMAGE);
        else deep.sendParticles(ParticleTypes.SMOKE, at.getX() + 2, at.getY() + 2, at.getZ() + 2, 6, 0.4, 0.4, 0.4, 0.02);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source instanceof ShipShot shot && HqFights.shot(this, shot, amount);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(net.minecraft.world.entity.Entity e) {}

    @Override
    public void push(double x, double y, double z) {}

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public void setDeltaMovement(Vec3 v) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {}
}
