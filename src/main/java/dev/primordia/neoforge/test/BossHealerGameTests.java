package dev.primordia.neoforge.test;

import dev.primordia.core.companion.HealerRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.BossThreat;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Shaken;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Bosses and those who heal ({@code HealerMark}) or never lower their guard ({@code BossBrain}). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossHealerGameTests {
    private BossHealerGameTests() {}

    private static void heal(CreatureEntity healer, CreatureEntity patient) {
        patient.setHealth(500);
        BossThreat.healed(healer, patient, 1);
    }

    @GameTest(template = "floor", batch = "healerMark", timeoutTicks = 300)
    public static void aBossComesForWhoeverHealsInItsSight(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX);
        var p = a.player(0, 0, 20);
        CreatureEntity fighter = BossBrainGameTests.ally(a, p, 0, 3), healer = BossBrainGameTests.ally(a, p, 7, 0);
        BossBrainGameTests.hit(boss, fighter, 200);
        heal(healer, fighter);
        helper.assertTrue(boss.healerMark().marked() == null, "Once is no mark");
        long[] marked = {-1}, struck = {-1};
        helper.runAfterDelay(HealerRules.SAME_HEAL_TICKS + 5, () -> {
            heal(healer, fighter);
            helper.assertTrue(boss.healerMark().marked() == healer, "Twice is");
        });
        helper.onEachTick(() -> {
            if (marked[0] < 0 && boss.healerMark().marked() == healer && boss.getTarget() == healer) marked[0] = helper.getTick();
            if (marked[0] >= 0 && struck[0] < 0 && boss.brain().lastWhy() == dev.primordia.core.companion.BossMoves.Why.HEALER) {
                struck[0] = helper.getTick();
                helper.assertTrue(struck[0] - marked[0] >= HealerRules.WARNING_TICKS - 2, "It warned for only " + (struck[0] - marked[0]) + " ticks");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(struck[0] >= 0, "It never came for the healer");
            helper.assertTrue(Shaken.is(healer), "Not caught by its " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertFalse(Shaken.is(fighter), "Only the healer is shaken");
            healer.setHealth(500);
            healer.heal(50);
            helper.assertTrue(healer.getHealth() == 500, "Shaken, it can't be healed");
            healer.removeEffect(Shaken.EFFECT);
            healer.heal(50);
            helper.assertTrue(healer.getHealth() == 550, "Afterwards it can");
            a.done(boss, fighter, healer);
        });
    }

    @GameTest(template = "floor", batch = "healerTaunt", timeoutTicks = 200)
    public static void aTauntSavesAHealer(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.APEX);
        var p = a.player(0, 0, 20);
        CreatureEntity guard = BossBrainGameTests.ally(a, p, 0, 3), healer = BossBrainGameTests.ally(a, p, 7, 0);
        BossBrainGameTests.hit(boss, guard, 50);
        heal(healer, guard);
        boolean[] taunted = {false};
        helper.runAfterDelay(HealerRules.SAME_HEAL_TICKS + 5, () -> heal(healer, guard));
        helper.onEachTick(() -> {
            if (!taunted[0] && boss.getTarget() == healer) {
                guard.drawAttention(boss, 80);
                taunted[0] = true;
            }
            helper.assertFalse(Shaken.is(healer), "It got the healer all the same");
        });
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(taunted[0], "Setup: it turned to the healer");
            helper.assertTrue(boss.brain().lastWhy() != dev.primordia.core.companion.BossMoves.Why.HEALER, "It came for the healer");
            a.done(boss, guard, healer);
        });
    }

    @GameTest(template = "floor", batch = "healerSplash")
    public static void theShakenHealNobody(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        var p = a.player(0, 0, 5);
        CreatureEntity by = BossBrainGameTests.boss(a, Rank.APEX);
        helper.assertFalse(Shaken.stops(p), "Setup: well");
        p.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Shaken.shake(p, by);
        helper.assertFalse(p.isUsingItem(), "The meal is dropped");
        helper.assertTrue(Shaken.stops(p), "It can help nobody");
        p.setHealth(5);
        p.addEffect(new MobEffectInstance(MobEffects.HEAL, 1));
        helper.assertTrue(p.getHealth() == 5, "Nor itself");
        a.done(by);
    }

    @GameTest(template = "floor", batch = "healerTurtle", timeoutTicks = 200)
    public static void aBossBreaksAGuardThatNeverDrops(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.ALPHA);
        CreatureEntity turtle = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 1.7);
        BossBrainGameTests.hit(boss, turtle, 20);
        boss.brain().braced(turtle);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(boss.brain().lastMove() != Kind.BREAK_CRUNCH, "Once is nothing to it");
            boss.brain().braced(turtle);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.brain().lastMove() == Kind.BREAK_CRUNCH, "It has the jaws for a crunch, and made a " + boss.brain().lastMove());
            a.done(boss, turtle);
        });
    }
}
