package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.CheerRules;
import dev.primordia.core.civ.JobBoardRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.Fetching;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.neoforge.civ.Cheer;
import dev.primordia.neoforge.civ.JobBoards;
import dev.primordia.neoforge.civ.TownChestBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The town's own jobs (job system step 7), set by tools on its job boards. The Miner (a pickaxe) works the rock face
 * nearest its board, which stays whole like a builder's, and fills the Town Chests with stone and a little ore; off-screen
 * it earns as a builder. The Crier (a note block) plays in the square by the Town Hall and, while members of the town
 * are near, raises Cheer for them; off-screen it counts as idle, as Cheer has no off-screen rule yet.
 */
public final class TownJobs {
    private TownJobs() {}

    /** How far from its board a Miner looks for a rock face. */
    static final int FACE_RANGE = 16;
    /** Every this many trips a Miner also brings coal, and every {@link #IRON_EVERY} raw iron. Invented, tune in play. */
    static final int COAL_EVERY = 4, IRON_EVERY = 8;

    /** The nearest Town Chest within reach, to put a Miner's load in. */
    public static Optional<BlockPos> chest(ServerLevel level, BlockPos from) {
        return BlockPos.findClosestMatch(from, 32, 8, p -> level.getBlockEntity(p) instanceof TownChestBlockEntity).map(BlockPos::immutable);
    }

    /** The Town Chest nearest a camp, if its tribe has a town and one stands near enough. */
    public static Optional<net.minecraft.world.Container> chestOf(ServerLevel level, BlockPos camp) {
        return Tribes.campAt(level.getServer(), net.minecraft.core.GlobalPos.of(level.dimension(), camp))
                .filter(t -> dev.primordia.neoforge.civ.TownSavedData.get(level.getServer()).get(t.id()).isPresent())
                .flatMap(t -> chest(level, camp)).map(p -> (net.minecraft.world.Container) level.getBlockEntity(p));
    }

    // ---- the Miner ----------------------------------------------------------------------------------------------

    public static final class MineGoal extends Goal {
        private final CreatureEntity c;
        private final List<ItemStack> load = new ArrayList<>();
        private BlockPos face, home;
        private int work, trips, cooldown;

