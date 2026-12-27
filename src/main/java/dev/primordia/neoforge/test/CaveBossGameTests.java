package dev.primordia.neoforge.test;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.progress.StageGoals.Rank;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Arenas;
import dev.primordia.neoforge.progress.Giants;
import dev.primordia.neoforge.test.BossStuckGameTests.Arena;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The Nightbellow in its hall ({@code HallArena}), and the Burrowing Giant. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CaveBossGameTests {
    private CaveBossGameTests() {}

    private static final int R = ArenaRules.RADIUS;
    /** The rock a test's cave is in: half as wide, and how high over the floor. */
    private static final int ROCK = 19, TOP = 22;
    /** The giant's own cave: half as wide, and how high. */
    private static final int CAVE = 15, TALL = 10;

    /** A block of rock with nothing in it. */
    private static Arena rock(GameTestHelper helper) {
        Arena a = Arena.make(helper);
        a.fill(-ROCK, 0, -ROCK, ROCK, TOP, ROCK, Blocks.STONE);
        return a;
    }

    private static Arena hall(GameTestHelper helper) {
        Arena a = rock(helper);
        BlockPos middle = Arenas.forTestsHall(a.level(), a.mid().below());
        helper.assertTrue(middle.equals(a.mid()), "Its middle is the first free block over the floor: " + middle.subtract(a.mid()));
        return a;
    }

    /** A plain cave, high enough for a giant. */
    private static Arena cave(GameTestHelper helper, Block floor) {
        Arena a = rock(helper);
        a.fill(-CAVE, 0, -CAVE, CAVE, TALL - 1, CAVE, Blocks.AIR);
        a.fill(-CAVE, -1, -CAVE, CAVE, -1, CAVE, floor);
        TestLight.settle(a.level(), a.at(-ROCK, 0, -ROCK), a.at(ROCK, 0, ROCK));
        return a;
    }

    /** Once the light has gone out of a cave just made: the game works that out in its own time. */
    private static void whenDark(GameTestHelper helper, Arena a, Runnable then) {
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(a.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, a.mid()) == 0
                && a.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, a.at(-CAVE, 0, CAVE)) == 0 && a.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, a.at(CAVE, 0, -CAVE)) == 0, "Not dark yet: " + a.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, a.mid()))).thenExecute(then);
    }

    private static void done(Arena a, CreatureEntity... all) {
        a.fill(-ROCK, 0, -ROCK, ROCK, TOP, ROCK, Blocks.AIR);
        a.done(all);
    }

    private static boolean solid(Arena a, int x, int y, int z) { return a.level().getBlockState(a.at(x, y, z)).isCollisionShapeFullBlock(a.level(), a.at(x, y, z)); }

    private static boolean free(Arena a, int x, int y, int z) {
        BlockPos p = a.at(x, y, z);
        return a.level().getBlockState(p).getCollisionShape(a.level(), p).isEmpty() && a.level().getFluidState(p).isEmpty();
    }

    // ---- the hall -------------------------------------------------------------------------------------------

    /** Dry, whole and high, whatever was in the rock, with its pillars up to the roof and a crack to walk out of; somebody's chest stays. */
    @GameTest(template = "floor", batch = "hallBuilt", timeoutTicks = 200)
    public static void theHallIsHollowedOutOfTheRock(GameTestHelper helper) {
        Arena a = rock(helper);
        a.fill(4, 2, 6, 8, 5, 14, Blocks.WATER);
        a.fill(-12, 4, -4, -8, 12, 2, Blocks.GRAVEL);
        a.fill(-3, -3, 2, 3, 3, 4, Blocks.CAVE_AIR);
        BlockPos chest = a.at(1, 1, 5);
        a.level().setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
        Arenas.forTestsHall(a.level(), a.mid().below());
        int crack = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.hypot(x, z);
            if (d > R + 0.5 || x == 1 && z == 5) continue;
            String at = " at " + x + " " + z;
            int deep = ArenaRules.crack(x, z), high = ArenaRules.hall(x, z);
            if (d <= R - 1) {
                boolean pillar = ArenaRules.pillar(x, z);
                helper.assertTrue(solid(a, x, -1 - deep, z), "A floor" + at);
                for (int y = -deep; y < high; y++) helper.assertTrue(pillar ? solid(a, x, y, z) : free(a, x, y, z), (pillar ? "A pillar to the roof" : "Room") + at + " at height " + y);
                helper.assertTrue(solid(a, x, high, z), "A roof" + at);
                if (deep > 0) crack++;
                for (int side = -1; side <= 1; side += 2)
                    if (deep > 0) helper.assertTrue(deep - ArenaRules.crack(x + side, z) <= 1, "A step at most along the crack" + at);
            } else if (Math.abs(x) > 3 && Math.abs(z) > 3) helper.assertTrue(solid(a, x, 0, z) && solid(a, x, 1, z), "A wall" + at);
        }
        helper.assertTrue(crack == 20, "A crack across the floor: " + crack);
        for (int[] way : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            for (int out = R - 1; out < ROCK; out++) helper.assertTrue(free(a, way[0] * out, 0, way[1] * out) && free(a, way[0] * out, 1, way[1] * out), "A way in, " + out + " out to " + way[0] + " " + way[1]);
        helper.assertTrue(a.level().getBlockState(chest).is(Blocks.CHEST) && solid(a, 1, 3, 5), "A chest and its column are as they were");
        a.level().removeBlock(chest, false);
        done(a);
    }

    /** It is found again at the height of the caves, and not built twice. */
    @GameTest(template = "floor", batch = "hallFound", timeoutTicks = 200)
    public static void aHallIsFoundAgain(GameTestHelper helper) {
        Arena a = new Arena(helper, helper.getLevel(), helper.absolutePos(BlockPos.ZERO).above(58));
        a.chunks(true);
        a.fill(-ROCK, -8, -ROCK, ROCK, 14, ROCK, Blocks.STONE);
        BlockPos middle = Arenas.forTestsHall(a.level(), a.mid().below());
        BlockPos found = Arenas.forTestsHallNear(a.level(), a.mid().getX() + 9, a.mid().getZ() - 5);
        a.fill(-ROCK, -8, -ROCK, ROCK, 14, ROCK, Blocks.AIR);
        BlockPos gone = Arenas.forTestsHallNear(a.level(), a.mid().getX(), a.mid().getZ());
        helper.assertTrue(middle.equals(found) && gone == null, "Found " + found + " for " + middle + ", and after it was gone " + gone);
        a.chunks(false);
        helper.succeed();
    }

    // ---- the Nightbellow ------------------------------------------------------------------------------------

    private static CreatureEntity bellow(Arena a, double x, double z) {
        CreatureEntity c = BossBrainGameTests.boss(a, Rank.APEX);
        c.setGenome(ApexDesigns.load(a.level(), ApexDesigns.CAVES));
        c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        c.setHealth(1000);
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.2);
        c.bossUnstick().ring().set(a.mid(), R);
        c.moveTo(Vec3.atBottomCenterOf(a.mid()).add(x, 0, z));
        return c;
    }

    /** It rakes, charges and brings the roof down, and never leaves the floor of its hall. */
    @GameTest(template = "floor", batch = "bellowFight", timeoutTicks = 1500)
    public static void theNightbellowFightsInItsHall(GameTestHelper helper) {
        Arena a = hall(helper);
        CreatureEntity boss = bellow(a, 0, 0);
        helper.assertTrue(boss.getBbWidth() > ArenaRules.CRACK_WIDE + 0.2 && boss.getBbHeight() < ArenaRules.HALL_LOW, "It fits its hall and not the crack: " + a.where(boss));
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 12), 0, 9);
        Set<Kind> made = EnumSet.noneOf(Kind.class);
        double[] low = {0};
        helper.onEachTick(() -> {
            // Close by for a while, then across the hall.
            boolean far = helper.getTick() % 400 >= 200;
            foe.moveTo(a.mid().getX() + 0.5, a.mid().getY(), a.mid().getZ() + 0.5 + (far ? boss.getZ() > a.mid().getZ() ? -10 : 11 : 4));
            foe.setOnGround(true);
            foe.setHealth(foe.getMaxHealth());
            if (helper.getTick() % 20 == 5) BossBrainGameTests.hit(boss, foe, 2);
            if (boss.combatPhase() == Phase.STRIKE || boss.combatPhase() == Phase.RECOVERY) made.add(boss.combatKind());
            low[0] = Math.min(low[0], boss.getY() - a.mid().getY());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(made.containsAll(List.of(Kind.RAKE, Kind.EMBERS, Kind.CHARGE)), "So far " + made + ", " + a.where(boss));
            if (low[0] < -0.6) helper.fail("It went into the crack: " + low[0]);
            done(a, boss, foe);
        });
    }

    /** Whoever sits in the crack is out of its way, and so it is out of theirs. */
    @GameTest(template = "floor", batch = "bellowCrack", timeoutTicks = 600)
    public static void itsHideClosesToOneInTheCrack(GameTestHelper helper) {
        Arena a = hall(helper);
        CreatureEntity boss = bellow(a, 4, 2);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 12), -1, -5);
        foe.moveTo(a.mid().getX() - 0.5, a.mid().getY() - ArenaRules.CRACK_DEEP, a.mid().getZ() - 5);
        foe.setOnGround(true);
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 == 5) BossBrainGameTests.hit(boss, foe, 2);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(boss.closedHide().closedTo(foe), "Not closed yet, last move " + boss.brain().lastMove() + ", they have " + foe.getHealth() + ", " + a.where(boss));
            done(a, boss, foe);
        });
    }

    /** Its roar puts out the light a body makes for itself for five seconds, and eyes made for the dark see on. */
    @GameTest(template = "floor", batch = "bellowRoar", timeoutTicks = 900)
    public static void theRoarSnuffsAGlow(GameTestHelper helper) {
        Arena a = hall(helper);
        CreatureEntity boss = bellow(a, 0, 0);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 12), 0, 9);
        foe.setOnGround(true);
        ServerPlayer glows = wearing(helper, a, "lure_light", 10, 2), sees = wearing(helper, a, "eyes_slit", 10, 4);
        int[] dark = {0};
        boolean[] seen = {false, false, true};
        helper.onEachTick(() -> {
            for (var p : List.of(glows, sees)) {
                p.setHealth(p.getMaxHealth());
                p.doTick(); // nothing else ticks a mock player
            }
            foe.setHealth(foe.getMaxHealth());
            if (!seen[0]) {
                seen[0] = PlayerElements.sense(glows) == Elements.Sense.CLEAR && helper.getTick() > 30;
                if (seen[0]) {
                    helper.assertFalse(glows.hasEffect(MobEffects.DARKNESS), "Setup: not yet");
                    boss.setHealth(boss.getMaxHealth() * 0.2f);
                    BossBrainGameTests.hit(boss, foe, 5);
                }
                return;
            }
            if (PlayerElements.sense(glows) == Elements.Sense.DARK) {
                dark[0]++;
                boss.setNoAi(true); // one roar is enough
            } else if (dark[0] > 0) seen[1] = true;
            seen[2] &= PlayerElements.sense(sees) == Elements.Sense.CLEAR;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[1], "Dark for " + dark[0] + " ticks, last move " + boss.brain().lastMove() + ", " + PlayerElements.sense(glows));
            if (Math.abs(dark[0] - ApexMoves.SNUFF_TICKS) > 15 || !seen[2]) helper.fail("Dark for " + dark[0] + " ticks; eyes for the dark saw on: " + seen[2]);
            done(a, boss, foe);
        });
    }

    private static ServerPlayer wearing(GameTestHelper helper, Arena a, String part, int x, int z) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.setGameMode(GameType.SURVIVAL);
        TestPlayers.ready(p);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow())));
        p.moveTo(Vec3.atBottomCenterOf(a.at(x, 0, z)));
        return p;
    }

    // ---- the Burrowing Giant --------------------------------------------------------------------------------

    private static CreatureEntity giant(GameTestHelper helper, Arena a, int x, int z) {
        CreatureEntity g = Giants.spawnInCave(a.level(), a.at(x, 0, z));
        helper.assertTrue(g != null && g.isGiant() && g.burrows() && g.isAlive(), "A giant of the diggers: " + g);
        helper.assertTrue(g.getMaxHealth() == GiantRules.CAVE_HEALTH && g.getBbHeight() < GiantRules.HALL_HIGH, "Its health, and it fits a hall: " + g.getMaxHealth() + ", " + a.where(g));
        return g;
    }

    /** How a giant worn down to {@code share} deals with someone who stays far off on this floor. */
    private static void shooter(GameTestHelper helper, Block floor, double share, boolean caught) {
        Arena a = cave(helper, Blocks.STONE);
        a.fill(-4, -1, 2, 4, -1, CAVE, floor);
        CreatureEntity boss = giant(helper, a, 0, -6);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        boss.setHealth((float) (1000 * share));
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 14), 0, 7);
        foe.setOnGround(true);
        Set<Kind> made = EnumSet.noneOf(Kind.class);
        boolean[] saw = {false, false, false};
        helper.onEachTick(() -> {
            if (helper.getTick() % 20 == 5 && !saw[1]) BossBrainGameTests.hit(boss, foe, 1);
            if (boss.combatPhase() == Phase.STRIKE) made.add(boss.combatKind());
            boolean under = boss.combatKind() == Kind.UPHEAVAL && boss.combatPhase() == Phase.STRIKE;
            if (under) {
                saw[0] |= boss.isInvisible();
                saw[2] |= foe.getHealth() < foe.getMaxHealth();
            } else if (made.contains(Kind.UPHEAVAL)) {
                saw[1] = true;
                saw[2] |= foe.getHealth() < foe.getMaxHealth();
            }
            if (!under && !saw[1]) foe.setHealth(foe.getMaxHealth());
        });
        if (share > 0.5) {
            helper.runAfterDelay(400, () -> {
                helper.assertTrue(!made.contains(Kind.UPHEAVAL) && !made.contains(Kind.EARTH), "Not before half its health is gone: " + made);
                done(a, boss, foe);
            });
            return;
        }
        helper.succeedWhen(() -> {
            helper.assertTrue(saw[1] && !boss.isInvisible(), "Not up again yet: " + made + ", " + a.where(boss));
            if (floor != Blocks.STONE && boss.getZ() > a.mid().getZ() + 2) helper.fail("It came up through the planks: " + a.where(boss));
            if (!saw[0] || saw[2] != caught || made.contains(Kind.EARTH)) helper.fail("Out of sight " + saw[0] + ", caught them " + saw[2] + ", " + made + ", " + a.where(boss));
            done(a, boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "heaveUnder", timeoutTicks = 800)
    public static void aBurrowingGiantComesUpUnderAShooter(GameTestHelper helper) { shooter(helper, Blocks.STONE, 0.4, true); }

    /** What people laid stops it, but it is no safe seat: it comes up beside that and shakes them off. */
    @GameTest(template = "floor", batch = "heavePlanks", timeoutTicks = 800)
    public static void itCantComeUpThroughPlanks(GameTestHelper helper) { shooter(helper, Blocks.OAK_PLANKS, 0.4, true); }

    /** Stopped twice in a row, too far off to shake anybody, it fights as any other giant does until it has struck someone. */
    @GameTest(template = "floor", batch = "heaveDenied", timeoutTicks = 1600)
    public static void stoppedTwiceItStaysAboveGround(GameTestHelper helper) {
        Arena a = cave(helper, Blocks.STONE);
        a.fill(-CAVE, -1, -1, CAVE, -1, CAVE, Blocks.OAK_PLANKS);
        CreatureEntity boss = giant(helper, a, 0, -5);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        boss.setHealth(400);
        boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        CreatureEntity foe = BossBrainGameTests.ally(a, a.player(0, 0, 14), 0, 13);
        foe.setOnGround(true);
        int[] under = {0, 0};
        helper.onEachTick(() -> {
            foe.setHealth(foe.getMaxHealth());
            if (helper.getTick() % 20 == 5) BossBrainGameTests.hit(boss, foe, 1);
            boolean now = boss.combatKind() == Kind.UPHEAVAL && boss.combatPhase() == Phase.STRIKE;
            if (now && under[1] == 0) under[0]++;
            under[1] = now ? 1 : 0;
        });
        int[] since = {0};
        helper.succeedWhen(() -> {
            if (under[0] < ApexMoves.HEAVE_DENIED || boss.combatPhase() != Phase.NONE) helper.fail("Under " + under[0] + " times, last a " + boss.brain().lastMove() + ", " + a.where(boss));
            helper.assertTrue(boss.brain().kit().keptAbove() && boss.getZ() < a.mid().getZ(), "It stays up, beside the planks: " + a.where(boss));
            helper.assertTrue(++since[0] > 260, "Long enough for another, " + since[0]);
            helper.assertTrue(under[0] == ApexMoves.HEAVE_DENIED, "It went under again: " + under[0]);
            foe.invulnerableTime = 0;
            foe.hurt(boss.damageSources().mobAttack(boss), 1);
            helper.assertTrue(!boss.brain().kit().keptAbove(), "Until it has struck someone");
            done(a, boss, foe);
        });
    }

    @GameTest(template = "floor", batch = "heaveNotYet", timeoutTicks = 500)
    public static void aFreshBurrowingGiantStaysAboveGround(GameTestHelper helper) { shooter(helper, Blocks.STONE, 0.95, false); }

    /** Left alone, it goes under and comes up elsewhere: seen, on a floor, and not in the rock. */
    @GameTest(template = "floor", batch = "giantUnder", timeoutTicks = 3000)
    public static void aBurrowingGiantMovesUnderTheFloor(GameTestHelper helper) {
        Arena a = cave(helper, Blocks.STONE);
        CreatureEntity g = giant(helper, a, -8, 0);
        g.goalSelector.removeAllGoals(goal -> true);
        var under = new Giants.UnderGoal(g);
        boolean[] gone = {false, false};
        Vec3 from = g.position();
        whenDark(helper, a, () -> {
            helper.assertTrue(under.now(), "Somewhere to go, from " + a.where(g));
            gone[1] = true;
        });
        helper.onEachTick(() -> {
            if (!gone[1]) return;
            if (under.canContinueToUse()) under.tick();
            else under.stop();
            gone[0] |= g.isInvisible();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(gone[0] && !under.canContinueToUse() && !g.isInvisible(), "Not up yet: " + a.where(g));
            if (g.position().distanceTo(from) < GiantRules.UNDER_MIN - 2 || Math.abs(g.getY() - a.mid().getY()) > 0.1 || g.isInWall() || !g.isAlive()) helper.fail("It came up " + a.where(g));
            done(a, g);
        });
    }

    /** A hall is wanted: high, dry, and with a floor of the caves' own. */
    @GameTest(template = "floor", batch = "giantHall", timeoutTicks = 3000)
    public static void aBurrowingGiantNeedsAHall(GameTestHelper helper) {
        Arena a = cave(helper, Blocks.STONE);
        whenDark(helper, a, () -> {
            BlockPos high = null;
            for (int i = 0; i < 5 && high == null; i++) high = Giants.hall(a.level(), a.mid(), 1, 10);
            a.fill(-CAVE, -1, -CAVE, CAVE, -1, CAVE, Blocks.OAK_PLANKS);
            BlockPos built = Giants.hall(a.level(), a.mid(), 1, 10);
            a.fill(-CAVE, -1, -CAVE, CAVE, -1, CAVE, Blocks.STONE);
            a.fill(-CAVE, 5, -CAVE, CAVE, TALL, CAVE, Blocks.STONE);
            BlockPos low = Giants.hall(a.level(), a.mid(), 1, 10);
            helper.assertTrue(high != null && high.getY() == a.mid().getY() && built == null && low == null, "In a hall " + high + ", on planks " + built + ", under a low roof " + low);
            done(a);
        });
    }
}
