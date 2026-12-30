package dev.primordia.neoforge.remains;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.species.ClientGenomes;
import dev.primordia.neoforge.species.GenomeSync;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

/**
 * A player's old bones as they are seen in the world ({@link OldBones}). They hold nothing: what lies in them is kept with the
 * player, and its id is the same. Only that player can dig them up, by holding on them or by tapping, a scrape at a time.
 */
public class BonesEntity extends Entity {
    private static final EntityDataAccessor<Long> GENOME_KEY = SynchedEntityData.defineId(BonesEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(BonesEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DUG = SynchedEntityData.defineId(BonesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(BonesEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(BonesEntity.class, EntityDataSerializers.STRING);

    /** How many scrapes free them, and the fewest ticks between two: about two seconds of holding. */
    public static final int SCRAPES = 8, BETWEEN = 4;

    private CompoundTag genomeTag = new CompoundTag();
    private Genome genome;
    private int scraped = -BETWEEN;
    /** Client: how far out of the ground they have come, as drawn, 0 to 1. */
    public float out, outBefore;

    public BonesEntity(EntityType<? extends BonesEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static BonesEntity of(ServerLevel level, ServerPlayer owner, OldBones.Bones b) {
        BonesEntity e = new BonesEntity(Primordia.OLD_BONES_ENTITY.get(), level);
        e.setUUID(b.id());
        e.body(b.body());
        e.entityData.set(SCALE, b.scale());
        e.entityData.set(OWNER, Optional.of(owner.getUUID()));
        e.entityData.set(OWNER_NAME, owner.getGameProfile().getName());
        e.moveTo(b.place().x, b.place().y, b.place().z, b.yaw(), 0);
        return e;
    }

    private void body(CompoundTag tag) {
        genomeTag = tag.copy();
        genome = GenomeCodecs.GENOME.parse(new Dynamic<>(NbtOps.INSTANCE, genomeTag)).result().orElse(null);
        entityData.set(GENOME_KEY, genome == null ? 0L : GenomeSync.key(genomeTag));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(GENOME_KEY, 0L);
        b.define(SCALE, 1f);
        b.define(DUG, 0);
        b.define(OWNER, Optional.empty());
        b.define(OWNER_NAME, "");
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (GENOME_KEY.equals(key) && level().isClientSide) genome = null;
    }

    public long genomeKey() { return entityData.get(GENOME_KEY); }

    public float bodyScale() { return entityData.get(SCALE); }

    public int dug() { return entityData.get(DUG); }

    public String ownerName() { return entityData.get(OWNER_NAME); }

    public boolean isOf(Player p) { return entityData.get(OWNER).filter(p.getUUID()::equals).isPresent(); }

    /** The body's design: on the client once its key has arrived. */
    public Optional<Genome> genome() {
        if (genome == null && level().isClientSide && genomeKey() != 0) genome = ClientGenomes.get(genomeKey());
        return Optional.ofNullable(genome);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        GenomeSync.ensureSent(player, genomeKey(), genomeTag);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            outBefore = out;
            out += ((float) dug() / SCRAPES - out) * 0.35f;
            return;
        }
        // Its owner is the one who knows whether it is still there: dug up, or left over from before a crash.
        if (tickCount % 20 == 1 && owner() != null && OldBones.find(owner(), getUUID()).isEmpty()) discard();
    }

    private ServerPlayer owner() {
        return entityData.get(OWNER).map(id -> level().getServer().getPlayerList().getPlayer(id)).orElse(null);
    }

    // ---- digging ---------------------------------------------------------------------------------------------------

    @Override
    public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) scrape(p);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** A blow digs as well: a finger or a hand that strikes means the same here. */
    @Override
    public boolean skipAttackInteraction(Entity by) {
        if (by instanceof ServerPlayer p) scrape(p);
        return true;
    }

    /** One scrape. The last gives their owner everything back. */
    public void scrape(ServerPlayer p) {
        if (isRemoved() || !p.isAlive() || tickCount - scraped < BETWEEN) return;
        scraped = tickCount;
        if (!isOf(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "remains.bones.not_yours", ownerName());
            return;
        }
        ServerLevel level = (ServerLevel) level();
        BlockPos under = BlockPos.containing(getX(), getY() - 0.1, getZ());
        var ground = level.getBlockState(under);
        if (!ground.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), getX(), getY() + 0.15, getZ(), 10, 0.4, 0.08, 0.4, 0.05);
            level.playSound(null, blockPosition(), ground.getSoundType(level, under, p).getHitSound(), SoundSource.PLAYERS, 0.9f, 0.75f + 0.05f * dug());
        }
        int now = dug() + 1;
        entityData.set(DUG, now);
        if (now < SCRAPES) return;
        OldBones.giveBack(p, getUUID());
        level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.2, getZ(), 12, 0.4, 0.1, 0.4, 0.02);
        discard();
    }

    @Override
    public boolean isPickable() { return isAlive(); }

    @Override
    public boolean hurt(DamageSource source, float amount) { return false; }

    @Override
    public boolean fireImmune() { return true; }

    @Override
    public boolean ignoreExplosion(net.minecraft.world.level.Explosion explosion) { return true; }

    @Override
    public boolean canChangeDimensions(Level from, Level to) { return false; }

    @Override
    public PushReaction getPistonPushReaction() { return PushReaction.IGNORE; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        body(tag.getCompound("Genome"));
        entityData.set(SCALE, tag.contains("Scale") ? tag.getFloat("Scale") : 1f);
        if (tag.hasUUID("Owner")) entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        entityData.set(OWNER_NAME, tag.getString("OwnerName"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Genome", genomeTag.copy());
        tag.putFloat("Scale", bodyScale());
        entityData.get(OWNER).ifPresent(id -> tag.putUUID("Owner", id));
        tag.putString("OwnerName", ownerName());
    }
}
