package dev.primordia.neoforge.remains;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.remains.LyingBody;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.core.remains.RemainsRules.Rank;
import dev.primordia.core.remains.RemainsRules.Zone;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.Progression;
import com.mojang.serialization.Dynamic;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A wild creature's body after you or your pack bring it down (creature loot, step 1). It lies where it fell, greyed,
 * for {@link RemainsRules#LIFETIME_TICKS}. Look at its head, middle or rear and right-click to take that part;
 * sneak and right-click to feed from it if you eat meat. No screen opens. The rules are in {@link RemainsRules}.
 */
public class RemainsEntity extends Entity {
    private static final EntityDataAccessor<Long> GENOME_KEY = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> TAKES = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BITES = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> BURNED = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> APEX = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.BOOLEAN);
    /** How far the body was moved from where its feet were, to lie in the middle of itself: east and south. */
    private static final EntityDataAccessor<Float> EAST = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SOUTH = SynchedEntityData.defineId(RemainsEntity.class, EntityDataSerializers.FLOAT);

    /** What the kill handler knows at death, kept on the dying creature until its death animation ends. */
    public record Pending(UUID maker, Rank rank, boolean clean, boolean burned) {
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (maker != null) tag.putUUID("Maker", maker);
            tag.putString("Rank", rank.name());
            tag.putBoolean("Clean", clean);
            tag.putBoolean("Burned", burned);
            return tag;
        }

        public static Pending load(CompoundTag tag) {
            Rank rank = Rank.ORDINARY;
            for (Rank r : Rank.values()) if (r.name().equals(tag.getString("Rank"))) rank = r;
            return new Pending(tag.hasUUID("Maker") ? tag.getUUID("Maker") : null, rank, tag.getBoolean("Clean"), tag.getBoolean("Burned"));
        }
    }

    /** Server: the encoded genome, for saving and for sending the design to clients that lack it. */
    private CompoundTag genomeTag = new CompoundTag();
    private Genome genome;
    private UUID maker;
    private Rank rank = Rank.ORDINARY;
    /** The kill was clean (soft side or staggered): learning a part of an ordinary body needs it. */
    private boolean clean;
    private int age;
    /** Players who took their one piece from Remains they didn't make. */
    private final Set<UUID> finders = new HashSet<>();

    private final RemainsTouch[] touch;

    public RemainsEntity(EntityType<? extends RemainsEntity> type, Level level) {
        super(type, level);
        touch = new RemainsTouch[]{new RemainsTouch(this)};
        setId(ENTITY_COUNTER.getAndAdd(2) + 1); // the touch has the number after it, on both sides
    }

    /** Lays the body of {@code dead} down as Remains. Called when its death animation ends. */
    public static void leave(ServerLevel level, CreatureEntity dead, Pending p) {
        Optional<Genome> g = dead.genome();
        if (g.isEmpty() || dead.genomeTag().isEmpty()) return;
        RemainsEntity r = new RemainsEntity(Primordia.REMAINS.get(), level);
        r.genomeTag = dead.genomeTag().copy();
        r.genome = g.get();
        r.maker = p.maker();
        r.rank = p.rank();
        r.clean = p.clean();
        r.entityData.set(GENOME_KEY, dead.genomeKey());
        r.entityData.set(WIDTH, Math.max(0.4f, dead.getBbWidth()));
        // Lying down: the body is about as tall as it was wide, never taller than it stood.
        r.entityData.set(HEIGHT, Math.max(0.3f, Math.min(dead.getBbHeight(), dead.getBbWidth()) * 0.6f));
        r.entityData.set(SCALE, dead.getScale() * dead.getAgeScale());
        r.entityData.set(TAKES, RemainsRules.takes(p.rank(), p.clean()));
        r.entityData.set(BITES, RemainsRules.BITES);
        r.entityData.set(BURNED, p.burned());
        r.entityData.set(APEX, dead.isApex());
        r.refreshDimensions();
        r.moveTo(dead.getX(), dead.getY(), dead.getZ(), dead.yBodyRot, 0);
        r.settle();
        trimNear(level, r.position());
        level.addFreshEntity(r);
    }

    /**
     * It toppled over sideways from its feet: this moves it to the middle of where it lies, so its shadow and what falls from it are
     * there too. Less far, or not at all, where a wall is or the ground ends.
     */
    private void settle() {
        LyingBody b = lying();
        if (b == null) return;
        var mid = b.middle();
        for (double k = 1; k > 0; k -= 0.25) {
            AABB there = getBoundingBox().move(mid.x() * k, 0, mid.z() * k).deflate(1e-3);
            if (!level().noCollision(this, there) || level().noCollision(this, there.expandTowards(0, -1.5, 0))) continue;
            entityData.set(EAST, (float) (mid.x() * k));
            entityData.set(SOUTH, (float) (mid.z() * k));
            setPos(position().subtract(feet()));
            return;
        }
    }

    /** Keeps at most {@link RemainsRules#MAX_NEAR} bodies around a spot, removing the oldest. */
    private static void trimNear(ServerLevel level, Vec3 at) {
        var near = level.getEntitiesOfClass(RemainsEntity.class, new AABB(at, at).inflate(RemainsRules.NEAR_RANGE), Entity::isAlive);
        if (near.size() < RemainsRules.MAX_NEAR) return;
        near.sort((a, b) -> Integer.compare(b.age, a.age));
        for (int i = 0; i <= near.size() - RemainsRules.MAX_NEAR; i++) near.get(i).discard();
    }

    // ---- state -------------------------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(GENOME_KEY, 0L);
        b.define(WIDTH, 1.0f);
        b.define(HEIGHT, 0.5f);
        b.define(SCALE, 1.0f);
        b.define(TAKES, 1);
        b.define(BITES, RemainsRules.BITES);
        b.define(BURNED, false);
        b.define(APEX, false);
        b.define(EAST, 0f);
        b.define(SOUTH, 0f);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (WIDTH.equals(key) || HEIGHT.equals(key)) refreshDimensions();
        if (GENOME_KEY.equals(key) && level().isClientSide) genome = null;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.scalable(entityData.get(WIDTH), entityData.get(HEIGHT));
    }

    public long genomeKey() { return entityData.get(GENOME_KEY); }

    public float bodyScale() { return entityData.get(SCALE); }

    public int takesLeft() { return entityData.get(TAKES); }

    public int bitesLeft() { return entityData.get(BITES); }

    /** Client: the body's mesh, built once per detail tier since Remains never move. */
    private final MeshLod.TickCache meshCache = new MeshLod.TickCache();

    public MeshLod.TickCache meshCache() { return meshCache; }

    /** Whether an apex lies here, as its own death left it. */
    public boolean apex() { return entityData.get(APEX); }

    public boolean burned() { return entityData.get(BURNED); }

    /** The body's design: on the client once its key has arrived (it usually has, from the living creature). */
    public Optional<Genome> genome() {
        if (genome == null && level().isClientSide && genomeKey() != 0)
            genome = dev.primordia.neoforge.species.ClientGenomes.get(genomeKey());
        return Optional.ofNullable(genome);
    }

    /** From here to where its feet were, which it is drawn from. */
    public Vec3 feet() { return new Vec3(-entityData.get(EAST), 0, -entityData.get(SOUTH)); }

    private LyingBody lying;
    /** What {@link #lying} was made of: the design, or the boxes it is drawn with. */
    private Object lyingOf;
    private float lyingYaw;

    /** The body as it lies. On the client, once it has been drawn from near, exactly as it is drawn. Null while its design isn't known. */
    private LyingBody lying() {
        Genome g = genome().orElse(null);
        if (g == null) return null;
        MeshLod.Posed drawn = meshCache.still(MeshLod.Tier.FULL);
        Object of = drawn != null ? drawn : g;
        if (lying != null && lyingOf == of && lyingYaw == getYRot()) return lying;
        CreatureRig rig = level().isClientSide ? dev.primordia.neoforge.species.ClientGenomes.rig(genomeKey(), g) : new CreatureRig(g, PartDataLoader.INSTANCE);
        lying = drawn != null ? new LyingBody(rig, LyingBody.motion(g, apex()), drawn.pose(), drawn.boxes(), bodyScale(), getYRot())
                : LyingBody.plain(g, PartDataLoader.INSTANCE, rig, apex(), bodyScale(), getYRot());
        lyingOf = of;
        lyingYaw = getYRot();
        seen = null;
        return lying;
    }

    /** Round all that is seen of it, from its feet. Goes with {@link #lying}. */
    private AABB seen;

    /** The box round all that is seen of it. */
    AABB seenBox() {
        LyingBody b = lying();
        if (b == null) return getBoundingBox();
        if (seen == null) {
            var at = b.bounds();
            seen = new AABB(at[0].x(), at[0].y(), at[0].z(), at[1].x(), at[1].y(), at[1].z()).inflate(0.05);
        }
        return seen.move(position().add(feet()));
    }

    /** Where a look from one point to another meets the body that is seen. */
    Optional<Vec3> meets(Vec3 from, Vec3 to) {
        LyingBody b = lying();
        if (b == null) return Optional.empty();
        Vec3 at = position().add(feet());
        var hit = b.meets(core(from.subtract(at)), core(to.subtract(at)));
        return hit == null ? Optional.empty() : Optional.of(at.add(hit.x(), hit.y(), hit.z()));
    }

    private static dev.primordia.core.anim.Vec3 core(Vec3 v) { return new dev.primordia.core.anim.Vec3(v.x, v.y, v.z); }

    /** The zone under a look that hit this body at {@code hit} (world position). */
    public Zone zoneAt(Vec3 hit) {
        LyingBody b = lying();
        return b == null ? Zone.MIDDLE : Zone.ofSeg(b.seg(core(hit.subtract(position().add(feet())))));
    }

    /** The part a look at {@code zone} would take, if the body's parts are known. */
    public Optional<String> partAt(Zone zone) {
        return genome().map(g -> RemainsRules.zoneParts(g, PartDataLoader.INSTANCE).get(zone));
    }

    // ---- life --------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        if (!onGround()) v = v.add(0, -0.04, 0);
        v = v.multiply(0.6, 0.98, 0.6);
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        touch[0].follow();
        if (!level().isClientSide && ++age > RemainsRules.LIFETIME_TICKS) discard();
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        dev.primordia.neoforge.species.GenomeSync.ensureSent(player, genomeKey(), genomeTag);
    }

    /** Only its {@link RemainsTouch} is looked at. */
    @Override
    public boolean isPickable() { return false; }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (touch != null) touch[0].setId(id + 1);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        touch[0].follow();
    }

    @Override
    public boolean isMultipartEntity() { return true; }

    @Override
    public RemainsTouch[] getParts() { return touch; }

    @Override
    public AABB getBoundingBoxForCulling() { return seenBox(); }

    @Override
    public boolean isAttackable() { return false; }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !dev.primordia.neoforge.form.Forms.isEvolved(sp)) return InteractionResult.PASS;
        if (sp.isShiftKeyDown()) return feed(sp);
        return take(sp, zoneAt(position().add(vec)));
    }

    /** Sneak and right-click: a meat-eater feeds from the body. There is no meat item. */
    private InteractionResult feed(ServerPlayer p) {
        if (!dev.primordia.neoforge.form.Forms.diet(p).eatsMeat()) {
            p.displayClientMessage(Component.translatable("primordia.remains.not_meat_eater").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        if (bitesLeft() <= 0) {
            p.displayClientMessage(Component.translatable("primordia.remains.picked_clean").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        if (!p.getFoodData().needsFood()) return InteractionResult.CONSUME;
        p.getFoodData().eat(RemainsRules.BITE_FOOD, RemainsRules.BITE_SATURATION);
        entityData.set(BITES, bitesLeft() - 1);
        level().playSound(null, getX(), getY(), getZ(), dev.primordia.neoforge.sound.PrimordiaSounds.REMAINS_EAT.get(), SoundSource.PLAYERS, 0.8f, 0.9f + random.nextFloat() * 0.2f);
        afterUse();
        return InteractionResult.CONSUME;
    }

    /** Right-click: take the part you are looking at. */
    private InteractionResult take(ServerPlayer p, Zone zone) {
        boolean isMaker = p.getUUID().equals(maker);
        if (takesLeft() <= 0 || (!isMaker && finders.contains(p.getUUID()))) {
            p.displayClientMessage(Component.translatable("primordia.remains.nothing_left").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        String partId = partAt(zone).orElse(null);
        var def = partId == null ? null : PartDataLoader.INSTANCE.get(partId).orElse(null);
        if (def == null) return InteractionResult.CONSUME;
        boolean partBurned = burned() && RemainsRules.familyOf(def).burns();
        entityData.set(TAKES, takesLeft() - 1);
        if (!isMaker) finders.add(p.getUUID());
        if (partBurned) {
            p.displayClientMessage(Component.translatable("primordia.remains.burned", Progression.prettyPart(partId)).withStyle(ChatFormatting.GRAY), true);
        } else {
            for (var d : RemainsRules.drops(def, false, new java.util.Random(random.nextLong()))) {
                var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(d.item()));
                item.ifPresent(i -> spawnAtLocation(new ItemStack(i, d.count()), 0.3f));
            }
            if (Progression.bodiesTeach(partId) && RemainsRules.sampleFromTake(isMaker, rank, false, random.nextDouble(), Progression.WILD_SAMPLE_CHANCE))
                dev.primordia.neoforge.progress.Samples.give(p, partId, this);
            p.displayClientMessage(Component.translatable("primordia.remains.took", Progression.prettyPart(partId)).withStyle(ChatFormatting.GOLD), true);
        }
        var stamp = dev.primordia.core.remains.BodyPieces.fromTake(isMaker, rank, clean, partBurned);
        if (stamp.isPresent() && genome != null) BodyStudy.learn(p, genome, partId, stamp.get());
        level().playSound(null, getX(), getY(), getZ(), dev.primordia.neoforge.sound.PrimordiaSounds.REMAINS_PICK.get(), SoundSource.PLAYERS, 0.8f, 0.8f + random.nextFloat() * 0.2f);
        afterUse();
        return InteractionResult.CONSUME;
    }

    /**
     * A body crumbles away once nothing is left to take and it has been fed on (or eaten clean). A body with its takes
     * gone but untouched stays for its few minutes, so a meat-eater can still feed after taking parts.
     */
    private void afterUse() {
        if (RemainsRules.spent(takesLeft(), bitesLeft())) discard();
    }

    // ---- saving ------------------------------------------------------------------------------------------

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        genomeTag = tag.getCompound("Genome");
        genome = GenomeCodecs.GENOME.parse(new Dynamic<>(NbtOps.INSTANCE, genomeTag)).result().orElse(null);
        if (genome == null) {
            discard();
            return;
        }
        entityData.set(GENOME_KEY, dev.primordia.neoforge.species.GenomeSync.key(genomeTag));
        if (tag.hasUUID("Maker")) maker = tag.getUUID("Maker");
        clean = tag.getBoolean("Clean");
        rank = Rank.valueOf(tag.getString("Rank").isEmpty() ? "ORDINARY" : tag.getString("Rank"));
        age = tag.getInt("Age");
        entityData.set(WIDTH, tag.getFloat("Width"));
        entityData.set(HEIGHT, tag.getFloat("Height"));
        entityData.set(SCALE, tag.contains("Scale") ? tag.getFloat("Scale") : 1.0f);
        entityData.set(TAKES, tag.getInt("Takes"));
        entityData.set(BITES, tag.getInt("Bites"));
        entityData.set(BURNED, tag.getBoolean("Burned"));
        entityData.set(APEX, rank == Rank.APEX);
        entityData.set(EAST, tag.getFloat("East"));
        entityData.set(SOUTH, tag.getFloat("South"));
        var list = tag.getList("Finders", net.minecraft.nbt.Tag.TAG_INT_ARRAY);
        for (var t : list) finders.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
        refreshDimensions();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Genome", genomeTag.copy());
        if (maker != null) tag.putUUID("Maker", maker);
        tag.putString("Rank", rank.name());
        tag.putBoolean("Clean", clean);
        tag.putInt("Age", age);
        tag.putFloat("Width", entityData.get(WIDTH));
        tag.putFloat("Height", entityData.get(HEIGHT));
        tag.putFloat("Scale", bodyScale());
        tag.putFloat("East", entityData.get(EAST));
        tag.putFloat("South", entityData.get(SOUTH));
        tag.putInt("Takes", takesLeft());
        tag.putInt("Bites", bitesLeft());
        tag.putBoolean("Burned", burned());
        var list = new net.minecraft.nbt.ListTag();
        for (UUID u : finders) list.add(net.minecraft.nbt.NbtUtils.createUUID(u));
        tag.put("Finders", list);
    }
}
