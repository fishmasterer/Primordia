package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One rod of a {@link RodRing} on its way: straight, for a moment, and gone with the first foe or block it meets. It isn't a projectile of the game's, so nothing turns it back or hears it. */
public class ThrownRod extends Entity {
    private ServerPlayer by;
    private MobPowers.Done done;

    public ThrownRod(EntityType<? extends ThrownRod> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    ThrownRod(ServerPlayer by, Vec3 from, Vec3 way, MobPowers.Done done) {
        this(Primordia.THROWN_ROD.get(), by.level());
        this.by = by;
        this.done = done;
        setPos(from);
        setDeltaMovement(way.scale(MobPower.ROD_SPEED));
        setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        setXRot((float) -Math.toDegrees(Math.asin(way.y)));
        yRotO = getYRot();
        xRotO = getXRot();
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = position(), to = from.add(getDeltaMovement());
        if (!(level() instanceof ServerLevel level)) {
            setPos(to);
            return;
        }
        if (by == null || by.hasDisconnected() || by.level() != level || tickCount > MobPower.ROD_TICKS) {
            discard();
            return;
        }
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? to : wall.getLocation();
        LivingEntity first = null;
        double near = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(end.subtract(from)).inflate(0.5), e -> ApexPowers.foe(by, e, true))) {
            var body = e.getBoundingBox().inflate(0.25);
            double d = body.contains(from) ? 0 : body.clip(from, end).map(from::distanceToSqr).orElse(Double.MAX_VALUE);
            if (d < near) {
                near = d;
                first = e;
            }
        }
        if (first != null) MobPowers.hit(by, first, MobPower.ROD, done);
        if (first != null || wall.getType() != HitResult.Type.MISS) {
            ApexPowers.show(level, ApexFx.SPARKS, Dye.FIRE, end, 0.5);
            discard();
        } else setPos(to);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) { return false; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
