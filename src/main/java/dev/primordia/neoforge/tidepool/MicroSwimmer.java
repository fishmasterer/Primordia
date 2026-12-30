package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.SwimHunting;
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
    /** Whether it is aimed at by its bare body, without {@link SwimHunting#AIM} (see {@link #aimedFinely}). */
    private static final EntityDataAccessor<Boolean> FINE_AIM = SynchedEntityData.defineId(MicroSwimmer.class, EntityDataSerializers.BOOLEAN);
    /** The Spawnling a mate waits for, for that player's own screen. */
    private static final EntityDataAccessor<java.util.Optional<java.util.UUID>> WAITS_FOR = SynchedEntityData.defineId(MicroSwimmer.class, EntityDataSerializers.OPTIONAL_UUID);
    private int dryTicks;
    /** For a mate ({@link Mates}): the Spawnling it waits for. Null for ordinary micro-swimmers. */
    private java.util.UUID mateOf;

    public MicroSwimmer(EntityType<? extends MicroSwimmer> type, Level level) {
        super(type, level);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.06f, 0.1f, true);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
    }

    public static MicroSwimmer create(Level level, Vec3 pos, Kind kind) {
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
        m.entityData.set(WAITS_FOR, java.util.Optional.of(owner.getUUID()));
        m.entityData.set(FINE_AIM, true);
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

    /** The same on the client, which only knows what is sent to it. */
    public boolean waitsFor(net.minecraft.world.entity.player.Player p) {
        return entityData.get(WAITS_FOR).filter(p.getUUID()::equals).isPresent();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(KIND, Kind.GRAZER.ordinal());
        b.define(FINE_AIM, false);
        b.define(WAITS_FOR, java.util.Optional.empty());
    }

    @Override
    public float getPickRadius() {
        return super.getPickRadius() + (entityData.get(FINE_AIM) || kind() == Kind.OLD_ONE ? 0 : SwimHunting.AIM);
    }

    /**
     * Whether the easy aim would get in the way: a mate isn't prey, a Leechling on your back would catch every bite you
     * aim past it, and a Linkworm's untouchable links would cover the one that can be bitten.
     */
    private boolean aimedFinely() {
        return isMate() || isLatched() || (kind() == Kind.LINKWORM || kind() == Kind.LINK_SEGMENT) && follower() != null;
    }

    /**
     * Whether a Spawnling that swims into this one bites it ({@link MouthFirst}): not a mate, the Leechling on its own back,
     * anything a bite can't hurt (a Pebbleshell is knocked by the touch alone), or an Old One it isn't fighting yet.
     */
    boolean bitable(Player p) {
        if (isMate() || p.getUUID().equals(latchedTo) || isPuffed() || kind() == Kind.PEBBLESHELL) return false;
        if (kind() == Kind.OLD_ONE) return boss != null && boss.fighting();
        return kind() != Kind.LINKWORM && kind() != Kind.LINK_SEGMENT || follower() == null;
    }

    // ---- one chaser at a time (SwimHunting.mayChase) ----------------------------------------------------------

    /** When a chaser last let go of each Spawnling, in game time. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Long>> letGoAt =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: a 6 second rest

    /** Whether this one may start chasing a Spawnling: an apex always, others only if it isn't chased enough already. */
    private boolean mayChase(Player p) {
        if (SwimHunting.apex(kind())) return true;
        Long last = letGoAt.get().get(p.getUUID());
        long since = last == null ? Long.MAX_VALUE : level().getGameTime() - last;
        int chasers = level().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(40),
                m -> m != this && !SwimHunting.apex(m.kind()) && m.getTarget() == p).size();
        return SwimHunting.mayChase(TidePool.data(p).step(), chasers, since);
    }

    @Override
    public void setTarget(net.minecraft.world.entity.LivingEntity target) {
        var before = getTarget();
        super.setTarget(target);
        if (before instanceof ServerPlayer p && getTarget() != p && !level().isClientSide && !SwimHunting.apex(kind()))
            letGoAt.get().put(p.getUUID(), level().getGameTime());
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && getTarget() != null) setTarget(null);
        super.remove(reason);
    }

    /** It flees this spot until this tick: a Spawnling there just outgrew it. */
    private int scaredUntil;
    private Vec3 scaredFrom;

    public boolean isScared() {
        return tickCount < scaredUntil;
    }

    /**
     * A Spawnling reached {@code step}: every swimmer nearby of a kind it just outgrew turns and flees, with one sound for
     * them all, and a line names the kinds a moment later (after the line about growing).
     */
    public static void outgrown(ServerPlayer p, int step) {
        var kinds = MicroSwimmers.outgrownAt(step);
        if (kinds.isEmpty()) return;
        boolean any = false;
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(MicroSwimmers.SCARE_RANGE),
                m -> !m.isMate() && kinds.contains(m.kind()) && m.distanceTo(p) <= MicroSwimmers.SCARE_RANGE)) {
            // One riding a friend's back stays there: it isn't this Spawnling's to frighten.
            if (m.isLatched() && !p.getUUID().equals(m.latchedTo)) continue;
            Leeches.letGo(m, false);
            m.wary(MicroSwimmers.SCARE_TICKS);
            m.wake();
            m.scaredFrom = p.position();
            m.scaredUntil = m.tickCount + MicroSwimmers.SCARE_TICKS;
            any = true;
        }
        if (any) p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.FIN_DODGE.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.9f, 0.7f);
        String names = String.join(", ", kinds.stream().map(k -> k.name).distinct().toList());
        dev.primordia.neoforge.stage.Transitions.later(p.server, 60, () -> {
            if (!p.hasDisconnected() && TidePool.isSpawnling(p))
                dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NEWS, "tidepool.outgrown", names);
        });
    }

    /** Something was killed or driven off here by {@code p}: every small swimmer close by takes fright for a moment. */
    public static void scatter(ServerPlayer p, MicroSwimmer from) {
        int step = TidePool.data(p).step(), looks = TidePool.seenStep(p);
        boolean any = false;
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, from.getBoundingBox().inflate(MicroSwimmers.SCATTER_RANGE),
                m -> m != from && m.isAlive() && !m.isMate() && !m.isLatched() && !m.isStunned() && m.kind().flees(step, looks) && m.distanceTo(from) <= MicroSwimmers.SCATTER_RANGE)) {
            m.scaredFrom = from.position();
            m.scaredUntil = Math.max(m.scaredUntil, m.tickCount + MicroSwimmers.SCATTER_TICKS);
            any = true;
        }
        if (any) p.level().playSound(null, from.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.TIDE_DART.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1);
    }

    /** Client only: the tick it was driven off, for the colour that goes out of it. */
    private int paled = -1000;

    public void pales() {
        paled = tickCount;
    }

    /** How long it stays pale, in ticks. */
    private static final int PALE = 50;

    @Override
    public float paleness(float partialTick) {
        float at = tickCount - paled + partialTick;
        return at < 0 || at > PALE ? super.paleness(partialTick) : 0.55f * Math.min(1, at / 4) * Math.min(1, (PALE - at) / 25);
    }

    /** Whether its DNA has been paid, and the tick from which it leaves the water, once driven off. */
    private boolean paid;
    private int gone = Integer.MAX_VALUE;

    /** True the first time only: a swimmer pays its DNA once, for being killed or for being driven off. */
    boolean payOnce() {
        boolean first = !paid;
        paid = true;
        return first;
    }

    /** A Spawnling it was hunting drove it off: it pays as a kill does, flees, and doesn't come back. */
    public void drivenOff(ServerPlayer by) {
        if (!isAlive() || isMate() || gone != Integer.MAX_VALUE || kind() == Kind.OLD_ONE) return;
        gone = tickCount + MicroSwimmers.GONE_TICKS;
        wary(MicroSwimmers.GONE_TICKS * 10);
        scaredFrom = by.position();
        scaredUntil = tickCount + MicroSwimmers.DRIVEN_TICKS;
        DriftFood.drivenOff(by, this);
    }

    /** It can't bite until this tick: a Spawnling's bite just landed on it. */
    private int flinchUntil;

    public boolean isFlinching() {
        return tickCount < flinchUntil;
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
        baseScale = Math.max(0.0625, k.height / Math.max(0.2, dims.height()));
        if (scale != null) scale.setBaseValue(baseScale);
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(k.health);
        var atk = getAttribute(Attributes.ATTACK_DAMAGE);
        if (atk != null) atk.setBaseValue(k.attack);
        // Health is all the toughness a small one has: a point of armour from a part would save a Glimmerfry from a killing strike.
        var armour = getAttribute(Attributes.ARMOR);
        if (armour != null && !SwimHunting.apex(k)) armour.setBaseValue(0);
        // It acts by the parts it wears, as Spore's parts-based cells do: a datapack that gives one a spark gland makes it zap.
        zaps = dev.primordia.core.tidepool.TidePoolLife.has(g, dev.primordia.core.tidepool.SwimParts.SPARK);
        inks = dev.primordia.core.tidepool.TidePoolLife.has(g, dev.primordia.core.tidepool.SwimParts.INK);
        spiked = dev.primordia.core.tidepool.TidePoolLife.has(g, "primordia:spikes_back");
        boolean cilia = dev.primordia.core.tidepool.TidePoolLife.has(g, dev.primordia.core.tidepool.SwimParts.CILIA);
        if (cilia) this.moveControl = new SmoothSwimmingMoveControl(this, 85, 40, 0.06f, 0.1f, true);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed(k) * (1 + dev.primordia.core.tidepool.SwimParts.swimSpeed(g)));
        // A Lurkjaw only notices what passes close; everything else looks around the usual distance.
        var follow = getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(k.role == MicroSwimmers.Role.AMBUSH ? LURK_RANGE : k.role == MicroSwimmers.Role.SEEKER ? 32 : 16);
        sleepOffset = getRandom().nextInt(4000);
        setHealth(getMaxHealth());
        refreshDimensions();
    }

    /** For the Old One only: its fight ({@link OldOne}). */
    OldOne boss;

    /** The Old One's fight, or null for any other swimmer. */
    public OldOne boss() {
        return boss;
    }

    /** What its parts let it do (see setGenome). */
    private boolean zaps, inks, spiked;
    private int zapReady, inkReady;

    /** The scale of its kind's size, before a Bloatfin swells. */
    private double baseScale = 1;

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
            case RINGFIN -> 0.6;
            case LEECHLING -> 1.0;
            case SPITFRY -> 0.6;
            case BLOATFIN -> 0.3;
            case DRIFTJAW -> 0.45;
            case LINKWORM, LINK_SEGMENT -> 0.55;
            case POPBLADDER, PEBBLESHELL -> 0.2;
            case NIPPER -> 1.1;
            case SEEPLING -> 0.6;
            case OLD_ONE -> 0.5;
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
        if (tickCount % 5 == 0) entityData.set(FINE_AIM, aimedFinely());
        if (kind() == Kind.OLD_ONE) {
            // Only OldOne.spawn makes a real one (with its pool). Micro-swimmers are never saved, but one that lost its
            // fight state some other way is not kept: a boss that forgot its pool could be beaten without the rest.
            if (boss == null) {
                discard();
                return;
            }
            boss.tick();
            return;
        }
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
        if (latchedTo != null) {
            Leeches.ride(this);
            return;
        }
        if (k == Kind.LINK_SEGMENT) {
            followLeader();
            return;
        }
        if (k == Kind.BLOATFIN) puffTick();
        if (isAsleep()) {
            // Spore's sleeper: it dozes on the bottom, and only a loud thing nearby, or a bite, wakes it early.
            if (getTarget() != null) setTarget(null);
            getNavigation().stop();
            setDeltaMovement(getDeltaMovement().add(0, -0.004, 0));
            if (tickCount % 30 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, getX(), getY() + getBbHeight(), getZ(), 1, 0.02, 0.02, 0.02, 0.01);
            return;
        }
        if (k == Kind.PEBBLESHELL) pebbleTick();
        if (k == Kind.SEEPLING && tickCount < leakUntil && tickCount % 10 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
            DriftFood.spawn(sl, position().add(0, getBbHeight() / 2, 0), true).setLife(dev.primordia.core.tidepool.TidePoolLife.LEAK_MORSEL_LIFE);
        if (k == Kind.LINKWORM && tickCount % 20 == 0) linkwormSpeed();
        if (zaps && tickCount >= zapReady && getTarget() instanceof ServerPlayer zt && TidePool.isSpawnling(zt) && distanceTo(zt) < 1.2) wildZap(zt);
        if (k == Kind.NIPPER && isWary() && lastNipped != null && tickCount < nipFleeUntil) {
            Vec3 away = position().subtract(lastNipped);
            if (away.lengthSqr() > 1e-6) setDeltaMovement(away.normalize().scale(0.12));
        }
        if (tickCount < scaredUntil && scaredFrom != null && isInWater() && !isStunned() && !isChoking()) {
            Vec3 away = position().subtract(scaredFrom);
            if (away.lengthSqr() > 1e-6) setDeltaMovement(away.normalize().scale(0.14));
        }
        if (isStunned()) {
            // Zapped or shaken off: it hangs in the water, twitching, sparks crawling over it.
            setDeltaMovement(getDeltaMovement().scale(0.5));
            getNavigation().stop();
            if (tickCount % 6 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, getX(), getY() + getBbHeight() * 0.5, getZ(), 2, 0.15, 0.1, 0.15, 0.02);
            return;
        }
        // A hunter breaks off from a Spawnling that shows what it fears (TidePoolLife.breaksOff).
        if (tickCount % 10 == 7 && getTarget() instanceof Player fp && TidePool.isSpawnling(fp) && distanceTo(fp) < dev.primordia.core.tidepool.TidePoolLife.FEAR_RANGE
                && dev.primordia.core.tidepool.TidePoolLife.breaksOff(k, dev.primordia.neoforge.form.Forms.genome(fp).orElse(null))) {
            wary(dev.primordia.core.tidepool.TidePoolLife.FEAR_TICKS);
            if (fp instanceof ServerPlayer by) drivenOff(by);
        }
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
        if (k.role == MicroSwimmers.Role.BALLOON) {
            // A Popbladder bobs along like a bell, but has no sting.
            if (tickCount % 50 == 49) setDeltaMovement(getDeltaMovement().add(0, 0.02, 0));
            else setDeltaMovement(getDeltaMovement().add(0, -0.001, 0));
        } else if (k.role == MicroSwimmers.Role.POOL_BALL) {
            setDeltaMovement(getDeltaMovement().add(0, -0.003, 0));
        } else if (k.role == MicroSwimmers.Role.DRIFTER) {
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
                e -> e instanceof Player p && TidePool.isSpawnling(p) && kind().flees(TidePool.data(p).step(), TidePool.seenStep(p))));
        goalSelector.addGoal(1, new AvoidEntityGoal<>(this, MicroSwimmer.class, 5.0f, 1.1, 1.4,
                e -> e instanceof MicroSwimmer m && m.kind().role == MicroSwimmers.Role.APEX && kind().role != MicroSwimmers.Role.APEX && kind().role != MicroSwimmers.Role.DRIFTER));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.3, true) {
            @Override
            public boolean canUse() {
                return chaser() && super.canUse();
            }

            @Override
            protected boolean canPerformAttack(net.minecraft.world.entity.LivingEntity target) {
                return !isFlinching() && super.canPerformAttack(target); // a flinch delays its bite, it doesn't use it up
            }
        });
        goalSelector.addGoal(2, new LungeGoal(this));
        goalSelector.addGoal(2, new OrbitGoal(this));
        goalSelector.addGoal(2, new ShootGoal(this));
        goalSelector.addGoal(3, new SeekDriftGoal(this));
        goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 20) {
            @Override
            public boolean canUse() {
                var r = kind().role;
                return r != MicroSwimmers.Role.AMBUSH && r != MicroSwimmers.Role.POOL_BALL && r != MicroSwimmers.Role.BALLOON
                        && !(boss != null && boss.fighting()) && super.canUse();
            }
        });
        // One target list, nearest first: a hunter goes for whatever is closest, you or a fish, so the pool is a food
        // web and not a queue for the player. A hunter that has just eaten leaves fish alone for a while.
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.LivingEntity.class, 10, true, false,
                e -> e instanceof Player p ? TidePool.isSpawnling(p) && kind().chases(TidePool.data(p).step(), TidePool.seenStep(p)) && !isWary() && !isChoking()
                        && !isStunned() && !isAsleep() && sees(p) && (kind() != Kind.LEECHLING || Leeches.mayLatch(p)) && mayChase(p)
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
        if (WaterPowers.hiddenInInk(p)) return false;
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
        wary(dev.primordia.core.tidepool.SwimDefence.WARY_TICKS);
    }

    /** Lets go of any Spawnling and leaves them alone for at least {@code ticks}. */
    public void wary(int ticks) {
        waryUntil = Math.max(waryUntil, tickCount + ticks);
        if (getTarget() instanceof Player) setTarget(null);
    }

    /** Ticks until a zapped or shaken-off swimmer can move again. */
    private int stunUntil;

    /** Zapped (or a Leechling shaken off): it can't move or bite for {@code ticks}, and won't chase a Spawnling for a while after. */
    public void stun(int ticks) {
        if (kind() == Kind.OLD_ONE) return;
        stunUntil = Math.max(stunUntil, tickCount + ticks);
        wary(ticks + dev.primordia.core.tidepool.TidePoolLife.FEAR_TICKS);
        getNavigation().stop();
    }

    public boolean isStunned() {
        return tickCount < stunUntil;
    }

    // ---- the Leechling's latch (see Leeches) -------------------------------------------------------------------

    /** For a latched Leechling: the Spawnling it rides. */
    java.util.UUID latchedTo;
    /** Ticks it has been latched, and its host's position last tick (to tell a dash). */
    int latchedTicks;
    Vec3 hostLast;

    public boolean isLatched() {
        return latchedTo != null;
    }

    public java.util.UUID latchedTo() {
        return latchedTo;
    }

    // ---- the Bloatfin's puff --------------------------------------------------------------------------------------

    private int puffUntil, deflatedAt = -10000;
    private boolean hurtSincePuff;

    public boolean isPuffed() {
        return tickCount < puffUntil;
    }

    /** Swells when hurt or crowded, pushes everything back while swollen, and shrinks back after a few seconds. */
    private void puffTick() {
        if (isPuffed()) {
            if (tickCount % 5 == 0) pushAway();
            if (puffUntil - tickCount == 1) deflate();
            return;
        }
        if (tickCount % 10 != 0 && !hurtSincePuff) return;
        int crowd = level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, getBoundingBox().inflate(dev.primordia.core.tidepool.TidePoolLife.CROWD_RANGE),
                e -> e != this && (e instanceof MicroSwimmer m && !m.isMate() || e instanceof Player p && TidePool.isSpawnling(p))).size();
        if (dev.primordia.core.tidepool.TidePoolLife.puffs(hurtSincePuff, crowd, tickCount - deflatedAt)) puff();
        hurtSincePuff = false;
    }

    /** Swells to twice its size for {@link dev.primordia.core.tidepool.TidePoolLife#PUFF_TICKS}: untouchable, and it pushes everything back. */
    public void puff() {
        puffUntil = tickCount + dev.primordia.core.tidepool.TidePoolLife.PUFF_TICKS;
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(baseScale * dev.primordia.core.tidepool.TidePoolLife.PUFF_SCALE);
        refreshDimensions();
        getNavigation().stop();
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.PUFFER_FISH_BLOW_UP, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1.4f);
        pushAway();
    }

    private void deflate() {
        puffUntil = 0;
        deflatedAt = tickCount;
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(baseScale);
        refreshDimensions();
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.PUFFER_FISH_BLOW_OUT, net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1.4f);
    }

    /** Pushes swimmers and Spawnlings near a swollen Bloatfin out to about {@link dev.primordia.core.tidepool.TidePoolLife#PUFF_PUSH} blocks. */
    private void pushAway() {
        double reach = getBbWidth() / 2 + 0.6;
        for (var e : level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, getBoundingBox().inflate(0.6),
                e -> e != this && (e instanceof MicroSwimmer m && !m.isMate() && m.kind().role != MicroSwimmers.Role.APEX || e instanceof Player p && TidePool.isSpawnling(p)))) {
            Vec3 away = e.position().subtract(position());
            if (away.lengthSqr() < 1e-6) away = new Vec3(1, 0, 0);
            if (away.length() > reach + 0.6) continue;
            // About PUFF_PUSH blocks once water drag has eaten the shove.
            e.setDeltaMovement(away.normalize().scale(dev.primordia.core.tidepool.TidePoolLife.PUFF_PUSH * 0.2));
            e.hurtMarked = true;
        }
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
        // A swollen Bloatfin can't be bitten: wait for it to shrink.
        boolean bypass = source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
        // The Old One takes only a step 4 Spawnling's bite on its open weak spot (OldOne).
        if (kind() == Kind.OLD_ONE && !bypass && !level().isClientSide) return boss != null && boss.hurt(source, amount);
        if (isPuffed() && !bypass) return false;
        Kind k0 = kind();
        if (!bypass && !level().isClientSide) {
            // A Pebbleshell can't be hurt: a bite knocks it away instead.
            if (k0 == Kind.PEBBLESHELL) {
                if (source.getEntity() instanceof ServerPlayer kp && TidePool.isSpawnling(kp)) knock(kp);
                return false;
            }
            // A Linkworm can only be bitten at its last segment (the head once the chain is gone).
            if ((k0 == Kind.LINK_SEGMENT || k0 == Kind.LINKWORM) && !dev.primordia.core.tidepool.TidePoolLife.linkBitable(follower() != null)) return false;
            // A Seepling survives a Spawnling's bite and leaks meat as it flees.
            if (k0 == Kind.SEEPLING && source.getEntity() instanceof ServerPlayer && getHealth() > 1) {
                amount = getHealth() - dev.primordia.core.tidepool.TidePoolLife.seepAfterBite(getHealth(), amount);
                leakUntil = tickCount + dev.primordia.core.tidepool.TidePoolLife.LEAK_TICKS;
            }
            if (isAsleep()) wake();
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && kind() == Kind.BLOATFIN) hurtSincePuff = true;
        // A friend biting a Leechling off your back knocks it loose.
        if (hurt && isLatched()) Leeches.letGo(this, true);
        if (hurt && !level().isClientSide && source.getEntity() instanceof ServerPlayer bp && TidePool.isSpawnling(bp)) {
            // Parts-based: back spikes prick a Spawnling that bites from above (from below or the front is clean), an ink sac puffs a cloud that blinds it a moment.
            if (source.getDirectEntity() == bp && !WaterPowers.powerHit()) prick(bp);
            if (TidePool.meleeBite(bp, source) && !SwimHunting.apex(kind())) flinchUntil = tickCount + SwimHunting.FLINCH_TICKS;
            if (inks && tickCount >= inkReady) wildInk();
        }
        // A bitten Glimmerfry that lives darts away from whatever bit it, so a school has to be chased down.
        if (hurt && isAlive() && !level().isClientSide && SwimHunting.darts(kind()) && source.getEntity() != null) {
            Vec3 away = position().subtract(source.getEntity().position());
            if (away.lengthSqr() < 1e-6) away = new Vec3(getRandom().nextDouble() - 0.5, 0, getRandom().nextDouble() - 0.5);
            setDeltaMovement(away.normalize().scale(SwimHunting.DART));
            hurtMarked = true;
        }
        return hurt;
    }

    /** Its back spikes prick a biter that came at it from above; returns whether they did (a bite from below or the front is clean). */
    public boolean prick(Player biter) {
        if (!spiked || !dev.primordia.core.tidepool.TidePoolLife.spikesPrick(biter.getY() + biter.getBbHeight() / 2, getY() + getBbHeight() / 2)) return false;
        biter.hurt(damageSources().source(net.minecraft.world.damagesource.DamageTypes.THORNS), dev.primordia.core.tidepool.TidePoolLife.WILD_SPIKE);
        return true;
    }

    /** A hit that has passed the Old One's own rules. */
    boolean hurtAsSwimmer(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return super.hurt(source, amount);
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
        return r == MicroSwimmers.Role.HUNTER || r == MicroSwimmers.Role.APEX || r == MicroSwimmers.Role.PARASITE
                || r == MicroSwimmers.Role.SEEKER || r == MicroSwimmers.Role.MOSQUITO || kind() == Kind.LINKWORM;
    }

    /** What this kind eats among the other micro-swimmers. */
    boolean preys(Kind other) {
        return switch (kind()) {
            case HUNTER -> other == Kind.GRAZER;
            case LURKJAW -> other == Kind.GRAZER || other == Kind.HUNTER || other == Kind.SHELLMITE;
            case GULPER -> other != Kind.GULPER && other != Kind.STINGBELL && other != Kind.BLOATFIN && other != Kind.OLD_ONE;
            case KELPCOIL -> other == Kind.GRAZER || other == Kind.HUNTER || other == Kind.SHELLMITE || other == Kind.RINGFIN || other == Kind.SPITFRY;
            case RINGFIN -> other == Kind.GRAZER;
            case DRIFTJAW -> other == Kind.GRAZER || other == Kind.SEEPLING;
            case LINKWORM -> other == Kind.GRAZER || other == Kind.HUNTER || other == Kind.NIPPER || other == Kind.SEEPLING;
            default -> false;
        };
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        // Hunters stop chasing a Spawnling once it has outgrown them.
        if (isChoking() || isStunned() || isFlinching()) return false;
        if (target instanceof Player p && !kind().chases(TidePool.data(p).step(), TidePool.seenStep(p))) {
            setTarget(null);
            return false;
        }
        // A Leechling doesn't bite: it latches on.
        if (kind() == Kind.LEECHLING) return target instanceof ServerPlayer sp && Leeches.latch(this, sp);
        boolean bit = super.doHurtTarget(target);
        // A Nipper bites once and flees for a while, then comes back.
        if (bit && kind() == Kind.NIPPER) {
            lastNipped = target.position();
            nipFleeUntil = tickCount + dev.primordia.core.tidepool.TidePoolLife.NIP_FLEE_TICKS;
            wary(dev.primordia.core.tidepool.TidePoolLife.NIP_FLEE_TICKS);
        }
        return bit;
    }

    // ---- Spore's full roster (brief O, part 2) -----------------------------------------------------------------

    /** Random start in its sleep cycle, and the tick a loud thing woke it until. */
    private int sleepOffset, wokeUntil;

    /** Whether it is dozing (Lurkjaws, by their kind's cycle). */
    public boolean isAsleep() {
        var mind = kind().mind();
        return mind.sleeps() && tickCount >= wokeUntil && mind.asleepAt(tickCount + sleepOffset);
    }

    /** Woken early: it stays awake for a whole awake stretch. */
    public void wake() {
        wokeUntil = tickCount + Math.max(1, kind().mind().awakeTicks());
    }

    /** Puts it to sleep now (tests). */
    public void sleepNow() {
        var mind = kind().mind();
        wokeUntil = 0;
        sleepOffset = mind.awakeTicks() - tickCount % (mind.awakeTicks() + mind.asleepTicks());
    }

    /** A loud thing (a zap, a Popbladder bursting) wakes every sleeper within {@code range} blocks. */
    public static void wakeNear(net.minecraft.world.level.Level level, Vec3 at, double range) {
        for (MicroSwimmer m : level.getEntitiesOfClass(MicroSwimmer.class, new net.minecraft.world.phys.AABB(at, at).inflate(range), MicroSwimmer::isAsleep))
            m.wake();
    }

    /** A Seepling leaks until this tick. */
    private int leakUntil;
    /** A Nipper flees from where it last bit until this tick. */
    private int nipFleeUntil;
    private Vec3 lastNipped;

    /** A swimmer wearing a spark gland zaps a Spawnling it is on: half a heart and a short stun. */
    private void wildZap(ServerPlayer p) {
        zapReady = tickCount + dev.primordia.core.tidepool.TidePoolLife.SPARK_RECHARGE;
        p.hurt(damageSources().mobAttack(this), dev.primordia.core.tidepool.TidePoolLife.WILD_ZAP);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, dev.primordia.core.tidepool.TidePoolLife.WILD_ZAP_STUN, 3));
        if (level() instanceof net.minecraft.server.level.ServerLevel sl)
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, getX(), getY() + getBbHeight() / 2, getZ(), 10, 0.3, 0.2, 0.3, 0.2);
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.COPPER_BULB_TURN_ON, net.minecraft.sounds.SoundSource.HOSTILE, 0.5f, 1.8f);
        wakeNear(level(), position(), 8);
    }

    /** A swimmer wearing an ink sac puffs ink when bitten: Spawnlings close by lose sight for a moment. */
    private void wildInk() {
        inkReady = tickCount + dev.primordia.core.tidepool.TidePoolLife.INK_RECHARGE;
        if (level() instanceof net.minecraft.server.level.ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK, getX(), getY() + getBbHeight() / 2, getZ(), 20, 0.4, 0.3, 0.4, 0.03);
            for (ServerPlayer p : sl.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(dev.primordia.core.tidepool.TidePoolLife.INK_RADIUS + 0.5), TidePool::isSpawnling))
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 40, 0));
        }
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.SQUID_SQUIRT, net.minecraft.sounds.SoundSource.NEUTRAL, 0.5f, 1.6f);
    }

    // The Pebbleshell: knocked, it flies and hurts what it hits.
    private java.util.UUID knockedBy;
    private int flyTicks;
    private final java.util.Set<Integer> hitThisFlight = new java.util.HashSet<>();

    /** A Spawnling swam into or bit the Pebbleshell: it flies off the way it was pushed. */
    public void knock(ServerPlayer by) {
        Vec3 dir = position().subtract(by.position());
        if (dir.lengthSqr() < 1e-6) dir = by.getLookAngle();
        setDeltaMovement(dir.normalize().scale(dev.primordia.core.tidepool.TidePoolLife.PEBBLE_SPEED));
        hurtMarked = true;
        knockedBy = by.getUUID();
        flyTicks = dev.primordia.core.tidepool.TidePoolLife.PEBBLE_FLY_TICKS;
        hitThisFlight.clear();
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.STONE_HIT, net.minecraft.sounds.SoundSource.NEUTRAL, 0.5f, 1.6f);
    }

    public boolean isFlying() {
        return flyTicks > 0;
    }

    private void pebbleTick() {
        if (flyTicks <= 0) {
            for (ServerPlayer p : level().getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(0.05), TidePool::isSpawnling)) {
                knock(p);
                return;
            }
            return;
        }
        flyTicks--;
        ServerPlayer kicker = knockedBy == null ? null : level().getPlayerByUUID(knockedBy) instanceof ServerPlayer sp ? sp : null;
        for (var e : level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, getBoundingBox().inflate(0.05), e -> e != this && e != kicker)) {
            if (!hitThisFlight.add(e.getId())) continue;
            boolean swimmer = e instanceof MicroSwimmer m && !m.isMate() && m.kind() != Kind.PEBBLESHELL;
            boolean player = e instanceof ServerPlayer o && TidePool.isSpawnling(o) && kicker != null
                    && dev.primordia.core.tidepool.TidePoolLife.touchesPlayers(dev.primordia.neoforge.PrimordiaConfig.creaturePvp()) && !dev.primordia.neoforge.team.Teams.allied(kicker, o);
            if (!swimmer && !player) continue;
            WaterPowers.hitAs(kicker, e, dev.primordia.core.tidepool.TidePoolLife.PEBBLE_DAMAGE);
        }
    }

    // The Linkworm: a head and a chain of segments, each following the one before it.
    private java.util.UUID leader;
    private int chainStart;

    /** Spawns a Linkworm: a head and {@code segments} segments trailing behind it. Returns the head first. */
    public static List<MicroSwimmer> spawnLinkworm(ServerLevel level, Vec3 at, int segments) {
        List<MicroSwimmer> out = new java.util.ArrayList<>();
        MicroSwimmer head = create(level, at, Kind.LINKWORM);
        head.chainStart = segments;
        level.addFreshEntity(head);
        out.add(head);
        MicroSwimmer prev = head;
        for (int i = 0; i < segments; i++) {
            MicroSwimmer seg = create(level, at.add(0, 0, -(i + 1) * 0.2), Kind.LINK_SEGMENT);
            seg.leader = prev.getUUID();
            seg.setNoAi(true);
            seg.noPhysics = true;
            level.addFreshEntity(seg);
            out.add(seg);
            prev = seg;
        }
        return out;
    }

    /** The segment following this one, or null if this is the end of the chain. */
    public MicroSwimmer follower() {
        for (MicroSwimmer m : level().getEntitiesOfClass(MicroSwimmer.class, getBoundingBox().inflate(2), m -> m.kind() == Kind.LINK_SEGMENT && getUUID().equals(m.leader)))
            return m;
        return null;
    }

    private void followLeader() {
        var e = level() instanceof ServerLevel sl && leader != null ? sl.getEntity(leader) : null;
        if (!(e instanceof MicroSwimmer lead) || !lead.isAlive()) {
            discard();
            return;
        }
        Vec3 fwd = Vec3.directionFromRotation(0, lead.getYRot());
        double gap = (lead.getBbWidth() + getBbWidth()) * 0.45;
        Vec3 want = lead.position().subtract(fwd.scale(gap));
        Vec3 next = position().add(want.subtract(position()).scale(0.5));
        setDeltaMovement(Vec3.ZERO);
        setPos(next.x, next.y, next.z);
        Vec3 to = lead.position().subtract(position());
        if (to.lengthSqr() > 1e-6) {
            setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            yBodyRot = getYRot();
        }
    }

    /** Each segment bitten off makes the Linkworm faster. */
    private void linkwormSpeed() {
        int left = 0;
        MicroSwimmer m = follower();
        while (m != null && left < 12) {
            left++;
            m = m.follower();
        }
        int lost = Math.max(0, chainStart - left);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(speed(Kind.LINKWORM) * dev.primordia.core.tidepool.TidePoolLife.linkSpeed(lost));
    }

    /** A Popbladder bursts when it dies: a shove, three plant bits, and a noise that wakes sleepers. */
    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        super.die(source);
        if (!level().isClientSide && getTarget() != null) setTarget(null);
        if (kind() == Kind.OLD_ONE && boss != null && !level().isClientSide) boss.beaten();
        if (kind() != Kind.POPBLADDER || !(level() instanceof ServerLevel sl)) return;
        Vec3 c = position().add(0, getBbHeight() / 2, 0);
        for (int i = 0; i < dev.primordia.core.tidepool.TidePoolLife.POP_MORSELS; i++)
            DriftFood.spawn(sl, c.add(getRandom().nextDouble() * 0.4 - 0.2, getRandom().nextDouble() * 0.4 - 0.2, getRandom().nextDouble() * 0.4 - 0.2), false);
        for (var e : sl.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, getBoundingBox().inflate(dev.primordia.core.tidepool.TidePoolLife.POP_PUSH),
                e -> e != this && (e instanceof MicroSwimmer m && !m.isMate() || e instanceof Player p && TidePool.isSpawnling(p)))) {
            Vec3 away = e.position().subtract(position());
            e.setDeltaMovement(away.lengthSqr() < 1e-6 ? new Vec3(0, 0.2, 0) : away.normalize().scale(dev.primordia.core.tidepool.TidePoolLife.POP_PUSH * 0.2));
            e.hurtMarked = true;
        }
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE_POP, c.x, c.y, c.z, 20, 0.3, 0.3, 0.3, 0.05);
        sl.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.PUFFER_FISH_BLOW_OUT, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 1.9f);
        wakeNear(sl, c, 8);
    }

    /**
     * A Ringfin's orbit (TidePoolLife): it circles its quarry, closing a little each lap, then darts straight through
     * for a nip and swims off to circle again. Slow and close while it circles, so a Spawnling that times its bite
     * catches it as it passes.
     */
    static final class OrbitGoal extends Goal {
        private final MicroSwimmer m;
        private double angle, turned;
        private int laps, retreat;
        private boolean darting;

        OrbitGoal(MicroSwimmer m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            var t = m.getTarget();
            return m.kind().role == MicroSwimmers.Role.ORBITER && t != null && t.isAlive() && m.distanceTo(t) < 16;
        }

        @Override
        public void start() {
            var t = m.getTarget();
            angle = t == null ? 0 : Math.atan2(m.getZ() - t.getZ(), m.getX() - t.getX());
            turned = 0;
            laps = 0;
            retreat = 0;
            darting = false;
            m.getNavigation().stop();
        }

        @Override
        public void tick() {
            var t = m.getTarget();
            if (t == null) return;
            Vec3 centre = t.position().add(0, t.getBbHeight() / 2, 0);
            Vec3 want;
            double speed;
            if (retreat > 0) {
                retreat--;
                Vec3 away = m.position().subtract(centre);
                want = m.position().add(away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize().scale(2));
                speed = 0.1;
                if (retreat == 0) start();
            } else if (darting) {
                want = centre;
                speed = 0.2;
                if (m.distanceToSqr(centre) < Math.pow(m.getBbWidth() + t.getBbWidth() / 2 + 0.2, 2)) {
                    m.doHurtTarget(t);
                    darting = false;
                    retreat = dev.primordia.core.tidepool.TidePoolLife.ORBIT_RETREAT_TICKS;
                }
            } else {
                angle += dev.primordia.core.tidepool.TidePoolLife.ORBIT_TURN;
                turned += dev.primordia.core.tidepool.TidePoolLife.ORBIT_TURN;
                if (turned >= Math.PI * 2) {
                    turned -= Math.PI * 2;
                    laps++;
                }
                if (dev.primordia.core.tidepool.TidePoolLife.dartsThrough(laps)) darting = true;
                double r = dev.primordia.core.tidepool.TidePoolLife.orbitRadius(laps);
                want = centre.add(Math.cos(angle) * r, Math.sin(angle * 0.5) * 0.25, Math.sin(angle) * r);
                speed = 0.08;
            }
            Vec3 to = want.subtract(m.position());
            if (to.lengthSqr() > 1e-6) m.setDeltaMovement(to.normalize().scale(Math.min(speed, to.length())));
            m.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            m.yBodyRot = m.getYRot();
            m.getLookControl().setLookAt(t);
        }
    }

    /**
     * A Spitfry keeps 5 to 7 blocks from its quarry and fires a slow spine every few seconds (SwimSpine); it backs off
     * when you close and flees when you are on it.
     */
    static final class ShootGoal extends Goal {
        private final MicroSwimmer m;
        private int lastShot = -10000;

        ShootGoal(MicroSwimmer m) {
            this.m = m;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            var t = m.getTarget();
            return m.kind().role == MicroSwimmers.Role.SHOOTER && t instanceof Player && t.isAlive() && m.distanceTo(t) < 16;
        }

        @Override
        public void tick() {
            var t = m.getTarget();
            if (t == null) return;
            double d = m.distanceTo(t);
            m.getLookControl().setLookAt(t);
            Vec3 away = m.position().subtract(t.position());
            if (away.lengthSqr() < 1e-6) away = new Vec3(1, 0, 0);
            away = away.normalize();
            switch (dev.primordia.core.tidepool.TidePoolLife.keep(d)) {
                case FLEE -> m.getNavigation().moveTo(m.getX() + away.x * 6, m.getY() + away.y * 2, m.getZ() + away.z * 6, 1.4);
                case BACK_OFF -> m.getNavigation().moveTo(m.getX() + away.x * 3, m.getY(), m.getZ() + away.z * 3, 1.0);
                case CLOSE_IN -> m.getNavigation().moveTo(t, 1.0);
                case HOLD -> m.getNavigation().stop();
            }
            if (dev.primordia.core.tidepool.TidePoolLife.shoots(d, m.tickCount - lastShot) && m.hasLineOfSight(t)) {
                lastShot = m.tickCount;
                SwimSpine.fire(m, t);
            }
        }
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

    /** Only a Spawnling's sucker mouth rides one (WaterPowers), and only one at a time. It isn't tagged to throw riders off underwater. */
    @Override
    protected boolean canAddPassenger(net.minecraft.world.entity.Entity passenger) {
        return getPassengers().isEmpty() && passenger instanceof Player;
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
        double reach = tickCount > gone ? MicroSwimmers.GONE_RANGE : 32;
        if (level() instanceof ServerLevel s && s.getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(reach), TidePool::isSpawnling).isEmpty())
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
        OldOne.maybeSend(p, step);
        List<MicroSwimmer> near = level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(24), m -> !m.isMate() && m.kind() != Kind.OLD_ONE);
        // Friends swimming together each keep their own share of life around them.
        // One cap for the stretch of water, not one each: friends swimming together share it plus half
        // (MicroSwimmers.areaCap), so a crowded pool is not a soup.
        int cap = MicroSwimmers.areaCap(MicroSwimmers.maxNearby(step), TidePool.spawnlingsNear(p, 24));
        if (near.size() >= cap) return;
        var rng = p.getRandom();
        var jr = new java.util.Random(rng.nextLong());
        Kind kind = MicroSwimmers.roll(step, jr);
        final Kind rolled = kind;
        if (kind.role == MicroSwimmers.Role.APEX && level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(48), m -> m.kind() == rolled).size() >= MicroSwimmers.MAX_APEX)
            kind = Kind.GRAZER;
        // Calm water for the youngest Spawnling here: one Needlemaw and one Driftjaw at most, the rest Glimmerfry.
        final Kind hunter = kind;
        kind = MicroSwimmers.calmed(kind, youngestNear(p), near.stream().filter(m -> m.kind() == hunter).count());
        // At most two pure hazards around one Spawnling, kept out of the hunters' share.
        if (kind.hazard() && near.stream().filter(m -> m.kind().hazard()).count() >= MicroSwimmers.MAX_HAZARDS) kind = Kind.GRAZER;
        if (kind == Kind.LINKWORM && near.size() + 1 + dev.primordia.core.tidepool.TidePoolLife.LINK_MIN > cap) kind = Kind.GRAZER;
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
            if (kind == Kind.SHELLMITE || kind == Kind.LURKJAW || kind == Kind.PEBBLESHELL) {
                // Bottom dwellers start on the seabed.
                int down = 0;
                while (down < 8 && water(level, b.below())) {
                    b = b.below();
                    down++;
                }
            }
            if (kind == Kind.GULPER && p.position().distanceTo(Vec3.atCenterOf(b)) < MicroSwimmers.SPAWN_MAX) continue;
            if (kind == Kind.LINKWORM) {
                // Head plus segments never pass the cap.
                int segs = dev.primordia.core.tidepool.TidePoolLife.linkSegments(dev.primordia.core.tidepool.TidePoolLife.LINK_MIN
                        + jr.nextInt(dev.primordia.core.tidepool.TidePoolLife.LINK_MAX - dev.primordia.core.tidepool.TidePoolLife.LINK_MIN + 1), cap - near.size() - 1);
                if (segs > 0) spawnLinkworm(level, Vec3.atCenterOf(b), segs);
                return;
            }
            int group = Math.max(1, Math.min(MicroSwimmers.groupSize(kind, jr), cap - near.size()));
            for (int g = 0; g < group; g++) {
                Vec3 at = Vec3.atCenterOf(b).add(rng.nextDouble() * 0.8 - 0.4, rng.nextDouble() * 0.4 - 0.2, rng.nextDouble() * 0.8 - 0.4);
                level.addFreshEntity(create(level, at, kind));
            }
            return;
        }
    }

    /** The lowest growth step of the Spawnlings around this one, itself included. */
    private static int youngestNear(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(24), TidePool::isSpawnling).stream()
                .mapToInt(o -> TidePool.data(o).step()).min().orElse(TidePool.data(p).step());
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
