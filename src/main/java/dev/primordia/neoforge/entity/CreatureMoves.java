package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.CreatureTactics;
import dev.primordia.core.companion.CreatureTactics.Move;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.StealthRules;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.form.SpitGlob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Map;

/**
 * Server side: a creature using the moves its parts give it (see {@link CreatureTactics} for when). Spit, Roar,
 * Lunge and Dash reuse the player abilities' numbers from {@link CombatRules}; taking off leaps from a ledge and
 * glides down, steering toward the target or the owner; stealthy creatures fade while they stalk and ambush.
 */
final class CreatureMoves {
    private final CreatureEntity c;
    private final Map<Move, Long> lastUsed = new EnumMap<>(Move.class);
    private long lungeUntil, dodgeUntil, ambushUntil;
    /** The lunge in flight is a wild creature's move: it ends spent. */
    private boolean lungeRecovers;
    private boolean stalking;
    /** The target of the current hunt, whether it has already come out of hiding against it, and when this stalk began. */
    private LivingEntity huntTarget;
    private boolean revealed;
    private long stalkSince;
    /** Where a glide is heading (null when not gliding). */
    private Vec3 glideTo;

    CreatureMoves(CreatureEntity c) { this.c = c; }

    /** Once per server tick, after the passive abilities. */
    void tick() {
        long now = c.level().getGameTime();
        LivingEntity t = c.getTarget();
        if (t != null && (!t.isAlive() || !c.canAttack(t))) t = null;
        if (besideOwner()) return;
        glideTick();
        boolean defends = Sieges.onDuty(c) || Sieges.storms(c); // one who fights in an assault: it neither hides nor bolts, and one with a post keeps to it
        stealthTick(defends ? null : t, now);
        if (lungeUntil > now) { lungeTick(t, now); return; }
        if (lungeRecovers) endLunge();
        if (c.combat().busy()) return; // a move's tell, strike or recovery is running
        if (c.brain().runs()) return; // a boss picks its moves in one place
        if (!dev.primordia.neoforge.util.Ticks.every(c, 5)) return;
        if (t == null) {
            followGlide(now);
            return;
        }
        Move m = CreatureTactics.choose(situation(t), mv -> ready(mv, now) && (!defends || defenderMay(mv)));
        if (m == Move.NONE) return;
        if (CreatureTactics.needsTell(m, c.isTame()) && !c.combat().slotFree(t)) return; // two already on it: wait
        if (m == Move.SPIT) {
            shoot(t);
            return;
        }
        lastUsed.put(CreatureTactics.cooldownGroup(m), now);
        if (CreatureTactics.needsTell(m, c.isTame())) {
            // Tell first, then the move; a lunge reports its own end when it lands, the rest are over at once.
            c.combat().tell(CreatureTactics.kind(m), () -> {
                LivingEntity target = c.getTarget();
                if (target != null && target.isAlive() && c.canAttack(target)) run(m, target, c.level().getGameTime());
                if (m != Move.LUNGE || lungeUntil <= c.level().getGameTime()) c.combat().strikeDone();
            });
        } else {
            run(m, t, now);
        }
    }

    private boolean defenderMay(Move m) {
        return switch (m) {
            case DASH_AWAY, TAKE_OFF -> false;
            case LUNGE -> !Sieges.keepsPost(c);
            default -> true;
        };
    }

    private static Move move(MoveRules.Kind k) {
        return switch (k) {
            case SPIT, QUILL_FAN, ACID_LOB, BEAM, RAIL, STUN_BOLT, STUN_FAN -> Move.SPIT;
            case ROAR -> Move.ROAR;
            case LUNGE -> Move.LUNGE;
            default -> Move.NONE;
        };
    }

    /** Whether a boss could make this one of its shot, roar and lunge at {@code t} now (its distance is checked elsewhere). */
    boolean ready(MoveRules.Kind k, LivingEntity t) {
        if (!c.onGround() || !ready(move(k), c.level().getGameTime())) return false;
        if (Shot.isShot(k) && !c.combat().shotFree(t)) return false;
        if (k != MoveRules.Kind.ROAR) return c.getSensing().hasLineOfSight(t) && (k != MoveRules.Kind.LUNGE || Math.abs(c.getY() - t.getY()) < 2);
        var s = situation(t);
        return s.distance() <= CreatureTactics.ROAR_RANGE && (s.enemies() >= CreatureTactics.ROAR_CROWD || s.health() < CreatureTactics.ROAR_HEALTH);
    }

