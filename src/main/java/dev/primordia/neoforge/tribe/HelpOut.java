package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * The shared "Help out" rung and the hunter's scouting (job system redesign, step 4: no more idling). A member whose
 * own job has nothing it can do, or that has no job, carries dropped items to the Totem's stores, else forages. A
 * hunter with no prey scouts the edge of the claim, which also spots raiders early.
 */
public final class HelpOut {
    private HelpOut() {}

    /** Dropped items lie this long (30 s) before a helper takes them, so a chief's own drops aren't snatched. */
    static final int ITEM_AGE = 600;
    /** A Hauler takes them sooner, as it does at a Nest (10 s). */
    static final int HAULER_ITEM_AGE = 200;
    /** Stacks a helper carries before it walks to the Totem. */
    static final int CARRY_STACKS = 4;
    /** A spotted raid is told to the chief at most this often. */
    static final int SPOTTED_TICKS = 1200;

    /** Has this member nothing from its own job: no job, or its job's tasks are blocked? Guards never leave their post. */
    static boolean free(CreatureEntity c, Tribe t) {
        String role = TribeRoles.roleOf(t, c.getUUID());
        if (role.equals(Roles.GUARD)) return false;
        if (role.equals(Roles.IDLE) || role.equals(Roles.EARTHWORKS)) return true; // the road is paved at dawn, so its crew has the day
        var a = Activities.of(c.getUUID());
        return a.job().equals(role) && (a.blocked() || a.rung() == Ladder.Rung.HELP_OUT);
    }

    static boolean working(CreatureEntity c, Tribe t) {
        return !c.isBaby() && TribeGoals.order(c, t) == TribeOrder.WORK && !TribeGoals.away(c);
    }

    /** Where each member found it can't get to, until which game time: helping out writes it, and the camp's chores read it. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<CreatureEntity, java.util.Map<Long, Long>>> GIVEN_UP =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.WeakHashMap::new); // memory-only: a member tries again after a restart

    /** Whether something lies about that this member would carry home, leaving out what it has found it can't get to. */
    static boolean hasDrop(CreatureEntity c, Tribe t) {
        var given = GIVEN_UP.get().getOrDefault(c, java.util.Map.of());
        long now = c.level().getGameTime();
        return nearestDrop(c, t, ITEM_AGE, p -> given.getOrDefault(p.asLong(), 0L) > now).isPresent();
    }

