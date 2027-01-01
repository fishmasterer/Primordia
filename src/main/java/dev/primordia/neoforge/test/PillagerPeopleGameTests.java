package dev.primordia.neoforge.test;

import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.people.Pillagers;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.vanilla.MonsterReads;
import dev.primordia.neoforge.vanilla.PillagerPeople;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PathfindToRaidGoal;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.AbstractIllager.IllagerArmPose;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * Minecraft's pillagers reading a player's body (docs/pillagers.md). Each test is a batch of its own, as pillagers go for any player they
 * see and are one patrol within 32 blocks. The players never move by themselves. Health is set outright, as parts may be tuned.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PillagerPeopleGameTests {
    private PillagerPeopleGameTests() {}

    private static final int BIG = 45, SMALL = 20, ROOM = 26;
    private static final int RIVAL = Pillagers.Sees.RIVAL.start, PREY = Pillagers.Sees.PREY.start;
    private static final String MEAT = "primordia:mouth_fangs", PLANTS = "primordia:mouth_grazer", HORNS = "primordia:ravager_horns";

    /** Open ground in the morning, and nobody of an earlier test. */
    private static void open(GameTestHelper helper) {
        BlockPos.betweenClosed(-ROOM, 0, -ROOM, ROOM, 6, ROOM).forEach(at -> {
            if (!at.equals(BlockPos.ZERO) && !helper.getBlockState(at).isAir()) helper.setBlock(at, Blocks.AIR);
        });
        ServerLevel level = helper.getLevel();
        level.getEntitiesOfClass(Mob.class, helper.getBounds().inflate(120), m -> m instanceof Raider || m instanceof Villager || m instanceof IronGolem).forEach(Entity::discard);
        level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 1_000);
    }

    /** A player in survival with a creature body that has this mouth alone, near one corner. */
    private static ServerPlayer body(GameTestHelper helper, int health, String mouth, String... parts) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        var g = Presets.ALL.get("starter").apply(p.getUUID());
        for (int i = g.parts().size() - 1; i >= 0; i--)
            if (PartDataLoader.INSTANCE.get(g.parts().get(i).partId()).orElseThrow().slot().is(PartSlot.MOUTH)) g = GenomeEdits.removePart(g, i);
        g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(mouth).orElseThrow());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(part).orElseThrow());
        Forms.set(p, Optional.of(g));
        health(p, health);
        p.getInventory().clearContent(); // a new player has a journal in hand
        at(helper, p, 1.5, 1.5);
        helper.assertTrue(Forms.diet(p) == (mouth.equals(MEAT) ? Diet.CARNIVORE : Diet.HERBIVORE) && p.getMaxHealth() == health, "The body is as asked: " + Forms.diet(p) + ", " + p.getMaxHealth());
        return p;
    }

    private static void health(ServerPlayer p, int health) {
        for (var set : java.util.Map.of(Attributes.MAX_HEALTH, (double) health, Attributes.SCALE, 1.0).entrySet()) {
            var a = p.getAttribute(set.getKey());
            a.setBaseValue(a.getBaseValue() + set.getValue() - a.getValue());
        }
        p.setHealth(p.getMaxHealth());
    }

    private static void at(GameTestHelper helper, Entity e, double x, double z) {
        Vec3 to = helper.absoluteVec(new Vec3(x + 1, 0, z + 1));
        e.moveTo(to.x, to.y, to.z, 0, 0);
    }

    /** One of a patrol, made as Minecraft makes them: the first of one has the banner. */
    private static Pillager pillager(GameTestHelper helper, boolean captain, double x, double z) {
        ServerLevel level = helper.getLevel();
        Pillager m = EntityType.PILLAGER.create(level);
        if (captain) m.setPatrolLeader(true);
        at(helper, m, x, z);
        m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), MobSpawnType.PATROL, null);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        helper.assertTrue(m.isCaptain() == captain, "The banner is the captain's");
        return m;
    }

    private static boolean running(Mob m, Class<? extends Goal> goal) {
        return m.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.isRunning() && goal.isInstance(g.getGoal()));
    }

    private static boolean hurt(ServerPlayer p) { return p.getHealth() < p.getMaxHealth(); }

    private static void stands(GameTestHelper helper, ServerPlayer p, int with, String what) {
        helper.assertTrue(PillagerPeople.standing(p) == with, what + ": " + PillagerPeople.standing(p) + ", not " + with);
    }

    private static void strike(ServerPlayer p, Mob m, float damage) {
        m.invulnerableTime = 0;
        m.hurt(p.damageSources().playerAttack(p), damage);
    }

    /** What they can bring down they shoot at on sight. */
    @GameTest(template = "floor", batch = "pillagers_prey", timeoutTicks = 500)
    public static void aSmallBodyIsAttackedAsInMinecraft(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, SMALL, MEAT);
        Pillager m = pillager(helper, false, 8.5, 8.5);
        helper.onEachTick(() -> helper.assertFalse(running(m, PillagerPeople.HoldOff.class), "It doesn't hold back"));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(hurt(p), "It shoots"))
                .thenExecute(() -> {
                    helper.assertTrue(PillagerPeople.band(p) == Band.HOSTILE, "Hostile");
                    stands(helper, p, PREY, "Being shot at costs nothing");
                })
                .thenSucceed();
    }

    /** They stop before what they can't bring down, whatever it eats, face it with their crossbows down and do nothing. */
    @GameTest(template = "floor", batch = "pillagers_wary", timeoutTicks = 400)
    public static void aBigBodyIsHeldBackFrom(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT), grazer = body(helper, BIG, PLANTS);
        Pillager captain = pillager(helper, true, 9.5, 9.5), other = pillager(helper, false, 5.5, 5.5);
        helper.onEachTick(() -> {
            helper.assertTrue(captain.getTarget() == null && other.getTarget() == null, "They go for nobody");
            helper.assertFalse(hurt(p) || hurt(grazer), "And hurt nobody");
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(captain, PillagerPeople.HoldOff.class) && running(other, PillagerPeople.HoldOff.class), "They stop"))
                .thenExecuteAfter(100, () -> {
                    helper.assertTrue(PillagerPeople.band(p) == Band.WARY && PillagerPeople.band(grazer) == Band.WARY, "Wary of both");
                    stands(helper, p, RIVAL, "A meat-eater is a rival");
                    stands(helper, grazer, Pillagers.Sees.BIG.start, "A grazer is only big");
                    helper.assertTrue(captain.getArmPose() == IllagerArmPose.NEUTRAL && other.getArmPose() == IllagerArmPose.NEUTRAL, "Crossbows down");
                    helper.assertTrue(other.distanceTo(p) > 5.5 && other.distanceTo(p) < 12, "It keeps its distance: " + other.distanceTo(p));
                    double off = Math.abs(net.minecraft.util.Mth.wrapDegrees(captain.getYHeadRot() - Math.toDegrees(Math.atan2(captain.getX() - p.getX(), p.getZ() - captain.getZ()))));
                    helper.assertTrue(off < 20, "It faces the player: off by " + off);
                    at(helper, p, 1.5 - 24, 1.5 - 24);
                    at(helper, grazer, 1.5 - 24, 1.5 - 24);
                })
                .thenWaitUntil(() -> helper.assertTrue(!running(captain, PillagerPeople.HoldOff.class) && captain.getArmPose() == IllagerArmPose.CROSSBOW_HOLD, "With nobody there they go on, crossbows up"))
                .thenSucceed();
    }

    /** One blow, and all of them fight. */
    @GameTest(template = "floor", batch = "pillagers_struck", timeoutTicks = 500)
    public static void aBlowEndsTheHoldingBack(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager captain = pillager(helper, true, 9.5, 9.5), other = pillager(helper, false, 7.5, 7.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(captain, PillagerPeople.HoldOff.class) && running(other, PillagerPeople.HoldOff.class), "They hold back"))
                .thenExecute(() -> {
                    strike(p, other, 1);
                    helper.assertTrue(captain.getTarget() == p && other.getTarget() == p, "Both go for the player");
                    stands(helper, p, RIVAL + Pillagers.HIT, "It costs a little");
                    strike(p, other, 1);
                    stands(helper, p, RIVAL + Pillagers.HIT, "Once in one fight");
                })
                .thenWaitUntil(() -> helper.assertTrue(hurt(p), "They shoot"))
                .thenExecute(() -> {
                    strike(p, other, 100);
                    helper.assertFalse(other.isAlive(), "It dies");
                    stands(helper, p, RIVAL + Pillagers.HIT + Pillagers.KILL, "A killing costs more");
                    strike(p, captain, 100);
                    stands(helper, p, RIVAL + Pillagers.HIT + Pillagers.KILL + Pillagers.KILL_CAPTAIN, "A captain's most");
                    helper.assertTrue(PillagerPeople.band(p) == Band.HOSTILE, "Hostile now");
                })
                .thenSucceed();
    }

    /** Near their captain a player has three seconds to leave. */
    @GameTest(template = "floor", batch = "pillagers_close", timeoutTicks = 400)
    public static void tooCloseToTheCaptainTheyAttack(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager captain = pillager(helper, true, 9.5, 9.5), other = pillager(helper, false, 9.5, 11.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(captain, PillagerPeople.HoldOff.class), "They hold back"))
                .thenExecute(() -> p.moveTo(captain.getX() - 3, captain.getY(), captain.getZ()))
                .thenExecuteFor(Pillagers.WARNING - 2, () -> helper.assertTrue(captain.getTarget() == null && other.getTarget() == null, "They only warn"))
                .thenWaitUntil(() -> helper.assertTrue(captain.getTarget() == p && other.getTarget() == p, "Then they attack"))
                .thenExecute(() -> stands(helper, p, RIVAL, "Which costs no standing"))
                .thenSucceed();
    }

    /** In their tower it is the same, and who lives in a mansion doesn't read bodies. The structures are a block each, for the length of the test. */
    @GameTest(template = "floor", batch = "pillagers_tower", timeoutTicks = 400)
    public static void insideTheirTowerTheyAttack(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager m = pillager(helper, false, 9.5, 9.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(m, PillagerPeople.HoldOff.class), "It holds back"))
                .thenExecuteFor(80, () -> helper.assertTrue(m.getTarget() == null, "Outside it does nothing"))
                .thenExecute(() -> stand(helper, BuiltinStructures.PILLAGER_OUTPOST, p.blockPosition()))
                .thenExecuteFor(Pillagers.WARNING - 2, () -> helper.assertTrue(m.getTarget() == null, "It only warns"))
                .thenWaitUntil(() -> helper.assertTrue(m.getTarget() == p, "Then it attacks"))
                .thenExecute(() -> {
                    clear(helper, p.blockPosition());
                    Vec3 home = helper.absoluteVec(new Vec3(4.5, 0, 12.5));
                    stand(helper, BuiltinStructures.WOODLAND_MANSION, BlockPos.containing(home));
                    Pillager inside = pillager(helper, false, 3.5, 11.5);
                    helper.assertFalse(PillagerPeople.isOne(inside), "One at home in a mansion is Minecraft's: " + inside.blockPosition() + ", " + BlockPos.containing(home));
                    clear(helper, BlockPos.containing(home));
                })
                .thenSucceed();
    }

    private static void stand(GameTestHelper helper, ResourceKey<Structure> which, BlockPos at) {
        Structure s = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(which);
        ChunkPos chunk = new ChunkPos(at);
        StructurePiece piece = new BuriedTreasurePieces.BuriedTreasurePiece(at);
        var c = helper.getLevel().getChunk(chunk.x, chunk.z);
        c.setStartForStructure(s, new StructureStart(s, chunk, 0, new PiecesContainer(List.of(piece))));
        c.addReferenceForStructure(s, chunk.toLong());
    }

    private static void clear(GameTestHelper helper, BlockPos at) {
        var c = helper.getLevel().getChunkAt(at);
        c.setAllStarts(java.util.Map.of());
        c.setAllReferences(new java.util.HashMap<>());
    }

    /** The captain fights alone, yields without dying, and is let be. They are Neutral then, and it is once a day. */
    @GameTest(template = "floor", batch = "pillagers_won", timeoutTicks = 400)
    public static void beatingTheCaptainWinsThemOver(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager captain = pillager(helper, true, 3.5, 3.5), other = pillager(helper, false, 9.5, 9.5);
        captain.setHealth(7);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(captain, PillagerPeople.HoldOff.class) && running(other, PillagerPeople.HoldOff.class), "They hold back"))
                .thenExecute(() -> {
                    p.interactOn(other, InteractionHand.MAIN_HAND);
                    helper.assertFalse(PillagerPeople.fightForTest(p), "Only the captain answers");
                    p.interactOn(captain, InteractionHand.MAIN_HAND);
                    helper.assertTrue(PillagerPeople.fightForTest(p) && captain.getTarget() == p, "He takes the player up on it");
                    helper.assertTrue(captain.getHealth() == captain.getMaxHealth(), "Rested");
                })
                .thenWaitUntil(() -> helper.assertTrue(hurt(p), "He fights"))
                .thenExecute(() -> {
                    helper.assertTrue(other.getTarget() == null && running(other, PillagerPeople.HoldOff.class), "The other looks on");
                    var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(12, 0, 2));
                    captain.invulnerableTime = 0;
                    captain.hurt(p.damageSources().mobAttack(zombie), 5);
                    zombie.discard();
                    helper.assertTrue(captain.getHealth() == captain.getMaxHealth(), "Nobody else's blow lands");
                    strike(p, captain, 100);
                    helper.assertTrue(captain.isAlive() && captain.getHealth() == captain.getMaxHealth() * Pillagers.YIELDS, "He is beaten and not killed: " + captain.getHealth());
                })
                .thenWaitUntil(() -> helper.assertFalse(PillagerPeople.fightForTest(p), "He yields"))
                .thenExecute(() -> {
                    helper.assertTrue(PillagerPeople.band(p) == Band.NEUTRAL, "A band up: " + PillagerPeople.band(p));
                    stands(helper, p, RIVAL + Pillagers.WIN, "By what a win is worth");
                    strike(p, captain, 100);
                    helper.assertTrue(captain.isAlive() && captain.getHealth() == captain.getMaxHealth() * Pillagers.YIELDS, "A blow too many does nothing");
                    helper.assertFalse(p.hasEffect(net.minecraft.world.effect.MobEffects.BAD_OMEN), "No Bad Omen");
                })
                .thenIdle(4)
                .thenExecuteFor(60, () -> helper.assertTrue(captain.getTarget() == null && other.getTarget() == null && !running(other, PillagerPeople.HoldOff.class), "They take no more notice"))
                .thenExecute(() -> {
                    p.setHealth(p.getMaxHealth());
                    p.interactOn(captain, InteractionHand.MAIN_HAND);
                    helper.assertFalse(PillagerPeople.fightForTest(p), "Once a day");
                })
                .thenSucceed();
    }

    /** Beaten, or too far away, a player has lost, and nothing more. */
    @GameTest(template = "floor", batch = "pillagers_lost", timeoutTicks = 400)
    public static void losingToTheCaptainCostsNothing(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT), runner = body(helper, BIG, MEAT);
        at(helper, runner, 20, 20);
        Pillager captain = pillager(helper, true, 3.5, 3.5), second = pillager(helper, true, 18, 18);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(running(captain, PillagerPeople.HoldOff.class) && running(second, PillagerPeople.HoldOff.class), "They hold back"))
                .thenExecute(() -> {
                    p.interactOn(captain, InteractionHand.MAIN_HAND);
                    runner.interactOn(second, InteractionHand.MAIN_HAND);
                    helper.assertTrue(PillagerPeople.fightForTest(p) && PillagerPeople.fightForTest(runner), "Both fight");
                    p.invulnerableTime = 0;
                    p.hurt(p.damageSources().mobAttack(captain), 1000);
                    helper.assertTrue(p.isAlive() && !Forms.isDowned(p) && p.getHealth() == p.getMaxHealth() * Pillagers.YIELDS, "Beaten and not killed: " + p.getHealth());
                    at(helper, runner, -14, -14);
                })
                .thenWaitUntil(() -> helper.assertFalse(PillagerPeople.fightForTest(p) || PillagerPeople.fightForTest(runner), "It is over"))
                .thenExecute(() -> {
                    stands(helper, p, RIVAL, "Nothing lost by the beaten");
                    stands(helper, runner, RIVAL, "Nor by who fled");
                })
                .thenExecuteFor(40, () -> helper.assertTrue(captain.getTarget() == null && second.getTarget() == null, "They let both go"))
                .thenExecute(() -> {
                    p.setHealth(p.getMaxHealth());
                    p.interactOn(captain, InteractionHand.MAIN_HAND);
                    helper.assertFalse(PillagerPeople.fightForTest(p), "Once a day");
                })
                .thenSucceed();
    }

    /** A Flare sends off even a patrol that hunts the player, if they have its strongest one's health. */
    @GameTest(template = "floor", batch = "pillagers_flare", timeoutTicks = 500)
    public static void aFlareSendsAPatrolOff(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, 30, MEAT, "primordia:detail_crest");
        Social.setStance(p, true);
        Pillager captain = pillager(helper, true, 7, 5), other = pillager(helper, false, 5, 7);
        BlockPos was = captain.blockPosition().offset(-30, 0, -30);
        captain.setPatrolTarget(was);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(captain.getTarget() == p || other.getTarget() == p, "They hunt the player"))
                .thenExecute(() -> {
                    health(p, 23);
                    PillagerPeople.frighten(p, 8);
                    helper.assertTrue(captain.getTarget() == p || other.getTarget() == p, "A body of 23 health frightens nobody");
                    health(p, 30);
                    helper.assertTrue(Social.useDisplay(p, Display.FLARE), "A crest can Flare");
                    helper.assertTrue(captain.getTarget() == null && other.getTarget() == null, "They let go");
                    helper.assertTrue(captain.getPatrolTarget().distSqr(p.blockPosition()) > 300 * 300, "And the patrol goes elsewhere: " + captain.getPatrolTarget());
                })
                .thenExecuteFor(100, () -> helper.assertTrue(captain.getTarget() == null && other.getTarget() == null, "They don't turn round"))
                .thenWaitUntil(() -> helper.assertTrue(captain.distanceTo(p) > 20 && other.distanceTo(p) > 20, "They run: " + captain.distanceTo(p) + ", " + other.distanceTo(p)))
                .thenExecute(() -> {
                    stands(helper, p, PREY, "Standing is as it was");
                    Social.setStance(p, false);
                })
                .thenSucceed();
    }

    /** Four gifts of raw meat count in a day, and none while they are Hostile. */
    @GameTest(template = "floor", batch = "pillagers_gifts", timeoutTicks = 200)
    public static void aGiftIsRawMeat(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT), prey = body(helper, SMALL, PLANTS);
        Pillager m = pillager(helper, false, 2.5, 2.5);
        ItemStack meat = new ItemStack(Items.BEEF, 8), cooked = new ItemStack(Items.COOKED_BEEF, 2);
        p.setShiftKeyDown(true);
        p.setItemInHand(InteractionHand.MAIN_HAND, cooked);
        p.interactOn(m, InteractionHand.MAIN_HAND);
        helper.assertTrue(cooked.getCount() == 2, "Cooked meat is no gift");
        p.setItemInHand(InteractionHand.MAIN_HAND, meat);
        for (int i = 1; i <= Pillagers.GIFTS_A_DAY; i++) {
            p.interactOn(m, InteractionHand.MAIN_HAND);
            stands(helper, p, RIVAL + i * Pillagers.GIFT, "Gift " + i);
            helper.assertTrue(meat.getCount() == 8 - i, "It took one: " + meat);
        }
        p.interactOn(pillager(helper, false, 2.5, 1.5), InteractionHand.MAIN_HAND);
        stands(helper, p, RIVAL + Pillagers.GIFTS_A_DAY * Pillagers.GIFT, "The fifth is too much, for another as well");
        helper.assertTrue(meat.getCount() == 8 - Pillagers.GIFTS_A_DAY, "And stays in the hand: " + meat);
        ItemStack bribe = new ItemStack(Items.BEEF, 2);
        prey.setShiftKeyDown(true);
        prey.setItemInHand(InteractionHand.MAIN_HAND, bribe);
        prey.interactOn(m, InteractionHand.MAIN_HAND);
        helper.assertTrue(bribe.getCount() == 2, "The Hostile take nothing");
        stands(helper, prey, PREY, "And think no better of it");
        helper.succeed();
    }

    /** Allied, two of them teach the horns. With villagers for friends nobody is more than Wary. */
    @GameTest(template = "floor", batch = "pillagers_villagers", timeoutTicks = 300)
    public static void aFriendOfVillagersIsWaryAtBest(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Villager v = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(-4, 0, -4));
        v.setInvulnerable(true); // the pillagers are after it
        v.getGossips().add(p.getUUID(), GossipType.MAJOR_POSITIVE, 20);
        Pillager captain = pillager(helper, true, 4, 4), other = pillager(helper, false, 9.5, 9.5);
        PillagerPeople.earn(p, 200, false);
        helper.assertTrue(PillagerPeople.bandForTest(p) == Band.WARY, "Wary at best");
        stands(helper, p, 100, "Though they earned more");
        helper.startSequence()
                .thenExecuteAfter(45, () -> {
                    helper.assertFalse(Evolution.get(p).unlockedParts().contains(HORNS), "They teach nothing");
                    PillagerPeople.settle(p);
                    p.interactOn(captain, InteractionHand.MAIN_HAND);
                    helper.assertFalse(PillagerPeople.fightForTest(p), "And the captain won't fight");
                    v.discard();
                })
                .thenWaitUntil(() -> helper.assertTrue(PillagerPeople.band(p) == Band.ALLIED, "Without them it counts"))
                .thenWaitUntil(() -> helper.assertTrue(Evolution.get(p).unlockedParts().contains(HORNS), "The Allied teach the horns"))
                .thenExecute(() -> {
                    helper.assertTrue(captain.getTarget() != p && other.getTarget() != p, "And leave the player alone");
                    p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE, 200));
                    helper.assertTrue(PillagerPeople.bandForTest(p) == Band.WARY, "A hero of villagers is as good as their friend");
                })
                .thenSucceed();
    }

    /** Off, a big body is shot at like a human, raw meat is only meat and a captain has nothing to settle. */
    @GameTest(template = "floor", batch = "pillagers_off", timeoutTicks = 500)
    public static void withTheSettingOffPillagersAttackEverybody(GameTestHelper helper) {
        open(helper);
        PrimordiaConfig.PILLAGERS_READ_BODIES.set(false);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager captain = pillager(helper, true, 3.5, 3.5);
        var axe = helper.spawn(EntityType.VINDICATOR, new BlockPos(8, 0, 8));
        ItemStack meat = new ItemStack(Items.BEEF, 2);
        p.interactOn(captain, InteractionHand.MAIN_HAND);
        helper.assertFalse(PillagerPeople.fightForTest(p), "No fight of his own");
        p.setItemInHand(InteractionHand.MAIN_HAND, meat);
        p.setShiftKeyDown(true);
        p.interactOn(captain, InteractionHand.MAIN_HAND);
        helper.assertTrue(meat.getCount() == 2, "No gift");
        helper.onEachTick(() -> helper.assertFalse(running(captain, PillagerPeople.HoldOff.class) || running(axe, PillagerPeople.HoldOff.class) || running(axe, MonsterReads.HoldBack.class), "Nobody holds back"));
        helper.succeedWhen(() -> {
            helper.assertTrue(hurt(p) && captain.getTarget() == p, "They attack");
            PrimordiaConfig.PILLAGERS_READ_BODIES.set(true); // here for a repeated run, whose batches have other names
        });
    }

    @AfterBatch(batch = "pillagers_off")
    public static void theSettingIsOnAgain(ServerLevel level) { PrimordiaConfig.PILLAGERS_READ_BODIES.set(true); }

    /** A raider whose raid goes on has no eye for bodies, and nothing done to it counts. */
    @GameTest(template = "floor", batch = "pillagers_raid", timeoutTicks = 500)
    public static void aRaiderIsMinecrafts(GameTestHelper helper) {
        open(helper);
        ServerPlayer p = body(helper, BIG, MEAT);
        Pillager m = pillager(helper, true, 3.5, 3.5);
        m.setCurrentRaid(new Raid(-77, helper.getLevel(), m.blockPosition()));
        m.goalSelector.removeAllGoals(g -> g instanceof PathfindToRaidGoal); // it would look for a village and nothing else
        helper.assertTrue(m.hasActiveRaid() && !PillagerPeople.isOne(m), "It raids");
        p.interactOn(m, InteractionHand.MAIN_HAND);
        helper.assertFalse(PillagerPeople.fightForTest(p), "It settles nothing");
        helper.onEachTick(() -> helper.assertFalse(running(m, PillagerPeople.HoldOff.class), "It doesn't hold back"));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(hurt(p), "It shoots"))
                .thenExecute(() -> {
                    strike(p, m, 1);
                    stands(helper, p, RIVAL, "Nobody minds the blow");
                    m.setCurrentRaid(null);
                })
                .thenSucceed();
    }

    /** The Test menu's body is a rival to pillagers, and its button brings them. */
    @GameTest(template = "floor", batch = "pillagers_menu")
    public static void theTestMenuBringsPillagers(GameTestHelper helper) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        open(helper);
        ServerPlayer p = TestPlayers.survival(helper);
        at(helper, p, 1.5, 1.5);
        var commands = helper.getLevel().getServer().getCommands().getDispatcher();
        var op = p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        commands.execute("primordia test try pillagers", op);
        helper.assertTrue(Pillagers.sees(Forms.diet(p), p.getMaxHealth()) == Pillagers.Sees.RIVAL, "A rival: " + Forms.diet(p) + ", " + p.getMaxHealth());
        helper.assertTrue(Social.power(p, Display.FLARE) > 0, "It can Flare");
        commands.execute("primordia test pillagers", op);
        var came = helper.getLevel().getEntitiesOfClass(Raider.class, p.getBoundingBox().inflate(60), m -> m.getTags().contains("primordia_test"));
        helper.assertTrue(came.size() == 4 && came.stream().filter(Raider::isCaptain).count() == 1, "A captain and three, and not those from before: " + came);
        commands.execute("primordia test pillagers allied", op);
        helper.assertTrue(PillagerPeople.bandForTest(p) == Band.ALLIED, "Allied");
        came.forEach(Mob::discard);
        helper.succeed();
    }
}
