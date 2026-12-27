package dev.primordia.neoforge.tribe;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.tribe.KinBlows;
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

    // ---- the fallen -----------------------------------------------------------------------------------------------

    /** A fallen member laid down to mend: when it stands again, and with how much of its health. */
    private record Mending(long until, float share) {}

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Mending>> MENDING = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: after a restart a healer picks the fallen one up again

    /** Cleared between game tests. */
    public static void reset() { MENDING.get().clear(); }

    /** The fallen ones laid down to mend lie till their time is up, then stand. Checked every {@link #MEND_CHECK} ticks. */
    static void mend(net.minecraft.server.MinecraftServer server) {
        MENDING.get().entrySet().removeIf(e -> {
            CreatureEntity c = null;
            for (ServerLevel l : server.getAllLevels()) if (l.getEntity(e.getKey()) instanceof CreatureEntity x) c = x;
            if (c == null || !c.isAlive() || !c.isDowned()) return true; // gone from sight, or up already
            long left = e.getValue().until() - server.overworld().getGameTime();
            if (left <= 0) {
                c.getUp(e.getValue().share());
                return true;
            }
            c.holdDown((int) left + MEND_CHECK * 2);
            return false;
        });
    }

    /** For tests: whether it lies mending now, and its time cut short. */
    public static boolean forTestsMending(CreatureEntity c) { return mending(c); }

    public static void forTestsMended(CreatureEntity c) {
        MENDING.get().computeIfPresent(c.getUUID(), (id, m) -> new Mending(0, m.share()));
        mend(c.getServer());
    }

    static final int MEND_CHECK = 10;

    static boolean mending(CreatureEntity c) { return MENDING.get().containsKey(c.getUUID()); }

    /** The nearest fallen member within {@link KinBlows#CARRY_RANGE} that nobody carries or tends yet, or the one on its own back since before the world was saved. */
    static Optional<CreatureEntity> fallen(CreatureEntity healer, Tribe t) {
        ServerLevel level = (ServerLevel) healer.level();
        return t.members().stream().map(m -> level.getEntity(m.id())).filter(e -> e instanceof CreatureEntity).map(e -> (CreatureEntity) e)
                .filter(c -> c != healer && c.isAlive() && c.isDowned() && (!c.isPassenger() || c.getVehicle() == healer) && !mending(c) && c.distanceTo(healer) <= KinBlows.CARRY_RANGE)
                .min(java.util.Comparator.comparingDouble(healer::distanceToSqr));
    }

    /** Lays the fallen one down where it is: with a Mender's Hut it is up sooner and stronger. */
    static void lay(CreatureEntity c, boolean mender) {
        c.stopRiding();
        int rest = KinBlows.restTicks(mender);
        MENDING.get().put(c.getUUID(), new Mending(c.getServer().overworld().getGameTime() + rest, KinBlows.standsWith(mender)));
        c.holdDown(rest);
    }

    /** A healer near a fallen member picks it up, fight or no fight, and carries it to the Mender's Hut, else to the Totem. */
    static final class CarryGoal extends Goal {
        private final CreatureEntity c;
        private CreatureEntity patient;
        private final dev.primordia.core.tribe.TribeWorkRules.Progress walk = new dev.primordia.core.tribe.TribeWorkRules.Progress();

        CarryGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.TARGET));
        }

        private Optional<Tribe> healer() {
            return TribeGoals.tribe(c).filter(t -> !c.isBaby() && TribeRoles.roleOf(t, c.getUUID()).equals(JobCatalogue.HEALER));
        }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 10 != 0) return false;
            patient = healer().flatMap(t -> fallen(c, t)).orElse(null);
            return patient != null;
        }

        @Override
        public boolean canContinueToUse() {
            return patient != null && patient.isAlive() && patient.isDowned() && !mending(patient) && !c.isDowned()
                    && (!patient.isPassenger() || patient.getVehicle() == c) && healer().isPresent();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            c.setTarget(null);
            walk.reset();
        }

        @Override
        public void stop() {
            if (patient != null && patient.getVehicle() == c) patient.stopRiding();
            patient = null;
            c.getNavigation().stop();
        }

        @Override
        public void tick() {
            Tribe t = TribeGoals.tribe(c).orElse(null);
            if (t == null) return;
            Activities.working(c, JobCatalogue.HEALER, Ladder.Rung.JOB, Tasks.HEAL);
            if (patient.getVehicle() != c) {
                patient.holdDown(40); // it holds on while the healer comes
                double left = c.distanceTo(patient);
                if (left > 1.5 + (c.getBbWidth() + patient.getBbWidth()) / 2 && !walk.stuck(left)) c.getNavigation().moveTo(patient, 1.2);
                else {
                    patient.startRiding(c, true);
                    c.level().playSound(null, c.blockPosition(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.8f);
                    walk.reset();
                }
                return;
            }
            patient.holdDown(100);
            Optional<net.minecraft.world.phys.Vec3> bed = HutLife.mendSpot((ServerLevel) c.level(), t, patient.getId());
            BlockPos to = bed.map(BlockPos::containing).orElse(Tribes.totemPos(t));
            double left = TribeGoals.dist(c, to);
            boolean stuck = left > 2.5 && walk.stuck(left);
            if (left > dev.primordia.core.tribe.TribeWorkRules.reach(2.5, c.getBbWidth()) && !stuck) {
                TribeGoals.walkTo(c, to, KinBlows.CARRY_SPEED);
                return;
            }
            boolean there = bed.isPresent() && !stuck; // no way to the hut: it mends where it lies, the slow way
            CreatureEntity who = patient;
            lay(who, there);
            if (there) who.moveTo(bed.get().x, bed.get().y, bed.get().z);
        }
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
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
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
                if (c.distanceTo(p.get()) > CLOSE) {
                    c.setActivity(dev.primordia.core.anim.Activity.NONE);
                    c.getNavigation().moveTo(p.get(), 1.1);
                } else c.workAt(p.get().getEyePosition(), dev.primordia.core.anim.Activity.HEAL);
                return;
            }
            // Nobody hurt: tend the fire, lighting it if it is out.
            Activities.working(c, JobCatalogue.HEALER, Ladder.Rung.JOB, Tasks.TEND);
            ServerLevel level = (ServerLevel) c.level();
            BlockPos hearth = TribeLife.hearth(level, t.get());
            if (TribeGoals.dist(c, hearth) > 3) {
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                TribeGoals.walkTo(c, hearth, 0.9);
                return;
            }
            // It sees to the fire now and then, and sits by it in between.
            boolean busy = (c.tickCount / 80 + c.getId()) % 3 == 0;
            c.workAt(net.minecraft.world.phys.Vec3.atCenterOf(hearth), busy ? dev.primordia.core.anim.Activity.KINDLE : dev.primordia.core.anim.Activity.NONE);
            TribeLife.light(level, hearth);
        }
    }
}
