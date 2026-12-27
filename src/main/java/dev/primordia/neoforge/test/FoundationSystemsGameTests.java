package dev.primordia.neoforge.test;

import dev.primordia.core.companion.StuckLadder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for the shared systems: the tick cadence, the pathing recovery ladder and the status signal. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FoundationSystemsGameTests {
    private FoundationSystemsGameTests() {}

    /**
     * A tame starter in a 5x5 pen with walls three high (too high to hop), wanting to go somewhere outside it. The
     * only way out is climbing onto the wall top, which only the recovery ladder's pit step does.
     */
    private static CreatureEntity penned(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 8; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) for (int y = 1; y <= 3; y++)
            if (x == 0 || x == 6 || z == 0 || z == 6) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        ServerPlayer owner = TestPlayers.mock(helper);
        owner.moveTo(helper.absoluteVec(new Vec3(0.5, 4, 0.5)));
        NestBlock.hatch(owner);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        c.tame(owner);
        c.setNoAi(true); // nothing else steers it: only the recovery ladder acts
        return c;
    }

    private static void wantToGo(GameTestHelper helper, CreatureEntity c) {
        BlockPos goal = helper.absolutePos(new BlockPos(3, 1, -6));
        c.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
    }

    /** Out of the pen's 5x5 floor: on a wall top or beyond. Measured from the pen's centre, so test rotation doesn't matter. */
    private static boolean outsidePen(GameTestHelper helper, CreatureEntity c) {
        Vec3 centre = helper.absoluteVec(new Vec3(3.5, 1, 3.5));
        return c.getY() >= centre.y + 2 || Math.abs(c.getX() - centre.x) > 2.5 || Math.abs(c.getZ() - centre.z) > 2.5;
    }

    @GameTest(template = "floor", batch = "foundation", timeoutTicks = 200)
    public static void penned_creature_climbs_out_through_the_ladder(GameTestHelper helper) {
        CreatureEntity c = penned(helper);
        wantToGo(helper, c);
        // The pit step comes at the ladder's PIT_AT check: well inside the timeout.
        int bound = (StuckLadder.PIT_AT + 2) * StuckLadder.CHECK_TICKS + 20;
        helper.onEachTick(() -> {
            c.setOnGround(true); // no AI means no physics step to set it; it is standing on the floor
            if (!outsidePen(helper, c) && c.getNavigation().getPath() == null) wantToGo(helper, c);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(c.isAlive(), "The creature should be alive");
            helper.assertTrue(outsidePen(helper, c), "A penned creature that wants out should climb out");
        });
        helper.runAfterDelay(bound + 1, () -> {
            var path = c.getNavigation().getPath();
            if (!outsidePen(helper, c)) helper.fail("Still penned after " + bound + " ticks; path="
                    + (path == null ? "none" : path.getTarget().toShortString() + " nodes=" + path.getNodeCount() + " next=" + path.getNextNodeIndex())
                    + " at=" + c.blockPosition().toShortString() + " ground=" + c.onGround() + " tame=" + c.isTame());
        });
    }

    /**
     * Playtest 28 Dec: a dozen citizens stood on each other in a trench beside their Totem, some of them from other cities. It was two
     * deep and too long to pass for a pit, and their places round the fire were in it.
     */
    @GameTest(template = "floor", batch = "foundation_trench", timeoutTicks = 300)
    public static void aTrenchByTheTotemHoldsNobody(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(0, 1, 0)).offset(0, 0, 400), totem = from.offset(8, 2, 6);
        net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(totem), 3).forEach(c -> level.setChunkForced(c.x, c.z, true));
        // Earth two high, 40 by 40, and in it a trench of 3 by 18.
        for (int x = -12; x < 28; x++) for (int z = -14; z < 26; z++) for (int y = 0; y < 8; y++) {
            boolean trench = x >= 0 && x < 18 && z >= 8 && z < 11;
            level.setBlock(from.offset(x, y, z), (y < 2 && !trench ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
        }
        BlockPos in = from.offset(9, 0, 9);
        dev.primordia.neoforge.tribe.CampGround.forget();
        var camp = dev.primordia.neoforge.tribe.CampGround.look(level, totem, 9);
        helper.assertTrue(camp.has(totem.offset(3, 0, 0)) && camp.spots().stream().noneMatch(p -> p.getY() < totem.getY()), "No place in the camp is down the trench");
        for (int i = 0; i < 12; i++) helper.assertTrue(dev.primordia.neoforge.tribe.CampGround.place(level, totem, i, 12, 4).y >= totem.getY(), "Place " + i + " is on the ground beside it");

        ServerPlayer owner = TestPlayers.mock(helper);
        java.util.List<CreatureEntity> both = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
            c.moveTo(in.getX() + 0.5 + 3 * i, in.getY(), in.getZ() + 0.5, 0, 0);
            if (i == 0) c.tame(owner);
            c.setNoAi(true);
            level.addFreshEntity(c);
            if (i == 1) c.getPersistentData().putUUID(dev.primordia.neoforge.civ.influence.Visitors.TAG, java.util.UUID.randomUUID()); // another city's; one that joins so is sent home
            both.add(c);
        }
        helper.onEachTick(() -> both.forEach(c -> {
            c.setOnGround(true);
            if (c.getY() < totem.getY() && c.getNavigation().getPath() == null) c.getNavigation().moveTo(totem.getX() + 0.5, totem.getY(), totem.getZ() + 0.5, 1);
        }));
        helper.succeedWhen(() -> {
            for (CreatureEntity c : both) helper.assertTrue(c.isAlive() && c.getY() >= totem.getY() - 0.1, (c.isTame() ? "Your own" : "The visitor") + " is out of it: " + c.position().subtract(Vec3.atLowerCornerOf(in)));
            both.forEach(net.minecraft.world.entity.Entity::discard);
            net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(totem), 3).forEach(c -> level.setChunkForced(c.x, c.z, false));
        });
    }

    @GameTest(template = "floor", batch = "foundation", timeoutTicks = 260)
    public static void sitting_creature_is_left_where_it_is(GameTestHelper helper) {
        CreatureEntity c = penned(helper);
        c.setOrderedToSit(true);
        wantToGo(helper, c);
        helper.runAfterDelay(240, () -> {
            helper.assertFalse(outsidePen(helper, c), "A creature told to sit is never moved by the recovery ladder");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "foundation")
    public static void cadence_spreads_spawned_creatures(GameTestHelper helper) {
        int[] perTick = new int[20];
        for (int i = 0; i < 10; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setNoAi(true);
            for (int t = 0; t < 20; t++) {
                c.tickCount = t;
                if (Ticks.every(c, 20)) perTick[t]++;
            }
            helper.assertTrue(java.util.stream.IntStream.range(0, 20).filter(t -> {
                c.tickCount = t;
                return Ticks.every(c, 20);
            }).count() == 1, "Each creature runs a 20-tick check once per 20 ticks");
        }
        int max = java.util.Arrays.stream(perTick).max().orElse(0);
        helper.assertTrue(max <= 4, "Ten creatures spawned together should spread over the period, most on one tick: " + max);
        helper.succeed();
    }

    /** The status board on a real creature: the most urgent reason syncs, and the builder's item wrapper still works. */
    @GameTest(template = "floor", batch = "foundation")
    public static void status_shows_the_most_urgent_reason(GameTestHelper helper) {
        var hungry = dev.primordia.core.companion.StatusBoard.Reason.HUNGRY;
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setNoAi(true);
        helper.assertTrue(c.status().isNone(), "A new creature has nothing wrong");
        c.setStatus(hungry);
        helper.assertTrue(c.status().reason() == hungry, "Hungry should show");
        c.setWaitingFor("minecraft:oak_planks");
        helper.assertTrue(c.status().reason() == dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM,
                "A builder out of planks is more urgent than hunger");
        helper.assertTrue(c.waitingFor().equals("minecraft:oak_planks"), "waitingFor() still reads the item: " + c.waitingFor());
        c.setWaitingFor("");
        helper.assertTrue(c.waitingFor().isEmpty() && c.status().reason() == hungry, "Back to hungry once the planks came");
        c.clearStatus(hungry);
        helper.assertTrue(c.status().isNone(), "Nothing wrong once fed");
        helper.succeed();
    }

    /** The look card's server answer: the owner's name for a tame creature, nothing for one out of range. */
    @GameTest(template = "floor", batch = "foundation")
    public static void look_query_answers_only_near_creatures(GameTestHelper helper) {
        ServerPlayer owner = TestPlayers.mock(helper);
        owner.moveTo(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        c.setNoAi(true);
        c.tame(owner);
        var info = dev.primordia.neoforge.network.LookQueryPayload.answer(owner, c.getId());
        helper.assertTrue(info.isPresent(), "A creature next to the player is answered");
        helper.assertTrue(info.get().owner().equals(owner.getGameProfile().getName()), "Owner name: " + info.get().owner());
        helper.assertTrue(info.get().tribe().isEmpty() && info.get().role().isEmpty(), "No tribe, no job");
        owner.moveTo(owner.getX() + dev.primordia.neoforge.network.LookQueryPayload.RANGE + 4, owner.getY(), owner.getZ());
        helper.assertTrue(dev.primordia.neoforge.network.LookQueryPayload.answer(owner, c.getId()).isEmpty(),
                "Out of range: nothing to look at");
        helper.succeed();
    }

    /** A 3x3 roof on a pillar, 5 blocks up: a ledge. The floor around it is open ground. */
    private static BlockPos roof(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) for (int y = 1; y < 9; y++) for (int z = 0; z < 9; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(4, y, 4), Blocks.STONE);
        for (int x = 3; x <= 5; x++) for (int z = 3; z <= 5; z++) helper.setBlock(new BlockPos(x, 5, z), Blocks.STONE);
        return helper.absolutePos(new BlockPos(4, 6, 4));
    }

    /** 0.24 playtest: rescues put city creatures on roofs, and they walked off and died. A roof is never open ground. */
    @GameTest(template = "floor", batch = "foundation")
    public static void rescues_never_land_on_a_roof(GameTestHelper helper) {
        BlockPos top = roof(helper);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        c.setNoAi(true);
        var level = helper.getLevel();
        helper.assertTrue(!dev.primordia.neoforge.entity.Unstick.open(level, c, top), "The roof top is a ledge");
        helper.assertTrue(dev.primordia.neoforge.entity.Unstick.open(level, c, helper.absolutePos(new BlockPos(1, 1, 1))),
                "The floor is open ground");
        BlockPos at = dev.primordia.neoforge.entity.Unstick.landing(level, c, top, 0, true, Integer.MAX_VALUE);
        helper.assertTrue(at == null || at.getY() < top.getY() - 1, "A rescue near the roof doesn't land on it: " + at);
        BlockPos asked = dev.primordia.neoforge.entity.Unstick.landing(level, c, top, 0, false, Integer.MAX_VALUE);
        helper.assertTrue(asked != null, "A call the player asked for still lands by them");
        helper.succeed();
    }

    /** A small walled room is not a ledge: pets still follow their owner indoors. */
    @GameTest(template = "floor", batch = "foundation")
    public static void a_small_room_is_still_open_ground(GameTestHelper helper) {
        CreatureEntity c = penned(helper);
        helper.assertTrue(dev.primordia.neoforge.entity.Unstick.open(helper.getLevel(), c, helper.absolutePos(new BlockPos(3, 1, 3))),
                "A walled pen has no drop, so it is fine to land in");
        helper.succeed();
    }

    /** Wide bodies take straight lines only over level, solid ground with room for the whole body. */
    @GameTest(template = "floor", batch = "foundation")
    public static void wide_body_straight_lines_need_room_and_ground(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE); // our own floor: the template's is smaller
            for (int y = 1; y < 5; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 4));
        c.setNoAi(true);
        Vec3 from = c.position(), to = helper.absoluteVec(new Vec3(7.5, 1, 4.5));
        String why = dev.primordia.neoforge.entity.WideGroundNavigation.blocker(c, from, to);
        helper.assertTrue(why == null, "Flat open floor is clear: " + why + " from " + from + " width " + c.getBbWidth());
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.STONE);
        helper.assertTrue(!dev.primordia.neoforge.entity.WideGroundNavigation.clear(c, from, to), "A block in the way is not clear");
        helper.setBlock(new BlockPos(4, 1, 4), Blocks.AIR);
        for (int z = 2; z <= 6; z++) helper.setBlock(new BlockPos(4, 0, z), Blocks.AIR);
        helper.assertTrue(!dev.primordia.neoforge.entity.WideGroundNavigation.clear(c, from, to), "A gap in the floor is not clear");
        helper.assertTrue(dev.primordia.neoforge.entity.WideGroundNavigation.reach(2.0f) > dev.primordia.neoforge.entity.WideGroundNavigation.reach(0.6f),
                "Wider bodies reach nodes from further away");
        helper.succeed();
    }
}
