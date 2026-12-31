package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.civ.TownGroundLayer;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Optional;

/**
 * Kin with nothing of their own to do level their camp ({@link CampLeveller}), and once it is a town, citizens do the same there.
 * Citizens with nothing of their own to do level their town ({@link TownGroundLayer}): each walks to the nearest ground nobody
 * else is at, and what is within reach of its shovel is dug or filled while it works. With the ground done they stand by the
 * street or the Hall that is going up.
 */
final class TownCrewGoal extends Goal {
    /** How near its work one stands. */
    private static final double REACH = 2.5;

    private final CreatureEntity c;
    private final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
    private TownGroundLayer.Job job;
    /** Looks at the job again this many ticks later, and rests this long after one it can't get to. */
    private int look, rest;

    TownCrewGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** A helper: a citizen with no job it can do, or a builder with nothing to build. */
    private Optional<Tribe> free() {
        return TribeGoals.tribe(c).filter(t -> HelpOut.working(c, t) && (HelpOut.free(c, t) || Roles.BUILDER.equals(TribeRoles.roleOf(t, c.getUUID()))));
    }

    private boolean find(Tribe t) {
        job = c.getServer() == null ? null : TownGroundLayer.job(c.getServer(), t.id(), c.getUUID(), c.blockPosition())
                .or(() -> CampLeveller.job(c.getServer(), t, c.getUUID(), c.blockPosition())).orElse(null);
        look = 40;
        return job != null;
    }

    @Override
    public boolean canUse() {
        // Goals are only asked on every other of a creature's ticks: by its id as the game counts them, or half of them would never look.
        if ((c.tickCount + c.getId()) % 20 != 0 || (rest -= 20) > 0) return false;
        return free().filter(this::find).isPresent();
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && c.getTarget() == null && free().isPresent();
    }

    @Override
    public void start() {
        walk.reset();
    }

    @Override
    public void stop() {
        job = null;
        c.getNavigation().stop();
        c.setActivity(Activity.NONE);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Optional<Tribe> t = free();
        if (job == null) return; // given up since; the goal ends at the next look
        if (t.isEmpty() || --look <= 0 && !find(t.get())) {
            job = null;
            return;
        }
        BlockPos at = job.at();
        double left = Math.hypot(c.getX() - at.getX() - 0.5, c.getZ() - at.getZ() - 0.5);
        if (left > REACH + c.getBbWidth() / 2) {
            c.setActivity(Activity.NONE);
            if (walk.stuck(left)) {
                job = null;
                rest = 200;
                return;
            }
            TribeGoals.walkTo(c, at, 0.9);
            return;
        }
        walk.reset();
        c.getNavigation().stop();
        Activities.working(c, TribeRoles.roleOf(t.get(), c.getUUID()), Ladder.Rung.HELP_OUT, Tasks.LEVEL);
        c.workAt(Vec3.atCenterOf(at.below()), job.as());
        if (!job.digs()) return;
        TownGroundLayer.digs(c.getServer(), t.get().id(), c.getUUID(), at);
        CampLeveller.digs(t.get(), c.getUUID(), at, c.level().getGameTime());
    }
}
