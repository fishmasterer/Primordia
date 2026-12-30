package dev.primordia.neoforge.tidepool;

import dev.primordia.neoforge.Primordia;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A crumb of Drift Food: a plant bit shed by kelp, seagrass and sea pickles, or a meat bit from a hurt fish or a
 * micro-swimmer. It drifts slowly in water, sinks in air, and is eaten when a Spawnling swims into it. To anything
 * bigger it is a speck. It disappears after a while so pools don't fill up.
 */
public class DriftMorsel extends Entity implements ItemSupplier {
    private static final EntityDataAccessor<Boolean> MEAT = SynchedEntityData.defineId(DriftMorsel.class, EntityDataSerializers.BOOLEAN);
    /** A glowing morsel ({@link GlowMorsels}): it stays where it is put until it is eaten. */
    private static final EntityDataAccessor<Boolean> GLOW = SynchedEntityData.defineId(DriftMorsel.class, EntityDataSerializers.BOOLEAN);
    /** Lifetime in ticks: plants a minute, meat half that (it gets eaten by something else). */
    public static final int PLANT_LIFE = 1200, MEAT_LIFE = 600;

    private int age;
    /** Lifetime override in ticks (0 = the usual for its food). Server only. */
    private int life;

    public DriftMorsel(EntityType<? extends DriftMorsel> type, Level level) {
        super(type, level);
    }

    public static DriftMorsel create(Level level, Vec3 pos, boolean meat) {
        DriftMorsel m = new DriftMorsel(Primordia.DRIFT_MORSEL.get(), level);
        m.setMeat(meat);
        m.setPos(pos);
        m.setDeltaMovement((level.random.nextDouble() - 0.5) * 0.02, 0.01, (level.random.nextDouble() - 0.5) * 0.02);
        return m;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(MEAT, false);
        b.define(GLOW, false);
    }

    public boolean isMeat() {
        return entityData.get(MEAT);
    }

    public void setMeat(boolean meat) {
        entityData.set(MEAT, meat);
    }

    static DriftMorsel glowing(Level level, Vec3 pos) {
        DriftMorsel m = create(level, pos, false);
        m.entityData.set(GLOW, true);
        m.setDeltaMovement(Vec3.ZERO);
        return m;
    }

    public boolean isGlow() {
        return entityData.get(GLOW);
    }

    private boolean eaten;

    /** Marks it eaten and takes it out of the water. */
    void eaten() {
        eaten = true;
        discard();
    }

    boolean wasEaten() {
        return eaten;
    }

    /** A glowing one belongs to a Spawnling that is here, so it isn't kept with the land. */
    @Override
    public boolean shouldBeSaved() {
        return !isGlow() && super.shouldBeSaved();
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        if (isInWater()) {
            if (isGlow()) v = v.scale(0.8);
            // A lazy wander: drift with a little randomness, never far.
            else v = v.scale(0.92).add((random.nextDouble() - 0.5) * 0.004, (random.nextDouble() - 0.52) * 0.003, (random.nextDouble() - 0.5) * 0.004);
        } else {
            v = v.scale(0.9).add(0, -0.03, 0);
        }
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        if (!level().isClientSide && !isGlow() && ++age > (life > 0 ? life : isMeat() ? MEAT_LIFE : PLANT_LIFE)) discard();
    }

    /** Drawn toward a mouth, for a moment: the pull is given again as long as the mouth is near. */
    public void pull(Vec3 mouth) {
        Vec3 to = mouth.subtract(position());
        double far = to.length();
        if (far < 1e-3) return;
        setDeltaMovement(to.scale(Math.min(dev.primordia.core.tidepool.TidePoolRules.PULL_SPEED, far) / far));
        hasImpulse = true;
    }

    /** Makes this bit vanish sooner (a scavenged scrap). */
    public void setLife(int ticks) {
        life = ticks;
    }

    @Override
    public ItemStack getItem() {
        return new ItemStack(isMeat() ? Primordia.DRIFT_MEAT.get() : Primordia.DRIFT_PLANT.get());
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setMeat(tag.getBoolean("meat"));
        age = tag.getInt("age");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putBoolean("meat", isMeat());
        tag.putInt("age", age);
    }
}
