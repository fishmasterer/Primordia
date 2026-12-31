package dev.primordia.neoforge.test;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.PackAnswers.Answer;
import dev.primordia.core.companion.PackPlaces;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** A pack in a fight: its answers to wind-ups, and its places around a boss. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PackFightGameTests {
    private PackFightGameTests() {}

    /** {@link #field}, and no town of an earlier test near it: that one's builders would still be putting houses up here. */
    static void quietField(GameTestHelper helper, int r) {
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(helper.getLevel().getServer());
        BlockPos middle = helper.absolutePos(new BlockPos(3, 1, 3));
        for (var t : towns.all()) if (dev.primordia.neoforge.civ.Towns.hallOf(t).distSqr(middle) < 160 * 160) towns.remove(t.id());
        field(helper, r);
    }

    /** Open ground this far round the arena's middle. Only for a test alone in its batch: it digs into the plots beside it. */
    static void field(GameTestHelper helper, int r) {
        // Only the chunks under a test's own plot tick by themselves. They stay loaded: the next test may already hold the
        // same chunk, and letting go of it would leave that test waiting for ever.
        var level = helper.getLevel();
        BlockPos a = helper.absolutePos(new BlockPos(3 - r, 0, 3 - r)), b = helper.absolutePos(new BlockPos(3 + r, 0, 3 + r));
        ChunkPos.rangeClosed(new ChunkPos(a), new ChunkPos(b)).forEach(c -> level.setChunkForced(c.x, c.z, true));
        for (int x = 3 - r; x <= 3 + r; x++) for (int z = 3 - r; z <= 3 + r; z++) for (int y = 0; y < 5; y++)
            helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        // What an earlier test left standing higher up goes too: a camp's people are set down on the top of the ground.
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            BlockPos.MutableBlockPos at = p.mutable();
            for (int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1; top > a.getY(); top--)
                if (!level.getBlockState(at.setY(top)).isAir()) level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
    }

    static CreatureEntity creature(GameTestHelper helper, double x, double z, String... parts) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        if (parts.length > 0) g = g.withParts(List.of());
        for (String id : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow());
        c.setGenome(g);
        c.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        return c;
    }

    static CreatureEntity companion(GameTestHelper helper, ServerPlayer owner, double x, double z, String... parts) {
        CreatureEntity c = creature(helper, x, z, parts);
        c.tame(owner);
        return c;
    }

    /** A wild creature rooted to the spot, facing its target. */
    static CreatureEntity wild(GameTestHelper helper, double x, double z, CreatureEntity target) {
        CreatureEntity c = creature(helper, x, z);
        c.setNoAi(true);
        c.setTarget(target);
        return c;
    }

    static ServerPlayer owner(GameTestHelper helper, double x, double z) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new Vec3(x, 1, z)));
        return p;
    }

    /** Runs {@code wild}'s move at its target and checks, once it has struck, whether {@code c} was hurt. */
    private static void move(GameTestHelper helper, CreatureEntity wild, Kind k, CreatureEntity c, Answer expected, boolean hurt, Runnable then) {
        float before = c.getHealth();
        wild.startMoveForTest(k);
        helper.assertTrue(wild.combatPhase() == Phase.TELL, "It should wind up its " + k);
        helper.assertTrue(c.packFight().answerForTest() == expected, "Its answer to a " + k + " was " + c.packFight().answerForTest() + ", not " + expected);
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || wild.combatPhase() == Phase.TELL || wild.combatPhase() == Phase.STRIKE) return;
            done[0] = true;
            helper.assertTrue(c.getHealth() < before == hurt, "A " + k + (hurt ? " should have hurt it" : " hurt it") + ", from " + before + " to " + c.getHealth());
            then.run();
        });
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 200)
    public static void aBystanderWalksOutOfASweep(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        ServerPlayer p = owner(helper, 0.5, 6.5);
        CreatureEntity bait = companion(helper, p, 3.5, 3.2);
        bait.setNoAi(true);
        CreatureEntity by = companion(helper, p, 4.6, 3);
        move(helper, wild(helper, 3.5, 1.5, bait), Kind.GORE_SWEEP, by, Answer.STEP_OUT, false, helper::succeed);
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 200)
    public static void armouredLegsBraceButNotTwiceInARow(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = companion(helper, owner(helper, 0.5, 6.5), 3.5, 3.2, "leg_armored", "leg_armored");
        CreatureEntity by = wild(helper, 3.5, 1.5, c);
        Vec3 from = c.position();
        move(helper, by, Kind.CRUNCH, c, Answer.BRACE, false, () -> {
            helper.assertTrue(c.position().distanceTo(from) < 1.5, "It should stand its ground");
            by.resetCombatForTest();
            by.startMoveForTest(Kind.SNAP);
            helper.assertTrue(c.packFight().answerForTest() == Answer.NONE, "It can't answer again so soon");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 200)
    public static void aBraceEndsWithTheBlow(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = companion(helper, owner(helper, 0.5, 6.5), 3.5, 3.2, "leg_armored", "leg_armored");
        CreatureEntity by = wild(helper, 3.5, 1.5, c);
        int[] since = {-1};
        move(helper, by, Kind.CRUNCH, c, Answer.BRACE, false, () -> since[0] = 0);
        helper.onEachTick(() -> {
            if (since[0] < 0 || since[0]++ != 6) return;
            helper.assertTrue(by.combatPhase() == Phase.RECOVERY, "The attacker is still spent: " + by.combatPhase());
            helper.assertTrue(c.packFight().answerForTest() == Answer.NONE, "It should be back in the fight");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 200)
    public static void armouredLegsWalkOutOfAStomp(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = companion(helper, owner(helper, 0.5, 6.5), 3.5, 3.6, "leg_armored", "leg_armored");
        CreatureEntity by = wild(helper, 3.5, 1.5, c);
        by.startMoveForTest(Kind.STOMP);
        double before = c.distanceTo(by);
        helper.assertTrue(c.packFight().answerForTest() == Answer.STEP_OUT, "A red move can't be braced");
        helper.succeedWhen(() -> helper.assertTrue(c.distanceTo(by) > before + 0.8, "It should walk away"));
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 200)
    public static void sprintingLegsSidestep(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = companion(helper, owner(helper, 0.5, 6.5), 3.5, 3.2, "leg_fast", "leg_fast");
        boolean[] dodged = {false};
        helper.onEachTick(() -> dodged[0] |= c.isDodging());
        move(helper, wild(helper, 3.5, 1.5, c), Kind.CRUNCH, c, Answer.SIDESTEP, false, () -> {
            helper.assertTrue(dodged[0], "Hits should pass through it for a moment");
            helper.succeed();
        });
    }

    // ---- places ---------------------------------------------------------------------------------------------

    /** An alpha in the middle of an open field that nobody can hurt or be hurt by. */
    private static CreatureEntity boss(GameTestHelper helper) {
        CreatureEntity boss = creature(helper, 3.5, 3.5);
        boss.setRank(Rank.ALPHA);
        boss.setNoAi(true);
        boss.setInvulnerable(true);
        return boss;
    }

    @GameTest(template = "floor", batch = "packfront", timeoutTicks = 300)
    public static void aBruiserStandsBetweenTheBossAndYou(GameTestHelper helper) {
        field(helper, 9);
        CreatureEntity boss = boss(helper);
        ServerPlayer p = owner(helper, 3.5, 10.5);
        CreatureEntity c = companion(helper, p, 3.5, -1.5);
        c.packFight().placeForTest(Place.FRONT);
        helper.onEachTick(() -> { if (c.getTarget() != boss) c.setTarget(boss); });
        helper.succeedWhen(() -> {
            double off = PackPlaces.apart(c.getX() - boss.getX(), c.getZ() - boss.getZ(), p.getX() - boss.getX(), p.getZ() - boss.getZ());
            helper.assertTrue(off <= PackPlaces.FRONT_OFF && c.distanceTo(boss) < 4, "It is " + off + " degrees off and " + c.distanceTo(boss) + " blocks away");
        });
    }

    @GameTest(template = "floor", batch = "packcircle", timeoutTicks = 400)
    public static void aRunnerCirclesAndGoesInWhenItIsOpen(GameTestHelper helper) {
        field(helper, 9);
        CreatureEntity boss = boss(helper);
        CreatureEntity c = companion(helper, owner(helper, 3.5, 10.5), 3.5, 9);
        c.packFight().placeForTest(Place.CIRCLE);
        double[] seen = {99, 0, 0, Double.NaN};
        helper.onEachTick(() -> {
            if (c.getTarget() != boss) c.setTarget(boss);
            double gap = c.distanceTo(boss) - (c.getBbWidth() + boss.getBbWidth()) / 2, yaw = Math.toDegrees(Math.atan2(c.getX() - boss.getX(), c.getZ() - boss.getZ()));
            long t = helper.getTick();
            if (t >= 60 && t < 200) {
                seen[0] = Math.min(seen[0], gap);
                seen[1] = Math.max(seen[1], gap);
                if (!Double.isNaN(seen[3])) seen[2] += Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - seen[3]));
                seen[3] = yaw;
            }
            if (t == 200) {
                helper.assertTrue(seen[0] > PackPlaces.CIRCLE_MIN - 1.5 && seen[1] < PackPlaces.CIRCLE_MAX + 1.5, "It circled " + seen[0] + " to " + seen[1] + " blocks off");
                helper.assertTrue(seen[2] > 90, "It should go round, went " + seen[2] + " degrees");
                boss.stunForTest(100);
            }
            if (t > 200 && gap < 2) helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "packfar", timeoutTicks = 300)
    public static void aHealerStandsFarOutAndOutOfSight(GameTestHelper helper) {
        field(helper, 12);
        CreatureEntity boss = boss(helper);
        CreatureEntity c = companion(helper, owner(helper, 3.5, 10.5), 3.5, 8);
        c.packFight().placeForTest(Place.FAR);
        // A wall to stand behind.
        for (int x = 1; x <= 6; x++) for (int y = 1; y < 4; y++) helper.setBlock(new BlockPos(x, y, 11), Blocks.STONE);
        helper.onEachTick(() -> { if (c.getTarget() != boss) c.setTarget(boss); });
        helper.succeedWhen(() -> {
            helper.assertTrue(c.distanceTo(boss) > PackPlaces.FAR - 2, "It is " + c.distanceTo(boss) + " blocks away");
            helper.assertTrue(!boss.hasLineOfSight(c), "The boss can see it");
        });
    }

    @GameTest(template = "floor", batch = "packpatient", timeoutTicks = 300)
    public static void aHealerGoesToAHurtOwner(GameTestHelper helper) {
        field(helper, 14);
        CreatureEntity boss = boss(helper);
        ServerPlayer p = owner(helper, 3.5, 14.5);
        p.setHealth(p.getMaxHealth() / 2);
        CreatureEntity c = companion(helper, p, 3.5, -4);
        c.packFight().placeForTest(Place.FAR);
        helper.onEachTick(() -> { if (c.getTarget() != boss) c.setTarget(boss); });
        helper.succeedWhen(() -> helper.assertTrue(c.distanceTo(p) <= PackPlaces.PATIENT_NEAR + 0.5, "It is " + c.distanceTo(p) + " blocks from its patient"));
    }

    @GameTest(template = "floor", batch = "packfight", timeoutTicks = 100)
    public static void ordinaryCreaturesAreFoughtAsBefore(GameTestHelper helper) {
        CreatureGameTests.clearArena(helper);
        CreatureEntity c = companion(helper, owner(helper, 0.5, 6.5), 3.5, 5);
        CreatureEntity prey = wild(helper, 3.5, 1.5, null);
        c.packFight().placeForTest(Place.CIRCLE);
        float before = prey.getHealth();
        c.setTarget(prey);
        helper.succeedWhen(() -> helper.assertTrue(prey.getHealth() < before, "It should go straight in"));
    }

    /** On the Hunt order a companion notices a monster as far off as its own senses reach, and further by night with night eyes. */
    @GameTest(template = "floor", batch = "hunt_sharp", timeoutTicks = 200)
    public static void aSharpSensedHunterNoticesFromAfar(GameTestHelper helper) { notices(helper, "eyes_compound", 14, false, true); }

    @GameTest(template = "floor", batch = "hunt_plain", timeoutTicks = 200)
    public static void aPlainHunterDoesNot(GameTestHelper helper) { notices(helper, "eyes_basic", 14, false, false); }

    @GameTest(template = "floor", batch = "hunt_day", timeoutTicks = 200)
    public static void nightEyesSeeNoFurtherByDay(GameTestHelper helper) { notices(helper, "eyes_slit", 18, false, false); }

    @GameTest(template = "floor", batch = "hunt_night", timeoutTicks = 200)
    public static void nightEyesSeeFurtherByNight(GameTestHelper helper) { notices(helper, "eyes_slit", 18, true, true); }

    private static void notices(GameTestHelper helper, String eyes, double away, boolean night, boolean does) {
        field(helper, 24);
        var level = helper.getLevel();
        long time = level.getDayTime();
        level.setDayTime(night ? 18000 : 6000);
        level.updateSkyBrightness();
        ServerPlayer p = CreatureGameTests.playerNear(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, -9)));
        CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        pet.moveTo(helper.absoluteVec(new Vec3(3, 1, -8)));
        var body = Presets.ALL.get("starter").apply(p.getUUID());
        body = body.withParts(body.parts().stream().filter(x -> !x.partId().contains("eyes")).toList());
        pet.setGenome(GenomeEdits.addPart(body, PartDataLoader.INSTANCE.get("primordia:" + eyes).orElseThrow()));
        pet.tame(p);
        pet.setOrder(dev.primordia.core.companion.Order.HUNT);
        var husk = helper.spawn(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoAi(true);
        husk.moveTo(helper.absoluteVec(new Vec3(3, 1, -8 + away)));
        boolean[] noticed = {false};
        helper.onEachTick(() -> {
            // Held where it is, so that only its senses count and not where it strolls.
            if (!noticed[0]) pet.moveTo(helper.absoluteVec(new Vec3(3, 1, -8)));
            noticed[0] |= pet.getTarget() == husk;
        });
        helper.runAfterDelay(120, () -> {
            level.setDayTime(time);
            level.updateSkyBrightness();
            helper.assertTrue(noticed[0] == does, eyes + " at " + away + " blocks: noticed " + noticed[0] + ", senses " + pet.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE));
            helper.succeed();
        });
    }

    /** Behind a wall, where eyes don't reach and ears do. */
    @GameTest(template = "floor", batch = "sense_ears", timeoutTicks = 200)
    public static void earsNoticeWhatIsBeyondAWall(GameTestHelper helper) { stares(helper, "ears_long", true, false, true); }

    @GameTest(template = "floor", batch = "sense_eyes_wall", timeoutTicks = 200)
    public static void eyesDoNotSeeThroughAWall(GameTestHelper helper) { stares(helper, "eyes_compound", true, false, false); }

    @GameTest(template = "floor", batch = "sense_eyes", timeoutTicks = 200)
    public static void eyesNoticeWhatIsBehindTheOwner(GameTestHelper helper) { stares(helper, "eyes_basic", false, false, true); }

    @GameTest(template = "floor", batch = "sense_dark", timeoutTicks = 200)
    public static void plainEyesMissItInTheDark(GameTestHelper helper) { stares(helper, "eyes_basic", false, true, false); }

    @GameTest(template = "floor", batch = "sense_night", timeoutTicks = 200)
    public static void nightEyesNoticeItInTheDark(GameTestHelper helper) { stares(helper, "eyes_slit", false, true, true); }

    /** Two companions stand by an owner who looks the other way, with a husk 9 blocks behind them. */
    private static void stares(GameTestHelper helper, String sense, boolean wall, boolean night, boolean does) {
        field(helper, 24);
        var level = helper.getLevel();
        long time = level.getDayTime();
        level.setDayTime(night ? 18000 : 6000);
        level.updateSkyBrightness();
        ServerPlayer p = CreatureGameTests.playerNear(helper);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 0)));
        p.setYRot(180);
        p.setYHeadRot(180);
        List<CreatureEntity> pack = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            CreatureEntity pet = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
            pet.moveTo(helper.absoluteVec(new Vec3(1.5 + 3 * i, 1, 2)));
            var body = Presets.ALL.get("starter").apply(p.getUUID());
            body = body.withParts(body.parts().stream().filter(x -> !x.partId().contains("eyes") && !x.partId().contains("ears") && !x.partId().contains("antennae")).toList());
            pet.setGenome(GenomeEdits.addPart(body, PartDataLoader.INSTANCE.get("primordia:" + sense).orElseThrow()));
            pet.tame(p);
            pet.setYRot(0);
            pet.setYBodyRot(0);
            pack.add(pet);
        }
        var husk = helper.spawn(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoAi(true);
        husk.moveTo(helper.absoluteVec(new Vec3(3, 1, 10)));
        if (wall) for (int x = -5; x <= 11; x++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        int[] cues = {0}, most = {0};
        boolean[] was = {false}, looked = {false};
        helper.onEachTick(() -> {
            // Held where they stand, and turned that way, until one of them has noticed: one that strolled nearer would see it after all.
            long alert = pack.stream().filter(c -> WildSpawnGameTests.running(c).contains("AlertGoal")).count();
            if (cues[0] == 0 && alert == 0) for (int i = 0; i < pack.size(); i++) {
                Vec3 at = helper.absoluteVec(new Vec3(1.5 + 3 * i, 1, 2));
                pack.get(i).setPos(at.x, pack.get(i).getY(), at.z);
                pack.get(i).setYBodyRot(0);
            }
            if (helper.getTick() > 4 && helper.getTick() % 20 == 0) dev.primordia.neoforge.entity.PackSenses.tick(p);
            most[0] = (int) Math.max(most[0], alert);
            if (alert > 0 && !was[0]) cues[0]++;
            was[0] = alert > 0;
            for (CreatureEntity c : pack) if (alert > 0 && WildSpawnGameTests.running(c).contains("AlertGoal"))
                looked[0] |= Vec3.directionFromRotation(0, c.getYHeadRot()).dot(husk.position().subtract(c.position()).normalize()) > 0.9 && c.getNavigation().isDone();
        });
        helper.runAfterDelay(170, () -> {
            level.setDayTime(time);
            level.updateSkyBrightness();
            String how = sense + ": cues " + cues[0] + ", at once " + most[0] + ", looked at it " + looked[0];
            if (does) helper.assertTrue(cues[0] == 1 && most[0] == 1 && looked[0], "One of them, once, stares at it: " + how);
            else helper.assertTrue(cues[0] == 0, "They can't notice it: " + how);
            helper.succeed();
        });
    }
}
