package dev.primordia.neoforge.nest;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Fetching;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.nest.NestHealing;
import dev.primordia.core.nest.NestWork;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.work.JobRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.job.Jobs;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.Fetch;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.tribe.TribeLife;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * What a Nest's residents do when you are near (Nest system design, step 3): the day they keep, and the work of
 * Gatherers, Hunters, Haulers and Guards. Building itself is the pack builder's goal ({@code WorkGoals}), kept to the
 * Nest's ground; a Builder short of wood or stone fetches it as a tribe's does. Rules for finding, taking and
 * replanting are the tribe's own, so nothing in the world is used up that wasn't before.
 */
public final class NestGoals {
    private NestGoals() {}

    /** The day comes before the work (as {@code TribeLife}); fighting and orders come before both. */
    static final int DAY_PRIORITY = 4, WORK_PRIORITY = 5;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(NestGoals::kill);
    }

    public static void add(CreatureEntity c, GoalSelector goals) {
        goals.addGoal(DAY_PRIORITY, new DayGoal(c));
        goals.addGoal(WORK_PRIORITY, new GatherGoal(c));
        goals.addGoal(WORK_PRIORITY, new HuntGoal(c));
        goals.addGoal(WORK_PRIORITY, new HaulGoal(c));
        goals.addGoal(WORK_PRIORITY, new PatrolGoal(c));
        goals.addGoal(WORK_PRIORITY, new ScoutGoal(c));
        goals.addGoal(WORK_PRIORITY, new HealGoal(c));
        goals.addGoal(DAY_PRIORITY, new FetchGoal(c)); // beats a Builder's wait on wood or stone
    }

    // ---- shared --------------------------------------------------------------------------------------------------

    static void walkTo(CreatureEntity c, BlockPos p, double speed) {
        if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)) c.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
    }

    static double dist(CreatureEntity c, BlockPos p) {
        return c.position().distanceTo(Vec3.atBottomCenterOf(p));
    }

    static double skill(CreatureEntity c, String role) {
        return c.genome().map(g -> NestJobs.ratings(c.genome(), c.work.days()).get(role)).map(r -> r.skill()).orElse(1.0) * NestCare.speed(c);
    }

    /** Ticks one piece of work takes: by skill, in the day's shorter hours. */
    static int ticks(CreatureEntity c, String role, int base) {
        return DayRoutine.faster(TribeWorkRules.ticksFor(base, skill(c, role)));
    }

    static void working(CreatureEntity c, String task) {
        Activities.working(c, c.work.role(), Ladder.Rung.JOB, task);
    }

    static void blocked(CreatureEntity c, String task, String reason) {
        Activities.blocked(c, c.work.role(), task, reason);
    }

    /** A goal of one role: checked about twice a second, and stopped when the day, a meal or a fight says so. */
    abstract static class RoleGoal extends Goal {
        final CreatureEntity c;
        final String role;
        final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
        /** Places given up as out of reach, until this game time. */
        private final Map<Long, Long> avoid = new HashMap<>();
        private int wait;

        RoleGoal(CreatureEntity c, String role) {
            this.c = c;
            this.role = role;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        boolean slow() {
            if (--wait > 0) return true;
            wait = 5 + c.getRandom().nextInt(3);
            return false;
        }

        ServerLevel level() {
            return (ServerLevel) c.level();
        }

        void giveUp(BlockPos p) {
            avoid.put(p.asLong(), c.level().getGameTime() + TribeWorkRules.AVOID_TICKS);
            walk.reset();
        }

        boolean avoided(BlockPos p) {
            Long until = avoid.get(p.asLong());
            return until != null && c.level().getGameTime() < until;
        }

        int room() {
            return JobRules.carryItems(c.genome().map(g -> dev.primordia.core.part.StatCalculator.profile(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats())
                    .orElse(dev.primordia.core.part.Stats.BASE)) - c.work.carriedCount();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() {
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
            walk.reset();
        }
    }

    // ---- the day -------------------------------------------------------------------------------------------------

    /**
     * Dawn at the Nest for the meal, a break at midday, dusk round a campfire in the Nest's ground (or the Nest), and
     * the night on a Straw Bed, which mends, or on the ground round the Nest. One that got no meal rests the day out.
     */
    static final class DayGoal extends RoleGoal {
        private DayRoutine.Doing was = DayRoutine.Doing.WORK;
        private boolean ate;
        private Vec3 going;

        DayGoal(CreatureEntity c) { super(c, ""); }

        /** What to do instead of work now, or empty for work. */
        private Optional<DayRoutine.Doing> now() {
            if (!NestJobs.lives(c) || NestJobs.nestOf(c).filter(n -> NestPlaces.breathless(level(), n, c.getUUID())).isPresent() || c.getTarget() != null && c.getTarget().isAlive() || c.getLastHurtByMobTimestamp() > c.tickCount - 100 && c.getLastHurtByMob() != null) return Optional.empty();
            return NestJobs.nestOf(c).filter(n -> !n.isCamp()).map(n -> {
                DayRoutine.Doing d = NestJobs.doing(c, n);
                return d == DayRoutine.Doing.WORK && n.isUnfed(c.getUUID()) ? DayRoutine.Doing.BREAK : d;
            }).filter(d -> d != DayRoutine.Doing.WORK);
        }

        @Override
        public boolean canUse() { return !slow() && now().isPresent(); }

        @Override
        public boolean canContinueToUse() { return now().isPresent(); }

        @Override
        public void tick() {
            Optional<DayRoutine.Doing> d = now();
            Optional<NestBlockEntity> at = NestJobs.nestOf(c);
            if (d.isEmpty() || at.isEmpty()) return;
            NestBlockEntity nest = at.get();
            if (d.get() != was) ate = false;
            was = d.get();
            boolean unfed = nest.isUnfed(c.getUUID());
            if (unfed && was == DayRoutine.Doing.BREAK) Activities.blocked(c, c.work.role(), "", NestJobs.UNFED);
            else Activities.working(c, c.work.role(), Ladder.Rung.ROUTINE, was.task);
            NestJobs.Ground ground = NestJobs.ground(level(), nest);
            int i = NestJobs.index(nest, c.getUUID(), ""), n = nest.residents().size();
            switch (was) {
                case SLEEP -> sleep(nest, ground, i, n);
                case FIRE -> {
                    BlockPos fire = ground.fire().orElse(nest.getBlockPos());
                    if (!arrive(TribeLife.around(fire, i, n, 2.5), 1.5, 1.0)) return;
                    TribeLife.light(level(), fire);
                    c.getLookControl().setLookAt(Vec3.atCenterOf(fire));
                    c.setActivity(dev.primordia.core.tribe.TribeLifeRules.atHearth(i, c.level().getGameTime()));
                }
                case MEAL -> {
                    if (arrive(TribeLife.around(nest.getBlockPos(), i, n, 2.5), 1.5, 1.0)) eat(!unfed);
                }
                default -> {
                    if (!unfed) {
                        c.getNavigation().stop();
                        eat(true);
                    } else if (arrive(TribeLife.around(nest.getBlockPos(), i, n, 3), 2, 0.8)) c.setActivity(Activity.REST);
                }
            }
        }

        private void eat(boolean food) {
            c.setActivity(Activity.NONE);
            if (ate || !food) return;
            c.playEat();
            ate = true;
        }

        private void sleep(NestBlockEntity nest, NestJobs.Ground ground, int i, int n) {
            boolean bed = i < ground.beds().size();
            Vec3 at = bed ? Vec3.atBottomCenterOf(ground.beds().get(i)) : TribeLife.around(nest.getBlockPos(), i, n, 3);
            if (!arrive(at, bed ? 0.8 : 1.5, 0.9)) return;
            // No way through for a body this wide (the Nest itself may be in it): it is on its bed rather than beside the Nest.
            if (bed && TribeLife.flat(c, at) > 2.3 && c.teleportNear(ground.beds().get(i), 1)) c.getNavigation().stop();
            c.setActivity(Activity.REST);
            if (bed && c.tickCount % 100 == 0 && c.getHealth() < c.getMaxHealth()) c.heal(1);
        }

        /** Walks there; one that can't get closer stays where it got to. */
        private boolean arrive(Vec3 at, double near, double speed) {
            if (going == null || going.distanceToSqr(at) > 0.25) { // a new way: how far the last one got says nothing of it
                going = at;
                walk.reset();
                if (c.activity() == Activity.REST) c.setActivity(Activity.NONE);
            }
            // A swimmer over its place isn't at it yet.
            double left = c.livesInWater() && c.isInWater() ? c.position().distanceTo(at) : TribeLife.flat(c, at);
            if (left <= near || c.activity() == Activity.REST && left < near + 1.5 || walk.stuck(left)) {
                c.getNavigation().stop();
                return true;
            }
            c.setActivity(Activity.NONE);
            TribeLife.moveTo(c, at, speed);
            return false;
        }
    }

    // ---- gatherer ------------------------------------------------------------------------------------------------

    /** Tall plants a Gatherer cuts above the ground, so they grow again. */
    static boolean tallPlant(BlockState s) {
        return s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS);
    }

    /** Could this block be something to pick? The cheap first look; {@link #ripe} decides. */
    static final Predicate<BlockState> PLANT = s -> s.getBlock() instanceof CropBlock || s.is(Blocks.SWEET_BERRY_BUSH)
            || s.is(net.minecraft.tags.BlockTags.CAVE_VINES) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN) || tallPlant(s);

    static boolean ripe(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (tallPlant(s)) return level.getBlockState(p.below()).is(s.getBlock()) && !level.getBlockState(p.below(2)).is(s.getBlock());
        return TribeGoals.harvestValue(level, p, s) > 0;
    }

    /** Picks what is ripe at {@code p} into the creature's load: the plant's own drops, less one seed that goes back in the ground. */
    static void pick(ServerLevel level, BlockPos p, CreatureEntity c) {
        BlockState s = level.getBlockState(p);
        List<ItemStack> drops = Block.getDrops(s, level, p, null, c, ItemStack.EMPTY);
        if (s.is(Blocks.MELON)) drops = List.of(new ItemStack(Items.MELON));
        if (s.getBlock() instanceof CropBlock crop) {
            Item seed = crop.getCloneItemStack(level, p, s).getItem();
            for (ItemStack d : drops) if (d.is(seed)) {
                d.shrink(1);
                break;
            }
        }
        if (s.is(net.minecraft.tags.BlockTags.CAVE_VINES)) drops = List.of(new ItemStack(Items.GLOW_BERRIES));
        if (tallPlant(s)) level.destroyBlock(p, false, c);
        else if (s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get())) {
            drops = List.of(new ItemStack(dev.primordia.neoforge.wild.SeaMeals.SHELL_MEAT.get()));
            dev.primordia.neoforge.wild.SeaMeals.ShellBed.open(level, p);
        } else if (s.is(dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get())) {
            drops = List.of(new ItemStack(dev.primordia.neoforge.wild.CaveMeals.GRUBS.get()));
            dev.primordia.neoforge.wild.CaveMeals.GrubNest.open(level, p);
        } else if (s.is(Blocks.SEA_PICKLE)) {
            drops = List.of(new ItemStack(Items.SEA_PICKLE));
            level.setBlock(p, s.setValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES, s.getValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES) - 1), Block.UPDATE_ALL);
        } else TribeGoals.harvest(level, p, s, c);
        for (ItemStack d : drops) c.work.carry(d);
    }

    /** What a Gatherer finds where nothing is ripe: a fish at open water, roots in the grass. Nothing there is used up. */
    static ItemStack forage(ServerLevel level, BlockPos p) {
        if (TribeGoals.forageValue(level, p) == 0) return ItemStack.EMPTY;
        return new ItemStack(level.getBlockState(p).getFluidState().is(FluidTags.WATER) ? Items.COD : Items.BEETROOT);
    }

    /** Foraging spots used lately, until they are rested: shared by every Nest near them. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<Long, Long>> RESTING = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a restart frees them

    static final class GatherGoal extends RoleGoal {
        private BlockPos target;
        private boolean foraging;
        private int work, cooldown;

        GatherGoal(CreatureEntity c) { super(c, Roles.GATHERER); }

        @Override
        public boolean canUse() {
            if (slow() || !NestJobs.does(c, role)) return false;
            if (room() <= 0) return true;
            if (--cooldown > 0) return target != null;
            target = NestJobs.nestOf(c).map(this::find).orElse(null);
            if (target != null || c.work.carriedCount() > 0) return true;
            cooldown = 10; // about five seconds
            blocked(c, Tasks.HARVEST, Reason.NOTHING_RIPE);
            return false;
        }

        private BlockPos find(NestBlockEntity nest) {
            ServerLevel level = level();
            walk.reset();
            work = 0;
            foraging = false;
            Comparator<BlockPos> near = Comparator.comparingDouble(p -> p.distSqr(c.blockPosition()));
            var place = nest.place();
            Optional<BlockPos> ripe = NestJobs.find(level, nest.getBlockPos(), nest.radius(), NestPlaces.plantsUp(place), s -> NestPlaces.plant(place, s), 4096).stream()
                    .filter(p -> !avoided(p) && NestPlaces.ripe(level, p)).min(near);
            if (ripe.isPresent()) return ripe.get();
            long now = level.getGameTime();
            RESTING.get().values().removeIf(until -> now >= until);
            foraging = true;
            return BlockPos.findClosestMatch(NestPlaces.footing(level, nest, c), 16, 4, p -> NestJobs.inGround(nest, p, 0) && !avoided(p)
                    && NestPlaces.forage(place, level, p) != null && !RESTING.get().containsKey(p.asLong())).map(BlockPos::immutable).orElse(null);
        }

        @Override
        public boolean canContinueToUse() {
            return NestJobs.does(c, role) && (target != null || c.work.carriedCount() > 0);
        }

        @Override
        public void tick() {
            Optional<NestBlockEntity> at = NestJobs.nestOf(c);
            if (at.isEmpty()) return;
            if (target == null || room() <= 0) {
                working(c, Tasks.HARVEST);
                c.setActivity(Activity.NONE);
                NestJobs.bringHome(c, at.get(), walk, Tasks.HARVEST);
                return;
            }
            ServerLevel level = level();
            if (foraging ? NestPlaces.forage(at.get().place(), level, target) == null : !NestPlaces.ripe(level, target)) {
                target = find(at.get());
                return;
            }
            double left = dist(c, target);
            if (left > TribeWorkRules.reach(foraging ? 2.5 : 2.0, c.getBbWidth())) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) {
                    giveUp(target);
                    target = find(at.get());
                } else walkTo(c, target, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atCenterOf(target), Activity.HARVEST);
            working(c, foraging ? Tasks.FORAGE : Tasks.HARVEST);
            if (++work < ticks(c, role, TribeWorkRules.HARVEST_TICKS * (foraging ? TribeWorkRules.FORAGE_SLOWDOWN : 1))) return;
            if (foraging) {
                ItemStack found = new ItemStack(NestPlaces.forage(at.get().place(), level, target));
                RESTING.get().put(target.asLong(), level.getGameTime() + TribeWorkRules.SPOT_REST_TICKS);
                level.playSound(null, target, (found.is(Items.COD) ? PrimordiaSounds.TRIBE_FISH : PrimordiaSounds.TRIBE_GATHER).get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
                c.work.carry(found);
            } else {
                pick(level, target, c);
                c.swing(InteractionHand.MAIN_HAND);
            }
            target = room() > 0 ? find(at.get()) : null;
        }
    }

    // ---- hunter --------------------------------------------------------------------------------------------------

    static final class HuntGoal extends RoleGoal {
        private int cooldown;

        HuntGoal(CreatureEntity c) { super(c, Roles.HUNTER); }

        @Override
        public boolean canUse() {
            if (slow() || !NestJobs.does(c, role)) return false;
            if (c.work.carriedCount() > 0) return true; // one kill, one trip: meat doesn't lie about
            if (--cooldown > 0) return false;
            cooldown = 6;
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null) return false;
            int r = nest.radius() + NestWork.HUNT_BEYOND;
            LivingEntity best = NestLand.prey(level(), nest, r, c).stream().min(Comparator.comparingDouble(a -> a.distanceToSqr(c))).orElse(null);
            if (best == null) {
                blocked(c, Tasks.HUNT, Reason.NO_PREY);
                return false;
            }
            working(c, Tasks.HUNT);
            c.setTarget(best); // the melee goal takes it from here
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return NestJobs.does(c, role) && c.work.carriedCount() > 0;
        }

        @Override
        public void tick() {
            working(c, Tasks.HUNT);
            NestJobs.nestOf(c).ifPresent(n -> NestJobs.bringHome(c, n, walk, Tasks.HUNT));
        }
    }

    /** A resident Hunter's kill goes into its load instead of on the ground: the meat, the hide, and a bone. */
    private static void kill(LivingDropsEvent e) {
        if (!(e.getSource().getEntity() instanceof CreatureEntity c) || !(c.level() instanceof ServerLevel) || !NestJobs.lives(c)
                || !c.work.role().equals(Roles.HUNTER) || !(e.getEntity() instanceof Animal || NestLand.catchable(e.getEntity()))) return;
        for (ItemEntity i : e.getDrops()) c.work.carry(i.getItem().copy());
        LivingEntity prey = e.getEntity();
        if (prey instanceof Cow || prey instanceof Pig || prey instanceof Sheep) c.work.carry(new ItemStack(Items.BONE));
        e.setCanceled(true);
        if (c.getTarget() == prey) c.setTarget(null);
    }

    // ---- hauler --------------------------------------------------------------------------------------------------

    static final class HaulGoal extends RoleGoal {
        /** Things lie this long before a Hauler takes them, so what you just threw down is still yours. */
        private static final int AGE = 200;
        private ItemEntity item;

        HaulGoal(CreatureEntity c) { super(c, JobCatalogue.HAULER); }

        private ItemEntity find(NestBlockEntity nest) {
            walk.reset();
            var chests = NestJobs.chests(level(), nest);
            boolean[] nowhere = {false};
            ItemEntity found = level().getEntitiesOfClass(ItemEntity.class, new AABB(nest.getBlockPos()).inflate(nest.radius(), NestPlaces.looseUp(nest.place()), nest.radius()), e -> {
                if (!e.isAlive() || e.hasPickUpDelay() || e.getAge() < AGE || avoided(e.blockPosition()) || !NestJobs.inGround(nest, e.blockPosition(), 0)) return false;
                if (NestJobs.takes(nest, chests, e.getItem())) return true;
                nowhere[0] = true;
                return false;
            }).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(c))).orElse(null);
            if (found == null && !clear(nest, chests))
                blocked(c, Tasks.HAUL, nowhere[0] ? chests.isEmpty() ? NestJobs.NO_CHEST : Reason.STORE_FULL : Reason.NOTHING_TO_CARRY);
            return found;
        }

        /** With the item store over half full, takes a stack out of it for the chests. The Hauler does this from beside the Nest. */
        private boolean clear(NestBlockEntity nest, List<net.minecraft.world.Container> chests) {
            var store = nest.yard().store();
            if (chests.isEmpty() || store.used() * 2 <= store.open() || c.work.carriedCount() > 0) return false;
            if (dist(c, nest.getBlockPos()) > TribeWorkRules.reach(2.5, c.getBbWidth())) {
                walkTo(c, nest.getBlockPos(), 1.0);
                working(c, Tasks.HAUL);
                return true;
            }
            for (int i = 0; i < store.getContainerSize(); i++) {
                ItemStack s = store.getItem(i);
                if (s.isEmpty() || chests.stream().noneMatch(x -> NestJobs.fits(x, s))) continue;
                c.work.carry(store.removeItem(i, room()));
                return true;
            }
            return false;
        }

        @Override
        public boolean canUse() {
            if (slow() || !NestJobs.does(c, role)) return false;
            item = room() > 0 ? NestJobs.nestOf(c).map(this::find).orElse(null) : null;
            return item != null || c.work.carriedCount() > 0;
        }

        @Override
        public boolean canContinueToUse() {
            return NestJobs.does(c, role) && (item != null && item.isAlive() || c.work.carriedCount() > 0);
        }

        @Override
        public void tick() {
            if (c.lifting()) return;
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null) return;
            working(c, Tasks.HAUL);
            if (item == null || !item.isAlive() || room() <= 0) {
                item = null;
                NestJobs.bringHome(c, nest, walk, Tasks.HAUL);
                return;
            }
            double left = c.distanceTo(item);
            if (left > TribeWorkRules.reach(1.8, c.getBbWidth())) {
                if (walk.stuck(left)) {
                    giveUp(item.blockPosition());
                    item = null;
                } else walkTo(c, item.blockPosition(), 1.0);
                return;
            }
            ItemStack st = item.getItem().copy();
            int n = Math.min(st.getCount(), room());
            c.work.carry(st.split(n));
            if (st.isEmpty()) item.discard();
            else item.setItem(st);
            c.lift();
            item = room() > 0 ? find(nest) : null;
        }
    }

    // ---- guard ---------------------------------------------------------------------------------------------------

    /** By day a Guard walks round the Nest's ground; from dusk it holds its watch at the Nest ({@code GuardPostGoal}). */
    public static boolean patrols(CreatureEntity c) {
        if (!NestJobs.does(c, Roles.GUARD)) return false;
        DayRoutine.Part p = DayRoutine.part(c.level().getDayTime());
        return p != DayRoutine.Part.DUSK && p != DayRoutine.Part.NIGHT;
    }

    static final class PatrolGoal extends RoleGoal {
        private BlockPos to;

        PatrolGoal(CreatureEntity c) { super(c, Roles.GUARD); }

        @Override
        public boolean canUse() { return !slow() && patrols(c); }

        @Override
        public boolean canContinueToUse() { return patrols(c); }

        @Override
        public void tick() {
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null) return;
            working(c, Tasks.PATROL);
            if (to == null || dist(c, to) < 3 || walk.stuck(dist(c, to))) {
                walk.reset();
                double a = c.getRandom().nextDouble() * Math.PI * 2, r = nest.radius() * 0.7;
                BlockPos edge = NestPlaces.round(level(), nest, a, r).orElse(null);
                if (edge == null) return;
                to = edge;
            }
            walkTo(c, to, 0.9);
        }
    }

    // ---- scout ---------------------------------------------------------------------------------------------------

    /** A Scout walks the edge of the ground and a little past it. What it sees is worked out by {@link NestScouts}. */
    static final class ScoutGoal extends RoleGoal {
        private BlockPos to;

        ScoutGoal(CreatureEntity c) { super(c, JobCatalogue.SCOUT); }

        @Override
        public boolean canUse() { return !slow() && NestJobs.does(c, role); }

        @Override
        public boolean canContinueToUse() { return NestJobs.does(c, role); }

        @Override
        public void tick() {
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null) return;
            working(c, Tasks.SCOUT);
            if (to == null || dist(c, to) < 3 || walk.stuck(dist(c, to))) {
                walk.reset();
                double a = c.getRandom().nextDouble() * Math.PI * 2, r = nest.radius() * (0.8 + c.getRandom().nextDouble() * 0.4);
                BlockPos edge = NestPlaces.round(level(), nest, a, r).orElse(null);
                if (edge == null) return;
                to = edge;
            }
            walkTo(c, to, 1.0);
        }
    }

    // ---- healer --------------------------------------------------------------------------------------------------

    /**
     * A Healer goes to the owner's downed and hurt creatures in the ground, one Healer each, and with nobody hurt sits
     * by an egg there. Mending costs the Nest's food; it raises a downed one only with no enemy near ({@link NestHealing}).
     */
    static final class HealGoal extends RoleGoal {
        private CreatureEntity patient;
        /** Health the food it took from the Nest still pays for. */
        private float paid;
        private String waits = Reason.NOBODY_HURT;
        private BlockPos egg;
        private int care;

        HealGoal(CreatureEntity c) { super(c, JobCatalogue.HEALER); }

        private boolean needs(CreatureEntity o, NestBlockEntity nest) {
            return o != c && o.isAlive() && o.isTame() && nest.owner() != null && nest.owner().equals(o.getOwnerUUID())
                    && (o.isDowned() || o.getHealth() < o.getMaxHealth()) && NestJobs.inGround(nest, o.blockPosition(), 0);
        }

        /** Whether it can help this hurt one now; if not, {@link #waits} says why. */
        private boolean canHelp(CreatureEntity o, NestBlockEntity nest) {
            if (o.isDowned() ? enemyNear(o) : nest.food() == 0 && paid < NestHealing.MENDS_HURT) {
                waits = o.isDowned() ? NestJobs.ENEMY_NEAR : NestJobs.UNFED;
                return false;
            }
            return true;
        }

        private boolean enemyNear(CreatureEntity o) {
            return !level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, o.getBoundingBox().inflate(NestHealing.SAFE),
                    m -> m.isAlive() && m.distanceToSqr(o) <= NestHealing.SAFE * NestHealing.SAFE
                            && (m instanceof net.minecraft.world.entity.monster.Enemy || Raids.isRaider(m) || !o.isAlliedTo(m) && m.getTarget() instanceof CreatureEntity t && t.isAlliedTo(o))).isEmpty();
        }

        /** Another Healer already cares for it. */
        private boolean taken(CreatureEntity o, NestBlockEntity nest) {
            return !level().getEntitiesOfClass(CreatureEntity.class, new AABB(nest.getBlockPos()).inflate(nest.radius(), 16, nest.radius()),
                    h -> h != c && h.field.patient == o && NestJobs.does(h, role)).isEmpty();
        }

        private void leave() {
            patient = null;
            c.field.patient = null;
        }

        @Override
        public void stop() {
            super.stop();
            leave();
        }

        private boolean find() {
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null) return false;
            waits = Reason.NOBODY_HURT;
            CreatureEntity next = level().getEntitiesOfClass(CreatureEntity.class, new AABB(nest.getBlockPos()).inflate(nest.radius(), 16, nest.radius()),
                    o -> needs(o, nest) && !avoided(o.blockPosition()) && !taken(o, nest) && canHelp(o, nest)).stream()
                    .min(Comparator.<CreatureEntity>comparingInt(o -> o.isDowned() ? 0 : 1).thenComparingDouble(o -> o.getHealth() / o.getMaxHealth())).orElse(null);
            if (next != patient) care = 0;
            patient = next;
            c.field.patient = next;
            egg = patient != null ? null : NestJobs.ground(level(), nest).eggs().stream()
                    .filter(p -> level().getBlockState(p).is(dev.primordia.neoforge.Primordia.CREATURE_EGG.get())).findFirst().orElse(null);
            return patient != null || egg != null;
        }

        @Override
        public boolean canUse() {
            if (slow() || !NestJobs.does(c, role)) return false;
            if (find()) return true;
            blocked(c, Tasks.HEAL, waits);
            return false;
        }

        @Override
        public boolean canContinueToUse() { return NestJobs.does(c, role) && (patient != null || egg != null); }

        @Override
        public void tick() {
            NestBlockEntity nest = NestJobs.nestOf(c).orElse(null);
            if (nest == null || (patient == null ? c.tickCount % 20 == 0 : !needs(patient, nest) || c.tickCount % 20 == 0 && !canHelp(patient, nest)) && !find()) return;
            if (patient == null && egg == null) return; // nobody left to tend; every other tick runs without asking canContinueToUse first
            working(c, patient != null ? Tasks.HEAL : Tasks.WARM);
            BlockPos at = patient != null ? patient.blockPosition() : egg;
            double left = patient != null ? c.distanceTo(patient) : dist(c, egg);
            if (left > TribeWorkRules.reach(2, (c.getBbWidth() + (patient != null ? patient.getBbWidth() : 1)) / 2)) {
                c.setActivity(Activity.NONE);
                if (walk.stuck(left)) {
                    giveUp(at);
                    leave();
                    egg = null;
                } else walkTo(c, at, 1.1);
                return;
            }
            walk.reset();
            c.getNavigation().stop();
            c.getLookControl().setLookAt(Vec3.atCenterOf(at));
            if (patient == null) {
                c.setActivity(Activity.REST);
                return;
            }
            c.workAt(Vec3.atCenterOf(at), Activity.HEAL);
            if (dev.primordia.neoforge.form.Shaken.is(c)) {
                care = 0;
                return;
            }
            if (++care < ticks(c, role, patient.isDowned() ? NestHealing.RAISE : NestHealing.CARE)) return;
            care = 0;
            if (patient.isDowned()) {
                dev.primordia.neoforge.entity.BossThreat.gotUp(c, patient);
                patient.getUp(NestHealing.UP_AT);
            } else {
                float mend = Math.min(NestHealing.mends(level().getGameTime() - patient.field.hurtAt), patient.getMaxHealth() - patient.getHealth());
                paid += nest.takeFood(NestHealing.food(paid, mend)) * NestHealing.HEALTH_PER_FOOD;
                if (paid <= 0) return;
                mend = Math.min(mend, paid);
                paid -= mend;
                dev.primordia.neoforge.entity.BossThreat.healed(c, patient, mend);
                patient.heal(mend);
            }
            level().sendParticles(Motes.BOND.type(), patient.getX(), patient.getEyeY(), patient.getZ(), 2, 0.3, 0.2, 0.3, 0);
        }
    }

    /** Whether this Healer has a hurt or downed one in its care. */
    public static boolean tendsForTest(CreatureEntity c) {
        return c.field.patient != null;
    }

    // ---- builder -------------------------------------------------------------------------------------------------

    /** A Builder waiting on wood or stone, or with nothing to build, fetches some to the Nest's store. */
    static final class FetchGoal extends Fetch.FetchGoal {
        FetchGoal(CreatureEntity c) { super(c); }

        @Override
        protected boolean ready() {
            return NestJobs.does(c, Roles.BUILDER);
        }

        private Optional<NestBlockEntity> nest() {
            return NestJobs.nestOf(c);
        }

        @Override
        protected Optional<Fetching.Want> want() {
            var a = Activities.of(c.getUUID());
            if (nest().filter(n -> n.place() == dev.primordia.core.dwell.Dwelling.WATER).isPresent() && a.blocked() && Reason.code(a.reason()).equals(Reason.NO_PLANS))
                return Fetching.reefStock(NestJobs.stores((ServerLevel) c.level(), nest().get()).stream()
                        .mapToInt(x -> Fetching.BED_ITEMS.stream().mapToInt(id -> x.countItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id)))).sum()).sum());
            return nest().flatMap(n -> Fetch.want(c, which -> {
                int count = 0;
                for (var chest : NestJobs.stores((ServerLevel) c.level(), n))
                    for (int i = 0; i < chest.getContainerSize(); i++) if (which.test(chest.getItem(i))) count += chest.getItem(i).getCount();
                return count;
            }));
        }

        @Override
        protected boolean inGround(BlockPos p) {
            return nest().map(n -> NestJobs.inGround(n, p, 0)).orElse(false);
        }

        @Override
        protected BlockPos from() {
            return nest().map(n -> NestPlaces.footing((ServerLevel) c.level(), n, c)).orElse(c.blockPosition());
        }

        @Override
        protected Optional<BlockPos> home() {
            return nest().map(NestBlockEntity::getBlockPos);
        }

        @Override
        protected void store(List<ItemStack> load) {
            nest().ifPresent(n -> {
                for (ItemStack s : load) {
                    ItemStack rest = NestJobs.put(NestJobs.stores((ServerLevel) c.level(), n), s);
                    n.yard().bring(NestYard.id(s), s.getCount() - rest.getCount());
                    if (!rest.isEmpty()) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), rest);
                }
                load.clear();
            });
        }

        @Override
        protected double skill() {
            return NestGoals.skill(c, Roles.BUILDER);
        }
    }
}
