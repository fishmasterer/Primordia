package dev.primordia.neoforge.mobpower;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.species.ClientGenomes;
import dev.primordia.neoforge.species.GenomeSync;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A fleece that stands where its player was ({@link Shed}), with their shape. It does nothing and leaves nothing. */
public class Decoy extends LivingEntity implements OwnableEntity {
    private static final EntityDataAccessor<Long> GENOME_KEY = SynchedEntityData.defineId(Decoy.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> WIDE = SynchedEntityData.defineId(Decoy.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HIGH = SynchedEntityData.defineId(Decoy.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(Decoy.class, EntityDataSerializers.OPTIONAL_UUID);

    private CompoundTag genomeTag = new CompoundTag();
    private Genome genome;

    public Decoy(EntityType<? extends Decoy> type, Level level) { super(type, level); }

    Decoy(ServerPlayer p) {
        this(Primordia.DECOY.get(), p.level());
        Forms.genome(p).ifPresent(g -> {
            genome = g;
            genomeTag = (CompoundTag) GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).getOrThrow();
            entityData.set(GENOME_KEY, GenomeSync.key(genomeTag));
        });
        entityData.set(OWNER, Optional.of(p.getUUID()));
        entityData.set(WIDE, p.getBbWidth());
        entityData.set(HIGH, p.getBbHeight());
        refreshDimensions();
        moveTo(p.getX(), p.getY(), p.getZ(), p.yBodyRot, 0);
        yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = p.yBodyRot;
    }

    public static AttributeSupplier.Builder attributes() {
        return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, MobPower.DECOY_HEALTH).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(GENOME_KEY, 0L);
        b.define(WIDE, 0.6f);
        b.define(HIGH, 1.8f);
        b.define(OWNER, Optional.empty());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (GENOME_KEY.equals(key) && level().isClientSide) genome = null;
        if (WIDE.equals(key) || HIGH.equals(key)) refreshDimensions();
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) { return EntityDimensions.scalable(entityData.get(WIDE), entityData.get(HIGH)).withEyeHeight(entityData.get(HIGH) * 0.85f); }

    /** What it looks like: on the client once its key has arrived. */
    public Optional<Genome> genome() {
        if (genome == null && level().isClientSide && entityData.get(GENOME_KEY) != 0) genome = ClientGenomes.get(entityData.get(GENOME_KEY));
        return Optional.ofNullable(genome);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        GenomeSync.ensureSent(player, entityData.get(GENOME_KEY), genomeTag);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > MobPower.DECOY_TICKS + 20) discard(); // whoever shed it is gone
    }

    @Nullable
    @Override
    public UUID getOwnerUUID() { return entityData.get(OWNER).orElse(null); }

    @Override
    public void die(DamageSource source) { discard(); } // no loot, no experience and no deed

    @Override
    public void heal(float amount) {}

    @Override
    public boolean isPushable() { return false; }

    @Override
    public void push(Entity e) {}

    @Override
    protected void doPush(Entity e) {}

    @Override
    protected void pushEntities() {}

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }

    @Override
    public boolean isIgnoringBlockTriggers() { return true; }

    @Override
    public boolean canUsePortal(boolean allowPassengers) { return false; }

    @Override
    public Iterable<ItemStack> getArmorSlots() { return List.of(); }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) { return ItemStack.EMPTY; }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}

    @Override
    public HumanoidArm getMainArm() { return HumanoidArm.RIGHT; }
}
