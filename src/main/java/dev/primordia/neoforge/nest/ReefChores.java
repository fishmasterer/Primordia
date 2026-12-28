package dev.primordia.neoforge.nest;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.nest.ReefCombing;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Optional;

/**
 * What a Reef Nest's Haulers and Healers do while nothing lies about and nobody is hurt (docs/nest.md, "A home in any
 * layer"). Both run a step below the roles' own goals, which take the creature back as soon as they have work.
 */
final class ReefChores {
    private ReefChores() {}

    /** The Reef Nest {@code c} is free to do a chore of {@code role} at. */
    private static Optional<NestBlockEntity> reef(CreatureEntity c, String role) {
        return NestJobs.does(c, role) ? NestJobs.nestOf(c).filter(n -> !n.isCamp() && n.place() == Dwelling.WATER) : Optional.empty();
    }

    // ---- hauler --------------------------------------------------------------------------------------------------

    /** Looks over one spot of the bed after another. What it finds is its load, which the Hauler's own goal takes home. */
    static final class CombGoal extends NestGoals.RoleGoal {
        private BlockPos to;
        private int work;

        CombGoal(CreatureEntity c) { super(c, JobCatalogue.HAULER); }

        @Override
        public boolean canUse() {
            if (!NestJobs.lives(c) || !c.work.role().equals(role) || slow() || c.work.carriedCount() > 0) return false;
            work = 0;
            walk.reset();
            to = reef(c, role).filter(this::room).flatMap(this::next).orElse(null);
            return to != null;
        }

        @Override
        public boolean canContinueToUse() { return to != null && reef(c, role).isPresent(); }

        /** Room at the Nest for whatever it finds. */
        private boolean room(NestBlockEntity nest) {
            var chests = NestJobs.chests(level(), nest);
            return ReefCombing.FINDS.stream().allMatch(id -> NestJobs.takes(nest, chests, item(id)));
        }

        /** The next spot, a little way off. */
        private Optional<BlockPos> next(NestBlockEntity nest) {
            BlockPos n = nest.getBlockPos();
            int dx = c.getBlockX() - n.getX() + step(), dz = c.getBlockZ() - n.getZ() + step();
            if (!NestJobs.inGround(nest, n.offset(dx, 0, dz), 0)) {
                dx /= 2;
                dz /= 2;
            }
            return NestPlaces.spot(level(), nest, dx, dz).filter(p -> !avoided(p));
        }

        private int step() { return c.getRandom().nextInt(2 * ReefCombing.STEP + 1) - ReefCombing.STEP; }

        private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))); }

        @Override
        public void stop() {
            super.stop();
            to = null;
        }

        @Override
        public void tick() {
            if (to == null) return;
            NestGoals.working(c, Tasks.COMB);
            double left = NestGoals.dist(c, to);
            if (left > TribeWorkRules.reach(2, c.getBbWidth())) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) {
                    giveUp(to);
                    to = null;
                } else NestGoals.walkTo(c, to, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atBottomCenterOf(to), Activity.HARVEST);
            if (++work < NestGoals.ticks(c, role, ReefCombing.LOOK_TICKS)) return;
            level().sendParticles(ParticleTypes.BUBBLE, to.getX() + 0.5, to.getY() + 0.2, to.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.02);
            ReefCombing.find(c.getRandom().nextDouble(), c.getRandom().nextDouble()).ifPresent(id -> {
                c.work.carry(item(id));
                c.swing(InteractionHand.MAIN_HAND);
            });
            to = null;
        }
    }

    // ---- healer --------------------------------------------------------------------------------------------------

    /** Goes from one resident to the next and picks it clean, as a cleaner fish does. It is only for show: nobody is hurt. */
    static final class CleanGoal extends NestGoals.RoleGoal {
        private CreatureEntity friend;
        private int work, rest;

        CleanGoal(CreatureEntity c) { super(c, JobCatalogue.HEALER); }

        @Override
        public boolean canUse() {
            if (!NestJobs.lives(c) || !c.work.role().equals(role) || slow() || --rest > 0) return false;
            friend = reef(c, role).flatMap(n -> level().getEntitiesOfClass(CreatureEntity.class, new AABB(n.getBlockPos()).inflate(n.radius(), NestPlaces.looseUp(n.place()), n.radius()),
                    o -> clean(o, n) && !o.getUUID().equals(last)).stream().min(Comparator.comparingDouble(o -> o.distanceToSqr(c)))).orElse(null);
            last = null;
            return friend != null;
        }

        /** The one it saw to last, so that it goes round. */
        private java.util.UUID last;

        private boolean clean(CreatureEntity o, NestBlockEntity nest) {
            return o != c && o.isAlive() && !o.isDowned() && o.getTarget() == null && nest.hasResident(o.getUUID()) && o.isInWater();
        }

        @Override
        public boolean canContinueToUse() {
            return friend != null && reef(c, role).filter(n -> clean(friend, n)).isPresent();
        }

        @Override
        public void stop() {
            super.stop();
            friend = null;
            work = 0;
        }

        @Override
        public void tick() {
            if (friend == null) return;
            NestGoals.working(c, Tasks.CLEAN);
            double left = c.distanceTo(friend);
            if (left > TribeWorkRules.reach(2, (c.getBbWidth() + friend.getBbWidth()) / 2)) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) done();
                else NestGoals.walkTo(c, friend.blockPosition(), 1.2);
                return;
            }
            walk.reset();
            c.getNavigation().stop();
            c.workAt(friend.getBoundingBox().getCenter(), Activity.HEAL);
            if (++work % 20 == 0) level().sendParticles(ParticleTypes.BUBBLE, friend.getX(), friend.getY(0.7), friend.getZ(), 5, friend.getBbWidth() / 3, 0.2, friend.getBbWidth() / 3, 0.02);
            if (work >= ReefCombing.CLEAN_TICKS) done();
        }

        private void done() {
            last = friend.getUUID();
            friend = null;
            rest = 8; // a few seconds
        }
    }
}
