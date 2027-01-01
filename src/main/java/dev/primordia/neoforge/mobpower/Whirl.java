package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.part.MovePower;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.EarthClod;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** Breeze coil: a wind round you that sends shots back to whoever fired them. What a great foe or a machine fired is only flung aside. */
final class Whirl extends MobPowers.Run {
    /** On what was turned, by the game's own notes on an entity. */
    private static final String TURNED = "primordia_turned";
    /** The tick it ends at, later with a better part. */
    private final int ends = MobPower.WHIRL_TELL + (int) Math.round(MobPower.WHIRL_LASTS * MovePower.mobLasts(tier));
    private int caught;

    Whirl(ServerPlayer p) {
        super(p, MobPower.WHIRL);
        ApexPowers.cry(p, SoundEvents.BREEZE_WHIRL, 1, 1);
    }

    @Override
    int lasts() { return ends; }

    private boolean open() { return age >= MobPower.WHIRL_TELL && age < ends; }

    @Override
    boolean tick() {
        if (!open()) return age < MobPower.WHIRL_TELL;
        if (age % ApexFxPayload.EVERY == 0) ApexFxPayload.show(level, ApexFx.SWIRL, Dye.WIND, p.getId(), p.position(), p.getBbWidth() / 2 + 0.9, p.getBbHeight() + 0.3);
        if (age % 4 == 0) level.sendParticles(ParticleTypes.SMALL_GUST, p.getX(), p.getY(0.5), p.getZ(), 2, 1, 0.5, 1, 0);
        for (Projectile x : level.getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(MobPower.WHIRL_ROUND + 6))) catches(x, false);
        return true;
    }

    /** Turns it, if it is one of those that are turned. {@code struck}: it is about to hit them, wherever it came from so quickly. */
    boolean catches(Projectile x, boolean struck) {
        if (!open() || caught >= MobPower.WHIRL_MOST || x.isRemoved() || turned(x) || !counts(x)) return false;
        Vec3 v = x.getDeltaMovement(), to = p.getBoundingBox().getCenter().subtract(x.position());
        if (!struck && (v.lengthSqr() < 0.01 || v.dot(to) <= 0 || MobPower.passes(-to.x, -to.y, -to.z, v.x, v.y, v.z) > MobPower.WHIRL_ROUND)) return false;
        Entity by = x.getOwner();
        if (by == p || by instanceof CreatureEntity c && (c.isOwnedBy(p) || c.isAlliedTo(p))) return false;
        if (by instanceof ServerPlayer o && (!p.canHarmPlayer(o) || Teams.allied(p.server, p.getUUID(), o.getUUID()))) return false;
        if (by instanceof Player && x instanceof ThrownTrident) return false; // it is somebody's own, and would fly home to them
        caught++;
        if (by instanceof LivingEntity l && l.isAlive() && l.level() == level && l.distanceTo(p) <= MobPower.WHIRL_FAR && returns(l)) back(x, l, Math.max(MobPower.WHIRL_SPEED, v.length()));
        else {
            level.sendParticles(ParticleTypes.POOF, x.getX(), x.getY(), x.getZ(), 6, 0.1, 0.1, 0.1, 0.06);
            x.discard();
        }
        level.sendParticles(ParticleTypes.GUST, x.getX(), x.getY(), x.getZ(), 1, 0, 0, 0, 0);
        ApexPowers.cry(p, SoundEvents.BREEZE_DEFLECT, 0.9f, 1.1f);
        return true;
    }

    /** Arrows, spit and shots, fireballs, wind charges, and what is thrown to do harm. */
    private static boolean counts(Projectile x) {
        return x instanceof AbstractArrow || x instanceof LlamaSpit || x instanceof AbstractHurtingProjectile || x instanceof ShulkerBullet || x instanceof Snowball || x instanceof ThrownEgg
                || x instanceof ThrownPotion || x instanceof EarthClod || x instanceof dev.primordia.neoforge.tribe.ThrownSpear;
    }

    /** Whether it goes back to this shooter, and not only aside. */
    private boolean returns(LivingEntity by) { return by instanceof Player || ApexPowers.foe(p, by, false) && !ApexPowers.great(by); }

    private void back(Projectile x, LivingEntity by, double speed) {
        if (x instanceof ShulkerBullet) { // it follows whom it was made for, so another is made for its maker
            var n = new ShulkerBullet(level, p, by, Direction.Axis.Y);
            n.moveTo(x.getX(), x.getY(), x.getZ(), 0, 0);
            mark(n, by);
            level.addFreshEntity(n);
            x.discard();
            return;
        }
        Vec3 to = by.getEyePosition().subtract(x.position());
        double ticks = to.length() / speed;
        to = to.add(0, 0.5 * x.getGravity() * ticks * ticks, 0);
        var pickup = x instanceof AbstractArrow a ? a.pickup : null;
        x.setOwner(p);
        if (pickup != null) ((AbstractArrow) x).pickup = pickup; // nobody earns arrows by it
        x.shoot(to.x, to.y, to.z, (float) speed, 0);
        x.hasImpulse = x.hurtMarked = true;
        mark(x, by);
    }

    private static void mark(Projectile x, LivingEntity by) { x.getPersistentData().putUUID(TURNED, by.getUUID()); }

    static boolean turned(@javax.annotation.Nullable Entity x) { return x != null && !x.level().isClientSide && x.getPersistentData().hasUUID(TURNED); }

    /** What was turned hits the one who shot it, or another foe in its way, and nobody else's own. */
    static boolean mayHit(Projectile x, Entity e) {
        if (e.getUUID().equals(x.getPersistentData().getUUID(TURNED))) return true;
        return x.getOwner() instanceof ServerPlayer p && e instanceof LivingEntity l && ApexPowers.foe(p, l, true);
    }

    /** One that bursts breaks no block, and touches nobody it couldn't hit. */
    static void bursts(ExplosionEvent.Detonate e) {
        if (!(e.getExplosion().getDirectSourceEntity() instanceof Projectile x) || !turned(x)) return;
        e.getAffectedBlocks().clear();
        e.getAffectedEntities().removeIf(t -> !mayHit(x, t));
    }

    @Override
    void end() { ApexPowers.cry(p, SoundEvents.BREEZE_SLIDE, 0.5f, 1.2f); }
}