    /** A boss's roar or lunge at {@code at}: the tell first, then the move. */
    void start(MoveRules.Kind k, LivingEntity at) {
        Move m = move(k);
        lastUsed.put(CreatureTactics.cooldownGroup(m), c.level().getGameTime());
        c.combat().tell(k, at, () -> {
            if (at.isAlive() && c.canAttack(at)) run(m, at, c.level().getGameTime());
            if (m != Move.LUNGE || lungeUntil <= c.level().getGameTime()) c.combat().strikeDone();
        });
    }

    /** A winged boss on a ledge glides down at {@code t}, if it can now. */
    boolean takesOff(LivingEntity t) {
        long now = c.level().getGameTime();
        if (c.rush().flies()) return false; // it flies only to dive
        if (!c.abilities().contains(dev.primordia.core.companion.Abilities.GLIDE)
                || CreatureTactics.choose(situation(t), mv -> mv == Move.TAKE_OFF && ready(mv, now)) != Move.TAKE_OFF) return false;
        lastUsed.put(Move.TAKE_OFF, now);
        takeOff(t.position());
        return true;
    }

    CreatureTactics.Situation situation(LivingEntity t) {
        double d = c.distanceTo(t);
        int enemies = c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(CreatureTactics.ROAR_RANGE),
                e -> e != c && e.isAlive() && isEnemy(e)).size();
        Vec3 dir = t.position().subtract(c.position()).multiply(1, 0, 1);
        return new CreatureTactics.Situation(c.abilities(), c.isTame(), d, c.getSensing().hasLineOfSight(t), c.onGround(),
                c.getHealth() / Math.max(1, c.getMaxHealth()), Math.max(1, enemies), c.getY() - t.getY(), dropAhead(dir));
    }

    private boolean ready(Move m, long now) {
        Long last = lastUsed.get(CreatureTactics.cooldownGroup(m));
        return last == null || now - last >= CreatureTactics.cooldown(m, c.abilities());
    }

    /** Hostile to this creature: its target, anything hunting it or its owner, and (for wild ones) nearby players. */
    boolean isEnemy(LivingEntity e) {
        if (e == c.getTarget()) return true;
        if (e instanceof CreatureEntity other && (other.isFriendlyWith(c) || other == c)) return false;
        if (c.isAlliedTo(e) || e.isAlliedTo(c)) return false;
        if (Sieges.onDuty(c)) return Sieges.defendsAgainst(c, e);
        if (Sieges.storms(c)) return e instanceof CreatureEntity foe && Sieges.defendsAgainst(foe, c);
        LivingEntity owner = c.getOwner();
        if (e instanceof Mob m && (m.getTarget() == c || (owner != null && m.getTarget() == owner))) return true;
        if (c.isTame()) return e instanceof Monster;
        return e instanceof Player p && !p.isCreative() && !p.isSpectator();
    }

    private void run(Move m, LivingEntity t, long now) {
        switch (m) {
            case ROAR -> roar();
            case LUNGE -> lunge(t, now);
            case DASH_IN -> dash(t.position().subtract(c.position()), now);
            case DASH_AWAY -> {
                dash(c.position().subtract(t.position()), now);
                if (!c.isTame()) {
                    // Bolts off, as hurt creatures do in Spore, and gives up the fight for now.
                    Vec3 away = c.position().add(c.position().subtract(t.position()).multiply(1, 0, 1).normalize().scale(12));
                    c.setTarget(null);
                    c.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
                }
            }
            case TAKE_OFF -> takeOff(t.position());
            case SPIT, NONE -> {} // a shot has its own way in (shoot)
        }
    }

    // ---- Shots ---------------------------------------------------------------------------------------------

    /** The recharge of this body's shot is over. */
    boolean shotReady() { return ready(Move.SPIT, c.level().getGameTime()); }

    /**
     * Winds up this body's {@link Shot} at {@code t}, whoever either of them is. False if it has none, isn't ready, is
     * busy, or another creature is winding one up at the same target; the recharge starts with the tell.
     */
    boolean shoot(LivingEntity t) {
        Shot s = Shot.of(c.abilities()).orElse(null);
        if (s == null || !shotReady()) return false;
        if (!c.combat().shoot(s, t, () -> {
            if (t.isAlive() && c.canAttack(t)) loose(s, t, c.shooter().orElse(null));
            c.combat().strikeDone();
        })) return false;
        lastUsed.put(Move.SPIT, c.level().getGameTime());
        return true;
    }

    /** Winds its shot up at {@code t} whatever its wait, or at its next chance if it can't now: it is too far, or another is at it. */
    void shootNow(LivingEntity t) {
        Shot s = Shot.of(c.abilities()).orElse(null);
        if (s == null) return;
        lastUsed.remove(Move.SPIT);
        if (c.distanceTo(t) <= s.range) shoot(t);
    }

    /** No shot for so many ticks, and the one it winds up is lost. */
    void holdFire(int ticks) {
        if (c.combat().shootingAt() != null) c.combat().spoil();
        lastUsed.merge(Move.SPIT, c.level().getGameTime() + ticks - CreatureTactics.cooldown(Move.SPIT, c.abilities()), Math::max);
    }

    /** Its shot at {@code t}, without the tell. */
    void looseForTest(LivingEntity t) { loose(Shot.of(c.abilities()).orElseThrow(), t, c.shooter().orElse(null)); }

    /** An apex's fan of quills, whatever shot its own parts give it. */
    void fan(LivingEntity t) {
        c.combat().tell(MoveRules.Kind.QUILL_FAN, t, () -> {
            if (t.isAlive() && c.canAttack(t)) loose(Shot.QUILLS, t, null);
            c.combat().strikeDone();
        });
    }

    /** {@code made}: the crafted shooter on that part, or null. */
    private void loose(Shot s, LivingEntity t, @org.jetbrains.annotations.Nullable dev.primordia.core.weapon.Weapon made) {
        if (made != null) SpitGlob.launchAt(c, t, s, made, c.getAttributeValue(Attributes.ATTACK_DAMAGE));
        else SpitGlob.launchAt(c, t, s, c.getAttributeValue(Attributes.ATTACK_DAMAGE));
        c.level().playSound(null, c.getX(), c.getEyeY(), c.getZ(), SpitGlob.sound(s), SoundSource.HOSTILE, 1.0f,
                (float) (1.3 - 0.4 * CombatRules.normalised(c.getScale())));
    }

    // ---- Roar ----------------------------------------------------------------------------------------------

    void roar() {
        ServerLevel level = (ServerLevel) c.level();
        dev.primordia.neoforge.civ.rival.GapAsks.roared(c);
        double scale = c.getScale() * c.getAgeScale(), radius = CombatRules.roarRadius(scale);
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.ROAR);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI * 2 / 24;
            level.sendParticles(ParticleTypes.POOF, c.getX() + Math.cos(a), c.getY() + 0.2, c.getZ() + Math.sin(a), 0, Math.cos(a), 0.02, Math.sin(a), 0.4);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(radius), e -> e != c && e.isAlive() && isEnemy(e) && (!dev.primordia.neoforge.voyage.PrizeCrew.close(c) || c.hasLineOfSight(e)))) {
            double d = e.distanceTo(c);
            if (d > radius || e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) continue;
            double takes = e instanceof ServerPlayer braced ? dev.primordia.neoforge.form.Evade.roar(braced, c) : 1;
            if (takes <= 0) continue; // parried
            // Players get a short slow and the push; mobs the full weaken and slow a player's roar gives.
            int ticks = e instanceof Player ? CombatRules.ROAR_EFFECT_TICKS / 2 : CombatRules.ROAR_EFFECT_TICKS;
            if (takes >= 1) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, e instanceof Player ? 0 : 1), c);
            // A boss roars often, and the full weakness would leave most companions' bites doing nothing.
            int weak = c.brain().runs() && e instanceof CreatureEntity pet && pet.ownCompanion() ? 0 : 1;
            if (!(e instanceof Player)) e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, weak), c);
            e.knockback(takes * CombatRules.roarPush(scale, d, radius), c.getX() - e.getX(), c.getZ() - e.getZ());
            e.hurtMarked = true;
            if (e instanceof net.minecraft.world.entity.monster.Creeper cr) cr.setSwellDir(-1);
            if (e instanceof ServerPlayer p) {
                if (c.staggers()) dev.primordia.neoforge.progress.Prompts.hitByBigMove(p, "roar");
                double shake = CombatRules.roarShake(scale, d, radius);
                if (shake > 0) dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(shake));
            }
        }
    }

    // ---- Lunge ---------------------------------------------------------------------------------------------

    private void lunge(LivingEntity t, long now) {
        Vec3 flat = t.position().subtract(c.position()).multiply(1, 0, 1);
        if (flat.lengthSqr() < 1e-4) return;
        flat = flat.normalize();
        if (!c.isTame()) {
            // A wild lunge leaps along its locked aim, so a late sidestep makes it miss.
            double yaw = Math.toRadians(c.combat().lockedYaw());
            flat = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
            lungeRecovers = true;
        }
        double speed = CombatRules.lungeSpeed(c.getScale() * c.getAgeScale());
        c.setDeltaMovement(flat.x * speed, 0.3, flat.z * speed);
        c.hurtMarked = true;
        lungeUntil = now + CombatRules.LUNGE_WINDOW_TICKS;
        c.playSound(PrimordiaSounds.LEAP.get(), 0.9f, 1.1f);
    }

    private void lungeTick(LivingEntity t, long now) {
        if (t == null) { endLunge(); return; }
        double reach = c.getBbWidth() / 2 + t.getBbWidth() / 2 + 0.8;
        if (c.distanceTo(t) > reach) {
            if (c.onGround() && now > lungeUntil - CombatRules.LUNGE_WINDOW_TICKS + 3) {
                // Landed short. A big creature's told lunge that misses a player: they stepped aside.
                if (lungeRecovers && c.staggers() && t instanceof net.minecraft.server.level.ServerPlayer sp)
                    dev.primordia.neoforge.progress.Prompts.dodgedBigMove(sp);
                endLunge();
            }
            return;
        }
        endLunge();
        float damage = (float) (c.getAttributeValue(Attributes.ATTACK_DAMAGE) * CombatRules.LUNGE_DAMAGE);
        c.setDeltaMovement(c.getDeltaMovement().multiply(0.2, 0.5, 0.2));
        if (!t.hurt(Stuns.creatureBlow(c, MoveRules.Kind.LUNGE), damage)) return;
        c.setLastHurtMob(t);
        Vec3 dir = t.position().subtract(c.position()).multiply(1, 0, 1).normalize();
        t.knockback(CombatRules.LUNGE_KNOCKBACK, -dir.x, -dir.z);
        if (c.staggers() && t instanceof net.minecraft.server.level.ServerPlayer sp) dev.primordia.neoforge.progress.Prompts.hitByBigMove(sp, "lunge");
        c.playSound(PrimordiaSounds.HIT_HEAVY.get(), 1.0f, 0.9f);
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.BITE);
        ((ServerLevel) c.level()).sendParticles(Motes.HIT.type(), t.getX(), t.getY(0.6), t.getZ(), 14, 0.3, 0.3, 0.3, 0.3);
    }

    /** The lunge is over, hit or miss: a wild lunger lands spent. */
    private void endLunge() {
        lungeUntil = 0;
        if (lungeRecovers) {
            lungeRecovers = false;
            c.combat().strikeDone();
        }
    }

    boolean isLunging() { return lungeUntil > c.level().getGameTime(); }

    // ---- Dash ----------------------------------------------------------------------------------------------

    private void dash(Vec3 toward, long now) {
        Vec3 dir = toward.multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        double speed = CombatRules.dashSpeed(c.onGround());
        c.setDeltaMovement(dir.x * speed, 0.15, dir.z * speed);
        c.hurtMarked = true;
        c.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, CombatRules.DASH_SPEED_TICKS, 1, false, false));
        dodgeUntil = now + CombatRules.DASH_DODGE_TICKS;
        c.playSound(PrimordiaSounds.SWING.get(), 0.7f, 1.3f);
        ((ServerLevel) c.level()).sendParticles(Motes.CHARGE.type(), c.getX(), c.getY() + 0.1, c.getZ(), 8, 0.25, 0.05, 0.25, 0.02);
    }

    /** A pack creature's answer to a wind-up: the player's own sidestep ({@code dir} is level and one long). */
    void sidestep(dev.primordia.core.companion.EvadeRules.Step step, Vec3 dir, int untouchable) {
        double v = dev.primordia.core.companion.EvadeRules.stepSpeed(step.blocks, step.lift, c.onGround());
        c.getNavigation().stop();
        c.setDeltaMovement(dir.x * v, step.lift, dir.z * v);
        c.hurtMarked = true;
        dodgeUntil = c.level().getGameTime() + untouchable;
        c.playSound(PrimordiaSounds.SWING.get(), 0.7f, 1.3f);
        ((ServerLevel) c.level()).sendParticles(Motes.CHARGE.type(), c.getX(), c.getY() + 0.1, c.getZ(), 8, 0.25, 0.05, 0.25, 0.02);
    }

    /** True for a moment after a dash: hits from mobs and players miss. */
    boolean isDodging() { return c.level().getGameTime() < dodgeUntil; }

    // ---- Take off and glide --------------------------------------------------------------------------------

    /** Open air to glide over within a few blocks along {@code dir}: the ground there is 3 or more blocks lower. */
    boolean dropAhead(Vec3 dir) {
        if (dir.lengthSqr() < 1e-4) return false;
        Vec3 n = dir.normalize();
        int y = c.getBlockY();
        for (double s = 1.5; s <= 4.5; s += 1.5) {
            BlockPos p = BlockPos.containing(c.getX() + n.x * s, c.getY(), c.getZ() + n.z * s);
            if (openBelow(p.getX(), y, p.getZ())) return true;
        }
        return false;
    }

    /**
     * The three blocks under this spot's feet level are open air (no footing, no water). Looks down from the
     * creature rather than reading the heightmap, which counts a roof (a cave ceiling, an overhang) as the ground.
     */
    private boolean openBelow(int x, int y, int z) {
        for (int dy = 1; dy <= 3; dy++) {
            BlockPos q = new BlockPos(x, y - dy, z);
            var state = c.level().getBlockState(q);
            if (!state.getCollisionShape(c.level(), q).isEmpty() || !state.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    void takeOff(Vec3 to) {
        Vec3 dir = to.subtract(c.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        c.getNavigation().stop();
        c.setDeltaMovement(dir.x * 0.5, 0.55, dir.z * 0.5);
        c.hurtMarked = true;
        glideTo = to;
        c.setGliding(true);
        c.playSound(PrimordiaSounds.WING_BEAT.get(), 0.8f, 1.2f);
    }

    /** A pack member with wings leaps off a ledge to reach its owner below instead of walking the long way. */
    private void followGlide(long now) {
        if (!c.isTame() || !(c.getOwner() instanceof Player owner) || owner.level() != c.level() || !ready(Move.TAKE_OFF, now) || PackStalk.reads(c)) return;
        Vec3 dir = owner.position().subtract(c.position()).multiply(1, 0, 1);
        double drop = c.getY() - owner.getY();
        if (dir.length() > 24) return;
        if (CreatureTactics.glideToOwner(c.abilities(), c.onGround(), dir.length(), drop, dropAhead(dir))) {
            lastUsed.put(Move.TAKE_OFF, now);
            takeOff(owner.position());
        }
    }

    /** Spreads its wings in the middle of a leap and comes down at {@code to}. */
    void glideTo(Vec3 to) {
        glideTo = to;
        c.setGliding(true);
    }

    void stopGlide() {
        glideTo = null;
        c.setGliding(false);
    }

    private boolean beside;

    /** A winged companion flies beside its gliding owner, as fast as they do, and glides down to them when they land. True while it does. */
    private boolean besideOwner() {
        boolean may = c.has(dev.primordia.core.companion.Abilities.GLIDE) && c.travelsWithOwner() && c.getTarget() == null && c.holdAt() == null
                && !c.isPassenger() && !c.isVehicle() && !c.isLeashed() && !c.isInWater() && !c.combat().busy();
        ServerPlayer owner = may && c.getOwner() instanceof ServerPlayer p && p.level() == c.level() ? p : null;
        if (owner == null || !dev.primordia.neoforge.form.Wings.isGliding(owner) || c.distanceToSqr(owner) > BESIDE_RANGE * BESIDE_RANGE) {
            if (beside && owner != null && !c.onGround()) glideTo(owner.position());
            else if (beside) stopGlide();
            beside = false;
            return false;
        }
        if (!beside) c.playSound(PrimordiaSounds.WING_BEAT.get(), 0.8f, 1.2f);
        beside = true;
        glideTo = null;
        c.setGliding(true);
        c.getNavigation().stop();
        Vec3 with = dev.primordia.neoforge.form.Wings.moved(owner);
        float yaw = with.horizontalDistanceSqr() > 1e-3 ? (float) Math.toDegrees(Math.atan2(-with.x, with.z)) : owner.getYRot();
        double[] at = dev.primordia.core.companion.WingRules.beside(yaw, c.getId() & 3);
        Vec3 off = owner.position().add(at[0], at[1], at[2]).subtract(c.position()).scale(0.18);
        Vec3 v = with.add(off);
        double most = dev.primordia.core.companion.WingRules.FASTEST * 1.3;
        if (v.lengthSqr() > most * most) v = v.normalize().scale(most);
        if (c.horizontalCollision || c.onGround()) v = new Vec3(v.x, Math.max(v.y, 0.4), v.z); // up off the ground, and over what is in its way
        c.setDeltaMovement(v);
        c.resetFallDistance();
        if (v.horizontalDistanceSqr() > 0.01) {
            c.setYRot((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
            c.yBodyRot = c.getYRot();
        }
        return true;
    }

    /** Further off than this, a companion isn't flying along with its owner. */
    private static final double BESIDE_RANGE = 40;

    private void glideTick() {
        if (glideTo == null) return;
        if ((c.onGround() && c.getDeltaMovement().y <= 0) || c.isInWater() || !c.isAlive()) {
            stopGlide();
            return;
        }
        // Steer like a player gliding: push toward the destination up to glide speed (the fall is capped elsewhere).
        Vec3 v = c.getDeltaMovement();
        Vec3 flat = glideTo.subtract(c.position()).multiply(1, 0, 1);
        if (flat.lengthSqr() > 0.25) {
            flat = flat.normalize();
            double along = v.x * flat.x + v.z * flat.z;
            double push = along < dev.primordia.core.companion.CompanionRules.GLIDE_SPEED ? 0.06 : 0;
            c.setDeltaMovement(v.x * 0.9 + flat.x * (push + 0.04), v.y, v.z * 0.9 + flat.z * (push + 0.04));
            c.setYRot((float) (Math.toDegrees(Math.atan2(-flat.x, flat.z))));
            c.yBodyRot = c.getYRot();
        }
    }

    // ---- Stealth -------------------------------------------------------------------------------------------

    private void stealthTick(LivingEntity t, long now) {
        // A new hunt (or none) starts fresh; within one hunt, stealth is spent once it has shown itself.
        if (t != huntTarget) {
            huntTarget = t;
            revealed = false;
        }
        boolean hurtRecently = c.hurtTime > 0 || (c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 40);
        boolean stalk = t != null && CreatureTactics.stalks(c.abilities(), true, c.distanceTo(t), hurtRecently,
                revealed, stalking ? now - stalkSince : 0);
        if (stalk) {
            if (!stalking) stalkSince = now;
            // It crouches low as it creeps in (onboarding step 4: stealth is seen before it is owned). Against a
            // player it vanishes as before; against other prey it stays in view, crouched and shedding a faint haze,
            // so a player watching a hunt sees the stalk and the ambush.
            c.setShiftKeyDown(true);
            if (t instanceof net.minecraft.world.entity.player.Player) c.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 10, 0, false, false));
            else if (c.tickCount % 10 == 0) ((ServerLevel) c.level()).sendParticles(ParticleTypes.WHITE_ASH, c.getX(), c.getY(0.5), c.getZ(), 4, 0.3, 0.3, 0.3, 0);
        } else {
            if (t != null && (stalking || hurtRecently)) revealed = true;
            if (stalking) {
                // Out of hiding: a rustle and puff as the tell, then the first strike lands as an ambush.
                c.setShiftKeyDown(false);
                c.removeEffect(MobEffects.INVISIBILITY);
                if (t != null && !hurtRecently) ambushUntil = now + CreatureTactics.AMBUSH_WINDOW_TICKS;
                c.playSound(PrimordiaSounds.AMBUSH_RUSTLE.get(), 1.0f, 0.8f);
                ((ServerLevel) c.level()).sendParticles(ParticleTypes.POOF, c.getX(), c.getY(0.5), c.getZ(), 10, 0.3, 0.3, 0.3, 0.02);
            }
        }
        stalking = stalk;
    }

    /** Damage multiplier for a melee strike now: an ambush right after leaving stealth. Uses up the ambush. */
    double ambush() {
        if (c.level().getGameTime() >= ambushUntil) return 1;
        ambushUntil = 0;
        return StealthRules.AMBUSH_MULTIPLIER;
    }
}
