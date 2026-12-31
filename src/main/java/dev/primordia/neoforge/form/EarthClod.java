package dev.primordia.neoforge.form;

import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.EarthThrow;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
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

    /** The Frostmane Colossus's ice: a parry sends it back. */
    private boolean ice;
    /** Who threw it, once it is on its way back to them. */
    @javax.annotation.Nullable private LivingEntity thrower;

    /** A lump of ice, thrown by {@code by} down on {@code at}. */
    public static void launchIce(LivingEntity by, Vec3 at) {
        EarthClod c = new EarthClod(Primordia.EARTH_CLOD.get(), by.level());
        c.setOwner(by);
        c.ice = true;
        c.setItem(new ItemStack(Items.PACKED_ICE));
        Vec3 dir = at.subtract(by.position()).multiply(1, 0, 1).normalize();
        c.setPos(by.getEyePosition().add(dir.scale(0.2 + by.getBbWidth() * 0.5)));
        c.setDeltaMovement(SpitGlob.lob(c.position(), at));
        by.level().addFreshEntity(c);
    }

    /** The move it was thrown with. */
    public Kind kind() { return ice ? Kind.BOULDER : Kind.EARTH; }

    /** {@code by} parried it: ice goes back to whoever threw it. */
    public void parried(LivingEntity by) {
        if (!ice || thrower != null || !(getOwner() instanceof LivingEntity from)) return;
        thrower = from;
        setOwner(by);
        setPos(by.getEyePosition());
        setDeltaMovement(SpitGlob.lob(position(), thrower.position().add(0, thrower.getBbHeight() * 0.5, 0)));
        hasImpulse = true;
    }

    /** A player's throw (the clawed arm's earth throw) carries its own numbers; a giant's uses its move's. */
    private double thrownDamage = -1;

    /** Thrown by a player with claws, down on {@code at}, for {@code damage} to each body near where it lands. */
    public static void throwBy(LivingEntity by, Vec3 at, double damage) {
        EarthClod c = new EarthClod(Primordia.EARTH_CLOD.get(), by.level());
        c.setOwner(by);
        c.thrownDamage = damage;
        ItemStack ground = new ItemStack(by.getBlockStateOn().getBlock());
        if (ground.getItem() instanceof BlockItem) c.setItem(ground);
        Vec3 look = by.getLookAngle().multiply(1, 0, 1).normalize();
        c.setPos(by.getEyePosition().add(look.scale(0.2 + by.getBbWidth() * 0.5)).add(0, -0.2, 0));
        c.setDeltaMovement(SpitGlob.lob(c.position(), at));
        by.level().addFreshEntity(c);
    }

    /** A player's Boulder ({@link dev.primordia.neoforge.apexmove.FarMoves#shatter}). */
    private boolean move;

    public static void throwMove(LivingEntity by, Vec3 at) {
        EarthClod c = new EarthClod(Primordia.EARTH_CLOD.get(), by.level());
        c.setOwner(by);
        c.move = true;
        c.setItem(new ItemStack(Items.PACKED_ICE));
        c.setPos(by.getEyePosition().add(by.getLookAngle().multiply(1, 0, 1).normalize().scale(0.2 + by.getBbWidth() * 0.5)));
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
        boolean back = thrower != null;
        var block = getItem().getItem() instanceof BlockItem b ? b.getBlock() : Blocks.DIRT;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, block.defaultBlockState()), getX(), getY() + 0.2, getZ(), 40, 0.6, 0.3, 0.6, 0.1);
        level.playSound(null, getX(), getY(), getZ(), PrimordiaSounds.STOMP.get(), SoundSource.HOSTILE, 0.8f, 1.4f);
        if (move) {
            if (getOwner() instanceof net.minecraft.server.level.ServerPlayer p && p.level() == level) dev.primordia.neoforge.apexmove.FarMoves.shatter(p, level, position());
        } else if (getOwner() instanceof LivingEntity by && thrownDamage >= 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(EarthThrow.RADIUS), this::canHitEntity)) {
                if (!e.hurt(damageSources().mobProjectile(this, by), (float) thrownDamage)) continue;
                Vec3 away = e.position().subtract(position());
                e.knockback(EarthThrow.KNOCKBACK, -away.x, -away.z);
                e.push(0, EarthThrow.LIFT, 0);
                e.hurtMarked = true;
            }
        } else if (getOwner() instanceof LivingEntity by) {
            if (back) {
                if (thrower instanceof CreatureEntity boss && boss.isAlive() && boss.getBoundingBox().intersects(getBoundingBox().inflate(BossPhases.EARTH_RADIUS)))
                    boss.brain().kit().ownIce(damageSources().mobProjectile(this, by));
                discard();
                return;
            }
            var shape = MoveRules.shape(kind());
            float damage = (float) (by.getAttributeValue(Attributes.ATTACK_DAMAGE) * shape.damage());
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(BossPhases.EARTH_RADIUS), this::canHitEntity)) {
                boolean hurt = e.hurt(damageSources().mobProjectile(this, by), damage);
                if (thrower != null) return; // parried: it is on its way back
                if (!hurt) continue;
                Vec3 away = e.position().subtract(position());
                e.knockback(shape.knockback(), -away.x, -away.z);
                e.hurtMarked = true;
            }
        }
        discard();
    }
}
