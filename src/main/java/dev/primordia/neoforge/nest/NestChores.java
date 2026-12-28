package dev.primordia.neoforge.nest;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.nest.Tending;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Chores of a Nest's residents at the vanilla blocks in its ground (Palworld audit, ideas 1 and 2; rules in
 * {@link Tending}). Both run only while the creature's own role has nothing it can do, a step below the roles'
 * goals, so a ripe crop or a plan to build always comes first.
 * <ul>
 *   <li>Tending: a resident with a heat or spark part keeps furnaces, smokers and campfires in the ground lit while
 *   they hold something to cook, with no fuel; one with a water or spit part keeps farmland wet. One block (for
 *   farmland, one 3 by 3 patch) for each work pip in its role.</li>
 *   <li>The Crafter: a Builder with nothing to build works a Crafter in the ground whose pattern is set, filling it
 *   from the Nest's store and chests and carrying what it makes back: one craft every 8 seconds at one pip, 4 at
 *   three, far slower than a redstone clock.</li>
 * </ul>
 * A camp's residents are its tribe's members, so none of this runs for them; kin have their own ({@code tribe/CampChores}).
 */
public final class NestChores {
    private NestChores() {}

    /** A step below the roles' own goals, which take the creature back as soon as they have work. */
    static final int PRIORITY = NestGoals.WORK_PRIORITY + 1;

    public static void add(CreatureEntity c, GoalSelector goals) {
        goals.addGoal(PRIORITY, new CraftGoal(c));
        goals.addGoal(PRIORITY, new TendGoal(c));
        goals.addGoal(PRIORITY, new ReefChores.CombGoal(c));
        goals.addGoal(PRIORITY, new ReefChores.CleanGoal(c));
    }

    /** Free for a chore: it lives at a Nest that isn't a camp, has a role, and the day says work. */
    static boolean free(CreatureEntity c) {
        String role = c.work.role();
        return !role.isEmpty() && NestJobs.does(c, role) && NestJobs.nestOf(c).map(n -> !n.isCamp()).orElse(false);
    }

    /** Work pips in its role, long service counted. */
    static int pips(CreatureEntity c, String role) {
        var r = NestJobs.ratings(c.genome(), c.work.days()).get(role);
        return r == null ? 0 : r.pips();
    }

    // ---- who keeps which block -------------------------------------------------------------------------------------

    /** A block a tender has in its keeping, until this game time; refreshed each visit. */
    private record Claim(UUID who, long until) {}

    /** A claim lasts this long past the last visit: long enough for a furnace's coal's worth of heat to run down. */
    static final int CLAIM_TICKS = 2400;

    private static final ServerScoped<Map<GlobalPos, Claim>> CLAIMS = ServerScoped.of(HashMap::new); // memory-only: who tends which block, rebuilt as they work

    /** The blocks {@code who} keeps now. */
    static List<GlobalPos> keptBy(UUID who, long now) {
        CLAIMS.get().values().removeIf(c -> now >= c.until());
        List<GlobalPos> out = new ArrayList<>();
        CLAIMS.get().forEach((p, c) -> { if (c.who().equals(who)) out.add(p); });
        return out;
    }

    static boolean free(GlobalPos p, UUID who, long now) {
        Claim c = CLAIMS.get().get(p);
        return c == null || now >= c.until() || c.who().equals(who);
    }

    static void keep(GlobalPos p, UUID who, long now) {
        CLAIMS.get().put(p, new Claim(who, now + CLAIM_TICKS));
    }

    // ---- tending ---------------------------------------------------------------------------------------------------

    static final class TendGoal extends NestGoals.RoleGoal {
        private BlockPos target;
        private Tending.Chore chore;
        private int cooldown, work;

        TendGoal(CreatureEntity c) { super(c, ""); }

        @Override
        public boolean canUse() {
            // Kin and pack creatures never get here, so their random numbers are left alone.
            if (!NestJobs.lives(c) || slow() || !free(c) || c.work.carriedCount() > 0) return false;
            if (--cooldown > 0) return false;
            cooldown = 6; // about three seconds
            Set<Tending.Chore> can = Chores.of(c.genome());
            if (can.isEmpty()) {
                cooldown = 60;
                return false;
            }
            return NestJobs.nestOf(c).map(n -> find(n, can)).orElse(false);
        }

        /** The nearest block that wants this tender: one it keeps already, or a new one while it keeps fewer than its pips. */
        private boolean find(NestBlockEntity nest, Set<Tending.Chore> can) {
            ServerLevel level = level();
            long now = level.getGameTime();
            UUID me = c.getUUID();
            List<GlobalPos> mine = keptBy(me, now);
            boolean room = mine.size() < Tending.keeps(pips(c, c.work.role()));
            Comparator<BlockPos> near = Comparator.comparingDouble(p -> p.distSqr(c.blockPosition()));
            target = null;
            walk.reset();
            work = 0;
            for (Tending.Chore ch : can) {
                var which = ch == Tending.Chore.KINDLE ? Chores.FIRE : Chores.FARMLAND;
                Optional<BlockPos> found = NestJobs.find(level, nest.getBlockPos(), nest.radius(), 8, which, 1024).stream()
                        .filter(p -> !avoided(p))
                        .filter(p -> {
                            GlobalPos g = GlobalPos.of(level.dimension(), p);
                            if (!free(g, me, now) || !room && !mine.contains(g)) return false;
                            return ch == Tending.Chore.KINDLE ? Chores.wantsHeat(level, p) : Chores.dry(level, p);
                        }).min(near);
                if (found.isPresent() && (target == null || near.compare(found.get(), target) < 0)) {
                    target = found.get();
                    chore = ch;
                }
            }
            return target != null;
        }

        @Override
        public boolean canContinueToUse() {
            return target != null && free(c);
        }

