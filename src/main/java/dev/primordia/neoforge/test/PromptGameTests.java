package dev.primordia.neoforge.test;

import dev.primordia.core.journal.InstinctPrompts.Prompt;
import dev.primordia.core.journal.SpacePrompts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Prompts;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Onboarding step 3: instinct prompts fire on a stuck pattern, one at a time, and retire for good once done. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PromptGameTests {
    private PromptGameTests() {}

    private static ServerPlayer hatched(GameTestHelper helper) {
        for (int x = 0; x < 8; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 8; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        return p;
    }

    private static CreatureEntity wild(GameTestHelper helper, BlockPos at) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        c.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(c.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        c.setNoAi(true);
        return c;
    }

    /** Standing by a calm creature in combat stance brings "greet it"; the first Impress retires it for good. */
    @GameTest(template = "floor", batch = "prompts", timeoutTicks = 200)
    public static void greetPromptShowsThenRetires(GameTestHelper helper) {
        Prompts.reset();
        ServerPlayer p = hatched(helper);
        CreatureEntity c = wild(helper, new BlockPos(5, 1, 3));
        // Mock players don't tick, so the once-a-second check runs by hand.
        for (int s = 0; s < 2; s++) Prompts.check(p, true);
        helper.assertFalse(Prompts.wasShown(p, Prompt.GREET), "Not before 3 seconds");
        Prompts.check(p, true);
        helper.succeedWhen(() -> {
            helper.assertTrue(Prompts.wasShown(p, Prompt.GREET), "Greet prompt after 3 seconds near it");
            helper.assertFalse(Prompts.retired(p, Prompt.GREET), "Not retired yet");
            dev.primordia.neoforge.social.Social.greet(p, c);
            helper.assertTrue(Prompts.retired(p, Prompt.GREET), "Retired by the first Impress");
            helper.assertFalse(Prompts.show(p, Prompt.GREET), "A retired prompt never shows again");
        });
    }

    /** One prompt at a time, and the same one waits before it comes back. */
    @GameTest(template = "floor", batch = "prompts")
    public static void promptsShowOneAtATime(GameTestHelper helper) {
        Prompts.reset();
        ServerPlayer p = hatched(helper);
        helper.assertTrue(Prompts.show(p, Prompt.STAGGER), "First prompt shows");
        helper.assertFalse(Prompts.show(p, Prompt.ORDERS), "A second waits while the first is up");
        Prompts.done(p, Prompt.STAGGER);
        helper.assertTrue(Journals.get(p).hasLearned("prompt:stagger"), "Doing the thing sets the journal mark");
        helper.assertTrue(Prompts.show(p, Prompt.ORDERS), "Once it is done, the next may show");
        helper.succeed();
    }

    /** Knocked back twice by the same big-creature move: "step aside". A dodge retires it. */
    @GameTest(template = "floor", batch = "prompts")
    public static void dodgePromptAfterTwoHits(GameTestHelper helper) {
        Prompts.reset();
        ServerPlayer p = hatched(helper);
        Prompts.hitByBigMove(p, "lunge");
        helper.assertFalse(Prompts.wasShown(p, Prompt.DODGE), "Not after one hit");
        Prompts.hitByBigMove(p, "roar");
        helper.assertFalse(Prompts.wasShown(p, Prompt.DODGE), "Not after two different moves");
        Prompts.hitByBigMove(p, "lunge");
        helper.assertTrue(Prompts.wasShown(p, Prompt.DODGE), "After the same move twice");
        Prompts.dodgedBigMove(p);
        helper.assertTrue(Prompts.retired(p, Prompt.DODGE), "A dodge retires it");
        helper.succeed();
    }

    /** "Meet new species" retires on meeting a new species, but only once it has been shown. */
    @GameTest(template = "floor", batch = "prompts")
    public static void freshSpeciesRetiresOnANewMeeting(GameTestHelper helper) {
        Prompts.reset();
        ServerPlayer p = hatched(helper);
        Journals.met(p, "early", "Early");
        helper.assertFalse(Prompts.retired(p, Prompt.FRESH_SPECIES), "A meeting before the prompt doesn't retire it");
        helper.assertTrue(Prompts.show(p, Prompt.FRESH_SPECIES), "Shows on a repeat hunt");
        Journals.met(p, "early", "Early");
        helper.assertFalse(Prompts.retired(p, Prompt.FRESH_SPECIES), "Meeting a known species again doesn't count");
        Journals.met(p, "later", "Later");
        helper.assertTrue(Prompts.retired(p, Prompt.FRESH_SPECIES), "Meeting a new species retires it");
        helper.succeed();
    }

    /** A new pilot who sits on the ground, then circles below space, is told how to go on; each stops once done. */
    @GameTest(template = "floor", batch = "prompts", skyAccess = true)
    public static void aPilotStuckOnTheWayToSpaceIsHelped(GameTestHelper helper) {
        Prompts.reset();
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        try {
            r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            r.ship.setOnGround(true);
            for (int s = 1; s < SpacePrompts.seconds(Prompt.TAKE_OFF); s++) Prompts.check(r.p, true);
            helper.assertFalse(Prompts.wasShown(r.p, Prompt.TAKE_OFF), "Left to work it out first");
            Prompts.check(r.p, true);
            helper.assertTrue(Prompts.wasShown(r.p, Prompt.TAKE_OFF), "Then told how to climb");
            r.ship.setOnGround(false);
            for (int s = 0; s < SpacePrompts.seconds(Prompt.CLIMB); s++) Prompts.check(r.p, true);
            helper.assertTrue(Prompts.retired(r.p, Prompt.TAKE_OFF), "In the air: that one is done");
            helper.assertTrue(Prompts.wasShown(r.p, Prompt.CLIMB) == dev.primordia.neoforge.voyage.space.Deep.leaves(r.level), "And how high space is");
        } finally {
            r.cleanUp();
        }
        helper.succeed();
    }

    /** The prompt's words print the bound key, not a fixed letter. */
    @GameTest(template = "floor", batch = "prompts")
    public static void promptTextUsesKeybinds(GameTestHelper helper) {
        var text = Prompts.textForTest(Prompt.ORDERS);
        boolean keybind = text.getSiblings().stream().anyMatch(s -> s.getContents() instanceof net.minecraft.network.chat.contents.KeybindContents k
                && k.getName().equals("key.primordia.orders"));
        helper.assertTrue(keybind, "Orders prompt names the bound key: " + text);
        helper.succeed();
    }

    /** Onboarding step 5: a field note is shut until its system is met, then written once. */
    @GameTest(template = "floor", batch = "prompts")
    public static void fieldNotesArriveWhenMet(GameTestHelper helper) {
        ServerPlayer p = hatched(helper);
        helper.assertFalse(Journals.snapshot(p).lessonsDone().contains("stealth"), "Stealth not met yet");
        Prompts.meet(p, "stealth");
        helper.assertTrue(Prompts.met(p, "stealth") && Journals.snapshot(p).lessonsDone().contains("stealth"), "Stealth page written");
        Prompts.meet(p, "nest");
        helper.assertFalse(Journals.get(p).hasLearned("page:nest"), "Ordinary pages need no meeting");
        Prompts.hitByBigMove(p, "lunge");
        helper.assertTrue(Prompts.met(p, "fighting"), "A big creature's hit writes the Fighting page");
        helper.succeed();
    }
}
