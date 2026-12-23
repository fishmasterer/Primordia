package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.Planet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;

import javax.annotation.Nullable;
import java.util.List;

/** The level of a planet made while the game runs ({@link RuntimePlanets}). It differs from any other in its seed: the recipe's, not the world's. */
public final class PlanetLevel extends ServerLevel {
    /** Nobody watches a planet load. */
    private static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos pos) {}

        @Override
        public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    };

    // Not final and given no value here on purpose: ServerLevel's constructor asks for the seed before this class's
    // fields are set, so the first ask looks the recipe up and keeps it.
    private PlanetRecipe recipe;
    private Planet planet;
    private java.util.Set<net.minecraft.world.level.block.Block> ownGround;
    /** Null while ServerLevel's constructor runs. */
    private final PlanetChanges.Watch watch;
    private PlanetWeathers.State weather;

    PlanetLevel(MinecraftServer server, ResourceKey<Level> key, LevelStem stem, PlanetRecipe recipe) {
        super(server, server.executor, server.storageSource, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), key, stem,
                QUIET, false, BiomeManager.obfuscateSeed(recipe.seed()), List.of(), false, server.overworld().getRandomSequences());
        watch = new PlanetChanges.Watch(this);
        // No chunk is loaded yet, so nothing is in the lists these replace. Same rule for when a chunk's ticks may run.
        java.util.function.LongPredicate ready = c -> areEntitiesLoaded(c) && getChunkSource().isPositionTicking(c);
        blockTicks = watch.ticks(ready);
        fluidTicks = watch.ticks(ready);
    }

    public PlanetRecipe recipe() {
        if (recipe == null) recipe = RuntimePlanets.recipe(getServer(), dimension().location().toString()).orElseThrow();
        return recipe;
    }

    /** This world as the Space stage's rules see it. */
    public Planet planet() {
        if (planet == null) planet = recipe().planet();
        return planet;
    }

    /** Which region of its planet a column is in, by its place in four-block steps; 0 for the planet's own ground, and on any planet with no regions. */
    public static int region(net.minecraft.world.level.biome.BiomeSource source, int x, int z) {
        return source instanceof RegionBiomes regions ? regions.region(x, z) : 0;
    }

    /** The blocks this planet's recipe lays as its ground: what may turn to soil. Its rocks' and plants' own blocks are not among them. */
    public java.util.Set<net.minecraft.world.level.block.Block> ownGround() {
        if (ownGround == null) {
            java.util.Set<net.minecraft.world.level.block.Block> out = new java.util.HashSet<>();
            for (String id : recipe().script().groundBlocks()) {
                BlockState s = StampPaintFeature.block(id);
                if (!s.isAir() && s.getFluidState().isEmpty()) out.add(s.getBlock());
            }
            ownGround = java.util.Set.copyOf(out);
        }
        return ownGround;
    }

    @Override
    public long getSeed() {
        return recipe().seed();
    }

    // ---- its own day (PlanetDays, docs/planet-sky.md) ---------------------------------------------------------

    /** Where its sun is: the planet's own time of day. Every timer still reads the world's day ({@link #getDayTime}). */
    @Override
    public float getTimeOfDay(float partial) {
        var c = PlanetDays.character(this);
        return c.isEmpty() ? super.getTimeOfDay(partial) : dimensionType().timeOfDay(PlanetDays.dayTime(this, c.get()));
    }

    /** Moons, a ring or a giant light its nights: the sky is never darkened past what they leave. */
    @Override
    public int getSkyDarken() {
        int dark = super.getSkyDarken();
        var c = PlanetDays.character(this);
        return c.isEmpty() ? dark : Math.min(dark, dev.primordia.core.galaxy.PlanetClock.darkest(c.get().sky()));
    }

    // ---- its own weather (PlanetWeathers, docs/planet-sky.md) ------------------------------------------------------

    PlanetWeathers.State weatherState() {
        if (weather == null) weather = new PlanetWeathers.State();
        return weather;
    }

    /** The world's rain is not this planet's: it storms only inside its cells ({@link #isRainingAt}). */
    @Override
    public float getRainLevel(float partial) {
        return 0;
    }

    @Override
    public float getThunderLevel(float partial) {
        return 0;
    }

    /** Whether a wet storm is anywhere on the planet. */
    @Override
    public boolean isRaining() {
        return watch != null && PlanetWeathers.raining(this);
    }

    /** Its own strikes fall in its thunder cells ({@link PlanetWeathers}); the game's are never started here. */
    @Override
    public boolean isThundering() {
        return false;
    }

    /** Rain falls inside a wet cell on open ground: so fires go out there, whatever the biome says. */
    @Override
    public boolean isRainingAt(BlockPos pos) {
        return watch != null && PlanetWeathers.rainingAt(this, pos);
    }

    @Override
    public void tickPrecipitation(BlockPos column) {
        PlanetWeathers.precipitation(this, column);
    }

    /** Whether chunks are still loading, saving or held here. */
    boolean busy() {
        ChunkMap chunks = getChunkSource().chunkMap;
        return chunks.hasWork();
    }

    // ---- which chunks people change (PlanetChanges) -----------------------------------------------------------

    PlanetChanges.Watch watch() {
        return watch;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int depth) {
        if (!PlanetChanges.Watch.settling(state, flags)) return super.setBlock(pos, state, flags, depth);
        boolean[] did = {false};
        watch.settle(() -> did[0] = super.setBlock(pos, state, flags, depth));
        return did[0];
    }

    @Override
    public void onBlockStateChange(BlockPos pos, BlockState was, BlockState now) {
        super.onBlockStateChange(pos, was, now);
        watch.changed(pos, was, now);
    }

    @Override
    public void blockEntityChanged(BlockPos pos) {
        super.blockEntityChanged(pos);
        watch.contents(pos);
    }

    @Override
    public void tickChunk(LevelChunk chunk, int randomTicks) {
        watch.growing(chunk, () -> super.tickChunk(chunk, randomTicks));
    }

    @Override
    public void tickNonPassenger(Entity entity) {
        watch.moving(entity, () -> super.tickNonPassenger(entity));
    }

    @Override
    protected void tickBlockEntities() {
        watch.machines(super::tickBlockEntities);
    }
}
