package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.PackPlays.Command;
import dev.primordia.core.companion.StaggerRules;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackPlan;
import dev.primordia.neoforge.network.WhistleOrderPayload;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.primordia.neoforge.test.PackFightGameTests.companion;
import static dev.primordia.neoforge.test.PackFightGameTests.owner;
import static dev.primordia.neoforge.test.PackFightGameTests.wild;

/** What a pack does together against a boss, and the owner's fight commands. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PackPlanGameTests {
    private PackPlanGameTests() {}

    /** A rooted alpha that lasts. */
    private static CreatureEntity boss(GameTestHelper helper, double x, double z) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity boss = wild(helper, x, z, null);
        boss.setRank(Rank.ALPHA);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        boss.setHealth(1000);
        return boss;
    }

    /** Mock players don't tick, so the plan is looked at here, every half second. */
    private static void plan(GameTestHelper helper, ServerPlayer p, Runnable each) {
        helper.onEachTick(() -> {
            each.run();
            if (helper.getTick() % 10 == 0) PackPlan.tick(p);
        });
    }

    private static void fill(CreatureEntity boss, double share) {
        boss.clearStaggerForTest();
        boss.addStagger(StaggerRules.capacity(boss.getMaxHealth()) * share);
    }

    @GameTest(template = "floor", batch = "packplan", timeoutTicks = 200)
    public static void standGuardWaitsForTheBossToTurnOnAWeakOwner(GameTestHelper helper) {
        CreatureEntity boss = boss(helper, 3.5, 1.5);
        ServerPlayer p = owner(helper, 3.5, 6);
        CreatureEntity c = companion(helper, p, 3.5, 3.5, "body_shell");
        boss.setTarget(p);
        PackPlan.tick(p);
        plan(helper, p, () -> {
            if (c.getTarget() != boss) c.setTarget(boss);
            if (helper.getTick() == 60) {
                helper.assertTrue(c.signatureReady(), "It should save Stand guard while its owner is well");
                boss.setTarget(p);
                p.setHealth(p.getMaxHealth() * 0.3f);
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(helper.getTick() > 60 && boss.getTarget() == c, "It should draw the boss off"));
    }

    @GameTest(template = "floor", batch = "packplan", timeoutTicks = 200)
    public static void roarsWaitUntilTheyTipTheStagger(GameTestHelper helper) {
        CreatureEntity boss = boss(helper, 3.5, 1.5);
        ServerPlayer p = owner(helper, 3.5, 6);
        CreatureEntity a = companion(helper, p, 2, 4, "torso_ruff"), b = companion(helper, p, 5, 4, "torso_ruff");
        helper.assertTrue(a.signature().kind == Kind.ROAR, "Setup: it should roar, not " + a.signature());
        a.setNoAi(true); // only their signatures, no bites
        b.setNoAi(true);
        plan(helper, p, () -> {
            for (CreatureEntity c : new CreatureEntity[] {a, b}) if (c.getTarget() != boss) c.setTarget(boss);
            if (helper.getTick() < 60) fill(boss, 0.65);
            if (helper.getTick() == 59) helper.assertTrue(a.signatureReady() && b.signatureReady(), "Two roars can't fill the rest of 65%: they should wait");
            if (helper.getTick() == 60) fill(boss, 0.75);
        });
        helper.succeedWhen(() -> helper.assertTrue(helper.getTick() > 60 && boss.combatPhase() == Phase.STUNNED, "Two roars should tip 75%, not leave it at " + boss.staggerFill()));
    }

    @GameTest(template = "floor", batch = "packplan", timeoutTicks = 200)
    public static void aRunnerNipsTheBossOffAFallenPackmate(GameTestHelper helper) {
        CreatureEntity boss = boss(helper, 3.5, 1.5);
        ServerPlayer p = owner(helper, 0.5, 6.5);
        CreatureEntity runner = companion(helper, p, 5.5, 5.5), friend = companion(helper, p, 1.5, 3);
        runner.packFight().placeForTest(Place.CIRCLE);
        boss.setTarget(friend);
        boolean[] nipped = {false};
        plan(helper, p, () -> {
            if (runner.getTarget() != boss) runner.setTarget(boss);
            nipped[0] |= runner.combatKind() == Kind.NIP && runner.combatPhase() == Phase.TELL;
            if (helper.getTick() == 40) {
                helper.assertFalse(nipped[0], "Nobody has fallen yet");
                friend.hurt(helper.getLevel().damageSources().generic(), 10000);
                helper.assertTrue(friend.isDowned(), "Setup: it should be down");
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(nipped[0] && boss.getTarget() == runner, "The runner should draw the boss off"));
    }

    @GameTest(template = "floor", batch = "packplan", timeoutTicks = 300)
    public static void fightCommandsNeedAFightButNoWhistle(GameTestHelper helper) {
        CreatureEntity boss = boss(helper, 3.5, 1);
        ServerPlayer p = owner(helper, 3.5, 6.3);
        p.setXRot(-90); // at the sky
        CreatureEntity c = companion(helper, p, 3.5, 2.6, "body_shell");
        PackPlan.tick(p);
        WhistleOrderPayload.give(p, OrderWheel.Entry.ALL_IN);
        helper.assertTrue(PackPlan.command(p) == Command.NONE, "No fight, no command");
        c.setTarget(boss);
        PackPlan.tick(p);
        WhistleOrderPayload.give(p, OrderWheel.Entry.FALL_BACK);
        helper.assertTrue(PackPlan.command(p) == Command.FALL_BACK, "A fight is enough, without a whistle");
        int[] step = {0};
        plan(helper, p, () -> {
            switch (step[0]) {
                case 0 -> {
                    if (helper.getTick() < 5 || c.distanceTo(p) > 3.2) return;
                    helper.assertTrue(c.getTarget() == null, "Called back, it should leave the boss be");
                    p.setLastHurtMob(boss);
                    WhistleOrderPayload.give(p, OrderWheel.Entry.FOCUS);
                    helper.assertTrue(PackPlan.command(p) == Command.FOCUS && c.getTarget() == boss, "Focus should send it at what its owner last hit");
                    WhistleOrderPayload.give(p, OrderWheel.Entry.ALL_IN);
                    step[0]++;
                }
                case 1 -> {
                    if (c.signatureReady()) return;
                    boss.discard();
                    c.setTarget(null);
                    p.setLastHurtMob(null);
                    step[0]++;
                }
                default -> { if (PackPlan.command(p) == Command.NONE) helper.succeed(); }
            }
        });
    }
}
