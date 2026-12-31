package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.AirPilot;
import dev.primordia.core.civ.vehicle.AirRules;
import dev.primordia.core.civ.vehicle.CrewOrders;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * A crew at the helm of a vehicle of the air: tells {@link AirPilot} what is under and ahead of it and which skies are shut, and gives it
 * back what to do. In memory only: one that is loaded in the air looks about and flies on.
 */
final class Flier {
    /** Ticks between two looks at the ground ahead and at the way, and at the skies. */
    private static final int GROUND = 5, SKIES = 20;
    /** A leader this high over the ground flies; a crew follows one that does this far, and stays this near. */
    private static final double FLIES = 4, FOLLOWS = 160, BESIDE = 10;

    private final AirPilot.Sight sight = new AirPilot.Sight();
    private List<AirRules.Shut> shut = List.of();
    private double[] lands = new double[2], next = new double[2];
    private double seen, top, goalX = Double.NaN, goalZ;
    private int skies = -SKIES, ground = -GROUND;

    /** Whether a crew steers it that could fly it now: somebody of a town's own under an order, able to drive it. */
    static boolean crewed(VehicleEntity v) {
        return v.flies() != null && v.town() != null && v.crewMode() != CrewOrders.Mode.NONE && !v.knockedOut() && v.driver() instanceof LivingEntity d && !(d instanceof net.minecraft.world.entity.player.Player)
                && d.isAlive() && dev.primordia.core.civ.vehicle.VehicleRules.canDrive(v.design(), dev.primordia.neoforge.form.Movement.drawnHeight(d));
    }

    /**
     * What the crew does this tick, or null where it drives: on the ground, for a place that is near, or with no sky to go up into.
     * On the ground only the climb is meant: until it is off, it is steered as any other.
     *
     * @param turn the most it turns in a tick, degrees
     * @param speed how fast it goes, in blocks a second
     */
    @Nullable AirPilot.Order order(VehicleEntity v, double turn, double speed) {
        ServerLevel level = (ServerLevel) v.level();
        Vec3 to = Errands.flight(v);
        boolean stays = to != null && to.y > 0;
        // An order that is over or gives it nowhere to go brings it down where it is.
        double x = to == null ? v.getX() : to.x, z = to == null ? v.getZ() : to.z;
        if (!v.aloft() && to == null) return null;
        look(level, v, x, z);
        double far = Math.hypot(lands[0] - v.getX(), lands[1] - v.getZ()), high = v.getY() - height(level, v.getX(), v.getZ());
        if (!v.aloft()) {
            boolean covered = high < -1;
            return !covered && AirPilot.leaves(v.flies(), stays ? Math.max(far, AirPilot.worth(v.flies())) : far, level.isThundering(), AirRules.shut(shut, v.getX(), v.getZ()))
                    ? new AirPilot.Order(v.getYRot(), true, 1) : null;
        }
        return AirPilot.fly(new AirPilot.Air(v.flies(), next[0] - v.getX(), next[1] - v.getZ(), far, !stays, v.getYRot(), speed, high, top - v.getY(), v.crewMode() == CrewOrders.Mode.FOLLOW ? BESIDE : 4, turn));
    }

    private void look(ServerLevel level, VehicleEntity v, double x, double z) {
        if (v.tickCount - skies >= SKIES || v.tickCount < skies) {
            skies = v.tickCount;
            shut = Skies.near(level, v.town(), v.getX(), v.getZ());
            v.setShut(shut);
        }
        boolean moved = !(Math.hypot(x - goalX, z - goalZ) <= 1);
        if (!moved && v.tickCount - ground < GROUND && v.tickCount >= ground) {
            top = sight.see(seen);
            return;
        }
        ground = v.tickCount;
        goalX = x;
        goalZ = z;
        lands = AirPilot.outside(shut, x, z);
        next = AirPilot.next(shut, v.getX(), v.getZ(), lands[0], lands[1]);
        double yaw = v.getYRot() * Mth.DEG_TO_RAD, ax = -Math.sin(yaw), az = Math.cos(yaw), half = v.getBbWidth() / 2 * v.size(), highest = -Double.MAX_VALUE;
        // Beyond the place it lands at, the ground is no matter to it.
        double looks = Math.min(AirPilot.looks(v.flies()), Math.hypot(lands[0] - v.getX(), lands[1] - v.getZ()) + 2);
        for (double go = 0; go <= looks; go += 2) for (int side = -1; side <= 1; side++)
            highest = Math.max(highest, height(level, v.getX() + ax * go + az * half * side, v.getZ() + az * go - ax * half * side));
        seen = highest;
        top = sight.see(seen);
    }

    /** The top of what stands there, leaves and water too; as low as can be where nothing is loaded. */
    private static double height(ServerLevel level, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        return level.hasChunk(bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) : level.getMinBuildHeight();
    }

    /** Where a crew that follows somebody flies to: after one who flies, staying in the air by them (y above 0), or to one far ahead on foot; null to stay on the ground. */
    @Nullable static Vec3 after(VehicleEntity v, LivingEntity leader) {
        double far = Math.hypot(leader.getX() - v.getX(), leader.getZ() - v.getZ());
        if (far > FOLLOWS) return null;
        boolean flies = leader.getVehicle() instanceof VehicleEntity on && on.aloft() || leader.isFallFlying()
                || !leader.onGround() && !leader.isPassenger() && !leader.isInWater() && leader.getY() - height((ServerLevel) v.level(), leader.getX(), leader.getZ()) > FLIES;
        return new Vec3(leader.getX(), flies ? 1 : 0, leader.getZ());
    }
}
