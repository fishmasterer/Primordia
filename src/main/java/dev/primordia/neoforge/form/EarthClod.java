package dev.primordia.neoforge.form;

import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The earth a worn-down giant throws at whoever shoots it ({@link BossPhases}). It flies in a high arc to where they
 * stood and hits everyone close to where it lands. Only for show otherwise: no block is taken or left.
 */
public class EarthClod extends ThrowableItemProjectile {
    public EarthClod(EntityType<? extends EarthClod> type, Level level) { super(type, level); }

    /** Thrown by {@code by}, down on {@code at}. */
    public static void launch(LivingEntity by, Vec3 at) {
        EarthClod c = new EarthClod(Primordia.EARTH_CLOD.get(), by.level());
        c.setOwner(by);
        ItemStack ground = new ItemStack(by.getBlockStateOn().getBlock());
        if (ground.getItem() instanceof BlockItem) c.setItem(ground);
        Vec3 dir = at.subtract(by.position()).multiply(1, 0, 1).normalize();
        c.setPos(by.getEyePosition().add(dir.scale(0.2 + by.getBbWidth() * 0.5)));
        c.setDeltaMovement(SpitGlob.lob(c.position(), at));
        by.level().addFreshEntity(c);
    }

    @Override
    protected Item getDefaultItem() { return Items.DIRT; }

    @Override
    protected double getDefaultGravity() { return dev.primordia.core.companion.Shot.GRAVITY; }

    @Override
    protected boolean canHitEntity(Entity e) { return super.canHitEntity(e) && SpitGlob.mayHit(getOwner(), e); }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!(level() instanceof ServerLevel level)) return;
        var block = getItem().getItem() instanceof BlockItem b ? b.getBlock() : Blocks.DIRT;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block.defaultBlockState()), getX(), getY() + 0.2, getZ(), 40, 0.6, 0.3, 0.6, 0.1);
        level.playSound(null, getX(), getY(), getZ(), PrimordiaSounds.STOMP.get(), SoundSource.HOSTILE, 0.8f, 1.4f);
        if (getOwner() instanceof LivingEntity by) {
            var shape = MoveRules.shape(Kind.EARTH);
            float damage = (float) (by.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(BossPhases.EARTH_RADIUS), this::canHitEntity)) {
                if (!e.hurt(damageSources().mobProjectile(this, by), damage)) continue;
                Vec3 away = e.position().subtract(position());
                e.knockback(shape.knockback(), -away.x, -away.z);
                e.hurtMarked = true;
            }
        }
        discard();
    }
}
