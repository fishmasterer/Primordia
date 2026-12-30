package dev.primordia.neoforge.work;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.OwnershipRules;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.Job;
import dev.primordia.core.work.JobRules;
import dev.primordia.core.work.WorkBoard;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The goals that run a creature's job. Added by {@link CreatureEntity#registerGoals}. */
public final class WorkGoals {
    private WorkGoals() {}

    /** Work goals sit at this priority, just above following the owner. */
    public static final int PRIORITY = 5;

    public static void add(CreatureEntity c, net.minecraft.world.entity.ai.goal.GoalSelector goals,
                           net.minecraft.world.entity.ai.goal.GoalSelector targets) {
        goals.addGoal(PRIORITY, new BuildGoal(c));
        goals.addGoal(PRIORITY, new GatherGoal(c));
        goals.addGoal(PRIORITY, new GuardPostGoal(c));
        dev.primordia.neoforge.nest.NestGoals.add(c, goals);
        dev.primordia.neoforge.nest.NestChores.add(c, goals); // tending and the Crafter, when the role has nothing to do
        goals.addGoal(3, new dev.primordia.neoforge.civ.war.GuardPosts.KitGoal(c)); // above plain melee: watchers hold, wardens block
        targets.addGoal(4, new NearestAttackableTargetGoal<>(c, Monster.class, 10, true, false,
                e -> isWorking(c, Job.GUARD) && !(e instanceof Creeper)
                        && dev.primordia.neoforge.civ.war.WhistleOrders.anchor(c).map(p -> e.blockPosition().closerThan(p, dev.primordia.neoforge.civ.war.GuardPosts.leash(c))).orElse(false)));
    }

    /** Has this job, belongs to someone, and isn't told to stay or knocked down. */
    static boolean isWorking(CreatureEntity c, Job job) {
        return c.work.job() == job && c.isTame() && !c.isOrderedToSit() && !c.isDowned() && c.level() instanceof ServerLevel;
    }

