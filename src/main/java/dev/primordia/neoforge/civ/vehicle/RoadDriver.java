package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.vehicle.Detour;
import dev.primordia.neoforge.civ.road.Grounds;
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
 * Where the straight way is over a drop, a wall or water it plans a way round over the ground ({@link WayPlan}, as parties on foot do), and
 * waits rather than drive into it. One that has fallen into a ravine or under a roof all the same is put back up on firm ground before
 * long, seen or not (0.43.0 playtest: "this dude stuck in a ditch").
 */
public final class RoadDriver {
    /** Further behind its place than this, a vehicle is held up. */
    public static final double BEHIND = 8;
    /** Seconds held up before it is put in its place unseen, and in plain sight: a last resort, for one walled in. */
    public static final int UNSEEN_AFTER = 10, SEEN_AFTER = 300;
    /** Seconds one that has fallen in somewhere is held up before it is put back up, whoever looks on. */
    public static final int SUNK_AFTER = 15;
    /** This far under the open sky's floor it is under a roof: in a cave, or under the lip of a ravine. */
    private static final int UNDER = 3;
    /** Seconds before it plans again, after it found no way. */
    private static final int AGAIN = 10;
    /** How far from its place it may be put, when that is no firm ground. */
    private static final int ASIDE = 32;
    /** How far off a player still notices a vehicle jump. */
    private static final double NOTICES = 128;
    /** It aims this far past its place while it is behind it, so that it keeps rolling. */
    private static final double AHEAD = 10;

    private int held;
    private final Detour round = new Detour();
    private Vec3 was;
    @javax.annotation.Nullable
    private WayPlan plan;
    private int unplanned;

    /**
     * One second of driving. {@code place} is where the timetable has it, on the ground, going the way of (dx, dz).
     * Returns whether it is held up behind its place.
     */
    public boolean drive(ServerLevel level, VehicleEntity v, Vec3 place, double dx, double dz) {
        double x = place.x - v.getX(), z = place.z - v.getZ(), far = Math.hypot(x, z);
        boolean behind = far > BEHIND;
        held = behind ? held + 1 : 0;
        Footing.Ground g = Grounds.of(level);
        if (behind && (lost(level, v, place, held) || held >= SUNK_AFTER && sunk(level, v))) {
            Vec3 up = firm(level, g, place, dx, dz);
            if (up == null && sunk(level, v)) up = firm(level, g, v.position(), dx, dz); // its place is no better: out where it is, at least
            if (up != null) {
                v.teleportTo(up.x, up.y, up.z);
                held = 0;
                round.reset();
                was = null;
                plan = null;
                v.driveAt(null);
                return false;
            }
        }
        if (x * dx + z * dz <= 1 && !behind) { // there, or a little past it: waits for its place to come up
            was = null;
            round.reset();
            v.driveAt(null);
            return false;
        }
        boolean still = was != null && Math.hypot(v.getX() - was.x, v.getZ() - was.z) < 0.6;
        was = v.position();
        double aside = round.turn(still || Errands.blocked(v), 1);
        Vec3 to = behind ? place : place.add(dx * AHEAD, 0, dz * AHEAD);
        // Round a drop, a wall or water rather than into it.
        if (Footing.walkable(g, v.getX(), v.getZ(), to.x, to.z)) plan = null;
        else {
            if ((plan == null ? unplanned-- <= 0 : plan.ends(v.getX(), v.getZ(), to.x, to.z)) && Grounds.mayPlan(level)) {
                plan = Grounds.plan(level, v.getX(), v.getZ(), to.x, to.z);
                unplanned = plan == null ? AGAIN : 0;
            }
            Footing.Spot next = plan == null ? null : plan.next(g, v.getX(), v.getZ());
            if (next == null || g.wet(next.x(), next.z())) { // no way known, or only through water: it waits where it is
                v.driveAt(null);
                return behind;
            }
            to = new Vec3(next.x() + 0.5, Grounds.top(level, next).getY(), next.z() + 0.5);
        }
        if (aside != 0) {
            double a = Math.toRadians(aside), tx = to.x - v.getX(), tz = to.z - v.getZ();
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

    /** Whether it has fallen in somewhere it won't drive out of: a hole, under a roof, or water. */
    public static boolean sunk(ServerLevel level, Entity v) {
        return v.isInWater() || Grounds.hole(level, v.getX(), v.getZ())
                || v.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, v.getBlockX(), v.getBlockZ()) - UNDER;
    }

    /** Firm ground at a place or near it, further along the way first: where a vehicle may be put down. Null if there is none loaded. */
    @javax.annotation.Nullable
    public static Vec3 firm(ServerLevel level, Footing.Ground g, Vec3 place, double dx, double dz) {
        Footing.Spot here = new Footing.Spot((int) Math.floor(place.x), (int) Math.floor(place.z));
        Footing.Spot s = Footing.firm(g, here.x(), here.z()) ? here
                : Footing.along(g, place.x, place.z, place.x + dx * ASIDE, place.z + dz * ASIDE, 2, ASIDE).or(() -> Footing.near(g, place.x, place.z, ASIDE)).orElse(null);
        if (s == null || !level.isPositionEntityTicking(new BlockPos(s.x(), 0, s.z()))) return null;
        return Vec3.atBottomCenterOf(Grounds.top(level, s));
    }
}
