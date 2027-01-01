package dev.primordia.neoforge.mobpower;

import dev.primordia.core.companion.MobPower;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.apexmove.HelpfulMoves;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;

/** Ender arms: you and whatever you look at trade places. Never into harm, and never what is too great or not yours to move. */
final class Swap extends MobPowers.Run {
    private final Entity e;
    private boolean traded;

    private Swap(ServerPlayer p, Entity e) {
        super(p, MobPower.SWAP);
        this.e = e;
    }

    @Nullable
    static MobPowers.Run start(ServerPlayer p) {
        if (p.isPassenger() || p.isVehicle()) return no(p, "riding");
        if (ApexPowers.fixed(p.level())) return no(p, "not_here", MobPowers.name(MobPower.SWAP));
        Entity e = aimed(p);
        if (e == null) return no(p, "swap_nothing", (int) MobPower.SWAP_REACH);
        String why = against(p, e);
        if (why != null) return no(p, why);
        ApexPowers.show(p.serverLevel(), ApexFx.HAND, Dye.ENDER, e.position(), Math.max(0.5, e.getBbWidth() * 0.75));
        ApexPowers.cry(p, SoundEvents.PORTAL_TRIGGER, 0.35f, 1.9f);
        return new Swap(p, e);
    }

    @Nullable
    private static MobPowers.Run no(ServerPlayer p, String why, Object... args) {
        MobPowers.refuse(p, why, args);
        return null;
    }

    @Override
    boolean afoot() { return true; }

    @Override
    int rests() { return traded ? power.rests : MobPower.SWAP_FIZZLE; }

    @Override
    int lasts() { return MobPower.SWAP_TELL; }

