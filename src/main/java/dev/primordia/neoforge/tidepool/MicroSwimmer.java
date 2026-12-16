package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * A micro-swimmer: wild Tide Pool life built from swim parts and drawn like any creature, but tiny and living only in
 * water. Grazers eat Drift Food; hunters chase small Spawnlings and grazers. They exist only around Spawnlings (see
 * {@link #populate}), are never saved, can't be befriended, and pay nothing to anyone but Spawnlings.
 */
public class MicroSwimmer extends CreatureEntity {
    private static final EntityDataAccessor<Boolean> HUNTER = SynchedEntityData.defineId(MicroSwimmer.class, EntityDataSerializers.BOOLEAN);
    private int dryTicks;
    /** For a mate ({@link Mates}): the Spawnling it waits for. Null for ordinary micro-swimmers. */
    private java.util.UUID mateOf;

    public MicroSwimmer(EntityType<? extends MicroSwimmer> type, Level level) {
        super(type, level);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.06f, 0.1f, true);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
    }

    public static MicroSwimmer create(ServerLevel level, Vec3 pos, Kind kind) {
        MicroSwimmer m = new MicroSwimmer(Primordia.MICRO_SWIMMER.get(), level);
        m.entityData.set(HUNTER, kind == Kind.HUNTER);
        m.moveTo(pos.x, pos.y, pos.z, level.random.nextFloat() * 360, 0);
        m.setGenome(MicroSwimmers.design(kind, new java.util.Random(level.random.nextLong())));
        return m;
    }

    /** A mate for {@code owner}: their body in partner colours, at their size, waiting and glowing. */
    public static MicroSwimmer createMate(ServerLevel level, Vec3 pos, dev.primordia.core.genome.Genome body, ServerPlayer owner) {
        MicroSwimmer m = new MicroSwimmer(Primordia.MICRO_SWIMMER.get(), level);
        m.mateOf = owner.getUUID();
        m.moveTo(pos.x, pos.y, pos.z, level.random.nextFloat() * 360, 0);
        m.setGenome(body);
        var dims = m.getDefaultDimensions(net.minecraft.world.entity.Pose.STANDING);
        var scale = m.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(Math.max(0.0625, owner.getBbHeight() / Math.max(0.2, dims.height())));
        m.refreshDimensions();
        m.setNoAi(true);
        m.setNoGravity(true);
        m.setInvulnerable(true);
        m.setGlowingTag(true);
        return m;
    }

    public boolean isMate() {
        return mateOf != null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(HUNTER, false);
    }

    public Kind kind() {
        return entityData.get(HUNTER) ? Kind.HUNTER : Kind.GRAZER;
    }

    @Override
    public void setGenome(dev.primordia.core.genome.Genome g) {
        super.setGenome(g);
        Kind k = kind();
        // Tiny, whatever the design's own size: the hitbox height times the scale is the kind's length.
        var dims = getDefaultDimensions(net.minecraft.world.entity.Pose.STANDING);
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(Math.max(0.0625, k.height / Math.max(0.2, dims.height())));
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(k.health);
        var atk = getAttribute(Attributes.ATTACK_DAMAGE);
        if (atk != null) atk.setBaseValue(k.attack);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(k == Kind.HUNTER ? 0.9 : 0.7);
        setHealth(getMaxHealth());
        refreshDimensions();
    }

    // ---- moving in water ---------------------------------------------------------------------------------

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public void travel(Vec3 input) {
        if (isControlledByLocalInstance() && isInWater()) {
            moveRelative(0.02f, input);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else {
            super.travel(input);
        }
    }

    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) {
        return false;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) return;
        if (isMate()) {
            // Waits where it is, bobbing a little, and calls now and then so it can be found by ear.
            setDeltaMovement(0, Math.sin(tickCount * 0.1) * 0.004, 0);
            if (tickCount % 60 == 0) dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.CALL);
            return;
        }
        // Like a fish, it flops and dries out on land.
        if (isInWater()) dryTicks = 0;
        else if (++dryTicks > 100 && dryTicks % 20 == 0) hurt(damageSources().dryOut(), 1);
        if (tickCount % 20 == 0 && kind() == Kind.GRAZER) nibble();
    }

    /** Grazers eat Drift Food they touch, so a Spawnling has to get there first. */
    private void nibble() {
        for (DriftMorsel m : level().getEntitiesOfClass(DriftMorsel.class, getBoundingBox().inflate(0.15), d -> !d.isMeat())) {
            m.discard();
            heal(1);
            return;
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Player.class, 3.0f, 1.0, 1.3,
                e -> kind() == Kind.GRAZER && TidePool.isSpawnling((Player) e)));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.3, true));
        goalSelector.addGoal(3, new SeekDriftGoal(this));
        goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 20));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                e -> kind() == Kind.HUNTER && e instanceof Player p && TidePool.isSpawnling(p)
                        && MicroSwimmers.hunts(TidePool.data(p).step())));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, MicroSwimmer.class, 20, true, false,
                e -> kind() == Kind.HUNTER && e instanceof MicroSwimmer m && m.kind() == Kind.GRAZER && !m.isMate()));
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        // Hunters stop chasing a Spawnling once it has outgrown them.
        if (target instanceof Player p && !MicroSwimmers.hunts(TidePool.data(p).step())) {
            setTarget(null);
            return false;
        }
        return super.doHurtTarget(target);
    }

    /** Swim towards the nearest plant bit within 8 blocks (grazers only). */
    static final class SeekDriftGoal extends Goal {
        private final MicroSwimmer m;
        private DriftMorsel goal;

        SeekDriftGoal(MicroSwimmer m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (m.kind() != Kind.GRAZER || m.getRandom().nextInt(10) != 0) return false;
            List<DriftMorsel> near = m.level().getEntitiesOfClass(DriftMorsel.class, m.getBoundingBox().inflate(8), d -> !d.isMeat());
            goal = near.stream().min(java.util.Comparator.comparingDouble(m::distanceToSqr)).orElse(null);
            return goal != null;
        }

        @Override
        public boolean canContinueToUse() {
            return goal != null && goal.isAlive() && !m.getNavigation().isDone();
        }

        @Override
        public void start() {
            m.getNavigation().moveTo(goal.getX(), goal.getY(), goal.getZ(), 1.0);
        }
    }

    // ---- not a creature you can keep --------------------------------------------------------------------------

    @Override
    protected boolean canBeImpressed() {
        return false;
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return true;
    }

    /** Gone as soon as no Spawnling is near: the Tide Pool's life is only there for those living in it. */
    @Override
    public void checkDespawn() {
        if (isMate()) {
            if (!Mates.wanted(mateOf, getUUID())) discard();
            return;
        }
        if (level() instanceof ServerLevel s && s.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(32), TidePool::isSpawnling).isEmpty())
            discard();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("hunter", entityData.get(HUNTER));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(HUNTER, tag.getBoolean("hunter"));
        super.readAdditionalSaveData(tag);
    }

    // ---- spawning around Spawnlings ------------------------------------------------------------------------------

    /** Keeps {@link MicroSwimmers#MAX_NEARBY} micro-swimmers around a Spawnling, spawning new ones out of its sight. */
    public static void populate(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int near = level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(24)).size();
        if (near >= MicroSwimmers.MAX_NEARBY) return;
        var rng = p.getRandom();
        for (int i = 0; i < 8; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int d = MicroSwimmers.SPAWN_MIN + rng.nextInt(MicroSwimmers.SPAWN_MAX - MicroSwimmers.SPAWN_MIN + 1);
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + rng.nextInt(5) - 2, p.getZ() + Math.sin(a) * d);
            if (!level.getFluidState(b).is(net.minecraft.tags.FluidTags.WATER) || !level.getFluidState(b.above()).is(net.minecraft.tags.FluidTags.WATER)) continue;
            level.addFreshEntity(create(level, Vec3.atCenterOf(b), MicroSwimmers.roll(new java.util.Random(rng.nextLong()))));
            return;
        }
    }
}