    /**
     * Reports a task running ({@code reason} empty) or blocked to the creature's activity. A tribe member reports under
     * its tribe role, a pack creature under its creature job.
     */
    static void report(CreatureEntity c, String task, String reason) {
        String job = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c)
                .map(t -> dev.primordia.neoforge.tribe.TribeRoles.roleOf(t, c.getUUID())).orElse(c.work.job().id());
        if (reason.isEmpty()) dev.primordia.neoforge.job.Activities.working(c, job, dev.primordia.core.job.Ladder.Rung.JOB, task);
        else dev.primordia.neoforge.job.Activities.blocked(c, job, task, reason);
    }

    static Stats stats(CreatureEntity c) {
        return c.genome().map(g -> StatCalculator.profile(g, PartDataLoader.INSTANCE).stats()).orElse(Stats.BASE);
    }

    static void walkTo(CreatureEntity c, BlockPos pos, double range) {
        if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)) c.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0);
    }

    static double distTo(CreatureEntity c, BlockPos pos) {
        return c.position().distanceTo(Vec3.atCenterOf(pos));
    }

    /**
     * Reach is measured from the eyes, and height above them is free up to {@link JobRules#LIFT}: a builder on the
     * ground hands blocks up a tall wall instead of waiting to place each one from afar.
     */
    static double reachTo(CreatureEntity c, BlockPos pos) {
        Vec3 eye = c.getEyePosition(), aim = Vec3.atCenterOf(pos);
        return JobRules.reach(aim.x - eye.x, aim.y - eye.y, aim.z - eye.z);
    }

    /**
     * Where a builder stands to place {@code target}: the nearest spot with ground under it and room for its body,
     * from which the block is within reach and which is not the block itself. Upper layers are built from the
     * ground beside the wall (or the floor inside) instead of by climbing onto the layer below. Null if none.
     */
    static BlockPos standFor(ServerLevel level, CreatureEntity c, BlockPos target) {
        int h = Math.max(1, (int) Math.ceil(c.getBbHeight()));
        double eye = c.getEyeHeight();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 aim = Vec3.atCenterOf(target);
        // Down as far as the lift goes, so a tower's top is built from its foot or any floor on the way up.
        for (int dy = -6 - (int) JobRules.LIFT; dy <= 1; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos feet = target.offset(dx, dy, dz);
                    if (JobRules.reach(aim.x - (feet.getX() + 0.5), aim.y - (feet.getY() + eye), aim.z - (feet.getZ() + 0.5)) > JobRules.REACH) continue;
                    if (!level.isLoaded(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)) continue;
                    boolean room = true;
                    for (int i = 0; i < h && room; i++) {
                        BlockPos b = feet.above(i);
                        room = !b.equals(target) && level.getBlockState(b).getCollisionShape(level, b).isEmpty()
                                && (level.getFluidState(b).isEmpty() || c.livesInWater() && level.getFluidState(b).is(net.minecraft.tags.FluidTags.WATER));
                    }
                    if (!room) continue;
                    double d = feet.distToCenterSqr(c.position());
                    if (d < bestD) { bestD = d; best = feet; }
                }
            }
        }
        return best;
    }

    // ---- builder -------------------------------------------------------------------------------------------

    /** May this creature build for the order's owner? Same owner, or allied (team, species, settlement). */
    static boolean mayServe(CreatureEntity c, WorkOrder o) {
        // A Nest's Builder builds what is planned in the Nest's ground, while the day says work and it was fed.
        if (dev.primordia.neoforge.nest.NestJobs.lives(c) && !dev.primordia.neoforge.nest.NestJobs.builds(c, new BlockPos(o.x(), o.y(), o.z()))) return false;
        if (!o.dimension().equals(c.level().dimension().location().toString())) return false;
        Optional<Owner> mine = Ownership.owner(c);
        if (mine.isEmpty()) return false;
        if (c.getServer() != null && dev.primordia.neoforge.tribe.TribeHuts.abandoned(c.getServer(), o)) return false;
        if (mine.get().equals(o.owner())) return true;
        return c.getServer() != null && OwnershipRules.allied(mine.get(), o.owner(), Ownership.world(c.getServer()));
    }

    /** Which step each builder is on, by order: builders sharing an order pick different steps. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<UUID, Integer>>> ON_STEP = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.concurrent.ConcurrentHashMap<>()); // memory-only: which step each builder is on

    static final class BuildGoal extends Goal {
        private final CreatureEntity c;
        private WorkOrder order;
        private Blueprint blueprint;
        private int index = -1;
        private BlockPos target, stand;
        private int cooldown, stuck, recheck;
        private int ticksPerBlock = 20;

        BuildGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private WorkBoard board() { return WorkData.get(c.getServer()).board(); }

        @Override
        public boolean canUse() {
            if (!isWorking(c, Job.BUILDER) || (c.tickCount + c.getId()) % 20 != 0) return false;
            // A damaged hut is patched first (the urgent-need rung): its order counts as much nearer.
            java.util.Set<UUID> repairs = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c)
                    .map(t -> dev.primordia.neoforge.tribe.TribeRoles.work(c.getServer(), t).huts().stream()
                            .filter(dev.primordia.core.tribe.HutPlan::repairing).map(dev.primordia.core.tribe.HutPlan::order)
                            .collect(java.util.stream.Collectors.toSet())).orElse(java.util.Set.of());
            Optional<WorkOrder> o = board().assign(c.getUUID(), w -> mayServe(c, w),
                    w -> dev.primordia.neoforge.tribe.CrewOrders.buildDistance(c, w) * (repairs.contains(w.id()) ? 0.01 : 1), JobRules.ORDER_SEARCH);
            if (o.isEmpty()) {
                report(c, dev.primordia.core.job.Tasks.BUILD, dev.primordia.core.job.Reason.NO_PLANS);
                return false;
            }
            Optional<Blueprint> bp = Blueprints.get(o.get().blueprint());
            if (bp.isEmpty()) return false;
            order = o.get();
            blueprint = bp.get();
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return isWorking(c, Job.BUILDER) && order != null && order.status().open()
                    && board().assignment(c.getUUID()).filter(order.id()::equals).isPresent(); // let go when the player sends it to build elsewhere
        }

        @Override
        public void start() {
            ticksPerBlock = JobRules.ticksPerBlock(stats(c));
            // Tribe builders keep the day (they sleep at night), so they build faster in the hours they work.
            if (dev.primordia.neoforge.nest.NestJobs.lives(c) || dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).isPresent()) ticksPerBlock = dev.primordia.core.job.DayRoutine.faster(ticksPerBlock);
            index = -1;
            target = null;
            ticksPerBlock = dev.primordia.neoforge.civ.Moods.pace(c, (int) Math.round(ticksPerBlock / dev.primordia.neoforge.nest.NestCare.speed(c) / dev.primordia.neoforge.civ.Crews.speed(c, dev.primordia.core.sim.Roles.BUILDER)));
            ticksPerBlock = Math.max(1, (int) Math.round(ticksPerBlock / (1 + dev.primordia.neoforge.skill.PartySkills.building(c))));
            cooldown = ticksPerBlock;
            stuck = 0;
        }

        @Override
        public void stop() {
            if (order != null) leaveStep();
            c.setWaitingFor("");
            if (c.getServer() != null) board().release(c.getUUID());
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
            order = null;
            target = null;
        }

        private void leaveStep() {
            Map<UUID, Integer> on = ON_STEP.get().get(order.id());
            if (on == null) return;
            on.remove(c.getUUID());
            if (on.isEmpty()) ON_STEP.get().remove(order.id());
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            ServerLevel level = (ServerLevel) c.level();
            BlockPos origin = new BlockPos(order.x(), order.y(), order.z());
            if (order.status() == WorkOrder.Status.WAITING) {
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                c.setWaitingFor(order.waitingFor());
                report(c, dev.primordia.core.job.Tasks.BUILD,
                        dev.primordia.core.job.Reason.with(dev.primordia.core.job.Reason.NO_MATERIALS, order.waitingFor()));
                if (distTo(c, origin) > 6) walkTo(c, origin, 4);
                if (--recheck <= 0) {
                    recheck = 40;
                    if (Building.storeFor(level, order).count(order.waitingFor()) > 0) order.resume();
                    // A tribe's builders are told about in one grouped line a minute (JobWatch) instead.
                    else if (dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).isEmpty()) Building.nag(level, order, blueprint.name());
                    WorkData.get(c.getServer()).setDirty();
                }
                return;
            }
            c.setWaitingFor("");
            report(c, dev.primordia.core.job.Tasks.BUILD, "");
            List<Blueprint.Placement> steps = Building.steps(blueprint, order.turns());
            if (target == null || index < 0 || index >= steps.size() || Building.settled(level, order, steps.get(index))) {
                Map<UUID, Integer> others = ON_STEP.get().computeIfAbsent(order.id(), k -> new java.util.concurrent.ConcurrentHashMap<>());
                others.remove(c.getUUID());
                Optional<Integer> next = order.next(steps, p -> Building.settled(level, order, p), i -> others.containsValue(i));
                WorkData.get(c.getServer()).setDirty();
                if (next.isEmpty()) {
                    if (order.status() == WorkOrder.Status.DONE) {
                        Building.finished(level, order, blueprint.name());
                        dev.primordia.neoforge.nest.NestCare.built(c);
                    }
                    return;
                }
                index = next.get();
                others.put(c.getUUID(), index);
                target = Building.posOf(order, steps.get(index));
                stand = standFor(level, c, target);
                stuck = 0;
            }
            c.getLookControl().setLookAt(Vec3.atCenterOf(target));
            double d = reachTo(c, target);
            // Never build a block into its own body: it steps aside first (0.16.2: it used to climb onto the
            // last layer, wall itself in and stall on the next).
            boolean inside = c.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(target));
            boolean inReach = (!inside || stuck > JobRules.STUCK_TICKS) && (d <= JobRules.REACH || stuck > JobRules.STUCK_TICKS && d <= JobRules.FAR_REACH);
            // At the block it hammers away; walking between blocks it moves freely.
            if (!inReach) c.setActivity(dev.primordia.core.anim.Activity.NONE);
            if (!inReach) {
                walkTo(c, stand != null ? stand : target, JobRules.REACH);
                if (++stuck > JobRules.STUCK_TICKS * 2) {
                    // Still can't get there: hop to a spot it can build from, as a villager would step through.
                    BlockPos to = stand != null ? stand
                            : level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target);
                    // Inside a mountain or under a roof the highest block is no place to build from: any floor near the block is.
                    if (stand == null && to.getY() > order.y() + blueprint.sizeY() + 1) c.teleportNear(target, 0);
                    else c.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                    stuck = 0;
                }
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atCenterOf(target), dev.primordia.core.anim.Activity.HAMMER);
            if (--cooldown > 0) return;
            cooldown = ticksPerBlock;
            Building.StepResult r = Building.step(level, order, index, steps.get(index), Building.storeFor(level, order), c);
            if (r == Building.StepResult.DONE) c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (r == Building.StepResult.NEEDS_MATERIAL) {
                recheck = 0;
            }
            target = null;
            WorkData.get(c.getServer()).setDirty();
        }
    }

    // ---- gatherer ------------------------------------------------------------------------------------------

    static final class GatherGoal extends Goal {
        private final CreatureEntity c;
        private ItemEntity item;
        private int radius = 14, carry = 32, idle;
        private final dev.primordia.core.tribe.TribeWorkRules.Progress walk = new dev.primordia.core.tribe.TribeWorkRules.Progress();
        /** Places given up as out of reach, until this game time. */
        private final Map<Long, Long> avoid = new java.util.HashMap<>();

        GatherGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return hauls() && (c.tickCount + c.getId()) % 10 == 0;
        }

        @Override
        public boolean canContinueToUse() { return hauls(); }

        /** A pack creature hauling round its post; one that lives at a Nest hauls for the Nest ({@code NestGoals}). */
        private boolean hauls() { return isWorking(c, Job.HAULER) && !dev.primordia.neoforge.nest.NestJobs.lives(c); }

        @Override
        public void start() {
            Stats s = stats(c);
            radius = JobRules.gatherRadius(s);
            carry = JobRules.carryItems(s);
        }

        @Override
        public void stop() {
            item = null;
            c.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        private BlockPos post() { return c.work.post().orElse(c.blockPosition()); }

        @Override
        public void tick() {
            if (c.lifting()) return;
            ServerLevel level = (ServerLevel) c.level();
            BlockPos post = post();
            int carried = c.work.carriedCount();
            if (carried >= carry || carried > 0 && item == null && idle > 40) {
                deposit(level, post);
                return;
            }
            if (item == null || !item.isAlive()) {
                item = null;
                // No chest near the post: don't hoard what can't be stored (0.19.0 playtest: a gatherer picked up ink
                // sacs and did nothing with them). Anything carried is set down at the post.
                if ((c.tickCount + c.getId()) % 10 == 0 && Building.containers(level, post, JobRules.DEPOSIT_RADIUS).isEmpty()) {
                    idle++;
                    if (carried > 0) deposit(level, post);
                    else if (distTo(c, post) > 4) walkTo(c, post, 2);
                    return;
                }
                if ((c.tickCount + c.getId()) % 10 == 0) {
                    walk.reset();
                    long now = level.getGameTime();
                    avoid.values().removeIf(until -> now >= until);
                    List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, new AABB(post).inflate(radius),
                            e -> e.isAlive() && !e.hasPickUpDelay() && e.blockPosition().closerThan(post, radius)
                                    && !avoid.containsKey(e.blockPosition().asLong()));
                    item = items.stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
                }
                if (item == null) {
                    idle++;
                    if (distTo(c, post) > 4) walkTo(c, post, 2);
                    return;
                }
            }
            idle = 0;
            c.getLookControl().setLookAt(item);
            double left = c.distanceTo(item);
            if (left > dev.primordia.core.tribe.TribeWorkRules.reach(1.8, c.getBbWidth())) {
                if (walk.stuck(left)) { // out of reach: leave it a while and try the next one
                    avoid.put(item.blockPosition().asLong(), level.getGameTime() + dev.primordia.core.tribe.TribeWorkRules.AVOID_TICKS);
                    item = null;
                    return;
                }
                walkTo(c, item.blockPosition(), 1);
                return;
            }
            ItemStack st = item.getItem();
            int n = Math.min(st.getCount(), carry - carried);
            if (n <= 0) return;
            ItemStack taken = st.split(n);
            if (st.isEmpty()) item.discard();
            else item.setItem(st);
            c.work.carry(taken);
            c.take(item, n);
            c.lift();
            item = null;
        }

        private void deposit(ServerLevel level, BlockPos post) {
            List<Container> chests = Building.containers(level, post, JobRules.DEPOSIT_RADIUS);
            if (chests.isEmpty()) {
                if (distTo(c, post) > 3) {
                    walkTo(c, post, 2);
                    return;
                }
                // Nowhere to store it: set the load down at the post rather than carry it forever.
                for (ItemStack st : c.work.carried) net.minecraft.world.Containers.dropItemStack(level, c.getX(), c.getY() + 0.5, c.getZ(), st);
                c.work.carried.clear();
                idle = 0;
                return;
            }
            BlockPos at = ((BlockEntity) chests.get(0)).getBlockPos();
            if (distTo(c, at) > 2.5) {
                walkTo(c, at, 2);
                return;
            }
            var it = c.work.carried.iterator();
            while (it.hasNext()) {
                ItemStack s = it.next();
                for (Container chest : chests) {
                    s = HopperBlockEntity.addItem(null, chest, s, null);
                    if (s.isEmpty()) break;
                }
                if (s.isEmpty()) it.remove();
            }
            // Whatever didn't fit stays carried; the gatherer goes on collecting only once the chests have room.
            idle = 0;
            c.lift();
        }
    }

    // ---- guard ---------------------------------------------------------------------------------------------

    static final class GuardPostGoal extends Goal {
        private final CreatureEntity c;

        GuardPostGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        /** Where the guard stands now: a whistle order's spot, else its post; empty once it is no longer a posted guard. */
        private Optional<BlockPos> anchor() {
            if (!isWorking(c, Job.GUARD) || c.work.post().isEmpty()) return Optional.empty();
            return dev.primordia.neoforge.civ.war.WhistleOrders.anchor(c);
        }

        @Override
        public boolean canUse() {
            if (!isWorking(c, Job.GUARD) || c.work.post().isEmpty() || dev.primordia.neoforge.nest.NestGoals.patrols(c)) return false;
            // A tribe guard walks a patrol by day (job system step 6) unless a whistle order holds it.
            if (dev.primordia.neoforge.civ.war.WhistleOrders.anchor(c).isEmpty() && dev.primordia.neoforge.tribe.HelpOut.patrols(c)) return false;
            // A whistle order moves the guard's anchor off its post (whistle-orders-design.md).
            Optional<BlockPos> at = anchor();
            if (at.isEmpty()) return false;
            BlockPos post = at.get();
            // A target that has led the guard too far away is dropped.
            if (c.getTarget() != null && distTo(c, post) > dev.primordia.neoforge.civ.war.GuardPosts.leash(c) + 4) c.setTarget(null);
            return c.getTarget() == null;
        }

        @Override
        public void start() {
            report(c, dev.primordia.core.job.Tasks.GUARD_POST, "");
        }

        @Override
        public void tick() {
            // The post can be cleared between the goal selector's checks (the guard lost its job, its tribe role
            // changed): then do nothing and let canContinueToUse stop the goal. Never get() the post here: the old
            // anchor(c).orElse(post().get()) ran get() even when an order held the guard, and crashed (0.25.12).
            Optional<BlockPos> at = anchor();
            if (at.isEmpty()) return;
            BlockPos post = at.get();
            if (distTo(c, post) > 3) walkTo(c, post, 2);
            if (c.tickCount % dev.primordia.core.job.Ladder.THINK_TICKS == 0) report(c, dev.primordia.core.job.Tasks.GUARD_POST, "");
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }
    }
}
