package dev.primordia.neoforge.test;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.CampGround;
import dev.primordia.neoforge.tribe.CampWay;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Tribes that live anywhere a player can build (docs/tribe-camps.md): in a mountain, on a cliff, on a platform, in an
 * underwater dome, in a small hall. Each base is built high over its arena, a batch to itself, and taken down after.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeBaseGameTests {
    private TribeBaseGameTests() {}

    /** Half the width of the rock a base stands in, and how high it reaches over and under the Totem's floor. */
    private static final int HALF = 18, UP = 14, DOWN = 3;

    private static BlockPos totem(GameTestHelper helper) { return helper.absolutePos(new BlockPos(4, 41, 4)); }

    /** Nothing round the Totem's spot: a base that failed its test next door may still stand. */
    private static BlockPos empty(GameTestHelper helper) {
        BlockPos at = totem(helper);
        air(helper.getLevel(), at.offset(-HALF - 1, -DOWN - 1, -HALF - 1), at.offset(HALF + 1, UP + 1, HALF + 1));
        CampGround.forget();
        return at;
    }

    private static void fill(ServerLevel level, BlockPos a, BlockPos b, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void air(ServerLevel level, BlockPos a, BlockPos b) { fill(level, a, b, Blocks.AIR.defaultBlockState()); }

    /** Solid stone with a square hall {@code half} blocks each way of the Totem and 4 high, and a tunnel east to the open. */
    private static BlockPos mountain(GameTestHelper helper, int half) {
        ServerLevel level = helper.getLevel();
        BlockPos t = totem(helper);
        fill(level, t.offset(-HALF, -DOWN, -HALF), t.offset(HALF, UP, HALF), Blocks.STONE.defaultBlockState());
        air(level, t.offset(-half, 0, -half), t.offset(half, 3, half));
        air(level, t.offset(half, 0, 0), t.offset(HALF, 2, 0));
        level.setBlock(t, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(t.above(), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
        CampGround.forget();
        return t;
    }

    private static Tribe tribe(GameTestHelper helper, UUID chief, BlockPos at, int n, List<CreatureEntity> out) {
        ServerLevel level = helper.getLevel();
        UUID id = UUID.randomUUID();
        List<TribeMember> members = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5 + i % 2, 0, 0);
            c.setGenome(Presets.ALL.get("starter").apply(chief));
            Ownership.assign(c, Owner.settlement(id));
            c.setPersistenceRequired();
            level.addFreshEntity(c);
            members.add(new TribeMember(c.getUUID(), TribeMember.Kind.KIN, Roles.IDLE, i + 1));
            out.add(c);
        }
        Tribe t = new Tribe(id, chief, "Hall Tribe", new Tribe.Totem(level.dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 200, members, 0, 0, 0, TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, n);
        TribeSavedData.get(level.getServer()).put(t);
        return t;
    }

    private static void targets(GameTestHelper helper, Tribe t, String role, int n) {
        TribeWorkData d = TribeWorkData.get(helper.getLevel().getServer());
        var w = d.of(t);
        for (String r : JobCatalogue.tribeIds()) w = w.withTarget(r, 0);
        d.put(w.withAuto(false).withTarget(role, n));
        TribeRoles.recheck(helper.getLevel().getServer(), t);
    }

    private static void hour(GameTestHelper helper, int time) {
        long now = helper.getLevel().getDayTime();
        helper.getLevel().setDayTime(now - Math.floorMod(now, 24_000L) + time);
    }

    private static void done(GameTestHelper helper, Tribe t, List<CreatureEntity> kin) {
        ServerLevel level = helper.getLevel();
        kin.forEach(CreatureEntity::discard);
        if (t != null) {
            Claims.releaseAll(level.getServer(), new Claimant(Claimant.SETTLEMENT, t.id()));
            TribeSavedData.get(level.getServer()).remove(t.id());
        }
        BlockPos at = totem(helper);
        air(level, at.offset(-HALF - 1, -DOWN - 1, -HALF - 1), at.offset(HALF + 1, UP + 1, HALF + 1));
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(at).inflate(HALF + 4)).forEach(net.minecraft.world.entity.Entity::discard);
        CampGround.forget();
        helper.succeed();
    }

    /** In a mountain, good hut spots are shown in the rock beside the hall, on its floor and never on the mountaintop, each with its doorway open. */
    @GameTest(template = "floor", batch = "tribe_base_spots")
    public static void hutSpotsInAMountain(GameTestHelper helper) {
        BlockPos t = mountain(helper, 6);
        ServerLevel level = helper.getLevel();
        helper.assertTrue(CampGround.covered(level, t), "The Totem is under cover");
        int shown = 0;
        for (HutKind k : HutKind.values()) {
            var bp = TribeHuts.blueprint(k).orElseThrow();
            for (int turns = 0; turns < 4; turns++) {
                List<BlockPos> spots = TribeHuts.suggestions(level, t, bp, turns, List.of());
                shown += spots.size();
                for (BlockPos s : spots) helper.assertTrue(s.getY() == t.getY(), k + " is suggested on the hall's floor, not at " + s.subtract(t));
                helper.assertTrue(turns != 0 || !spots.isEmpty(), "A spot is shown for a " + k);
            }
        }
        helper.assertTrue(shown > 40, "Spots shown: " + shown);
        level.setBlock(t.offset(9, 0, 0), Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_ALL);
        helper.assertTrue(TribeHuts.clearable(level.getBlockState(t.offset(9, 0, 0))), "Ore is natural ground");
        helper.assertFalse(TribeHuts.clearable(Blocks.COBBLESTONE.defaultBlockState()), "A player's cobblestone is not");
        done(helper, null, List.of());
    }

    /** In a hall too small for the sleeping ring everyone still finds a place, lies down and rests. */
    @GameTest(template = "floor", batch = "tribe_base_sleep", timeoutTicks = 900)
    public static void aSmallHallSleeps(GameTestHelper helper) {
        BlockPos at = mountain(helper, 2);
        hour(helper, 14_500);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), at, 4, kin);
        helper.succeedWhen(() -> {
            for (CreatureEntity c : kin) helper.assertTrue(c.activity() == Activity.REST,
                    "Resting: " + c.activity() + " at " + c.position().subtract(Vec3.atBottomCenterOf(at)));
            done(helper, t, kin);
        });
    }

    /** Builders carve a hut into the rock and finish it, and none of them ends up on the mountaintop. */
    @GameTest(template = "floor", batch = "tribe_base_build", timeoutTicks = 9000)
    public static void buildersCarveAHut(GameTestHelper helper) {
        BlockPos at = mountain(helper, 5);
        ServerLevel level = helper.getLevel();
        hour(helper, 1_000);
        List<CreatureEntity> kin = new ArrayList<>();
        ServerPlayer chief = TestPlayers.mock(helper);
        Tribe t = tribe(helper, chief.getUUID(), at, 2, kin);
        for (var chunk : TribeRules.claimChunks(t.totem().dim(), at.getX(), at.getZ(), 1))
            Claims.claim(level.getServer(), chunk, new Claimant(Claimant.SETTLEMENT, t.id()), 0, t.chief());
        targets(helper, t, Roles.BUILDER, 2);
        TribeHuts.Stake stake = new TribeHuts.Stake("den", t.id(), 0);
        List<BlockPos> spots = TribeHuts.suggestions(level, stake);
        helper.assertFalse(spots.isEmpty(), "A spot for a Den");
        var order = TribeHuts.stake(chief, stake, spots.get(0));
        helper.assertTrue(order.isPresent(), "Staked in the rock");
        helper.onEachTick(() -> {
            for (CreatureEntity c : kin) if (c.isAlive()) helper.assertTrue(c.getY() < at.getY() + UP, "No builder on the mountaintop");
        });
        helper.succeedWhen(() -> {
            hour(helper, 2_000);
            var o = WorkData.get(level.getServer()).board().get(order.get().id()).orElseThrow();
            helper.assertTrue(o.status() == dev.primordia.core.work.WorkOrder.Status.DONE, "Built: " + o.placed() + ", " + o.status()
                    + " builders " + kin.stream().map(c -> c.position().subtract(Vec3.atBottomCenterOf(at)).toString()).toList());
            done(helper, t, kin);
        });
    }

    /** A camp on two floors: a place on the upper floor is not reached from right under it, and a farm far over the Totem is found. */
    @GameTest(template = "floor", batch = "tribe_base_floors", timeoutTicks = 1500)
    public static void aFarmUpTheStairs(GameTestHelper helper) {
        BlockPos at = mountain(helper, 3);
        ServerLevel level = helper.getLevel();
        // A stair west from the hall, one block up a step, to a chamber nine over the Totem's floor.
        for (int i = 1; i <= 9; i++) air(level, at.offset(-3 - i, i, 0), at.offset(-3 - i, i + 3, 0));
        air(level, at.offset(-15, 9, -2), at.offset(-12, 12, 2));
        BlockPos crop = at.offset(-14, 9, 1);
        level.setBlock(crop.below(), Blocks.FARMLAND.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crop.north().below(), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(crop.above(2), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        level.setBlock(crop, wheat.getStateForAge(wheat.getMaxAge()), Block.UPDATE_ALL);
        CampGround.forget();
        CampGround.Reach reach = CampGround.look(level, at, 20);
        helper.assertTrue(reach.has(at.offset(-12, 9, 0)), "The chamber is part of the camp");
        helper.assertFalse(reach.has(at.offset(0, UP + 1, 0)), "The mountaintop is not");
        hour(helper, 2_000);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), at, 1, kin);
        targets(helper, t, Roles.GATHERER, 1);
        helper.succeedWhen(() -> {
            BlockState s = level.getBlockState(crop);
            helper.assertTrue(s.is(Blocks.WHEAT) && !wheat.isMaxAge(s), "The far crop is picked, " + s + " gatherer at "
                    + kin.get(0).position().subtract(Vec3.atBottomCenterOf(at)));
            done(helper, t, kin);
        });
    }

    /** On a small platform, a cliff ledge or in a dome under water, everyone's place is on its dry floor. */
    @GameTest(template = "floor", batch = "tribe_base_places")
    public static void placesOnAPlatformALedgeAndInADome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = empty(helper);
        fill(level, at.offset(-3, -1, -3), at.offset(3, -1, 3), Blocks.OAK_PLANKS.defaultBlockState());
        CampGround.forget();
        places(helper, at, 3, "platform");
        // A cliff: rock on one side, a long drop on the other.
        fill(level, at.offset(-8, -1, -8), at.offset(2, -1, 8), Blocks.STONE.defaultBlockState());
        fill(level, at.offset(-8, 0, -8), at.offset(-3, 8, 8), Blocks.STONE.defaultBlockState());
        CampGround.forget();
        places(helper, at, 8, "ledge");
        // A dome: a dry room in a glass shell, water all round it.
        fill(level, at.offset(-8, -2, -8), at.offset(8, 8, 8), Blocks.GLASS.defaultBlockState());
        fill(level, at.offset(-7, -1, -7), at.offset(7, 7, 7), Blocks.WATER.defaultBlockState());
        fill(level, at.offset(-4, -1, -4), at.offset(4, 5, 4), Blocks.GLASS.defaultBlockState());
        air(level, at.offset(-3, 0, -3), at.offset(3, 4, 3));
        CampGround.forget();
        places(helper, at, 3, "dome");
        done(helper, null, List.of());
    }

    private static void places(GameTestHelper helper, BlockPos at, int half, String base) {
        ServerLevel level = helper.getLevel();
        Set<BlockPos> used = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            BlockPos p = BlockPos.containing(CampGround.place(level, at, i, 8, 6.5));
            helper.assertTrue(Math.max(Math.abs(p.getX() - at.getX()), Math.abs(p.getZ() - at.getZ())) <= half && level.getBlockState(p).isAir()
                    && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP), "Place " + i + " is on the " + base + "'s floor: " + p.subtract(at));
            used.add(p);
        }
        helper.assertTrue(used.size() == 8, "Everyone has a place of their own on the " + base + ": " + used.size());
    }

    /** On open, level ground the ring is exactly the plain one. */
    @GameTest(template = "floor", batch = "tribe_base_open")
    public static void openGroundKeepsTheRing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = empty(helper);
        fill(level, at.offset(-12, -1, -12), at.offset(12, -1, 12), Blocks.GRASS_BLOCK.defaultBlockState());
        CampGround.forget();
        helper.assertFalse(CampGround.covered(level, at), "Open to the sky");
        for (int i = 0; i < 6; i++) {
            Vec3 plain = dev.primordia.neoforge.tribe.TribeLife.around(at, i, 6, 6.5);
            helper.assertTrue(CampGround.place(level, at, i, 6, 6.5).distanceTo(plain) < 1e-6, "Place " + i + " unchanged");
        }
        done(helper, null, List.of());
    }

    /** A member walks through a shut wooden door to its bed place. */
    @GameTest(template = "floor", batch = "tribe_base_door", timeoutTicks = 900)
    public static void membersOpenDoors(GameTestHelper helper) {
        BlockPos at = mountain(helper, 2);
        ServerLevel level = helper.getLevel();
        air(level, at.offset(8, 0, -2), at.offset(12, 3, 2));
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        air(level, at.offset(5, 0, 0), at.offset(5, 3, 0));
        fill(level, at.offset(5, 2, 0), at.offset(5, 3, 0), Blocks.STONE.defaultBlockState());
        level.setBlock(at.offset(5, 0, 0), door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(at.offset(5, 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        CampGround.forget();
        hour(helper, 14_500);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, UUID.randomUUID(), at, 1, kin);
        CreatureEntity c = kin.get(0);
        c.moveTo(at.getX() + 10.5, at.getY(), at.getZ() + 0.5, 90, 0);
        helper.succeedWhen(() -> {
            helper.assertTrue(c.getX() < at.getX() + 4, "Through the door: " + c.position().subtract(Vec3.atBottomCenterOf(at))
                    + " wide " + c.getBbWidth() + " tall " + c.getBbHeight() + " hits " + c.horizontalCollision + " nav " + c.getNavigation().getClass().getSimpleName()
                    + " path " + c.getNavigation().getPath() + " door " + level.getBlockState(at.offset(5, 0, 0)) + " goals " + c.goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList());
            done(helper, t, kin);
        });
    }

    // ---- the way in -----------------------------------------------------------------------------------------------

    /** The mountain with a small hall and a tunnel of two bends to a ledge on its east side, which a door can shut. */
    private static BlockPos bends(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos t = totem(helper);
        fill(level, t.offset(-HALF, -DOWN, -HALF), t.offset(HALF, UP, HALF), Blocks.STONE.defaultBlockState());
        air(level, t.offset(-3, 0, -3), t.offset(3, 3, 3));
        air(level, t.offset(3, 0, 0), t.offset(9, 2, 0));
        air(level, t.offset(9, 0, 0), t.offset(9, 2, 9));
        air(level, t.offset(9, 0, 9), t.offset(HALF, 2, 9));
        fill(level, t.offset(HALF + 1, -1, 2), t.offset(HALF + 12, -1, 16), Blocks.STONE.defaultBlockState());
        CampGround.forget();
        return t;
    }

    private static void noLedge(GameTestHelper helper) {
        BlockPos t = totem(helper);
        air(helper.getLevel(), t.offset(HALF + 1, -1, 2), t.offset(HALF + 12, -1, 16));
    }

    /** Whoever comes for the Totem arrives out in the open where there is a way in, whichever side it comes from, and guards know the mouth. */
    @GameTest(template = "floor", batch = "tribe_base_way")
    public static void theWayInIsFound(GameTestHelper helper) {
        BlockPos at = bends(helper);
        ServerLevel level = helper.getLevel();
        for (int i = 0; i < 8; i++) {
            BlockPos p = CampWay.arrival(level, at, Math.PI / 4 * i, 26, List.of());
            helper.assertTrue(p.getY() == at.getY() && p.getX() > at.getX() + HALF, "On the ledge outside, from side " + i + ": " + p.subtract(at));
        }
        BlockPos mouth = CampWay.mouth(level, at).orElse(null);
        helper.assertTrue(at.offset(HALF, 0, 9).equals(mouth), "The tunnel's mouth: " + (mouth == null ? "none" : mouth.subtract(at)));
        // Walled up there is no way in: they wait on the surface, and there is no mouth to hold.
        fill(level, at.offset(12, 0, 9), at.offset(12, 2, 9), Blocks.STONE.defaultBlockState());
        CampGround.forget();
        helper.assertTrue(CampWay.mouth(level, at).isEmpty(), "No mouth once it is walled up");
        // An open Totem on level ground is come at as ever.
        fill(level, at.offset(0, 0, 0), at.offset(0, UP, 0), Blocks.AIR.defaultBlockState());
        noLedge(helper);
        done(helper, null, List.of());
    }

    /** Raiders come up the bends of the tunnel, through a shut door, and reach the Totem. */
    @GameTest(template = "floor", batch = "tribe_base_raid", timeoutTicks = 2400)
    public static void raidersComeThroughTheTunnel(GameTestHelper helper) {
        BlockPos at = bends(helper);
        ServerLevel level = helper.getLevel();
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        level.setBlock(at.offset(12, 0, 9), door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(at.offset(12, 1, 9), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(at.offset(12, 2, 9), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        CampGround.forget();
        raid(helper, at, t -> {
            helper.assertTrue(now(helper, t).food() < 200, "The raiders reached the food");
        });
    }

    /** With no way in the raiders wait outside, break nothing, and the food is safe. */
    @GameTest(template = "floor", batch = "tribe_base_sealed", timeoutTicks = 1200)
    public static void aSealedCampKeepsItsFood(GameTestHelper helper) {
        hour(helper, 6_000); // at dusk the tribe holds a feast from the same food
        BlockPos at = bends(helper);
        fill(helper.getLevel(), at.offset(12, 0, 9), at.offset(12, 2, 9), Blocks.STONE.defaultBlockState());
        CampGround.forget();
        long from = helper.getLevel().getGameTime();
        raid(helper, at, t -> {
            helper.assertTrue(now(helper, t).food() == 200, "The food is untouched: " + now(helper, t).food() + " after " + (helper.getLevel().getGameTime() - from) + " ticks, at " + helper.getLevel().getDayTime() % 24_000);
            helper.assertTrue(helper.getLevel().getGameTime() - from > 800, "Still waiting outside");
            helper.assertTrue(RivalRaids.raidOn(t.id()).isPresent(), "The raid is on");
        });
    }

    /** A rival of the caves digs its way into a camp with no way in, and the rock closes when it is over. */
    @GameTest(template = "floor", batch = "tribe_base_breach", timeoutTicks = 1200)
    public static void raidersOfTheCavesDigIn(GameTestHelper helper) {
        hour(helper, 6_000);
        BlockPos at = bends(helper);
        ServerLevel level = helper.getLevel();
        fill(level, at.offset(12, 0, 9), at.offset(12, 2, 9), Blocks.STONE.defaultBlockState());
        CampGround.forget();
        CampWay.forget();
        int rock = rock(level, at);
        int[] least = {rock};
        helper.onEachTick(() -> least[0] = Math.min(least[0], rock(level, at)));
        raid(helper, at, dev.primordia.core.dwell.Dwelling.UNDERGROUND, t -> {
            helper.assertTrue(now(helper, t).food() < 200, "The raiders reached the food");
            helper.assertTrue(least[0] <= rock - 9 * dev.primordia.core.tribe.LowTribeRules.BREACH, "Through a tunnel of their own: " + (rock - least[0]));
            helper.assertTrue(rock(level, at) == rock, "The rock is whole again: " + rock(level, at) + " of " + rock);
        });
    }

    private static int rock(ServerLevel level, BlockPos at) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-HALF, -1, -HALF), at.offset(HALF, 4, HALF))) if (level.getBlockState(p).is(Blocks.STONE)) n++;
        return n;
    }

    private static Tribe now(GameTestHelper helper, Tribe t) {
        return TribeSavedData.get(helper.getLevel().getServer()).get(t.id()).orElseThrow();
    }

    private static void raid(GameTestHelper helper, BlockPos at, java.util.function.Consumer<Tribe> check) { raid(helper, at, dev.primordia.core.dwell.Dwelling.LAND, check); }

    private static void raid(GameTestHelper helper, BlockPos at, dev.primordia.core.dwell.Dwelling home, java.util.function.Consumer<Tribe> check) {
        ServerLevel level = helper.getLevel();
        level.setBlock(at, Primordia.TOTEM.get().defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        ServerPlayer chief = TestPlayers.mock(helper);
        chief.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        chief.moveTo(at.getX() - 1.5, at.getY(), at.getZ() - 1.5);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), at, 1, kin);
        kin.get(0).discard(); // rivals settle by a tribe with members; nobody stands in the raiders' way here
        RivalTribe r = Rivals.appear(level.getServer(), t).get(0);
        r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new Tribe.Totem(t.totem().dim(), at.getX() - 200, RivalTribe.UNPLACED, at.getZ()), r.members(), r.size(), r.food(), true, 0, 0, null, null, null, null).living(home).placedAt(at.getY());
        RivalSavedData.get(level.getServer()).put(r);
        RivalRaids.reset();
        var raid = RivalRaids.start(level.getServer(), t, r, 0);
        helper.succeedWhen(() -> {
            chief.moveTo(at.getX() - 1.5, at.getY(), at.getZ() - 1.5);
            try {
                check.accept(t);
            } catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                throw new net.minecraft.gametest.framework.GameTestAssertException(e.getMessage() + ", raiders " + raid.standing(at));
            }
            RivalRaids.reset();
            level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(60), RivalRaids::isRaider).forEach(CreatureEntity::discard);
            noLedge(helper);
            done(helper, t, kin);
        });
    }

    // ---- rooms as huts --------------------------------------------------------------------------------------------

    /** The tribe's land, on record as founding leaves it, so its chief may build there. */
    private static void land(ServerLevel level, Tribe t) {
        dev.primordia.neoforge.ownership.OwnershipData.get(level.getServer()).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(),
                java.util.Optional.of(t.chief()), t.totem().dim(), t.totem().x(), t.totem().y(), t.totem().z()));
        for (var chunk : TribeRules.claimChunks(t.totem().dim(), t.totem().x(), t.totem().z(), 1))
            Claims.claim(level.getServer(), chunk, new Claimant(Claimant.SETTLEMENT, t.id()), 0, t.chief());
    }

    /** The chief sets a marker down at {@code at}, as {@code BlockItem} reports it. */
    private static void put(ServerPlayer chief, BlockPos at, BlockState marker) {
        ServerLevel level = chief.serverLevel();
        level.setBlock(at, marker, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        CampGround.forget();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, at), level.getBlockState(at.below()), chief));
    }

    private static int huts(GameTestHelper helper, Tribe t, HutKind k) {
        return TribeRoles.work(helper.getLevel().getServer(), now(helper, t)).built(k);
    }

    /** A room dug off the hall, behind a door, is a Den once a bed stands in it, and stops being one without it. */
    @GameTest(template = "floor", batch = "tribe_base_rooms", timeoutTicks = 1000)
    public static void aDugRoomIsAHut(GameTestHelper helper) {
        BlockPos at = mountain(helper, 5);
        ServerLevel level = helper.getLevel();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), at, 1, kin);
        land(level, t);
        BlockState bed = dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get().defaultBlockState(), composter = Blocks.COMPOSTER.defaultBlockState();
        BlockPos spot = at.offset(-10, 0, -2);

        air(level, at.offset(-10, 0, -2), at.offset(-9, 2, 0)); // a hole of six spots, not reached from the hall yet
        put(chief, spot, bed);
        helper.assertTrue(huts(helper, t, HutKind.DEN) == 0 && now(helper, t).food() == 200, "Too small for a Den");
        air(level, at.offset(-10, 0, -2), at.offset(-7, 2, 2));
        put(chief, spot, bed);
        helper.assertTrue(huts(helper, t, HutKind.DEN) == 0 && now(helper, t).food() == 200, "Nobody can walk to it");
        air(level, at.offset(-6, 0, 0), at.offset(-6, 1, 0));
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        level.setBlock(at.offset(-6, 0, 0), door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(at.offset(-6, 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        chief.setShiftKeyDown(true);
        put(chief, spot, bed);
        helper.assertTrue(huts(helper, t, HutKind.DEN) == 0, "Set down sneaking it is only a bed");
        chief.setShiftKeyDown(false);
        put(chief, spot, bed);
        Tribe with = now(helper, t);
        helper.assertTrue(huts(helper, t, HutKind.DEN) == 1 && with.dens() == 1, "It is a Den");
        helper.assertTrue(with.food() == 200 - HutKind.DEN.food(), "for a Den's food: " + with.food());
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.beds(level, with).contains(Vec3.atBottomCenterOf(spot)), "Its bed is slept in");

        put(chief, at.offset(-7, 0, 2), composter);
        helper.assertTrue(huts(helper, t, HutKind.LARDER) == 0 && now(helper, t).food() == with.food(), "One room is one hut");
        helper.assertTrue(TribeHuts.torch(level.getServer(), with).isEmpty(), "It doesn't burn");

        level.setBlock(spot, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.succeedWhen(() -> {
            helper.assertTrue(huts(helper, t, HutKind.DEN) == 0 && now(helper, t).dens() == 0, "Without its bed it is no Den");
            helper.assertTrue(level.getBlockState(at.offset(-7, 0, 2)).is(Blocks.COMPOSTER) && level.getBlockState(at.offset(-6, 0, 0)).is(Blocks.OAK_DOOR), "The room is left as it is");
            int food = now(helper, t).food();
            put(chief, spot, bed);
            helper.assertTrue(huts(helper, t, HutKind.DEN) == 1 && now(helper, t).food() == food, "Set back it is a Den again, for nothing");
            helper.assertTrue(chief.getInventory().countItem(TribeHuts.HUT_STAKE.get()) == 0, "The stake is used up");
            done(helper, t, kin);
        });
    }

    /** Two corners of one great hall are two huts, and a marker in the open is only a block. */
    @GameTest(template = "floor", batch = "tribe_base_rooms_hall")
    public static void aGreatHallHoldsTwoHuts(GameTestHelper helper) {
        BlockPos at = mountain(helper, 8);
        ServerLevel level = helper.getLevel();
        ServerPlayer chief = TestPlayers.mock(helper);
        List<CreatureEntity> kin = new ArrayList<>();
        Tribe t = tribe(helper, chief.getUUID(), at, 1, kin);
        land(level, t);
        put(chief, at.offset(-7, 0, -7), Blocks.COMPOSTER.defaultBlockState());
        put(chief, at.offset(7, 0, 7), Blocks.CAULDRON.defaultBlockState());
        helper.assertTrue(huts(helper, t, HutKind.LARDER) == 1 && now(helper, t).larders() == 1, "A Larder in one corner");
        helper.assertTrue(huts(helper, t, HutKind.MENDER) == 1, "a Mender's Hut in the other");
        helper.assertTrue(dev.primordia.neoforge.tribe.HutLife.mealSpot(level, now(helper, t)).filter(p -> level.getBlockState(p).isAir()).isPresent(), "Dawn meals are eaten in the corner");
        put(chief, at.offset(7, 0, -7), Blocks.FLETCHING_TABLE.defaultBlockState());
        helper.assertTrue(huts(helper, t, HutKind.WATCH_POST) == 0, "No food is left for a Watch Post: " + now(helper, t).food());
        put(chief, at.offset(0, UP + 1, 0), Blocks.NOTE_BLOCK.defaultBlockState());
        helper.assertTrue(huts(helper, t, HutKind.DRUM_CIRCLE) == 0, "Nothing counts under the open sky");
        done(helper, t, kin);
    }
}
