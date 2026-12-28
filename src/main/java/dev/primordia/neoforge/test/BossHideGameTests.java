package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.BossWeakness;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A giant's or apex's hide and its weak moments ({@code BossWeakness}), on the slab the stuck boss tests use. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossHideGameTests {
    private BossHideGameTests() {}

    private static final float HIT = 20;

    /** One with nothing but its hide between a hit and its health, facing south. */
    private static CreatureEntity bare(CreatureEntity c) {
        for (var a : java.util.List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
            c.getAttribute(a).removeModifiers();
            c.getAttribute(a).setBaseValue(0);
        }
        c.setYRot(0);
        c.yBodyRot = 0;
        c.setNoAi(true);
        return c;
    }

    private static CreatureEntity apex(BossStuckGameTests.Arena a, ResourceLocation design) {
        CreatureEntity c = BossBrainGameTests.boss(a, Rank.APEX);
        c.setGenome(ApexDesigns.load(a.level(), design));
        c.setRank(Rank.APEX);
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        return bare(c);
    }

    /** The share of a hit from {@code by} that gets through. */
    private static double share(CreatureEntity boss, LivingEntity by) {
        double took = BossBrainGameTests.hit(boss, by, HIT) / HIT;
        boss.setHealth(boss.getMaxHealth());
        return took;
    }

    private static double shotShare(CreatureEntity boss, LivingEntity by) {
        float before = boss.getHealth();
        boss.invulnerableTime = 0;
        Arrow arrow = new Arrow(EntityType.ARROW, boss.level());
        arrow.setOwner(by);
        arrow.setPos(by.position());
        boss.hurt(boss.damageSources().arrow(arrow, by), HIT);
        double took = (before - boss.getHealth()) / HIT;
        boss.setHealth(boss.getMaxHealth());
        return took;
    }

    private static void is(GameTestHelper helper, String what, double want, double got) {
        helper.assertTrue(Math.abs(want - got) < 0.01, what + ": " + got + ", not " + want);
    }

    @GameTest(template = "floor", batch = "hideGiant")
    public static void aGiantIsArmouredUntilItIsSpent(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity giant = bare(BossBrainGameTests.boss(a, Rank.GIANT));
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity front = BossBrainGameTests.ally(a, p, 0, 4), rear = BossBrainGameTests.ally(a, p, 0, -4);
        is(helper, "A bite in front", 0.3, share(giant, front));
        is(helper, "and behind", 0.3, share(giant, rear));
        helper.assertTrue(giant.staggerFill() == 0, "Its armour fills no stagger bar");
        is(helper, "A shot", 0, shotShare(giant, rear));
        giant.invulnerableTime = 0;
        helper.assertFalse(giant.hurt(new BossWeakness.Ranged(giant.damageSources().playerAttack(p)), HIT), "A ship's weapon bounces off too");
        giant.strikeForTest(Kind.STOMP);
        giant.strikeDoneForTest();
        is(helper, "A bite while it is spent", 1.5, share(giant, front));
        double bite = giant.staggerFill();
        giant.clearStaggerForTest();
        is(helper, "An arrow while it is spent gets nothing from the opening", 0.5, shotShare(giant, front));
        helper.assertTrue(giant.staggerFill() == 0, "Nor does it stagger: " + giant.staggerFill());
        float before = giant.getHealth();
        giant.invulnerableTime = 0;
        giant.hurt(new BossWeakness.Ranged(giant.damageSources().playerAttack(p)), HIT);
        is(helper, "A ship's weapon while it is spent", 1.5, (before - giant.getHealth()) / HIT);
        helper.assertTrue(bite > 0 && Math.abs(giant.staggerFill() - bite / 2) < 0.001, "It staggers half as fast as a bite: " + giant.staggerFill() + " to " + bite);
        a.done(giant, front, rear);
    }

    @GameTest(template = "floor", batch = "hideAlpha")
    public static void anAlphaKeepsTheOrdinaryHide(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity alpha = bare(BossBrainGameTests.boss(a, Rank.ALPHA, "primordia:body_plates"));
        CreatureEntity front = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 4);
        is(helper, "A bite on its plates", 0.7, share(alpha, front));
        is(helper, "A shot at them", 0.7, shotShare(alpha, front));
        helper.assertTrue(alpha.shotShare(Shot.SPIT, front.position()) == 1, "All of a spit");
        a.done(alpha, front);
    }

    @GameTest(template = "floor", batch = "hideDesigns")
    public static void eachApexHasItsOwnHide(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity front = BossBrainGameTests.ally(a, p, 0, 5), side = BossBrainGameTests.ally(a, p, 5, 0), rear = BossBrainGameTests.ally(a, p, 0, -5);

        CreatureEntity ravager = apex(a, ApexDesigns.BADLANDS);
        is(helper, "Ravager in front", 0.3, share(ravager, front));
        is(helper, "Ravager behind", 0.3, share(ravager, rear));
        is(helper, "Ravager's flank", 1, share(ravager, side));
        is(helper, "A shot at its flank", 0.5, shotShare(ravager, side));
        ravager.discard();

        CreatureEntity colossus = apex(a, ApexDesigns.SNOWY);
        is(helper, "A shot at the Colossus's fur", 0.25, shotShare(colossus, side));
        is(helper, "Colossus behind", 1, share(colossus, rear));
        colossus.tellForTest(Kind.STOMP);
        is(helper, "Colossus behind as it rears up", 1.25, share(colossus, rear));
        colossus.discard();

        CreatureEntity ribwalker = apex(a, ApexDesigns.SOUL_SAND);
        is(helper, "Ribwalker's back, spikes or not", 1.25, share(ribwalker, rear));
        is(helper, "A shot at its flank", 0.5, shotShare(ribwalker, side));
        ribwalker.glideTo(front.position());
        helper.assertTrue(ribwalker.isGliding(), "Setup: it glides");
        is(helper, "A shot while it glides", 1, shotShare(ribwalker, side));
        helper.assertTrue(!ribwalker.isGliding() && ribwalker.combatPhase() == Phase.STUNNED, "It falls out of the air, staggered");
        a.done(ribwalker, front, side, rear);
    }

    @GameTest(template = "floor", batch = "hideSpit", timeoutTicks = 100)
    public static void aSpitBouncesOffArmourWithItsPoison(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity giant = bare(BossBrainGameTests.boss(a, Rank.GIANT));
        CreatureEntity spitter = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 7);
        SpitGlob.launchAt(spitter, giant, Shot.SPIT, 10);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(giant.getHealth() == giant.getMaxHealth() && !giant.hasEffect(MobEffects.POISON), "It bounces off");
            giant.strikeForTest(Kind.STOMP);
            giant.strikeDoneForTest();
            SpitGlob.launchAt(spitter, giant, Shot.SPIT, 10);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(giant.getHealth() < giant.getMaxHealth() && giant.hasEffect(MobEffects.POISON), "It lands while the giant is spent");
            a.done(giant, spitter);
        });
    }

    @GameTest(template = "floor", batch = "hideRest", timeoutTicks = 100)
    public static void aGiantRestsAfterAStomp(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity giant = BossBrainGameTests.boss(a, Rank.GIANT);
        giant.strikeForTest(Kind.STOMP);
        giant.strikeDoneForTest();
        helper.runAfterDelay(35, () -> helper.assertTrue(giant.isOpen(), "Its head is still down"));
        helper.runAfterDelay(45, () -> {
            helper.assertFalse(giant.isOpen(), "It is up again");
            a.done(giant);
        });
    }

    @GameTest(template = "floor", batch = "hideOwes", timeoutTicks = 400)
    public static void aBossOwesAnOpeningAfterTwelveSeconds(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        // Left alone it would swipe first: claws come before the stomp every giant has.
        CreatureEntity giant = BossBrainGameTests.boss(a, Rank.GIANT, "primordia:arm_claw");
        var claws = giant.genome().orElseThrow();
        giant.setGenome(claws.withParts(claws.parts().stream().filter(part -> part.partId().equals("primordia:arm_claw")).toList()));
        giant.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0); // a new body can walk again
        giant.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        giant.setHealth(1000);
        helper.assertTrue(giant.fight().moves().equals(java.util.List.of(Kind.SNAP, Kind.DOUBLE_SWIPE)), "Setup: only light moves of its own, not " + giant.fight().moves());
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 20), 0, 12);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 == 1 && t < 260) BossBrainGameTests.hit(giant, foe, 20);
            if (t % 40 == 10 && t < 240) { // a light move over and over: its short rests are no opening
                giant.strikeForTest(Kind.SNAP);
                giant.strikeDoneForTest();
                helper.assertTrue(giant.isOpen(), "Setup: it rests a little");
            }
            if (t == 260) foe.moveTo(giant.getX(), giant.getY(), giant.getZ() + 2.5);
            if (t < 260) helper.assertTrue(giant.brain().lastMove() == null, "Setup: it can reach nobody, but made a " + giant.brain().lastMove());
            else if (giant.brain().lastMove() != null) { // its first move decides it
                helper.assertTrue(giant.brain().lastMove() == Kind.STOMP, "It swiped instead: " + giant.brain().lastMove());
                a.done(giant, foe);
            }
        });
    }
}
