package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import dev.primordia.core.tribe.TribeMember;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What tribe members do beyond the creature jobs (Tribe spec, "Roles" and "Orders"). Gatherers harvest ripe crops and
 * berries around the Totem and replant them; hunters hunt food animals above the breeding floor; both carry food home
 * and hand it in at the Totem. Follow makes members follow the chief and fight what the chief hits; Hold under the alarm sends them
 * to the Totem to fight anything hostile in the claim. Role goals run only under the Work order.
 */
public final class TribeGoals {
    private TribeGoals() {}

    /** Above the creature jobs (5) and following (6); below fighting (4) so a member defends itself first. */
    static final int ORDER_PRIORITY = 3, ROLE_PRIORITY = 5;

    /** Food a member is carrying home, by member. Lost if the member unloads, which costs little. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Integer>> CARRIED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: food carried home, lost if the member unloads

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TribeGoals::chiefAttacks);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, TribeGoals::trapped); // before anything counts it as a kill
        NeoForge.EVENT_BUS.addListener(TribeGoals::died);
        TribeLife.register(); // camp life: the dusk gathering, sleep, chats, play, the welcome home
        // Gatherers walk the fields they farm, so tribe members never trample farmland.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.groupOwner().isPresent()) e.setCanceled(true);
        });
    }

    public static void add(CreatureEntity c, GoalSelector goals, GoalSelector targets) {
        goals.addGoal(ORDER_PRIORITY - 1, new Party.PartyGoal(c)); // a party command comes before following
        goals.addGoal(ORDER_PRIORITY, new RallyGoal(c));
        goals.addGoal(ORDER_PRIORITY, new DefendGoal(c));
        goals.addGoal(ORDER_PRIORITY, new CrewOrders.CalledGoal(c));
        goals.addGoal(ROLE_PRIORITY, new HarvestGoal(c));
        goals.addGoal(ROLE_PRIORITY, new HuntGoal(c));
        goals.addGoal(ROLE_PRIORITY, new HelpOut.ScoutGoal(c)); // a hunter with no prey, or a guard by day, walks the claim's edge
        goals.addGoal(ROLE_PRIORITY, new HelpOut.HelpGoal(c, true)); // a Hauler carries what lies about
        goals.addGoal(ROLE_PRIORITY, new Healers.HealGoal(c));
        goals.addGoal(ORDER_PRIORITY - 1, new Healers.CarryGoal(c)); // whatever the order
        goals.addGoal(ROLE_PRIORITY, new Fishers.FishGoal(c)); // brief T3
        RivalLife.add(c, goals); // a rival camp's members keep a day of their own
        goals.addGoal(ROLE_PRIORITY, new TownJobs.MineGoal(c)); // the town's own jobs, from its job boards
        goals.addGoal(ROLE_PRIORITY, new TownJobs.CryGoal(c));
        goals.addGoal(TribeLife.GATHER_PRIORITY, new Fetch.FetchGoal(c)); // beats a builder's wait on wood or stone; gives way to the day
        // Help out, after every job's own goals. The camp's furnaces and Crafters are asked first: they wait while something lies about to
        // carry, but not for wild food, of which there is always more.
        goals.addGoal(dev.primordia.core.job.Ladder.Rung.HELP_OUT.priority(), new TownCrewGoal(c)); // a town is levelled before anybody forages for it
        CampChores.add(c, goals);
        goals.addGoal(dev.primordia.core.job.Ladder.Rung.HELP_OUT.priority(), new HelpOut.HelpGoal(c, false));
        TribeLife.add(c, goals);
        TribeTools.addGoals(c, goals); // a spear is thrown, and weapons hack at a rival's Totem (brief T1)
        // Guards clear monsters off the tribe's land on their own, from further off and without needing a clear line
        // of sight (playtest 0.25.8: guards stood by while zombies walked the camp); everyone joins under Hold.
        targets.addGoal(4, new NearestAttackableTargetGoal<>(c, Monster.class, 10, false, false,
                e -> !(e instanceof Creeper) && !c.isBaby() && meetsRaiders(c) && inClaim(c, e)) {
            @Override
            protected double getFollowDistance() { return Math.max(GUARD_SIGHT, super.getFollowDistance()); }
        });
        // Night prowlers after the Totem's food: every grown member fights them, whatever the order.
        targets.addGoal(3, new NearestAttackableTargetGoal<>(c, CreatureEntity.class, 10, true, false,
                e -> NightProwlers.isProwler(e) && !c.isBaby() && tribe(c).isPresent()));
        // Rival raiders on the tribe's land: guards always meet them, and so does everyone told to defend. Raiders are
        // creatures, not monsters, so the guard job's own monster goal never saw them (playtest: guards idle in a raid).
        targets.addGoal(2, new NearestAttackableTargetGoal<>(c, CreatureEntity.class, 10, false, false,
                e -> RivalRaids.isRaider(e) && !c.isBaby() && meetsRaiders(c) && inClaim(c, e)));
    }

    /** How far a guard or defender spots a monster on the tribe's land. */
    static final double GUARD_SIGHT = 24;

