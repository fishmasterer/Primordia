package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Fetching;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Builders fetch wood and stone (job system step 6): waiting on logs, planks or stone, or with nothing to build and the
 * stores low, a tribe builder walks to a tree inside the claim, chops it, replants it and carries the wood home, or
 * works a rock face that stays whole and carries stone home. See {@link Fetching}.
 */
public final class Fetch {
    private Fetch() {}

    /** How far from the builder it looks for a tree or a rock face. */
    static final int SEARCH = 24;

    /** What this builder should fetch now, if anything. {@code stored} counts what the home's stores hold. */
    public static Optional<Fetching.Want> want(CreatureEntity c, java.util.function.ToIntFunction<java.util.function.Predicate<ItemStack>> stored) {
        var a = Activities.of(c.getUUID());
        if (!a.blocked()) return Optional.empty();
        if (Reason.code(a.reason()).equals(Reason.NO_MATERIALS)) return Fetching.want(Reason.detail(a.reason()));
        if (Reason.code(a.reason()).equals(Reason.NO_PLANS))
            return Fetching.stock(stored.applyAsInt(s -> s.is(net.minecraft.tags.ItemTags.LOGS)), stored.applyAsInt(s -> s.is(net.minecraft.world.item.Items.COBBLESTONE)));
        return Optional.empty();
    }

    static int count(CreatureEntity c, Tribe t, java.util.function.Predicate<ItemStack> which) {
        if (!(c.level().getBlockEntity(Tribes.totemPos(t)) instanceof net.minecraft.world.Container stores)) return 0;
        int n = 0;
        for (int i = 0; i < stores.getContainerSize(); i++) if (which.test(stores.getItem(i))) n += stores.getItem(i).getCount();
        return n;
    }

    static boolean inClaim(Tribe t, BlockPos p) {
        BlockPos totem = Tribes.totemPos(t);
        int r = HelpOut.scoutRadius(t);
        return Math.abs(p.getX() - totem.getX()) <= r && Math.abs(p.getZ() - totem.getZ()) <= r;
    }

