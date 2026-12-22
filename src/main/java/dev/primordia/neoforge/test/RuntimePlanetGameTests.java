package dev.primordia.neoforge.test;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.terrain.StampField;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.voyage.Planets;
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
     * Prune keeps what someone stayed in, built a chest in, claimed or left a creature in, and throws the rest away;
     * a chunk thrown away comes back block for block, right beside one that was kept.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void aPrunedChunkComesBackTheSame(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = moon("prune", 31);
        PlanetId id = recipe.id();
        PlanetLevel level = make(helper, recipe);
        Claimant owner = new Claimant(Claimant.SETTLEMENT, UUID.randomUUID());
        // A 5 by 5 patch away from the pad. The middle row is kept for four reasons, the rest is untouched.
        ChunkPos[] patch = new ChunkPos[25];
        BlockState[][] before = new BlockState[25][];
        for (int i = 0; i < 25; i++) {
            patch[i] = new ChunkPos(20 + i % 5, 20 + i / 5);
            before[i] = blocks(level, patch[i]);
        }
        ChunkPos lived = patch[10], chest = patch[11], claimed = patch[12], creature = patch[13], spare = patch[17];
        BlockPos up = new BlockPos(0, 300, 0);
        for (ChunkPos c : new ChunkPos[]{lived, chest, claimed, creature, spare}) level.setBlockAndUpdate(up.offset(c.getMinBlockX() + 8, 0, c.getMinBlockZ() + 8), Blocks.GOLD_BLOCK.defaultBlockState());
        level.getChunk(lived.x, lived.z).setInhabitedTime(1);
        level.setBlockAndUpdate(up.offset(chest.getMinBlockX() + 8, 1, chest.getMinBlockZ() + 8), Blocks.CHEST.defaultBlockState());
        Claims.claim(server, new ChunkRef(id.dimension(), claimed.x, claimed.z), owner, 10, null);
        var stand = EntityType.ARMOR_STAND.create(level);
        stand.setNoGravity(true);
        stand.moveTo(creature.getMinBlockX() + 8.5, 301, creature.getMinBlockZ() + 8.5);
        level.addFreshEntity(stand);
        helper.assertTrue(RuntimePlanets.drop(server, id) == RuntimePlanets.Answer.CLAIMED, "Claimed land can't be dropped");
        helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts");

        helper.startSequence().thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
            helper.assertTrue(did[0] == 4 && did[1] >= 21, "Four chunks kept, the rest gone: " + did[0] + " kept, " + did[1] + " removed");
            ServerLevel again = RuntimePlanets.open(server, id);
            for (ChunkPos c : new ChunkPos[]{lived, chest, claimed, creature}) {
                again.getChunk(c.x, c.z);
                helper.assertTrue(again.getBlockState(up.offset(c.getMinBlockX() + 8, 0, c.getMinBlockZ() + 8)).is(Blocks.GOLD_BLOCK), "Chunk " + c + " was kept");
            }
            for (int i = 0; i < 25; i++) {
                if (i >= 10 && i < 14) continue;
                int off = differences(before[i], blocks(again, patch[i]));
                helper.assertTrue(off == 0, "Chunk " + patch[i] + " comes back the same: " + off + " blocks differ");
            }
            // With the reasons gone, nothing is kept and the folder goes too. The planet itself is still known.
            Claims.unclaim(server, new ChunkRef(id.dimension(), claimed.x, claimed.z), owner);
            again.getChunk(lived.x, lived.z).setInhabitedTime(0);
            again.getChunk(lived.x, lived.z).setUnsaved(true);
            again.setBlockAndUpdate(up.offset(chest.getMinBlockX() + 8, 1, chest.getMinBlockZ() + 8), Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> {
            // The creature's chunk hands its entities over a tick or two after it loads.
            var here = ((ServerLevel) server.getLevel(RuntimePlanets.key(id))).getEntity(stand.getUUID());
            helper.assertTrue(here != null, "Waiting for the armor stand to load");
            here.discard();
        }).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The second prune starts"))
        .thenWaitUntil(() -> assertClosed(helper, id)).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
            helper.assertTrue(did[0] == 0 && !Files.exists(folder(server, id)), "Nothing kept, so no folder: " + did[0] + " kept");
            helper.assertTrue(RuntimePlanets.recipe(server, id.dimension()).isPresent(), "The planet is still known");
            int off = differences(before[12], blocks(RuntimePlanets.open(server, id), patch[12]));
            helper.assertTrue(off == 0, "And made again the same: " + off + " blocks differ");
            RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> assertClosed(helper, id)).thenSucceed();
    }
}
