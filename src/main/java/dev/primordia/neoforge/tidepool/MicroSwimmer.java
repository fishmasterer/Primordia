package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.TidePoolRules;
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
 * water. Each {@link Kind} behaves by its {@link MicroSwimmers.Role}: prey eat Drift Food and flee, hunters chase small
 * Spawnlings and prey, Stingbells drift and sting what touches them, Lurkjaws wait on the bottom and lunge, and the
 * Gulper hunts everything while everything small flees it. They exist only around Spawnlings (see
 * {@link #populate}), are never saved, can't be befriended, and pay nothing to anyone but Spawnlings.
 */
public class MicroSwimmer extends CreatureEntity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(MicroSwimmer.class, EntityDataSerializers.INT);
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
        m.entityData.set(KIND, kind.ordinal());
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

    /** Whether this is {@code p}'s mate. */
    public boolean isMateOf(net.minecraft.world.entity.player.Player p) {
        return p.getUUID().equals(mateOf);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(KIND, Kind.GRAZER.ordinal());
    }

    public Kind kind() {
        int i = entityData.get(KIND);
        return i >= 0 && i < Kind.values().length ? Kind.values()[i] : Kind.GRAZER;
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
        if (speed != null) speed.setBaseValue(speed(k));
        // A Lurkjaw only notices what passes close; everything else looks around the usual distance.
        var follow = getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(k.role == MicroSwimmers.Role.AMBUSH ? LURK_RANGE : 16);
        setHealth(getMaxHealth());
        refreshDimensions();
    }

    /** How far a Lurkjaw notices prey, in blocks, and how much faster it lunges than it swims. */
    static final double LURK_RANGE = 3.5, LUNGE = 2.4;

    static double speed(Kind k) {
        return switch (k) {
            case GRAZER -> 0.7;
            case HUNTER -> 0.9;
            case STINGBELL -> 0.25;
            case SHELLMITE -> 0.35;
            case LURKJAW -> 0.4;
            case GULPER -> 0.75;
            case KELPCOIL -> 0.8;
        };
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
            // Waits where it is, bobbing a little, and calls now and then so it can be found by ear. After a while it
            // swims to its caller instead, so a call never becomes a search.
            var owner = level().getPlayerByUUID(mateOf);
            if (owner != null && TidePoolRules.mateApproaches(tickCount) && isInWater() && distanceTo(owner) < 48) {
                Vec3 to = owner.position().add(0, owner.getBbHeight() / 2, 0).subtract(position());
                // A mate has no AI (it can't be led off), so it is moved directly.
                if (to.lengthSqr() > 1e-4) move(net.minecraft.world.entity.MoverType.SELF, to.normalize().scale(TidePoolRules.MATE_APPROACH));
                setDeltaMovement(Vec3.ZERO);
                getLookControl().setLookAt(owner);
                setYRot((float) (Math.toDegrees(Math.atan2(-to.x, to.z))));
                yBodyRot = getYRot();
            } else setDeltaMovement(0, Math.sin(tickCount * 0.1) * 0.004, 0);
            if (tickCount % 60 == 0) dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.CALL);
            return;
        }
        // Like a fish, it flops and dries out on land.
        if (isInWater()) dryTicks = 0;
        else if (++dryTicks > 100 && dryTicks % 20 == 0) hurt(damageSources().dryOut(), 1);
        Kind k = kind();
        if (isChoking()) {
            // Gagging on spines: it hangs in the water, shaking, and coughs up bubbles.
            setDeltaMovement(getDeltaMovement().scale(0.5));
            getNavigation().stop();
            if (tickCount % 5 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, getX(), getY() + getBbHeight() * 0.6, getZ(), 4, 0.2, 0.15, 0.2, 0.02);
            return;
        }
        if (tickCount % 20 == 0 && k.grazes()) nibble();
        // A Spawnling that slips into cover is lost unless this one is right on it; a Kelpcoil is the other way round:
        // it sees into the weeds but lets go of anything that swims out of them.
        if (tickCount % 20 == 5 && getTarget() instanceof Player tp && !sees(tp))
            setTarget(null);
        // Small fish hide too (onboarding step 4): a hunter loses a fish that made it into the weeds, so a hatchling
        // sees the trick before it needs it.
        if (tickCount % 20 == 5 && getTarget() instanceof MicroSwimmer fish && !k.weedHunter() && fish.inWeeds())
            setTarget(null);
        if (tickCount % 10 == 3 && k.role == MicroSwimmers.Role.PREY && !inWeeds()) hideFromHunters();
        if (k.weedHunter() && getTarget() == null && tickCount % 40 == 0 && home != null && position().distanceTo(Vec3.atCenterOf(home)) > HOME_RANGE)
            getNavigation().moveTo(home.getX() + 0.5, home.getY() + 0.5, home.getZ() + 0.5, 1.0);
        if (!isInWater()) return;
        if (k.role == MicroSwimmers.Role.DRIFTER) {
            // A bell pulses upward now and then and sinks slowly in between; it stings whatever brushes it.
            if (tickCount % 10 == 0) sting();
            if (tickCount % 40 == 39) setDeltaMovement(getDeltaMovement().add(0, 0.03, 0));
            else setDeltaMovement(getDeltaMovement().add(0, -0.0015, 0));
        } else if ((k.role == MicroSwimmers.Role.AMBUSH || k == Kind.SHELLMITE) && getTarget() == null) {
            // Bottom dwellers settle onto the seabed when they have nothing to chase.
            setDeltaMovement(getDeltaMovement().add(0, -0.004, 0));
        }
    }

    /** A Stingbell stings a Spawnling or another micro-swimmer touching it (never another bell or a mate). */
    private void sting() {
        var box = getBoundingBox().inflate(0.08);
        for (Player p : level().getEntitiesOfClass(Player.class, box, TidePool::isSpawnling)) {
            p.hurt(damageSources().mobAttack(this), kind().attack);
            return;
        }
        for (MicroSwimmer m : level().getEntitiesOfClass(MicroSwimmer.class, box, m -> m != this && !m.isMate() && m.kind().role != MicroSwimmers.Role.DRIFTER
                && m.kind().role != MicroSwimmers.Role.APEX)) {
            m.hurt(damageSources().mobAttack(this), kind().attack);
            return;
        }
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
        // Goals are fixed at construction, before the kind is known, so each one checks the kind as it runs.
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Player.class, 3.0f, 1.0, 1.3,
                e -> e instanceof Player p && TidePool.isSpawnling(p) && kind().flees(TidePool.seenStep(p))));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, MicroSwimmer.class, 5.0f, 1.1, 1.4,
                e -> e instanceof MicroSwimmer m && m.kind().role == MicroSwimmers.Role.APEX && kind().role != MicroSwimmers.Role.APEX && kind().role != MicroSwimmers.Role.DRIFTER));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.3, true) {
            @Override
            public boolean canUse() {
                return chaser() && super.canUse();
            }

        });
        goalSelector.addGoal(2, new LungeGoal(this));
        goalSelector.addGoal(3, new SeekDriftGoal(this));
        goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 20) {
            @Override
            public boolean canUse() {
                return kind().role != MicroSwimmers.Role.AMBUSH && super.canUse();
            }
        });
        // One target list, nearest first: a hunter goes for whatever is closest, you or a fish, so the pool is a food
        // web and not a queue for the player. A hunter that has just eaten leaves fish alone for a while.
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.LivingEntity.class, 10, true, false,
                e -> e instanceof Player p ? TidePool.isSpawnling(p) && kind().chases(TidePool.data(p).step(), TidePool.seenStep(p)) && !isWary() && !isChoking()
                        && sees(p)
                        : e instanceof MicroSwimmer m && !m.isMate() && preys(m.kind()) && !isFed() && (kind().weedHunter() || !m.inWeeds())));
    }

    /** Whether this one sits in kelp, seagrass or sea pickles. */
    public boolean inWeeds() {
        return DriftFood.isFoodPlant(level().getBlockState(blockPosition()));
    }

    /** How far a small fish looks for weeds to dart into when something hunts it. */
    static final int HIDE_RANGE = 6;

    /** A small fish with a hunter on it darts for the nearest weeds. */
    private void hideFromHunters() {
        boolean hunted = !level().getEntitiesOfClass(MicroSwimmer.class, getBoundingBox().inflate(8), m -> m.getTarget() == this).isEmpty();
        if (!hunted) return;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos at = blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-HIDE_RANGE, -2, -HIDE_RANGE), at.offset(HIDE_RANGE, 2, HIDE_RANGE))) {
            if (!DriftFood.isFoodPlant(level().getBlockState(b))) continue;
            double d = b.distSqr(at);
            if (d < bestDist) { bestDist = d; best = b.immutable(); }
        }
        if (best != null) getNavigation().moveTo(best.getX() + 0.5, best.getY() + 0.3, best.getZ() + 0.5, 1.5);
    }

    /** Whether this one can see a Spawnling: hunters lose it in cover, a Kelpcoil only sees it there. */
    public boolean sees(Player p) {
        boolean cover = SeaDefence.inCover(p);
        return kind().weedHunter() ? cover : dev.primordia.core.tidepool.SwimDefence.seen(cover, distanceTo(p));
    }

    /** A Kelpcoil's weed bed, where it returns when it has nothing to chase, and how far it strays from it. */
    private BlockPos home;
    static final double HOME_RANGE = 6;

    /** Ticks this one leaves Spawnlings alone after being pricked or poisoned. */
    private int waryUntil;

    /** Pricked or poisoned by a Spawnling: it lets go and leaves Spawnlings alone for {@link dev.primordia.core.tidepool.SwimDefence#WARY_TICKS}. */
    public void wary() {
        waryUntil = tickCount + dev.primordia.core.tidepool.SwimDefence.WARY_TICKS;
        if (getTarget() instanceof Player) setTarget(null);
    }

    public boolean isWary() {
        return tickCount < waryUntil;
    }

    /** Ticks until a choking Gulper can move and bite again ({@link dev.primordia.core.tidepool.SwimDefence#CHOKE_TICKS}). */
    private int chokeUntil;

    /** Bit something spiked: it chokes, can't move or bite, and takes extra damage for a moment. */
    public void choke() {
        chokeUntil = tickCount + dev.primordia.core.tidepool.SwimDefence.CHOKE_TICKS;
        setTarget(null);
        getNavigation().stop();
    }

    public boolean isChoking() {
        return tickCount < chokeUntil;
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        // A bitten Glimmerfry that lives darts away from whatever bit it, so a school has to be chased down.
        if (hurt && isAlive() && !level().isClientSide && dev.primordia.core.tidepool.SwimHunting.darts(kind()) && source.getEntity() != null) {
            Vec3 away = position().subtract(source.getEntity().position());
            if (away.lengthSqr() < 1e-6) away = new Vec3(getRandom().nextDouble() - 0.5, 0, getRandom().nextDouble() - 0.5);
            setDeltaMovement(away.normalize().scale(dev.primordia.core.tidepool.SwimHunting.DART));
            hurtMarked = true;
        }
        return hurt;
    }

    /** Ticks a fed hunter leaves other micro-swimmers alone. */
    static final int FED_TICKS = 600;
    private int fedUntil;

    /** This hunter just ate: it stops hunting fish for {@link #FED_TICKS}. */
    public void fed() {
        fedUntil = tickCount + FED_TICKS;
        if (getTarget() instanceof MicroSwimmer) setTarget(null);
    }

    public boolean isFed() {
        return tickCount < fedUntil;
    }

    /** Whether this kind attacks at all (hunters, ambushers and the apex). */
    boolean chaser() {
        var r = kind().role;
        return r == MicroSwimmers.Role.HUNTER || r == MicroSwimmers.Role.APEX;
    }

    /** What this kind eats among the other micro-swimmers. */
    boolean preys(Kind other) {
        return switch (kind()) {
            case HUNTER -> other == Kind.GRAZER;
            case LURKJAW -> other == Kind.GRAZER || other == Kind.HUNTER || other == Kind.SHELLMITE;
            case GULPER -> other != Kind.GULPER && other != Kind.STINGBELL;
            case KELPCOIL -> other == Kind.GRAZER || other == Kind.HUNTER || other == Kind.SHELLMITE;
            default -> false;
        };
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        // Hunters stop chasing a Spawnling once it has outgrown them.
        if (isChoking()) return false;
        if (target instanceof Player p && !kind().chases(TidePool.data(p).step(), TidePool.seenStep(p))) {
            setTarget(null);
            return false;
        }
        return super.doHurtTarget(target);
    }

    /**
     * A Lurkjaw's strike: it lies still until its target comes within {@link #LURK_RANGE}, then darts at it much
     * faster than it can cruise, bites, and settles again. Gives a chance to see it (and swim off) before it moves.
     */
    static final class LungeGoal extends Goal {
        private final MicroSwimmer m;
        private int ticks;

        LungeGoal(MicroSwimmer m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            var t = m.getTarget();
            return m.kind().role == MicroSwimmers.Role.AMBUSH && t != null && t.isAlive() && m.distanceTo(t) < LURK_RANGE;
        }

        @Override
        public boolean canContinueToUse() {
            var t = m.getTarget();
            return ticks < 30 && t != null && t.isAlive();
        }

        @Override
        public void start() {
            ticks = 0;
        }

        @Override
        public void tick() {
            var t = m.getTarget();
            if (t == null) return;
            ticks++;
            m.getLookControl().setLookAt(t);
            Vec3 to = t.position().add(0, t.getBbHeight() / 2, 0).subtract(m.position()).normalize();
            m.setDeltaMovement(to.scale(0.12 * LUNGE));
            if (m.distanceToSqr(t) < Math.pow(m.getBbWidth() + t.getBbWidth() / 2 + 0.15, 2)) {
                m.doHurtTarget(t);
                ticks = 30;
            }
        }

        @Override
        public void stop() {
            m.setTarget(null);
        }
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
            if (!m.kind().grazes() || m.getRandom().nextInt(10) != 0) return false;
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
        tag.putString("kind", kind().name());
        if (home != null) tag.putLong("home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("home")) home = BlockPos.of(tag.getLong("home"));
        entityData.set(KIND, (tag.contains("kind") ? MicroSwimmers.kindNamed(tag.getString("kind")) : tag.getBoolean("hunter") ? Kind.HUNTER : Kind.GRAZER).ordinal());
        super.readAdditionalSaveData(tag);
    }

    // ---- spawning around Spawnlings ------------------------------------------------------------------------------

    /**
     * Keeps the water around a Spawnling alive: up to {@link MicroSwimmers#maxNearby} micro-swimmers of the kinds its
     * growth step has met, spawned out of its sight. Glimmerfry come in schools, bottom dwellers on the seabed, at
     * most one Gulper at a time, and a share of everything turns up by the Spawnling's feeding spot, where the food is.
     */
    public static void populate(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int step = TidePool.data(p).step();
        List<MicroSwimmer> near = level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(24), m -> !m.isMate());
        // Friends swimming together each keep their own share of life around them.
        if (near.size() >= TidePoolRules.sharedCap(MicroSwimmers.maxNearby(step), TidePool.spawnlingsNear(p, 24))) return;
        var rng = p.getRandom();
        var jr = new java.util.Random(rng.nextLong());
        Kind kind = MicroSwimmers.roll(step, jr);
        final Kind rolled = kind;
        if (kind.role == MicroSwimmers.Role.APEX && level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(48), m -> m.kind() == rolled).size() >= MicroSwimmers.MAX_APEX)
            kind = Kind.GRAZER;
        if (kind.weedHunter()) {
            // A Kelpcoil only ever starts in a weed bed; with none around, the water gets a Glimmerfry school instead.
            BlockPos bed = weedBed(level, p, rng);
            if (bed == null) kind = Kind.GRAZER;
            else {
                MicroSwimmer coil = create(level, Vec3.atCenterOf(bed), kind);
                coil.home = bed;
                level.addFreshEntity(coil);
                return;
            }
        }
        Vec3 spot = FeedingSpot.centre(p);
        for (int i = 0; i < 8; i++) {
            BlockPos b;
            if (spot != null && kind.grazes() && rng.nextInt(2) == 0) {
                b = BlockPos.containing(spot.x + rng.nextInt(7) - 3, spot.y + rng.nextInt(3) - 1, spot.z + rng.nextInt(7) - 3);
            } else {
                double a = rng.nextDouble() * Math.PI * 2;
                // The Gulper starts beyond the usual band so it is seen coming (it used to roll inside the band and
                // be turned away by the check below, so it almost never appeared).
                int d = kind == Kind.GULPER ? MicroSwimmers.SPAWN_MAX + 1 + rng.nextInt(6)
                        : MicroSwimmers.SPAWN_MIN + rng.nextInt(MicroSwimmers.SPAWN_MAX - MicroSwimmers.SPAWN_MIN + 1);
                b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + rng.nextInt(5) - 2, p.getZ() + Math.sin(a) * d);
            }
            if (!water(level, b) || !water(level, b.above())) continue;
            if (kind == Kind.SHELLMITE || kind == Kind.LURKJAW) {
                // Bottom dwellers start on the seabed.
                int down = 0;
                while (down < 8 && water(level, b.below())) {
                    b = b.below();
                    down++;
                }
            }
            if (kind == Kind.GULPER && p.position().distanceTo(Vec3.atCenterOf(b)) < MicroSwimmers.SPAWN_MAX) continue;
            int group = Math.min(MicroSwimmers.groupSize(kind, jr), MicroSwimmers.maxNearby(step) - near.size());
            for (int g = 0; g < group; g++) {
                Vec3 at = Vec3.atCenterOf(b).add(rng.nextDouble() * 0.8 - 0.4, rng.nextDouble() * 0.4 - 0.2, rng.nextDouble() * 0.8 - 0.4);
                level.addFreshEntity(create(level, at, kind));
            }
            return;
        }
    }

    /** A kelp or seagrass block in the spawn band around a Spawnling, out of its sight; null if none was found. */
    static BlockPos weedBed(ServerLevel level, ServerPlayer p, net.minecraft.util.RandomSource rng) {
        for (int i = 0; i < 24; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int d = MicroSwimmers.SPAWN_MIN + rng.nextInt(MicroSwimmers.SPAWN_MAX - MicroSwimmers.SPAWN_MIN + 1);
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() + rng.nextInt(7) - 3, p.getZ() + Math.sin(a) * d);
            if (water(level, b) && DriftFood.isFoodPlant(level.getBlockState(b))) return b;
        }
        return null;
    }

    /** Sets a Kelpcoil's weed bed (spawning and tests). */
    public void setHome(BlockPos bed) {
        home = bed;
    }

    private static boolean water(ServerLevel level, BlockPos b) {
        return level.getFluidState(b).is(net.minecraft.tags.FluidTags.WATER);
    }
}
