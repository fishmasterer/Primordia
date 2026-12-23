package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.EngineRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * What a city's siege engine looks like while the city is besieged. It does nothing itself ({@link CityEngines} works
 * it) and is never saved: how the engine is stands in the siege's own record.
 */
public class SiegeEngineEntity extends Entity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> OUT = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.BOOLEAN);
    /** Entity event: it shot. */
    static final byte EVENT_SHOT = 61;

    /** Client: ticks since it last shot, for its arm. */
    public int sinceShot = 1000;

    public SiegeEngineEntity(EntityType<? extends SiegeEngineEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(KIND, 0);
        b.define(OUT, false);
    }

    public EngineRules.Kind kind() {
        EngineRules.Kind[] all = EngineRules.Kind.values();
        return all[Math.floorMod(entityData.get(KIND), all.length)];
    }

    public void setKind(EngineRules.Kind k) {
        entityData.set(KIND, k.ordinal());
    }

    public boolean isOut() {
        return entityData.get(OUT);
    }

    public void setOut(boolean out) {
        entityData.set(OUT, out);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) sinceShot++;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_SHOT) sinceShot = 0;
        else super.handleEntityEvent(id);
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
