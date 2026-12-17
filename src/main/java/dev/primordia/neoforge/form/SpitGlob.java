package dev.primordia.neoforge.form;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The glob a creature spits with the Spit key. It flies and looks like a llama's spit (and draws with its renderer),
 * but hits for the spitter's own damage, poisons and slows what it hits, knocks flyers down and never hits the
 * spitter's pack or pets. Like any
 * projectile it hits mobs in the air (phantoms, ghasts), presses buttons and lights up target blocks, and it
 * splashes out in water.
 */
public class SpitGlob extends LlamaSpit {
    private float damage = (float) CombatRules.SPIT_MIN_DAMAGE;

    public SpitGlob(EntityType<? extends SpitGlob> type, Level level) {
        super(type, level);
    }

    /** A glob leaving {@code spitter}'s mouth, aimed where they look. */
    public static SpitGlob launch(ServerPlayer spitter, float damage, double speed) {
        SpitGlob g = new SpitGlob(Primordia.SPIT.get(), spitter.level());
        g.setOwner(spitter);
        g.damage = damage;
        var look = spitter.getLookAngle();
        // From just in front of the eyes, so a big head doesn't swallow its own spit.
        double ahead = 0.2 + spitter.getBbWidth() * 0.5;
        g.setPos(spitter.getX() + look.x * ahead, spitter.getEyeY() - 0.1 + look.y * ahead, spitter.getZ() + look.z * ahead);
        g.shoot(look.x, look.y, look.z, (float) speed, CombatRules.SPIT_INACCURACY);
        spitter.level().addFreshEntity(g);
        return g;
    }

    /**
     * A glob from a creature's mouth at a target, aimed like a llama's spit (a little high, for the drop). It homes
     * no more than a player's: a sidestep still dodges it.
     */
    public static SpitGlob launchAt(net.minecraft.world.entity.LivingEntity spitter, net.minecraft.world.entity.LivingEntity target, float damage, double speed) {
        SpitGlob g = new SpitGlob(Primordia.SPIT.get(), spitter.level());
        g.setOwner(spitter);
        g.damage = damage;
        var to = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(spitter.getEyePosition());
        var dir = to.normalize();
        double ahead = 0.2 + spitter.getBbWidth() * 0.5;
        g.setPos(spitter.getX() + dir.x * ahead, spitter.getEyeY() - 0.1 + dir.y * ahead, spitter.getZ() + dir.z * ahead);
        double flat = Math.sqrt(to.x * to.x + to.z * to.z);
        g.shoot(to.x, to.y + flat * 0.1, to.z, (float) speed, CombatRules.SPIT_INACCURACY);
        spitter.level().addFreshEntity(g);
        return g;
    }

    public float damage() { return damage; }

    @Override
    protected boolean canHitEntity(Entity e) {
        if (!super.canHitEntity(e)) return false;
        if (getOwner() instanceof CreatureEntity spitter) {
            // A creature never spits its own pack, team or herd.
            if (e == spitter || spitter.isAlliedTo(e) || e.isAlliedTo(spitter)) return false;
            if (e instanceof CreatureEntity other && (other.isFriendlyWith(spitter)
                    || (!spitter.isTame() && !other.isTame() && other.genomeKey() == spitter.genomeKey()))) return false;
            return !(e instanceof Player p && spitter.isTame() && spitter.isOwnedBy(p));
        }
        if (!(getOwner() instanceof Player p)) return true;
        if (e instanceof CreatureEntity c && c.isOwnedBy(p)) return false;
        if (e instanceof TamableAnimal t && t.isOwnedBy(p)) return false;
        return !(e instanceof Player other) || p.canHarmPlayer(other);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        // Not super: vanilla spit always does 1 damage.
        if (!(level() instanceof ServerLevel level) || !(getOwner() instanceof LivingEntity owner)) return;
        Entity target = hit.getEntity();
        var source = damageSources().spit(this, owner);
        if (target.hurt(source, damage)) {
            net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffects(level, target, source);
            if (target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.POISON, CombatRules.SPIT_POISON_TICKS, 0), owner);
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, CombatRules.SPIT_SLOW_TICKS, 1), owner);
                if (living instanceof net.minecraft.world.entity.FlyingMob || living instanceof net.minecraft.world.entity.ambient.Bat) {
                    // As in Spore: spit knocks flyers out of the air.
                    var v = living.getDeltaMovement();
                    living.setDeltaMovement(v.x * 0.3, Math.min(v.y, 0) - CombatRules.SPIT_GROUND_FLYER, v.z * 0.3);
                    living.hurtMarked = true;
                }
                owner.setLastHurtMob(living);
            }
        }
        splash(level);
        discard();
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (result.getType() == HitResult.Type.BLOCK && level() instanceof ServerLevel level) splash(level);
    }

    private void splash(ServerLevel level) {
        level.sendParticles(ParticleTypes.SPIT, getX(), getY(), getZ(), 6, 0.1, 0.1, 0.1, 0.05);
        level.playSound(null, getX(), getY(), getZ(), PrimordiaSounds.SPIT_HIT.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("damage", damage);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("damage")) damage = tag.getFloat("damage");
    }
}
