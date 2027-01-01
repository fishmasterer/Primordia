package dev.primordia.neoforge.test;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetLives;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.terrain.StampField;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.SpawnConditions;
import dev.primordia.core.wild.spawn.SpawnRules;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import dev.primordia.neoforge.wild.spawn.WildSpawning;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanetData;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import dev.primordia.neoforge.worldgen.StampPaintFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Planets made while the server runs (docs/runtime-planets.md). The game test server has no planet in its data packs,
 * so every one here is truly made at runtime. Each test has a planet of its own and drops it at the end.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RuntimePlanetGameTests {
    private RuntimePlanetGameTests() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** A planet closes when its chunks are done, on other threads, while test ticks race on: so many ticks, about a minute. No test waits it out unless it fails. */
    private static final int PATIENCE = 60000;

    private static PlanetRecipe moon(String star, long seed) {
        return TestPlanets.moon(new PlanetId("gametest-" + star, 0), seed);
    }

    private static PlanetLevel make(GameTestHelper helper, PlanetRecipe recipe) {
        ServerLevel level = RuntimePlanets.make(helper.getLevel().getServer(), recipe);
        helper.assertTrue(level instanceof PlanetLevel, "The planet " + recipe.id().dimension() + " is made");
        return (PlanetLevel) level;
    }

    private static Path folder(MinecraftServer server, PlanetId id) {
        return DimensionType.getStorageFolder(RuntimePlanets.key(id), server.getWorldPath(LevelResource.ROOT));
    }

    /** Whether a planet's level is closed and its files are at rest. */
    private static void assertClosed(GameTestHelper helper, PlanetId id) {
        helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for " + id.dimension() + " to close");
    }

    private static BlockState[] blocks(ServerLevel level, ChunkPos at) {
        LevelChunk chunk = level.getChunk(at.x, at.z);
        BlockState[] out = new BlockState[16 * 16 * level.getHeight()];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int i = 0;
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++)
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) out[i++] = chunk.getBlockState(pos.set(at.getMinBlockX() + x, y, at.getMinBlockZ() + z));
        return out;
    }

    private static int differences(BlockState[] a, BlockState[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) n++;
        return n;
    }

    /** The planet joins the running server, and its ground is the one its recipe describes, stamp for stamp. */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void aPlanetIsMadeFromItsRecipe(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("ground", 11), other = moon("ground-b", 12);
        PlanetLevel level = make(helper, recipe), second = make(helper, other);
        helper.assertTrue(server.getLevel(RuntimePlanets.key(recipe.id())) == level && server.levelKeys().contains(level.dimension()), "The server knows its level");
        helper.assertTrue(level.getSeed() == 11 && level.getSeed() != server.overworld().getSeed(), "It has its recipe's seed");
        helper.assertTrue(Planets.get(recipe.id().dimension()).isPresent() && Planets.at(level).orElseThrow().gravity() == recipe.gravity(), "The Space stage knows it as a planet");
        helper.assertTrue(!Planets.all().containsKey(recipe.id().dimension()), "It isn't on the star chart");

        var random = level.getChunkSource().randomState();
        var script = StampPaintFeature.script(random).orElseThrow();
        helper.assertTrue(script.script().equals(recipe.script()), "Its generator holds the recipe's script");
        StampField field = script.field();
        var depth = random.router().depth();
        var otherDepth = second.getChunkSource().randomState().router().depth();
        int stamped = 0, moved = 0, spots = 0;
        for (int x = -900; x <= 900; x += 60) for (int z = -900; z <= 900; z += 60) {
            double plain = script.plainGround(x, z);
            double want = field.ground(x, z, plain, (i, pad) -> script.plainGround(pad.x(), pad.z()));
            double got = 128 + 128 * depth.compute(new DensityFunction.SinglePointContext(x, 128, z));
            helper.assertTrue(Math.abs(want - got) < 0.01, "The ground at " + x + ", " + z + " is the recipe's: " + got + ", not " + want);
            double g = recipe.ground().height(), most = recipe.ground().swell() * 3 + recipe.ground().hills() * 3;
            helper.assertTrue(Math.abs(plain - g) < most, "The plain ground stays near the recipe's height: " + plain);
            spots++;
            if (Math.abs(want - plain) > 2) stamped++;
            if (Math.abs(got - (128 + 128 * otherDepth.compute(new DensityFunction.SinglePointContext(x, 128, z)))) > 3) moved++;
        }
        helper.assertTrue(stamped > spots / 10, "Stamps shape it: " + stamped + " of " + spots);
        helper.assertTrue(moved > spots / 2, "Another seed is another moon: " + moved + " of " + spots + " spots moved");

        // Now real chunks. The pad is level and dry, and the recipe's own blocks are what it is made of.
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int x = -8; x <= 8; x += 4) for (int z = -8; z <= 8; z += 4) {
            level.getChunk(x >> 4, z >> 4);
            int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            low = Math.min(low, h);
            high = Math.max(high, h);
        }
        helper.assertTrue(high - low <= 1 && low > 40, "The landing pad is level: " + low + " to " + high);
        helper.assertTrue(level.getBlockState(new BlockPos(0, low - 1, 0)).is(Blocks.TUFF), "Its surface: " + level.getBlockState(new BlockPos(0, low - 1, 0)));
        helper.assertTrue(level.getBlockState(new BlockPos(0, level.getMinBuildHeight(), 0)).is(Blocks.BEDROCK), "Bedrock at the bottom");
        int rock = 0;
        for (int y = 0; y < 40; y++) if (level.getBlockState(new BlockPos(4, y, 4)).is(Blocks.ANDESITE)) rock++;
        helper.assertTrue(rock > 15, "It is made of the recipe's rock: " + rock + " of 40");
        int painted = 0, right = 0;
        for (int cx = 6, looked = 0; cx < 200 && looked < 4; cx++) {
            if (field.paint(cx * 16 + 4, 100) == null || field.paint(cx * 16 + 12, 108) == null) continue; // a chunk with a stamp on it
            looked++;
            level.getChunk(cx, 6);
            for (int x = cx * 16; x < cx * 16 + 16; x++) for (int z = 96; z < 112; z++) {
                var paint = field.paint(x, z);
                if (paint == null) continue;
                painted++;
                Block top = level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z)).getBlock();
                if (BuiltInRegistries.BLOCK.getKey(top).toString().equals(paint.block())) right++;
            }
        }
        helper.assertTrue(painted > 50 && right > painted * 0.95, "Its stamps wear the recipe's blocks: " + right + " of " + painted);
        LOG.info("Runtime planet ground: {} of {} spots stamped, {} moved by another seed, {} of {} painted", stamped, spots, moved, right, painted);

        RuntimePlanets.drop(server, recipe.id());
        RuntimePlanets.drop(server, other.id());
        helper.startSequence().thenWaitUntil(() -> {
            assertClosed(helper, recipe.id());
            assertClosed(helper, other.id());
        }).thenExecute(() -> {
            helper.assertTrue(server.getLevel(RuntimePlanets.key(recipe.id())) == null && RuntimePlanets.recipe(server, recipe.id().dimension()).isEmpty(), "Dropped and forgotten");
            helper.assertTrue(!Files.exists(folder(server, recipe.id())) && !Files.exists(folder(server, recipe.id()).getParent()), "Its folder is gone");
        }).thenSucceed();
    }

    /**
     * What a visitor leaves outlives the level closing and the server restarting; a player who logs in there is put
     * back there; and dropping it sends whoever is on it home.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void aPlanetClosesAndComesBack(GameTestHelper helper) throws Exception {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("return", 21);
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos home = p.blockPosition();
        level.getChunk(0, 0);
        BlockPos mark = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(3, 0, 3));
        p.teleportTo(level, 0.5, mark.getY() + 1, 0.5, 0, 0);
        helper.assertTrue(p.level() == level, "The player is on the planet");
        helper.assertTrue(p.getAttributeValue(Attributes.GRAVITY) < 0.03, "Its gravity holds: " + p.getAttributeValue(Attributes.GRAVITY));
        level.setBlockAndUpdate(mark, Blocks.GOLD_BLOCK.defaultBlockState());
        helper.assertTrue(RuntimePlanets.unload(server, id) == RuntimePlanets.Answer.OCCUPIED, "It stays open while someone is there");

        // The overworld's border moves the planet's, as it does every other level's.
        double size = server.overworld().getWorldBorder().getSize();
        server.overworld().getWorldBorder().setSize(5000);
        helper.assertTrue(level.getWorldBorder().getSize() == 5000, "One border for every world");
        server.overworld().getWorldBorder().setSize(size);

        // A Nether portal can't be lit on a planet: the game lights them in the overworld and the Nether only.
        BlockPos frame = mark.offset(6, 4, 0);
        for (int dx = -1; dx <= 2; dx++) for (int dy = -1; dy <= 3; dy++) {
            boolean edge = dx == -1 || dx == 2 || dy == -1 || dy == 3;
            level.setBlockAndUpdate(frame.offset(dx, dy, 0), (edge ? Blocks.OBSIDIAN : Blocks.AIR).defaultBlockState());
        }
        level.setBlockAndUpdate(frame, net.minecraft.world.level.block.BaseFireBlock.getState(level, frame));
        helper.assertTrue(!level.getBlockState(frame).is(Blocks.NETHER_PORTAL), "No portal lights on a planet");
        helper.assertTrue(net.minecraft.world.level.portal.PortalShape.findEmptyPortalShape(level, frame, Direction.Axis.X).isPresent()
                || level.getBlockState(frame).is(Blocks.FIRE), "Though the frame was a good one");

        p.teleportTo(helper.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
        helper.assertTrue(RuntimePlanets.unload(server, id) == RuntimePlanets.Answer.STARTED, "With nobody there it closes");
        Path players = Files.createTempDirectory("primordia-planet-login");
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            helper.assertTrue(server.getLevel(RuntimePlanets.key(id)) == null, "The server has let the level go");
            helper.assertTrue(Files.exists(folder(server, id).resolve("region/r.0.0.mca")), "Its chunks are saved with the world");
            // A restart, for the list of planets: written, read back, and put in place of the old one.
            var back = WorldStoreGameTests.reload(server, RuntimePlanetData.KIND);
            helper.assertTrue(back.get().contains(recipe), "The recipe reads back exactly as it was");

            // Logging in with a file that says "on the planet" opens it first.
            CompoundTag tag = new CompoundTag();
            tag.putString("Dimension", id.dimension());
            try {
                NbtIo.writeCompressed(tag, players.resolve(p.getStringUUID() + ".dat"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            NeoForge.EVENT_BUS.post(new PlayerEvent.LoadFromFile(p, players.toFile(), p.getStringUUID()));
            helper.assertTrue(server.getLevel(RuntimePlanets.key(id)) instanceof PlanetLevel again && again != level, "It is open for a player who logged out there");
            ServerLevel again = RuntimePlanets.open(server, id);
            again.getChunk(0, 0);
            helper.assertTrue(again.getBlockState(mark).is(Blocks.GOLD_BLOCK), "What was built there still stands");
            p.teleportTo(again, 0.5, mark.getY() + 1, 0.5, 0, 0);
            p.setRespawnPosition(again.dimension(), mark, 0, true, false);
            helper.assertTrue(RuntimePlanets.drop(server, id) == RuntimePlanets.Answer.STARTED && RuntimePlanets.open(server, id) == null, "Dropping it shuts the door");
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            helper.assertTrue(p.level() == server.overworld(), "Whoever was there is home: " + p.level().dimension().location());
            helper.assertTrue(!Files.exists(folder(server, id)), "The folder is gone");
            // The planet named in the player's file is gone now: they are sent home once they are in.
            NeoForge.EVENT_BUS.post(new PlayerEvent.LoadFromFile(p, players.toFile(), p.getStringUUID()));
            p.teleportTo(server.overworld(), 9000.5, 200, 9000.5, 0, 0);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(p.blockPosition().distManhattan(new BlockPos(9000, 200, 9000)) > 100, "A player whose planet is gone is sent home");
            p.teleportTo(helper.getLevel(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
            try {
                Files.delete(players.resolve(p.getStringUUID() + ".dat"));
                Files.delete(players);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).thenSucceed();
    }

    /**
     * Prune keeps what someone changed, claimed or left something in, and throws the rest away, however long people
     * stood there and whatever wild creatures it holds. A chunk thrown away comes back block for block, right beside
     * one that was kept.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void aPrunedChunkComesBackTheSame(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("prune", 31);
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        Claimant owner = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
        // A 5 by 5 patch away from the pad. Three in the middle row are kept, each for its own reason.
        ChunkPos[] patch = new ChunkPos[25];
        BlockState[][] before = new BlockState[25][];
        for (int i = 0; i < 25; i++) {
            patch[i] = new ChunkPos(20 + i % 5, 20 + i / 5);
            before[i] = blocks(level, patch[i]);
        }
        ChunkPos built = patch[10], claimed = patch[11], left = patch[12], stood = patch[13], roamed = patch[14];
        BlockPos gold = new BlockPos(built.getMinBlockX() + 8, 300, built.getMinBlockZ() + 8);
        level.setBlockAndUpdate(gold, Blocks.GOLD_BLOCK.defaultBlockState());
        Claims.claim(server, new ChunkRef(id.dimension(), claimed.x, claimed.z), owner, 10, null);
        var stand = EntityType.ARMOR_STAND.create(level);
        stand.setNoGravity(true);
        stand.moveTo(left.getMinBlockX() + 8.5, 301, left.getMinBlockZ() + 8.5);
        level.addFreshEntity(stand);
        level.getChunk(stood.x, stood.z).setInhabitedTime(20000);
        var wild = Primordia.CREATURE.get().create(level);
        wild.setNoAi(true);
        wild.setNoGravity(true);
        wild.moveTo(roamed.getMinBlockX() + 8.5, 301, roamed.getMinBlockZ() + 8.5);
        level.addFreshEntity(wild);
        helper.assertTrue(RuntimePlanets.drop(server, id) == RuntimePlanets.Answer.CLAIMED, "Claimed land can't be dropped");
        helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts");

        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
            helper.assertTrue(did[0] == 3 && did[1] >= 22, "Three chunks kept, the rest gone: " + did[0] + " kept, " + did[1] + " removed");
            ServerLevel again = RuntimePlanets.open(server, id);
            for (int i = 0; i < 25; i++) {
                int off = differences(before[i], blocks(again, patch[i]));
                helper.assertTrue(off == (i == 10 ? 1 : 0), "Chunk " + patch[i] + " is as it was: " + off + " blocks differ");
            }
            helper.assertTrue(again.getBlockState(gold).is(Blocks.GOLD_BLOCK), "What was built still stands");
            Claims.unclaim(server, new ChunkRef(id.dimension(), claimed.x, claimed.z), owner);
        }).thenWaitUntil(() -> {
            // The chunk hands its entities over a tick or two after it loads.
            var here = ((ServerLevel) server.getLevel(RuntimePlanets.key(id))).getEntity(stand.getUUID());
            helper.assertTrue(here != null, "Waiting for the armor stand to load");
            here.discard();
        }).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The second prune starts"))
        .thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
            helper.assertTrue(did[0] == 1, "Only the chunk with the change is left, though it was loaded and saved again: " + did[0] + " kept");
            ServerLevel again = RuntimePlanets.open(server, id);
            helper.assertTrue(again.getBlockState(gold).is(Blocks.GOLD_BLOCK), "It still stands");
            helper.assertTrue(differences(before[11], blocks(again, patch[11])) == 0, "The ground beside it is made again the same");
            RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() ->
                helper.assertTrue(!Files.exists(folder(server, id)), "Dropped, folder and all")).thenSucceed();
    }

    /**
     * What was left on a planet stands where its recipe says, with something in its chest. Coming near finds it, once,
     * and a chunk nobody touched comes back with it. Taking a share of a chest changes no block, so nothing is kept
     * for it, and the share stays taken.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void sitesAreBuiltFoundAndKept(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe bare = look("Glow woods", "sites", 5, PlanetRecipe.Life.NONE);
        List<dev.primordia.core.galaxy.Site> placed = new java.util.ArrayList<>();
        for (var kind : List.of(dev.primordia.core.galaxy.Site.Kind.HALL, dev.primordia.core.galaxy.Site.Kind.PROBE, dev.primordia.core.galaxy.Site.Kind.TOWER))
            dev.primordia.core.galaxy.PlanetSites.one(bare, kind).filter(s -> placed.stream().allMatch(o -> Math.hypot(o.x() - s.x(), o.z() - s.z()) > 120)).ifPresent(placed::add);
        PlanetRecipe recipe = bare.withSites(placed);
        PlanetId id = recipe.id();
        String planet = id.dimension();
        var sites = recipe.sites();
        helper.assertTrue(sites.size() >= 2, "It has sites: " + sites);
        var saved = dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, recipe).getOrThrow();
        helper.assertTrue(dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(recipe), "A recipe keeps its sites");
        ((net.minecraft.nbt.CompoundTag) saved).remove("sites");
        helper.assertTrue(dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(bare), "One saved before there were sites has none");
        for (var kind : dev.primordia.core.galaxy.Site.Kind.values()) {
            var table = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "chests/site_" + kind.id()));
            var loot = server.reloadableRegistries().getLootTable(table).getRandomItems(new net.minecraft.world.level.storage.loot.LootParams.Builder(helper.getLevel())
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, net.minecraft.world.phys.Vec3.ZERO).create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST));
            helper.assertTrue(!loot.isEmpty(), "There is something in " + table.location());
        }

        PlanetLevel level = make(helper, recipe);
        List<BlockPos> chests = new java.util.ArrayList<>();
        for (var site : sites) chests.add(chest(helper, level, site));
        ServerPlayer p = TestPlayers.mock(helper);
        PlanetLife.forTestsForget(server, p.getUUID(), planet);
        for (int i = 0; i < sites.size(); i++) {
            p.teleportTo(level, sites.get(i).x() + 0.5, 300, sites.get(i).z() + 0.5, 0, 0);
            for (int again = 0; again < 2; again++) PlanetLife.forTestsSecond(p);
            Set<String> found = PlanetLife.firsts(p, planet);
            int at = i;
            helper.assertTrue(found.stream().filter(f -> f.startsWith(dev.primordia.core.voyage.SurveyRules.SITE)).count() == i + 1 && found.contains(dev.primordia.core.voyage.SurveyRules.SITE + at), "Found " + sites.get(i) + ": " + found);
            helper.assertTrue(found.contains(dev.primordia.core.voyage.SurveyRules.ALL_SITES) == (i == sites.size() - 1), "The whole set counts once all are found: " + found);
        }
        // Somebody takes their share of the first chest.
        var here = dev.primordia.neoforge.voyage.Finds.forTestsAt(level, chests.get(0), dev.primordia.core.galaxy.SiteShapes.Role.CHEST).orElseThrow();
        helper.assertTrue(!dev.primordia.neoforge.voyage.Finds.takeShare(p, here, chests.get(0)).isEmpty(), "There is something in it for them");
        p.teleportTo(helper.getLevel(), helper.absolutePos(BlockPos.ZERO).getX(), helper.absolutePos(BlockPos.ZERO).getY() + 2, helper.absolutePos(BlockPos.ZERO).getZ(), 0, 0);
        helper.startSequence().thenIdle(2).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts"))
                .thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
                    int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
                    helper.assertTrue(did[0] == 0, "Taking a share changes no block, so no chunk is kept: " + did[0]);
                    PlanetLevel again = (PlanetLevel) RuntimePlanets.open(server, id);
                    for (int i = 0; i < sites.size(); i++) helper.assertTrue(chest(helper, again, sites.get(i)).equals(chests.get(i)), "They are made again as they were");
                    var still = dev.primordia.neoforge.voyage.Finds.forTestsAt(again, chests.get(0), dev.primordia.core.galaxy.SiteShapes.Role.CHEST).orElseThrow();
                    helper.assertTrue(dev.primordia.neoforge.voyage.Finds.takeShare(p, still, chests.get(0)).isEmpty(), "Their share stays taken");
                    PlanetLife.forTestsForget(server, p.getUUID(), planet);
                    RuntimePlanets.drop(server, id);
                }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /** Where a site's chest is: worked out from its shape, and a chest is there. */
    static BlockPos chest(GameTestHelper helper, ServerLevel level, dev.primordia.core.galaxy.Site site) {
        BlockPos at = FindGameTests.on(level, site, dev.primordia.core.galaxy.SiteShapes.Role.CHEST);
        helper.assertTrue(level.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.ChestBlock, site + " has its chest at " + at + ": " + level.getBlockState(at));
        var be = level.getBlockEntity(at);
        helper.assertTrue(be instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c && c.isEmpty() && c.getLootTable() == null, "It holds nothing itself: each player's share is rolled when they open it");
        return at;
    }

    static PlanetRecipe look(String name, String star, long seed, PlanetRecipe.Life life) {
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, seed);
            if (p.look().equals(name)) return p.recipe(new PlanetId("gametest-" + star, 0), name, PlanetFamily.BARREN).withLife(life);
        }
        throw new IllegalArgumentException(name);
    }

    private static List<String> species(ServerLevel level) {
        return PlanetLife.species(level, Planets.at(level).orElseThrow()).stream().map(g -> g.id().toString()).toList();
    }

    /** Two planets made of the same biome are two places: other ground, other ores, other air and other creatures. */
    @GameTest(template = "floor", batch = "runtime_planet_life", timeoutTicks = PATIENCE)
    public static void twoPlanetsOfOneArchetypeDiffer(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe.Life life = new PlanetRecipe.Life(PlanetFamily.MYCEL.id, 3, false, 0, 0);
        PlanetRecipe a = look("Fungal hollows", "twin-a", 5, life), b = look("Fungal hollows", "twin-b", 6, life);
        for (long seed = 7; PlanetSky.of(b).equals(PlanetSky.of(a)) && seed < 30; seed++) b = look("Fungal hollows", "twin-b", seed, life); // a look has a few skies to pick from
        twins(helper, server, a, b);
    }

    private static void twins(GameTestHelper helper, MinecraftServer server, PlanetRecipe a, PlanetRecipe b) {
        PlanetLevel la = make(helper, a), lb = make(helper, b);
        BlockPos high = new BlockPos(0, 200, 0);
        helper.assertTrue(a.archetype().equals(b.archetype()) && SpawnProbe.biomeId(la.getBiome(high)).equals(SpawnProbe.biomeId(lb.getBiome(high))), "One archetype");
        int moved = 0, ores = 0;
        for (int i = 0; i < 9; i++) {
            ChunkPos at = new ChunkPos(12 + i % 3, 12 + i / 3);
            BlockState[] ga = blocks(la, at), gb = blocks(lb, at);
            for (int k = 0; k < 256; k += 17) {
                int x = at.getMinBlockX() + k % 16, z = at.getMinBlockZ() + k / 16;
                if (la.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) != lb.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z)) moved++;
            }
            for (BlockState s : ga) if (s.is(Blocks.IRON_ORE)) ores++;
            helper.assertTrue(differences(ga, gb) > 1000, "Chunk " + at + " is another chunk there");
        }
        helper.assertTrue(moved > 100, "The ground lies differently: " + moved + " of 144 spots");
        helper.assertTrue(ores > 100, "There is iron in the rock: " + ores);
        List<String> sa = species(la), sb = species(lb);
        helper.assertTrue(sa.size() == 3 && sb.size() == 3 && java.util.Collections.disjoint(sa, sb), "Its creatures are its own: " + sa + ", " + sb);
        helper.assertTrue(!PlanetSky.of(a).equals(PlanetSky.of(b)), "And so is its air");
        RuntimePlanets.drop(server, a.id());
        RuntimePlanets.drop(server, b.id());
        helper.startSequence().thenWaitUntil(() -> {
            assertClosed(helper, a.id());
            assertClosed(helper, b.id());
        }).thenSucceed();
    }

    /**
     * A planet's regions are biomes that differ in nothing but the colours a client is told. The game has each where
     * the ground does, each has its own air, and the same creatures live in all of them. A planet with no regions in
     * its recipe, as one saved before there were any, is one biome.
     */
    @GameTest(template = "floor", batch = "runtime_planet_life", timeoutTicks = PATIENCE)
    public static void regionsDifferInGroundAndAirOnly(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var biomes = server.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        List<String> archetypes = new java.util.ArrayList<>(List.of(PlanetFamily.BARREN));
        for (PlanetFamily f : PlanetFamily.values()) archetypes.add(f.archetype());
        for (String archetype : archetypes) {
            var home = biomes.getHolderOrThrow(biome(archetype));
            for (int i = 0; i < dev.primordia.core.terrain.Region.MOST; i++) {
                var region = biomes.getHolderOrThrow(biome(archetype + "_" + (i + 2)));
                helper.assertTrue(home.tags().toList().containsAll(region.tags().toList()) && region.tags().toList().containsAll(home.tags().toList()), region + " has the tags of " + archetype);
                helper.assertTrue(archetype.equals(PlanetFamily.BARREN) || SpawnProbe.biomeId(region).equals(SpawnProbe.biomeId(home)), region + " has the creatures of " + archetype);
                helper.assertTrue(region.value().getGenerationSettings().features().equals(home.value().getGenerationSettings().features()), region + " has the ores of " + archetype);
            }
        }

        PlanetRecipe recipe = look("Glow woods", "regions", 5, new PlanetRecipe.Life(PlanetFamily.MYCEL.id, 3, false, 0, 0));
        PlanetLevel level = make(helper, recipe);
        var ground = new dev.primordia.core.terrain.Ground(recipe.script());
        var dress = new dev.primordia.core.terrain.DressingField(ground.field());
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        String[] names = {recipe.archetype(), recipe.archetype() + "_2", recipe.archetype() + "_3"};
        Map<Integer, java.util.Set<String>> living = new java.util.HashMap<>();
        for (int x = -800; x <= 800; x += 100) for (int z = -800; z <= 800; z += 100) {
            int region = dress.region(x + 2, z + 2, ground.height(x + 2, z + 2));
            var biome = source.getNoiseBiome(x >> 2, 20, z >> 2, sampler);
            helper.assertTrue(biome.is(biome(names[region])), "At " + x + ", " + z + " the biome is region " + region + "'s: " + biome);
            living.computeIfAbsent(region, k -> new java.util.TreeSet<>()).addAll(dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(recipe, biome).niches().stream()
                    .map(n -> (n.slot() >= 0 ? WildSpawns.designFor(level, SpawnProbe.biomeId(biome), biome, n.slot()) : WildSpawns.designForNiche(level, SpawnProbe.biomeId(biome), biome, n)).id().toString()).toList());
        }
        helper.assertTrue(living.size() == 3 && new java.util.HashSet<>(living.values()).size() == 1 && !living.get(0).isEmpty(), "Three regions, one set of creatures: " + living);
        helper.assertTrue(new java.util.HashSet<>(PlanetSky.all(recipe)).size() == 3, "Each region has its own air: " + PlanetSky.all(recipe));
        var told = dev.primordia.neoforge.worldgen.PlanetAir.of(server.registryAccess(), recipe).regions();
        helper.assertTrue(told.size() == 3 && told.stream().map(t -> t.plants().orElseThrow()).distinct().count() == 3, "A client is told the plant colours of each: " + told);
        var wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.worldgen.PlanetAir.STREAM_CODEC.encode(wire, dev.primordia.neoforge.worldgen.PlanetAir.of(server.registryAccess(), recipe));
        helper.assertTrue(dev.primordia.neoforge.worldgen.PlanetAir.STREAM_CODEC.decode(wire).regions().equals(told), "And reads the same");

        var s = recipe.script();
        var old = new PlanetRecipe(new PlanetId("gametest-regions", 1), "Old", recipe.seed(), recipe.archetype(), 1, List.of(), recipe.seaLevel(), recipe.fluid(), recipe.palette(), recipe.skyColor(), recipe.fogColor(),
                recipe.ground(), new dev.primordia.core.terrain.TerrainScript(s.layers(), s.pads(), s.set(), s.land(), s.dressing()));
        PlanetLevel before = make(helper, old);
        helper.assertTrue(before.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().size() == 1 && PlanetSky.all(old).size() == 1, "A planet saved without regions has none");
        RuntimePlanets.drop(server, recipe.id());
        RuntimePlanets.drop(server, old.id());
        helper.startSequence().thenWaitUntil(() -> {
            assertClosed(helper, recipe.id());
            assertClosed(helper, old.id());
        }).thenSucceed();
    }

    /**
     * On a planet whose creatures have homes, each region spawns its own and no other's, the sea's swimmer aside, and
     * the lens counts all of them. The recipe keeps its homes when it is saved.
     */
    @GameTest(template = "floor", batch = "runtime_planet_life", timeoutTicks = PATIENCE)
    public static void creaturesKeepToTheirHomeRegions(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe bare = look("Glow woods", "homes", 5, new PlanetRecipe.Life(PlanetFamily.MYCEL.id, 3, false, 0, 0));
        PlanetRecipe recipe = bare.withLife(bare.life().at(dev.primordia.core.wild.PlanetNatives.homes(bare)));
        var saved = dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, recipe).getOrThrow();
        helper.assertTrue(dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, saved).getOrThrow().equals(recipe), "A recipe keeps its homes: " + recipe.life());
        PlanetLevel level = make(helper, recipe);
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        Map<Integer, Set<String>> living = new java.util.HashMap<>();
        for (int x = -800; x <= 800; x += 100) for (int z = -800; z <= 800; z += 100) {
            var biome = source.getNoiseBiome(x >> 2, 20, z >> 2, sampler);
            int region = dev.primordia.neoforge.worldgen.RegionBiomes.regionOf(biome);
            helper.assertTrue(region == PlanetLevel.region(source, x >> 2, z >> 2), "The biome at " + x + ", " + z + " says which region it is: " + biome);
            if (living.containsKey(region)) continue;
            Set<String> ids = new java.util.HashSet<>();
            for (Niche n : dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(level, biome).niches()) if (n.context() == Niche.Context.LAND)
                ids.add(WildSpawns.designForNiche(level, SpawnProbe.biomeId(biome), biome, n).id().toString());
            for (int slot = 0; slot < WildSpawns.SPECIES_PER_BIOME; slot++) // a nest or a giant is one of the same
                helper.assertTrue(ids.contains(WildSpawns.designFor(level, SpawnProbe.biomeId(biome), biome, slot).id().toString()), "Slot " + slot + " is a creature of region " + region);
            living.put(region, ids);
        }
        Set<String> every = new java.util.HashSet<>();
        for (var e : living.entrySet()) {
            helper.assertTrue(e.getValue().size() >= 2, "Region " + e.getKey() + " has prey and a hunter: " + e.getValue());
            for (String id : e.getValue()) helper.assertTrue(every.add(id), id + " lives in one region");
        }
        List<String> known = species(level);
        helper.assertTrue(living.size() == 3 && known.size() == recipe.life().species() && known.containsAll(every), "The lens counts them all: " + living + " of " + known);
        Set<String> found = spawned(level);
        helper.assertTrue(!found.isEmpty() && known.containsAll(found), "What spawns is what the lens counts: " + found + " of " + known);
        RuntimePlanets.drop(server, recipe.id());
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, recipe.id())).thenSucceed();
    }

    /** Creatures made for planets are sound: hunters eat meat and take on their prey, grazers don't, all can move, and swimmers swim. */
    @GameTest(template = "floor", batch = "runtime_planet_natives")
    public static void nativesFitTheirPlaces(GameTestHelper helper) {
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        Set<String> ids = new java.util.HashSet<>(), worn = new java.util.HashSet<>();
        int hunts = 0, takes = 0;
        var galaxy = dev.primordia.core.galaxy.Galaxy.generate(42, 100);
        for (var star : galaxy.stars().subList(1, 41)) for (PlanetRecipe r : dev.primordia.core.galaxy.StarPlanets.roll(star)) {
            if (r.life().isNone()) continue;
            Map<Integer, Double> prey = new java.util.HashMap<>();
            for (var n : dev.primordia.core.wild.PlanetNatives.of(r)) {
                var g = WildSpawns.designForNative(r, n);
                String who = r.kind() + ", " + n + ", " + g.name();
                var body = dev.primordia.core.part.StatCalculator.profile(g, parts);
                helper.assertTrue(g.equals(WildSpawns.designForNative(r, n)) && ids.add(g.id().toString()), "One of a kind, and always the same: " + who);
                helper.assertTrue(dev.primordia.core.wild.WildDesigns.sound(g, parts), "Sound: " + who);
                var without = dev.primordia.core.wild.PlanetNatives.design(r, n, parts.all().values().stream().filter(d -> !d.id().startsWith("primordia:" + r.life().family())).toList(), parts);
                helper.assertTrue(without.id().equals(g.id()) && without.name().equals(g.name()), "The same species whatever becomes of its family's parts: " + who);
                g.parts().forEach(p -> worn.add(p.partId()));
                var diet = dev.primordia.core.progress.Diet.of(g, parts);
                switch (n.role()) {
                    case PREY, PERCHER -> {
                        helper.assertTrue(diet != dev.primordia.core.progress.Diet.CARNIVORE && diet != dev.primordia.core.progress.Diet.NONE, "Eats plants: " + who + ", " + diet);
                        prey.merge(n.home(), body.stats().health(), Math::min);
                    }
                    case HUNTER -> {
                        helper.assertTrue(diet == dev.primordia.core.progress.Diet.CARNIVORE, "Eats meat: " + who + ", " + diet);
                        hunts++;
                        if (dev.primordia.core.wild.FoodChain.takesOn(body.stats().health(), 2, prey.get(n.home()))) takes++;
                    }
                    case SCAVENGER -> helper.assertTrue(diet == dev.primordia.core.progress.Diet.CARNIVORE, "Eats meat: " + who + ", " + diet);
                    case SWIMMER -> helper.assertTrue(body.abilities().contains(dev.primordia.core.companion.Abilities.SWIM), "Swims: " + who);
                }
            }
        }
        helper.assertTrue(hunts > 20 && takes >= hunts * 0.95, "Two hunters take on what grazes in their region: " + takes + " of " + hunts);
        for (PlanetFamily f : PlanetFamily.values()) if (f == PlanetFamily.MYCEL || f == PlanetFamily.MAMMOTH)
            helper.assertTrue(worn.stream().anyMatch(p -> p.startsWith("primordia:" + f.id)), "The " + f.id + " family is worn");
        helper.assertTrue(worn.size() > 35, "They wear many parts: " + worn.size());
        var alien = parts.all().values().stream().filter(d -> d.unlock().type() == dev.primordia.core.progress.UnlockRule.Type.ALIEN).map(d -> d.id()).toList();
        helper.assertTrue(alien.size() > 15 && worn.containsAll(alien), "Every alien part is worn by something: " + alien.stream().filter(a -> !worn.contains(a)).toList());
        for (var d : parts.all().values()) if (dev.primordia.core.wild.PlayerDesigns.wildPart(d, parts)) helper.assertTrue(!alien.contains(d.id()), "Not on the home planet: " + d.id());
        helper.succeed();
    }

    private static net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> biome(String name) {
        return net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, name));
    }

    /**
     * A dead planet has no creatures to spawn. One with life has as many species as its recipe says, there is room on
     * its ground for every family, and what the spawner places is what the Survey Lens counts.
     */
    @GameTest(template = "floor", batch = "runtime_planet_life", timeoutTicks = PATIENCE)
    public static void lifeIsWhatTheRecipeSays(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<PlanetId> made = new java.util.ArrayList<>();
        PlanetLevel dead = make(helper, look("Banded buttes", "dead", 3, PlanetRecipe.Life.NONE));
        made.add(dead.recipe().id());
        helper.assertTrue(species(dead).isEmpty() && spawned(dead).isEmpty(), "Nothing to spawn on a dead planet: " + spawned(dead));
        for (var mob : net.minecraft.world.entity.MobCategory.values())
            helper.assertTrue(dead.getBiome(BlockPos.ZERO).value().getMobSettings().getMobs(mob).isEmpty(), "No " + mob + " either");

        Map<PlanetFamily, String> homes = Map.of(PlanetFamily.LITHIC, "Crystal moon", PlanetFamily.ABYSSAL, "Palm isles", PlanetFamily.SCORIA, "Basalt steps",
                PlanetFamily.MAMMOTH, "Frozen forest", PlanetFamily.MYCEL, "Fungal hollows", PlanetFamily.AERIAL, "Cloud peaks");
        for (PlanetFamily f : PlanetFamily.values()) {
            PlanetLevel level = make(helper, look(homes.get(f), "life-" + f.id, 4, new PlanetRecipe.Life(f.id, 3, true, 200, 0)));
            made.add(level.recipe().id());
            List<String> known = species(level);
            helper.assertTrue(known.size() >= PlanetLives.FEWEST && known.size() <= 3, f + " has its species: " + known);
            Set<String> found = spawned(level);
            helper.assertTrue(!found.isEmpty() && known.containsAll(found), f + ": what spawns is what the lens counts: " + found + " of " + known);
            LOG.info("Runtime planet life: {} on {}: {} of {} species found ground in 9 chunks", f, homes.get(f), found.size(), known.size());
        }
        made.forEach(id -> RuntimePlanets.drop(server, id));
        helper.startSequence().thenWaitUntil(() -> made.forEach(id -> assertClosed(helper, id))).thenSucceed();
    }

    /** The species the wild spawner would place on the ground round the pad, by asking it column by column at every time of day. */
    static Set<String> spawned(PlanetLevel level) {
        Set<String> out = new java.util.HashSet<>();
        for (int cx = -8; cx <= 8; cx += 8) for (int cz = -8; cz <= 8; cz += 8) {
            level.getChunk(cx, cz);
            for (int i = 0; i < 4; i++) {
                int x = cx * 16 + 3 + (i & 1) * 9, z = cz * 16 + 3 + (i >> 1) * 9, top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                var seen = SpawnProbe.conditions(level, x, z, top - 40, top + 1);
                for (var point : seen.points()) {
                    BlockPos at = new BlockPos(x, point.y(), z);
                    var biome = level.getBiome(at);
                    for (var time : TimeOfDay.values()) for (Niche n : WildSpawning.habitat(level, at).niches()) {
                        if (!SpawnRules.check(n, new SpawnConditions(time, seen.weather(), List.of(point))).fits()) continue;
                        out.add((n.slot() >= 0 ? WildSpawns.designFor(level, SpawnProbe.biomeId(biome), biome, n.slot())
                                : WildSpawns.designForNiche(level, SpawnProbe.biomeId(biome), biome, n)).id().toString());
                    }
                }
            }
        }
        return out;
    }

    /** With as many planets open as the server allows, all of them in use, a landing on one more is refused; one that is open is not. */
    @GameTest(template = "floor", batch = "runtime_planet_cap", timeoutTicks = PATIENCE)
    public static void onePlanetTooManyIsRefused(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        int most = RuntimePlanets.most(server);
        helper.assertTrue(most >= 6 && most <= 16, "Six at once, or more where there is memory, unless the server says otherwise: " + most);
        List<PlanetId> made = new java.util.ArrayList<>();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(RuntimePlanets.openCount() == 0, "Waiting for other tests' planets to close")).thenExecute(() -> {
            for (int i = 0; i < most; i++) {
                PlanetRecipe r = moon("cap-" + i, 50 + i);
                helper.assertTrue(RuntimePlanets.hasRoom(server, r.id()), "Room for planet " + (i + 1));
                make(helper, r).setChunkForced(0, 0, true); // in use, as if someone were there
                made.add(r.id());
            }
            Star star = Galaxies.galaxy(server).stars().stream().filter(s -> s.role() == Star.Role.NONE && !s.planets().isEmpty()).findFirst().orElseThrow();
            ServerPlayer p = TestPlayers.mock(helper);
            PlanetId extra = StarPlanets.id(star.address(), 0);
            dev.primordia.neoforge.voyage.space.Grounds.Opened no = Landings.open(p, star.address(), 0);
            helper.assertTrue(no.level() == null && no.refusal().equals("voyage.jump.planets_full"), "One too many is refused: " + no);
            helper.assertTrue(!RuntimePlanets.isOpen(extra) && RuntimePlanets.recipe(server, extra.dimension()).isEmpty(), "And not kept");
            helper.assertTrue(RuntimePlanets.hasRoom(server, made.get(0)), "One that is open already can still be landed on");
            // One empties: it is told to close, and the next landing gets its place.
            ((ServerLevel) server.getLevel(RuntimePlanets.key(made.get(most - 1)))).setChunkForced(0, 0, false);
            dev.primordia.neoforge.voyage.space.Grounds.Opened yes = Landings.open(p, star.address(), 0);
            helper.assertTrue(yes.level() != null && yes.refusal().isEmpty() && RuntimePlanets.recipe(server, extra.dimension()).isPresent(), "With one empty there is room: " + yes);
            made.add(extra);
            for (PlanetId id : made) RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> made.forEach(id -> assertClosed(helper, id))).thenSucceed();
    }

    /** A gas giant's moon is a planet to land on: it opens, is named after its giant, has it in its sky, and is beside it in the Deep. */
    @GameTest(template = "floor", batch = "runtime_planet_moon", timeoutTicks = PATIENCE)
    public static void aGiantsMoonIsLandedOn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Star star = Galaxies.galaxy(server).stars().stream().filter(s -> !s.planets().isEmpty() && StarSystem.of(s).worlds().stream().anyMatch(StarSystem.World::moon)).findFirst().orElseThrow();
        StarSystem system = StarSystem.of(star);
        StarSystem.World moon = system.worlds().stream().filter(StarSystem.World::moon).findFirst().orElseThrow();
        PlanetId id = StarPlanets.id(star.address(), moon.stub().index());
        ServerPlayer p = TestPlayers.mock(helper);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(RuntimePlanets.hasRoom(server, id), "Waiting for room")).thenExecute(() -> {
            dev.primordia.neoforge.voyage.space.Grounds.Opened o = Landings.open(p, star.address(), moon.stub().index());
            helper.assertTrue(o.level() instanceof PlanetLevel, "The moon opens: " + o);
            PlanetRecipe r = RuntimePlanets.recipe(server, id.dimension()).orElseThrow();
            helper.assertTrue(r.name().equals(star.name() + " " + StarSystem.letter(moon.giant()) + "1"), "Named after its giant: " + r.name());
            helper.assertTrue(r.character().sky().giant().isPresent(), "Its giant is in its sky");
            var bodies = dev.primordia.neoforge.voyage.space.Deep.bodies(server, star);
            helper.assertTrue(bodies.stream().filter(b -> b.kind() == dev.primordia.core.galaxy.SystemLayout.Kind.GIANT).count() == system.giants().size()
                    && bodies.stream().anyMatch(b -> b.id().equals(id.dimension())), "Both are in the Deep");
            helper.assertTrue(Landings.open(p, star.address(), system.worlds().size()).refusal().equals("voyage.jump.unknown"), "Past the last world there is nothing");
            RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    // ---- planet character ----------------------------------------------------------------------------------------

    /** A star out from home with a tribe world, and that world's place round it: the nearest after skipping {@code skip}. */
    private static int[] tribeWorld(MinecraftServer server, int skip) {
        List<Star> out = Galaxies.galaxy(server).stars().stream().filter(s -> s.turn() >= 0).sorted(java.util.Comparator.comparingInt(Star::turn)).toList();
        for (Star s : out) {
            List<PlanetRecipe> planets = Landings.prepare(server, s.address()).join();
            for (int i = 0; i < planets.size(); i++)
                if (planets.get(i).character().tech() == dev.primordia.core.galaxy.PlanetCharacter.Tech.TRIBE && skip-- == 0) return new int[]{s.address(), i};
        }
        throw new AssertionError("No tribe world in the galaxy");
    }

    /** Landing on a tribe world keeps its character, people and all, and it reads back the same after a restart. */
    @GameTest(template = "floor", batch = "runtime_planet_character", timeoutTicks = PATIENCE)
    public static void aTribeWorldKeepsItsCharacter(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        int[] at = tribeWorld(server, 0);
        PlanetId id = StarPlanets.id(at[0], at[1]);
        PlanetRecipe rolled = Landings.prepare(server, at[0]).join().get(at[1]);
        ServerPlayer p = TestPlayers.mock(helper);
        var opened = Landings.open(p, at[0], at[1]);
        helper.assertTrue(opened.level() != null, "The tribe world opens: " + opened);
        PlanetRecipe kept = RuntimePlanets.recipe(server, id.dimension()).orElseThrow();
        helper.assertTrue(kept.dealt().isPresent() && kept.character().equals(rolled.character()), "It is kept with the character it was read with");
        var people = kept.character().people().orElseThrow();
        helper.assertTrue(!people.places().isEmpty() && dev.primordia.core.wild.PlanetNatives.HANDS.contains(people.body()), "Its people have camps and hands: " + people);
        helper.assertTrue(dev.primordia.core.galaxy.PlanetTraits.lines(kept).contains("tech.tribe"), "From orbit: camp fires");
        RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            RuntimePlanets.make(server, kept);
            var back = WorldStoreGameTests.reload(server, RuntimePlanetData.KIND);
            PlanetRecipe again = back.get().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
            helper.assertTrue(again.equals(kept) && again.character().tech() == dev.primordia.core.galaxy.PlanetCharacter.Tech.TRIBE,
                    "After a restart it reads back exactly as it was: " + again.character());
            RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /**
     * A planet kept from before characters is given one the first time it opens, once: people, day, sky and weather,
     * on the ground it has, with no place near anything built; its hazards stay as they were.
     */
    @GameTest(template = "floor", batch = "runtime_planet_character", timeoutTicks = PATIENCE)
    public static void anOldPlanetGainsPeopleOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        int[] at = tribeWorld(server, 1); // not the one the test beside it lands on
        PlanetId id = StarPlanets.id(at[0], at[1]);
        PlanetRecipe rolled = Landings.prepare(server, at[0]).join().get(at[1]);
        PlanetRecipe old = new PlanetRecipe(rolled.id(), rolled.name(), rolled.seed(), rolled.archetype(), rolled.gravity(), List.of(), rolled.seaLevel(), rolled.fluid(),
                rolled.palette(), rolled.skyColor(), rolled.fogColor(), rolled.ground(), rolled.script(), rolled.life(), rolled.kind(), rolled.sites());
        helper.assertTrue(old.dealt().isEmpty() && old.character().tech() == dev.primordia.core.galaxy.PlanetCharacter.Tech.WILD, "Saved before characters, it reads as wild");
        PlanetLevel level = make(helper, old);
        PlanetRecipe now = RuntimePlanets.recipe(server, id.dimension()).orElseThrow();
        helper.assertTrue(now.dealt().isPresent() && level.recipe().equals(now), "It was given a character as it opened, and saved");
        helper.assertTrue(now.character().tech().peopled() && now.character().day().equals(rolled.character().day()) && now.character().sky().equals(rolled.character().sky()),
                "People, day and sky as its star deals them: " + now.character());
        helper.assertTrue(now.hazards().isEmpty() && now.script().equals(old.script()) && now.sites().equals(old.sites()), "Its hazards, ground and finds are as they were");
        helper.assertTrue(now.character().grade() == dev.primordia.core.galaxy.PlanetCharacter.Grade.FAIR && !now.character().giant(), "No grade or giant is added");
        RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }

    /** A character from a later version, or broken, is dropped and the planet kept: it reads as one from before characters. */
    @GameTest(template = "floor", batch = "runtime_planet_character")
    public static void aCharacterThatDoesNotReadKeepsThePlanet(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        int[] at = tribeWorld(server, 0);
        PlanetRecipe rolled = Landings.prepare(server, at[0]).join().get(at[1]);
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        CompoundTag tag = (CompoundTag) dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.encodeStart(ops, rolled).getOrThrow();
        CompoundTag character = tag.getCompound("character");
        character.putString("tech", "spaceport");
        character.getCompound("weather").putString("kind", "plasma");
        PlanetRecipe read = dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(ops, tag).getOrThrow();
        helper.assertTrue(read.dealt().isEmpty(), "The character that doesn't read is dropped");
        helper.assertTrue(read.script().equals(rolled.script()) && read.hazards().equals(rolled.hazards()) && read.sites().equals(rolled.sites()) && read.life().equals(rolled.life()),
                "And the planet is kept as it was");
        helper.assertTrue(dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.parse(ops, dev.primordia.neoforge.worldgen.PlanetRecipes.CODEC.encodeStart(ops, rolled).getOrThrow())
                .getOrThrow().equals(rolled), "A good one still reads back exactly");
        helper.succeed();
    }
}
