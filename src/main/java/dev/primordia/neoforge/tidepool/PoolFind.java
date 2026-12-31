package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.PoolFinds;
import dev.primordia.core.tidepool.PoolFinds.Find;
import dev.primordia.core.tidepool.SwimHunting;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Something in the pool to be opened ({@link PoolFinds}): a lump of food, eggs or ice. It is there for whoever swims by, only
 * while a Spawnling is near, and is never saved. Only Spawnlings can do anything to it. Everyone who helped has their own chance
 * at a part, so opening one together costs nobody anything.
 */
public class PoolFind extends Entity {
    private static final EntityDataAccessor<Integer> FIND = SynchedEntityData.defineId(PoolFind.class, EntityDataSerializers.INT);
    /** How far it is opened, for its looks. */
    private static final EntityDataAccessor<Integer> OPEN = SynchedEntityData.defineId(PoolFind.class, EntityDataSerializers.INT);
    /** A lump of meat, not of plants. */
    private static final EntityDataAccessor<Boolean> MEAT = SynchedEntityData.defineId(PoolFind.class, EntityDataSerializers.BOOLEAN);

    private Kind kind = Kind.GRAZER;
    private int kept, gnawed;
    /** When each Spawnling last did something for it. */
    private final Map<UUID, Integer> helped = new HashMap<>();

    public PoolFind(EntityType<? extends PoolFind> type, Level level) {
        super(type, level);
    }

    /** One of these. {@code kind} is whose eggs they are, or who is in the ice. */
    public static PoolFind create(Level level, Vec3 at, Find find, boolean meat, Kind kind) {
        PoolFind f = new PoolFind(Primordia.POOL_FIND.get(), level);
        f.entityData.set(FIND, find.ordinal());
        f.entityData.set(MEAT, meat);
        f.kind = kind;
        f.setPos(at);
        f.setYRot(level.random.nextFloat() * 360);
        return f;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(FIND, 0);
        b.define(OPEN, 0);
        b.define(MEAT, false);
    }

    public Find find() { return Find.values()[Math.floorMod(entityData.get(FIND), Find.values().length)]; }

    /** How far it is opened, 0 to its {@link Find#tough}. */
    public int opened() { return entityData.get(OPEN); }

    /** The block it is drawn as. */
    public BlockState look() {
        return switch (find()) {
            case LUMP -> (entityData.get(MEAT) ? Blocks.NETHER_WART_BLOCK : Blocks.MOSS_BLOCK).defaultBlockState();
            case EGGS -> Blocks.TURTLE_EGG.defaultBlockState().setValue(TurtleEggBlock.EGGS, Math.max(1, 4 - opened()));
            case ICE -> Blocks.ICE.defaultBlockState();
        };
    }

    /** How large it is drawn: a lump and ice get smaller as they are opened. */
    public float shownSize() {
        return find() == Find.EGGS ? 1 : 1 - 0.35f * opened() / find().tough;
    }

