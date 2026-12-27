package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Bosses and fighters they have no way to ({@code ClosedHide}, the quake), being led off ({@code AlphaLeash}) and the world's harm. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossReachGameTests {
    private BossReachGameTests() {}

    private static final float HIT = 10;

    /** A pack creature that hangs in the air this high. */
    private static CreatureEntity flier(BossStuckGameTests.Arena a, ServerPlayer owner, double x, double y, double z) {
        CreatureEntity c = BossBrainGameTests.ally(a, owner, x, z);
        c.setNoGravity(true);
        c.setPos(c.getX(), a.mid().getY() + y, c.getZ());
        return c;
    }

    @GameTest(template = "floor", batch = "reachHide", timeoutTicks = 300)
    public static void aBossCantBeHurtByWhoeverItCantReach(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.ALPHA);
        ServerPlayer p = a.player(0, 0, 20);
        a.fill(10, 0, 0, 10, 7, 0, Blocks.STONE);
        CreatureEntity perched = BossBrainGameTests.ally(a, p, 10, 0), near = BossBrainGameTests.ally(a, p, 0, 5);
        perched.setPos(perched.getX(), a.mid().getY() + 8, perched.getZ());
        perched.setOnGround(true); // it has no AI, so it never lands by itself
        CreatureEntity low = flier(a, p, -4, 9, 0), high = flier(a, p, -4, 20, 0);
        CreatureEntity[] all = {perched, near, low, high};
        for (var c : all) helper.assertTrue(BossBrainGameTests.hit(boss, c, HIT) > 0, "At first every hit counts");
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(BossBrainGameTests.hit(boss, near, HIT) > 0, "One beside it still hurts it");
            helper.assertTrue(BossBrainGameTests.hit(boss, low, HIT) > 0, "So does a flier within its leap");
            helper.assertTrue(BossBrainGameTests.hit(boss, high, HIT) == 0, "One far above doesn't");
            helper.assertTrue(BossBrainGameTests.hit(boss, perched, HIT) == 0, "Nor does one on a pillar");
            helper.assertFalse(boss.addEffect(new MobEffectInstance(MobEffects.POISON, 100), perched), "Nor its poison");
            helper.assertTrue(boss.hurt(boss.damageSources().genericKill(), 1), "A command still does");
            perched.moveTo(near.position());
        });
        helper.runAfterDelay(200, () -> {
            helper.assertTrue(BossBrainGameTests.hit(boss, perched, HIT) > 0, "Down from its pillar it hurts it again");
            a.done(boss, perched, near, low, high);
        });
    }

    /** Out of its reach but with open ground between them, however long it lasts. */
    @GameTest(template = "floor", batch = "reachKite", timeoutTicks = 400)
    public static void someoneRunningAheadOfABossStillHurtsIt(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = a.boss(Rank.ALPHA, 6, 0, 0);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        boss.setHealth(1000);
        boss.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // the blows would drive it off as fast as it comes
        CreatureEntity runner = BossBrainGameTests.ally(a, a.player(0, 0, 20), 16, 0);
        double[] angle = {0};
        helper.onEachTick(() -> {
            // Round the slab, always 10 blocks ahead of it.
            while (runner.distanceTo(boss) < 10) {
                angle[0] += 0.02;
                runner.moveTo(a.mid().getX() + 0.5 + 16 * Math.cos(angle[0]), a.mid().getY(), a.mid().getZ() + 0.5 + 16 * Math.sin(angle[0]));
            }
            runner.setOnGround(true);
            if (helper.getTick() % 20 == 5) helper.assertTrue(BossBrainGameTests.hit(boss, runner, HIT) > 0, "Shut out after " + helper.getTick() + " ticks, " + a.where(boss));
        });
        helper.runAfterDelay(310, () -> {
            helper.assertTrue(angle[0] > 1, "Setup: it gives chase, " + a.where(boss));
            a.done(boss, runner);
        });
    }

    /** All its attackers out of reach: the fight is over, and it recovers under their shots. */
    @GameTest(template = "floor", batch = "reachRecover", timeoutTicks = 700)
    public static void aBossRecoversFromAnAttackerItCantReach(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.ALPHA);
        CreatureEntity high = flier(a, a.player(0, 0, 20), 0, 20, 0);
        boss.setHealth(500);
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 == 0) BossBrainGameTests.hit(boss, high, HIT);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.getHealth() >= boss.getMaxHealth(), "Not recovered: " + boss.getHealth());
            a.done(boss, high);
        });
    }

    @GameTest(template = "floor", batch = "reachQuake", timeoutTicks = 300)
    public static void aGiantShakesItsTargetOffAColumn(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity giant = BossBrainGameTests.boss(a, Rank.GIANT);
        double off = giant.getBbWidth() / 2 + 5;
        int x = (int) Math.ceil(off);
        a.fill(x, 0, 0, x + 1, 4, 1, Blocks.STONE);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity prey = BossBrainGameTests.ally(a, p, x + 0.5, 0.5);
        prey.setPos(prey.getX(), a.mid().getY() + 5, prey.getZ());
        prey.setNoAi(false);
        prey.setOrderedToSit(true);
        prey.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        prey.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity below = BossBrainGameTests.ally(a, p, 0, x);
        boolean[] quaked = {false};
        helper.onEachTick(() -> {
            if (prey.isAlive()) giant.setTarget(prey);
            quaked[0] |= giant.brain().lastMove() == Kind.QUAKE;
            helper.assertFalse(quaked[0] && below.packFight().answers(), "One on the ground has nothing to run from");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(quaked[0], "It made a " + giant.brain().lastMove());
            helper.assertTrue(prey.getY() < a.mid().getY() + 1, "Still up there: " + a.where(prey));
            for (int y = 0; y < 5; y++) helper.assertTrue(a.level().getBlockState(a.at(x, y, 0)).is(Blocks.STONE), "The column stands");
            a.done(giant, prey, below);
        });
    }

    @GameTest(template = "floor", batch = "reachLeash", timeoutTicks = 4000)
    public static void anAlphaLedAwayGoesBackToItsHerd(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        // Ground loads in its own time: 500 ticks once went by before the alpha could walk.
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.awake(), "Waiting for the arena to load")).thenExecute(() -> ledAway(helper, a));
    }

    private static void ledAway(GameTestHelper helper, BossStuckGameTests.Arena a) {
        var nest = a.at(-20, 0, 0);
        CreatureEntity alpha = a.boss(Rank.ALPHA, 16, 0, 0);
        alpha.setHomeNest(nest);
        ServerPlayer p = a.player(18, 0, 4);
        CreatureEntity prey = a.prey(p);
        alpha.setHealth(alpha.getMaxHealth() / 2);
        helper.assertTrue(BossBrainGameTests.hit(alpha, p, 1) > 0, "Setup: a fight");
        boolean[] went = {false};
        helper.onEachTick(() -> {
            if (!alpha.leash().returning()) return;
            went[0] = true;
            helper.assertTrue(BossBrainGameTests.hit(alpha, prey, HIT) <= 0, "Nobody hurts it on its way");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(went[0] && !alpha.leash().returning(), "On its way: " + a.where(alpha));
            helper.assertTrue(Math.sqrt(alpha.blockPosition().distSqr(nest)) <= 10, "Not with its herd: " + a.where(alpha));
            helper.assertTrue(alpha.getHealth() >= alpha.getMaxHealth(), "Not recovered");
            a.done(alpha, prey);
        });
    }

    @GameTest(template = "floor", batch = "reachWorld")
    public static void theWorldDoesntKillABoss(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = BossBrainGameTests.boss(a, Rank.ALPHA), plain = BossBrainGameTests.boss(a, Rank.NORMAL);
        var by = boss.damageSources();
        for (var s : java.util.List.of(by.fall(), by.cactus(), by.sweetBerryBush(), by.drown(), by.inWall()))
            helper.assertFalse(boss.hurt(s, HIT), "It took harm from " + s.getMsgId());
        helper.assertTrue(plain.hurt(by.cactus(), HIT), "Setup: others do");
        for (var c : java.util.List.of(boss, plain)) for (var attr : java.util.List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
            c.getAttribute(attr).removeModifiers();
            c.getAttribute(attr).setBaseValue(0);
        }
        float before = boss.getHealth();
        boss.hurt(by.lava(), HIT);
        helper.assertTrue(Math.abs(before - boss.getHealth() - HIT / 4) < 0.01, "Lava did " + (before - boss.getHealth()));
        a.done(boss, plain);
    }
}
