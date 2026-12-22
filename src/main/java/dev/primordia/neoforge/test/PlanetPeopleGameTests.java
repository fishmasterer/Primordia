package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.galaxy.people.Memory;
import dev.primordia.core.galaxy.people.PeopleRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.people.PlanetPeoplesData;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * A planet's people's camps in the game (docs/planet-peoples.md, brief P5-a): a camp is built once and survives a prune
 * and a restart, its ground can't be broken, its members show and hide by range, and the Lift beam takes one away and
 * brings it home.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetPeopleGameTests {
    private PlanetPeopleGameTests() {}

    /** A planet closes when its chunks are done, on other threads, while test ticks race on. */
    private static final int PATIENCE = 60000;

    /** A wooded planet with a tribe of two camps, the first 200 blocks out from the pad. */
    private static PlanetRecipe tribeWorld(String star) {
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", star, 5, PlanetRecipe.Life.NONE);
        var pad = bare.script().pads().get(0);
        var people = new PlanetCharacter.People(77, "ape", 0, List.of(
                new PlanetCharacter.Place(pad.x() + 200, pad.z(), 1, 16, 0),
                new PlanetCharacter.Place(pad.x() + 200, pad.z() + 260, 0, 16, 0)));
        return bare.withCharacter(PlanetCharacter.none(bare.life()).withPeople(PlanetCharacter.Tech.TRIBE, Optional.of(people)));
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        PlanetPeoples.forTestsForget(level.getServer(), recipe.id().dimension());
        return (PlanetLevel) level;
    }

    /** Loads the chunks round a camp now, as a player walking up would. */
    private static void load(ServerLevel level, int x, int z) {
        for (int cx = (x - 40) >> 4; cx <= (x + 40) >> 4; cx++) for (int cz = (z - 40) >> 4; cz <= (z + 40) >> 4; cz++) level.getChunk(cx, cz);
    }

    private static void standAt(ServerPlayer p, ServerLevel level, int x, int z) {
        p.teleportTo(level, x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1, z + 0.5, 0, 0);
    }

    private static void home(GameTestHelper helper, ServerPlayer p) {
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
    }

    private static void assertClosed(GameTestHelper helper, PlanetId id) {
        helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for " + id.dimension() + " to close");
    }

    private static Camp camp(MinecraftServer server, PlanetRecipe r, int i) {
        return PlanetPeoples.of(server, r.id().dimension()).orElseThrow().camps().get(i);
    }

    /** Where a built camp's fire stands: the campfire on its hay bale. */
    private static BlockPos fire(ServerLevel level, Camp c) {
        for (int y = level.getMaxBuildHeight() - 1; y > level.getMinBuildHeight(); y--)
            if (level.getBlockState(new BlockPos(c.x(), y, c.z())).getBlock() instanceof CampfireBlock) return new BlockPos(c.x(), y, c.z());
        return null;
    }

    /**
     * A camp is built the first time a player comes near, once: its signal fire stands on a hay bale and nothing is
     * built again. Its ground can't be broken outside creative. It comes back as it was after a restart, and after a
     * prune its chunks are kept.
     */
    @GameTest(template = "floor", batch = "planet_peoples", timeoutTicks = PATIENCE)
    public static void aCampIsBuiltOnceAndKept(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = tribeWorld("people-built");
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        Camp first = PeopleRules.found(recipe).orElseThrow().camps().get(0), second = PeopleRules.found(recipe).orElseThrow().camps().get(1);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        // Far off: the people are known, nothing is built.
        standAt(p, level, first.x() - 300, first.z());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(PlanetPeoples.of(server, id.dimension()).isPresent() && !camp(server, recipe, 0).built(), "Known, but not built from 300 blocks");
        // Near: built.
        load(level, first.x(), first.z());
        standAt(p, level, first.x() - 100, first.z());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(camp(server, recipe, 0).built() && !camp(server, recipe, 1).built(), "Built from 100 blocks, and only the camp near");
        BlockPos fire = fire(level, first);
        helper.assertTrue(fire != null && level.getBlockState(fire).getValue(CampfireBlock.SIGNAL_FIRE) && level.getBlockState(fire.below()).is(Blocks.HAY_BLOCK),
                "A signal fire on a hay bale at the middle: " + fire);
        // Built once: a change made to it stays.
        BlockPos mark = fire.offset(3, 0, 3);
        level.setBlockAndUpdate(mark, Blocks.GOLD_BLOCK.defaultBlockState());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(level.getBlockState(mark).is(Blocks.GOLD_BLOCK), "Not built again");
        // Held ground.
        helper.assertTrue(!p.gameMode.destroyBlock(mark) && level.getBlockState(mark).is(Blocks.GOLD_BLOCK), "Nobody breaks a block of the camp's ground");
        BlockPos outside = new BlockPos(first.x() + PeopleRules.GROUND + 12, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, first.x() + PeopleRules.GROUND + 12, first.z()) - 1, first.z());
        helper.assertTrue(PlanetPeoples.campAt(level, outside.getX() + 0.5, outside.getZ() + 0.5).isEmpty() && PlanetPeoples.campAt(level, mark.getX() + 0.5, mark.getZ() + 0.5).isPresent(),
                "The held ground is the camp's circle");
        helper.assertTrue(PlanetPeoples.near(level, outside, PeopleRules.NO_COLONY) && !PlanetPeoples.near(level, new BlockPos(first.x() - 100, 0, first.z()), PeopleRules.NO_COLONY),
                "No colony within 64 blocks");
        p.setGameMode(GameType.CREATIVE);
        helper.assertTrue(p.gameMode.destroyBlock(mark) && !level.getBlockState(mark).is(Blocks.GOLD_BLOCK), "In creative it can be");
        p.setGameMode(GameType.SURVIVAL);
        level.setBlockAndUpdate(mark, Blocks.GOLD_BLOCK.defaultBlockState());
        // TNT by the fire leaves the held ground as it was.
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> unblown = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(fire.offset(-7, -2, -7), fire.offset(7, 6, 7))) unblown.put(at.immutable(), level.getBlockState(at));
        level.explode(null, fire.getX() + 4.5, fire.getY() + 1.5, fire.getZ() + 0.5, 4f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        long blown = unblown.entrySet().stream().filter(e -> level.getBlockState(e.getKey()) != e.getValue()).count();
        helper.assertTrue(blown == 0, "An explosion breaks nothing of the camp's ground: " + blown + " blocks changed");
        // Lava poured just outside the ring doesn't flow in.
        int lx = first.x() + PeopleRules.GROUND + 2, ly = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, first.z());
        for (int cx = (first.x() + 6) >> 4; cx <= (lx + 6) >> 4; cx++) for (int cz = (first.z() - 6) >> 4; cz <= (first.z() + 6) >> 4; cz++) level.setChunkForced(cx, cz, true);
        BlockPos lava = new BlockPos(lx, ly, first.z());
        level.setBlockAndUpdate(lava, Blocks.LAVA.defaultBlockState());
        // A restart reads it back as it was.
        PlanetPeople before = PlanetPeoples.of(server, id.dimension()).orElseThrow();
        var back = WorldStoreGameTests.reload(server, PlanetPeoplesData.KIND);
        helper.assertTrue(back.of(id.dimension()).orElseThrow().equals(before), "After a restart the people are as they were");
        helper.assertTrue(second.equals(PeopleRules.found(recipe).orElseThrow().camps().get(1)), "Founded the same every time");
        home(helper, p);
        helper.startSequence().thenIdle(160).thenExecute(() -> {
                    int in = 0, out = 0;
                    for (BlockPos at : BlockPos.betweenClosed(lava.offset(-8, -4, -4), lava.offset(4, 3, 4))) {
                        if (!level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA) || at.equals(lava)) continue;
                        if (PlanetPeoples.held(level, at)) in++;
                        else out++;
                    }
                    helper.assertTrue(out > 0, "The lava spreads outside the ring");
                    helper.assertTrue(in == 0, "But none of it into the camp's ground: " + in);
                    for (int cx = (first.x() + 6) >> 4; cx <= (lx + 6) >> 4; cx++) for (int cz = (first.z() - 6) >> 4; cz <= (first.z() + 6) >> 4; cz++) level.setChunkForced(cx, cz, false);
                })
                .thenIdle(2).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts"))
                .thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
                    int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
                    helper.assertTrue(did[0] >= 4, "The camp's chunks are kept: " + did[0]);
                    PlanetLevel again = (PlanetLevel) RuntimePlanets.open(server, id);
                    load(again, first.x(), first.z());
                    helper.assertTrue(fire(again, first) != null && again.getBlockState(mark).is(Blocks.GOLD_BLOCK), "The camp stands after a prune, with its change");
                    PlanetPeoples.forTestsTick(server);
                    helper.assertTrue(again.getBlockState(mark).is(Blocks.GOLD_BLOCK) && camp(server, recipe, 0).built(), "And is not built again");
                    RuntimePlanets.drop(server, id);
                    PlanetPeoples.forTestsForget(server, id.dimension());
                }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /**
     * A camp's members are creatures only near a player, at most twelve, and go when the player does. The Lift beam
     * takes one: the camp is one fewer and remembers who did it; set down at home it is one more again and takes half
     * the grudge back.
     */
    @GameTest(template = "floor", batch = "planet_peoples", timeoutTicks = PATIENCE)
    public static void membersShowByRangeAndTheBeamTakesOne(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = tribeWorld("people-members");
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        Camp c = PeopleRules.found(recipe).orElseThrow().camps().get(0);
        ServerPlayer p = TestPlayers.mock(helper);
        load(level, c.x(), c.z());
        standAt(p, level, c.x() - 30, c.z());
        PlanetPeoples.forTestsTick(server);
        int pop = camp(server, recipe, 0).population();
        List<CreatureEntity> shown = PeopleMembers.forTestsShown(level, id.dimension(), 0);
        helper.assertTrue(shown.size() == Math.min(PeopleRules.SHOWN, pop) && shown.size() >= PeopleRules.FEWEST, "Near, its members show: " + shown.size() + " of " + pop);
        helper.assertTrue(shown.stream().allMatch(m -> PeopleMembers.isMember(m) && m.genome().isPresent()), "Each one of them, in the people's body");
        helper.assertTrue(PeopleMembers.forTestsShown(level, id.dimension(), 1).isEmpty(), "The far camp shows nobody");
        standAt(p, level, c.x() - 200, c.z());
        load(level, c.x(), c.z());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(PeopleMembers.forTestsShown(level, id.dimension(), 0).isEmpty() && shown.stream().allMatch(CreatureEntity::isRemoved), "Far, they go");
        standAt(p, level, c.x() - 30, c.z());
        load(level, c.x(), c.z());
        PlanetPeoples.forTestsTick(server);
        shown = PeopleMembers.forTestsShown(level, id.dimension(), 0);
        helper.assertTrue(shown.size() == Math.min(PeopleRules.SHOWN, pop), "Back, they show again");

        // The beam.
        BlockPos fire = fire(level, c);
        ShipEntity ship = ShipTools.forTestsShip(p, level, fire.offset(0, 8, 6), dart());
        ship.setNoGravity(true);
        try {
            CreatureEntity one = shown.stream().filter(m -> !PeopleMembers.tagOf(m).orElseThrow().chief()).findFirst().orElseThrow();
            String team = PlanetPeoples.team(server, p.getUUID());
            helper.assertTrue(Specimens.forTestsTake(p, ship, one) && one.isRemoved(), "The beam takes one of them");
            Camp taken = camp(server, recipe, 0);
            helper.assertTrue(taken.population() == pop - 1 && taken.lifted().contains(one.getUUID()), "The camp is one fewer: " + taken.population());
            helper.assertTrue(taken.of(team).stream().anyMatch(m -> m.kind().equals(Memory.STOLE_ONE)), "And remembers who did it");
            PlanetPeoples.forTestsTick(server);
            helper.assertTrue(PeopleMembers.forTestsShown(level, id.dimension(), 0).size() == Math.min(PeopleRules.SHOWN, pop - 1), "One fewer shows");
            helper.assertTrue(Specimens.forTestsSetDown(p, ship), "Set down at the camp");
            Camp home = camp(server, recipe, 0);
            helper.assertTrue(home.population() == pop && home.lifted().isEmpty(), "Home again, one more: " + home.population());
            helper.assertTrue(home.regard(team) == PeopleRules.STOLE_ONE + PeopleRules.RETURNED, "Half the grudge taken back: " + home.regard(team));
            helper.assertTrue(level.getEntity(one.getUUID()) == null, "It walks in among the rest, shown as one of them");
            // A ship with no owner (an empire's, a Corsair's) is no team's, and is not met; a team's ship is.
            ShipEntity nobodys = dev.primordia.neoforge.voyage.Voyage.SHIP.get().create(level);
            helper.assertTrue(nobodys != null && nobodys.owner() == null && !PlanetPeoples.forTestsLand(level, 0, nobodys) && camp(server, recipe, 0).met().isEmpty(),
                    "An ownerless ship down by the camp is not met");
            helper.assertTrue(PlanetPeoples.forTestsLand(level, 0, ship) && camp(server, recipe, 0).met().containsKey(team), "The team's ship is");
            // No claim within 64 blocks of a camp's place, built or not.
            var near = new dev.primordia.core.claim.ChunkRef(id.dimension(), (c.x() + 40) >> 4, c.z() >> 4);
            var unbuilt = PeopleRules.found(recipe).orElseThrow().camps().get(1);
            var byUnbuilt = new dev.primordia.core.claim.ChunkRef(id.dimension(), unbuilt.x() >> 4, (unbuilt.z() + 50) >> 4);
            var far = new dev.primordia.core.claim.ChunkRef(id.dimension(), (c.x() - 150) >> 4, c.z() >> 4);
            var me = dev.primordia.core.claim.Claimant.player(p.getUUID());
            helper.assertTrue(dev.primordia.neoforge.claim.Claims.claim(server, near, me, 0, p.getUUID()) == dev.primordia.core.claim.ClaimMap.Result.TAKEN
                    && dev.primordia.neoforge.claim.Claims.claim(server, byUnbuilt, me, 0, p.getUUID()) == dev.primordia.core.claim.ClaimMap.Result.TAKEN, "No claim by a camp");
            helper.assertTrue(dev.primordia.neoforge.claim.Claims.claim(server, far, me, 0, p.getUUID()) == dev.primordia.core.claim.ClaimMap.Result.CLAIMED, "Far off, a claim stands");
            dev.primordia.neoforge.claim.Claims.unclaim(server, far, me);
        } finally {
            ship.discard();
        }
        home(helper, p);
        RuntimePlanets.drop(server, id);
        PlanetPeoples.forTestsForget(server, id.dimension());
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    private static ShipLayout dart() {
        return ShipLayout.starter(Hull.DART).with(ShipPart.LIFT_BEAM);
    }
}