    // ---- in the water ------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement().scale(0.85);
        // A lump and eggs lie on the bottom, ice hangs in the water.
        v = v.add(0, !isInWater() ? -0.03 : find() == Find.ICE ? Math.sin(tickCount * 0.05) * 0.0006 : -0.004, 0);
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount % 20 == 0 && level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(32), TidePool::isSpawnling).isEmpty()) {
            discard();
            return;
        }
        if (tickCount % 5 == 0) charged(level);
        if (isRemoved()) return;
        switch (find()) {
            case LUMP -> {
                if (tickCount % 20 != 0) return;
                if (eater(level, PoolFinds.GNAW_RANGE) != null) gnawed += 20;
                if (gnawed >= PoolFinds.GNAW_TICKS) {
                    gnawed = 0;
                    open(1, null);
                } else {
                    // It keeps to it once there, or it would wander off between two mouthfuls.
                    MicroSwimmer smells = eater(level, PoolFinds.SMELL_RANGE);
                    if (smells != null) smells.getNavigation().moveTo(getX(), getY() + 0.2, getZ(), 1);
                }
            }
            case EGGS -> keep(level);
            case ICE -> melt(level);
        }
    }

    /** The nearest swimmer that eats such food, this near: not one that is after somebody. */
    private MicroSwimmer eater(ServerLevel level, double range) {
        boolean meat = entityData.get(MEAT);
        List<MicroSwimmer> all = level.getEntitiesOfClass(MicroSwimmer.class, getBoundingBox().inflate(range),
                m -> m.isAlive() && !m.isMate() && m.getTarget() == null && !m.isStunned() && (meat ? m.chaser() : m.kind().grazes()));
        return all.stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    /** Eggs somebody keeps by hatch, and give each who kept them a chance at the part their kind wears. */
    private void keep(ServerLevel level) {
        if (tickCount % 10 != 0) return;
        List<ServerPlayer> by = level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(PoolFinds.KEEP_RANGE), p -> TidePool.isSpawnling(p) && !p.isSpectator() && p.isAlive());
        if (by.isEmpty()) return;
        by.forEach(p -> helped.put(p.getUUID(), tickCount));
        kept += 10;
        if (kept % 100 == 0) level.sendParticles(ParticleTypes.BUBBLE, getX(), getY() + 0.2, getZ(), 3, 0.08, 0.05, 0.08, 0.01);
        if (kept < PoolFinds.HATCH_TICKS) return;
        MicroSwimmer young = null;
        for (int i = 0; i < PoolFinds.HATCHLINGS; i++) {
            young = MicroSwimmer.create(level, position().add(0.1 * i, 0.15, 0), kind);
            level.addFreshEntity(young);
        }
        reward(level, young);
        level.playSound(null, blockPosition(), SoundEvents.TURTLE_EGG_HATCH, SoundSource.NEUTRAL, 0.8f, 1.3f);
        by.forEach(p -> Notify.bar(p, Notify.Tone.NEWS, "tidepool.finds.hatched", kind.name));
        gone(level);
    }

    /** Ice melts against a warm body, and by itself where the sun gets at it. */
    private void melt(ServerLevel level) {
        if (tickCount % 20 != 0) return;
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(PoolFinds.TOUCH), p -> TidePool.isSpawnling(p) && !p.isSpectator() && p.isAlive())) {
            open(1, p);
            if (isRemoved()) return;
        }
        if (tickCount % PoolFinds.SUN_TICKS == 0 && level.isDay() && level.getBrightness(LightLayer.SKY, blockPosition()) >= 12) open(1, null);
    }

    // ---- opening it --------------------------------------------------------------------------------------------

    @Override
    public boolean isPickable() { return !isRemoved(); }

    /** As easy to aim at as a swimmer. */
    @Override
    public float getPickRadius() { return SwimHunting.AIM; }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) return false;
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            discard();
            return true;
        }
        return source.getEntity() instanceof ServerPlayer p && TidePool.meleeBite(p, source) && bite(p, p.isSprinting());
    }

    private final Map<UUID, Integer> chargedAt = new HashMap<>();

    /** A Spawnling that runs its mouth into it at speed bites it, as it would a swimmer ({@link MouthFirst}). */
    private void charged(ServerLevel level) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(SwimHunting.MOUTH_TOUCH + 0.1), p -> p.isSprinting() && TidePool.isSpawnling(p) && !p.isSpectator() && p.isAlive() && TidePool.inWater(p))) {
            Vec3 to = getBoundingBox().getCenter().subtract(p.getBoundingBox().getCenter());
            if (!SwimHunting.mouthMeets(to.dot(p.getLookAngle()), to.length()) || tickCount - chargedAt.getOrDefault(p.getUUID(), -100) < SwimHunting.MOUTH_TICKS) continue;
            chargedAt.put(p.getUUID(), tickCount);
            bite(p, true);
            if (isRemoved()) return;
        }
    }

    /** A bite by a Spawnling; false if it isn't one's to bite. Too weak a bite only shoves it. */
    public boolean bite(ServerPlayer p, boolean charge) {
        if (!TidePool.isSpawnling(p) || !(level() instanceof ServerLevel level) || isRemoved()) return false;
        int n = PoolFinds.bite(find(), TidePool.data(p).step(), charge, Forms.genome(p).orElse(null));
        Vec3 away = position().subtract(p.position());
        if (find() != Find.EGGS && away.lengthSqr() > 1e-6) {
            setDeltaMovement(getDeltaMovement().add(away.normalize().scale(n > 0 ? 0.05 : 0.12)));
            hasImpulse = true;
        }
        if (n > 0) open(n, p);
        else {
            level.playSound(null, blockPosition(), find() == Find.ICE ? SoundEvents.GLASS_HIT : SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS, 0.6f, 1.6f);
            Notify.bar(p, Notify.Tone.NOTE, find() == Find.ICE ? "tidepool.finds.too_hard" : "tidepool.finds.too_big");
        }
        return true;
    }

    /** A zap by {@code p} close by: ice melts at once by a good deal. */
    public static void zapped(ServerPlayer p, double range) {
        for (PoolFind f : p.serverLevel().getEntitiesOfClass(PoolFind.class, p.getBoundingBox().inflate(range), f -> f.find() == Find.ICE)) f.open(PoolFinds.ZAP_MELT, p);
    }

    /** It is this much nearer to open, by {@code by} or by itself. */
    private void open(int n, @javax.annotation.Nullable ServerPlayer by) {
        ServerLevel level = (ServerLevel) level();
        if (by != null) helped.put(by.getUUID(), tickCount);
        int before = opened(), now = Math.min(find().tough, before + n);
        entityData.set(OPEN, now);
        boolean broken = now >= find().tough;
        Vec3 at = getBoundingBox().getCenter();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, look()), at.x, at.y, at.z, broken ? 16 : 5, 0.1, 0.1, 0.1, 0.02);
        SoundEvent sound = switch (find()) {
            case LUMP -> PrimordiaSounds.TIDE_CRUNCH.get();
            case EGGS -> SoundEvents.TURTLE_EGG_CRACK;
            case ICE -> broken ? SoundEvents.GLASS_BREAK : SoundEvents.GLASS_HIT;
        };
        level.playSound(null, blockPosition(), sound, SoundSource.NEUTRAL, 0.6f, broken ? 1 : 1.4f);
        switch (find()) {
            case LUMP -> bits(level, at, (now - before) * PoolFinds.CRACK_BITS + (broken ? PoolFinds.BROKEN_BITS : 0), entityData.get(MEAT));
            case EGGS -> bits(level, at, (now - before) * PoolFinds.EGG_BITS, by == null || Forms.diet(by) != dev.primordia.core.progress.Diet.HERBIVORE);
            case ICE -> {
                if (broken) {
                    bits(level, at, PoolFinds.ICE_BITS, by == null || DriftFood.eatsMeat(by));
                    reward(level, MicroSwimmer.create(level, position(), kind));
                }
            }
        }
        if (broken) gone(level);
    }

    private static void bits(ServerLevel level, Vec3 at, int n, boolean meat) {
        for (int i = 0; i < n; i++) DriftFood.spawn(level, at.add((level.random.nextDouble() - 0.5) * 0.3, level.random.nextDouble() * 0.2, (level.random.nextDouble() - 0.5) * 0.3), meat);
    }

    /** Each who helped lately has their own chance at what this one wears, as from a swimmer they had caught. */
    private void reward(ServerLevel level, MicroSwimmer wearer) {
        for (var e : helped.entrySet()) {
            if (tickCount - e.getValue() > PoolFinds.HELPED_TICKS) continue;
            if (level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p && TidePool.isSpawnling(p)) DriftFood.findPart(p, wearer);
        }
    }

    /** Opened: it is gone, and nobody who was near finds the next one at once. */
    private void gone(ServerLevel level) {
        Set<UUID> near = new HashSet<>(helped.keySet());
        level.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(24), TidePool::isSpawnling).forEach(p -> near.add(p.getUUID()));
        near.forEach(id -> nextAt.get().put(id, level.getGameTime() + PoolFinds.WAIT_TICKS));
        discard();
    }

    // ---- where they are ----------------------------------------------------------------------------------------

    /** From when each Spawnling may find another. */
    private static final ServerScoped<Map<UUID, Long>> nextAt = ServerScoped.perPlayer(HashMap::new); // memory-only: two minutes

    /** Now and then: something to open lies near this Spawnling, if nothing does yet. */
    static void populate(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        // A hatchling's first half minute is for its first bites.
        if (now < nextAt.get().computeIfAbsent(p.getUUID(), k -> now + 600)) return;
        if (dev.primordia.core.tidepool.TidePoolRules.fullSize(TidePool.data(p).growth())) return;
        if (!level.getEntitiesOfClass(PoolFind.class, p.getBoundingBox().inflate(24)).isEmpty()) return;
        var rng = new java.util.Random(p.getRandom().nextLong());
        int step = TidePool.data(p).step();
        for (int i = 0; i < 8; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int far = 6 + rng.nextInt(7);
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * far, p.getY() + rng.nextInt(3) - 1, p.getZ() + Math.sin(a) * far);
            if (!level.isLoaded(b) || !water(level, b)) continue;
            Find find = PoolFinds.roll(step, level.getBiome(b).value().coldEnoughToSnow(b) || level.getBiome(b).value().getBaseTemperature() < 0.2f, rng);
            int down = 0;
            while (find != Find.ICE && down < 8 && water(level, b.below())) {
                b = b.below();
                down++;
            }
            level.addFreshEntity(create(level, Vec3.atCenterOf(b), find, DriftFood.eatsMeat(p), find == Find.EGGS ? PoolFinds.eggsOf(step, rng) : PoolFinds.frozen(step, rng)));
            return;
        }
    }

    private static boolean water(ServerLevel level, BlockPos b) {
        return level.getFluidState(b).is(FluidTags.WATER);
    }

    /** One of each beside a Spawnling, for the test tools. */
    public static void showAll(ServerPlayer p) {
        int i = 0;
        for (Find f : Find.values()) {
            double a = Math.toRadians(p.getYRot() + 90 + (i++ - 1) * 40);
            Vec3 at = p.position().add(Math.cos(a) * 2.5, 0.2, Math.sin(a) * 2.5);
            if (water(p.serverLevel(), BlockPos.containing(at))) p.serverLevel().addFreshEntity(create(p.level(), at, f, DriftFood.eatsMeat(p), Kind.GRAZER));
        }
    }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