        public MineGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if ((c.tickCount + c.getId()) % 40 != 0 || --cooldown > 0 || c.getTarget() != null || !TribeGoals.doing(c, JobCatalogue.MINER)) return false;
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return false;
            ServerLevel level = (ServerLevel) c.level();
            List<BlockPos> boards = JobBoards.boardsWith(level.getServer(), t.get().id(), level.dimension().location().toString(), JobBoardRules.Tool.PICKAXE);
            BlockPos board = boards.isEmpty() ? Tribes.totemPos(t.get()) : boards.get(Math.floorMod(TribeLife.indexOf(t.get(), c.getUUID()), boards.size()));
            face = BlockPos.findClosestMatch(board, FACE_RANGE, 8, p -> Fetch.rockFace(level, p)).map(BlockPos::immutable).orElse(null);
            if (face == null) {
                Activities.blocked(c, JobCatalogue.MINER, Tasks.MINE, Reason.CANT_REACH);
                cooldown = 5;
                return false;
            }
            home = chest(level, board).orElse(Tribes.totemPos(t.get()));
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return face != null && c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.MINER);
        }

        @Override
        public void stop() {
            for (ItemStack s : load) net.minecraft.world.Containers.dropItemStack(c.level(), c.getX(), c.getY(), c.getZ(), s);
            load.clear();
            face = null;
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            if (c.tickCount % Ladder.THINK_TICKS == 0) Activities.working(c, JobCatalogue.MINER, Ladder.Rung.JOB, Tasks.MINE);
            ServerLevel level = (ServerLevel) c.level();
            if (!load.isEmpty()) {
                if (TribeGoals.dist(c, home) > 3) {
                    TribeGoals.walkTo(c, home, 1.0);
                    return;
                }
                if (level.getBlockEntity(home) instanceof TownChestBlockEntity chest) {
                    for (ItemStack s : load) {
                        ItemStack left = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(null, chest, s, Direction.UP);
                        if (!left.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5, left);
                    }
                    load.clear();
                } else HelpOut.store(c, t.get(), load);
                face = null; // one trip at a time; the next starts from the board again
                return;
            }
            // No face: the last trip just ended. Minecraft can tick a goal again before it checks canContinueToUse,
            // so wait here; the goal then stops and canUse picks a new face (0.25.8 crashed on the null face).
            if (face == null) return;
            if (TribeGoals.dist(c, face) > 3) {
                c.setActivity(Activity.NONE);
                TribeGoals.walkTo(c, face, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.getLookControl().setLookAt(face.getX() + 0.5, face.getY() + 0.5, face.getZ() + 0.5);
            c.setActivity(Activity.WORK);
            if (c.tickCount % 10 == 0) level.playSound(null, face, SoundEvents.STONE_HIT, SoundSource.NEUTRAL, 0.6f, 0.9f);
            int need = dev.primordia.neoforge.civ.Moods.pace(c, DayRoutine.faster(TribeWorkRules.ticksFor(Fetching.WORK_TICKS, TribeRoles.skill(c, JobCatalogue.MINER))));
            if (++work < need) return;
            work = 0;
            trips++;
            c.setActivity(Activity.NONE);
            int stone = (int) (Fetching.STONE_PER_TRIP * (dev.primordia.neoforge.civ.Crews.has(c, Specialty.BROAD) ? Specialty.STONE : 1));
            load.add(new ItemStack(Items.COBBLESTONE, stone));
            dev.primordia.neoforge.job.JobToday.add(c, stone);
            boolean twice = t.filter(x -> dev.primordia.neoforge.civ.Households.helps(level.getServer(), x, c.getUUID(), dev.primordia.core.civ.family.Trade.Help.DIG)).isPresent();
            if (trips % (twice ? COAL_EVERY / 2 : COAL_EVERY) == 0) load.add(new ItemStack(Items.COAL, 2));
            int iron = (twice ? IRON_EVERY / 2 : IRON_EVERY) / (dev.primordia.neoforge.civ.Crews.has(c, Specialty.DEEP) ? 2 : 1);
            if (trips % Math.max(1, iron) == 0) load.add(new ItemStack(Items.RAW_IRON, 1));
        }
    }

    // ---- the Crier ----------------------------------------------------------------------------------------------

    /** town → when its criers last raised Cheer, so several criers don't multiply it. */
    private static final ServerScoped<Map<UUID, Long>> CHEERED = ServerScoped.of(() -> new HashMap<>()); // memory-only: the last Crier cheer per town

    static final class CryGoal extends Goal {
        private final CreatureEntity c;

        CryGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return (c.tickCount + c.getId()) % 20 == 0 && c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.CRIER);
        }

        @Override
        public boolean canContinueToUse() {
            return c.getTarget() == null && TribeGoals.doing(c, JobCatalogue.CRIER);
        }

        @Override
        public void stop() {
            c.getNavigation().stop();
            c.setActivity(Activity.NONE);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (t.isEmpty()) return;
            ServerLevel level = (ServerLevel) c.level();
            Optional<Town> town = TownSavedData.get(level.getServer()).get(t.get().id());
            BlockPos square = town.map(x -> new BlockPos(x.hall().x(), x.hall().y(), x.hall().z())).orElse(Tribes.totemPos(t.get()));
            if (c.tickCount % Ladder.THINK_TICKS == 0) Activities.working(c, JobCatalogue.CRIER, Ladder.Rung.JOB, Tasks.CRY);
            if (TribeGoals.dist(c, square) > 6) {
                c.setActivity(Activity.NONE);
                TribeGoals.walkTo(c, square, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.setActivity(Activity.CELEBRATE);
            long now = level.getGameTime();
            int beat = dev.primordia.core.tribe.TribeLifeRules.drum(now);
            if (beat > 0) level.playSound(null, c.blockPosition(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.RECORDS, beat == 2 ? 0.8f : 0.5f, 1.0f);
            if (town.isEmpty()) return;
            Long last = CHEERED.get().get(town.get().id());
            if (last != null && now - last < CheerRules.CRIER_TICKS) return;
            int cheered = Cheer.dropForMembers(level, town.get(), c.blockPosition(), CheerRules.CRIER, CheerRules.CRIER_REACH);
            if (cheered > 0) {
                CHEERED.get().put(town.get().id(), now);
                dev.primordia.neoforge.job.JobToday.add(c, cheered);
            }
        }
    }
}
