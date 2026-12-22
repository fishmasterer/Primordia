package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.Optional;

/**
 * The Healer job (job system step 6; unlocked by the Mender's Hut): heal the hurt, stay near fights, tend the fire. The
 * heal itself is {@link TribeCombat#heal}, a pulse round each healer; this goal takes the healer to where it is needed.
 */
public final class Healers {
    private Healers() {}

    /** How close the healer walks to a hurt member or a fight: well inside the heal range. */
    static final double CLOSE = TribeCombatRules.HEAL_RANGE / 2;

    /** The member most in need within the tribe's work range: a fighter first, else the most hurt. */
    static Optional<CreatureEntity> patient(CreatureEntity healer, Tribe t) {
        ServerLevel level = (ServerLevel) healer.level();
        CreatureEntity best = null;
        double bestScore = 0;
        for (TribeMember m : t.members()) {
            if (m.id().equals(healer.getUUID()) || !(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned()) continue;
            if (c.distanceTo(healer) > dev.primordia.core.tribe.TribeWorkRules.WORK_RANGE) continue;
            double hurt = 1 - c.getHealth() / c.getMaxHealth();
            double score = hurt + (c.getTarget() != null ? 0.5 : 0); // stay near fights
            if (score > 0.05 && score > bestScore) {
                best = c;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    static final class HealGoal extends Goal {
        private final CreatureEntity c;

        HealGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return (c.tickCount + c.getId()) % 20 == 0 && c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.HEALER);
        }

        @Override
        public boolean canContinueToUse() {
            return c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.HEALER);
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (c.tickCount % 10 != 0) return;
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            Optional<CreatureEntity> p = patient(c, t.get());
            if (p.isPresent()) {
                Activities.working(c, JobCatalogue.HEALER, Ladder.Rung.JOB, Tasks.HEAL);
                if (c.distanceTo(p.get()) > CLOSE) c.getNavigation().moveTo(p.get(), 1.1);
                else c.getLookControl().setLookAt(p.get());
                return;
            }
            // Nobody hurt: tend the fire, lighting it if it is out.
            Activities.working(c, JobCatalogue.HEALER, Ladder.Rung.JOB, Tasks.TEND);
            ServerLevel level = (ServerLevel) c.level();
            BlockPos hearth = TribeLife.hearth(level, t.get());
            if (TribeGoals.dist(c, hearth) > 3) TribeGoals.walkTo(c, hearth, 0.9);
            else if (Firepit.lit(level.getServer(), t.get())) TribeLife.light(level, hearth); // only with the night's logs (brief T4)
        }
    }
}
