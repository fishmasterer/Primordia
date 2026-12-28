package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.LadderLean;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What a siege ladder looks like, wherever it is: carried, going up, against the wall, falling or on the ground. It is where the ladder's foot
 * is and turned away from the wall. {@link SiegeLadders} moves it, and it is never saved.
 */
public class SiegeLadderEntity extends Entity {
    private static final EntityDataAccessor<Float> LENGTH = SynchedEntityData.defineId(SiegeLadderEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(SiegeLadderEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> LIES = SynchedEntityData.defineId(SiegeLadderEntity.class, EntityDataSerializers.BOOLEAN);

    /** Client: its pitch a tick ago and now. */
    private float pitchO, pitch;

    public SiegeLadderEntity(EntityType<? extends SiegeLadderEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(LENGTH, 6f);
        b.define(PITCH, (float) LadderLean.FLAT);
        b.define(LIES, false);
    }

    public float length() {
        return entityData.get(LENGTH);
    }

    /** Its pitch from upright, away from where it looks from. */
    public float pitch(float partial) {
        return pitchO + (pitch - pitchO) * partial;
    }

    void set(double length, double pitch, boolean lies) {
        entityData.set(LENGTH, (float) length);
        entityData.set(PITCH, (float) pitch);
        entityData.set(LIES, lies);
        setBoundingBox(makeBoundingBox());
    }

    /** Whether it lies on the ground, for somebody to pick up. */
    public boolean lies() {
        return entityData.get(LIES);
    }

    /** Where its top is from its foot. */
    private Vec3 reach() {
        double p = entityData.get(PITCH), l = length();
        return Vec3.directionFromRotation(0, getYRot()).scale(Math.sin(p) * l).add(0, Math.cos(p) * l, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        pitchO = tickCount <= 1 ? entityData.get(PITCH) : pitch;
        pitch = entityData.get(PITCH);
        setBoundingBox(makeBoundingBox());
    }

    @Override
    protected AABB makeBoundingBox() {
        // Asked for by the constructor too, before there is anything to know of it.
        if (entityData == null) return super.makeBoundingBox();
        return new AABB(position(), position().add(reach())).inflate(0.3, 0.1, 0.3);
    }

    @Override
    public boolean isPickable() {
        return lies() && !isRemoved();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!lies()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) SiegeLadders.pickUp(p, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
