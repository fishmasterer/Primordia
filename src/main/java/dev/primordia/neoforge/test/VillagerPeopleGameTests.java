package dev.primordia.neoforge.test;

import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.people.Villagers;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.vanilla.VillagerPeople;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * Minecraft's villagers reading a player's body (docs/villagers.md). Each test is a batch of its own, since villagers 48 blocks off belong to
 * the same place. The players never move by themselves: a shove only shows in their speed. Health is set outright, as parts may be tuned.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VillagerPeopleGameTests {
    private VillagerPeopleGameTests() {}

    private static final int BIG = 40, ROOM = 20;
    private static final String GRASPER = "primordia:arm_grasper";

    /** Open ground in the morning, and no villagers or golems of an earlier test. */
    private static void open(GameTestHelper helper) {
        BlockPos.betweenClosed(-ROOM, 0, -ROOM, ROOM, 6, ROOM).forEach(at -> {
            if (!at.equals(BlockPos.ZERO) && !helper.getBlockState(at).isAir()) helper.setBlock(at, Blocks.AIR);
        });
        ServerLevel level = helper.getLevel();
        level.getEntitiesOfClass(Mob.class, helper.getBounds().inflate(120), m -> m instanceof Villager || m instanceof IronGolem).forEach(Entity::discard);
        level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 1_000);
    }

    /** A player in survival with a creature body that has this mouth alone. */
    private static ServerPlayer body(GameTestHelper helper, int health, String... mouths) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        var g = Presets.ALL.get("starter").apply(p.getUUID());
        for (int i = g.parts().size() - 1; i >= 0; i--)
            if (PartDataLoader.INSTANCE.get(g.parts().get(i).partId()).orElseThrow().slot().is(PartSlot.MOUTH)) g = GenomeEdits.removePart(g, i);
        for (String part : mouths) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        for (var set : java.util.Map.of(Attributes.MAX_HEALTH, (double) health, Attributes.SCALE, 1.0, Attributes.KNOCKBACK_RESISTANCE, 0.0).entrySet()) {
            var a = p.getAttribute(set.getKey());
            a.setBaseValue(a.getBaseValue() + set.getValue() - a.getValue());
        }
        p.setHealth(p.getMaxHealth());
        p.getInventory().clearContent(); // a new player has a journal in hand
        at(helper, p, 1.5, 1.5);
        helper.assertTrue(p.getMaxHealth() == health, "The body is as asked: " + p.getMaxHealth());
        return p;
    }

    private static ServerPlayer hunter(GameTestHelper helper) {
        ServerPlayer p = body(helper, BIG, "primordia:mouth_fangs");
        helper.assertTrue(Forms.diet(p) == Diet.CARNIVORE, "It eats only meat");
        return p;
    }

    private static void at(GameTestHelper helper, Entity e, double x, double z) {
        Vec3 to = helper.absoluteVec(new Vec3(x + 1, 0, z + 1));
        e.moveTo(to.x, to.y, to.z, 0, 0);
    }

    /** A villager that stays where it is put. */
    private static Villager villager(GameTestHelper helper, double x, double z) {
        Villager v = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos((int) x, 0, (int) z));
        at(helper, v, x, z);
        return v;
    }

    private static IronGolem golem(GameTestHelper helper, double x, double z) {
        IronGolem g = helper.spawn(EntityType.IRON_GOLEM, new BlockPos((int) x, 0, (int) z));
        at(helper, g, x, z);
        return g;
    }

    private static void wary(Villager v, ServerPlayer p) { v.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, Villagers.FEAR); }

    private static void stands(GameTestHelper helper, Villager v, ServerPlayer p, int with, String what) {
        helper.assertTrue(v.getPlayerReputation(p) == with, what + ": " + v.getPlayerReputation(p) + ", not " + with);
    }

    private static boolean onIt(IronGolem g, ServerPlayer p) { return g.getTarget() != null || g.isAngry() || p.getHealth() < p.getMaxHealth(); }

    /** The first sight of a hunter lands in Wary, only once, and no golem strikes for it. */
    @GameTest(template = "floor", batch = "villagers_judge", timeoutTicks = 400)
    public static void aMeatEaterIsJudgedOnce(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = hunter(helper);
        Villager v = villager(helper, 6.5, 6.5), grudge = villager(helper, 7.5, 5.5);
        grudge.getGossips().add(p.getUUID(), GossipType.MINOR_NEGATIVE, 10);
        IronGolem g = golem(helper, 4.5, 6.5);
        helper.onEachTick(() -> helper.assertFalse(onIt(g, p), "The golem doesn't strike"));
        helper.startSequence()
                .thenWaitUntil(() -> stands(helper, v, p, -Villagers.FEAR, "It sees a hunter"))
                .thenExecuteAfter(100, () -> {
                    stands(helper, v, p, -Villagers.FEAR, "Once");
                    stands(helper, grudge, p, -10, "Nothing on top of a grudge");
                    helper.assertTrue(Villagers.band(v.getPlayerReputation(p)) == dev.primordia.core.social.Reputation.Band.WARY, "Wary");
                    v.getGossips().remove(p.getUUID(), GossipType.MINOR_NEGATIVE);
                })
                .thenExecuteAfter(60, () -> stands(helper, v, p, 0, "What was forgotten doesn't come back"))
                .thenSucceed();
    }

    /** Whoever eats plants, and a hunter too small for a villager, are seen as ever. So is one behind a wall. */
    @GameTest(template = "floor", batch = "villagers_harmless", timeoutTicks = 200)
    public static void othersAreNotJudged(GameTestHelper helper) {
        open(helper);
        ServerPlayer plants = body(helper, BIG, "primordia:mouth_grazer"), both = body(helper, BIG, "primordia:mouth_grazer", "primordia:mouth_fangs"), small = body(helper, 12, "primordia:mouth_fangs"), hidden = hunter(helper);
        helper.assertTrue(Forms.diet(plants) == Diet.HERBIVORE && Forms.diet(both) == Diet.OMNIVORE && Forms.diet(small) == Diet.CARNIVORE, "One of each");
        for (int x = -3; x <= 9; x++) for (int y = 0; y < 5; y++) helper.setBlock(new BlockPos(x, y, -6), Blocks.STONE);
        at(helper, hidden, 2.5, -9.5);
        Villager v = villager(helper, 5.5, 5.5);
        helper.runAfterDelay(80, () -> {
            for (ServerPlayer p : List.of(plants, both, small, hidden)) stands(helper, v, p, 0, "Nothing against " + Forms.diet(p) + " of " + p.getMaxHealth());
            helper.succeed();
        });
    }

    /** Off, a hunter is nobody in particular, food is only food and a golem has nothing to settle. */
    @GameTest(template = "floor", batch = "villagers_off", timeoutTicks = 200)
    public static void withTheSettingOffVillagersSeeAHuman(GameTestHelper helper) {
        open(helper);
        PrimordiaConfig.VILLAGERS_READ_BODIES.set(false);
        ServerPlayer p = hunter(helper);
        Villager v = villager(helper, 5.5, 5.5), other = villager(helper, 6.5, 5.5);
        wary(other, p);
        IronGolem g = golem(helper, 4.5, 1.5);
        ItemStack food = new ItemStack(VillagerPeople.food(v), 3);
        helper.onEachTick(() -> helper.assertFalse(VillagerPeople.guardsForTest(g) || VillagerPeople.contestForTest(p), "The golem does nothing"));
        helper.runAfterDelay(60, () -> {
            stands(helper, v, p, 0, "Not judged");
            p.interactOn(g, InteractionHand.MAIN_HAND); // it is calm, and one of them is wary
            p.setItemInHand(InteractionHand.MAIN_HAND, food);
            p.setShiftKeyDown(true);
            p.interactOn(v, InteractionHand.MAIN_HAND);
            helper.assertTrue(food.getCount() == 3, "No gift");
            stands(helper, v, p, 0, "As it was");
        });
        helper.runAfterDelay(64, () -> {
            PrimordiaConfig.VILLAGERS_READ_BODIES.set(true); // here for a repeated run, whose batches have other names
            helper.succeed();
        });
    }

    @AfterBatch(batch = "villagers_off")
    public static void theSettingIsOnAgain(ServerLevel level) { PrimordiaConfig.VILLAGERS_READ_BODIES.set(true); }

    /** Four gifts of their food count in a day. Other food, and a click without sneaking, are Minecraft's. */
    @GameTest(template = "floor", batch = "villagers_gifts", timeoutTicks = 100)
    public static void aGiftIsTheirFood(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        Villager v = villager(helper, 2.5, 2.5);
        v.setVillagerData(v.getVillagerData().setProfession(VillagerProfession.FARMER));
        ItemStack food = new ItemStack(VillagerPeople.food(v), 8);
        p.setItemInHand(InteractionHand.MAIN_HAND, food);
        p.interactOn(v, InteractionHand.MAIN_HAND);
        helper.assertTrue(v.isTrading() && food.getCount() == 8, "A plain click opens its trades and takes nothing: " + food);
        p.setShiftKeyDown(true);
        p.interactOn(v, InteractionHand.MAIN_HAND);
        helper.assertTrue(food.getCount() == 8, "Nor does it take a gift while it trades");
        p.closeContainer();
        helper.assertFalse(v.isTrading(), "Done trading");
        for (int i = 1; i <= Villagers.GIFTS_A_DAY; i++) {
            p.interactOn(v, InteractionHand.MAIN_HAND);
            stands(helper, v, p, i * Villagers.GIFT, "Gift " + i);
            helper.assertTrue(food.getCount() == 8 - i, "It took one: " + food);
        }
        p.interactOn(v, InteractionHand.MAIN_HAND);
        stands(helper, v, p, Villagers.GIFTS_A_DAY * Villagers.GIFT, "The fifth is too much");
        helper.assertTrue(food.getCount() == 8 - Villagers.GIFTS_A_DAY, "And stays in the hand: " + food);
        Villager next = villager(helper, 3.5, 1.5);
        ItemStack meat = new ItemStack(Items.COOKED_BEEF, 2);
        p.setItemInHand(InteractionHand.MAIN_HAND, meat);
        p.interactOn(next, InteractionHand.MAIN_HAND);
        stands(helper, next, p, 0, "Meat is no gift");
        helper.assertTrue(meat.getCount() == 2, "And stays in the hand");
        helper.succeed();
    }

    /** Three shoves without harm. Who is where they were when it is over has the villagers' good word. */
    @GameTest(template = "floor", batch = "villagers_held", timeoutTicks = 400)
    public static void standingYourGroundWinsThemOver(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        Villager v = villager(helper, 6.5, 6.5), worse = villager(helper, 7.5, 6.5), calm = villager(helper, 8.5, 6.5);
        wary(v, p);
        wary(worse, p);
        wary(worse, p);
        IronGolem g = golem(helper, 4.5, 1.5);
        int[] shoves = new int[1];
        helper.onEachTick(() -> {
            helper.assertFalse(onIt(g, p), "No blow");
            double speed = p.getDeltaMovement().horizontalDistance();
            if (speed < 0.05) return;
            double due = Villagers.shove(shoves[0] == 2);
            helper.assertTrue(Math.abs(speed - due) < 0.02, "Shove " + shoves[0] + " is " + due + ", and half of that braced: " + speed);
            helper.assertTrue(p.getDeltaMovement().dot(p.position().subtract(g.position())) > 0, "Away from the golem");
            p.setDeltaMovement(Vec3.ZERO);
            if (++shoves[0] == 2) helper.assertTrue(Evade.hold(p), "It braces");
        });
        helper.startSequence()
                .thenExecute(() -> {
                    p.setDeltaMovement(Vec3.ZERO);
                    p.interactOn(g, InteractionHand.MAIN_HAND);
                    helper.assertTrue(VillagerPeople.contestForTest(p), "It takes the player up on it");
                })
                .thenWaitUntil(() -> helper.assertFalse(VillagerPeople.contestForTest(p), "Not over yet"))
                .thenExecute(() -> {
                    Evade.resetForTest(p);
                    helper.assertTrue(shoves[0] == 3, "Three shoves: " + shoves[0]);
                    stands(helper, v, p, 0, "Wary no more");
                    stands(helper, worse, p, 0, "Nor the one with more against them");
                    stands(helper, calm, p, Villagers.HELD_GOSSIP, "And better with the rest");
                })
                .thenSucceed();
    }

    /** Pushed out, nothing is lost, and the golem has no more to say that day. */
    @GameTest(template = "floor", batch = "villagers_pushed", timeoutTicks = 400)
    public static void pushedOutNothingIsLost(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        Villager v = villager(helper, 8.5, 8.5);
        wary(v, p);
        IronGolem g = golem(helper, 4.5, 1.5);
        helper.startSequence()
                .thenExecute(() -> {
                    p.interactOn(g, InteractionHand.MAIN_HAND);
                    helper.assertTrue(VillagerPeople.contestForTest(p), "It takes the player up on it");
                })
                .thenExecuteAfter(Villagers.FIRST_SHOVE + 5, () -> at(helper, p, 1.5 - 4.5, 1.5))
                .thenWaitUntil(() -> helper.assertFalse(VillagerPeople.contestForTest(p), "Not over yet"))
                .thenExecute(() -> {
                    stands(helper, v, p, -Villagers.FEAR, "As before");
                    p.interactOn(g, InteractionHand.MAIN_HAND);
                    helper.assertFalse(VillagerPeople.contestForTest(p), "Once a day");
                })
                .thenSucceed();
    }

    /** Walking back between the shoves wins nothing: the ground a shove took stays given. */
    @GameTest(template = "floor", batch = "villagers_walked_back", timeoutTicks = 400)
    public static void walkingBackDoesNotWinIt(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        Villager v = villager(helper, 8.5, 8.5);
        wary(v, p);
        IronGolem g = golem(helper, 4.5, 1.5);
        Vec3[] began = new Vec3[1];
        helper.startSequence()
                .thenExecute(() -> {
                    began[0] = p.position();
                    p.interactOn(g, InteractionHand.MAIN_HAND);
                    helper.assertTrue(VillagerPeople.contestForTest(p), "It takes the player up on it");
                })
                .thenExecuteAfter(Villagers.FIRST_SHOVE + 5, () -> at(helper, p, 1.5 - 4.5, 1.5))
                .thenExecuteAfter(5, () -> p.teleportTo(began[0].x, began[0].y, began[0].z))
                .thenWaitUntil(() -> helper.assertFalse(VillagerPeople.contestForTest(p), "Not over yet"))
                .thenExecute(() -> {
                    helper.assertTrue(p.position().distanceTo(began[0]) < 0.5, "Back where it began: " + p.position());
                    stands(helper, v, p, -Villagers.FEAR, "As before");
                })
                .thenSucceed();
    }

    /** By day they run as for their bell, those who know a bed, and the golem stands in the way without a blow. */
    @GameTest(template = "floor", batch = "villagers_alarm", timeoutTicks = 500)
    public static void theHerdRunsAndTheGolemStandsBetween(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        at(helper, p, -6.5, 1.5);
        helper.setBlock(new BlockPos(9, 0, 9), Blocks.BELL);
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(12, 0, 4), bed);
        helper.setBlock(new BlockPos(13, 0, 4), bed.setValue(BedBlock.PART, BedPart.HEAD));
        Villager v = helper.spawn(EntityType.VILLAGER, new BlockPos(6, 0, 3));
        at(helper, v, 5.5, 1.5);
        wary(v, p);
        IronGolem g = golem(helper, 7.5, 7.5);
        boolean[] ran = new boolean[1];
        helper.onEachTick(() -> {
            helper.assertFalse(onIt(g, p), "No blow");
            ran[0] |= v.getBrain().isActive(Activity.HIDE);
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ran[0] && VillagerPeople.guardsForTest(g), "They run for their homes"))
                .thenWaitUntil(() -> helper.assertTrue(g.distanceTo(p) < v.distanceTo(p) && g.distanceTo(p) + g.distanceTo(v) < p.distanceTo(v) + 2, "It stands between: " + g.position() + ", " + v.position()))
                .thenWaitUntil(() -> helper.assertFalse(VillagerPeople.guardsForTest(g), "Still in the way"))
                .thenExecute(() -> helper.assertFalse(v.getBrain().hasMemoryValue(MemoryModuleType.HEARD_BELL_TIME) && helper.getTick() > 450, "It is over for them too"))
                .thenSucceed();
    }

    /** Allied with three of them, a player learns the grasping arms, once. */
    @GameTest(template = "floor", batch = "villagers_allied", timeoutTicks = 300)
    public static void theAlliedTeachHands(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        helper.assertFalse(Evolution.get(p).unlockedParts().contains(GRASPER), "It has yet to learn them");
        Villager[] there = {villager(helper, 5.5, 5.5), villager(helper, 6.5, 5.5)};
        for (Villager v : there) v.getGossips().add(p.getUUID(), GossipType.MAJOR_POSITIVE, 20);
        int[] dna = new int[1];
        helper.startSequence()
                .thenExecuteAfter(40, () -> {
                    helper.assertFalse(Evolution.get(p).unlockedParts().contains(GRASPER), "Two are too few");
                    villager(helper, 7.5, 5.5).getGossips().add(p.getUUID(), GossipType.MAJOR_POSITIVE, 20);
                })
                .thenWaitUntil(() -> helper.assertTrue(Evolution.get(p).unlockedParts().contains(GRASPER), "Three teach it"))
                .thenExecute(() -> dna[0] = Evolution.get(p).lifetimeDna())
                .thenExecuteAfter(60, () -> helper.assertTrue(Evolution.get(p).lifetimeDna() == dna[0], "And never again, or a part known already would pay DNA"))
                .thenSucceed();
    }

    /** A night beside three of them counts at dawn, and not if a monster took one. All within a tick, in a time of its own. */
    @GameTest(template = "floor", batch = "villagers_night")
    public static void aNightWatchedOverIsRemembered(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 20, "primordia:mouth_grazer");
        List<Villager> there = List.of(villager(helper, 5.5, 5.5), villager(helper, 6.5, 5.5), villager(helper, 7.5, 5.5), villager(helper, 8.5, 5.5));
        helper.assertTrue(night(p, there, 12_900, 23_100), "The night ends well");
        there.forEach(v -> stands(helper, v, p, Villagers.WATCHED, "It is remembered"));
        helper.assertFalse(night(p, there, 23_100, 24_000), "Once");
        night(p, there, 24_000 + 12_900, 24_000 + 18_000);
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(9, 0, 9));
        there.getFirst().hurt(helper.getLevel().damageSources().mobAttack(zombie), 1000);
        helper.assertFalse(there.getFirst().isAlive(), "A zombie takes one");
        helper.assertFalse(night(p, there.subList(1, 4), 24_000 + 18_000, 24_000 + 23_100), "That night is lost");
        stands(helper, there.get(1), p, Villagers.WATCHED, "As before");
        helper.succeed();
    }

    private static boolean night(ServerPlayer p, List<Villager> there, int from, int to) {
        boolean well = false;
        for (int t = from; t <= to; t += 20) well |= VillagerPeople.watch(p, there, t);
        return well;
    }

    /** The Test menu's body is one villagers fear, and its button brings them. */
    @GameTest(template = "floor", batch = "villagers_menu")
    public static void theTestMenuBringsVillagers(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        open(helper);
        ServerPlayer p = TestPlayers.survival(helper);
        at(helper, p, 1.5, 1.5);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        var op = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        commands.execute("primordia test try villagers", op);
        helper.assertTrue(Villagers.fears(Forms.diet(p), p.getMaxHealth()), "A hunter: " + Forms.diet(p) + ", " + p.getMaxHealth());
        commands.execute("primordia test villagers", op);
        var came = helper.getLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(60), m -> m.getTags().contains("primordia_test"));
        helper.assertTrue(came.stream().filter(m -> m instanceof Villager).count() == 5 && came.stream().filter(m -> m instanceof IronGolem).count() == 1, "Five villagers and a golem, and not those from before: " + came);
        commands.execute("primordia test villagers allied", op);
        helper.assertTrue(Villagers.band(VillagerPeople.standing(VillagerPeople.around(p), p)) == dev.primordia.core.social.Reputation.Band.ALLIED, "Allied");
        came.forEach(Mob::discard);
        helper.succeed();
    }
}
