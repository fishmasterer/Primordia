package dev.primordia.neoforge.test;

import com.mojang.serialization.JsonOps;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.planetgen.RolledPlanet;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.LandForm;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.PlanetGround;
import dev.primordia.neoforge.worldgen.PlanetRecipes;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import dev.primordia.neoforge.worldgen.StampPaintFeature;
import dev.primordia.neoforge.worldgen.TerrainScriptFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/** Rolled planets in a real world (docs/generated-planets.md): what core's PlanetRollTests can't see without the game. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RolledPlanetGameTests {
    private RolledPlanetGameTests() {}

    /** As in RuntimePlanetGameTests: a planet closes on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static PlanetRecipe recipe(RolledPlanet p, String star) {
        return p.recipe(new PlanetId("gametest-" + star, 0), p.look(), "cratered_moon");
    }

    private static RolledPlanet look(String name, long seed) {
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            RolledPlanet p = PlanetRoller.ofLook(i, seed);
            if (p.look().equals(name)) return p;
        }
        throw new IllegalArgumentException(name);
    }

    private static void addThings(Dressing d, Set<String> blocks) {
        for (var t : d.things()) {
            blocks.add(t.body());
            blocks.add(t.accent());
        }
    }

    /** Every look names only blocks the game has, saves and loads as it was, and builds a generator. */
    @GameTest(template = "floor")
    public static void everyLookCanBeBuilt(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        Set<String> wrong = new HashSet<>();
        for (int i = 0; i < PlanetRoller.looks(); i++) for (long seed = 1; seed <= 3; seed++) {
            RolledPlanet p = PlanetRoller.ofLook(i, seed);
            Set<String> blocks = new HashSet<>(Set.of(p.rock()));
            blocks.add(p.fluid());
            blocks.addAll(p.script().groundBlocks());
            addThings(p.script().dressing(), blocks);
            p.script().regions().forEach(r -> addThings(r.dressing(), blocks));
            for (var l : p.script().layers()) if (l.fill() != null) blocks.add(l.fill().block());
            blocks.removeAll(Set.of("", Dressing.BANDS));
            for (String b : blocks) if (!BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse(b))) wrong.add(p.look() + ": " + b);

            PlanetRecipe r = recipe(p, "codec");
            var tag = PlanetRecipes.CODEC.encodeStart(NbtOps.INSTANCE, r).getOrThrow();
            helper.assertTrue(PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().equals(r), p.look() + " saves and loads as it was");
            // A recipe is only ever saved with the world, but a script can also be a data pack's file.
            var file = TerrainScriptFunction.SCRIPT.codec();
            helper.assertTrue(file.parse(JsonOps.INSTANCE, file.encodeStart(JsonOps.INSTANCE, r.script()).getOrThrow()).getOrThrow().equals(r.script()), p.look() + "'s script can be written as a file and read back");
            PlanetGround.settings(access, r);
        }
        helper.assertTrue(wrong.isEmpty(), "Blocks no game has: " + wrong);
        helper.succeed();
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

    /**
     * A wooded planet: its ground is where the roller judged it to be, its first pad is clear, trees stand whole
     * across chunk edges, and the chunks a prune throws away come back the same beside the ones it keeps.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void aRolledPlanetIsDressedAndComesBackTheSame(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        RolledPlanet planet = look("Palm isles", 9);
        PlanetRecipe recipe = recipe(planet, "rolled");
        PlanetId id = recipe.id();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var script = StampPaintFeature.script(level.getChunkSource().randomState()).orElseThrow();
        Ground judged = new Ground(planet.script());
        for (int x = -600; x <= 600; x += 75) for (int z = -600; z <= 600; z += 75)
            helper.assertTrue(Math.abs(script.height(x, z) - judged.height(x, z)) < 1e-9, "The world's ground is the ground that was judged, at " + x + ", " + z);

        ChunkPos[] patch = new ChunkPos[81];
        BlockState[][] before = new BlockState[81][];
        for (int i = 0; i < 81; i++) {
            patch[i] = new ChunkPos(i % 9 - 4, i / 9 - 4);
            before[i] = blocks(level, patch[i]);
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            if (x * x + z * z > 144) continue;
            int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            helper.assertTrue(Math.abs(ground - judged.height(0, 0)) < 3, "Nothing stands on the pad at " + x + ", " + z + ": " + ground + " against " + judged.height(0, 0));
        }
        // A trunk or a leaf at a chunk's edge has its neighbour across the edge as often as one inside a chunk has.
        int[] edge = {0, 0}, inside = {0, 0};
        Set<Block> tops = new HashSet<>();
        for (int x = -60; x < 60; x++) for (int z = -60; z < 60; z++) {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            tops.add(level.getBlockState(pos.set(x, top, z)).getBlock());
            int[] count = (x & 15) == 15 ? edge : (x & 15) == 7 ? inside : null;
            if (count == null) continue;
            for (int y = top; y > top - 20; y--) {
                if (!level.getBlockState(pos.set(x, y, z)).is(Blocks.AZALEA_LEAVES)) continue;
                count[0]++;
                if (level.getBlockState(pos.set(x + 1, y, z)).is(Blocks.AZALEA_LEAVES)) count[1]++;
            }
        }
        helper.assertTrue(edge[0] > 40 && inside[0] > 40, "Trees stand here: " + edge[0] + " and " + inside[0] + " leaves");
        double across = edge[1] / (double) edge[0], within = inside[1] / (double) inside[0];
        helper.assertTrue(across > within - 0.2, "No tree is cut off at a chunk's edge: " + across + " against " + within);
        helper.assertTrue(tops.size() >= 5, "Its ground is not one block: " + tops);

        // Every other chunk was built in, like a chess board: each one thrown away has kept neighbours.
        for (int i = 0; i < 81; i += 2) level.setBlockAndUpdate(new BlockPos(patch[i].getMinBlockX() + 8, 300, patch[i].getMinBlockZ() + 8), Blocks.GOLD_BLOCK.defaultBlockState());
        helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the prune")).thenExecute(() -> {
            int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
            helper.assertTrue(did[0] == 41 && did[1] >= 40, "Half kept: " + did[0] + " kept, " + did[1] + " removed");
            ServerLevel again = RuntimePlanets.open(server, id);
            for (int i = 1; i < 81; i += 2) {
                BlockState[] now = blocks(again, patch[i]);
                int off = 0;
                // Water runs once people are near, so a flowing block may differ; nothing else may.
                for (int k = 0; k < now.length; k++) if (now[k] != before[i][k] && now[k].getFluidState().isEmpty() && before[i][k].getFluidState().isEmpty()) off++;
                helper.assertTrue(off == 0, "Chunk " + patch[i] + " comes back the same: " + off + " blocks differ");
            }
            RuntimePlanets.drop(server, id);
        }).thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for it to close")).thenSucceed();
    }

    /** A planet of every land form saves and loads with it, and one with plain ground writes no form at all, as before there were any. */
    @GameTest(template = "floor")
    public static void everyLandFormSavesAndLoads(GameTestHelper helper) {
        var file = TerrainScriptFunction.SCRIPT.codec();
        for (LandForm.Kind kind : LandForm.Kind.values()) {
            RolledPlanet p = PlanetRoller.ofForm(kind, 3);
            PlanetRecipe r = recipe(p, "form-codec");
            var tag = PlanetRecipes.CODEC.encodeStart(NbtOps.INSTANCE, r).getOrThrow();
            PlanetRecipe back = PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
            helper.assertTrue(back.equals(r) && back.script().land().form().kind() == kind, kind + " saves and loads as it was");
            var json = file.encodeStart(JsonOps.INSTANCE, r.script()).getOrThrow();
            helper.assertTrue(file.parse(JsonOps.INSTANCE, json).getOrThrow().equals(r.script()), kind + "'s script can be written as a file and read back");
            boolean written = json.getAsJsonObject().getAsJsonObject("land").has("form");
            helper.assertTrue(written == (kind != LandForm.Kind.PLAIN), kind + (written ? " writes" : " leaves out") + " its form");
            PlanetGround.settings(helper.getLevel().registryAccess(), r);
        }
        helper.succeed();
    }

    /**
     * One planet of every land form, made for real one after another: at each of its three pads there is standing
     * ground, dry and where the roller judged it, and the world's ground is the judged ground where the form shows.
     */
    @GameTest(template = "floor", batch = "runtime_planets", timeoutTicks = PATIENCE)
    public static void everyLandFormHasGroundAtItsPads(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var seq = helper.startSequence();
        for (LandForm.Kind kind : LandForm.Kind.values()) {
            RolledPlanet planet = PlanetRoller.ofForm(kind, 7);
            PlanetRecipe recipe = planet.recipe(new PlanetId("gametest-forms", kind.ordinal()), planet.look(), "cratered_moon");
            seq.thenExecute(() -> {
                ServerLevel level = RuntimePlanets.make(server, recipe);
                var script = StampPaintFeature.script(level.getChunkSource().randomState()).orElseThrow();
                Ground judged = new Ground(planet.script());
                int[] at = planet.script().land().form().showcase(planet.seed());
                for (int dx = -120; dx <= 120; dx += 40) for (int dz = -120; dz <= 120; dz += 40)
                    helper.assertTrue(Math.abs(script.height(at[0] + dx, at[1] + dz) - judged.height(at[0] + dx, at[1] + dz)) < 1e-9, kind + ": the world's ground is the judged ground");
                for (var pad : planet.script().pads()) {
                    level.getChunk(pad.x() >> 4, pad.z() >> 4); // a height map only answers for a chunk that is made
                    int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pad.x(), pad.z());
                    BlockState under = level.getBlockState(new BlockPos(pad.x(), ground - 1, pad.z()));
                    helper.assertTrue(Math.abs(ground - 1 - judged.height(pad.x(), pad.z())) < 3, kind + ": the pad at " + pad.x() + ", " + pad.z() + " is where it was judged: " + ground);
                    helper.assertTrue(under.isSolid() && under.getFluidState().isEmpty(), kind + ": there is standing ground at the pad at " + pad.x() + ", " + pad.z() + ": " + under);
                }
                RuntimePlanets.drop(server, recipe.id());
            }).thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(recipe.id()) && !RuntimePlanets.isFiling(recipe.id()), "Waiting for " + kind + " to close"));
        }
        seq.thenSucceed();
    }
}
