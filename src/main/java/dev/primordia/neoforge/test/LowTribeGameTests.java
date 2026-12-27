package dev.primordia.neoforge.test;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.LowTribes;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The camps of the sea floor and the caves (docs/low-tribes.md), built in a block of sea and a block of rock high over the arena. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class LowTribeGameTests {
    private LowTribeGameTests() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int WIDE = 34, DEEP = 6, HIGH = 24;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) if (level.getBlockState(p) != s) level.setBlock(p, s, QUIET);
    }

    private static BlockPos middle(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(3, 60, 3));
    }

    private static void clear(ServerLevel level, BlockPos at) {
        for (RivalTribe r : List.copyOf(RivalSavedData.get(level.getServer()).free())) {
            if (r.dwelling() == Dwelling.LAND) continue;
            RivalCamps.forTestsHide(level.getServer(), r.id());
            RivalSavedData.get(level.getServer()).remove(r.id());
        }
        fill(level, at.offset(-WIDE, -DEEP, -WIDE), at.offset(WIDE, HIGH, WIDE), Blocks.AIR.defaultBlockState());
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(at).inflate(WIDE + 8), e -> !(e instanceof ServerPlayer))) e.discard();
    }

    /** A block of sea on a bed of stone that rises and falls a little, with kelp on it. */
    private static BlockPos sea(GameTestHelper helper, int depth) {
        ServerLevel level = helper.getLevel();
        BlockPos at = middle(helper);
        clear(level, at);
        fill(level, at.offset(-WIDE, -DEEP, -WIDE), at.offset(WIDE, depth, WIDE), Blocks.STONE.defaultBlockState());
        fill(level, at.offset(-WIDE + 1, 1, -WIDE + 1), at.offset(WIDE - 1, depth, WIDE - 1), Blocks.WATER.defaultBlockState());
        fill(level, at.offset(4, 1, -20), at.offset(12, 3, 20), Blocks.STONE.defaultBlockState());
        fill(level, at.offset(-12, -2, -6), at.offset(-6, 0, 2), Blocks.WATER.defaultBlockState());
        for (int i = -10; i < 0; i += 3) level.setBlock(at.offset(i, 1, 6), Blocks.SEAGRASS.defaultBlockState(), QUIET);
        return at;
    }

    /** A block of rock with a cave on each of its four sides, and water and lava in it. */
    private static BlockPos rock(GameTestHelper helper, boolean caves) {
        ServerLevel level = helper.getLevel();
        BlockPos at = middle(helper);
        clear(level, at);
        fill(level, at.offset(-WIDE, -DEEP, -WIDE), at.offset(WIDE, HIGH, WIDE), Blocks.STONE.defaultBlockState());
        fill(level, at.offset(-8, 9, -8), at.offset(-2, 14, -2), Blocks.LAVA.defaultBlockState());
        fill(level, at.offset(3, 2, 3), at.offset(9, 13, 9), Blocks.WATER.defaultBlockState());
        fill(level, at.offset(-15, -3, 1), at.offset(-9, 5, 6), Blocks.GRAVEL.defaultBlockState());
        if (caves) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos cave = at.relative(d, 28).above(3);
            fill(level, cave.offset(-4, 0, -4), cave.offset(4, 4, 4), Blocks.AIR.defaultBlockState());
        }
        return at;
    }

    /** Everything of the camp is where its plan has it, once the world has had time to knock over what can't stand. */
    private static void stands(GameTestHelper helper, RivalTribe r) {
        for (Map.Entry<BlockPos, String> e : LowTribes.forTestsPlan(r).entrySet()) {
            String want = e.getValue();
            BlockState have = helper.getLevel().getBlockState(e.getKey());
            boolean same = want.equals("minecraft:air") ? have.isAir() || have.is(Blocks.WATER) && r.dwelling() == Dwelling.WATER
                    : Building.stateOf(want).orElseThrow().is(have.getBlock());
            helper.assertTrue(same, "At " + e.getKey().subtract(middle(helper)) + " stands " + have + " and not " + want);
        }
    }

    private static List<CreatureEntity> people(ServerLevel level, RivalTribe r) {
        return level.getEntitiesOfClass(CreatureEntity.class, new AABB(new BlockPos(r.camp().x(), r.camp().y(), r.camp().z())).inflate(40),
                c -> RivalCamps.rivalOf(c).filter(r.id()::equals).isPresent());
    }

    /** On the sea floor: a level camp with water in every gap, and a people of swimmers at home in it. */
    @GameTest(template = "floor", batch = "low_tribe_sea", timeoutTicks = 400)
    public static void aSeaTribeLivesOnTheSeaFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = sea(helper, 22);
        RivalTribe r = LowTribes.forTestsBuild(level, Dwelling.WATER, at, 5).orElseThrow(() -> new IllegalStateException("No room for it"));
        TestPlayers.mock(helper).moveTo(at.getX() + 0.5, at.getY() + 5, at.getZ() + 0.5); // its people are only there while somebody is near
        RivalCamps.forTestsShow(level.getServer(), r);
        List<CreatureEntity> people = people(level, r);
        helper.assertTrue(people.size() == 7, "Its chief and six more: " + people.size());
        for (CreatureEntity c : people) helper.assertTrue(c.livesInWater() && c.isAmphibious() && level.getFluidState(c.blockPosition()).is(FluidTags.WATER), "In the water: " + c.position());
        helper.assertTrue(Villages.onTheirOwn(level.getServer()).stream().noneMatch(o -> o.id().equals(r.id())), "No tribe of the land takes it for a neighbour");
        helper.runAfterDelay(200, () -> {
            stands(helper, r);
            int fire = r.camp().y() - 2;
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(at.getX() - 13, fire + 1, at.getZ() - 13), new BlockPos(at.getX() + 13, at.getY() + 20, at.getZ() + 13)))
                helper.assertFalse(level.getBlockState(p).isAir(), "No pocket of air at " + p.subtract(at));
            helper.assertTrue(level.getBlockState(at.atY(fire + 2)).is(Blocks.BUBBLE_COLUMN), "The hearth breathes: " + level.getBlockState(at.atY(fire + 2)));
            for (CreatureEntity c : people) helper.assertTrue(c.isAlive() && c.isInWater() && c.position().distanceTo(at.getCenter()) < 30, "Alive and at home (" + c.getHealth() + ", " + c.getLastDamageSource() + ", " + level.getBlockState(c.blockPosition()) + "): " + c.position().subtract(at.getCenter()));
            clear(level, at);
            helper.succeed();
        });
    }

    /** In the rock: a dry hall with a way in that can be walked, and a people that keeps to it. */
    @GameTest(template = "floor", batch = "low_tribe_cave", timeoutTicks = 400)
    public static void aCaveTribeLivesInAHallOfRock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = rock(helper, true);
        RivalTribe r = LowTribes.forTestsBuild(level, Dwelling.UNDERGROUND, at, 5).orElseThrow(() -> new IllegalStateException("No room for it"));
        TestPlayers.mock(helper).moveTo(at.getX() + 0.5, at.getY() + 5, at.getZ() + 0.5); // its people are only there while somebody is near
        RivalCamps.forTestsShow(level.getServer(), r);
        List<CreatureEntity> people = people(level, r);
        helper.assertTrue(people.size() == 7, "Its chief and six more: " + people.size());
        for (CreatureEntity c : people) helper.assertTrue(c.dwelling() == Dwelling.UNDERGROUND && level.noCollision(c) && !c.isInLava(), "On the floor of its hall: " + c.position().subtract(at.getCenter()));
        helper.runAfterDelay(200, () -> {
            stands(helper, r);
            helper.assertTrue(Direction.Plane.HORIZONTAL.stream().anyMatch(d -> walks(level, new BlockPos(r.camp().x(), r.camp().y() - 1, r.camp().z()), at.relative(d, 28).above(3))), "A way in from a cave");
            Set<BlockPos> planned = LowTribes.forTestsPlan(r).keySet();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-12, 1, -12), at.offset(12, 8, 12)))
                helper.assertTrue(level.getFluidState(p).isEmpty() || planned.contains(p) || level.getBlockState(p).isSolid(), "Nothing has run in at " + p.subtract(at) + ": " + level.getBlockState(p));
            for (CreatureEntity c : people) helper.assertTrue(c.isAlive() && c.getY() < at.getY() + 11 && c.position().distanceTo(at.getCenter()) < 36, "Alive and at home (" + c.getHealth() + ", " + c.getLastDamageSource() + ", " + level.getBlockState(c.blockPosition()) + "): " + c.position().subtract(at.getCenter()));
            clear(level, at);
            helper.succeed();
        });
    }

    /** Whether somebody two blocks tall gets from beside {@code from} to {@code to} a step at a time. */
    private static boolean walks(ServerLevel level, BlockPos from, BlockPos to) {
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (Direction d : Direction.Plane.HORIZONTAL) open.add(from.relative(d));
        while (!open.isEmpty() && seen.size() < 20_000) {
            BlockPos p = open.poll();
            if (p.equals(to)) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) for (int up = -1; up <= 1; up++) {
                BlockPos q = p.relative(d).above(up);
                if (level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
                        && level.getBlockState(q.below()).isSolid() && level.getFluidState(q).isEmpty() && seen.add(q)) open.add(q);
            }
        }
        return false;
    }

    /** Where it doesn't fit it isn't built, and nothing there is touched: too shallow, over a wreck, or with no cave to come in by. */
    @GameTest(template = "floor", batch = "low_tribe_none", timeoutTicks = 200)
    public static void aLowCampLeavesAPlaceThatDoesNotFit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        refused(helper, Dwelling.WATER, sea(helper, 12), "Too shallow");
        BlockPos at = sea(helper, 22);
        level.setBlock(at.offset(-3, 1, 3), Blocks.CHEST.defaultBlockState(), QUIET);
        refused(helper, Dwelling.WATER, at, "Over a wreck");
        refused(helper, Dwelling.UNDERGROUND, rock(helper, false), "No cave near");
        at = rock(helper, true);
        fill(level, at.offset(-WIDE, 14, -WIDE), at.offset(WIDE, HIGH, WIDE), Blocks.AIR.defaultBlockState());
        refused(helper, Dwelling.UNDERGROUND, at, "Too little rock over it");
        clear(level, at);
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, Dwelling home, BlockPos at, String why) {
        ServerLevel level = helper.getLevel();
        long before = sum(level, at);
        Optional<RivalTribe> r = LowTribes.forTestsBuild(level, home, at, 5);
        helper.assertTrue(r.isEmpty() && sum(level, at) == before, why + ": not built, and nothing touched");
    }

    private static long sum(ServerLevel level, BlockPos at) {
        long n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-20, -DEEP, -20), at.offset(20, HIGH, 20))) n = n * 31 + Block.getId(level.getBlockState(p));
        return n;
    }
}