    static Optional<ItemEntity> nearestDrop(CreatureEntity c, Tribe t, int age, java.util.function.Predicate<BlockPos> avoided) {
        BlockPos totem = Tribes.totemPos(t);
        List<ItemEntity> drops = c.level().getEntitiesOfClass(ItemEntity.class,
                new AABB(totem).inflate(TribeWorkRules.WORK_RANGE, 8, TribeWorkRules.WORK_RANGE),
                e -> e.isAlive() && e.getAge() >= age && !e.hasPickUpDelay() && !avoided.test(e.blockPosition()));
        return drops.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(c)));
    }

    /** Puts the stacks into the Totem's stores; what doesn't fit is dropped by the Totem. Returns false if the stores were full. */
    static boolean store(CreatureEntity c, Tribe t, List<ItemStack> load) {
        BlockPos totem = Tribes.totemPos(t);
        if (c.getServer() != null)
            dev.primordia.neoforge.job.JobToday.add(c.getServer(), t.id(), TribeRoles.roleOf(t, c.getUUID()), load.stream().mapToInt(ItemStack::getCount).sum());
        boolean fitAll = true;
        if (c.level().getBlockEntity(totem) instanceof TotemBlockEntity stores) {
            for (ItemStack s : load) {
                ItemStack left = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, stores, s, Direction.UP);
                if (!left.isEmpty()) {
                    fitAll = false;
                    net.minecraft.world.Containers.dropItemStack(c.level(), totem.getX() + 0.5, totem.getY() + 1, totem.getZ() + 0.5, left);
                }
            }
        } else {
            for (ItemStack s : load) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), s);
        }
        load.clear();
        c.level().playSound(null, totem, PrimordiaSounds.GOODS_DROP.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
        return fitAll;
    }

    /**
     * Help out: carry dropped items to the stores, else forage. Below every job's own tasks. For a Hauler ({@code job})
     * carrying is its own work: it runs with the other jobs' goals, and with nothing lying about it helps out like the rest.
     */
    static final class HelpGoal extends Goal {
        private final boolean job;
        private final CreatureEntity c;
        private final List<ItemStack> load = new ArrayList<>();
        private ItemEntity drop;
        private BlockPos forage;
        private int work, cooldown;
        private final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
        /** Places given up as out of reach, until this game time. */
        private final java.util.Map<Long, Long> avoid;

        HelpGoal(CreatureEntity c, boolean job) {
            this.c = c;
            this.avoid = GIVEN_UP.get().computeIfAbsent(c, k -> new java.util.HashMap<>());
            this.job = job;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 20 != 0) return false;
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty() || !working(c, t.get()) || !mine(t.get())) return false;
            if (!load.isEmpty() || !job && TribeGoals.carried(c) > 0) return true;
            if (--cooldown > 0) return false;
            cooldown = 3;
            drop = next(t.get()).orElse(null);
            if (drop != null) return true;
            if (job) {
                Activities.blocked(c, dev.primordia.core.job.JobCatalogue.HAULER, Tasks.HAUL, Reason.NOTHING_TO_CARRY);
                return false;
            }
            walk.reset();
            long now = c.level().getGameTime();
            ServerLevel level = (ServerLevel) c.level();
            forage = FoodSpots.of(level, t.get()).wild(level, c.blockPosition(), p -> !avoid.containsKey(p) && TribeGoals.rested(t.get(), p, now));
            if (forage == null && TribeRoles.roleOf(t.get(), c.getUUID()).equals(Roles.IDLE))
                Activities.blocked(c, Roles.IDLE, "", Reason.NO_JOB);
            return forage != null;
        }

        /** How fast it walks at this: a Hauler's crew can be quicker on its feet. */
        private double pace() {
            return job ? Crews.speed(c, dev.primordia.core.job.JobCatalogue.HAULER) : 1.0;
        }

        /** Stacks it carries at once. */
        private int stacks() {
            return job && Crews.has(c, Specialty.PORTERS) ? CARRY_STACKS * 2 : CARRY_STACKS;
        }

        /** A Hauler's own goal runs for Haulers; helping out is for whoever has nothing else to do. */
        private boolean mine(Tribe t) {
            return job ? TribeRoles.roleOf(t, c.getUUID()).equals(dev.primordia.core.job.JobCatalogue.HAULER) : free(c, t);
        }

        /** The nearest thing to carry that it hasn't given up on lately. */
        private Optional<ItemEntity> next(Tribe t) {
            walk.reset();
            long now = c.level().getGameTime();
            avoid.values().removeIf(until -> now >= until);
            return nearestDrop(c, t, age(), p -> avoid.containsKey(p.asLong()));
        }

        private int age() {
            return job || hauls() ? HAULER_ITEM_AGE : ITEM_AGE;
        }

        /** A tribe has no Haulers: its builders with nothing to build do that work. */
        private boolean hauls() {
            return TribeGoals.tribe(c).filter(t -> TribeRoles.folds(c.getServer(), t.id()) && TribeRoles.roleOf(t, c.getUUID()).equals(Roles.BUILDER)).isPresent();
        }

        @Override
        public boolean canContinueToUse() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            return t.isPresent() && working(c, t.get()) && (!job || mine(t.get()))
                    && (!load.isEmpty() || TribeGoals.carried(c) > 0 || (drop != null && drop.isAlive()) || forage != null);
        }

        @Override
        public void stop() {
            if (!load.isEmpty()) {
                for (ItemStack s : load) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), s);
                load.clear();
            }
            drop = null;
            forage = null;
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        private void report(Tribe t, String task) {
            Activities.working(c, TribeRoles.roleOf(t, c.getUUID()), job ? Ladder.Rung.JOB : Ladder.Rung.HELP_OUT, task);
        }

        @Override
        public void tick() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            // Home with a load: items to the stores, food to the Totem.
            boolean full = load.size() >= stacks() || TribeGoals.carried(c) >= TribeWorkRules.CARRY_FOOD;
            if (full || (drop == null || !drop.isAlive()) && forage == null && (!load.isEmpty() || TribeGoals.carried(c) > 0)) {
                report(t.get(), load.isEmpty() ? Tasks.FORAGE : Tasks.HAUL);
                BlockPos totem = Tribes.totemPos(t.get());
                if (TribeGoals.dist(c, totem) > TribeWorkRules.HAND_IN_RANGE + 1) {
                    TribeGoals.walkTo(c, totem, pace());
                    return;
                }
                if (!load.isEmpty() && !store(c, t.get(), load)) Activities.blocked(c, TribeRoles.roleOf(t.get(), c.getUUID()), Tasks.HAUL, Reason.STORE_FULL);
                TribeGoals.goHome(c, t.get());
                drop = null;
                return;
            }
            if (drop != null && drop.isAlive()) {
                report(t.get(), Tasks.HAUL);
                double left = c.distanceTo(drop);
                if (left > TribeWorkRules.reach(1.8, c.getBbWidth())) {
                    if (walk.stuck(left)) { // out of reach: leave it a while and try the next one
                        avoid.put(drop.blockPosition().asLong(), c.level().getGameTime() + TribeWorkRules.AVOID_TICKS);
                        drop = next(t.get()).orElse(null);
                    } else c.getNavigation().moveTo(drop, pace());
                    return;
                }
                load.add(drop.getItem().copy());
                drop.discard();
                c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                drop = load.size() < stacks() ? next(t.get()).filter(e -> e.distanceTo(c) < 16).orElse(null) : null;
                return;
            }
            if (forage == null) return;
            report(t.get(), Tasks.FORAGE);
            ServerLevel level = (ServerLevel) c.level();
            int value = TribeGoals.forageValue(level, forage);
            if (value == 0) {
                forage = null;
                return;
            }
            double left = TribeGoals.dist(c, forage);
            if (left > 2.5) {
                if (walk.stuck(left)) { // out of reach too: forage somewhere else
                    avoid.put(forage.asLong(), level.getGameTime() + TribeWorkRules.AVOID_TICKS);
                    forage = null;
                    return;
                }
                TribeGoals.walkTo(c, forage, 1.0);
                work = 0;
                return;
            }
            c.getLookControl().setLookAt(Vec3.atCenterOf(forage));
            c.setActivity(dev.primordia.core.anim.Activity.WORK);
            if (++work < dev.primordia.neoforge.civ.Moods.pace(c, dev.primordia.core.job.DayRoutine.faster(TribeWorkRules.ticksFor(TribeWorkRules.HARVEST_TICKS * TribeWorkRules.FORAGE_SLOWDOWN, 1.0)))) return;
            work = 0;
            TribeGoals.USED.get().computeIfAbsent(t.get().id(), k -> new java.util.HashMap<>()).put(forage.asLong(), level.getGameTime());
            level.playSound(null, forage, PrimordiaSounds.TRIBE_GATHER.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
            TribeGoals.carry(c, value);
            forage = null;
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
        }
    }

    /** True for a Scout, and while a hunter found no prey lately: it walks the edge of the claim instead of standing by the Totem. */
    public static boolean scouts(CreatureEntity c) {
        if (TribeGoals.doing(c, dev.primordia.core.job.JobCatalogue.SCOUT)) return true;
        if (!TribeGoals.doing(c, Roles.HUNTER) || TribeGoals.carried(c) > 0) return false;
        // One that hasn't looked yet has no time stored, which would read as 0: "just now" in a world's first moments.
        return c.getPersistentData().contains(TribeGoals.NO_PREY)
                && c.level().getGameTime() - c.getPersistentData().getLong(TribeGoals.NO_PREY) < TribeGoals.NO_PREY_TICKS;
    }

    /**
     * True for a guard by day (job system step 6): it walks a patrol round the claim instead of standing at its post.
     * At night it keeps watch at the post, and a raid on its way keeps it there too.
     */
    public static boolean patrols(CreatureEntity c) {
        if (!TribeGoals.doing(c, Roles.GUARD)) return false;
        var part = dev.primordia.core.job.DayRoutine.part(c.level().getDayTime());
        if (part == dev.primordia.core.job.DayRoutine.Part.DUSK || part == dev.primordia.core.job.DayRoutine.Part.NIGHT) return false;
        return TribeGoals.tribe(c).map(t -> RivalRaids.raidOn(t.id()).isEmpty()).orElse(false);
    }

    /** How far from the Totem a scout walks: the claim's edge, within the work range. */
    static int scoutRadius(Tribe t) {
        return Math.min(TribeWorkRules.WORK_RANGE, t.claimRadius() * 16 + 8);
    }

    /** The Scout's work, the hunter's fallback, and the guard's patrol by day: walk the edge of the claim, and warn the chief of raiders seen there. */
    static final class ScoutGoal extends Goal {
        private final CreatureEntity c;
        private BlockPos to;
        private int leg;

        ScoutGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return (c.tickCount + c.getId()) % 20 == 0 && c.getTarget() == null && (scouts(c) || patrols(c));
        }

        @Override
        public boolean canContinueToUse() {
            return c.getTarget() == null && (scouts(c) || patrols(c));
        }

        @Override
        public void start() {
            to = null;
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
        }

        @Override
        public void tick() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            if (c.tickCount % dev.primordia.core.job.Ladder.THINK_TICKS == 0)
                if (patrols(c)) Activities.working(c, Roles.GUARD, Ladder.Rung.JOB, Tasks.PATROL);
                else Activities.working(c, TribeRoles.roleOf(t.get(), c.getUUID()), Ladder.Rung.JOB, Tasks.SCOUT);
            if (to == null || TribeGoals.dist(c, to) < 3 || ++leg > 600) {
                BlockPos totem = Tribes.totemPos(t.get());
                double a = c.getRandom().nextDouble() * Math.PI * 2;
                int r = scoutRadius(t.get());
                BlockPos edge = totem.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
                // A camp under a roof or a mountain is walked through its own rooms and tunnels, not over its top.
                to = CampGround.covered(c.level(), totem)
                        ? CampGround.reach((net.minecraft.server.level.ServerLevel) c.level(), totem, r).nearest(edge, List.of()).orElse(totem)
                        : c.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, edge);
                leg = 0;
            }
            TribeGoals.walkTo(c, to, 0.9);
            if (c.tickCount % 40 == 0) spot(c, t.get());
        }
    }

    /** A scout that sees raiders tells the chief, at most once a minute. */
    static void spot(CreatureEntity c, Tribe t) {
        var raiders = c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(24), RivalRaids::isRaider);
        if (raiders.isEmpty() || c.getServer() == null) return;
        long now = c.level().getGameTime();
        var last = SPOTTED.get().get(t.id());
        if (last != null && now - last < SPOTTED_TICKS) return;
        SPOTTED.get().put(t.id(), now);
        var chief = c.getServer().getPlayerList().getPlayer(t.chief());
        if (chief != null) dev.primordia.neoforge.util.Notify.bar(chief, dev.primordia.neoforge.util.Notify.Tone.DANGER,
                "tribe.help_out.scout_spotted", c.getName().getString(), raiders.size());
    }

    static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<java.util.UUID, Long>> SPOTTED =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: when each tribe's scouts last warned
}