        @Override
        public void stop() {
            super.stop();
            target = null;
        }

        @Override
        public void tick() {
            if (target == null) return;
            ServerLevel level = level();
            if (chore == Tending.Chore.KINDLE ? !Chores.wantsHeat(level, target) : !Chores.dry(level, target)) {
                target = null; // somebody else saw to it
                return;
            }
            String task = chore == Tending.Chore.KINDLE ? Tending.TASK_KINDLE : Tending.TASK_WATER;
            Activities.working(c, c.work.role(), Ladder.Rung.HELP_OUT, task);
            double left = NestGoals.dist(c, target);
            if (left > TribeWorkRules.reach(2.5, c.getBbWidth())) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) {
                    giveUp(target);
                    target = null;
                } else NestGoals.walkTo(c, target, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atCenterOf(target), chore == Tending.Chore.KINDLE ? Activity.KINDLE : Activity.POUR);
            if (++work < 20) return; // a second's work
            if (chore == Tending.Chore.KINDLE) Chores.kindle(level, target);
            else Chores.water(level, target);
            keep(GlobalPos.of(level.dimension(), target), c.getUUID(), level.getGameTime());
            c.swing(InteractionHand.MAIN_HAND);
            c.setActivity(Activity.NONE);
            target = null;
        }
    }

    // ---- the Crafter -----------------------------------------------------------------------------------------------

    static final class CraftGoal extends NestGoals.RoleGoal {
        private BlockPos crafter;
        private int work, cooldown;
        private boolean home;

        CraftGoal(CreatureEntity c) { super(c, Roles.BUILDER); }

        @Override
        public boolean canUse() {
            if (!NestJobs.lives(c) || !c.work.role().equals(role) || slow() || !free(c)) return false;
            if (c.work.carriedCount() > 0) {
                home = true;
                return true;
            }
            if (--cooldown > 0) return false;
            cooldown = 8;
            return NestJobs.nestOf(c).map(this::find).orElse(false);
        }

        /** The nearest Crafter in the ground with a pattern, room for what it makes, and the store to fill it from. */
        private boolean find(NestBlockEntity nest) {
            ServerLevel level = level();
            crafter = null;
            home = false;
            work = 0;
            walk.reset();
            var stores = NestJobs.stores(level, nest);
            var chests = NestJobs.chests(level, nest);
            String why = "";
            for (BlockPos p : NestJobs.find(level, nest.getBlockPos(), nest.radius(), 8, Chores.CRAFTER, 32).stream()
                    .sorted(Comparator.comparingDouble(p -> p.distSqr(c.blockPosition()))).toList()) {
                if (avoided(p) || !(level.getBlockEntity(p) instanceof CrafterBlockEntity x)) continue;
                ItemStack made = Chores.result(level, x);
                if (made.isEmpty()) continue;
                Optional<ItemStack> lack = Chores.short_(x, stores);
                if (lack.isPresent()) {
                    why = Reason.with(Reason.NO_MATERIALS, BuiltInRegistries.ITEM.getKey(lack.get().getItem()).toString());
                    continue;
                }
                if (!NestJobs.takes(nest, chests, made) || room() <= 0) {
                    why = Reason.STORE_FULL; // the store is full: it stops
                    continue;
                }
                crafter = p;
                return true;
            }
            if (!why.isEmpty()) NestGoals.blocked(c, Tending.TASK_CRAFT, why);
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return free(c) && c.work.role().equals(role) && (crafter != null || c.work.carriedCount() > 0);
        }

        @Override
        public void stop() {
            super.stop();
            crafter = null;
        }

        @Override
        public void tick() {
            Optional<NestBlockEntity> at = NestJobs.nestOf(c);
            if (at.isEmpty()) return;
            NestBlockEntity nest = at.get();
            ServerLevel level = level();
            Activities.working(c, role, Ladder.Rung.JOB, Tending.TASK_CRAFT);
            if (home || crafter == null) {
                c.setActivity(Activity.NONE);
                if (NestJobs.bringHome(c, nest, walk, Tending.TASK_CRAFT, true)) {
                    home = false;
                    crafter = null;
                }
                return;
            }
            if (!(level.getBlockEntity(crafter) instanceof CrafterBlockEntity x) || Chores.result(level, x).isEmpty()) {
                home = c.work.carriedCount() > 0;
                crafter = null;
                return;
            }
            double left = NestGoals.dist(c, crafter);
            if (left > TribeWorkRules.reach(2.5, c.getBbWidth())) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) {
                    giveUp(crafter);
                    crafter = null;
                    home = c.work.carriedCount() > 0;
                } else NestGoals.walkTo(c, crafter, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atCenterOf(crafter), Activity.CRAFT);
            // The pace is the audit's, not sped up by a Thriving Nest: redstone stays the better tool.
            if (++work < Tending.craftTicks(pips(c, role))) return;
            work = 0;
            var stores = NestJobs.stores(level, nest);
            ItemStack made = Chores.result(level, x);
            if (!Chores.topUp(x, stores)) {
                Chores.short_(x, stores).ifPresent(s -> NestGoals.blocked(c, Tending.TASK_CRAFT,
                        Reason.with(Reason.NO_MATERIALS, BuiltInRegistries.ITEM.getKey(s.getItem()).toString())));
                home = true;
                return;
            }
            if (!NestJobs.takes(nest, NestJobs.chests(level, nest), made)) {
                NestGoals.blocked(c, Tending.TASK_CRAFT, Reason.STORE_FULL);
                home = true;
                return;
            }
            for (ItemStack s : Chores.craft(level, crafter, x)) c.work.carry(s);
            c.swing(InteractionHand.MAIN_HAND);
            if (room() <= 0) home = true;
        }
    }
}
