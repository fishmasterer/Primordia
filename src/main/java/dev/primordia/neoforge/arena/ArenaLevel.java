package dev.primordia.neoforge.arena;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The world the apexes' arenas stand in ({@link ArenaWorld}), after {@link FieldLevel}: a block changes only through
 * {@link #change}, a creature gets in only through {@link #place}, no water or sand moves by itself, and nothing in it is
 * ever saved. It is always noon, and never rains.
 */
public final class ArenaLevel extends ServerLevel {
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "arena"));

    private boolean changing, placing;

    ArenaLevel(MinecraftServer server, LevelStem stem) {
        super(server, server.executor, server.storageSource, new Dry(server), KEY, stem, FieldLevel.QUIET, false, BiomeManager.obfuscateSeed(0), List.of(), false, server.overworld().getRandomSequences());
        blockTicks = new Still<>(this);
        fluidTicks = new Still<>(this);
    }

    /** It never rains, whatever it does at home. */
    private static final class Dry extends DerivedLevelData {
        Dry(MinecraftServer server) {
            super(server.getWorldData(), server.getWorldData().overworldData());
        }

        @Override
        public boolean isRaining() { return false; }

        @Override
        public boolean isThundering() { return false; }
    }

    /** Sand, water and plants ask to be looked at again when something beside them changes; here nobody does. */
    private static final class Still<T> extends LevelTicks<T> {
        Still(ServerLevel level) {
            super(at -> false, level.getProfilerSupplier());
        }

        @Override
        public void schedule(ScheduledTick<T> tick) {}
    }

    /** Whether a level is the arenas' world, on either side. */
    public static boolean is(Level level) {
        return level.dimension() == KEY;
    }

    /** The only way a block changes here. Nothing beside it takes notice. */
    boolean change(BlockPos pos, BlockState state) {
        changing = true;
        try {
            boolean did = setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            getChunkAt(pos).setUnsaved(false);
            return did;
        } finally {
            changing = false;
        }
    }

    /** Puts something into an arena. No creature gets in any other way ({@link ArenaGuard}). */
    boolean place(Entity e) {
        placing = true;
        try {
            return addFreshEntity(e);
        } finally {
            placing = false;
        }
    }

    boolean placing() {
        return placing;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int depth) {
        return changing && super.setBlock(pos, state, flags, depth);
    }

    /** Nothing grows, melts, burns or freezes here, and no lightning falls. */
    @Override
    public void tickChunk(LevelChunk chunk, int randomTicks) {}

    @Override
    public void save(@Nullable ProgressListener progress, boolean flush, boolean skip) {}

    @Override
    public void startTickingChunk(LevelChunk chunk) {
        super.startTickingChunk(chunk);
        chunk.setUnsaved(false);
    }

    /** Whether chunks are still loading, saving or held here. */
    boolean busy() {
        return getChunkSource().chunkMap.hasWork();
    }
}
