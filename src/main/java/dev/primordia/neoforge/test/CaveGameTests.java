package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetRises;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.Rise;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.PlanetRecipes;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Caves of a planet's own, what grows in them, and what lies under a sea (docs/planet-depth.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CaveGameTests {
    private CaveGameTests() {}

    private static final int LOOK = 3;

    private static PlanetRecipe styled(PlanetDepth.Style style) {
        for (long seed = 1; ; seed++) if (PlanetDepth.roll(seed).caves().style() == style)
            return RuntimePlanetGameTests.look("Glow woods", "caves-" + style.id(), 5, new PlanetRecipe.Life("mycel", 1, false, 0, 0)).ofKind(Mineral.VIOLITE.world).withDepth(PlanetDepth.roll(seed));
    }

    @GameTest(template = "floor", batch = "caves", timeoutTicks = 60000)
    public static void aPlanetsCavesAreItsOwn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe halls = styled(PlanetDepth.Style.HALLS), tubes = styled(PlanetDepth.Style.TUBES);
        CompoundTag saved = (CompoundTag) PlanetRecipes.CODEC.encodeStart(NbtOps.INSTANCE, halls).getOrThrow();
        helper.assertTrue(PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(halls), "A recipe keeps its caves");
        CompoundTag bad = saved.copy(), old = saved.copy();
        bad.getCompound("depth").getCompound("caves").putString("style", "nonsense");
        helper.assertTrue(PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, bad).isError(), "Caves that don't read are an error, never plain ones");
        old.remove("depth");
        PlanetRecipe before = PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow();
        helper.assertTrue(before.deep().isEmpty() && before.depth().equals(PlanetDepth.PLAIN), "One saved before has the caves it had");
        helper.assertTrue(PlanetRecipes.CODEC.encodeStart(NbtOps.INSTANCE, before).getOrThrow().equals(old), "And is saved as it was");

        List<Integer> open = new ArrayList<>();
        for (PlanetRecipe recipe : List.of(halls, tubes)) {
            PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
            int air = 0, floor = 0, glow = 0, high = 0, low = 0;
            for (int cx = -LOOK; cx <= LOOK; cx++) for (int cz = -LOOK; cz <= LOOK; cz++) {
                var chunk = level.getChunk(cx, cz);
                for (BlockPos pos : BlockPos.betweenClosed(cx << 4, level.getMinBuildHeight() + 6, cz << 4, (cx << 4) + 15, 160, (cz << 4) + 15)) {
                    BlockState s = chunk.getBlockState(pos);
                    boolean seam = s.getBlock() instanceof Minerals.SeamBlock;
                    if (seam && pos.getY() < -8) low++;
                    if (seam && pos.getY() >= -8) high++;
                    if (pos.getY() > chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX() & 15, pos.getZ() & 15) - 4) continue;
                    if (s.isAir() || s.is(Blocks.WATER)) air++;
                    if (s.is(Blocks.WARPED_NYLIUM)) floor++;
                    if (s.is(Blocks.SHROOMLIGHT)) glow++;
                }
            }
            System.out.println("Caves: " + recipe.depth().caves().style() + ": " + air + " open, " + floor + " of garden floor, " + glow + " lights, seams " + high + " high and " + low + " low");
            helper.assertTrue(floor > 100 && glow > 3, "Its garden grows in its caves: " + floor + ", " + glow);
            helper.assertTrue(low * 3 > high, "Its mineral is rich at depth: " + low + " low, " + high + " high");
            open.add(air);
            RuntimePlanets.drop(server, recipe.id());
        }
        helper.assertTrue(!open.get(0).equals(open.get(1)), "Two styles are hollowed differently");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(List.of(halls, tubes).stream().noneMatch(r -> RuntimePlanets.isOpen(r.id()) || RuntimePlanets.isFiling(r.id())), "Waiting for the planets to close")).thenSucceed();
    }

    @GameTest(template = "floor", batch = "caves", timeoutTicks = 60000)
    public static void findsLieUnderASea(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe bare = RuntimePlanetGameTests.look("Palm isles", "undersea", 5, PlanetRecipe.Life.NONE);
        helper.assertTrue(bare.sea(), "It has a sea");
        List<Site> sites = new ArrayList<>();
        for (Site.Kind k : PlanetSites.SUNK) PlanetSites.one(bare, k).filter(s -> sites.stream().allMatch(o -> Math.hypot(o.x() - s.x(), o.z() - s.z()) > 60)).ifPresent(sites::add);
        helper.assertTrue(!sites.isEmpty(), "Something lies under it");
        PlanetRecipe recipe = bare.withSites(sites);
        PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
        for (Site site : sites) {
            BlockPos chest = RuntimePlanetGameTests.chest(helper, level, site);
            helper.assertTrue(chest.getY() < recipe.seaLevel() - 3, site + " is under the sea: " + chest);
            helper.assertTrue(level.getFluidState(chest.above()).isEmpty() == (site.kind() == Site.Kind.DOME), "Only a dome has air in it: " + site);
            BlockPos vent = FindGameTests.on(level, site, SiteShapes.Role.VENT);
            helper.assertTrue(level.getBlockState(vent).is(Blocks.SOUL_SAND) && level.getBlockState(vent.above()).is(Blocks.BUBBLE_COLUMN), site + " sends up bubbles: " + vent + " " + level.getBlockState(vent) + ", " + level.getBlockState(vent.above()));
            helper.assertTrue(level.getBlockState(new BlockPos(vent.getX(), recipe.seaLevel() + 1, vent.getZ())).isAir(), "As far as the top of the sea");
        }
        System.out.println("Under the sea: " + sites);
        var id = recipe.id();
        RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }

    /** Every block of the chunks about a rise, in the order asked for them. */
    private static java.util.Map<Long, Integer> hashes(PlanetLevel level, Rise about, boolean backwards) {
        java.util.Map<Long, Integer> out = new java.util.HashMap<>();
        int r = (about.reach() >> 4) + 1, mx = about.x() >> 4, mz = about.z() >> 4;
        for (int i = 0; i < (2 * r + 1) * (2 * r + 1); i++) {
            int n = backwards ? (2 * r + 1) * (2 * r + 1) - 1 - i : i, cx = mx - r + n % (2 * r + 1), cz = mz - r + n / (2 * r + 1), hash = 1;
            var chunk = level.getChunk(cx, cz);
            for (var section : chunk.getSections()) for (int k = 0; k < 4096; k++) hash = hash * 31 + net.minecraft.world.level.block.Block.getId(section.getBlockState(k & 15, k >> 8, k >> 4 & 15));
            out.put(net.minecraft.world.level.ChunkPos.asLong(cx, cz), hash);
        }
        return out;
    }

    @GameTest(template = "floor", batch = "caves", timeoutTicks = 60000)
    public static void landHangsOverLand(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", "rises", 5, new PlanetRecipe.Life("mycel", 1, false, 0, 0)).ofKind(Mineral.VIOLITE.world);
        List<Rise> rises = PlanetRises.lay(bare, Rise.Kind.ISLE);
        Rise isle = rises.getFirst();
        PlanetRecipe recipe = bare.withDepth(PlanetDepth.PLAIN.with(rises));
        var saved = PlanetRecipes.CODEC.encodeStart(NbtOps.INSTANCE, recipe).getOrThrow();
        helper.assertTrue(PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(recipe), "A recipe keeps its isles");
        ((CompoundTag) saved).getCompound("depth").getList("rises", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).putString("kind", "nonsense");
        helper.assertTrue(PlanetRecipes.CODEC.parse(NbtOps.INSTANCE, saved).isError(), "One that doesn't read is an error, never left out");

        PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, recipe);
        var before = hashes(level, isle, false);
        String rock = recipe.palette().rock();
        int covered = 0, dressed = 0, topped = 0, seams = 0;
        for (int x = isle.x() - isle.radius() / 2; x <= isle.x() + isle.radius() / 2; x++) for (int z = isle.z() - isle.radius() / 2; z <= isle.z() + isle.radius() / 2; z++) {
            covered++;
            int top = isle.roof();
            while (top > isle.foot() && level.getBlockState(new BlockPos(x, top, z)).isAir()) top--;
            if (top > isle.top() - 6) topped++;
            int y = isle.foot() - 1;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
            while (y > level.getMinBuildHeight() && level.getBlockState(pos.setY(y)).canBeReplaced()) y--;
            BlockState land = level.getBlockState(pos);
            if (land.getBlock() instanceof Minerals.SeamBlock) seams++;
            if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(land.getBlock()).toString().equals(rock)) dressed++;
        }
        System.out.println("Isle: " + isle + ", " + topped + " of " + covered + " columns have its top, " + dressed + " have dressed land under it");
        helper.assertTrue(topped * 10 > covered * 9, "It is there: " + topped + " of " + covered);
        helper.assertTrue(dressed * 10 > covered * 9, "The land under it is dressed as the rest is: " + dressed + " of " + covered);
        helper.assertTrue(seams == 0, "No mineral lies on the ground under it: " + seams);
        var id = recipe.id();
        helper.startSequence().thenIdle(2).thenExecute(() -> helper.assertTrue(RuntimePlanets.prune(server, id) == RuntimePlanets.Answer.STARTED, "The prune starts"))
                .thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenExecute(() -> {
                    helper.assertTrue(RuntimePlanets.lastPrune(id).orElseThrow()[0] == 0, "No chunk was kept");
                    PlanetLevel again = (PlanetLevel) RuntimePlanets.open(server, id);
                    helper.assertTrue(hashes(again, isle, true).equals(before), "Its chunks are made again as they were, in any order");
                    RuntimePlanets.drop(server, id);
                }).thenWaitUntil(() -> helper.assertTrue(!RuntimePlanets.isOpen(id) && !RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }
}
