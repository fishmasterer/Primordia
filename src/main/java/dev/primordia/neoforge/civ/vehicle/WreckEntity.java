package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.WreckRules;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;

import java.util.Optional;

/** The broken vehicle that stands for a {@link Wreck} while its place is loaded. It holds nothing itself and is never saved. */
public class WreckEntity extends Entity {
    private static final EntityDataAccessor<String> DATA_DESIGN = SynchedEntityData.defineId(WreckEntity.class, EntityDataSerializers.STRING);

    private Optional<VehicleDesign> shown = Optional.empty();

    public WreckEntity(EntityType<? extends WreckEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    void show(Wreck w) {
        setUUID(w.id);
        moveTo(w.at.pos().getX() + 0.5, w.y, w.at.pos().getZ() + 0.5, w.yaw, 0);
        entityData.set(DATA_DESIGN, w.code);
        read();
        setCustomName(Notify.text("civ.vehicles.wreck.of", w.name()));
    }

    /** The design as it is drawn, with parts gone; empty where this game can't read it. */
    public Optional<VehicleDesign> shown() {
        return shown;
    }

    private void read() {
        shown = VehicleDesign.decode(entityData.get(DATA_DESIGN)).map(d -> d.frame() == null ? d : VehicleDesign.framed(WreckRules.husk(d.frame().layout())));
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(DATA_DESIGN, "");
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_DESIGN.equals(key)) read();
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        if (shown == null || shown.isEmpty() || shown.get().frame() == null) return super.getDimensions(pose);
        var box = FrameStats.box(shown.get().frame().layout());
        return EntityDimensions.scalable((float) box.wide(), (float) box.tall());
    }

    @Override
    public void tick() {
        // Where its Wreck is gone, so is this.
        if (level().isClientSide || tickCount % 20 != 0) return;
        if (VehicleSavedData.get(level().getServer()).wreck(getUUID()).isEmpty()) discard();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) Wrecks.open(p, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
