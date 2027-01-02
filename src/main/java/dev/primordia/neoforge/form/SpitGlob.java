package dev.primordia.neoforge.form;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.ShooterStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * What a ranged part looses ({@link Shot}): a venom glob, a quill or a lob of acid. It flies and moves like a llama's
 * spit but hits for the shooter's own damage, less the further it has flown, and never hits the shooter's own side.
 * Spit poisons, slows and knocks flyers down; acid leaves a pool where it lands ({@link AcidPools}). Like any
 * projectile it hits mobs in the air (phantoms, ghasts), presses buttons and lights up target blocks, and it
 * goes on under water, where each block counts as two. Nothing homes: a sidestep dodges it. A player's fly further and faster
 * than a creature's ({@link FireRule}).
 */
public class SpitGlob extends LlamaSpit implements ItemSupplier {
    private float damage = (float) CombatRules.SPIT_MIN_DAMAGE;
    /** What the acid's pool does each time it burns. */
    private float pool;
    private Vec3 from;
    /** How it flies if a player fired it, or null for a creature's. */
    @Nullable private FireRule rule;
    /** How far it flies then: further than its rule says for an aimed shot of somebody who knows how ({@code Talent.LONG_EYE}). */
    private double reach;
    /** Where it goes now that somebody has sent it back, until it has turned. */
    @Nullable private Vec3 back;
    /** Shared by the quills of one fan, so all of them can land on the same body. */
    @Nullable private Set<UUID> volley;
    /** The crafted shooter it came from; null for a shot of the body's own. */
    @Nullable private Weapon made;
    /** A lump has knocked its one troop out. */
    private boolean spent;
    /** In {@link #WEAPON}, for a crafted shooter's: this and its tier. */
    private static final int MADE = 64;

    public SpitGlob(EntityType<? extends SpitGlob> type, Level level) {
        super(type, level);
    }

