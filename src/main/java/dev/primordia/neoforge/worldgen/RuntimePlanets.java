package dev.primordia.neoforge.worldgen;

import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetRoom;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.BorderChangeListener;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Planets made while the server runs (docs/runtime-planets.md). A planet is a {@link PlanetRecipe} kept with the world
 * ({@link RuntimePlanetData}) and, while someone is there, a {@link PlanetLevel}. Nothing is in a data pack.
 *
 * <ul>
 *   <li>{@link #make} keeps a recipe and opens its level; {@link #open} opens a kept planet again.</li>
 *   <li>A planet nobody has been on for {@link #GRACE} ticks is saved and closed. Then, at most once a game day for
 *       each planet, it is pruned.</li>
 *   <li>{@link #prune} throws away the chunks nobody has changed; they come back the same.</li>
 *   <li>Only so many may be open at once ({@link #hasRoom}). That stops new landings, never someone already there.</li>
 *   <li>{@link #drop} forgets the planet and deletes its folder.</li>
 * </ul>
 *
 * Ask {@link #level} for a dimension that may be a closed planet, instead of {@code server.getLevel}. All of it is
 * for the server thread.
 */
public final class RuntimePlanets {
    private RuntimePlanets() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** How long a planet stays open with nobody on it: long enough to hop home and back, or to look away from a death screen. */
    public static final int GRACE = 600;
    /** Closing normally takes a second or two; past this it is logged, once. */
    private static final int SLOW = 1200;

    /** What happens to a planet's files once its level is closed. */
    private enum Then { KEEP, PRUNE, DROP }

    /** A planet whose level is open. */
    private static final class Open {
        final PlanetLevel level;
        final BorderChangeListener border;
        int empty;
        /** Null while in use; otherwise the level is winding down, and this comes after. */
        @Nullable Then closing;
        int closingFor;

        Open(PlanetLevel level, BorderChangeListener border) {
            this.level = level;
            this.border = border;
        }
    }

    private static final ServerScoped<Map<PlanetId, Open>> open = ServerScoped.of(HashMap::new); // memory-only: the levels open now
    private static final ServerScoped<Map<PlanetId, CompletableFuture<PlanetFiles.Pruned>>> filing = ServerScoped.of(HashMap::new); // memory-only: file work on closed planets, finished before the server stops
    private static final ServerScoped<Set<PlanetId>> wanted = ServerScoped.of(java.util.concurrent.ConcurrentHashMap::newKeySet); // memory-only: planets whose prune should stop, because someone is going there
    private static final ServerScoped<Map<PlanetId, Long>> prunedOn = ServerScoped.of(HashMap::new); // memory-only: the day each planet was last pruned by itself; a restart may prune one a second time that day
    private static final ServerScoped<Map<PlanetId, PlanetFiles.Pruned>> pruned = ServerScoped.of(HashMap::new); // memory-only: the last prune's result, for the command and tests
    private static final ServerScoped<Set<UUID>> stranded = ServerScoped.perPlayer(HashSet::new); // memory-only: players logging in to a planet that is gone, for one tick

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            for (PlanetId id : List.copyOf(filing.get().keySet())) finishFiling(id);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.LoadFromFile e) -> {
            if (e.getEntity() instanceof ServerPlayer p) loggingIn(p, e.getPlayerDirectory());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && stranded.get().remove(p.getUUID())) Planets.sendHome(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> showAir(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> showAir(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> showAir(e.getEntity()));
        // A bed on a planet: have it open by the time its owner presses Respawn.
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) level(p.server, p.getRespawnDimension());
        });
    }

    // ---- what there is ----------------------------------------------------------------------------------------

    /** Every planet made in this world. */
    public static List<PlanetRecipe> all(MinecraftServer server) {
        return RuntimePlanetData.KIND.get(server).get();
    }

    /** The recipe behind a dimension id, if it is one of these planets. */
    public static Optional<PlanetRecipe> recipe(MinecraftServer server, String dimension) {
        return PlanetId.ofDimension(dimension).flatMap(id -> RuntimePlanetData.KIND.get(server).find(id));
    }

    /** One of these planets as the Space stage sees it, by its id (which is its dimension's). Empty on a remote client. */
    public static Optional<Planet> planet(String id) {
        if (PlanetId.ofDimension(id).isEmpty()) return Optional.empty();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? Optional.empty() : recipe(server, id).map(PlanetRecipe::planet);
    }

    public static ResourceKey<Level> key(PlanetId id) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id.dimension()));
    }

    public static boolean isOpen(PlanetId id) {
        return open.get().containsKey(id);
    }

    public static int openCount() {
        return open.get().size();
    }

    /** Whether file work on a closed planet is still running. */
    public static boolean isFiling(PlanetId id) {
        return filing.get().containsKey(id);
    }

    /** Whether file work on some closed planet is still going on another thread: the game tests' ticks wait for it. */
    public static boolean forTestsFiling() {
        return filing.get().values().stream().anyMatch(f -> !f.isDone());
    }

    // ---- opening ----------------------------------------------------------------------------------------------

    /** Any level by its key, opening it first if it is a planet that is closed. Null if there is no such level. */
    @Nullable
    public static ServerLevel level(MinecraftServer server, ResourceKey<Level> key) {
        Optional<PlanetId> id = PlanetId.ofDimension(key.location().toString());
        return id.isPresent() ? open(server, id.get()) : server.getLevel(key);
    }

    /** Keeps a new planet and opens it. If the world already has one at that address, that one is opened as it is. */
    @Nullable
    public static ServerLevel make(MinecraftServer server, PlanetRecipe recipe) {
        RuntimePlanetData data = RuntimePlanetData.KIND.get(server);
        if (data.find(recipe.id()).isPresent()) return open(server, recipe.id());
        finishFiling(recipe.id());
        data.add(recipe);
        ServerLevel level = open(server, recipe.id());
        if (level == null) data.remove(recipe.id()); // it can't be built, so it isn't kept
        return level;
    }

    /** Opens a kept planet's level, or returns it if it is open. Null if there is no such planet, it is being dropped, or it can't be built. */
    @Nullable
    public static ServerLevel open(MinecraftServer server, PlanetId id) {
        Open here = open.get().get(id);
        if (here != null) {
            if (here.closing == Then.DROP) return null;
            here.closing = null;
            here.empty = 0;
            return here.level;
        }
        Optional<PlanetRecipe> recipe = RuntimePlanetData.KIND.get(server).find(id);
        if (recipe.isEmpty()) return null;
        finishFiling(id);
        recipe = Optional.of(upgraded(server, recipe.get()));

        ResourceKey<Level> key = key(id);
        PlanetLevel level;
        try {
            level = new PlanetLevel(server, key, PlanetGround.stem(server.registryAccess(), recipe.get()), recipe.get());
        } catch (RuntimeException e) {
            LOG.error("Primordia could not open planet {}", id.dimension(), e);
            return null;
        }
        // The rest is what MinecraftServer does for each level as it starts.
        WorldBorder home = server.overworld().getWorldBorder();
        level.getWorldBorder().applySettings(home.createSettings());
        BorderChangeListener border = new BorderChangeListener.DelegateBorderChangeListener(level.getWorldBorder());
        home.addListener(border);
        server.forgeGetWorldMap().put(key, level);
        server.markWorldsDirty();
        open.get().put(id, new Open(level, border));
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
        level.setSpawnSettings(server.isSpawningMonsters(), server.isSpawningAnimals());
        ForcedChunksSavedData forced = level.getDataStorage().get(ForcedChunksSavedData.factory(), "chunks");
        if (forced != null) {
            for (long c : forced.getChunks().toLongArray()) level.getChunkSource().updateChunkForced(new ChunkPos(c), true);
            ForcedChunkManager.reinstatePersistentChunks(level, forced);
        }
        tellClients(server, key, true);
        LOG.info("Opened planet {}", id.dimension());
        return level;
    }

    /**
     * Whether another planet may be opened for a landing. A planet that is open already always may be landed on, and
     * logging in or coming back to life on one never asks. When there is no room, planets standing empty are told to
     * close at once, so the next try may find some.
     */
    public static boolean hasRoom(MinecraftServer server, PlanetId id) {
        if (isOpen(id)) return true;
        int most = most(server);
        if (open.get().size() < most) return true;
        int busy = 0;
        for (Open o : open.get().values()) {
            if (inUse(server, o)) busy++;
            else if (o.closing == null) o.empty = GRACE;
        }
        // Those winding down are gone within a second or two, but they hold their memory until then.
        return busy < most && open.get().size() < most + SPARE;
    }

    /** How many planets may be open at once here, by the server's setting and its memory. */
    public static int most(MinecraftServer server) {
        return PlanetRoom.most(PrimordiaConfig.get(PrimordiaConfig.OPEN_PLANETS), Runtime.getRuntime().maxMemory() >> 20, server.getPlayerList().getViewDistance());
    }

    /** How many planets may be winding down on top of the most that may be open. */
    private static final int SPARE = 1;

    // ---- closing ----------------------------------------------------------------------------------------------

    /** Why a planet can't be pruned or dropped now, or that it is under way. */
    public enum Answer { STARTED, UNKNOWN, OCCUPIED, CLAIMED, BUSY }

    /** Saves and closes a planet over the next ticks, if nobody is on it. */
    public static Answer unload(MinecraftServer server, PlanetId id) {
        return close(server, id, Then.KEEP);
    }

    /**
     * Closes a planet nobody is on, then throws away the chunks nobody has changed ({@link PlanetChanges}), unless they
     * are claimed or hold something other than wild creatures. If nothing is left its folder goes too. The recipe stays, so the planet can be visited again.
     */
    public static Answer prune(MinecraftServer server, PlanetId id) {
        return close(server, id, Then.PRUNE);
    }

    /** Sends everyone on a planet home, forgets it and deletes its folder. Refused while anyone has claimed land there. */
    public static Answer drop(MinecraftServer server, PlanetId id) {
        if (!claimed(server, id).isEmpty()) return Answer.CLAIMED;
        return close(server, id, Then.DROP);
    }

    /** What the last prune of a planet did, once it has finished: chunks kept, chunks removed. */
    public static Optional<int[]> lastPrune(PlanetId id) {
        return Optional.ofNullable(pruned.get().get(id)).map(p -> new int[]{p.kept(), p.removed()});
    }

    private static Answer close(MinecraftServer server, PlanetId id, Then then) {
        if (RuntimePlanetData.KIND.get(server).find(id).isEmpty()) return Answer.UNKNOWN;
        if (isFiling(id)) return Answer.BUSY;
        Open here = open.get().get(id);
        if (here == null) {
            file(server, id, then);
            return Answer.STARTED;
        }
        if (here.closing == Then.DROP) return Answer.BUSY;
        if (then != Then.DROP && !here.level.players().isEmpty()) return Answer.OCCUPIED;
        pruned.get().remove(id);
        here.closing = then;
        here.closingFor = 0;
        return Answer.STARTED;
    }

    private static void tick(MinecraftServer server) {
        filing.get().entrySet().removeIf(e -> {
            if (!e.getValue().isDone()) return false;
            filed(e.getKey(), e.getValue());
            return true;
        });
        for (Map.Entry<PlanetId, Open> e : List.copyOf(open.get().entrySet())) {
            Open here = e.getValue();
            if (here.closing == Then.DROP) {
                for (ServerPlayer p : List.copyOf(here.level.players())) {
                    p.stopRiding();
                    // A bed on the planet goes with it, and must not be the home they are sent to.
                    if (p.getRespawnDimension() == here.level.dimension()) p.setRespawnPosition(Level.OVERWORLD, null, 0, false, false);
                    Planets.sendHome(p);
                }
            } else if (inUse(server, here)) {
                here.empty = 0;
                here.closing = null;
                continue;
            } else if (here.closing == null) {
                if (++here.empty < GRACE) continue;
                here.closing = pruneDue(server, e.getKey()) ? Then.PRUNE : Then.KEEP;
                here.closingFor = 0;
            }
            // Let go of every chunk and give the level's own ticks time to finish and save them. Closing with chunks
            // still on their way would leave their work running against a closed level.
            here.level.getChunkSource().removeTicketsOnClosing();
            if (here.level.players().isEmpty() && !here.level.busy()) shut(server, e.getKey(), here);
            else if (++here.closingFor == SLOW) LOG.warn("Planet {} is slow to close", e.getKey().dimension());
        }
    }

    /** Whether a planet closing by itself should be pruned too: once a game day. */
    private static boolean pruneDue(MinecraftServer server, PlanetId id) {
        Long last = prunedOn.get().get(id);
        return last == null || last != WorldClock.day(server);
    }

    /** Whether a planet has to stay open: someone is on it or inside a ship there, or is about to come back to life there. A planet with force-loaded chunks stays too, unless it was told to close. */
    private static boolean inUse(MinecraftServer server, Open here) {
        if (!here.level.players().isEmpty() || dev.primordia.neoforge.voyage.Interiors.shipIn(here.level)) return true;
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.isDeadOrDying() && p.getRespawnDimension() == here.level.dimension()) return true;
        return here.closing == null && !here.level.getForcedChunks().isEmpty();
    }

    /** Saves and closes a level that has no players and no chunks left, as the server does when it stops. */
    private static void shut(MinecraftServer server, PlanetId id, Open here) {
        ResourceKey<Level> key = here.level.dimension();
        here.level.noSave = false;
        here.level.save(null, true, false);
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(here.level));
        open.get().remove(id);
        server.forgeGetWorldMap().remove(key, here.level);
        server.markWorldsDirty();
        server.overworld().getWorldBorder().removeListener(here.border);
        try {
            here.level.close();
        } catch (IOException e) {
            LOG.error("Primordia could not close planet {} cleanly", id.dimension(), e);
        }
        tellClients(server, key, false);
        LOG.info("Closed planet {}", id.dimension());
        file(server, id, here.closing == null ? Then.KEEP : here.closing);
    }

    // ---- files ------------------------------------------------------------------------------------------------

    /** The file work after a planet is closed, off the server thread. Opening the planet waits for it. */
    private static void file(MinecraftServer server, PlanetId id, Then then) {
        if (then == Then.KEEP) return;
        Path folder = DimensionType.getStorageFolder(key(id), server.getWorldPath(LevelResource.ROOT));
        if (then == Then.DROP) {
            RuntimePlanetData.KIND.get(server).remove(id);
            Seas.forget(server, id.dimension());
            dev.primordia.neoforge.voyage.Adventures.forget(server, id.dimension());
        }
        Set<Long> claimed = claimed(server, id);
        RegionStorageInfo info = new RegionStorageInfo(server.storageSource.getLevelId(), key(id), "chunk");
        if (then == Then.PRUNE) prunedOn.get().put(id, WorldClock.day(server));
        else prunedOn.get().remove(id);
        Set<PlanetId> back = wanted.get(); // asked here: the work runs where there is no server to ask
        back.remove(id);
        filing.get().put(id, CompletableFuture.supplyAsync(() -> {
            try {
                if (then == Then.PRUNE) return PlanetFiles.prune(info, folder, claimed, () -> back.contains(id));
                PlanetFiles.delete(folder);
                return new PlanetFiles.Pruned(0, 0, true);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, Util.ioPool()));
    }

    private static void finishFiling(PlanetId id) {
        wanted.get().add(id);
        CompletableFuture<PlanetFiles.Pruned> work = filing.get().remove(id);
        if (work != null) filed(id, work);
    }

    private static void filed(PlanetId id, CompletableFuture<PlanetFiles.Pruned> work) {
        try {
            PlanetFiles.Pruned did = work.join();
            pruned.get().put(id, did);
            LOG.info("Planet {}: {} chunks kept, {} removed{}", id.dimension(), did.kept(), did.removed(), did.gone() ? ", folder gone" : "");
        } catch (RuntimeException e) {
            LOG.error("Primordia could not tidy the files of planet {}", id.dimension(), e);
        }
    }

    // ---- planets saved before they had a character -------------------------------------------------------------

    /** Gives a kept planet what it lacks from what its star deals today; empty to leave it as it is for now. Set by the voyage code. */
    public interface Upgrade {
        Optional<PlanetRecipe> of(MinecraftServer server, PlanetRecipe saved);

        Upgrade NONE = (server, saved) -> Optional.empty();
    }

    private static volatile Upgrade upgrade = Upgrade.NONE;

    public static void upgradeWith(Upgrade u) {
        upgrade = u;
    }

    /**
     * A kept planet's recipe as it opens. One saved before planets had a character is given one, once, on the server
     * thread, while its files are closed; it is saved at once, so every later opening reads it as it is.
     */
    private static PlanetRecipe upgraded(MinecraftServer server, PlanetRecipe saved) {
        if (saved.dealt().isPresent()) return saved;
        Optional<PlanetRecipe> up;
        try {
            up = upgrade.of(server, saved);
        } catch (RuntimeException e) {
            LOG.error("Primordia could not give planet {} a character; it opens as it was", saved.id().dimension(), e);
            return saved;
        }
        if (up.isEmpty()) return saved;
        RuntimePlanetData.KIND.get(server).replace(up.get());
        LOG.info("Planet {} was given a character: {}", saved.id().dimension(), up.get().character().tech().id());
        return up.get();
    }

    /** The chunks of a closed planet, among these, that people have changed ({@link PlanetChanges}). Read from its files: call it only while the planet is closed. */
    public static Set<ChunkPos> changedWhileClosed(MinecraftServer server, PlanetId id, java.util.Collection<ChunkPos> chunks) {
        if (isOpen(id)) throw new IllegalStateException(id.dimension() + " is open");
        Path folder = DimensionType.getStorageFolder(key(id), server.getWorldPath(LevelResource.ROOT));
        RegionStorageInfo info = new RegionStorageInfo(server.storageSource.getLevelId(), key(id), "chunk");
        try {
            return PlanetFiles.changed(info, folder, chunks);
        } catch (IOException e) {
            LOG.warn("Primordia could not read the chunks of planet {}; it counts them all as changed", id.dimension(), e);
            return Set.copyOf(chunks);
        }
    }

    /** The claimed chunks of a planet, packed as {@link ChunkPos#toLong}. */
    public static Set<Long> claimed(MinecraftServer server, PlanetId id) {
        var here = Claims.map(server).snapshot().get(id.dimension());
        return here == null ? Set.of() : Set.copyOf(here.keySet());
    }

    /** Tells a player who has just come to one of these planets what colours its air and water are. */
    private static void showAir(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer p && p.level() instanceof PlanetLevel planet)
            Net.send(p, PlanetAir.of(planet.registryAccess(), planet.recipe()));
    }

    // ---- players ----------------------------------------------------------------------------------------------

    /**
     * A player's file has been read and they are about to be put in the dimension it names. If that is one of these
     * planets it is opened now, or the game would put them in the overworld at the planet's coordinates.
     */
    private static void loggingIn(ServerPlayer p, File players) {
        String dim = savedDimension(p, players);
        Optional<PlanetId> id = PlanetId.ofDimension(dim);
        if (id.isPresent() && open(p.server, id.get()) == null) stranded.get().add(p.getUUID());
    }

    /** The dimension a player's file says they are in, as the game is about to read it. Empty for a new player. */
    public static String savedDimension(ServerPlayer p, File players) {
        CompoundTag own = p.server.getWorldData().getLoadedPlayerTag();
        if (own != null && p.server.isSingleplayerOwner(p.getGameProfile())) return own.getString("Dimension");
        for (String end : List.of(".dat", ".dat_old")) {
            File f = new File(players, p.getStringUUID() + end);
            if (!f.isFile()) continue;
            try {
                return NbtIo.readCompressed(f.toPath(), NbtAccounter.unlimitedHeap()).getString("Dimension");
            } catch (IOException | RuntimeException e) {
                LOG.warn("Primordia could not read {}", f, e);
            }
        }
        return "";
    }

    /** Clients with the mod learn which planets are open, so {@code /execute in} offers them. Nothing else on a client needs it. */
    private static void tellClients(MinecraftServer server, ResourceKey<Level> key, boolean there) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Net.send(p, new PlanetListed(key.location(), there));
    }
}
