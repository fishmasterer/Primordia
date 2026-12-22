package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.tribe.FishingRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The tribe's Fisher (brief T3, rules: {@link FishingRules}): finds open water near the camp, fishes from the bank
 * and carries the catch to the store. Each spot's day's catch is one number on the server, so two tribes on one pond
 * share it, first come; it refills at dawn. Water inside another side's land is not fished.
 */
public final class Fishers {
    private Fishers() {}

    /** Each spot's catch today. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<FishingRules.Spot, FishingRules.Catch>> CATCH = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: it refills each dawn anyway, so a restart only refills it early

    /** Whether {@code p} is the middle of a fishing spot: water {@link FishingRules#POOL} wide, {@link FishingRules#DEPTH} deep, open above. */
    public static boolean spot(ServerLevel level, BlockPos p) {
        if (!water(level, p) || !level.getBlockState(p.above()).isAir()) return false;
        for (int d = 1; d < FishingRules.DEPTH; d++) if (!water(level, p.below(d))) return false;
        int r = FishingRules.POOL / 2;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) if (!water(level, p.offset(dx, 0, dz))) return false;
        return true;
    }

    private static boolean water(ServerLevel level, BlockPos p) {
        var f = level.getFluidState(p);
        return f.is(FluidTags.WATER) && f.isSource();
    }

    /** Whether the tribe may fish here: unclaimed water or its own land, never another side's (brief T3, Multiplayer). */
    static boolean mayFish(MinecraftServer server, ServerLevel level, Tribe t, BlockPos p) {
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), p);
        return owner.isEmpty() || (Claimant.SETTLEMENT.equals(owner.get().kind()) && owner.get().id().equals(t.id()));
    }

    static FishingRules.Spot spotOf(ServerLevel level, BlockPos p) {
        return FishingRules.Spot.at(level.dimension().location().toString(), p.getX(), p.getZ());
    }

    /** Food left at this spot today. */
    public static int left(ServerLevel level, BlockPos p) {
        return CATCH.get().getOrDefault(spotOf(level, p), FishingRules.Catch.FRESH).left(WorldClock.day(level.getServer()));
    }

    /** Takes up to {@code want} food from the spot; returns what was caught. */
    public static int take(ServerLevel level, BlockPos p, int want) {
        FishingRules.Spot s = spotOf(level, p);
        FishingRules.Took took = CATCH.get().getOrDefault(s, FishingRules.Catch.FRESH).take(WorldClock.day(level.getServer()), want);
        CATCH.get().put(s, took.after());
        return took.food();
    }

    /** The nearest spot with fish left that the tribe may use, near the fisher first, then anywhere in reach of the Totem. */
    static Optional<BlockPos> find(CreatureEntity c, Tribe t) {
        ServerLevel level = (ServerLevel) c.level();
        BlockPos totem = Tribes.totemPos(t);
        java.util.function.Predicate<BlockPos> ok = p -> p.closerThan(totem, FishingRules.REACH) && spot(level, p)
                && left(level, p) > 0 && mayFish(level.getServer(), level, t, p);
        Optional<BlockPos> near = BlockPos.findClosestMatch(c.blockPosition(), 12, 4, ok).map(BlockPos::immutable);
        return near.isPresent() ? near : BlockPos.findClosestMatch(totem, FishingRules.REACH, 6, ok).map(BlockPos::immutable);
    }

    /** For tests: the spot this member would fish now. */
    public static Optional<BlockPos> forTestsFind(CreatureEntity c, Tribe t) {
        return find(c, t);
    }

    /** Cleared between game tests. */
    public static void reset() {
        CATCH.get().clear();
    }

    static final class FishGoal extends Goal {
        private final CreatureEntity c;
        private BlockPos target;
        private int work, searchCooldown, wait;
        /** canUse checks about every 10 ticks, so this many checks is about a minute. */
        private static final int NO_WATER_CHECKS = 120;
        private final dev.primordia.core.tribe.TribeWorkRules.Progress walk = new dev.primordia.core.tribe.TribeWorkRules.Progress();

        FishGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean fishes() {
            return c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.FISHER);
        }

        @Override
        public boolean canUse() {
            if (--wait > 0) return false;
            wait = 5;
            if (!fishes()) return false;
            if (TribeGoals.carried(c) > 0) return true;
            if (--searchCooldown > 0) return false;
            searchCooldown = 10;
            target = TribeGoals.tribe(c).flatMap(t -> find(c, t)).orElse(null);
            if (target == null) {
                TribeGoals.report(c, Tasks.FISH, Reason.NOTHING_RIPE);
                searchCooldown = NO_WATER_CHECKS; // no water in reach: look again in about a minute, not every few seconds
            }
            return target != null;
        }

        @Override
        public boolean canContinueToUse() {
            return fishes() && (target != null || TribeGoals.carried(c) > 0);
        }

        @Override
        public void stop() {
            target = null;
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Optional<Tribe> ot = TribeGoals.tribe(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            ServerLevel level = (ServerLevel) c.level();
            if (target == null || TribeGoals.carried(c) >= dev.primordia.core.tribe.TribeWorkRules.CARRY_FOOD) {
                if (TribeGoals.goHome(c, t)) {
                    target = find(c, t).orElse(null);
                    walk.reset();
                }
                return;
            }
            if (left(level, target) <= 0) { // fished out for today: try other water
                target = find(c, t).orElse(null);
                walk.reset();
                return;
            }
            double far = TribeGoals.dist(c, target);
            if (far > dev.primordia.core.tribe.TribeWorkRules.reach(3.5, c.getBbWidth())) {
                if (walk.stuck(far)) {
                    target = null; // can't reach the bank: home with what it has, then look again
                    return;
                }
                TribeGoals.walkTo(c, target, 1.0);
                work = 0;
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                return;
            }
            c.getNavigation().stop();
            c.getLookControl().setLookAt(Vec3.atCenterOf(target));
            c.setActivity(dev.primordia.core.anim.Activity.WORK);
            Activities.working(c, JobCatalogue.FISHER, Ladder.Rung.JOB, Tasks.FISH);
            double skill = TribeRoles.skill(c, JobCatalogue.FISHER);
            if (++work < dev.primordia.core.job.DayRoutine.faster(dev.primordia.core.tribe.TribeWorkRules.ticksFor(FishingRules.CATCH_TICKS, skill))) return;
            work = 0;
            int got = take(level, target, FishingRules.perCatch(skill));
            if (got <= 0) return;
            TribeGoals.carry(c, got);
            c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.playSound(null, target, PrimordiaSounds.TRIBE_FISH.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
            level.sendParticles(ParticleTypes.SPLASH, target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.1);
        }
    }
}
