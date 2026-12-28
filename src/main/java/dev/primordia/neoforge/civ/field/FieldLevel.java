package dev.primordia.neoforge.civ.field;

import dev.primordia.core.field.FieldLand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.util.ProgressListener;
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
import java.util.function.BooleanSupplier;

/**
 * A battle world ({@link FieldWorlds}): one kind of land, and nothing in it ever changes. That is held here, at the one
 * place every block change goes through, so no tool, spell, explosion or creature needs a rule of its own. The hour
 * and the weather are the overworld's.
 */
public final class FieldLevel extends ServerLevel {
    private static final String FOLDER = "battlefield/";
    /** Nobody watches it load. */
    public static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos pos) {}

        @Override
        public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    };

    private final FieldLand land;
    private boolean marking, placing;
    /** One tick in so many goes by while it is slowed, and the server's tick at which it is itself again; 0 for not slowed. */
    private static final int SLOW = 3;
    private int slowUntil;

    FieldLevel(MinecraftServer server, FieldLand land, LevelStem stem) {
        super(server, server.executor, server.storageSource, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), key(land), stem,
                QUIET, false, BiomeManager.obfuscateSeed(land.ordinal()), List.of(), false, server.overworld().getRandomSequences());
        this.land = land;
    }

    public static ResourceKey<Level> key(FieldLand land) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, FOLDER + land.id()));
    }

    /** Whether a dimension, by its id, is a battle world, open or not. */
    public static boolean is(String dimension) {
        return dimension.startsWith(dev.primordia.neoforge.Primordia.MODID + ":" + FOLDER);
    }

    /** As {@link #is(String)}, on either side. */
    public static boolean is(ResourceKey<Level> dimension) {
        ResourceLocation id = dimension.location();
        return id.getPath().startsWith(FOLDER) && id.getNamespace().equals(dev.primordia.neoforge.Primordia.MODID);
    }

    public FieldLand land() {
        return land;
    }

    /** Slows this field, and what its players see of it, for so many of the server's ticks. No other level is touched. Nothing happens on a server that doesn't run at its usual speed. */
    void slow(int ticks) {
        var rate = getServer().tickRateManager();
        if (!rate.runsNormally() || rate.tickrate() != 20) return;
        slowUntil = getServer().getTickCount() + ticks;
        for (ServerPlayer p : players()) p.connection.send(new ClientboundTickingStatePacket(20f / SLOW, false));
    }

    /** Whether it stands still this tick. */
    boolean held() {
        int left = slowUntil - getServer().getTickCount();
        return left > 0 && left % SLOW != 0;
    }

    @Override
    public void tick(BooleanSupplier hasTime) {
        if (slowUntil > 0 && getServer().getTickCount() >= slowUntil) {
            slowUntil = 0;
            for (ServerPlayer p : players()) p.connection.send(ClientboundTickingStatePacket.from(getServer().tickRateManager()));
        }
        if (!held()) super.tick(hasTime);
    }

    /** Ticks after a change that every chunk is still looked at each tick, for its light to settle, and how often they are otherwise. */
    private static final int SETTLES = 40, LOOK = 20;
    private int settled;

    /**
     * Whether its chunks need no look this tick. A server goes through all of them every tick for creatures to spawn, plants to grow,
     * changed blocks to tell players of and ground to save. Here there is only a change now and then, and none of the rest.
     */
    public boolean still() {
        int now = getServer().getTickCount();
        return now > settled && now % LOOK != 0;
    }

    /** Runs a change to its blocks that is allowed: the banners along an edge and round a zone, and nothing else. */
    void mark(Runnable change) {
        settled = getServer().getTickCount() + SETTLES;
        marking = true;
        try {
            change.run();
        } finally {
            marking = false;
        }
    }

    /** Puts one of a battle's creatures on the field. No other creature gets in ({@link FieldGuard}). */
    boolean place(net.minecraft.world.entity.Entity creature) {
        placing = true;
        try {
            return addFreshEntity(creature);
        } finally {
            placing = false;
        }
    }

    boolean placing() {
        return placing;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int depth) {
        return marking && super.setBlock(pos, state, flags, depth);
    }

    /** Nothing grows, melts, burns or freezes here, and no lightning falls. */
    @Override
    public void tickChunk(LevelChunk chunk, int randomTicks) {}

    /** Its ground is never kept, so the world's saves pass it by. */
    @Override
    public void save(@Nullable ProgressListener progress, boolean flush, boolean skip) {}

    /** A chunk is as it will always be once it is made, so there is nothing to write when it unloads. */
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