    /** A guard not out with the chief's party, or any member under the Hold order. */
    public static boolean meetsRaiders(CreatureEntity c) {
        Optional<Tribe> t = tribe(c);
        if (t.isEmpty()) return false;
        return order(c, t.get()) == TribeOrder.HOLD
                || (!follows(c) && TribeRoles.roleOf(t.get(), c.getUUID()).equals(Roles.GUARD));
    }

    // ---- shared -----------------------------------------------------------------------------------------------

    /** The member's tribe, checked cheaply first, and only for working, standing members. */
    static Optional<Tribe> tribe(CreatureEntity c) {
        if (c.groupOwner().isEmpty() || c.isDowned() || !(c.level() instanceof ServerLevel)) return Optional.empty();
        return TribeRoles.tribeOf(c);
    }

    static TribeOrder order(CreatureEntity c, Tribe t) {
        return TribeMove.underway(c.getServer(), t.id()) ? TribeOrder.FOLLOW : TribeRoles.work(c.getServer(), t).order(); // a packed camp follows its chief
    }

    static boolean doing(CreatureEntity c, String role) {
        Optional<Tribe> t = tribe(c);
        return t.isPresent() && order(c, t.get()) == TribeOrder.WORK && !away(c) && TribeRoles.roleOf(t.get(), c.getUUID()).equals(role);
    }

    /** When a hunter last found no prey (game time); it scouts for a while after ({@link HelpOut#scouts}). */
    public static final String NO_PREY = "PrimordiaNoPrey";
    static final int NO_PREY_TICKS = 400;

    /**
     * Gatherers gather, and when food is under a day (the urgent-need rung) so does everyone but guards and hunters.
     * Builders with no plans and members with no job help out instead ({@link HelpOut}); hunters with no prey scout.
     */
    public static boolean gathers(CreatureEntity c) {
        if (doing(c, Roles.GATHERER)) return true;
        Optional<Tribe> t = tribe(c);
        if (t.isEmpty() || c.isBaby() || order(c, t.get()) != TribeOrder.WORK || away(c)) return false;
        double days = dev.primordia.core.job.AutoCounts.foodDays(t.get().food(), t.get().population());
        return dev.primordia.core.job.Needs.onFood(TribeRoles.roleOf(t.get(), c.getUUID()), days);
    }

    /** Reports a task running ({@code reason} empty) or blocked to the member's activity, under its tribe role. */
    static void report(CreatureEntity c, String task, String reason) {
        Optional<Tribe> t = tribe(c);
        String job = t.map(x -> TribeRoles.roleOf(x, c.getUUID())).orElse(Roles.IDLE);
        if (reason.isEmpty()) dev.primordia.neoforge.job.Activities.working(c, job, dev.primordia.core.job.Ladder.Rung.JOB, task);
        else dev.primordia.neoforge.job.Activities.blocked(c, job, task, reason);
    }

    static boolean defending(CreatureEntity c) {
        return tribe(c).map(t -> order(c, t) == TribeOrder.HOLD).orElse(false);
    }

    /** Within the tribe's claim around the Totem (a square of chunks, taken here as the radius in blocks). */
    static boolean inClaim(CreatureEntity c, LivingEntity e) {
        Optional<Tribe> t = tribe(c);
        if (t.isEmpty()) return false;
        int r = t.get().claimRadius() * 16 + 8;
        BlockPos totem = Tribes.totemPos(t.get());
        return Math.abs(e.getBlockX() - totem.getX()) <= r && Math.abs(e.getBlockZ() - totem.getZ()) <= r;
    }

