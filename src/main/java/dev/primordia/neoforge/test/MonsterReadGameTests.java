package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.social.Display;
import dev.primordia.core.wild.MonsterSight;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.vanilla.MonsterReads;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/**
 * Minecraft's monsters reading a player's body (docs/monsters.md). Each test is a batch of its own, as a monster goes for any player
 * it sees, and the players are never ticked, so they stand still. Health and size are set outright: what a part gives may be tuned.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MonsterReadGameTests {
    private MonsterReadGameTests() {}

    private static final int BIG = 50, HUMAN = 20, ROOM = 26;

    /**
     * Open ground all round: takes away the arena's floor, which is a block over the land, the barriers about it and what earlier
     * tests left standing near. A monster that keeps off or runs away needs the room, and must not meet a wall by chance.
     */
    private static void open(GameTestHelper helper) {
        BlockPos.betweenClosed(-ROOM, 0, -ROOM, ROOM, 6, ROOM).forEach(at -> {
            if (!at.equals(BlockPos.ZERO) && !helper.getBlockState(at).isAir()) helper.setBlock(at, Blocks.AIR);
        });
    }

    /** A player in survival with a creature body, in one corner of the arena. */
    private static ServerPlayer body(GameTestHelper helper, int health, double height, String... parts) {
        open(helper);
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        var g = Presets.ALL.get("starter").apply(p.getUUID());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        for (var set : java.util.Map.of(Attributes.MAX_HEALTH, (double) health, Attributes.SCALE, height / MonsterSight.HUMAN).entrySet()) {
            var a = p.getAttribute(set.getKey());
            a.setBaseValue(a.getBaseValue() + set.getValue() - a.getValue());
        }
        p.setHealth(p.getMaxHealth());
        at(helper, p, 0.5, 0.5);
        helper.assertTrue(p.getMaxHealth() == health && Math.abs(p.getScale() * MonsterSight.HUMAN - height) < 0.01, "The body is as asked: " + p.getMaxHealth() + ", " + p.getScale());
        return p;
    }

    /** Puts one on the ground. Counted from the second block each way, as the test's own block stands at the first. */
    private static void at(GameTestHelper helper, net.minecraft.world.entity.Entity e, double x, double z) {
        Vec3 to = helper.absoluteVec(new Vec3(x + 1, 0, z + 1));
        e.moveTo(to.x, to.y, to.z, 0, 0);
    }

    /** One that is after the player already, and that no sunlight burns. */
    private static <T extends Mob> T monster(GameTestHelper helper, EntityType<T> type, ServerPlayer after, double x, double z) {
        T m = helper.spawn(type, new BlockPos((int) x, 0, (int) z));
        at(helper, m, x, z);
        m.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, -1, 0, false, false));
        m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        m.setTarget(after);
        return m;
    }

    private static boolean running(Mob m, Class<? extends Goal> goal) {
        return m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.isRunning() && goal.isInstance(g.getGoal()));
    }

    private static int limit(GameTestHelper helper) {
        helper.assertTrue(helper.getLevel().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL, "There are monsters");
        return MonsterSight.holdTicks(helper.getLevel().getDifficulty() == net.minecraft.world.Difficulty.HARD);
    }

    private static boolean hurt(ServerPlayer p) { return p.getHealth() < p.getMaxHealth(); }

    /** Alone against a big body it waits six to eight blocks off and faces it, and goes in when its time is up. */
    @GameTest(template = "floor", batch = "monsters_alone", timeoutTicks = 900)
    public static void aLoneZombieHoldsBackForAWhile(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        var z = monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5);
        int limit = limit(helper);
        long[] began = {-1};
        helper.onEachTick(() -> {
            if (began[0] < 0 && running(z, MonsterReads.HoldBack.class)) began[0] = helper.getTick();
            if (began[0] < 0 || helper.getTick() >= began[0] + limit - 2) return;
            helper.assertTrue(z.distanceTo(p) > 5.5 && z.distanceTo(p) < 10.5, "It keeps six to eight blocks off: " + z.distanceTo(p));
            helper.assertFalse(hurt(p), "And hurts nobody");
            if (helper.getTick() == began[0] + 60) {
                double off = Math.abs(net.minecraft.util.Mth.wrapDegrees(z.getYHeadRot() - Math.toDegrees(Math.atan2(z.getX() - p.getX(), p.getZ() - z.getZ()))));
                helper.assertTrue(off < 20, "It faces the player: off by " + off);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(began[0] >= 0 && helper.getTick() > began[0] + limit, "Its time isn't up");
            helper.assertTrue(hurt(p), "Then it comes in, and is now " + z.distanceTo(p) + " off");
        });
    }

    /** A spider waits as a zombie does, though its way of moving goes on to where it was last headed. One that fears the body backs away. */
    @GameTest(template = "floor", batch = "monsters_spiders", timeoutTicks = 300)
    public static void aLoneSpiderHoldsBackOrBacksAway(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        var s = monster(helper, EntityType.SPIDER, p, 6.5, 6.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(s, MonsterReads.HoldBack.class), "It holds back"))
                .thenExecuteFor(60, () -> helper.assertTrue(s.distanceTo(p) > 5.5 && s.distanceTo(p) < 10.5, "It keeps six to eight blocks off: " + s.distanceTo(p)))
                .thenExecute(() -> Forms.set(p, Optional.of(GenomeEdits.addPart(Forms.genome(p).orElseThrow(), PartDataLoader.INSTANCE.get("primordia:detail_horns").orElseThrow()))))
                .thenWaitUntil(() -> helper.assertTrue(s.distanceTo(p) > 11, "Horns send it further off: " + s.distanceTo(p)))
                .thenSucceed();
    }

    /** A body a human's size and health is a human's to it, before it has thought about anything. */
    @GameTest(template = "floor", batch = "monsters_human", timeoutTicks = 300)
    public static void aLoneZombieGoesForAHumanSizedBody(GameTestHelper helper) {
        ServerPlayer p = body(helper, HUMAN, 1.8);
        var z = monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5);
        helper.onEachTick(() -> helper.assertFalse(running(z, MonsterReads.HoldBack.class), "It never holds back"));
        helper.succeedWhen(() -> helper.assertTrue(hurt(p), "It strikes"));
    }

    /** Three are a pack, and go for a body none of them would alone. */
    @GameTest(template = "floor", batch = "monsters_three", timeoutTicks = 300)
    public static void threeZombiesAttack(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        Mob[] three = {monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5), monster(helper, EntityType.ZOMBIE, p, 6.5, 4.5), monster(helper, EntityType.ZOMBIE, p, 4.5, 6.5)};
        helper.onEachTick(() -> { for (Mob z : three) helper.assertFalse(running(z, MonsterReads.HoldBack.class), "None holds back"); });
        helper.succeedWhen(() -> helper.assertTrue(hurt(p), "They strike"));
    }

    /** One that holds back fights as soon as it is hurt, and as soon as it is crowded. */
    @GameTest(template = "floor", batch = "monsters_provoked", timeoutTicks = 300)
    public static void hurtOrCrowdedItFights(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        var struck = monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(struck, MonsterReads.HoldBack.class), "It holds back"))
                .thenExecute(() -> struck.hurt(p.damageSources().playerAttack(p), 1))
                .thenExecuteAfter(4, () -> helper.assertFalse(running(struck, MonsterReads.HoldBack.class), "Hurt, it goes in"))
                .thenExecute(struck::discard)
                .thenExecuteAfter(2, () -> {
                    var crowded = monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5);
                    helper.startSequence()
                            .thenWaitUntil(() -> helper.assertTrue(running(crowded, MonsterReads.HoldBack.class), "So does another"))
                            .thenExecute(() -> p.moveTo(crowded.getX() - 2, crowded.getY(), crowded.getZ()))
                            .thenExecuteAfter(4, () -> helper.assertFalse(running(crowded, MonsterReads.HoldBack.class), "Crowded, it goes in"))
                            .thenWaitUntil(() -> helper.assertTrue(hurt(p), "And strikes"))
                            .thenSucceed();
                });
    }

    /** With a wall between them it does what it always does. */
    @GameTest(template = "floor", batch = "monsters_unseen", timeoutTicks = 100)
    public static void outOfSightNothingChanges(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        for (int x = 0; x < 7; x++) for (int y = 0; y < 5; y++) helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
        at(helper, p, 3.5, 0.5);
        var z = monster(helper, EntityType.ZOMBIE, p, 3.5, 6.5);
        helper.onEachTick(() -> helper.assertFalse(running(z, MonsterReads.HoldBack.class) && !z.getSensing().hasLineOfSight(p), "It can't see them, so it doesn't hold back"));
        helper.runAfterDelay(20, () -> {
            helper.assertFalse(running(z, MonsterReads.HoldBack.class), "Behind the wall it has nothing to hold back from");
            helper.succeed();
        });
    }

    /** A skeleton keeps off a body that bites as it does off a wolf, and shoots at it all the same. */
    @GameTest(template = "floor", batch = "monsters_bite", timeoutTicks = 500)
    public static void aSkeletonAvoidsABodyWithBite(GameTestHelper helper) {
        ServerPlayer p = body(helper, HUMAN, 1.8, "primordia:mouth_fangs");
        helper.assertTrue(Forms.has(p, Abilities.BITE), "It bites");
        var s = monster(helper, EntityType.SKELETON, p, 3.5, 3.5);
        s.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(s, MonsterReads.KeepAway.class) && s.distanceTo(p) > 6, "It keeps away: " + s.distanceTo(p)))
                .thenExecute(() -> { // it may have run out of its own sight: put it back where wolves don't trouble it
                    s.getNavigation().stop();
                    at(helper, s, 9, 9);
                    s.setTarget(p);
                })
                .thenWaitUntil(() -> helper.assertFalse(helper.getLevel().getEntitiesOfClass(AbstractArrow.class, helper.getBounds().inflate(24), a -> a.getOwner() == s).isEmpty(), "It shoots: " + s.distanceTo(p)))
                .thenSucceed();
    }

    @GameTest(template = "floor", batch = "monsters_no_bite", timeoutTicks = 200)
    public static void aSkeletonDoesNotMindABodyWithoutBite(GameTestHelper helper) {
        ServerPlayer p = body(helper, HUMAN, 1.8);
        var s = monster(helper, EntityType.SKELETON, p, 3.5, 3.5);
        s.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        helper.onEachTick(() -> helper.assertFalse(running(s, MonsterReads.KeepAway.class), "Nothing to keep away from"));
        helper.runAfterDelay(100, helper::succeed);
    }

    /** A creeper keeps off a body that pounces as it does off a cat, and never lights its fuse. */
    @GameTest(template = "floor", batch = "monsters_pounce", timeoutTicks = 300)
    public static void aCreeperAvoidsABodyWithPounce(GameTestHelper helper) {
        ServerPlayer p = body(helper, HUMAN, 1.8, "primordia:leg_talon");
        helper.assertTrue(Forms.has(p, Abilities.POUNCE), "It pounces");
        var c = monster(helper, EntityType.CREEPER, p, 6.5, 6.5);
        boolean[] kept = new boolean[1];
        helper.onEachTick(() -> {
            kept[0] |= running(c, MonsterReads.KeepAway.class) && c.distanceTo(p) > 6;
            if (helper.getTick() >= 160) return; // over: the test takes its creeper away
            helper.assertTrue(c.isAlive() && c.getSwellDir() < 0, "It doesn't hiss: " + helper.getTick() + c.isAlive() + c.getSwellDir() + ", " + c.distanceTo(p));
        });
        helper.runAfterDelay(160, () -> {
            helper.assertTrue(kept[0], "It went away from them, and is " + c.distanceTo(p) + " off");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "monsters_no_pounce", timeoutTicks = 300)
    public static void aCreeperGoesForABodyWithoutPounce(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 1.8);
        var c = monster(helper, EntityType.CREEPER, p, 6.5, 6.5);
        helper.onEachTick(() -> helper.assertFalse(running(c, MonsterReads.KeepAway.class) || running(c, MonsterReads.HoldBack.class), "It holds back from no body"));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.getSwellDir() > 0, "It hisses");
            c.discard();
        });
    }

    /** How far off each is noticed, through the game's own question; a human and somebody in creative are seen as ever. */
    @GameTest(template = "floor", batch = "monsters_notice")
    public static void bodiesAreNoticedByTheirSize(GameTestHelper helper) {
        ServerPlayer small = body(helper, HUMAN, 0.9), big = body(helper, HUMAN, 2.25), fins = body(helper, HUMAN, 1.8, "primordia:fin_side");
        ServerPlayer human = TestPlayers.survival(helper);
        var z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(6, 0, 6));
        var spider = helper.spawnWithNoFreeWill(EntityType.SPIDER, new BlockPos(5, 0, 6));
        var drowned = helper.spawnWithNoFreeWill(EntityType.DROWNED, new BlockPos(6, 0, 5));
        is(helper, small.getVisibilityPercent(z), 0.6, "A small body");
        is(helper, small.getVisibilityPercent(spider), 0.75, "A small body, to a spider");
        is(helper, big.getVisibilityPercent(z), 1.25, "A big body");
        is(helper, human.getVisibilityPercent(z), 1, "A human");
        is(helper, fins.getVisibilityPercent(drowned), 1, "Fins on land");
        fins.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        big.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        is(helper, big.getVisibilityPercent(z), 1, "A big body in creative");
        double range = z.getAttributeValue(Attributes.FOLLOW_RANGE);
        big.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        z.setTarget(big);
        is(helper, z.getAttributeValue(Attributes.FOLLOW_RANGE), range * 1.25, "It follows a big body as far as it noticed it");
        z.setTarget(null);
        is(helper, z.getAttributeValue(Attributes.FOLLOW_RANGE), range, "And no further once it is after nobody");
        helper.succeed();
    }

    private static void is(GameTestHelper helper, double a, double b, String what) { helper.assertTrue(Math.abs(a - b) < 1e-3, what + ": " + a + ", not " + b); }

    /** A Flare turns a living monster no healthier than the player, not one of the undead, and not again at once. */
    @GameTest(template = "floor", batch = "monsters_flare", timeoutTicks = 300)
    public static void aFlareTurnsTheLiving(GameTestHelper helper) {
        ServerPlayer p = body(helper, HUMAN, 1.8, "primordia:detail_crest");
        Social.setStance(p, true);
        var spider = monster(helper, EntityType.SPIDER, p, 4.5, 4.5);
        var zombie = monster(helper, EntityType.ZOMBIE, p, 5.5, 3.5);
        long[] flared = new long[1];
        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(Social.useDisplay(p, Display.FLARE), "A crest can Flare");
                    flared[0] = helper.getTick();
                })
                .thenExecuteAfter(4, () -> {
                    helper.assertTrue(running(spider, MonsterReads.HoldBack.class), "The spider backs off");
                    helper.assertFalse(running(zombie, MonsterReads.HoldBack.class), "The zombie knows no fear");
                    zombie.discard();
                })
                .thenWaitUntil(() -> helper.assertFalse(running(spider, MonsterReads.HoldBack.class), "Still backing off"))
                .thenExecute(() -> {
                    long took = helper.getTick() - flared[0];
                    helper.assertTrue(took >= MonsterSight.FLARE_TICKS - 2 && took <= MonsterSight.FLARE_TICKS + 6, "For five seconds: " + took);
                    at(helper, spider, 4.5, 4.5);
                    spider.setTarget(p);
                    MonsterReads.flared(p);
                })
                .thenExecuteAfter(4, () -> helper.assertFalse(running(spider, MonsterReads.HoldBack.class), "Not again so soon"))
                .thenExecute(() -> Social.setStance(p, false))
                .thenSucceed();
    }

    /** With the setting off a lone zombie goes for a big body, and every body is seen as a human is. */
    @GameTest(template = "floor", batch = "monsters_off", timeoutTicks = 300)
    public static void withTheSettingOffNothingChanges(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, 0.9, "primordia:mouth_fangs", "primordia:leg_talon");
        PrimordiaConfig.MONSTERS_READ_BODIES.set(false);
        var z = monster(helper, EntityType.ZOMBIE, p, 6.5, 6.5);
        helper.assertTrue(p.getVisibilityPercent(z) == 1, "Seen as ever: " + p.getVisibilityPercent(z));
        var s = monster(helper, EntityType.SKELETON, p, 3.5, 4.5);
        helper.onEachTick(() -> helper.assertFalse(running(z, MonsterReads.HoldBack.class) || running(s, MonsterReads.KeepAway.class), "Neither minds the body"));
        helper.succeedWhen(() -> {
            helper.assertTrue(z.distanceTo(p) < 1.5 && hurt(p), "The zombie strikes");
            PrimordiaConfig.MONSTERS_READ_BODIES.set(true); // here for a repeated run, whose batches have other names
        });
    }

    @AfterBatch(batch = "monsters_off")
    public static void theSettingIsOnAgain(ServerLevel level) { PrimordiaConfig.MONSTERS_READ_BODIES.set(true); }

    /** The Test menu's body is more than a zombie takes on, and its buttons bring them. */
    @GameTest(template = "floor", batch = "monsters_menu")
    public static void theTestMenuMakesAStrongBody(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = TestPlayers.survival(helper);
        at(helper, p, 3.5, 3.5);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        var op = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        commands.execute("primordia test try monsters", op);
        helper.assertTrue(MonsterSight.tooBigAlone(20, p.getMaxHealth()) && Forms.has(p, Abilities.POUNCE), "More than a zombie takes on: " + p.getMaxHealth());
        helper.assertTrue(Social.power(p, Display.FLARE) > 0, "It can Flare");
        commands.execute("primordia test monster zombies", op);
        var came = helper.getLevel().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(40), z -> z.getTags().contains("primordia_test"));
        helper.assertTrue(came.size() == 3, "Three zombies: " + came.size());
        came.forEach(Mob::discard);
        helper.succeed();
    }
}
