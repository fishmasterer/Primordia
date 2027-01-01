package dev.primordia.neoforge.test;

import dev.primordia.core.moment.Watch;
import dev.primordia.core.start.Habit;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Spot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.moment.Watching;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.start.StartWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** A player's day as a human (docs/start-valley.md, "The day it watches"): the goals, the ship's light at night, and what it saw them do. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FirstDayGameTests {
    private FirstDayGameTests() {}

    /** Each step gives way to the next, from empty hands to a Nest. */
    @GameTest(template = "floor", batch = "first_day")
    public static void theGoalsLeadToANest(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.getInventory().clearContent();
        says(helper, p, "Make sticks");
        p.getInventory().add(new ItemStack(Items.STICK, 2));
        says(helper, p, "Break grass");
        p.getInventory().add(new ItemStack(Items.BEETROOT_SEEDS, 2));
        says(helper, p, "Craft a Nest");
        p.getInventory().add(new ItemStack(Primordia.NEST_ITEM.get()));
        says(helper, p, "Place your Nest");
        helper.assertTrue(LoopGoals.stage(p).orElseThrow().text().contains("before dark"), "The day has a point from the start: " + LoopGoals.stage(p));
        helper.succeed();
    }

    private static void says(GameTestHelper helper, ServerPlayer p, String start) {
        String line = LoopGoals.goals(p).getFirst().text();
        helper.assertTrue(line.startsWith(start), "Expected \"" + start + "...\", got \"" + line + "\"");
    }

    /** At night the ship's light keeps whoever is still human, and nobody else. */
    @GameTest(template = "floor", batch = "first_day_light")
    public static void nothingHuntsInTheLight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long day = level.getDayTime();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        Spot spot = new Spot(at.getX(), at.getY(), at.getZ()), far = new Spot(at.getX() - 30, at.getY(), at.getZ());
        ServerPlayer p = TestPlayers.survival(helper);
        try {
            StartWorld.forTests(level, Optional.of(new Found(spot, 90, far, spot, far, new Spot(at.getX() - 90, at.getY(), at.getZ()), List.of(spot, far), 0.8)));
            p.moveTo(at.getBottomCenter());
            level.setDayTime(Watch.DAY + 6000);
            Watching.tick(p);
            helper.assertTrue(Watching.spot(p).filter(at::equals).isPresent(), "It watches the spot a Nest could stand: " + Watching.spot(p));
            helper.assertFalse(Watching.inLight(p), "There is no light by day");
            var hunter = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
            hunter.setNoAi(true);
            hunter.setTarget(p);
            helper.assertTrue(hunter.getTarget() == p, "By day it may be hunted");
            level.setDayTime(Watch.DAY + 15_000);
            Watching.tick(p);
            helper.assertTrue(Watching.inLight(p) && hunter.getTarget() == null, "In the light it lets go");
            hunter.setTarget(p);
            helper.assertTrue(hunter.getTarget() == null, "And may not begin again");
            helper.assertTrue(Watching.lit(level, at.offset(20, 0, 0).getCenter(), Watch.SAFE) && !Watching.lit(level, at.offset(60, 0, 0).getCenter(), Watch.SAFE), "Nothing that hunts comes up near it");
            NestBlock.hatch(p);
            Watching.tick(p);
            helper.assertFalse(Watching.inLight(p) || Watching.lit(level, at.getCenter(), Watch.SAFE), "It has no light for a creature");
            hunter.discard();
        } finally {
            level.setDayTime(day);
            StartWorld.forTests(level, Optional.empty());
        }
        helper.succeed();
    }

    /** What a human did most shows in the body they get; who did nothing much gets the plain one. */
    @GameTest(template = "floor", batch = "first_day")
    public static void theBodyRemembers(GameTestHelper helper) {
        ServerPlayer plain = TestPlayers.survival(helper), swimmer = TestPlayers.survival(helper);
        helper.assertTrue(Watching.habit(plain).isEmpty(), "Nothing to see yet");
        NestBlock.hatch(plain);
        helper.assertFalse(Evolution.get(plain).unlockedParts().contains(Habit.SWIMMER.part), "No part for nothing");
        swimmer.awardStat(Stats.CUSTOM.get(Stats.SWIM_ONE_CM), 30_000);
        helper.assertTrue(Watching.habit(swimmer).orElseThrow() == Habit.SWIMMER, "It saw them swim");
        NestBlock.hatch(swimmer);
        helper.assertTrue(Evolution.get(swimmer).unlockedParts().contains(Habit.SWIMMER.part), "They know of the part");
        helper.assertTrue(swimmer.getData(Primordia.FORM).genome().orElseThrow().paint().equals(Habit.SWIMMER.coat), "And wear its colours");
        for (Habit h : Habit.values()) helper.assertTrue(dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(h.part).isPresent(), h.part + " is a part");
        helper.succeed();
    }
}