    static void walkTo(CreatureEntity c, BlockPos pos, double speed) {
        if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)) c.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, speed);
    }

    static double dist(CreatureEntity c, BlockPos pos) {
        return c.position().distanceTo(Vec3.atBottomCenterOf(pos));
    }

    static int carried(CreatureEntity c) {
        return CARRIED.get().getOrDefault(c.getUUID(), 0);
    }

    static void carry(CreatureEntity c, int points) {
        CARRIED.get().merge(c.getUUID(), points, Integer::sum);
    }

    /** How each member's walk home with a load is going, to notice one that can't get there. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, TribeWorkRules.Progress>> HOME_WALK = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a walk starts over after a restart

    /**
     * Walks the load home and hands it in within {@link TribeWorkRules#HAND_IN_RANGE} of the Totem. Returns true once
     * handed in. Food over the Totem's cap is lost, as when the chief drops it there.
     */
    static boolean goHome(CreatureEntity c, Tribe t) { return goHome(c, t, SmokeRack.smokes(TribeRoles.roleOf(t, c.getUUID()))); }

    /** The same, for a load of meat or fish ({@code smokes}) or one that the Smoke Rack has no use for. */
    static boolean goHome(CreatureEntity c, Tribe t, boolean smokes) {
        BlockPos totem = Tribes.totemPos(t);
        double left = dist(c, totem);
        if (left > TribeWorkRules.reach(TribeWorkRules.HAND_IN_RANGE + 1, c.getBbWidth())) {
            // A body too wide for the way back is brought home rather than left pacing with its load.
            if (HOME_WALK.get().computeIfAbsent(c.getUUID(), k -> new TribeWorkRules.Progress()).stuck(left)) {
                HOME_WALK.get().remove(c.getUUID());
                c.teleportNear(totem.above(), 2);
                return false;
            }
            walkTo(c, totem, 1.0);
            return false;
        }
        HOME_WALK.get().remove(c.getUUID());
        int load = CARRIED.get().getOrDefault(c.getUUID(), 0);
        CARRIED.get().remove(c.getUUID());
        if (load > 0 && c.getServer() != null) {
            int stored = Tribes.storeFood(c.getServer(), t.id(), load);
            dev.primordia.neoforge.job.JobToday.add(c.getServer(), t.id(), TribeRoles.roleOf(t, c.getUUID()), stored);
            // Meat and fish a full store turns away go on the Smoke Rack (brief T extra).
            if (stored < load && smokes)
                SmokeRack.keep(c.getServer(), t, load - stored);
            c.level().playSound(null, totem, PrimordiaSounds.GOODS_DROP.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
        }
        return true;
    }

    // ---- gatherer ---------------------------------------------------------------------------------------------

    /** Food points one harvest of this block gives before skill and diet, or 0 if it isn't ripe food. */
    public static int harvestValue(ServerLevel level, BlockPos pos, BlockState s) {
        Block b = s.getBlock();
        if (b instanceof CropBlock crop) {
            if (!crop.isMaxAge(s)) return 0;
            if (b == Blocks.CARROTS) return 3;
            if (b == Blocks.WHEAT) return 2;
            return 1; // potatoes, beetroot and modded crops
        }
        if (b instanceof SweetBerryBushBlock) return s.getValue(SweetBerryBushBlock.AGE) >= 2 ? 4 : 0;
        if (CaveVines.hasGlowBerries(s)) return 2;
        if (b == dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get()) return dev.primordia.neoforge.wild.CaveMeals.GrubNest.full(s) ? 4 : 0;
        if (b == Blocks.MELON || b == Blocks.PUMPKIN) {
            // Only fruit that grew from a stem, so a player's pumpkin decorations are safe.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                Block n = level.getBlockState(pos.relative(d)).getBlock();
                if (n == Blocks.ATTACHED_MELON_STEM || n == Blocks.ATTACHED_PUMPKIN_STEM) return b == Blocks.MELON ? 6 : 3;
            }
        }
        return 0;
    }

    /** Foraging spots each tribe used lately: tribe → block → game time. Not saved; a restart just frees them. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Map<Long, Long>>> USED = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: foraging spots used lately

    static boolean rested(Tribe t, BlockPos p, long now) {
        return rested(t, p.asLong(), now);
    }

    static boolean rested(Tribe t, long p, long now) {
        Map<Long, Long> used = USED.get().get(t.id());
        if (used == null) return true;
        used.values().removeIf(at -> now - at > TribeWorkRules.SPOT_REST_TICKS);
        return !used.containsKey(p);
    }

    /**
     * Food a gatherer gets foraging here when nothing is ripe: fishing at a water source open to the sky above it,
     * roots and seeds at grass or ferns. Nothing is broken or changed.
     */
    public static int forageValue(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && s.getFluidState().isSource()
                && level.getBlockState(p.above()).isAir()) return TribeWorkRules.FISH_FOOD;
        Block b = s.getBlock();
        if (b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS || b == Blocks.FERN || b == Blocks.LARGE_FERN) return TribeWorkRules.FORAGE_FOOD;
        return 0;
    }

    /** The same for a gatherer who swims when {@code swims}: seagrass and kelp under water are forage too. */
    static int forageValue(ServerLevel level, BlockPos p, boolean swims) {
        int dry = forageValue(level, p);
        if (dry > 0 || !swims) return dry;
        BlockState s = level.getBlockState(p);
        return s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) ? TribeWorkRules.FORAGE_FOOD : 0;
    }

    /** What is ripe for a gatherer who swims: a full Shell Bed too. */
    static int harvestValue(ServerLevel level, BlockPos p, BlockState s, boolean swims) {
        if (swims && s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get())) return dev.primordia.neoforge.wild.SeaMeals.ShellBed.full(s) ? 5 : 0;
        return harvestValue(level, p, s);
    }

    /** Harvests and replants: crops go back to age 0, bushes and vines keep growing, stem fruit is taken. */
    public static void harvest(ServerLevel level, BlockPos pos, BlockState s, CreatureEntity by) {
        Block b = s.getBlock();
        if (b instanceof CropBlock crop) level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
        else if (b instanceof SweetBerryBushBlock) level.setBlock(pos, s.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_ALL);
        else if (CaveVines.hasGlowBerries(s)) level.setBlock(pos, s.setValue(CaveVines.BERRIES, false), Block.UPDATE_ALL);
        else if (s.is(dev.primordia.neoforge.wild.SeaMeals.SHELL_BED.get())) dev.primordia.neoforge.wild.SeaMeals.ShellBed.open(level, pos);
        else if (s.is(dev.primordia.neoforge.wild.CaveMeals.GRUB_NEST.get())) dev.primordia.neoforge.wild.CaveMeals.GrubNest.open(level, pos);
        else level.destroyBlock(pos, false, by);
        level.playSound(null, pos, PrimordiaSounds.TRIBE_HARVEST.get(), SoundSource.NEUTRAL, 0.8f, 1.0f);
    }

    /** Herbivores gather in full, omnivores at 80% (spec); carnivores gather at half (invented, test at checkpoint). */
    static double gatherShare(Diet d) {
        return switch (d) {
            case HERBIVORE -> 1.0;
            case OMNIVORE -> TribeWorkRules.OMNIVORE_YIELD;
            default -> 0.5;
        };
    }

    /** Farmland this near a crop is sown with it by Planters. */
    private static final int SOW_RANGE = 4;

    /** Sows the nearest bare farmland by {@code at} with the same crop. Public for tests. */
    public static void sow(ServerLevel level, BlockPos at, CropBlock crop) {
        BlockPos.findClosestMatch(at, SOW_RANGE, 1, p -> level.isLoaded(p) && level.getBlockState(p).isAir() && level.getBlockState(p.below()).is(Blocks.FARMLAND)
                && crop.getStateForAge(0).canSurvive(level, p)).ifPresent(p -> level.setBlock(p, crop.getStateForAge(0), Block.UPDATE_ALL));
    }

    static final class HarvestGoal extends Goal {
        private final CreatureEntity c;
        /** canUse runs every other tick; this spaces the checks out to about every 10 ticks. */
        private int wait;

        private boolean slow() {
            if (--wait > 0) return true;
            wait = 5;
            return false;
        }
        private BlockPos target;
        private int work, searchCooldown;
        /** Whether the walk to the target is getting anywhere, and the spots given up as out of reach (block → until). */
        private final TribeWorkRules.Progress walk = new TribeWorkRules.Progress();
        private final Map<Long, Long> avoid = new HashMap<>();

        /** A spot this member couldn't get to lately. */
        private boolean avoided(long p, long now) {
            Long until = avoid.get(p);
            return until != null && now < until;
        }

        HarvestGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (slow() || !gathers(c)) return false;
            if (carried(c) > 0) return true;
            if (--searchCooldown > 0) return false;
            searchCooldown = 10;
            target = find();
            if (target == null && !fishing) report(c, dev.primordia.core.job.Tasks.HARVEST, dev.primordia.core.job.Reason.NOTHING_RIPE);
            return target != null;
        }

        /** Whether the target is a foraging spot (open water or grass) rather than a ripe crop. */
        private boolean foraging;
        /** Nothing is ripe, but there are fish: {@link Fishers.FishGoal} takes it from here. */
        private boolean fishing;

        @Override
        public boolean canContinueToUse() {
            return gathers(c) && (target != null || carried(c) > 0);
        }

        @Override
        public void stop() {
            target = null;
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        BlockPos find() {
            Optional<Tribe> t = tribe(c);
            if (t.isEmpty()) return null;
            foraging = fishing = false;
            walk.reset();
            ServerLevel level = (ServerLevel) c.level();
            long now = level.getGameTime();
            avoid.values().removeIf(until -> now >= until);
            // The nearest ripe spot within reach of the Totem, from the one look all the tribe's gatherers share. Never one it just gave up on.
            BlockPos from = CrewOrders.spot(c).orElse(c.blockPosition());
            FoodSpots spots = FoodSpots.of(level, t.get());
            BlockPos ripe = spots.ripe(level, from, p -> !avoided(p, now));
            if (ripe != null) return ripe;
            fishing = Fishers.gathers(c) && Fishers.near(c, t.get()).isPresent();
            if (fishing) return null;
            foraging = true;
            // Nothing ripe: fish or forage near the Totem rather than stand about.
            return spots.wild(level, from, p -> !avoided(p, now) && rested(t.get(), p, now));
        }

        @Override
        public void tick() {
            Optional<Tribe> t = tribe(c);
            if (t.isEmpty()) return;
            if (target == null || carried(c) >= TribeWorkRules.CARRY_FOOD) {
                if (goHome(c, t.get())) target = carried(c) > 0 ? target : find();
                return;
            }
            ServerLevel level = (ServerLevel) c.level();
            BlockState s = level.getBlockState(target);
            int value = foraging ? forageValue(level, target, c.livesInWater()) : harvestValue(level, target, s, c.livesInWater());
            if (value == 0) {
                target = find();
                return;
            }
            double left = dist(c, target);
            if (left > TribeWorkRules.reach(foraging ? 2.5 : 2.0, c.getBbWidth())) {
                if (walk.stuck(left)) {
                    // Can't get there (too wide for the gap, fenced off, across water): leave it and pick another.
                    avoid.put(target.asLong(), level.getGameTime() + TribeWorkRules.AVOID_TICKS);
                    target = find();
                    return;
                }
                walkTo(c, target, 1.0);
                work = 0;
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                return;
            }
            c.workAt(Vec3.atCenterOf(target), dev.primordia.core.anim.Activity.HARVEST);
            report(c, foraging ? dev.primordia.core.job.Tasks.FORAGE : dev.primordia.core.job.Tasks.HARVEST, "");
            double skill = TribeRoles.skill(c, Roles.GATHERER);
            int base = TribeWorkRules.HARVEST_TICKS * (foraging ? TribeWorkRules.FORAGE_SLOWDOWN : 1);
            if (++work < dev.primordia.neoforge.civ.Moods.pace(c, RivalMusic.rehearsedPace(level.getServer(), t.get().id(), dev.primordia.core.job.DayRoutine.faster(TribeWorkRules.ticksFor(base, skill))))) return; // the day's shorter hours
            work = 0;
            if (foraging) {
                USED.get().computeIfAbsent(t.get().id(), k -> new HashMap<>()).put(target.asLong(), level.getGameTime());
                level.playSound(null, target, s.getFluidState().is(net.minecraft.tags.FluidTags.WATER)
                        ? PrimordiaSounds.TRIBE_FISH.get() : PrimordiaSounds.TRIBE_GATHER.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
                carry(c, Math.max(1, (int) Math.round(value * skill)) * (Crews.has(c, Specialty.FORAGERS) ? 2 : 1));
                target = carried(c) >= TribeWorkRules.CARRY_FOOD ? target : find();
                return;
            }
            harvest(level, target, s, c);
            if (s.getBlock() instanceof CropBlock crop && Crews.has(c, Specialty.PLANTERS)) sow(level, target, crop);
            c.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            carry(c, Math.max(1, (int) Math.round(value * skill * gatherShare(t.get().copy().diet()))));
            target = carried(c) >= TribeWorkRules.CARRY_FOOD ? target : find();
        }
    }

    // ---- hunter -----------------------------------------------------------------------------------------------

    /** Food points one kill gives before skill and diet; 0 for animals a tribe doesn't hunt. */
    static int meatValue(LivingEntity e) {
        if (e instanceof Cow || e instanceof Pig) return 8;
        if (e instanceof Sheep || e instanceof Chicken) return 6;
        if (e instanceof Rabbit) return 5;
        return 0;
    }

    /** When an animal Trappers let go may be caught again (game time), on the animal. */
    private static final String RESTS = "primordia_trapped";
    private static final int REST_TICKS = 6_000;

    private static boolean resting(Animal a) {
        return a.level().getGameTime() < a.getPersistentData().getLong(RESTS);
    }

    /** Trappers don't kill: the animal gets up, healed, and they take half as much. A hunt their chief leads is a hunt like any other. */
    private static void trapped(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Animal a) || a.level().isClientSide || !(e.getSource().getEntity() instanceof CreatureEntity hunter)) return;
        Optional<Tribe> t = TribeRoles.tribeOf(hunter);
        if (meatValue(a) == 0 || t.isEmpty() || !Crews.has(hunter, Specialty.TRAPPERS) || leader(hunter, t.get()).isPresent()) return;
        e.setCanceled(true);
        a.setHealth(a.getMaxHealth());
        a.getPersistentData().putLong(RESTS, a.level().getGameTime() + REST_TICKS);
        hunter.setTarget(null);
        carry(hunter, Math.max(1, dev.primordia.core.job.DayRoutine.more(TribeWorkRules.yield(meatValue(a), TribeRoles.skill(hunter, Roles.HUNTER), t.get().copy().diet() == Diet.OMNIVORE)) / 2));
    }

    /** May the hunter take this animal: food, grown, wild, and above the breeding floor. */
    public static boolean prey(CreatureEntity hunter, Animal a) {
        return prey(a, hunter != null && Crews.has(hunter, Specialty.TRAPPERS));
    }

    /** The same, with {@code trapper} for one who lets it go, so the breeding floor doesn't matter. */
    private static boolean prey(Animal a, boolean trapper) {
        if (!a.isAlive() || a.isBaby() || meatValue(a) == 0) return false;
        if (a instanceof net.minecraft.world.entity.TamableAnimal tame && tame.isTame()) return false;
        if (resting(a)) return false;
        if (trapper) return true;
        int nearby = a.level().getEntitiesOfClass(Animal.class, new AABB(a.blockPosition()).inflate(TribeWorkRules.BREEDING_FLOOR_RANGE),
                o -> o.getType() == a.getType() && o.isAlive()).size();
        return TribeWorkRules.aboveBreedingFloor(nearby);
    }

    static final class HuntGoal extends Goal {
        private final CreatureEntity c;
        /** canUse runs every other tick; this spaces the checks out to about every 10 ticks. */
        private int wait;

        private boolean slow() {
            if (--wait > 0) return true;
            wait = 5;
            return false;
        }
        private int searchCooldown;

        HuntGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (slow() || !doing(c, Roles.HUNTER)) return false;
            if (carried(c) >= TribeWorkRules.CARRY_FOOD) return true;
            if (c.getTarget() != null) return false; // the melee goal is on it
            if (--searchCooldown > 0) return carried(c) > 0;
            searchCooldown = 6;
            Optional<Tribe> t = tribe(c);
            if (t.isEmpty()) return false;
            BlockPos totem = Tribes.totemPos(t.get());
            Animal best = null;
            double bestD = Double.MAX_VALUE;
            Vec3 from = CrewOrders.spot(c).map(Vec3::atBottomCenterOf).orElse(c.position());
            // From a camp under cover only prey on ground a hunter can walk to, however far up: not what grazes on the roof.
            boolean covered = CampGround.covered(c.level(), totem);
            CampGround.Reach walk = covered ? CampGround.reach((ServerLevel) c.level(), totem, TribeWorkRules.WORK_RANGE) : null;
            boolean trapper = Crews.has(c, Specialty.TRAPPERS);
            double range = TribeWorkRules.WORK_RANGE * (!covered && Crews.has(c, Specialty.TRACKERS) ? Specialty.FARTHER : 1);
            for (Animal a : c.level().getEntitiesOfClass(Animal.class, new AABB(totem).inflate(range, covered ? 32 : 12, range),
                    a -> prey(a, trapper) && (walk == null || walk.level(a.blockPosition(), 1).isPresent()))) {
                double d = a.distanceToSqr(from);
                if (d < bestD) {
                    best = a;
                    bestD = d;
                }
            }
            if (best != null) c.setTarget(best);
            if (best == null) c.getPersistentData().putLong(NO_PREY, c.level().getGameTime());
            else c.getPersistentData().remove(NO_PREY);
            report(c, dev.primordia.core.job.Tasks.HUNT, best == null ? dev.primordia.core.job.Reason.NO_PREY : "");
            return best == null && carried(c) > 0; // nothing left to hunt: bring home what it has
        }

        @Override
        public boolean canContinueToUse() {
            return doing(c, Roles.HUNTER) && carried(c) > 0;
        }

        @Override
        public void start() {
            c.setTarget(null);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            tribe(c).ifPresent(t -> goHome(c, t));
        }
    }

    /** A tribe hunter's kill goes into its load, by skill and diet; a led hunt's kill goes straight to the Totem. */
    static void died(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide) return;
        if (e.getEntity() instanceof CreatureEntity gone) dev.primordia.neoforge.job.Activities.clear(gone.getUUID());
        if (e.getSource().getEntity() instanceof ServerPlayer chief) {
            int meat = meatValue(e.getEntity());
            if (meat > 0) Party.chiefKill(chief, meat); // a hunt the chief leads with kin
            return;
        }
        if (!(e.getSource().getEntity() instanceof CreatureEntity hunter)) return;
        int meat = meatValue(e.getEntity());
        if (meat == 0) return;
        Optional<Tribe> t = TribeRoles.tribeOf(hunter);
        if (t.isEmpty()) return;
        if (Party.sharedKill(hunter, t.get(), meat)) return; // a party's kill goes straight to the Totem
        if (!TribeRoles.roleOf(t.get(), hunter.getUUID()).equals(Roles.HUNTER)) return;
        boolean omnivore = t.get().copy().diet() == Diet.OMNIVORE;
        carry(hunter, dev.primordia.core.job.DayRoutine.more(TribeWorkRules.yield(meat, TribeRoles.skill(hunter, Roles.HUNTER), omnivore))); // the day's shorter hours
        if (hunter.getServer() != null) hunted(hunter.getServer(), t.get(), hunter);
    }

    /** One more kill for this hunter; at the tenth its weapon gets a name (brief T extra: named weapons). */
    static void hunted(net.minecraft.server.MinecraftServer server, Tribe t, CreatureEntity hunter) {
        TribeWorkData data = TribeWorkData.get(server);
        var w = data.of(t);
        var g = w.gear().keepHunts(t.members().stream().map(dev.primordia.core.tribe.TribeMember::id).collect(java.util.stream.Collectors.toSet()))
                .hunted(hunter.getUUID());
        data.put(w.withGear(g));
        if (g.huntsOf(hunter.getUUID()) != dev.primordia.core.tribe.NamedWeapons.HUNTS) return;
        KinStories.tell(server, hunter.getUUID(), dev.primordia.core.tribe.KinStory.Kind.NAMED_WEAPON, dev.primordia.core.tribe.NamedWeapons.name(hunter.getUUID()));
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        String who = hunter.hasCustomName() ? hunter.getCustomName().getString() : "A hunter";
        if (chief != null) dev.primordia.neoforge.util.Notify.news(chief, dev.primordia.neoforge.util.Notify.Tone.NEWS, "tribe.weapon_named",
                who, dev.primordia.core.tribe.NamedWeapons.name(hunter.getUUID()), dev.primordia.core.tribe.NamedWeapons.HUNTS);
    }

    /** For tests: a kill counted for this hunter. */
    public static void forTestsHunted(net.minecraft.server.MinecraftServer server, Tribe t, CreatureEntity hunter) {
        hunted(server, t, hunter);
    }

    // ---- orders -----------------------------------------------------------------------------------------------

    static Optional<ServerPlayer> chiefNear(CreatureEntity c, Tribe t) {
        if (c.getServer() == null) return Optional.empty();
        ServerPlayer chief = c.getServer().getPlayerList().getPlayer(t.chief());
        if (chief == null || chief.level() != c.level() || chief.distanceTo(c) > TribeWorkRules.RALLY_RANGE) return Optional.empty();
        return Optional.of(chief);
    }

    /**
     * Members picked out to follow a player (member → player), like selecting tribe members in Spore's tribal stage
     * and leading them anywhere: they follow whatever the tribe's order is, until picked again or the order goes back
     * to Work. Not saved: a restart sends everyone back to their roles.
     */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> FOLLOWING = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: members following a player, back to work after a restart

    /** Bone Whistle on a member: it starts or stops following {@code p}. Returns whether it now follows. */
    public static boolean toggleFollow(ServerPlayer p, CreatureEntity c) {
        boolean now = FOLLOWING.get().remove(c.getUUID()) == null;
        if (now) FOLLOWING.get().put(c.getUUID(), p.getUUID());
        c.getNavigation().stop();
        TribeRoles.tribeOf(c).ifPresent(t -> TribeRoles.recheck(p.server, t)); // jobs pause while following
        return now;
    }

    public static boolean follows(CreatureEntity c) {
        return FOLLOWING.get().containsKey(c.getUUID());
    }

    /** Whether an order has this member off its work: it follows a player, drives a vehicle, or its crew was called or sent home. */
    public static boolean away(CreatureEntity c) {
        return follows(c) || CrewOrders.called(c) || armed(c) || dev.primordia.neoforge.civ.vehicle.Drivers.busy(c);
    }

    /** Whether the alarm has it under arms: a citizen of the militia leaves its work, not its job. */
    private static boolean armed(CreatureEntity c) {
        return c.work.job() == dev.primordia.core.work.Job.GUARD && c.groupOwner().map(o -> dev.primordia.neoforge.civ.war.Garrisons.militia(o.id(), c.getUUID())).orElse(false);
    }

    /** The Work order calls everyone home: picked followers go back to their roles. */
    public static void releaseFollowers(Tribe t) {
        FOLLOWING.get().keySet().removeIf(t::has);
        CrewOrders.forget(t);
    }

    /** A rallied member gives up a target this far from its leader, or one it hasn't landed a hit on in this long. */
    static final double STRAY = 24;
    static final int STUCK_TICKS = 200;

    /** A fresh Follow order brings everyone back: members drop whatever they were fighting. */
    public static void answerRally(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return;
        for (TribeMember m : t.members())
            if (level.getEntity(m.id()) instanceof CreatureEntity c && c.getTarget() != null) c.setTarget(null);
    }

    /** Beyond this a following member catches up at once, like a tamed wolf does past 12 blocks. */
    static final double CATCH_UP = 32;

    /** Who {@code c} should follow now: the player who picked it, else the chief under Follow; empty if no one. */
    static Optional<ServerPlayer> leader(CreatureEntity c, Tribe t) {
        if (c.getServer() == null || Tactics.holds(c)) return Optional.empty(); // told to hold, it leaves its place for nobody
        UUID picked = FOLLOWING.get().get(c.getUUID());
        if (picked != null) {
            ServerPlayer p = c.getServer().getPlayerList().getPlayer(picked);
            return p != null && p.level() == c.level() ? Optional.of(p) : Optional.empty();
        }
        if (order(c, t) != TribeOrder.FOLLOW) return Optional.empty();
        ServerPlayer chief = c.getServer().getPlayerList().getPlayer(t.chief());
        // Rallied members follow the chief anywhere in the world, not just near the Totem (0.16.4 playtest:
        // "the members of the tribe don't actually follow me").
        return chief != null && chief.level() == c.level() ? Optional.of(chief) : Optional.empty();
    }

    /** Follow (or picked to follow): follow the leader, ignoring roles, and catch up when far behind. */
    static final class RallyGoal extends Goal {
        private final CreatureEntity c;
        /** canUse runs every other tick; this spaces the checks out to about every 10 ticks. */
        private int wait;

        private boolean slow() {
            if (--wait > 0) return true;
            wait = 5;
            return false;
        }
        private ServerPlayer chief;

        RallyGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        /** The target seen at the last check, and when it was first seen. */
        private LivingEntity lastTarget;
        private int since;

        @Override
        public boolean canUse() {
            if (slow()) return false;
            Optional<Tribe> t = tribe(c);
            if (t.isEmpty()) return false;
            chief = leader(c, t.get()).orElse(null);
            if (chief == null) return false;
            if (c.getTarget() != null && !dropStaleTarget(chief)) return false;
            return c.distanceTo(chief) > 5;
        }

        /**
         * A rallied member keeps following once its fight is over or can't be won. The chief's attack sets members'
         * targets directly, with no target goal to clear them, so a dead, far-off or out-of-reach target (a flier) used
         * to hold the member in place for good (playtest: "they stop following, and further rally cries don't bring
         * them over"). Returns whether the target was dropped.
         */
        boolean dropStaleTarget(ServerPlayer leader) {
            LivingEntity target = c.getTarget();
            if (target != lastTarget) {
                lastTarget = target;
                since = c.tickCount;
            }
            boolean gone = !target.isAlive() || target.isRemoved() || target.level() != c.level();
            boolean far = !gone && target.distanceTo(leader) > STRAY;
            int lastHit = Math.max(since, c.getLastHurtMobTimestamp());
            boolean stuck = !gone && c.tickCount - lastHit > STUCK_TICKS && c.tickCount - c.getLastHurtByMobTimestamp() > STUCK_TICKS;
            if (!gone && !far && !stuck) return false;
            c.setTarget(null);
            lastTarget = null;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return chief != null && chief.isAlive() && c.getTarget() == null && c.distanceTo(chief) > 3
                    && tribe(c).flatMap(t -> leader(c, t)).map(l -> l == chief).orElse(false);
        }

        @Override
        public void tick() {
            if (c.distanceTo(chief) > CATCH_UP && chief.onGround()) {
                if (c.teleportNear(chief.blockPosition(), 1)) return;
            }
            walkTo(c, chief.blockPosition(), chief.isSprinting() ? 1.5 : 1.25);
        }

        @Override
        public void stop() {
            chief = null;
            c.getNavigation().stop();
        }
    }

    /** Under Hold, a member farther than this from the Totem is called straight home. */
    static final double HOME_CATCH_UP = 32;

    /** Brings a member farther than {@link #HOME_CATCH_UP} from the Totem straight home; returns whether it moved. */
    public static boolean callHome(CreatureEntity c, BlockPos totem) {
        return dist(c, totem) > HOME_CATCH_UP && c.teleportNear(totem.above(), 2);
    }

    /** Hold without a place given by the chief: stand at the Totem when there is nothing to fight. */
    static final class DefendGoal extends Goal {
        private final CreatureEntity c;
        /** canUse runs every other tick; this spaces the checks out to about every 10 ticks. */
        private int wait;

        private boolean slow() {
            if (--wait > 0) return true;
            wait = 5;
            return false;
        }
        private BlockPos totem;
        /** A guard with a shield stands in the line; everyone else comes to the Totem. */
        private KinFight.Post line;

        DefendGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (slow() || c.getTarget() != null || Tactics.holds(c)) return false;
            Optional<Tribe> t = tribe(c);
            if (t.isEmpty() || order(c, t.get()) != TribeOrder.HOLD) return false;
            totem = Tribes.totemPos(t.get());
            line = KinFight.holdsLine(c) ? KinFight.line((ServerLevel) c.level(), t.get(), c.getUUID()) : null;
            return line != null ? !inLine() : dist(c, totem) > 6;
        }

        private boolean inLine() {
            return c.position().distanceTo(line.at()) <= Math.max(0.8, c.getBbWidth() / 2);
        }

        @Override
        public boolean canContinueToUse() {
            return c.getTarget() == null && (line != null ? !inLine() : dist(c, totem) > 3) && defending(c);
        }

        @Override
        public void tick() {
            if (line != null && dist(c, totem) <= TribeWorkRules.WORK_RANGE) {
                if (c.getNavigation().isDone() || dev.primordia.neoforge.util.Ticks.every(c, 20)) c.getNavigation().moveTo(line.at().x, line.at().y, line.at().z, 1.25);
                return;
            }
            // Members far out (left behind on a rally, or a long way off with the party) come home at once: a path
            // that long is past what the navigator plans, so they used to stand where they were.
            if (!callHome(c, totem)) walkTo(c, totem, 1.25);
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
            if (line == null || !inLine()) return;
            Vec3 ahead = c.position().add(line.face().scale(4));
            c.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.FEET, ahead); // shields to the front
            c.yBodyRot = c.getYRot();
        }
    }

    /** Under Follow, members near the chief join the chief's fight, but never against teammates or their creatures. */
    static void chiefAttacks(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer chief) || !(e.getTarget() instanceof LivingEntity target)) return;
        if (target instanceof Player) return;
        Optional<Tribe> t = Tribes.ledBy(chief);
        if (t.isEmpty() || TribeRoles.work(chief.server, t.get()).order() != TribeOrder.FOLLOW) return;
        java.util.List<CreatureEntity> ours = new java.util.ArrayList<>();
        for (CreatureEntity c : chief.serverLevel().getEntitiesOfClass(CreatureEntity.class,
                new AABB(chief.blockPosition()).inflate(TribeWorkRules.RALLY_RANGE), c -> t.get().has(c.getUUID()) && !c.isDowned())) {
            if (c == target || Ownership.allied(c, target) || dev.primordia.neoforge.entity.Champion.keepsGuardBusy(c, target)) continue;
            if (Tactics.rushes(c)) continue; // it has a foe of its own
            ours.add(c);
        }
        // Three go for the one the chief strikes; the rest share out those with it, if there are any.
        ours.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(target)));
        java.util.List<CreatureEntity> rest = ours.subList(Math.min(3, ours.size()), ours.size());
        java.util.List<LivingEntity> others = rest.isEmpty() ? java.util.List.of() : Tactics.with(t.get(), target).stream().filter(e2 -> e2 != target).toList();
        var shared = Tactics.share(rest, others);
        for (CreatureEntity c : ours) {
            LivingEntity mine = shared.getOrDefault(c, target);
            if (mine == target || c.getTarget() == null || !c.getTarget().isAlive()) c.setTarget(mine);
        }
    }
}
