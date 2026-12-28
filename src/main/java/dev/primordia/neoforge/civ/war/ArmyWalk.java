package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.Headway;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.vehicle.RoadDriver;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * How the banner bearer of an army walks, a player's ({@link Armies}), a rival's ({@link RivalArmies}) or a party's on the roads
 * ({@link Roamers}): asked every 10 ticks. One that gets nowhere is helped along, out of a ravine too, and while it can only if nobody sees it.
 */
final class ArmyWalk {
    /** Looks a stuck one waits for a moment when nobody sees it go or come: as long as a cart. After that there is no other way left. */
    private static final int SEEN = RoadDriver.SEEN_AFTER * 2;
    /** How far it walks at a time, and how much farther on it looks for ground that is in no hole. */
    private static final double STRETCH = 24, PAST_HOLE = 16;
    /** How far ahead one that is stuck is put at least and at most, and how far to any side out of a hole. */
    private static final double HELP = 12, HELP_MOST = 64;
    private static final int OUT = 48;

    private final CreatureEntity creature;
    /** A player's own, which has to keep up with them and doesn't wait to be out of sight. */
    private final boolean led;
    private final Headway headway = new Headway();
    @Nullable
    private WayPlan plan;
    /** Looks before it plans again, after it found no way. */
    private int unplanned;
    private static final int AGAIN = 20;

    ArmyWalk(CreatureEntity creature, boolean led) {
        this.creature = creature;
        this.led = led;
    }

    /**
     * On towards a place, or it stays.
     *
     * @param level whether the place's height is known; if not it goes to the ground there
     */
    void to(@Nullable Vec3 to, boolean level, double speed) {
        to(to, level, speed, PartyRules.CLOSE);
    }

    /** The same, to within {@code close} blocks of it. Returns whether it was stuck and has been put further on. */
    boolean to(@Nullable Vec3 to, boolean level, double speed, double close) {
        creature.setTarget(null);
        double far = to == null ? 0 : Math.hypot(to.x - creature.getX(), to.z - creature.getZ());
        creature.restrictTo(to == null || far <= close ? creature.blockPosition() : BlockPos.containing(to.x, creature.getY(), to.z), 2);
        if (far <= close || !(creature.level() instanceof ServerLevel l)) {
            creature.getNavigation().stop();
            headway.reset();
            plan = null;
            return false;
        }
        // A long way is walked a stretch at a time, the next one planned before this one ends, and never down into a hole on the way.
        double stretch = Math.min(1, STRETCH / far);
        double x = creature.getX() + (to.x - creature.getX()) * stretch, z = creature.getZ() + (to.z - creature.getZ()) * stretch;
        plan(l, to, stretch < 1);
        if (plan != null) {
            Footing.Spot next = plan.next(Grounds.of(l), creature.getX(), creature.getZ());
            x = next.x() + 0.5;
            z = next.z() + 0.5;
        } else if (stretch < 1 && Grounds.hole(l, x, z)) {
            Footing.Spot past = Footing.along(Grounds.of(l), creature.getX(), creature.getZ(), to.x, to.z, STRETCH, STRETCH + PAST_HOLE).orElse(null);
            if (past != null) {
                x = past.x() + 0.5;
                z = past.z() + 0.5;
            }
        }
        double y = stretch == 1 && level ? to.y : l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        creature.getNavigation().moveTo(x, y, z, speed);
        int stuck = headway.look(creature.getX(), creature.getZ(), to.x, to.z);
        if (stuck == 0) return false;
        // Water, a wall or a ravine: it finds its own way round.
        BlockPos on = further(l, to, far);
        if (on == null || !led && stuck < SEEN && (RoadDriver.inSight(l, creature.position()) || RoadDriver.inSight(l, Vec3.atBottomCenterOf(on)))) return false;
        headway.reset();
        plan = null;
        unplanned = 0;
        Armies.set(l, creature, on.below());
        return true;
    }

    /** Keeps the stretch it is on up to date; none for a short way. While others plan it stays with the old one. */
    private void plan(ServerLevel l, Vec3 to, boolean far) {
        if (!far) {
            plan = null;
            return;
        }
        if (plan != null && !plan.ends(creature.getX(), creature.getZ(), to.x, to.z) || plan == null && unplanned-- > 0 || !Grounds.mayPlan(l)) return;
        plan = Grounds.plan(l, creature.getX(), creature.getZ(), to.x, to.z);
        unplanned = plan == null ? AGAIN : 0;
    }

    /** Where one that is stuck goes on from: firm ground further on, or out of the hole it is in. Null if it is best off where it is. */
    @Nullable
    private BlockPos further(ServerLevel l, Vec3 to, double far) {
        double x = creature.getX(), z = creature.getZ();
        Footing.Ground g = Grounds.of(l);
        if (far - 1 > HELP) {
            Footing.Spot s = Footing.along(g, x, z, to.x, to.z, HELP, Math.min(far - 1, HELP_MOST)).or(() -> Grounds.hole(l, x, z) ? Footing.near(g, x, z, OUT) : java.util.Optional.empty()).orElse(null);
            if (s != null) return Grounds.top(l, s);
        }
        // Nothing firm: where it is going may be such a place itself, and a wide water is swum.
        double go = Math.min(far - 1, PartyRules.WALK * PartyRules.HURRY * 2 * PartyRules.STEP / 20);
        Footing.Spot s = new Footing.Spot((int) Math.floor(x + (to.x - x) * go / far), (int) Math.floor(z + (to.z - z) * go / far));
        if (!l.hasChunk(s.x() >> 4, s.z() >> 4) || go < far - 1 && Footing.hole(g, s.x(), s.z())) return null;
        return Grounds.top(l, s);
    }
}
