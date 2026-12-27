package dev.primordia.neoforge.test;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Arenas;
import dev.primordia.neoforge.progress.Goals;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.test.BossStuckGameTests.Arena;
import dev.primordia.neoforge.voyage.PlanetLife;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Apex lairs as arenas: how they are built ({@code Arenas}), and the fight kept inside them ({@code LairRing}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ArenaGameTests {
    private ArenaGameTests() {}

    private static final int R = ArenaRules.RADIUS;

    /** A hill, a hollow, a tree and somebody's hut: the floor comes out level, and the hut is still there. */
    @GameTest(template = "floor", batch = "arenaBadlands", timeoutTicks = 200)
    public static void arenasAreLevelledRoundWhatPeopleBuilt(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-20, 0, 6, 20, 3, 20, Blocks.TERRACOTTA);
        a.fill(-12, -5, -12, -5, -1, -5, Blocks.AIR);
        a.fill(-3, 0, -6, -3, 7, -6, Blocks.OAK_LOG);
        a.fill(-5, 6, -8, -1, 8, -4, Blocks.OAK_LEAVES);
        a.fill(9, 0, -3, 9, 2, -3, Blocks.OAK_PLANKS);
        a.fill(9, 0, -2, 9, 0, -2, Blocks.CHEST);
        a.fill(9, 0, -1, 9, 2, -1, Blocks.OAK_LOG);
        a.level().setBlock(a.at(10, 0, -4), Blocks.TORCH.defaultBlockState(), 2);
        BlockPos middle = Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.BADLANDS);
        helper.assertTrue(middle.equals(a.mid()), "Most of the land is at this height, so the floor is too: " + middle.subtract(a.mid()));
        helper.assertTrue(is(a, 9, 0, -3, Blocks.OAK_PLANKS) && is(a, 9, 2, -3, Blocks.OAK_PLANKS) && is(a, 9, 0, -2, Blocks.CHEST)
                && is(a, 9, 2, -1, Blocks.OAK_LOG) && is(a, 10, 0, -4, Blocks.TORCH), "The hut still stands, log wall and all");
        int pillars = 0, ring = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.hypot(x, z);
            if (d > R + 0.5 || x >= 7 && x <= 13 && z >= -7 && z <= 2) continue; // the hut, and what is spared round it
            String at = " at " + x + " " + z;
            helper.assertTrue(a.level().getBlockState(a.at(x, -1, z)).isCollisionShapeFullBlock(a.level(), a.at(x, -1, z)), "A floor to stand on" + at);
            boolean wall = d > R - 1 && Math.abs(x) > 2 && Math.abs(z) > 2, pillar = ArenaRules.pillar(x, z);
            int tall = wall ? ArenaRules.RING_HEIGHT : pillar ? ArenaRules.PILLAR_HEIGHT : 0;
            for (int y = 0; y < 9; y++)
                helper.assertTrue(a.level().getBlockState(a.at(x, y, z)).isAir() == y >= tall, "Stands " + tall + " high" + at + ", not at " + y);
            if (pillar) pillars++;
            if (wall) ring++;
        }
        helper.assertTrue(pillars == 5 * 4 && ring > 40, "Five whole pillars (the hut is where the sixth would be) and a ring: " + pillars + ", " + ring);
        for (int z = R + 1; z < R + 5; z++) {
            int step = top(a, 0, z + 1) - top(a, 0, z);
            helper.assertTrue(step >= 0 && step <= 1, "The hill is stepped down to the floor: " + step + " at " + z);
        }
        var found = Goals.lair(a.level(), a.mid().getX(), a.mid().getZ());
        helper.assertTrue(found.centre().equals(middle) && found.ring() == R, "It is found again, not built twice: " + found);
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, 0);
        LairSites.settle(a.level(), apex, middle, middle, middle, R);
        helper.assertTrue(apex.bossUnstick().ring().ring() == R && apex.bossUnstick().canWalkAwayFrom(apex.blockPosition()), "It can walk out of its ring");
        a.done(apex);
    }

    /** In the desert there are fallen pillars to step up on, and a floor of sand that holds over a hole. */
    @GameTest(template = "floor", batch = "arenaSand", timeoutTicks = 200)
    public static void theDesertsFloorIsSandWithRockToStandOn(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-20, -2, -20, 20, -1, 20, Blocks.SAND);
        a.fill(-12, -5, -12, -5, -1, -5, Blocks.AIR);
        Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.DESERT);
        helper.runAfterDelay(40, () -> {
            int rock = 0;
            for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
                if (Math.hypot(x, z) > R - 1) continue;
                helper.assertTrue(is(a, x, -1, z, Blocks.SAND), "Sand to dig in at " + x + " " + z + ": " + a.level().getBlockState(a.at(x, -1, z)));
                if (!is(a, x, 0, z, Blocks.CUT_SANDSTONE)) continue;
                rock++;
                helper.assertTrue(a.level().getBlockState(a.at(x, 1, z)).isAir(), "One step up at " + x + " " + z);
            }
            helper.assertTrue(rock == 60, "Six fallen pillars: " + rock);
            helper.succeed();
        });
    }

    private static boolean is(Arena a, int x, int y, int z, Block b) { return a.level().getBlockState(a.at(x, y, z)).is(b); }

    private static int top(Arena a, int x, int z) {
        for (int y = 10; y > -10; y--) if (!a.level().getBlockState(a.at(x, y, z)).isAir()) return y;
        return -10;
    }

    /** The jungle's trunks hide a fighter; the snow's ridges stop a stomp. */
    @GameTest(template = "floor", batch = "arenaCover", timeoutTicks = 200)
    public static void trunksHideAndRidgesStopStomps(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.JUNGLE);
        int[] trunk = ArenaRules.PILLARS.get(1);
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, 0);
        ServerPlayer p = a.player(trunk[0], 0, trunk[1] + 3);
        apex.moveTo(Vec3.atBottomCenterOf(a.at(trunk[0], 0, trunk[1] - 5)));
        helper.assertFalse(apex.hasLineOfSight(p), "A trunk hides whoever is behind it: eyes " + apex.getEyeHeight() + ", trunk " + is(a, trunk[0], 5, trunk[1], Blocks.JUNGLE_LOG) + ", " + a.where(apex));
        int ferns = count(a, s -> s.is(Blocks.LARGE_FERN));
        helper.assertTrue(ferns > 100, "Tall ferns all over: " + ferns);

        a.fill(-20, 0, -20, 20, 11, 20, Blocks.AIR);
        Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.SNOWY);
        helper.assertTrue(is(a, 6, 0, 6, Blocks.PACKED_ICE) && is(a, 6, 1, 6, Blocks.PACKED_ICE) && !is(a, 6, 2, 6, Blocks.PACKED_ICE), "An ice ridge two high");
        apex.setNoAi(true);
        apex.moveTo(Vec3.atBottomCenterOf(a.at(4, 0, 4)).add(0.5, 0, 0.5)); // as close to the ridge as any of them stands
        CreatureEntity hidden = a.prey(a.player(7, 0, 7)), open = a.prey(a.player(1, 0, 4));
        for (var c : new CreatureEntity[]{hidden, open}) {
            c.setInvulnerable(false);
            c.setOnGround(true);
            c.setHealth(c.getMaxHealth());
        }
        helper.assertTrue(apex.distanceTo(hidden) < apex.getBbWidth() / 2 + MoveRules.shape(MoveRules.Kind.STOMP).reach() + hidden.getBbWidth() / 2, "Setup: in a stomp's reach");
        apex.setTarget(open);
        apex.landForTest(MoveRules.Kind.STOMP);
        helper.assertTrue(hidden.getHealth() == hidden.getMaxHealth(), "The ridge stops the stomp");
        helper.assertTrue(open.getHealth() < open.getMaxHealth(), "In the open it lands");
        hidden.discard();
        open.discard();
        a.done(apex);
    }

    private static int count(Arena a, java.util.function.Predicate<BlockState> what) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(a.at(-R, 0, -R), a.at(R, 3, R))) if (what.test(a.level().getBlockState(p))) n++;
        return n;
    }

    /** A ring somebody already found is left as it is. */
    @GameTest(template = "floor", batch = "arenaFound", timeoutTicks = 200)
    public static void lairsAlreadyFoundKeepTheirRing(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d <= 6 || d > 7.5 || Math.abs(x) <= 2 || Math.abs(z) <= 2) continue;
            a.fill(x, 0, z, x, 0, z, Math.floorMod(x * 7 + z * 3, 4) == 0 ? Blocks.BONE_BLOCK : Blocks.RED_TERRACOTTA);
        }
        int before = count(a, s -> !s.isAir());
        var lair = Goals.lair(a.level(), a.mid().getX(), a.mid().getZ());
        helper.assertTrue(lair.centre().equals(a.mid()) && lair.ring() == 7, "The old ring is the lair: " + lair);
        helper.assertTrue(count(a, s -> !s.isAir()) == before && before > 20, "Nothing is built over it");
        a.done();
    }

    /** A new Waymark's floor is as wide as an arena, and goes round what people built. */
    @GameTest(template = "floor", batch = "arenaWaymark", timeoutTicks = 200)
    public static void newWaymarksHaveRoomToFight(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(8, 0, 8, 8, 2, 8, Blocks.OAK_PLANKS);
        int ring = PlanetLife.forTestsBuild(a.level(), a.at(0, 1, 0));
        helper.assertTrue(ring == R, "Its stones stand an arena's width out: " + ring);
        helper.assertTrue(is(a, 12, 0, 0, Blocks.SMOOTH_BASALT) && is(a, 0, 0, -13, Blocks.SMOOTH_BASALT) && is(a, 7, 1, 0, Blocks.AIR), "On a wide clear floor");
        helper.assertTrue(is(a, 8, 0, 8, Blocks.OAK_PLANKS) && is(a, 8, 2, 8, Blocks.OAK_PLANKS), "Round what somebody built");
        a.done();
    }

    /** With a ring of 6 the fight ends 12 out: no blow lands from past it, the apex won't follow, and it walks back. */
    @GameTest(template = "floor", batch = "arenaEdge", timeoutTicks = 700)
    public static void theFightStaysInTheRing(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        int ring = 6, edge = ring + ArenaRules.PAST_RING;
        CreatureEntity apex = a.boss(Rank.APEX, 0, 0, 0);
        LairSites.settle(a.level(), apex, a.mid(), a.mid(), a.mid(), ring);
        ServerPlayer p = a.player(edge + 3, 0, 0);
        CreatureEntity prey = a.prey(p);
        float full = apex.getMaxHealth();
        helper.assertFalse(apex.hurt(a.level().damageSources().playerAttack(p), 40), "Turned away from outside");
        helper.assertTrue(apex.getHealth() == full && !apex.recovery().fighting(), "No harm, and no fight");
        p.moveTo(Vec3.atBottomCenterOf(a.at(edge - 3, 0, 0)));
        apex.hurt(a.level().damageSources().playerAttack(p), 40);
        helper.assertTrue(apex.getHealth() < full && apex.recovery().fighting(), "Inside it, the blow lands");
        p.moveTo(Vec3.atBottomCenterOf(a.at(edge + 3, 0, 0)));
        helper.assertFalse(apex.canAttack(prey), "It leaves whoever is outside alone");
        apex.moveTo(Vec3.atBottomCenterOf(a.at(edge - 2, 0, 0)));
        boolean[] home = {false};
        double[] far = {0};
        helper.onEachTick(() -> {
            far[0] = Math.max(far[0], flat(a, apex));
            if (helper.getTick() < 60) { // pushed at the edge, chasing
                apex.setTarget(prey);
                apex.setDeltaMovement(0.4, apex.getDeltaMovement().y, 0.1);
            }
            home[0] |= helper.getTick() > 60 && flat(a, apex) <= ring;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(far[0] <= edge + 0.6, "Never past the edge: " + far[0]);
            helper.assertTrue(home[0], "It walks back inside its ring: " + a.where(apex));
            helper.assertTrue(!apex.recovery().fighting() && apex.getHealth() == full, "And the fight is over: " + apex.getHealth());
            prey.discard();
            a.done(apex);
        });
    }

    private static double flat(Arena a, CreatureEntity c) {
        return Math.hypot(c.getX() - a.mid().getX() - 0.5, c.getZ() - a.mid().getZ() - 0.5);
    }

    /** The Ravager's charge into a pillar brings its top down beside it: the same blocks, moved. */
    @GameTest(template = "floor", batch = "arenaRubble", timeoutTicks = 300)
    public static void theRavagerBringsAPillarDown(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        var middle = Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.BADLANDS);
        int[] pillar = ArenaRules.PILLARS.get(1);
        CreatureEntity apex = a.boss(Rank.APEX, pillar[0] + 1, 0, pillar[1] - 9);
        apex.setGenome(ApexDesigns.load(a.level(), ApexDesigns.BADLANDS));
        LairSites.settle(a.level(), apex, apex.blockPosition(), middle, middle, R);
        CreatureEntity prey = a.prey(a.player(pillar[0] + 1, 0, pillar[1] + 4));
        apex.chargeForTest(prey);
        BlockPos low = middle.offset(pillar[0], 0, pillar[1]);
        helper.succeedWhen(() -> {
            int inPillar = 0, beside = 0;
            for (BlockPos p : BlockPos.betweenClosed(low.offset(-1, 0, -1), low.offset(2, ArenaRules.PILLAR_HEIGHT - 1, 2))) {
                if (!a.level().getBlockState(p).is(net.minecraft.world.level.block.Blocks.RED_TERRACOTTA)) continue;
                int x = p.getX() - low.getX(), z = p.getZ() - low.getZ();
                if (x >= 0 && x <= 1 && z >= 0 && z <= 1) inPillar++;
                else beside++;
            }
            helper.assertTrue(inPillar == 4 * (ArenaRules.PILLAR_HEIGHT - 1) && beside == 4, inPillar + " left standing and " + beside + " beside it, " + a.where(apex));
            prey.discard();
            a.done(apex);
        });
    }

    /** A charge into a pillar stuns the apex. */
    @GameTest(template = "floor", batch = "arenaCrash", timeoutTicks = 300)
    public static void aChargeCrashesIntoAPillar(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        Arenas.build(a.level(), a.mid(), ApexDesigns.Lair.BADLANDS);
        int[] pillar = ArenaRules.PILLARS.get(1);
        CreatureEntity apex = a.boss(Rank.APEX, pillar[0] + 1, 0, pillar[1] - 9);
        LairSites.settle(a.level(), apex, apex.blockPosition(), a.mid(), a.mid(), R);
        CreatureEntity prey = a.prey(a.player(pillar[0] + 1, 0, pillar[1] + 4));
        apex.chargeForTest(prey);
        boolean[] stunned = {false};
        helper.onEachTick(() -> stunned[0] |= apex.combatPhase() == MoveRules.Phase.STUNNED);
        helper.succeedWhen(() -> {
            helper.assertTrue(stunned[0], "It crashes and is stunned: " + a.where(apex) + ", " + apex.combatPhase());
            prey.discard();
            a.done(apex);
        });
    }
}
