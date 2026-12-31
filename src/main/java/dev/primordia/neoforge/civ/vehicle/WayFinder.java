package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.road.CrewGround;
import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.neoforge.civ.road.Grounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/**
 * Where a vehicle heads next on its way to a place: straight there where the ground is open, and else along a way planned round cliffs,
 * walls and water, or for a boat round the land. On a long way it takes the road, as parties on foot do. Whoever is at the helm may ask
 * it, of a town or of a rival: it knows only the vehicle and where that is to go. In memory only.
 */
final class WayFinder {
    /** Ticks between two looks, and before it plans again after it found no way. */
    private static final int LOOKS = 10, AGAIN = 200;
    /** Gates and overhangs this far over a vehicle are no wall to it: so much room it needs, and so far up or down it looks for the floor. */
    private static final int ROOM = 3, STEP = 3;
    /** Under this much over its head it is in a cave or a building, of which the lie of the land says nothing. */
    private static final int UNDER = 3;

    private final double[] next = new double[2];
    private double goalX, goalZ, wasX, wasZ;
    private int looked = -LOOKS, wait;
    @Nullable private WayPlan plan;

    /** The next place to head for on the way to (x, z). */
    double[] next(ServerLevel level, VehicleEntity v, double x, double z) {
        boolean moved = Math.hypot(x - goalX, z - goalZ) > 2;
        if (!moved && v.tickCount - looked < LOOKS && v.tickCount >= looked) return next;
        goalX = x;
        goalZ = z;
        wait -= Math.max(0, v.tickCount - looked);
        looked = v.tickCount;
        look(level, v, x, z);
        wasX = v.getX();
        wasZ = v.getZ();
        return next;
    }

    /** Whether it goes round something now. */
    boolean round() {
        return plan != null;
    }

    private void look(ServerLevel level, VehicleEntity v, double x, double z) {
        boolean sea = v.design().chassis().domain == VehiclePart.Domain.SEA;
        double tx = x, tz = z;
        if (!sea && Math.hypot(x - v.getX(), z - v.getZ()) > Grounds.AHEAD) {
            double[] by = Grounds.next(level.getServer(), v.getX(), v.getZ(), x, z, Grounds.AHEAD);
            tx = by[0];
            tz = by[1];
        }
        set(tx, tz);
        if (!sea && under(level, v)) {
            plan = null;
            return;
        }
        Footing.Ground g = sea ? water(level, v, 1) : ground(level, v);
        if (Footing.walkable(g, v.getX(), v.getZ(), tx, tz)) {
            plan = null;
            return;
        }
        if ((plan == null ? wait <= 0 : plan.ends(v.getX(), v.getZ(), tx, tz)) && Grounds.mayPlan(level)) {
            plan = Grounds.plan(level, g, v.getX(), v.getZ(), tx, tz);
            // By a quay or in a narrow river there is water only right under it.
            if (plan == null && sea) plan = Grounds.plan(level, water(level, v, 0), v.getX(), v.getZ(), tx, tz);
            wait = plan == null ? AGAIN : 0;
        }
        if (plan == null) return;
        if (Math.hypot(v.getX() - wasX, v.getZ() - wasZ) < 0.1) plan.stopped(v.getX(), v.getZ());
        Footing.Spot s = plan.next(g, v.getX(), v.getZ());
        set(s.x() + 0.5, s.z() + 0.5);
    }

    private void set(double x, double z) {
        next[0] = x;
        next[1] = z;
    }

    private static boolean under(ServerLevel level, VehicleEntity v) {
        return v.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, v.getBlockX(), v.getBlockZ()) - UNDER;
    }

    /** The ground for wheels: where a gate or a bridge is over a vehicle's own height, the floor under it. */
    static Footing.Ground ground(ServerLevel level, VehicleEntity v) {
        Footing.Ground top = Grounds.of(level);
        int own = Mth.floor(v.getY() + 0.5);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return CrewGround.land(CrewGround.spanned(new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                int y = top.y(x, z);
                if (y == UNKNOWN || y <= own + STEP) return y;
                int room = 0;
                for (int h = own + STEP + ROOM; h >= own - STEP; h--) {
                    if (level.getBlockState(at.set(x, h, z)).getCollisionShape(level, at).isEmpty()) room++;
                    else if (room >= ROOM) return h + 1;
                    else room = 0;
                }
                return y;
            }

            @Override
            public boolean wet(int x, int z) {
                int y = y(x, z);
                return !level.getFluidState(at.set(x, y - 1, z)).isEmpty() || !level.getFluidState(at.set(x, y, z)).isEmpty();
            }

            @Override
            public int up() {
                return v.climbsHere();
            }

            @Override
            public boolean bank(int x, int z) {
                return Climbing.bank(level, at.set(x, y(x, z) - 1, z), level.getBlockState(at));
            }
        }, (int) v.spans(0)), v.isInWater());
    }

    /** The water a boat is on: as high as where it floats, with room over it. */
    static Footing.Ground water(ServerLevel level, VehicleEntity v, int reach) {
        int own = Mth.floor(v.getY());
        while (own < v.getY() + 2 && level.getFluidState(BlockPos.containing(v.getX(), own + 1, v.getZ())).is(FluidTags.WATER)) own++;
        int top = own;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return CrewGround.sea(new CrewGround.Level() {
            @Override
            public boolean known(int x, int z) {
                return Grounds.there(level, x, z);
            }

            @Override
            public boolean floats(int x, int z) {
                if (!level.getFluidState(at.set(x, top, z)).is(FluidTags.WATER)) return false;
                for (int h = 0; h < ROOM; h++) if (!level.getBlockState(at.set(x, top + h, z)).getCollisionShape(level, at).isEmpty()) return false;
                return true;
            }
        }, reach);
    }

    /** Whether the ground falls away just ahead of a vehicle, further than it could climb back. */
    static boolean drops(ServerLevel level, VehicleEntity v, double x, double z) {
        if (!v.onGround() || under(level, v)) return false;
        int cx = Mth.floor(x), cz = Mth.floor(z);
        return Grounds.there(level, cx, cz) && CrewGround.spanned(Grounds.of(level), (int) v.spans(0)).y(cx, cz) < v.getY() - STEP;
    }
}
