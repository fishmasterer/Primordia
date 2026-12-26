package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.ErrandRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Drives a vehicle that keeps a timetable to its place on the way, once a second. It goes round what stops it, and it is
 * put in its place only while nobody can see that (0.39.0 playtest: "ai vehicles keep teleporting rather than actually walking").
 */
public final class RoadDriver {
    /** Further behind its place than this, a vehicle is held up. */
    public static final double BEHIND = 8;
    /** Seconds held up before it is put in its place unseen, and in plain sight: a last resort, for one walled in. */
    public static final int UNSEEN_AFTER = 10, SEEN_AFTER = 300;
    /** How far off a player still notices a vehicle jump. */
    private static final double NOTICES = 128;
    /** It aims this far past its place while it is behind it, so that it keeps rolling. */
    private static final double AHEAD = 10;
    /** Seconds it turns aside from an obstacle at first; longer each time that doesn't get it past, up to the most. */
    private static final int ASIDE = 2, MOST_ASIDE = 8;

    private int held, aside, turn = ASIDE, side = 1;
    private Vec3 was;

    /**
     * One second of driving. {@code place} is where the timetable has it, on the ground, going the way of (dx, dz).
     * Returns whether it is held up behind its place.
     */
    public boolean drive(ServerLevel level, VehicleEntity v, Vec3 place, double dx, double dz) {
        double x = place.x - v.getX(), z = place.z - v.getZ(), far = Math.hypot(x, z);
        boolean behind = far > BEHIND;
        held = behind ? held + 1 : 0;
        if (!behind) turn = ASIDE;
        if (behind && lost(level, v, place, held) && dry(level, place)) {
            v.teleportTo(place.x, place.y, place.z);
            held = aside = 0;
            was = null;
            v.driveAt(null);
            return false;
        }
        if (x * dx + z * dz <= 1 && !behind) { // there, or a little past it: waits for its place to come up
            was = null;
            aside = 0;
            v.driveAt(null);
            return false;
        }
        boolean still = was != null && Math.hypot(v.getX() - was.x, v.getZ() - was.z) < 0.6;
        was = v.position();
        if (aside > 0) aside--;
        else if (still || Errands.blocked(v)) {
            aside = turn;
            turn = Math.min(MOST_ASIDE, turn + 1);
            side = -side;
        }
        Vec3 to = behind ? place : place.add(dx * AHEAD, 0, dz * AHEAD);
        if (aside > 0) {
            double a = Math.toRadians(ErrandRules.ASIDE * side), tx = to.x - v.getX(), tz = to.z - v.getZ();
            to = new Vec3(v.getX() + tx * Math.cos(a) - tz * Math.sin(a), to.y, v.getZ() + tx * Math.sin(a) + tz * Math.cos(a));
        }
        v.driveAt(to);
        return behind;
    }

    /** Whether something held up this many seconds may be put in its place now: nobody sees it go or come, or there is no other way left. */
    public static boolean lost(ServerLevel level, Entity e, Vec3 place, int held) {
        return held >= SEEN_AFTER || held >= UNSEEN_AFTER && !inSight(level, e.position()) && !inSight(level, place);
    }

    /** Whether a player has this spot before their eyes. */
    public static boolean inSight(ServerLevel level, Vec3 at) {
        Vec3 mark = at.add(0, 1.5, 0);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            Vec3 eye = p.getEyePosition(), to = mark.subtract(eye);
            double far = to.length();
            if (far > NOTICES) continue;
            if (far < 6) return true;
            if (to.scale(1 / far).dot(p.getLookAngle()) < 0.25) continue; // behind them, or well off the side of the screen
            if (level.clip(new ClipContext(eye, mark, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    private static boolean dry(ServerLevel level, Vec3 place) {
        return level.getFluidState(BlockPos.containing(place.x, place.y - 1, place.z)).isEmpty();
    }
}
