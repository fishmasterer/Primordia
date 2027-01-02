package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.Camp;
import dev.primordia.core.civ.rival.CityNeeds;
import dev.primordia.core.galaxy.people.Need;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PeopleMood;
import dev.primordia.core.galaxy.people.PeopleNeeds;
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
import dev.primordia.neoforge.voyage.people.CampAsks;
import dev.primordia.neoforge.voyage.people.PeopleDeals;
import dev.primordia.neoforge.voyage.people.PeopleMembers;
import dev.primordia.neoforge.voyage.people.PeopleStars;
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
        return tribeWorld(star, PlanetRecipe.Life.NONE);
    }

    private static PlanetRecipe tribeWorld(String star, PlanetRecipe.Life life) {
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", star, 5, life);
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
            helper.assertTrue(taken.of(team).containsKey(PeopleMemory.STOLE_ONE), "And remembers who did it");
            PlanetPeoples.forTestsTick(server);
            helper.assertTrue(PeopleMembers.forTestsShown(level, id.dimension(), 0).size() == Math.min(PeopleRules.SHOWN, pop - 1), "One fewer shows");
            helper.assertTrue(Specimens.forTestsSetDown(p, ship), "Set down at the camp");
            Camp home = camp(server, recipe, 0);
            helper.assertTrue(home.population() == pop && home.lifted().isEmpty(), "Home again, one more: " + home.population());
            helper.assertTrue(PeopleMood.mood(home, team) == -10, "Half the grudge taken back: " + PeopleMood.mood(home, team));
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

    /**
     * Dealing with a camp on foot (brief P5-b): food handed to the chief and dropped by the fire are gifts; a tune at
     * their fire is a performance; a hungry camp's need is met by food and pays a second team that brought it the same
     * day; a camp Liked by one team takes no harm from another; beating its chief is a raid that takes half its store
     * and leaves it fearing the raider; and at Friendly a member joins whoever asks.
     */
    @GameTest(template = "floor", batch = "planet_peoples", timeoutTicks = PATIENCE)
    public static void dealingWithACamp(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = tribeWorld("people-dealings");
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        Camp c = PeopleRules.found(recipe).orElseThrow().camps().get(0);
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        q.setGameMode(GameType.SURVIVAL);
        load(level, c.x(), c.z());
        standAt(p, level, c.x() - 6, c.z());
        standAt(q, level, c.x() + 6, c.z());
        PlanetPeoples.forTestsTick(server);
        String a = PlanetPeoples.team(server, p.getUUID()), b = PlanetPeoples.team(server, q.getUUID());
        helper.assertTrue(!a.equals(b), "Two teams");
        List<CreatureEntity> shown = PeopleMembers.forTestsShown(level, id.dimension(), 0);
        CreatureEntity chief = shown.stream().filter(m -> PeopleMembers.tagOf(m).orElseThrow().chief()).findFirst().orElseThrow();
        // A gift handed to the chief.
        int food = camp(server, recipe, 0).food();
        net.minecraft.world.item.ItemStack beef = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 8);
        PeopleDeals.forTestsUse(p, chief, beef);
        Camp gifted = camp(server, recipe, 0);
        helper.assertTrue(beef.isEmpty() && gifted.food() > food && gifted.of(a).containsKey(PeopleMemory.GIFT), "The chief takes food as a gift");
        double first = gifted.of(a).get(PeopleMemory.GIFT).value();
        // And food dropped by the fire.
        BlockPos fire = fire(level, c);
        var bread = new net.minecraft.world.entity.item.ItemEntity(level, fire.getX() + 1.5, fire.getY() + 1.5, fire.getZ() + 0.5,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 4));
        bread.setThrower(p);
        level.addFreshEntity(bread);
        PeopleDeals.forTestsTick(level, 0);
        helper.assertTrue(bread.isRemoved() && camp(server, recipe, 0).of(a).get(PeopleMemory.GIFT).value() > first, "Food dropped by the fire is a gift too");
        // A performance at their fire.
        PeopleDeals.forTestsPlayed(p);
        helper.assertTrue(camp(server, recipe, 0).of(a).containsKey(PeopleMemory.SOCIAL), "A tune at their fire is remembered");
        helper.assertTrue(!camp(server, recipe, 0).of(b).containsKey(PeopleMemory.SOCIAL), "Only by the team that played it");
        // A hungry camp's need: food meets it, and a second team that brings food the same day is paid too.
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        PlanetPeople pp = PlanetPeoples.of(server, id.dimension()).orElseThrow();
        PlanetPeoples.forTestsPut(server, pp.camp(0, x -> x.withNeed(dev.primordia.core.galaxy.people.Need.of(dev.primordia.core.galaxy.people.Need.Kind.HUNGRY, day, -1, ""))));
        PeopleDeals.forTestsGift(p, id.dimension(), 0, 64);
        Camp met = camp(server, recipe, 0);
        helper.assertTrue(met.need().paid().contains(a) && met.of(a).containsKey(PeopleMemory.NEED_MET), "Food meets the hungry camp's need: " + met.need());
        PeopleDeals.forTestsGift(q, id.dimension(), 0, 64);
        met = camp(server, recipe, 0);
        helper.assertTrue(met.need().paid().contains(b) && met.of(b).containsKey(PeopleMemory.NEED_MET), "The second team that brought it today is paid too");
        helper.assertTrue(PeopleMood.band(met, a).atLeast(PeopleMood.Band.LIKED), "The first team is Liked now: " + PeopleMood.mood(met, a));
        // The floor between teams: a camp Liked by one team takes no harm from another.
        PeopleDeals.forTestsHarm(q, PlanetPeoples.of(server, id.dimension()).orElseThrow(), 0);
        helper.assertTrue(camp(server, recipe, 0).harm() == 0 && !camp(server, recipe, 0).of(b).containsKey(PeopleMemory.HARM), "Shielded by the team that likes it");
        // A raid: the second team beats the chief.
        int store = camp(server, recipe, 0).food();
        chief.hurt(level.damageSources().playerAttack(q), 10000);
        Camp raided = camp(server, recipe, 0);
        helper.assertTrue(!chief.isAlive() && raided.of(b).containsKey(PeopleMemory.RAID) && raided.of(b).containsKey(PeopleMemory.KILL), "Beating the chief is a raid, remembered");
        helper.assertTrue(raided.food() == store - store / 2 && raided.fears(b) && !raided.fears(a), "It gives up half its store and fears the raider: " + raided.food() + " of " + store);
        helper.assertTrue(raided.chiefDown(day) && raided.chiefDownUntil() == day + 1,
                "Shielded by the team that likes it, its chief is back at the next dawn: " + raided.chiefDownUntil());
        PeopleDeals.forTestsKilled(q, PeopleMembers.tagOf(chief).orElseThrow(), chief.position());
        helper.assertTrue(camp(server, recipe, 0).food() == raided.food() && camp(server, recipe, 0).chiefDownUntil() == day + 1,
                "A second raid the same day takes no more of the store, nor keeps the chief down longer");
        helper.assertTrue(!level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, chief.getBoundingBox().inflate(4),
                i -> i.getItem().is(net.minecraft.world.item.Items.BREAD)).isEmpty(), "Its store is carried off");
        // At Friendly, one member joins whoever asks.
        PlanetPeople now = PlanetPeoples.of(server, id.dimension()).orElseThrow();
        for (int d = 1; d <= 3; d++) now = PeopleMood.remember(now, 0, a, PeopleMemory.NEED_MET, 1, day + d).people();
        PlanetPeoples.forTestsPut(server, now);
        CreatureEntity one = PeopleMembers.forTestsShown(level, id.dimension(), 0).stream()
                .filter(m -> !PeopleMembers.tagOf(m).orElseThrow().chief() && !m.isBaby()).findFirst().orElseThrow();
        int pop = camp(server, recipe, 0).population();
        p.setShiftKeyDown(true);
        PeopleDeals.forTestsUse(p, one, net.minecraft.world.item.ItemStack.EMPTY);
        p.setShiftKeyDown(false);
        Camp joined = camp(server, recipe, 0);
        helper.assertTrue(one.isTame() && one.isOwnedBy(p) && !PeopleMembers.isMember(one), "At Friendly a member joins the one who asked");
        helper.assertTrue(joined.population() == pop - 1 && joined.crew().contains(a) && joined.of(a).containsKey(PeopleMemory.RECRUIT), "The camp is one fewer and remembers it");
        one.discard();
        home(helper, p);
        home(helper, q);
        RuntimePlanets.drop(server, id);
        PlanetPeoples.forTestsForget(server, id.dimension());
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    private static void need(MinecraftServer server, PlanetRecipe r, Need.Kind k, long since, String item) {
        PlanetPeoples.forTestsPut(server, PlanetPeoples.of(server, r.id().dimension()).orElseThrow().camp(0, x -> x.withNeed(Need.of(k, since, -1, item))));
    }

    private static void wear(ServerPlayer p, String... parts) {
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        for (String part : parts) g = dev.primordia.core.genome.GenomeEdits.addPart(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        dev.primordia.neoforge.form.Forms.set(p, Optional.of(g));
    }

    /**
     * What a camp's people can't do themselves is done as a city's asks are: a thing is gathered out in the dark and handed to the chief, a lost young
     * one is found and brought home, and a beast is won over or frightened off. The first of each kind teaches the team, once.
     */
    @GameTest(template = "floor", batch = "planet_peoples", timeoutTicks = PATIENCE)
    public static void aCampAsksForWhatItsOwnBodyCant(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = tribeWorld("people-gaps", new PlanetRecipe.Life("mycel", 3, false, 0, 0).at(List.of(0)));
        PlanetId id = recipe.id();
        String planet = id.dimension();
        PlanetLevel level = make(helper, recipe);
        Camp c = PeopleRules.found(recipe).orElseThrow().camps().get(0);
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        q.setGameMode(GameType.SURVIVAL);
        load(level, c.x(), c.z());
        standAt(p, level, c.x() - 6, c.z());
        PlanetPeoples.forTestsTick(server);
        String team = PlanetPeoples.team(server, p.getUUID());
        // What it may ask is a city's rule, read off this people's body.
        var asks = CampAsks.forTestsGaps(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        var folk = CityNeeds.Folk.of(PeopleMembers.body(level).orElseThrow(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE, dev.primordia.core.dwell.Dwelling.LAND);
        helper.assertTrue(CityNeeds.asks(folk, true).containsAll(asks), "Only what its body lacks: " + asks);
        helper.assertTrue(asks.stream().anyMatch(a -> a.kind() == dev.primordia.core.civ.rival.CityMissions.Kind.FIND) == CityNeeds.loses(folk), "A people with a nose loses nobody: " + asks);

        // A thing from the dark: shown to who comes near, gathered, and handed over.
        need(server, recipe, Need.Kind.FETCH, 3, "dark|minecraft:glow_berries");
        BlockPos spot = CampAsks.forTestsSpot(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        helper.assertTrue(spot != null && !PlanetPeoples.near(level, spot, 16), "It lies somewhere clear of the camps: " + spot);
        helper.assertTrue(CampAsks.forTestsThing(planet, 0).isEmpty(), "Nothing stands there with nobody near");
        load(level, spot.getX(), spot.getZ());
        q.teleportTo(level, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(CampAsks.forTestsThing(planet, 0).isPresent(), "Who comes near sees it");
        for (int i = 0; i < CityNeeds.TAKES + 2; i++) {
            BlockPos at = CampAsks.forTestsSpot(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
            p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            q.teleportTo(level, c.x() + 6.5, 100, c.z(), 0, 0);
            PlanetPeoples.forTestsTick(server);
        }
        int slot = -1;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(net.minecraft.world.item.Items.GLOW_BERRIES)) slot = i;
        helper.assertTrue(slot >= 0, "Gathered");
        standAt(p, level, c.x() - 6, c.z());
        PlanetPeoples.forTestsTick(server);
        helper.assertTrue(CampAsks.forTestsThing(planet, 0).isEmpty(), "Put away when everybody left");
        CreatureEntity chief = PeopleMembers.forTestsShown(level, planet, 0).stream().filter(m -> PeopleMembers.tagOf(m).orElseThrow().chief()).findFirst().orElseThrow();
        PeopleDeals.forTestsUse(p, chief, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOW_BERRIES));
        helper.assertTrue(camp(server, recipe, 0).need().open(), "Berries from elsewhere are a gift of food, not what it asked for");
        PeopleDeals.forTestsUse(p, chief, p.getInventory().getItem(slot));
        Camp met = camp(server, recipe, 0);
        helper.assertTrue(met.need().paid().contains(team) && met.of(team).containsKey(PeopleMemory.NEED_MET) && p.getInventory().getItem(slot).isEmpty(), "Handed to the chief: " + met.need());
        helper.assertTrue(!PeopleNeeds.teaches(met, team, Need.Kind.FETCH) && PeopleNeeds.teaches(met, team, Need.Kind.LOST), "It taught this once: " + met.taught());

        // A lost young one: it stays where it is until it is found, then it is brought home.
        need(server, recipe, Need.Kind.LOST, 4, "");
        PlanetPeoples.forTestsTick(server);
        CreatureEntity young = PeopleMembers.forTestsLost(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        helper.assertTrue(young != null && young.isInvulnerable(), "It is out there, and nothing takes it");
        load(level, young.getBlockX(), young.getBlockZ());
        p.teleportTo(level, young.getX() + 2, young.getY(), young.getZ(), 0, 0);
        PeopleDeals.forTestsTick(level, 0);
        helper.assertTrue(!young.isInvulnerable() && camp(server, recipe, 0).need().open(), "Found, it has still to come home");
        BlockPos fire = fire(level, c);
        young.teleportTo(fire.getX() + 2.5, fire.getY(), fire.getZ() + 0.5);
        p.teleportTo(level, fire.getX() + 4.5, fire.getY(), fire.getZ() + 0.5, 0, 0);
        PeopleDeals.forTestsTick(level, 0);
        helper.assertTrue(young.isRemoved() && !camp(server, recipe, 0).need().open(), "Brought home");

        // A beast: won over, it is nothing of the camp's any more.
        need(server, recipe, Need.Kind.BEAST, 5, "");
        CreatureEntity beast = PeopleMembers.forTestsBeast(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        helper.assertTrue(beast != null, "A living planet has a hunter");
        beast.setNoAi(true);
        beast.markImpressedBy(p.getUUID());
        PeopleDeals.forTestsTick(level, 0);
        helper.assertTrue(!camp(server, recipe, 0).need().open() && beast.isAlive() && !beast.isRemoved(), "Won over, and it lives");
        beast.discard();
        // Hurt, another runs from a roar.
        need(server, recipe, Need.Kind.BEAST, 6, "");
        CreatureEntity next = PeopleMembers.forTestsBeast(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        helper.assertTrue(next != null && next != beast, "Another comes");
        next.setNoAi(true);
        PeopleDeals.forTestsTick(level, 0);
        next.discard(); // put away, as when everybody leaves
        PeopleDeals.forTestsTick(level, 0);
        helper.assertTrue(camp(server, recipe, 0).need().open(), "Put away is not driven off");
        next = PeopleMembers.forTestsBeast(level, PlanetPeoples.of(server, planet).orElseThrow(), 0);
        next.setNoAi(true);
        PeopleDeals.forTestsTick(level, 0);
        next.setHealth(next.getMaxHealth() * 0.2f);
        p.teleportTo(level, next.getX() + 2, next.getY(), next.getZ(), 0, 0);
        wear(p);
        dev.primordia.neoforge.civ.rival.GapAsks.roared(p);
        helper.assertTrue(camp(server, recipe, 0).need().open(), "Not from a body that frightens nobody");
        wear(p, "detail_horns");
        dev.primordia.neoforge.civ.rival.GapAsks.roared(p);
        helper.assertTrue(!camp(server, recipe, 0).need().open() && next.isAlive(), "Hurt, it runs from a roar");
        next.discard();
        home(helper, p);
        home(helper, q);
        RuntimePlanets.drop(server, id);
        PlanetPeoples.forTestsForget(server, planet);
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    private static ShipLayout dart() {
        return ShipLayout.starter(Hull.DART).with(ShipPart.LIFT_BEAM);
    }

    /** A people whose every camp is a town's friend brings it their star, if nobody holds it, for as long as they live there. */
    @GameTest(template = "floor", batch = "planet_peoples", timeoutTicks = 100)
    public static void aFriendlyPeopleBringsItsStar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        MinecraftServer server = p.server;
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Kinwell").orElseThrow();
        var land = dev.primordia.neoforge.voyage.EmpireRealms.forTestsLand(server);
        var g = dev.primordia.neoforge.voyage.Galaxies.galaxy(server);
        var free = g.stars().stream().filter(s -> !land.containsKey(s.address()) && s.address() != g.home().address() && !g.gloam(s)).findFirst().orElseThrow();
        String planet = dev.primordia.core.galaxy.StarPlanets.id(free.address(), 0).dimension(), team = PlanetPeoples.team(server, p.getUUID());
        String ours = dev.primordia.core.galaxy.EmpireLand.TOWN + town.id();
        PlanetPeople found = PeopleRules.found(tribeWorld("people-star")).orElseThrow();
        PlanetPeople people = new PlanetPeople(planet, found.seed(), found.day(), found.camps(), found.bonds());
        try {
            PlanetPeoples.forTestsPut(server, people);
            PeopleStars.dawn(server);
            helper.assertTrue(!land.containsKey(free.address()) && PeopleStars.bar(server, planet, team).orElse(-1) == 0, "Strangers bring nothing");
            PlanetPeoples.forTestsPut(server, people.withAllies(List.of(team)));
            land.put(free.address(), dev.primordia.core.galaxy.EmpireLand.TOWN + java.util.UUID.randomUUID());
            PeopleStars.dawn(server);
            helper.assertTrue(!ours.equals(land.get(free.address())), "Nor a star somebody holds");
            land.remove(free.address());
            PeopleStars.dawn(server);
            helper.assertTrue(ours.equals(land.get(free.address())) && PeopleStars.bar(server, planet, team).orElse(-1) == 100, "Friends bring their star");
            helper.assertTrue(dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == dev.primordia.core.moment.VoyageBeats.Kind.STAR).count() == 1, "And its scene, once");
            PeopleStars.dawn(server);
            helper.assertTrue(dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == dev.primordia.core.moment.VoyageBeats.Kind.STAR).count() == 1, "Not at every dawn");
            PlanetPeoples.forTestsForget(server, planet);
            PeopleStars.dawn(server);
            helper.assertTrue(!land.containsKey(free.address()), "Which is nobody's once they are gone");
        } finally {
            PlanetPeoples.forTestsForget(server, planet);
            land.remove(free.address());
        }
        helper.succeed();
    }
}