    static String id(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).toString();
    }

    /** A log of a living tree: natural (not placed) leaves near the top of its trunk. */
    public static boolean treeLog(ServerLevel level, BlockPos p, String source) {
        BlockState s = level.getBlockState(p);
        if (!s.is(BlockTags.LOGS) || (!source.isEmpty() && !id(s.getBlock()).equals(source))) return false;
        BlockPos top = p;
        while (level.getBlockState(top.above()).is(s.getBlock()) && top.getY() - p.getY() < 30) top = top.above();
        for (BlockPos q : BlockPos.betweenClosed(top.offset(-2, -1, -2), top.offset(2, 2, 2))) {
            BlockState l = level.getBlockState(q);
            if (l.getBlock() instanceof LeavesBlock && !l.getValue(LeavesBlock.PERSISTENT)) return true;
        }
        return false;
    }

    /** What a Builder digs out of the sea floor at {@code p}, or empty: a block with water on it. */
    public static Optional<String> bed(ServerLevel level, BlockPos p) {
        return level.getBlockState(p.above()).is(Blocks.WATER) ? Fetching.fromBed(id(level.getBlockState(p).getBlock())) : Optional.empty();
    }

    /** A rock face: bare stone with open air beside it, reachable from the ground. */
    public static boolean rockFace(ServerLevel level, BlockPos p) { return rockFace(level, p, false); }

    /** As above; {@code wet} for a worker that lives in the water, which works rock on the sea floor too. */
    private static boolean rockFace(ServerLevel level, BlockPos p, boolean wet) {
        BlockState s = level.getBlockState(p);
        if (!s.is(Blocks.STONE) && !s.is(Blocks.COBBLESTONE) && !s.is(Blocks.ANDESITE) && !s.is(Blocks.DIORITE) && !s.is(Blocks.GRANITE)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = p.relative(d);
            if ((level.getBlockState(side).isAir() || wet && level.getBlockState(side).is(Blocks.WATER)) && level.getBlockState(side.below()).isFaceSturdy(level, side.below(), Direction.UP)) return true;
        }
        return false;
    }

    static Optional<BlockPos> find(CreatureEntity c, BlockPos from, java.util.function.Predicate<BlockPos> inGround, Fetching.Want w) {
        ServerLevel level = (ServerLevel) c.level();
        return BlockPos.findClosestMatch(from, SEARCH, 10, p -> inGround.test(p) && switch (w.kind()) {
            case WOOD -> treeLog(level, p, w.source());
            case STONE -> rockFace(level, p, c.livesInWater());
            case BED -> bed(level, p).isPresent();
        }).map(BlockPos::immutable);
    }

    /** The bottom of a trunk. */
    static BlockPos base(ServerLevel level, BlockPos log) {
        Block b = level.getBlockState(log).getBlock();
        BlockPos p = log;
        while (level.getBlockState(p.below()).is(b) && log.getY() - p.getY() < 30) p = p.below();
        return p;
    }

    /** Fells the tree standing on {@code base}: its connected logs of the same wood, at most {@link Fetching#MAX_LOGS}. Returns how many. */
    static int fell(ServerLevel level, BlockPos base) {
        Block b = level.getBlockState(base).getBlock();
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>(List.of(base));
        int n = 0;
        while (!open.isEmpty() && n < Fetching.MAX_LOGS) {
            BlockPos p = open.poll();
            if (!seen.add(p) || !level.getBlockState(p).is(b)) continue;
            level.destroyBlock(p, false);
            n++;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 1, 1)))
                if (!seen.contains(q) && q.getY() >= base.getY()) open.add(q.immutable());
        }
        return n;
    }

    /** Plants the tree's sapling where its trunk stood, on soil. */
    public static void replant(ServerLevel level, BlockPos base, String log) {
        Fetching.sapling(log).map(ResourceLocation::tryParse).flatMap(BuiltInRegistries.BLOCK::getOptional).ifPresent(sap -> {
            if (level.getBlockState(base).isAir() && level.getBlockState(base.below()).is(BlockTags.DIRT))
                level.setBlockAndUpdate(base, sap.defaultBlockState());
        });
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** One trip for wood or stone. A tribe's builder makes it here; a Nest's Builder says what differs ({@code NestGoals}). */
    public static class FetchGoal extends Goal {
        protected final CreatureEntity c;
        private final List<ItemStack> load = new ArrayList<>();
        private Fetching.Want want;
        private BlockPos at;
        private int work, cooldown, stuck;

        protected FetchGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private Optional<Tribe> tribe() { return TribeGoals.tribe(c); }

        /** What to fetch now, if anything. */
        protected Optional<Fetching.Want> want() { return tribe().flatMap(t -> Fetch.want(c, which -> count(c, t, which))); }

        /** Whether trees and rock here are the builder's to use. */
        protected boolean inGround(BlockPos p) { return tribe().map(t -> inClaim(t, p)).orElse(false); }

        /** Where it looks from. */
        protected BlockPos from() { return c.blockPosition(); }

        /** Where the load goes. */
        protected Optional<BlockPos> home() { return tribe().map(Tribes::totemPos); }

        /** Puts the load away and empties it. */
        protected void store(List<ItemStack> load) { tribe().ifPresent(t -> HelpOut.store(c, t, load)); }

        protected double skill() { return TribeRoles.skill(c, Roles.BUILDER); }

        /** May the builder be on a trip now? */
        protected boolean ready() {
            return c.getTarget() == null && TribeGoals.doing(c, Roles.BUILDER) && !TribeGoals.gathers(c)
                    && TribeLife.routine(c) == DayRoutine.Doing.WORK;
        }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 40 != 0 || --cooldown > 0 || !ready()) return false;
            Optional<Fetching.Want> w = want();
            if (w.isEmpty()) return false;
            Optional<BlockPos> p = find(c, from(), this::inGround, w.get());
            if (p.isEmpty()) {
                cooldown = 5; // about ten seconds before looking again
                return false;
            }
            want = w.get();
            at = p.get();
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return want != null && ready();
        }

        @Override
        public void start() {
            work = 0;
            stuck = 0;
        }

        @Override
        public void stop() {
            if (!load.isEmpty()) {
                for (ItemStack s : load) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), s);
                load.clear();
            }
            want = null;
            at = null;
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Optional<BlockPos> home = home();
            if (home.isEmpty()) return;
            if (c.tickCount % Ladder.THINK_TICKS == 0) Activities.working(c, Roles.BUILDER, Ladder.Rung.JOB, Tasks.FETCH);
            ServerLevel level = (ServerLevel) c.level();
            if (!load.isEmpty()) { // carrying home
                if (TribeGoals.dist(c, home.get()) > TribeWorkRules.HAND_IN_RANGE + 1) {
                    TribeGoals.walkTo(c, home.get(), 1.0);
                    return;
                }
                store(load);
                want = null;
                return;
            }
            if (want == null || at == null) return; // the trip just ended; the goal stops on its next check
            if (TribeGoals.dist(c, at) > 3) {
                c.setActivity(Activity.NONE);
                TribeGoals.walkTo(c, at, 1.0);
                if (++stuck > 600) want = null; // can't get there: give up for now
                return;
            }
            c.getNavigation().stop();
            c.workAt(net.minecraft.world.phys.Vec3.atCenterOf(at), Activity.HEW);
            int need = dev.primordia.neoforge.civ.Moods.pace(c, DayRoutine.faster(TribeWorkRules.ticksFor(Fetching.WORK_TICKS, skill())));
            if (++work < need) return;
            work = 0;
            c.setActivity(Activity.NONE);
            if (want.kind() != Fetching.Kind.WOOD) {
                Optional<String> dug = want.kind() == Fetching.Kind.BED ? bed(level, at) : rockFace(level, at, c.livesInWater()) ? Optional.of(want.item()) : Optional.empty();
                if (dug.isEmpty()) { want = null; return; }
                level.playSound(null, at, level.getBlockState(at).getSoundType().getBreakSound(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 1.0f);
                load.add(new ItemStack(item(dug.get()), want.per()));
                return;
            }
            if (!treeLog(level, at, want.source())) { want = null; return; }
            BlockPos base = base(level, at);
            String log = id(level.getBlockState(base).getBlock());
            int logs = fell(level, base);
            replant(level, base, log);
            String give = want.item().isEmpty() ? log : want.item();
            int n = logs * want.per();
            Item it = item(give);
            while (n > 0) {
                int k = Math.min(n, it.getDefaultMaxStackSize());
                load.add(new ItemStack(it, k));
                n -= k;
            }
        }
    }
}
