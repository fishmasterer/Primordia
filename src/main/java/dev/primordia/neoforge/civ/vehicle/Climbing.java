package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.Terrain;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.civ.war.SiegeGround;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * A vehicle up a bank higher than a step, as high as it is built for ({@link Terrain}), and through the leaves of wild trees. It goes up the
 * bank bit by bit and never jumps. It climbs wild ground only: what is built stops it, and so does the land of others and a siege's. Whoever
 * moves the vehicle works this out, the driver's own game or for a crew the server; whose land it is only the server knows, and says.
 */
final class Climbing {
    /** Ground that wheels climb. */
    private static final TagKey<Block> BANKS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "wheels_climb"));
    /** How far ahead it feels for a bank, and ticks between two times its driver is told that a wall is no bank. */
    private static final double AHEAD = 0.3;
    private static final int TELLS = 60;

    /** How high it was when it last stood on something. */
    private double from = Double.NaN;
    private boolean rising;
    private int told = -TELLS;

    /** How fast it goes up now, in blocks a tick; 0 holds it at the top until it is over the edge, and null leaves it to fall or stand. */
    @Nullable
    Double rise(VehicleEntity v, Vec3 way, boolean goes, int climbs, boolean wild, boolean heavy) {
        if (v.onGround()) from = v.getY();
        if (!goes || v.isInWater() || v.railed() || Double.isNaN(from) || climbs <= Terrain.STEP) return stop();
        AABB ahead = v.getBoundingBox().deflate(1e-3).move(way.scale(AHEAD));
        double y = v.getY(), top = Double.NEGATIVE_INFINITY;
        BlockPos built = null;
        CollisionContext who = CollisionContext.of(v);
        for (BlockPos at : BlockPos.betweenClosed(Mth.floor(ahead.minX), Mth.floor(y), Mth.floor(ahead.minZ), Mth.floor(ahead.maxX), Mth.floor(from + climbs), Mth.floor(ahead.maxZ))) {
            BlockState b = v.level().getBlockState(at);
            if (b.isAir()) continue;
            VoxelShape shape = b.getCollisionShape(v.level(), at, who);
            if (shape.isEmpty() || shape.toAabbs().stream().noneMatch(s -> s.move(at).intersects(ahead))) continue;
            double high = at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            top = Math.max(top, high);
            if (high > from + Terrain.STEP + 0.01 && !bank(v.level(), at, b)) built = at.immutable();
        }
        if (top <= y + 1e-3) { // nothing before it: it holds its height until it is over the edge
            boolean over = !v.level().noCollision(v, v.getBoundingBox().move(0, -0.2, 0));
            boolean edge = !v.level().noCollision(v, ahead.move(0, -0.2, 0));
            return rising && edge && !over ? Double.valueOf(0) : stop();
        }
        if (!rising && top <= from + Terrain.STEP + 0.01) return stop(); // a step
        // It has to fit up there, and nothing higher may be in the way.
        if (top > from + climbs + 0.01 || !v.level().noCollision(v, ahead.move(0, top - y + 2e-3, 0))) return stop();
        if (built != null || !wild) {
            if (v.horizontalCollision) tell(v, built != null ? built : BlockPos.containing(ahead.getCenter().x + way.x * v.getBbWidth() / 2, y + 1, ahead.getCenter().z + way.z * v.getBbWidth() / 2), built != null);
            return stop();
        }
        rising = true;
        return Math.min(heavy ? Terrain.RISE_HEAVY : Terrain.RISE, top - y + 2e-3);
    }

    @Nullable
    private Double stop() {
        rising = false;
        return null;
    }

    /** Whether this is another planet, whose ground is of more kinds of blocks and whose trees nobody grew. */
    static boolean planet(Level level) {
        return dev.primordia.core.galaxy.PlanetId.ofDimension(level.dimension().location().toString()).isPresent();
    }

    /** Ground, and none that somebody laid: terracotta is ground only in the badlands and on planets. */
    static boolean bank(Level level, BlockPos at, BlockState b) {
        return b.is(BANKS) || dev.primordia.neoforge.voyage.Sculpting.ground(b) && planet(level) || b.is(BlockTags.TERRACOTTA) && level.getBiome(at).is(BiomeTags.IS_BADLANDS);
    }

    /** The wheels scrape at the wall and the driver reads why: or it would look like a fault that it goes up a bank as high. */
    private void tell(VehicleEntity v, BlockPos at, boolean built) {
        if (!v.level().isClientSide || !(v.getControllingPassenger() instanceof Player p) || v.tickCount - told < TELLS && v.tickCount >= told) return;
        told = v.tickCount;
        BlockState b = v.level().getBlockState(at);
        p.displayClientMessage(Notify.text(built ? "civ.vehicle_entity.wall" : "civ.vehicle_entity.others_land"), true);
        if (b.isAir()) return;
        var sound = b.getSoundType(v.level(), at, v);
        v.level().playLocalSound(at, sound.getHitSound(), SoundSource.BLOCKS, 0.9f, 0.6f, false);
        for (int i = 0; i < 24; i++)
            v.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, b), Mth.lerp(0.9, v.getX(), at.getX() + v.getRandom().nextDouble()), at.getY() + v.getRandom().nextDouble(),
                    Mth.lerp(0.9, v.getZ(), at.getZ() + v.getRandom().nextDouble()), 0, 0.1, 0);
    }

    /** Server: whether the ground here and just ahead is anyone's to climb: not on the land of others than its keeper, nor on a siege's. */
    static boolean wild(ServerLevel level, VehicleEntity v) {
        Vec3 way = Vec3.directionFromRotation(0, v.getYRot()).scale(v.getBbWidth() / 2 + 2);
        for (int side = -1; side <= 1; side++) {
            BlockPos at = BlockPos.containing(v.getX() + way.x * side, v.getY(), v.getZ() + way.z * side);
            boolean own = v.keeper() != null ? Owners.free(level.getServer(), v.keeper(), GlobalPos.of(level.dimension(), at)) : Claims.ownerAt(level.getServer(), level.dimension(), at).isEmpty();
            if (!own || SiegeGround.locked(level, at)) return false;
        }
        return true;
    }

    // ---- gaps -------------------------------------------------------------------------------------------------

    /**
     * Whether a gap is under it that it rolls over: there is ground at its height behind it and before it, no further apart than it reaches.
     *
     * @param way   which way it faces
     * @param reach how wide a gap it gets over as fast as it goes now, in blocks
     */
    boolean bridges(VehicleEntity v, Vec3 way, double reach) {
        if (v.isInWater() || v.railed()) return false;
        AABB box = v.getBoundingBox().deflate(0.02, 0, 0.02);
        if (!v.level().noCollision(v, box.expandTowards(0, -0.1, 0))) {
            held = v.getY();
            return false;
        }
        if (Double.isNaN(held) || Math.abs(v.getY() - held) > 0.3) return false;
        double left = reach - box.getXsize(), back = -1;
        for (double d = 0; d <= left + 0.25; d += 0.25) if (!v.level().noCollision(v, box.move(way.scale(-d)).expandTowards(0, -0.4, 0))) {
            back = d;
            break;
        }
        if (back < 0) return false;
        for (double d = 0; back + d <= left + 0.25; d += 0.25) if (!v.level().noCollision(v, box.move(way.scale(d)).expandTowards(0, -1.1, 0))) return true;
        return false;
    }

    /** How high it was when something was last under it. */
    private double held = Double.NaN;

    // ---- leaves -----------------------------------------------------------------------------------------------

    /**
     * Whether a vehicle on land drives through this: the leaves of a wild tree. Those that somebody placed are a hedge, and stop it.
     *
     * @param all whether placed leaves count as wild too: on a planet its own trees have them, so there a hedge is one only on the land of others
     */
    static boolean parts(BlockState b, boolean all) {
        return b.getBlock() instanceof LeavesBlock && (all || !b.getValue(LeavesBlock.PERSISTENT));
    }

    /** The wild leaves it is in, or null. */
    @Nullable
    static BlockState leaves(VehicleEntity v) {
        AABB in = v.getBoundingBox().deflate(0.05);
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(in.minX, in.minY, in.minZ), BlockPos.containing(in.maxX, in.maxY, in.maxZ))) {
            BlockState b = v.level().getBlockState(at);
            if (v.parts(b)) return b;
        }
        return null;
    }

    /** Client: they rustle and some come down as it goes through. */
    static void rustle(VehicleEntity v, BlockState b) {
        AABB in = v.getBoundingBox();
        var r = v.getRandom();
        for (int i = 0; i < 3; i++)
            v.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, b), Mth.lerp(r.nextDouble(), in.minX, in.maxX), Mth.lerp(0.5 + r.nextDouble() * 0.6, in.minY, in.maxY), Mth.lerp(r.nextDouble(), in.minZ, in.maxZ), 0, 0, 0);
        if (v.tickCount % 6 == 0) v.level().playLocalSound(v.getX(), v.getY() + 1, v.getZ(), SoundEvents.AZALEA_LEAVES_STEP, SoundSource.BLOCKS, 0.7f, 0.8f + r.nextFloat() * 0.3f, false);
    }
}
