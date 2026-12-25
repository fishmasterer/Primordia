package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.voyage.FindRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Finds;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Pins;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * The finds that do something (planets brief P3): each works once for each team, a chest gives each player their own
 * share, and a fighting ring wakes for one team at a time. Each test has a planet of its own, with one find on it.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FindGameTests {
    private FindGameTests() {}

    /** As in RuntimePlanetGameTests: a planet closes on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    /** Where a site's block of a role is, in a planet's world. */
    static BlockPos on(ServerLevel level, Site site, SiteShapes.Role role) {
        int[] at = SiteShapes.where(site, role);
        int foot = level.getChunkSource().getGenerator().getBaseHeight(site.x(), site.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
        return new BlockPos(site.x() + at[0], foot + at[1], site.z() + at[2]);
    }

    /** A planet with one find of a kind on it, made. */
    static PlanetLevel planet(GameTestHelper helper, String star, Site.Kind kind) {
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", star, 5, PlanetRecipe.Life.NONE);
        Site site = PlanetSites.one(bare, kind).orElseThrow(() -> new IllegalStateException("No room for a " + kind));
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), bare.withSites(List.of(site)));
        helper.assertTrue(level instanceof PlanetLevel, "The planet is made");
        return (PlanetLevel) level;
    }

    private static Site site(PlanetLevel level) {
        return level.recipe().sites().get(0);
    }

    static ServerPlayer at(GameTestHelper helper, PlanetLevel level, BlockPos pos) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.teleportTo(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 0, 0);
        return p;
    }

    static void forget(MinecraftServer server, String planet, ServerPlayer... players) {
        for (ServerPlayer p : players) {
            Finds.forTestsForget(server, p.getUUID());
            PlanetLife.forTestsForget(server, p.getUUID(), planet);
        }
    }

    static void drop(GameTestHelper helper, PlanetLevel level) {
        PlanetId id = level.recipe().id();
        RuntimePlanets.drop(helper.getLevel().getServer(), id);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }

    private static boolean used(ServerPlayer p, PlanetLevel level) {
        return Voyage.Data.get(p.server).teamFinds(p.getUUID(), level.recipe().id().dimension()).contains(FindRules.USED + 0);
    }

    /** The sight glass charts one star for a team, once; another team gets one of its own. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void observatoryChartsAStarForEachTeam(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-observatory", Site.Kind.OBSERVATORY);
        BlockPos glass = on(level, site(level), SiteShapes.Role.USE);
        helper.assertTrue(level.getBlockState(glass).is(Voyage.FIND.get()) && level.getBlockState(glass).getValue(Finds.WORKS) == Finds.Works.OBSERVATORY, "The sight glass stands at " + glass);
        ServerPlayer a = at(helper, level, glass), b = at(helper, level, glass);
        forget(server, level.recipe().id().dimension(), a, b);
        int before = Galaxies.Data.get(server).charted(a.getUUID()).size();
        Finds.forTestsWork(a, glass);
        helper.assertTrue(Galaxies.Data.get(server).charted(a.getUUID()).size() == before + 1 && used(a, level), "It charts one star for the first team");
        String planet = level.recipe().id().dimension();
        helper.assertTrue(GlobePin.unpack(Pins.all(a).getIntArray(planet)).stream().map(GlobePin::kind).toList().equals(List.of(GlobePin.Kind.FIND)), "It is pinned on the planet's globe for them");
        helper.assertTrue(!Pins.all(b).contains(planet), "And not for a team that hasn't been: to them it is only a signal");
        Finds.forTestsWork(a, glass);
        helper.assertTrue(Galaxies.Data.get(server).charted(a.getUUID()).size() == before + 1, "Only once");
        Finds.forTestsWork(b, glass);
        helper.assertTrue(Galaxies.Data.get(server).charted(b.getUUID()).size() == 1 && used(b, level), "The second team is not left with a spent find");
        forget(server, level.recipe().id().dimension(), a, b);
        drop(helper, level);
    }

    /** The garden gives its strange plant's seeds to each team once, and the plant grows nowhere else on the planet. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void gardenGivesItsSeedsToEachTeamOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-garden", Site.Kind.GARDEN);
        String[] plant = FindRules.gardenPlant(site(level).seed(), level.recipe().script().groundBlocks());
        helper.assertTrue(!level.recipe().script().groundBlocks().contains(plant[0]), "It grows something the planet has nowhere else: " + plant[0]);
        BlockPos urn = on(level, site(level), SiteShapes.Role.USE);
        ServerPlayer a = at(helper, level, urn), b = at(helper, level, urn);
        forget(server, level.recipe().id().dimension(), a, b);
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(plant[1]));
        Finds.forTestsWork(a, urn);
        Finds.forTestsWork(a, urn);
        helper.assertTrue(a.getInventory().countItem(item) == FindRules.SEEDS, "The first team gets " + FindRules.SEEDS + " seeds, once: " + a.getInventory().countItem(item));
        Finds.forTestsWork(b, urn);
        helper.assertTrue(b.getInventory().countItem(item) == FindRules.SEEDS, "So does the second");
        helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(on(level, site(level), SiteShapes.Role.PLANT)).getBlock()).toString().equals(plant[0]), "The garden grows it");
        forget(server, level.recipe().id().dimension(), a, b);
        drop(helper, level);
    }

    /** The archive names a star the team has never been to, once for each team. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void archiveGivesEachTeamAClue(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-archive", Site.Kind.ARCHIVE);
        BlockPos tablet = on(level, site(level), SiteShapes.Role.USE);
        ServerPlayer a = at(helper, level, tablet), b = at(helper, level, tablet);
        forget(server, level.recipe().id().dimension(), a, b);
        Finds.forTestsWork(a, tablet);
        helper.assertTrue(used(a, level) && !used(b, level), "The first team reads it");
        Finds.forTestsWork(b, tablet);
        helper.assertTrue(used(b, level), "And the second");
        forget(server, level.recipe().id().dimension(), a, b);
        drop(helper, level);
    }

    /** The lamp pillar lights only with a fire, and only for the team that lit it, for a day. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void lampPillarLightsForItsTeam(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-beacon", Site.Kind.BEACON);
        String planet = level.recipe().id().dimension();
        BlockPos lamp = on(level, site(level), SiteShapes.Role.USE);
        ServerPlayer a = at(helper, level, lamp), b = at(helper, level, lamp);
        forget(server, planet, a, b);
        Finds.forTestsWork(a, lamp);
        long now = server.overworld().getGameTime();
        helper.assertTrue(!FindRules.lit(Voyage.Data.get(server).litUntil(a.getUUID(), planet), now), "A hand alone doesn't light it");
        helper.assertTrue(Finds.forTestsLight(a, lamp), "A fire does");
        helper.assertTrue(FindRules.lit(Voyage.Data.get(server).litUntil(a.getUUID(), planet), now)
                && Voyage.Data.get(server).litUntil(a.getUUID(), planet) <= now + FindRules.BEACON_TICKS, "For a day");
        helper.assertTrue(!FindRules.lit(Voyage.Data.get(server).litUntil(b.getUUID(), planet), now), "Not for another team");
        helper.assertTrue(Finds.fire(new ItemStack(Items.FLINT_AND_STEEL)) && !Finds.fire(new ItemStack(Items.STICK)), "Flint and steel is a fire; a stick is not");
        forget(server, planet, a, b);
        drop(helper, level);
    }

    /** The lens at an ice tomb reads a creature that lives nowhere now into the journal; its DNA is each team's once. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void iceTombIsReadWithTheLens(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-ice", Site.Kind.ICE_TOMB);
        Site tomb = site(level);
        BlockPos chest = on(level, tomb, SiteShapes.Role.CHEST);
        ServerPlayer a = at(helper, level, chest), b = at(helper, level, chest);
        forget(server, level.recipe().id().dimension(), a, b);
        int species = dev.primordia.neoforge.data.Journals.get(a).species().size();
        helper.assertTrue(Finds.forTestsReadTomb(a), "The lens reads it");
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(a).species().size() == species + 1 && used(a, level), "It is in their journal");
        helper.assertTrue(Finds.forTestsReadTomb(b) && used(b, level), "A second team reads it too");
        ServerPlayer far = at(helper, level, chest.offset(200, 0, 0));
        helper.assertTrue(!Finds.forTestsReadTomb(far), "Not from far off");
        forget(server, level.recipe().id().dimension(), a, b, far);
        drop(helper, level);
    }

    /** Two players open one chest: each gets their own share, once, and the chest itself never empties. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void eachPlayerHasTheirOwnShareOfAChest(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-share", Site.Kind.PROBE);
        BlockPos chest = RuntimePlanetGameTests.chest(helper, level, site(level));
        ServerPlayer a = at(helper, level, chest), b = at(helper, level, chest);
        forget(server, level.recipe().id().dimension(), a, b);
        var here = Finds.forTestsAt(level, chest, SiteShapes.Role.CHEST).orElseThrow();
        var first = Finds.takeShare(a, here, chest);
        helper.assertTrue(!first.isEmpty(), "The first player gets a share");
        helper.assertTrue(!Finds.takeShare(b, here, chest).isEmpty(), "So does the second: no race to the chest");
        helper.assertTrue(Finds.takeShare(a, here, chest).isEmpty() && Finds.takeShare(b, here, chest).isEmpty(), "Each once");
        helper.assertTrue(FindRules.shareSeed(1, 0, 2, a.getUUID()) != FindRules.shareSeed(1, 0, 2, b.getUUID())
                && FindRules.shareSeed(1, 0, 2, a.getUUID()) == FindRules.shareSeed(1, 0, 2, a.getUUID()), "Each player's share is their own, and the same however often it is asked for");
        helper.assertTrue(level.getBlockEntity(chest) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c && c.isEmpty(), "Nothing was taken out of the chest itself");
        forget(server, level.recipe().id().dimension(), a, b);
        drop(helper, level);
    }

    /** Right-clicks a block as a player would, and says whether something took the click instead of the block. */
    private static boolean clickTaken(ServerPlayer p, BlockPos pos) {
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false);
        return net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                p, net.minecraft.world.InteractionHand.MAIN_HAND, pos, hit)).isCanceled();
    }

    /**
     * A chest at a find's chest place that was built before shares, with its loot table still on it or with things a
     * player stored, opens as a chest; only an empty one gives shares.
     */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void oldChestsOpenAsBefore(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-old-chest", Site.Kind.PROBE);
        BlockPos chest = RuntimePlanetGameTests.chest(helper, level, site(level));
        ServerPlayer a = at(helper, level, chest);
        forget(server, level.recipe().id().dimension(), a);
        var box = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chest);
        box.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON, 7L);
        helper.assertFalse(clickTaken(a, chest), "A chest with its old loot table opens as a chest");
        box.setLootTable(null);
        box.setItem(0, new ItemStack(Items.DIAMOND));
        helper.assertFalse(clickTaken(a, chest), "So does one with something stored in it");
        helper.assertTrue(box.getItem(0).is(Items.DIAMOND), "And what is in it stays");
        box.clearContent();
        helper.assertTrue(clickTaken(a, chest), "An empty one gives a share instead");
        forget(server, level.recipe().id().dimension(), a);
        drop(helper, level);
    }

    /** No one can break, blow up or push away a find's chest, so a second player still gets their share. */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void findChestStaysForEveryone(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-kept-chest", Site.Kind.PROBE);
        BlockPos chest = RuntimePlanetGameTests.chest(helper, level, site(level));
        ServerPlayer a = at(helper, level, chest), b = at(helper, level, chest);
        forget(server, level.recipe().id().dimension(), a, b);
        // A mock player always counts as creative, and creative may build and unbuild anything; a fake one is in survival.
        var breaker = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(a.getUUID(), "breaker"));
        helper.assertFalse(breaker.gameMode.destroyBlock(chest), "A player can't break it");
        level.explode(null, chest.getX() + 1.5, chest.getY() + 0.5, chest.getZ() + 0.5, 4f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        var state = level.getBlockState(chest);
        helper.assertTrue(state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock, "A blast leaves it standing");
        helper.assertFalse(net.minecraft.world.level.block.piston.PistonBaseBlock.isPushable(state, level, chest, net.minecraft.core.Direction.NORTH, false, net.minecraft.core.Direction.NORTH),
                "A piston can't move it");
        var here = Finds.forTestsAt(level, chest, SiteShapes.Role.CHEST).orElseThrow();
        helper.assertTrue(!Finds.takeShare(b, here, chest).isEmpty(), "So the second player still gets their share");
        forget(server, level.recipe().id().dimension(), a, b);
        drop(helper, level);
    }

    /**
     * A fighting ring wakes for the first team to step in, won't wake for a second while that fight is on, pays
     * everyone in the ring when its champion falls, and sleeps from then on for their teams but not for a third.
     */
    @GameTest(template = "floor", batch = "finds", timeoutTicks = PATIENCE)
    public static void ringFightsOneTeamAtATime(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = planet(helper, "find-ring", Site.Kind.RING);
        String planet = level.recipe().id().dimension();
        Site ring = site(level);
        int foot = level.getChunkSource().getGenerator().getBaseHeight(ring.x(), ring.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
        BlockPos floor = new BlockPos(ring.x(), foot - SiteShapes.RING_DEPTH, ring.z());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.setChunkForced((ring.x() >> 4) + dx, (ring.z() >> 4) + dz, true);
        ServerPlayer a = TestPlayers.mock(helper), b = TestPlayers.mock(helper), c = TestPlayers.mock(helper);
        forget(server, planet, a, b, c);
        a.teleportTo(level, floor.getX() + 3.5, floor.getY(), floor.getZ() + 0.5, 0, 0);
        UUID[] guardian = new UUID[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(ring.x() >> 4, ring.z() >> 4)), "Waiting for the ring's chunk"))
                .thenExecute(() -> {
            Finds.forTestsSecond(a);
            var g = Finds.forTestsGuardian(level, planet, 0);
            helper.assertTrue(g.isPresent() && Finds.forTestsFighting(planet, 0).orElseThrow().equals(a.getUUID()), "Stepping in wakes its champion for the first team");
            guardian[0] = g.get().getUUID();
            b.teleportTo(level, floor.getX() - 3.5, floor.getY(), floor.getZ() + 0.5, 0, 0);
            Finds.forTestsSecond(b);
            helper.assertTrue(Finds.forTestsFighting(planet, 0).orElseThrow().equals(a.getUUID()) && Finds.forTestsGuardian(level, planet, 0).orElseThrow().getUUID().equals(guardian[0]),
                    "A second team stepping in wakes nothing while the fight is on");
            g.get().kill();
            helper.assertTrue(PlanetLife.firsts(a, planet).contains(FindRules.RING + 0) && PlanetLife.firsts(b, planet).contains(FindRules.RING + 0),
                    "Everyone in the ring is paid (" + FindRules.RING_DNA + " DNA each, to a player who has hatched)");
            helper.assertTrue(used(a, level) && used(b, level) && Finds.forTestsFighting(planet, 0).isEmpty(), "Both teams have beaten it");
            Finds.forTestsSecond(a);
            helper.assertTrue(Finds.forTestsGuardian(level, planet, 0).isEmpty(), "It sleeps for a team that beat it");
            c.teleportTo(level, floor.getX() + 0.5, floor.getY(), floor.getZ() + 3.5, 0, 0);
            Finds.forTestsSecond(c);
            var again = Finds.forTestsGuardian(level, planet, 0);
            helper.assertTrue(again.isPresent() && !again.get().getUUID().equals(guardian[0]), "It wakes again for a team that hasn't");
            again.get().discard();
            forget(server, planet, a, b, c);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.setChunkForced((ring.x() >> 4) + dx, (ring.z() >> 4) + dz, false);
            RuntimePlanets.drop(server, level.recipe().id());
        }).thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(level.recipe().id()) && !RuntimePlanets.isFiling(level.recipe().id()), "Waiting for the planet to close")).thenSucceed();
    }
}