    private static final net.minecraft.network.syncher.EntityDataAccessor<Byte> WEAPON =
            net.minecraft.network.syncher.SynchedEntityData.defineId(SpitGlob.class, net.minecraft.network.syncher.EntityDataSerializers.BYTE);

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(WEAPON, (byte) Shot.BEAM.ordinal());
    }

    public Shot shot() { return getType() == Primordia.BOLT.get() ? Shot.values()[entityData.get(WEAPON)] : getType() == Primordia.QUILL.get() ? Shot.QUILLS : getType() == Primordia.ACID.get() ? Shot.ACID : Shot.SPIT; }

    /** The tier of the crafted shooter it came from, or 0. Both sides know it. */
    public int madeTier() { return Math.max(0, entityData.get(WEAPON) - MADE); }

    /** The crafted shooter it came from; only the server knows. */
    public java.util.Optional<Weapon> made() { return java.util.Optional.ofNullable(made); }

    /** Whether it knocks out the troop it would have killed: a crafted lump, from close by. */
    public boolean knocksOut() { return made != null && made.design().blade().kind == Piece.Kind.BLUNT && flown() <= ShooterStats.KNOCKS_OUT; }

    /** Uses up its one knock-out; false if it has. */
    public boolean spend() {
        boolean may = !spent;
        spent = true;
        return may;
    }

    /**
     * Looses a crafted shooter's darts at a point: splinters in a fan, one dart, or a lump in an arc onto it.
     *
     * @param each what each does, all told
     * @param rule how they fly for a player, or null for a creature
     * @param times how many times as fast and as far as the rule says
     */
    static void launch(LivingEntity by, Weapon made, Vec3 at, double each, @Nullable FireRule rule, double times) {
        FireRule flies = rule == null ? null : rule.further(times);
        ShooterStats is = made.shooter();
        boolean lump = is.kind() == Piece.Kind.BLUNT;
        Vec3 dir = at.subtract(by.getEyePosition()).normalize(), start = by.getEyePosition().add(0, -0.1, 0).add(dir.scale(0.2 + by.getBbWidth() * 0.5));
        Set<UUID> volley = is.count() > 1 ? new HashSet<>() : null;
        for (int i = 0; i < is.count(); i++) {
            SpitGlob g = new SpitGlob(lump ? Primordia.ACID.get() : Primordia.QUILL.get(), by.level());
            g.setOwner(by);
            g.entityData.set(WEAPON, (byte) (MADE + made.design().bladeTier()));
            g.follows = by instanceof net.minecraft.server.level.ServerPlayer p && PlayerShots.strain(p).heat() > 0;
            g.made = made;
            g.rule = rule;
            g.reach = flies == null ? 0 : flies.reach();
            g.damage = (float) each;
            g.volley = volley;
            g.setPos(start);
            g.from = start;
            if (lump) g.setDeltaMovement(lob(start, at));
            else {
                Vec3 v = dir.yRot((float) Math.toRadians((i - (is.count() - 1) / 2.0) * is.fan()));
                g.shoot(v.x, v.y, v.z, (float) (flies != null ? flies.speed() : Shot.QUILL_SPEED), 0);
            }
            by.level().addFreshEntity(g);
        }
    }

    /** A creature's, at a target: at the pace and with the attack of the part it has the shooter on. */
    public static void launchAt(LivingEntity by, LivingEntity target, Shot part, Weapon made, double attack) {
        ShooterStats is = made.shooter();
        launch(by, made, is.kind() == Piece.Kind.BLUNT ? target.position() : target.position().add(0, target.getBbHeight() * 0.5, 0), Math.max(Shot.MIN_DAMAGE, attack) * is.creature(part), null, 1);
    }

    /** Looses {@code shot} from {@code by}'s mouth or back at a point: a glob or quills straight at it, acid in an arc onto it. */
    public static void launch(LivingEntity by, Shot shot, Vec3 at, double attack) { launch(by, shot, at, attack, null, 1); }

    /** The same, as a player fires it: by {@code rule}, not the creature's numbers, and {@code times} as fast and as far as it says. */
    static void launch(LivingEntity by, Shot shot, Vec3 at, double attack, @Nullable FireRule rule, double times) {
        FireRule flies = rule == null ? null : rule.further(times);
        Vec3 eye = by.getEyePosition(), to = at.subtract(eye);
        Vec3 dir = to.normalize();
        // From just in front of the eyes, so a big head doesn't swallow its own spit.
        double ahead = 0.2 + by.getBbWidth() * 0.5;
        Vec3 start = eye.add(0, -0.1, 0).add(dir.scale(ahead));
        // A longneck spits from up on its neck, unless something is in the way there or the target is under its chin.
        if (by instanceof dev.primordia.neoforge.entity.CreatureEntity c && to.horizontalDistance() > 3) {
            Vec3 head = c.longNeckHead((float) Math.toDegrees(Math.atan2(-to.x, to.z)), false);
            if (head != null && by.level().clip(new net.minecraft.world.level.ClipContext(eye, head, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, by)).getType() == net.minecraft.world.phys.HitResult.Type.MISS
                    && by.level().clip(new net.minecraft.world.level.ClipContext(head, at, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, by)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
                start = head;
                dir = at.subtract(head).normalize();
            }
        }
        Set<UUID> volley = shot.count > 1 ? new HashSet<>() : null;
        for (int i = 0; i < shot.count; i++) {
            SpitGlob g = new SpitGlob(switch (shot) { case SPIT -> Primordia.SPIT.get(); case QUILLS -> Primordia.QUILL.get(); case ACID -> Primordia.ACID.get(); case BEAM, RAIL, STUN, SPARKS -> Primordia.BOLT.get(); }, by.level());
            g.setOwner(by);
            if (shot.fromSpace()) g.entityData.set(WEAPON, (byte) shot.ordinal());
            g.follows = by instanceof net.minecraft.server.level.ServerPlayer p && PlayerShots.strain(p).heat() > 0;
            g.rule = rule;
            g.reach = flies == null ? 0 : flies.reach();
            g.damage = (float) (rule != null ? rule.hit(shot, attack) : shot.hit(attack));
            g.pool = (float) (rule != null ? rule.pool(attack) : Math.max(Shot.MIN_DAMAGE / 2, attack * Shot.POOL_DAMAGE));
            g.volley = volley;
            g.setPos(start);
            g.from = start;
            switch (shot) {
                case SPIT -> g.shoot(dir.x, dir.y, dir.z, (float) (flies != null ? flies.speed() : CombatRules.spitSpeed(by.getScale())), rule != null ? 0 : CombatRules.SPIT_INACCURACY);
                case BEAM, RAIL, STUN, SPARKS -> {
                    Vec3 v = dir.yRot((float) Math.toRadians((i - (shot.count - 1) / 2.0) * Shot.FAN_DEG));
                    g.shoot(v.x, v.y, v.z, (float) (flies != null ? flies.speed() : shot.speed), 0);
                }
                case QUILLS -> {
                    Vec3 v = dir.yRot((float) Math.toRadians((i - (shot.count - 1) / 2.0) * Shot.FAN_DEG));
                    g.shoot(v.x, v.y, v.z, (float) (flies != null ? flies.speed() : Shot.QUILL_SPEED), 0);
                }
                case ACID -> {
                    Vec3 v = lob(start, at);
                    g.setDeltaMovement(v);
                }
            }
            by.level().addFreshEntity(g);
        }
    }

    /** The launch that brings acid down on {@code at}. */
    static Vec3 lob(Vec3 start, Vec3 at) {
        Vec3 to = at.subtract(start);
        double flat = to.horizontalDistance();
        double[] v = Shot.lob(flat, to.y, Shot.lobTicks(flat));
        return flat < 1e-4 ? new Vec3(0, v[1], 0) : new Vec3(to.x / flat * v[0], v[1], to.z / flat * v[0]);
    }

    /** At a target: spit a little high for its drop, acid at its feet. */
    public static void launchAt(LivingEntity by, LivingEntity target, Shot shot, double attack) {
        launch(by, shot, aimAt(by, target, shot), attack);
    }

    static Vec3 aimAt(LivingEntity by, LivingEntity target, Shot shot) {
        if (shot == Shot.ACID) return target.position();
        Vec3 mid = target.position().add(0, target.getBbHeight() * 0.5, 0);
        return shot == Shot.SPIT ? mid.add(0, mid.subtract(by.getEyePosition()).horizontalDistance() * 0.1, 0) : mid;
    }

    public float damage() { return damage; }

    /** A player's, which come too fast to wait for the moment of safety after a hit. */
    public boolean rapid() { return rule != null; }

    private boolean follows;

    /** Not the first of a burst: its shooter's part was already warm. */
    public boolean follows() { return follows; }

    /** Blocks it has gone through water. */
    private double wet;

    /** How far it has flown, blocks: a block of water takes as much out of it as {@link Shot#WATER} of air. */
    public double flown() { return from == null ? 0 : from.distanceTo(position()) + wet * (Shot.WATER - 1); }

    /** Vanilla's spit is gone at the first drop of water; this one flies on, as {@code LlamaSpit} does in the air. */
    private void fly() {
        if (!level().getFluidState(blockPosition()).is(net.minecraft.tags.FluidTags.WATER)) {
            super.tick();
            return;
        }
        baseTick();
        Vec3 v = getDeltaMovement();
        HitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        hitTargetOrDeflectSelf(hit);
        if (isRemoved()) return;
        setPos(position().add(v));
        wet += v.length();
        updateRotation();
        setDeltaMovement(v.scale(0.99));
        applyGravity();
    }

    @Override
    protected double getDefaultGravity() { return getType() == Primordia.BOLT.get() ? 0 : getType() == Primordia.QUILL.get() ? madeTier() > 0 ? 0 : 0.02 : Shot.GRAVITY; }

    @Override
    public ItemStack getItem() {
        return new ItemStack(switch (madeTier()) {
            case 0 -> Items.SLIME_BALL;
            case 1 -> Items.BONE_BLOCK;
            case 2 -> Items.IRON_BLOCK;
            case 3 -> Items.DIAMOND_BLOCK;
            default -> Items.NETHERITE_BLOCK;
        });
    }

    @Override
    public void tick() {
        if (level().isClientSide && from == null) from = position(); // for the flash and the streak
        fly();
        if (level().isClientSide || isRemoved()) return;
        if (back != null) { // only now, for the tick it was met in moves it on the way it came
            setPos(from);
            setDeltaMovement(back);
            back = null;
            updateRotation();
            hasImpulse = hurtMarked = true;
            return;
        }
        if (from == null) from = position();
        if (rule != null) {
            if (tickCount >= FireRule.LIFE_TICKS || shot() != Shot.ACID && flown() > reach) discard();
        } else if (made != null) {
            if (tickCount >= FireRule.LIFE_TICKS || shot() != Shot.ACID && flown() > made.shooter().rule().reach()) discard();
        } else if (tickCount >= Shot.LIFE_TICKS || (shot() == Shot.QUILLS || shot().fromSpace() || wet > 0) && flown() > shot().range + 2) discard();
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && mayHit(getOwner(), e);
    }

    /** As vanilla's, but its seven puffs of spit are only for spit: with a beam held down they hid what you aimed at. */
    @Override
    public void recreateFromPacket(net.minecraft.network.protocol.game.ClientboundAddEntityPacket msg) {
        if (getType() != Primordia.BOLT.get() && getType() != Primordia.QUILL.get()) {
            super.recreateFromPacket(msg);
            return;
        }
        syncPacketPositionCodec(msg.getX(), msg.getY(), msg.getZ());
        moveTo(msg.getX(), msg.getY(), msg.getZ());
        setXRot(msg.getXRot());
        setYRot(msg.getYRot());
        setId(msg.getId());
        setUUID(msg.getUUID());
        Entity by = level().getEntity(msg.getData());
        if (by != null) setOwner(by);
        setDeltaMovement(msg.getXa(), msg.getYa(), msg.getZa());
    }

    /** The sound of a Space part winding up. */
    public static net.minecraft.sounds.SoundEvent charge(Shot s) {
        return switch (s) {
            case RAIL -> PrimordiaSounds.CHARGE_RAIL.get();
            case STUN -> PrimordiaSounds.CHARGE_STUN.get();
            case SPARKS -> PrimordiaSounds.CHARGE_SPARKS.get();
            default -> PrimordiaSounds.CHARGE_BEAM.get();
        };
    }

    /** Where it left from, as this side saw it. */
    public Vec3 startedAt() { return from == null ? position() : from; }

    /** The sound it leaves with. */
    public static net.minecraft.sounds.SoundEvent sound(Shot s) {
        return switch (s) {
            case BEAM -> PrimordiaSounds.SHOT_BEAM.get();
            case RAIL -> PrimordiaSounds.SHOT_RAIL.get();
            case STUN -> PrimordiaSounds.SHOT_STUN.get();
            case SPARKS -> PrimordiaSounds.SHOT_SPARKS.get();
            default -> PrimordiaSounds.SPIT.get();
        };
    }

    /** {@link #mayHit} for other thrown things (a tribe's spears). */
    public static boolean mayHitFor(@Nullable Entity by, Entity e) {
        return mayHit(by, e);
    }

    /** Whether a shot, or the pool it leaves, may touch {@code e}: never its owner's own side. */
    static boolean mayHit(@Nullable Entity by, Entity e) {
        // On a battlefield it is a matter of sides: two armies may well be of one species.
        var foes = by == null ? java.util.Optional.<Boolean>empty() : dev.primordia.neoforge.civ.field.Fields.foes(by, e);
        if (foes.isPresent()) return foes.get();
        if (by instanceof CreatureEntity spitter) {
            // A creature never spits its own pack, team or herd.
            if (e == spitter || spitter.isAlliedTo(e) || e.isAlliedTo(spitter)) return false;
            if (e instanceof CreatureEntity other && (other.isFriendlyWith(spitter)
                    || (!spitter.isTame() && !other.isTame() && other.genomeKey() == spitter.genomeKey()))) return false;
            return !(e instanceof Player p && spitter.isTame() && spitter.isOwnedBy(p));
        }
        if (!(by instanceof Player p)) return true;
        if (e == p) return false;
        // Nobody is shot on land where they couldn't be struck, nor poisoned or slowed there.
        if (p instanceof net.minecraft.server.level.ServerPlayer sp && (dev.primordia.neoforge.claim.Claims.sheltered(sp, e)
                || dev.primordia.neoforge.civ.rival.RivalCityWorld.cityOf(e).isPresent() && !dev.primordia.neoforge.civ.war.Sieges.fightable(sp.server, e, sp))) return false;
        if (e instanceof CreatureEntity c && c.isOwnedBy(p)) return false;
        if (e instanceof TamableAnimal t && t.isOwnedBy(p)) return false;
        return !(e instanceof Player other) || p.canHarmPlayer(other);
    }

    /**
     * How much of a shot reaches what it touches: its damage, its poison and slow, and the pool it leaves or that burns
     * there. 1 is all of it, 0 turns the shot away. Every shot and every pool asks here, and the target answers.
     */
    static float share(Entity target, Shot shot, Vec3 from) {
        return target instanceof CreatureEntity c ? (float) Math.max(0, c.shotShare(shot, from)) : 1;
    }

    /** {@code by} sends it back at whoever shot it, as fast as it came, and it is theirs now ({@code Talent.SEND_IT_BACK}). A lob goes back in an arc. */
    public void sentBack(LivingEntity by, LivingEntity at) {
        from = by.getEyePosition();
        Vec3 to = aimAt(by, at, shot());
        back = getDefaultGravity() > 0 && shot() == Shot.ACID ? lob(from, to) : to.subtract(from).normalize().scale(getDeltaMovement().length());
        volley = null;
        wet = 0;
        tickCount = 0;
        setOwner(by);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        // Not super: vanilla spit always does 1 damage.
        if (!(level() instanceof ServerLevel level) || !(getOwner() instanceof LivingEntity owner)) return;
        Entity target = hit.getEntity();
        net.minecraft.world.damagesource.DamageSource source = damageSources().spit(this, owner);
        if (shot().fromSpace()) source = new dev.primordia.neoforge.entity.Stuns.Weapon(source, shot().stuns);
        float share = share(target, shot(), from == null ? owner.position() : from);
        if (share <= 0) { // turned away: no harm, no poison and no pool
            level.playSound(null, getX(), getY(), getZ(), PrimordiaSounds.SPIT_HIT.get(), SoundSource.PLAYERS, 0.4f, 0.7f);
            discard();
            return;
        }
        pool *= share;
        float power = share * damage * (float) (rule != null ? rule.left(flown()) : shot().left(flown()));
        // The first quill of a fan leaves its target unhurtable for a moment; the rest of that fan still count.
        int spared = target.invulnerableTime;
        boolean again = volley != null && !volley.add(target.getUUID());
        // A player's shots come faster than that moment passes, so each counts in full; inside it they don't push or make
        // the target flinch anew, or rapid fire would hold anything helpless.
        LivingEntity rapid = rule != null && target instanceof LivingEntity l ? l : null;
        float before = rapid == null ? 0 : rapid.lastHurt;
        if (rapid != null) rapid.lastHurt = 0;
        else if (again) target.invulnerableTime = 0;
        boolean hurt = target.hurt(source, power);
        if (back != null) { // it is on its way back
            target.invulnerableTime = spared;
            return;
        }
        if (rapid != null) rapid.lastHurt = spared > 10 ? Math.max(before, rapid.lastHurt) : hurt ? rapid.lastHurt : before;
        if (hurt) {
            net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffects(level, target, source);
            if (target instanceof LivingEntity living && shot() != Shot.SPIT) owner.setLastHurtMob(living);
            else if (target instanceof LivingEntity living) {
                // Poison hurts when its clock passes each 25 ticks: topping it up on every hit would make it hurt far faster.
                var ill = living.getEffect(MobEffects.POISON);
                if (rule == null || ill == null || ill.getDuration() < CombatRules.SPIT_POISON_TICKS - 50) living.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(CombatRules.SPIT_POISON_TICKS * share), 0), owner);
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.round(CombatRules.SPIT_SLOW_TICKS * share), 1), owner);
                if (living instanceof net.minecraft.world.entity.FlyingMob || living instanceof net.minecraft.world.entity.ambient.Bat) {
                    // As in Spore: spit knocks flyers out of the air.
                    var v = living.getDeltaMovement();
                    living.setDeltaMovement(v.x * 0.3, Math.min(v.y, 0) - CombatRules.SPIT_GROUND_FLYER, v.z * 0.3);
                    living.hurtMarked = true;
                }
                owner.setLastHurtMob(living);
            }
        } else if (rapid == null) target.invulnerableTime = spared;
        burst(level, owner, target);
        splash(level);
        discard();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (result.getType() == HitResult.Type.BLOCK && level() instanceof ServerLevel level) {
            if (getOwner() instanceof LivingEntity owner) burst(level, owner, null);
            splash(level);
        }
    }

    /** A lump's splash: everything round where it lands but what it struck takes a share of it. */
    private void burst(ServerLevel level, LivingEntity owner, @Nullable Entity struck) {
        double r = made == null ? 0 : made.shooter().splash();
        if (r <= 0) return;
        level.sendParticles(ParticleTypes.POOF, getX(), getY(), getZ(), 12, r * 0.4, 0.2, r * 0.4, 0.02);
        float power = (float) (damage * ShooterStats.SPLASH * (rule != null ? rule.left(flown()) : shot().left(flown())));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r), e -> e != struck && e != owner && e.isAlive() && !e.isSpectator()
                && mayHit(owner, e) && e.getBoundingBox().distanceToSqr(position()) <= r * r)) {
            float share = share(e, shot(), from == null ? owner.position() : from);
            if (share <= 0) continue;
            int spared = e.invulnerableTime;
            e.invulnerableTime = 0;
            e.hurt(damageSources().spit(this, owner), power * share);
            e.invulnerableTime = spared;
        }
    }

    private void splash(ServerLevel level) {
        Shot s = shot();
        // Particles aren't sent past 32 blocks unless asked: whoever fired sees where a long shot lands.
        if (rule != null && flown() > 28 && getOwner() instanceof net.minecraft.server.level.ServerPlayer p)
            level.sendParticles(p, s.fromSpace() ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.CRIT, true, getX(), getY(), getZ(), 10, 0.15, 0.15, 0.15, 0.1);
        if (s.fromSpace()) {
            level.sendParticles(s == Shot.RAIL ? ParticleTypes.CRIT : ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 8, 0.1, 0.1, 0.1, 0.1);
            return;
        }
        if (s == Shot.QUILLS) {
            level.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 4, 0.1, 0.1, 0.1, 0.05);
            return;
        }
        if (made != null) {
            level.playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 0.7f, 0.7f);
            return;
        }
        if (s == Shot.ACID && getOwner() instanceof LivingEntity by) AcidPools.spill(level, position(), by, pool);
        level.sendParticles(s == Shot.ACID ? ParticleTypes.ITEM_SLIME : ParticleTypes.SPIT, getX(), getY(), getZ(), s == Shot.ACID ? 14 : 6, 0.1, 0.1, 0.1, 0.05);
        level.playSound(null, getX(), getY(), getZ(), PrimordiaSounds.SPIT_HIT.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("damage", damage);
        tag.putFloat("pool", pool);
        if (shot().fromSpace()) tag.putString("weapon", shot().name());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("damage")) damage = tag.getFloat("damage");
        pool = tag.getFloat("pool");
        for (Shot s : Shot.values()) if (s.fromSpace() && s.name().equals(tag.getString("weapon"))) entityData.set(WEAPON, (byte) s.ordinal());
    }
}