    /** What the crosshair rests on, whether it may be swapped or not, or else the one that may be nearest to it. */
    @Nullable
    private static Entity aimed(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), end = eye.add(look.scale(MobPower.SWAP_REACH));
        double least = Math.cos(Math.toRadians(MobPower.SWAP_NEAR));
        var near = p.level().getEntities(p, p.getBoundingBox().inflate(MobPower.SWAP_REACH), x -> x.isAlive() && !x.isSpectator() && (x instanceof LivingEntity || x instanceof ItemEntity) && near(eye, x) && sees(p, x));
        return near.stream().filter(x -> x.getBoundingBox().inflate(x instanceof ItemEntity ? 0.25 : 0.1).clip(eye, end).isPresent()).min(Comparator.comparingDouble(x -> x.distanceToSqr(eye)))
                .orElseGet(() -> near.stream().filter(x -> off(eye, look, x) >= least && against(p, x) == null).max(Comparator.comparingDouble(x -> off(eye, look, x))).orElse(null));
    }

    private static boolean near(Vec3 eye, Entity x) { return x.getBoundingBox().distanceToSqr(eye) <= MobPower.SWAP_REACH * MobPower.SWAP_REACH; }

    private static double off(Vec3 eye, Vec3 look, Entity x) { return x.getBoundingBox().getCenter().subtract(eye).normalize().dot(look); }

    /** By what stops a body, so not through glass. */
    private static boolean sees(ServerPlayer p, Entity x) {
        Vec3 eye = p.getEyePosition();
        for (double up : new double[]{0.5, 0.85})
            if (p.level().clip(new ClipContext(eye, new Vec3(x.getX(), x.getY(up), x.getZ()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return true;
        return false;
    }

    /** Why they can't trade places now, or null. */
    @Nullable
    private static String against(ServerPlayer p, Entity e) {
        if (!e.isAlive() || e.level() != p.level() || !near(p.getEyePosition(), e) || !sees(p, e)) return "swap_lost";
        if (e.isPassenger() || e.isVehicle()) return "swap_not_that";
        if (e instanceof ItemEntity i) {
            if (i.getTarget() != null && !i.getTarget().equals(p.getUUID())) return "swap_not_that";
        } else if (!(e instanceof CreatureEntity c && c.isOwnedBy(p) && c.isTame())) {
            LivingEntity l = (LivingEntity) e;
            if (ApexPowers.great(l) || ApexPowers.rooted(l)) return "swap_great";
            if (!ApexPowers.foe(p, l, true)) return "swap_not_that";
            if (!ApexPowers.controllable(l)) return "swap_handled";
        }
        for (Entity x : new Entity[]{p, e}) {
            String why = unsafe(x);
            if (why != null) return why;
            if (!HelpfulMoves.may(p, x.blockPosition())) return "swap_land";
        }
        if (!Claims.ownerAt(p.server, p.level().dimension(), p.blockPosition()).equals(Claims.ownerAt(p.server, e.level().dimension(), e.blockPosition()))) return "swap_land";
        if (!fits(p, e.position()) || !fits(e, p.position())) return "swap_no_room";
        return null;
    }

    private static boolean fits(Entity x, Vec3 at) { return x.level().noCollision(x, x.getDimensions(x.getPose()).makeBoundingBox(at).deflate(1e-3)); }

    /** Whether it is no place to send anybody: no ground, liquid, fire near, or a drop near. */
    @Nullable
    private static String unsafe(Entity x) {
        var level = x.level();
        AABB box = x.getBoundingBox();
        if (x.isInLiquid() || !level.getFluidState(x.blockPosition()).isEmpty() || level.noCollision(x, new AABB(box.minX, box.minY - 1, box.minZ, box.maxX, box.minY, box.maxZ))) return "swap_ground";
        BlockPos on = BlockPos.containing(x.getX(), x.getY() + 0.1, x.getZ());
        int n = MobPower.SWAP_CLEAR;
        for (BlockPos b : BlockPos.betweenClosed(on.offset(-n, -n, -n), on.offset(n, n, n))) {
            var s = level.getBlockState(b);
            if (s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE)) return "swap_danger";
        }
        for (int dx = -n; dx <= n; dx++) for (int dz = -n; dz <= n; dz++) {
            BlockPos b = on.offset(dx, 0, dz);
            boolean deep = open(x, b);
            for (int down = 1; down <= MobPower.SWAP_DROP && deep; down++) deep = open(x, b.below(down));
            if (deep) return "swap_danger";
        }
        return null;
    }

    private static boolean open(Entity x, BlockPos b) { return x.level().getBlockState(b).getCollisionShape(x.level(), b).isEmpty() && x.level().getFluidState(b).isEmpty(); }

    @Override
    boolean tick() {
        if (age % 2 == 0) for (Entity x : new Entity[]{p, e}) level.sendParticles(ParticleTypes.PORTAL, x.getX(), x.getY(0.5), x.getZ(), 10, x.getBbWidth() * 0.4, x.getBbHeight() * 0.3, x.getBbWidth() * 0.4, 0.4);
        if (age < MobPower.SWAP_TELL) return true;
        String why = against(p, e);
        if (why != null || e instanceof LivingEntity l && ApexPowers.foe(p, l, true) && !ApexPowers.control(l)) {
            MobPowers.refuse(p, "swap_fizzle");
            ApexPowers.cry(p, SoundEvents.FIRE_EXTINGUISH, 0.4f, 1.6f);
            return false;
        }
        Vec3 mine = p.position(), its = e.position();
        p.teleportTo(its.x, its.y, its.z);
        e.teleportTo(mine.x, mine.y, mine.z);
        for (Entity x : new Entity[]{p, e}) {
            x.setDeltaMovement(Vec3.ZERO);
            x.hurtMarked = true;
            x.fallDistance = 0;
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, x.getX(), x.getY(0.5), x.getZ(), 24, x.getBbWidth() * 0.4, x.getBbHeight() * 0.3, x.getBbWidth() * 0.4, 0.06);
            level.playSound(null, x.getX(), x.getY(), x.getZ(), SoundEvents.ENDERMAN_TELEPORT, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.1f);
        }
        if (e instanceof CreatureEntity c) {
            c.getNavigation().stop();
            if (!c.isOwnedBy(p)) c.daze(MobPower.SWAP_DAZE);
        } else if (e instanceof LivingEntity l) ApexPowers.down(l, MobPower.SWAP_DAZE);
        traded = true;
        return false;
    }
}
