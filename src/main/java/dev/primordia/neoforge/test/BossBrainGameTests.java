package dev.primordia.neoforge.test;

import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.MoveRules.Weight;
import dev.primordia.core.companion.PackHeart;
import dev.primordia.core.companion.ThreatRules;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.social.Social;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Who a boss goes for ({@code BossThreat}) and which move it makes ({@code BossBrain}), on the slab the stuck boss tests use. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BossBrainGameTests {
    private BossBrainGameTests() {}

    /** A boss that stands where it is put (it turns and fights, but can't walk), with these parts on a plain body and health to spare. */
    static CreatureEntity boss(BossStuckGameTests.Arena a, Rank rank, String... parts) {
        CreatureEntity c = Primordia.CREATURE.get().create(a.level());
        var g = Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID());
        var all = new ArrayList<>(g.parts());
        for (String p : parts) all.add(new PartPlacement(p, 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
        c.setGenome(g.withParts(all));
        c.setRank(rank);
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        c.moveTo(Vec3.atBottomCenterOf(a.mid()));
        a.level().addFreshEntity(c);
        return c;
    }

    /** A pack creature that stands still and lasts. */
    static CreatureEntity ally(BossStuckGameTests.Arena a, ServerPlayer owner, double x, double z) {
        CreatureEntity c = a.prey(owner);
        c.setInvulnerable(false);
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.moveTo(a.mid().getX() + 0.5 + x, a.mid().getY(), a.mid().getZ() + 0.5 + z);
        return c;
    }

    private static ServerPlayer fighter(BossStuckGameTests.Arena a, int x, int z) {
        ServerPlayer p = a.player(x, 0, z);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        p.setHealth(1000);
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return p;
    }

    /** {@code by} takes {@code amount} or so off it; what it really took. */
    static double hit(CreatureEntity boss, LivingEntity by, float amount) {
        float before = boss.getHealth();
        boss.invulnerableTime = 0;
        var from = boss.damageSources();
        boss.hurt(by instanceof ServerPlayer p ? from.playerAttack(p) : from.mobAttack(by), amount);
        return before - boss.getHealth();
    }

    static void shoot(CreatureEntity boss, LivingEntity by) {
        boss.invulnerableTime = 0;
        Arrow arrow = new Arrow(EntityType.ARROW, boss.level());
        arrow.setOwner(by);
        arrow.setPos(by.position());
        boss.hurt(boss.damageSources().arrow(arrow, by), 3);
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 0.05; }

    /** An apex takes a pack's blows in full only while their owner has harmed it a moment ago. */
    @GameTest(template = "floor", batch = "brainHeart", timeoutTicks = 400)
    public static void aPackLosesHeartWhileItsOwnerHangsBack(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity apex = boss(a, Rank.APEX);
        ServerPlayer p = fighter(a, 0, 20);
        CreatureEntity pet = ally(a, p, 1, 1.8);
        helper.assertTrue(hit(apex, pet, 20) > 0 && apex.heart().inHeart(p.getUUID()), "A fight begins in good heart");
        helper.runAfterDelay(PackHeart.LASTS_TICKS + 5, () -> {
            helper.assertTrue(hit(apex, pet, 20) > 0 && !apex.heart().inHeart(p.getUUID()), "With its owner idle the pack has lost heart");
            helper.assertTrue(hit(apex, p, 5) > 0 && apex.heart().inHeart(p.getUUID()), "The owner strikes, and it is itself again");
            // Blows in one tick, so it stands the same way for each.
            double full = hit(apex, pet, 20);
            apex.heart().forTestsIdle(p.getUUID(), PackHeart.LASTS_TICKS + 1);
            double faint = hit(apex, pet, 20);
            helper.assertTrue(full > 0 && Math.abs(faint - full * PackHeart.FAINT) < 0.1, "Faint of heart it does much less: " + faint + " for " + full);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "brainThreat", timeoutTicks = 300)
    public static void bossGoesForWhoeverHurtsItMost(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.GIANT);
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity one = ally(a, p, 1, 1.8), two = ally(a, p, -1, 1.8);
        double took = hit(boss, one, 20);
        helper.assertTrue(took > 0 && near(boss.threat().scoreOf(one), took), "A point for each health: " + boss.threat().scoreOf(one) + " for " + took);
        helper.assertTrue(near(boss.threat().scoreOf(p), took / 4), "A quarter of it to the owner: " + boss.threat().scoreOf(p));
        boolean[] second = {false}, moved = {false}, struck = {false};
        helper.onEachTick(() -> {
            if (boss.getTarget() == two && !struck[0]) helper.fail("Turned with nothing to turn for");
            if (boss.getTarget() == one && !second[0]) {
                // A little more than the first, but not enough to turn it.
                hit(boss, two, 22);
                second[0] = true;
            } else if (second[0] && !struck[0] && boss.isWindingUp()) {
                hit(boss, two, 40);
                struck[0] = true;
            } else if (struck[0] && boss.combatPhase() != Phase.NONE && !moved[0]) {
                helper.assertTrue(boss.getTarget() == one, "It turned in the middle of a move");
            } else if (struck[0] && boss.getTarget() == two) moved[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(second[0], "It never went for the first");
            helper.assertTrue(moved[0], "It never turned on the one who hurt it more");
            a.done(boss, one, two);
        });
    }

    @GameTest(template = "floor", batch = "brainHelp", timeoutTicks = 100)
    public static void mealsHealingAndRescuesDrawABoss(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.GIANT);
        ServerPlayer p = fighter(a, 5, 5), mate = fighter(a, -5, 5);
        mate.setHealth(500);
        ItemStack bread = new ItemStack(Items.BREAD);
        p.setItemInHand(InteractionHand.MAIN_HAND, bread);
        p.startUsingItem(InteractionHand.MAIN_HAND);
        helper.assertTrue(boss.threat().scoreOf(p) == 0, "Eating before a fight is nothing to it");
        p.stopUsingItem();
        double took = hit(boss, p, 5);
        hit(boss, mate, 5);
        double max = boss.getMaxHealth();
        p.startUsingItem(InteractionHand.MAIN_HAND);
        helper.assertTrue(near(boss.threat().scoreOf(p), took + max * ThreatRules.MEAL_SHARE), "A meal in its sight: " + boss.threat().scoreOf(p));
        p.stopUsingItem();
        p.startUsingItem(InteractionHand.MAIN_HAND);
        helper.assertTrue(near(boss.threat().scoreOf(p), took + max * ThreatRules.MEAL_SHARE), "A second bite so soon isn't another");
        double was = boss.threat().scoreOf(p);
        mate.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0), p);
        helper.assertTrue(near(boss.threat().scoreOf(p), was + 2 * ThreatRules.PER_HEALED), "Two health for a friend: " + (boss.threat().scoreOf(p) - was));
        was = boss.threat().scoreOf(p);
        Forms.knockDownForTest(mate);
        Forms.revive(mate, p);
        helper.assertTrue(near(boss.threat().scoreOf(p), was + max * ThreatRules.REVIVE_SHARE), "Getting a friend up: " + (boss.threat().scoreOf(p) - was));
        // Slow wears off it twice as fast.
        boss.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
        helper.assertTrue(boss.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 50, "Slow lasts half as long");
        a.done(boss);
    }

    @GameTest(template = "floor", batch = "brainTaunt", timeoutTicks = 200)
    public static void tauntsHoldABossAndTheDownedAreLeftAlone(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.GIANT);
        ServerPlayer p = fighter(a, 0, 4);
        CreatureEntity guard = ally(a, p, 3, 2);
        hit(boss, p, 60);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(boss.getTarget() == p, "It goes for the player");
            guard.drawAttention(boss, 40);
        });
        helper.runAfterDelay(35, () -> helper.assertTrue(boss.getTarget() == guard, "The taunt holds it"));
        helper.runAfterDelay(110, () -> {
            helper.assertTrue(boss.getTarget() == p, "And then it goes back");
            hit(boss, guard, 5);
            Forms.knockDownForTest(p);
        });
        helper.runAfterDelay(170, () -> {
            helper.assertTrue(boss.getTarget() == guard, "Someone downed is let go for one who stands");
            a.done(boss, guard);
        });
    }

    @GameTest(template = "floor", batch = "brainShare", timeoutTicks = 900)
    public static void twoPlayersShareTheHeavyMoves(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.GIANT, "primordia:leg_stout", "primordia:mouth_tusks", "primordia:mouth_crusher");
        ServerPlayer p = fighter(a, 1, 2), mate = fighter(a, -1, 2);
        List<LivingEntity> heavies = new ArrayList<>();
        boolean[] up = {false};
        helper.onEachTick(() -> {
            if (helper.getTick() % 40 == 1) {
                hit(boss, p, 10);
                hit(boss, mate, 7);
            }
            boss.clearStaggerForTest();
            boolean tell = boss.isWindingUp();
            if (tell && !up[0]) {
                if (boss.combatKind().weight == Weight.LIGHT) heavies.clear();
                else heavies.add(boss.attackingTarget());
                int n = heavies.size();
                helper.assertFalse(n >= 3 && heavies.get(n - 1) == heavies.get(n - 2) && heavies.get(n - 2) == heavies.get(n - 3), "Three heavy moves in a row at one player");
            }
            up[0] = tell;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(heavies.contains(p) && heavies.contains(mate), "Both have had heavy moves in one run: " + heavies.size());
            a.done(boss);
        });
    }

    @GameTest(template = "floor", batch = "brainShooter", timeoutTicks = 300)
    public static void aBossAnswersAShooterThenReturns(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.APEX); // shots bounce off a giant, and it pays them no mind
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity tank = ally(a, p, 0, -2), archer = ally(a, p, 14, 0);
        hit(boss, tank, 90);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.25); // it has to walk back
        float full = archer.getHealth();
        boolean[] answered = {false};
        helper.runAfterDelay(5, () -> {
            shoot(boss, archer);
            shoot(boss, archer); // the same volley
        });
        helper.runAfterDelay(15, () -> shoot(boss, archer));
        helper.onEachTick(() -> {
            if (boss.brain().lastWhy() != BossMoves.Why.SHOOTER || !boss.isWindingUp()) return;
            answered[0] = true;
            helper.assertTrue(boss.combatKind() == Kind.CHARGE && boss.attackingTarget() == archer && boss.getTarget() == tank, "It charges the shooter and keeps its target");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(answered[0], "Two shots went unanswered");
            helper.assertTrue(archer.getHealth() < full, "The charge never got there: " + a.where(boss));
            helper.assertTrue(boss.brain().lastWhy() == BossMoves.Why.TARGET && boss.getTarget() == tank, "Back to its target");
            a.done(boss, tank, archer);
        });
    }

    @GameTest(template = "floor", batch = "brainCrowd", timeoutTicks = 500)
    public static void aBossStompsACrowdAndNeverRepeatsItself(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.APEX, "primordia:leg_stout", "primordia:mouth_crusher");
        ServerPlayer p = a.player(0, 0, 20);
        CreatureEntity one = ally(a, p, 0, 2), two = ally(a, p, 2, 0), three = ally(a, p, -2, 0);
        hit(boss, one, 40);
        hit(boss, two, 5);
        hit(boss, three, 5);
        List<Kind> made = new ArrayList<>();
        boolean[] up = {false}, crowd = {false};
        helper.onEachTick(() -> {
            boolean tell = boss.isWindingUp();
            if (tell && !up[0]) {
                Kind k = boss.combatKind();
                helper.assertFalse(k != Kind.SNAP && !made.isEmpty() && made.get(made.size() - 1) == k, "The same move twice running: " + k);
                made.add(k);
                crowd[0] |= k == Kind.STOMP && boss.brain().lastWhy() == BossMoves.Why.CROWD;
            }
            up[0] = tell;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(crowd[0], "Three round it and no stomp: " + made);
            helper.assertTrue(made.size() >= 6 && made.contains(Kind.CRUNCH), "It mixes its moves: " + made);
            a.done(boss, one, two, three);
        });
    }

    @GameTest(template = "floor", batch = "brainFriend", timeoutTicks = 200)
    public static void aFriendWalksUpToAnApexUnharmed(GameTestHelper helper) {
        var a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity apex = boss(a, Rank.APEX);
        ServerPlayer p = fighter(a, 0, 4);
        Social.changeReputation(p, apex, 1000);
        helper.assertTrue(Social.band(p, apex) == Reputation.Band.ALLIED || Social.band(p, apex) == Reputation.Band.FRIENDLY, "Setup: a friend of its kind");
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(apex.getTarget() == null && !apex.threat().leads() && p.getHealth() == p.getMaxHealth(), "A friend is left alone");
            hit(apex, p, 5);
        });
        helper.runAfterDelay(135, () -> {
            helper.assertTrue(apex.threat().leads() && apex.getTarget() == p, "Until they strike it");
            a.done(apex);
        });
    }

    /** An apex roars once as a fight starts and gives its own warning before each blow; nothing of it sounds like some other animal. */
    @GameTest(template = "floor", batch = "boss_voice", timeoutTicks = 600)
    public static void anApexFightsInItsOwnVoice(GameTestHelper helper) {
        BossStuckGameTests.Arena a = BossStuckGameTests.Arena.make(helper);
        CreatureEntity boss = boss(a, Rank.APEX);
        boss.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(a.level(), dev.primordia.neoforge.progress.ApexDesigns.JUNGLE));
        ServerPlayer p = fighter(a, 0, 4);
        List<String> heard = new ArrayList<>();
        java.util.function.Consumer<net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition> ear = e -> {
            if (e.getSound() == null || e.getLevel() != boss.level() || e.getPosition().distanceToSqr(boss.position()) > 1) return;
            String id = e.getSound().unwrapKey().map(k -> k.location().toString()).orElse("");
            if (id.startsWith("primordia:apex.") || id.startsWith("primordia:creature.")) heard.add(id);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition.class, ear);
        hit(boss, p, 5);
        int[] tells = {0};
        boolean[] winding = {false};
        helper.onEachTick(() -> {
            if (boss.isWindingUp() && !winding[0]) tells[0]++;
            winding[0] = boss.isWindingUp();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(tells[0] >= 3, "It has wound up " + tells[0] + " times");
            String all = String.join(", ", heard);
            helper.assertTrue(heard.stream().filter("primordia:apex.stalker.roar"::equals).count() == 1, "One roar as it starts: " + all);
            int roar = heard.indexOf("primordia:apex.stalker.roar");
            List<String> warnings = heard.stream().filter(s -> s.endsWith(".light") || s.endsWith(".heavy")).toList();
            helper.assertTrue(warnings.size() == tells[0] && heard.indexOf(warnings.get(0)) > roar, "A warning for each of " + tells[0] + ": " + all);
            helper.assertTrue(heard.stream().allMatch(s -> s.startsWith("primordia:apex.stalker.") || s.startsWith("primordia:creature.bite")), "Its own voice: " + all);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(ear);
            a.done(boss);
        });
    }
}
