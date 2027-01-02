package dev.primordia.neoforge.test;

import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.people.VillagerNeeds;
import dev.primordia.core.people.VillagerNeeds.Ask;
import dev.primordia.core.people.VillagerNeeds.Kind;
import dev.primordia.core.people.Villagers;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.vanilla.VillagerAsks;
import dev.primordia.neoforge.vanilla.VillagerPeople;
import dev.primordia.neoforge.civ.rival.GapAsks;
import dev.primordia.neoforge.voyage.Adventures;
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
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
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

    // ---- what they ask ----------------------------------------------------------------------------------------------

    private static final BlockPos BELL = new BlockPos(-8, 0, 0);

    /** Three villagers who stay where they are round the only bell far and wide, and nothing thrown lies there. */
    private static List<Villager> place(GameTestHelper helper) {
        open(helper);
        VillagerAsks.forTestsForgetPlaces();
        ServerLevel level = helper.getLevel();
        level.getPoiManager().getInRange(t -> t.is(PoiTypes.MEETING), helper.absolutePos(BELL), 200, PoiManager.Occupancy.ANY).map(PoiRecord::getPos).toList()
                .forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
        emeralds(helper);
        helper.setBlock(BELL, Blocks.BELL);
        return List.of(villager(helper, -9.5, 2.5), villager(helper, -8.5, 3.5), villager(helper, -7.5, 2.5));
    }

    /** How many emeralds lie about, which are taken away. */
    private static int emeralds(GameTestHelper helper) {
        int n = 0;
        for (ItemEntity e : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(150), e -> e.getItem().is(Items.EMERALD))) {
            n += e.getItem().getCount();
            e.discard();
        }
        return n;
    }

    private static ServerPlayer asked(GameTestHelper helper, String... parts) {
        String[] all = java.util.Arrays.copyOf(parts, parts.length + 1);
        all[parts.length] = "primordia:mouth_grazer";
        ServerPlayer p = body(helper, 20, all);
        at(helper, p, -6.5, 0.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return p;
    }

    private static boolean rings(ServerPlayer p, BlockPos bell) {
        ServerLevel level = p.serverLevel();
        BellBlockEntity b = (BellBlockEntity) level.getBlockEntity(bell);
        b.shaking = false;
        p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(bell).add(0, 0, 0.5), Direction.SOUTH, bell, false));
        boolean rang = b.shaking;
        b.shaking = false;
        return rang;
    }

    private static boolean rings(GameTestHelper helper, ServerPlayer p) { return rings(p, helper.absolutePos(BELL)); }

    /** They ask for it, and the player hears it at the bell and takes it on. */
    private static void takes(GameTestHelper helper, ServerPlayer p, Kind k, String target, BlockPos at) {
        VillagerPeople.forget(p);
        helper.assertTrue(VillagerAsks.forTestsAsk(p, helper.absolutePos(BELL), new Ask(k, target), at) && VillagerAsks.forTestsOffers(p), "They have something to ask: " + k);
        helper.assertTrue(!rings(helper, p) && VillagerAsks.doing(p).isEmpty(), "First they say what, and the bell doesn't ring");
        helper.assertTrue(!rings(helper, p) && VillagerAsks.doing(p).filter(k::equals).isPresent(), "Then it is taken on: " + k);
        helper.assertTrue(VillagerAsks.goal(p).isPresent(), "The goals say so");
    }

    private static void step(ServerPlayer p, int times) {
        for (int i = 0; i < times && VillagerAsks.doing(p).isPresent(); i++) VillagerAsks.step(p.server, p.getUUID());
    }

    /** Nights of the test's own, seen by the ask and by what every night beside them counts for. Returns whether the second paid. */
    private static boolean nights(ServerPlayer p, List<Villager> there, int from, int to, boolean askFirst) {
        boolean paid = false;
        for (int t = from; t <= to; t += 20) {
            if (!askFirst) paid |= VillagerPeople.watch(p, there, t);
            if (VillagerAsks.doing(p).isPresent()) VillagerAsks.forTestsWatch(p, t);
            if (askFirst) paid |= VillagerPeople.watch(p, there, t);
        }
        return paid;
    }

    /** The night they asked to have watched pays for itself, and not a second time as any night beside them does. A zombie's blow ends it. */
    @GameTest(template = "floor", batch = "villagers_ask_watch")
    public static void theNightTheyAskForPaysOnce(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        BlockPos bell = helper.absolutePos(BELL);
        int steps = Adventures.forTestsSteps(p), due = 0;
        for (boolean askFirst : new boolean[]{true, false}) {
            takes(helper, p, Kind.WATCH, "", bell);
            helper.assertFalse(nights(p, there, 12_900, 22_900, askFirst), "Not before dawn");
            helper.assertTrue(VillagerAsks.doing(p).isPresent(), "It goes on until dawn");
            helper.assertFalse(nights(p, there, 22_920, 23_100, askFirst), "No night counts twice");
            helper.assertTrue(VillagerAsks.doing(p).isEmpty(), "Watched");
            due = Math.min(25, due + Kind.WATCH.gossip); // Minecraft's own most for small kindnesses
            for (Villager v : there) stands(helper, v, p, due, "For the night they asked for, and nothing more");
            int got = emeralds(helper);
            helper.assertTrue(got == Kind.WATCH.emeralds, "And emeralds: " + got);
            helper.assertTrue(Adventures.forTestsSteps(p) == steps + 1, "A step to a part, the first time only");
        }
        takes(helper, p, Kind.WATCH, "", bell);
        nights(p, there, 24_000 + 12_900, 24_000 + 15_000, true);
        at(helper, p, 60, 0.5);
        nights(p, List.of(), 24_000 + 15_020, 24_000 + 15_100, true);
        at(helper, p, -6.5, 0.5);
        nights(p, there, 24_000 + 15_120, 24_000 + 23_100, true);
        helper.assertTrue(VillagerAsks.doing(p).isPresent(), "Who leaves has to begin anew, and has the next night for it");
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(9, 0, 9));
        there.get(2).hurt(helper.getLevel().damageSources().mobAttack(zombie), 1);
        helper.assertTrue(VillagerAsks.doing(p).isPresent(), "By day nobody watches over them");
        there.get(2).invulnerableTime = 0;
        nights(p, there, 48_000 + 12_900, 48_000 + 15_000, true);
        there.getFirst().hurt(helper.getLevel().damageSources().mobAttack(zombie), 1);
        helper.assertTrue(VillagerAsks.doing(p).isEmpty() && there.getFirst().isAlive(), "A blow is enough to end it");
        stands(helper, there.get(1), p, 25 - VillagerNeeds.LATE, "For a little standing");
        helper.assertTrue(emeralds(helper) == 0, "And no emeralds");
        zombie.discard();
        helper.succeed();
    }

    /** What they can't reach is gathered by any body, sooner by one made for the place, and handed over at their bell. */
    @GameTest(template = "floor", batch = "villagers_ask_fetch")
    public static void aThingIsFetchedForThem(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        BlockPos at = helper.absolutePos(new BlockPos(10, 0, 0));
        String[] want = {"deep|minecraft:kelp", "dark|minecraft:glow_berries"};
        net.minecraft.world.item.Item[] is = {Items.KELP, Items.GLOW_BERRIES};
        int due = 0;
        for (int i = 0; i < 2; i++) {
            if (i == 1) {
                p = asked(helper, "primordia:eyes_glow");
                due = 0;
            }
            boolean suits = VillagerNeeds.suits(new Ask(Kind.FETCH, want[i]), GapAsks.build(p));
            helper.assertTrue(suits == (i == 1), "Made for it: " + suits);
            takes(helper, p, Kind.FETCH, want[i], at);
            p.getInventory().setItem(20, new ItemStack(is[i], 8));
            helper.assertTrue(!rings(helper, p) && VillagerAsks.doing(p).isPresent(), "Any others won't do before it is found");
            p.getInventory().clearContent();
            step(p, 60);
            helper.assertFalse(VillagerAsks.forTestsSprung(p), "Nobody gathers it from afar");
            var thing = VillagerAsks.forTestsThing(p).orElseThrow();
            p.moveTo(thing.getX(), thing.getY() - 0.7, thing.getZ());
            int takes = CityNeeds.TAKES * GapAsks.A_SECOND / (suits ? 4 : 1);
            step(p, takes - 1);
            helper.assertFalse(VillagerAsks.forTestsSprung(p), "Not yet after " + (takes - 1) + " steps");
            step(p, 1);
            helper.assertTrue(VillagerAsks.forTestsSprung(p) && p.getInventory().countItem(is[i]) == CityNeeds.AMOUNT && thing.isRemoved(), "Gathered");
            at(helper, p, -6.5, 0.5);
            helper.assertFalse(rings(helper, p), "Handed over");
            due += Kind.FETCH.gossip;
            for (Villager v : there) stands(helper, v, p, due, "It is remembered");
            int got = emeralds(helper);
            helper.assertTrue(VillagerAsks.doing(p).isEmpty() && p.getInventory().countItem(is[i]) == 0 && got == Kind.FETCH.emeralds, "For emeralds: " + got);
            helper.assertTrue(!VillagerAsks.forTestsOffers(p) && rings(helper, p), "They ask no more in these days, and the bell rings again");
        }
        helper.succeed();
    }

    /** A lost villager is led home on its own feet, and is one of them from then on. */
    @GameTest(template = "floor", batch = "villagers_ask_find", timeoutTicks = 600)
    public static void aLostVillagerWalksHome(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        takes(helper, p, Kind.FIND, "", helper.absolutePos(new BlockPos(15, 0, 0)));
        at(helper, p, 8.5, 0.5);
        Villager[] lost = new Villager[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(VillagerAsks.forTestsSprung(p), "Not found yet"))
                .thenExecute(() -> {
                    lost[0] = (Villager) VillagerAsks.forTestsThing(p).orElseThrow();
                    lost[0].hurt(helper.getLevel().damageSources().playerAttack(p), 5);
                    helper.assertTrue(lost[0].getHealth() == lost[0].getMaxHealth(), "No player hurts it");
                    helper.assertFalse(VillagerPeople.around(p).contains(lost[0]), "Nor is it one of those who live here");
                    at(helper, p, -5.5, 0.5);
                })
                .thenWaitUntil(() -> helper.assertTrue(VillagerAsks.doing(p).isEmpty(), "Not home yet: " + lost[0].position()))
                .thenExecute(() -> {
                    helper.assertTrue(lost[0].isAlive() && !lost[0].isRemoved() && !GapAsks.isAsked(lost[0]) && VillagerPeople.around(p).contains(lost[0]), "It stays with them");
                    for (Villager v : there) stands(helper, v, p, Kind.FIND.gossip, "It is remembered");
                    int got = emeralds(helper);
                    helper.assertTrue(got == Kind.FIND.emeralds, "For emeralds: " + got);
                    lost[0].discard();
                })
                .thenSucceed();
    }

    /** Guarded where it was, others come for it, for two thirds. Once found it can die, and that is held against the player. */
    @GameTest(template = "floor", batch = "villagers_ask_guard")
    public static void aLostVillagerIsGuardedOrDies(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        BlockPos at = helper.absolutePos(new BlockPos(15, 0, 0));
        takes(helper, p, Kind.FIND, "", at);
        at(helper, p, 13.5, 0.5);
        step(p, CityNeeds.GUARD * GapAsks.A_SECOND - 10);
        helper.assertTrue(VillagerAsks.doing(p).isPresent(), "Not quite five minutes");
        var lost = VillagerAsks.forTestsThing(p).orElseThrow();
        step(p, 12);
        helper.assertTrue(VillagerAsks.doing(p).isEmpty() && lost.isRemoved(), "Others came for it");
        for (Villager v : there) stands(helper, v, p, VillagerNeeds.guarded(Kind.FIND.gossip), "For two thirds");
        int got = emeralds(helper);
        helper.assertTrue(got == VillagerNeeds.guarded(Kind.FIND.emeralds), "And of the emeralds: " + got);
        at(helper, p, -6.5, 0.5);
        takes(helper, p, Kind.FIND, "", at);
        at(helper, p, 13.5, 0.5);
        step(p, 2);
        VillagerAsks.forTestsThing(p).orElseThrow().hurt(helper.getLevel().damageSources().genericKill(), 1000);
        helper.assertTrue(VillagerAsks.doing(p).isEmpty(), "Lost for good");
        for (Villager v : there) stands(helper, v, p, VillagerNeeds.guarded(Kind.FIND.gossip) - VillagerNeeds.LATE, "For a little standing");
        helper.succeed();
    }

    /** A parcel goes to the next villagers, who are only asked about once somebody has been there. Late, it costs a little. */
    @GameTest(template = "floor", batch = "villagers_ask_parcel", timeoutTicks = 200)
    public static void aParcelGoesToTheNextVillagers(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        ServerLevel level = helper.getLevel();
        // On a floor of its own over whatever stands there, out of this place's reach.
        BlockPos next = helper.absolutePos(new BlockPos(0, 30, 0)).offset(0, 0, -(VillagerNeeds.NEXT + 24));
        int cx = next.getX() >> 4, cz = next.getZ() >> 4;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, true);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(VillagerAsks.forTestsNext(p).isEmpty(), "They know of nobody else");
            BlockPos.betweenClosed(next.offset(-3, -1, -3), next.offset(3, -1, 3)).forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
            level.setBlockAndUpdate(next, Blocks.BELL.defaultBlockState());
            for (int i = -1; i <= 1; i++) {
                Villager v = EntityType.VILLAGER.create(level);
                v.moveTo(next.getX() + 0.5 + i, next.getY(), next.getZ() + 2.5);
                v.removeFreeWill();
                level.addFreshEntity(v);
            }
        });
        helper.runAfterDelay(40, () -> {
            p.moveTo(next.getX() + 0.5, next.getY(), next.getZ() - 1.5);
            VillagerAsks.forTestsOffers(p); // somebody has been there
            at(helper, p, -6.5, 0.5);
            helper.assertTrue(VillagerAsks.forTestsNext(p).filter(next::equals).isPresent(), "Now they do: " + VillagerAsks.forTestsNext(p));
            takes(helper, p, Kind.PARCEL, "", next);
            helper.assertTrue(p.getInventory().countItem(Items.PAPER) == 1, "A parcel to carry");
            ItemStack parcel = p.getInventory().items.stream().filter(s -> s.is(Items.PAPER)).findFirst().orElseThrow().copy();
            p.getInventory().clearContent();
            p.getInventory().setItem(20, new ItemStack(Items.PAPER));
            p.moveTo(next.getX() + 0.5, next.getY(), next.getZ() - 1.5);
            helper.assertTrue(!rings(p, next) && VillagerAsks.doing(p).isPresent(), "Any other paper is no parcel");
            p.getInventory().setItem(21, parcel);
            helper.assertTrue(!rings(p, next) && VillagerAsks.doing(p).isEmpty() && p.getInventory().countItem(Items.PAPER) == 1, "There, and the other paper stays");
            for (Villager v : there) stands(helper, v, p, Kind.PARCEL.gossip, "Who sent it hears");
            List<Villager> far = level.getEntitiesOfClass(Villager.class, new AABB(next).inflate(8));
            helper.assertTrue(far.size() == 3, "Three there: " + far.size());
            for (Villager v : far) stands(helper, v, p, Kind.PARCEL.gossip, "And so do those it was for");
            int got = emeralds(helper);
            helper.assertTrue(got == Kind.PARCEL.emeralds, "For emeralds: " + got);
            p.getInventory().clearContent();
            at(helper, p, -6.5, 0.5);
            takes(helper, p, Kind.PARCEL, "", next);
            VillagerAsks.forTestsPass(p, 2 * VillagerNeeds.TIME);
            step(p, 1);
            helper.assertTrue(VillagerAsks.doing(p).isEmpty() && p.getInventory().countItem(Items.PAPER) == 0, "Too late, and the parcel goes back");
            for (Villager v : there) stands(helper, v, p, Kind.PARCEL.gossip - VillagerNeeds.LATE, "For a little standing");
            helper.assertFalse(VillagerAsks.forTestsOffers(p), "And it isn't asked again in these days");
            far.forEach(Entity::discard);
            BlockPos.betweenClosed(next.offset(-3, -1, -3), next.offset(3, 0, 3)).forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, false);
            helper.succeed();
        });
    }

    /** The Wary ask nothing, nor do two alone, and their bell is a bell. So it is for whoever sneaks, and with the setting off for all. */
    @GameTest(template = "floor", batch = "villagers_ask_never")
    public static void onlyTheNeutralAskAndOnlyWithTheSetting(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        BlockPos bell = helper.absolutePos(BELL);
        Ask watch = new Ask(Kind.WATCH, "");
        helper.assertTrue(VillagerAsks.forTestsAsk(p, bell, watch, bell) && VillagerAsks.forTestsOffers(p), "The Neutral ask");
        p.setShiftKeyDown(true);
        helper.assertTrue(rings(helper, p) && rings(helper, p) && VillagerAsks.doing(p).isEmpty(), "Sneaking, it rings");
        p.setShiftKeyDown(false);
        wary(there.getFirst(), p);
        helper.assertTrue(!VillagerAsks.forTestsOffers(p) && rings(helper, p) && rings(helper, p) && VillagerAsks.doing(p).isEmpty(), "The Wary never do");
        there.getFirst().getGossips().remove(p.getUUID(), GossipType.MINOR_NEGATIVE);
        helper.assertTrue(VillagerAsks.forTestsOffers(p), "Neutral again");
        there.getFirst().getGossips().add(p.getUUID(), GossipType.MAJOR_NEGATIVE, 100);
        helper.assertTrue(!VillagerAsks.forTestsOffers(p) && rings(helper, p), "Nor do the Hostile");
        there.getFirst().getGossips().remove(p.getUUID(), GossipType.MAJOR_NEGATIVE);
        takes(helper, p, Kind.FIND, "", helper.absolutePos(new BlockPos(15, 0, 0)));
        at(helper, p, 13.5, 0.5);
        step(p, 2);
        var lost = VillagerAsks.forTestsThing(p).orElseThrow();
        at(helper, p, -6.5, 0.5);
        PrimordiaConfig.VILLAGERS_READ_BODIES.set(false);
        try {
            step(p, 1);
            helper.assertTrue(VillagerAsks.doing(p).isEmpty() && lost.isRemoved(), "Off, what was asked is forgotten");
            for (Villager v : there) stands(helper, v, p, 0, "At no cost");
            VillagerPeople.forget(p);
            helper.assertTrue(!VillagerAsks.forTestsOffers(p) && rings(helper, p) && VillagerAsks.doing(p).isEmpty(), "And nobody asks");
        } finally {
            PrimordiaConfig.VILLAGERS_READ_BODIES.set(true);
        }
        helper.assertTrue(VillagerAsks.forTestsOffers(p), "On, they do again");
        there.getLast().discard();
        helper.assertFalse(VillagerAsks.forTestsOffers(p), "Two are too few");
        helper.succeed();
    }

    @AfterBatch(batch = "villagers_ask_never")
    public static void theSettingIsOnOnceMore(ServerLevel level) { PrimordiaConfig.VILLAGERS_READ_BODIES.set(true); }

    /** What a place asks goes by its days alone, lies where the land has it, and is no parcel while nobody else is known. */
    @GameTest(template = "floor", batch = "villagers_ask_draw")
    public static void whatTheyAskIsTheSameForEverybody(GameTestHelper helper) {
        place(helper);
        ServerPlayer p = asked(helper), other = asked(helper);
        BlockPos bell = helper.absolutePos(BELL);
        java.util.Set<Kind> seen = java.util.EnumSet.noneOf(Kind.class);
        int quiet = 0;
        for (long window = 1_000; window < 1_060; window++) {
            var asks = VillagerAsks.forTestsDraw(p, window);
            VillagerAsks.forTestsForgetPlaces(); // and a restart changes nothing
            helper.assertTrue(asks.equals(VillagerAsks.forTestsDraw(other, window)), "The same ask: " + asks);
            if (asks.isEmpty()) {
                quiet++;
                continue;
            }
            Kind k = asks.get().getKey().kind();
            BlockPos at = asks.get().getValue();
            double far = Math.hypot(at.getX() - bell.getX(), at.getZ() - bell.getZ());
            int[] ring = k == Kind.WATCH ? new int[]{0, 0} : k == Kind.FIND ? CityNeeds.LOST : CityNeeds.FETCH;
            helper.assertTrue(k != Kind.PARCEL && far >= ring[0] - 1 && far <= ring[1] + 1, asks + " lies " + far + " off");
            seen.add(k);
        }
        helper.assertTrue(quiet > 0 && quiet < 30 && seen.contains(Kind.WATCH) && seen.contains(Kind.FIND), "Some days nothing, and on others a watch or somebody lost: " + quiet + ", " + seen);
        helper.succeed();
    }

    /** Who fails them far away is thought less of once those who asked are there to hear of it. */
    @GameTest(template = "floor", batch = "villagers_ask_word", timeoutTicks = 200)
    public static void badWordWaitsForThem(GameTestHelper helper) {
        List<Villager> there = place(helper);
        ServerPlayer p = asked(helper);
        takes(helper, p, Kind.FETCH, "deep|minecraft:kelp", helper.absolutePos(new BlockPos(10, 0, 0)));
        there.forEach(Entity::discard);
        VillagerAsks.forTestsPass(p, VillagerNeeds.TIME);
        step(p, 1);
        helper.assertTrue(VillagerAsks.doing(p).isEmpty(), "Too late");
        List<Villager> back = List.of(villager(helper, -9.5, 2.5), villager(helper, -8.5, 3.5), villager(helper, -7.5, 2.5));
        helper.startSequence()
                .thenWaitUntil(() -> back.forEach(v -> stands(helper, v, p, -VillagerNeeds.LATE, "They hear of it")))
                .thenExecuteAfter(40, () -> back.forEach(v -> stands(helper, v, p, -VillagerNeeds.LATE, "Once")))
                .thenSucceed();
    }

    /** The Test menu's buttons bring villagers who ask for each thing, of whatever body. */
    @GameTest(template = "floor", batch = "villagers_ask_menu")
    public static void theTestMenuBringsEachAsk(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        place(helper).forEach(Entity::discard);
        helper.setBlock(BELL, Blocks.AIR);
        ServerPlayer p = TestPlayers.survival(helper);
        at(helper, p, 1.5, 1.5);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        var op = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        commands.execute("primordia test try villagers", op); // a hunter's body, which they fear
        Vec3 from = p.position();
        for (Kind k : Kind.values()) {
            commands.execute("primordia test villagers ask " + k.id(), op);
            ServerLevel level = helper.getLevel();
            BlockPos bell = level.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), p.blockPosition(), 48, PoiManager.Occupancy.ANY).orElseThrow();
            p.getInventory().clearContent();
            p.moveTo(bell.getX() + 0.5, bell.getY(), bell.getZ() - 1.5);
            helper.assertTrue(!rings(p, bell) && !rings(p, bell) && VillagerAsks.doing(p).filter(k::equals).isPresent(), "Heard and taken on: " + k);
            p.moveTo(from.x, from.y, from.z);
        }
        commands.execute("primordia test villagers dusk", op);
        helper.assertTrue(Math.floorMod(helper.getLevel().getDayTime(), 24_000L) == Villagers.DUSK - 400, "Nearly dusk");
        helper.getLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(240), m -> m.getTags().contains("primordia_test")).forEach(Entity::discard);
        helper.succeed();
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
