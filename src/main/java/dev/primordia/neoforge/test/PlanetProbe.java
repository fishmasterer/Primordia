package dev.primordia.neoforge.test;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Development only: what a game test can't show about planets made while the server runs (docs/runtime-planets.md).
 * {@code ./gradlew runGameTestServer -PplanetProbe} measures the memory a planet takes and whether closing one gives
 * it back and how much of a visited planet a prune keeps, builds something on another and stops the server with that planet open. Run it a second time and it checks
 * that the planet came through the restart, then drops it. Game tests may start meanwhile; their results don't count.
 * {@code -PplanetProbe=crowd} instead puts players on more and more living planets, one each, and measures the server's
 * ticks and memory ({@link #crowd}).
 */
public final class PlanetProbe {
    private PlanetProbe() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String PROPERTY = "primordia.planetProbe";
    private static final PlanetRecipe KEPT = TestPlanets.moon(new PlanetId("probe", 0), 77);
    private static final BlockPos MARK = new BlockPos(5, 250, 5);
    private static final int PLANETS = 4, RADIUS = 10, FLIGHT = 20;

    public static void registerIfAsked() {
        if (System.getProperty(PROPERTY) == null) return;
        // No test runs beside a crowd: one that never ends stands in for them all, or the server would stop.
        if (System.getProperty(PROPERTY).equals("crowd")) NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.AddReloadListenerEvent e) -> {
            var tests = net.minecraft.gametest.framework.GameTestRegistry.getAllTestFunctions();
            String floor = tests.iterator().next().structureName();
            tests.clear();
            tests.add(new net.minecraft.gametest.framework.TestFunction("crowd", "crowd", floor, Integer.MAX_VALUE, 0, true, helper -> {}));
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            if (System.getProperty(PROPERTY).equals("crowd")) crowd(e.getServer());
            else if (RuntimePlanets.recipe(e.getServer(), KEPT.id().dimension()).isPresent()) afterRestart(e.getServer());
            else measure(e.getServer());
        });
    }

    private static double usedMb() {
        for (int i = 0; i < 4; i++) System.gc();
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / 1048576.0;
    }

    private static long print(ServerLevel level, int cx, int cz) {
        LevelChunk chunk = level.getChunk(cx, cz);
        long h = 17;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++)
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h = h * 31 + chunk.getBlockState(pos.set(cx * 16 + x, y, cz * 16 + z)).toString().hashCode();
        return h;
    }

    private static void measure(MinecraftServer server) {
        double before = usedMb();
        List<WeakReference<ServerLevel>> levels = new ArrayList<>();
        for (int i = 0; i < PLANETS; i++) levels.add(new WeakReference<>(RuntimePlanets.make(server, TestPlanets.moon(new PlanetId("probe-memory", i), 100 + i))));
        double empty = usedMb();
        long start = System.nanoTime();
        int chunks = 0;
        for (var l : levels) for (int x = -RADIUS; x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++) {
            l.get().getChunk(x, z);
            chunks++;
        }
        double seconds = (System.nanoTime() - start) / 1e9;
        double full = usedMb();
        LOG.info("PlanetProbe: {} MB before; an open planet takes {} MB; with {} chunks round the landing {} MB; {} ms a chunk to make", round(before),
                round((empty - before) / PLANETS), chunks / PLANETS, round((full - before) / PLANETS), round(seconds * 1000 / chunks));
        for (int i = 0; i < PLANETS; i++) RuntimePlanets.drop(server, new PlanetId("probe-memory", i));
        int[] wait = {0};
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (wait[0] < 0) return;
            wait[0]++;
            for (int i = 0; i < PLANETS; i++) {
                PlanetId id = new PlanetId("probe-memory", i);
                if (RuntimePlanets.isOpen(id) || RuntimePlanets.isFiling(id)) return;
            }
            int took = wait[0];
            wait[0] = -1;
            double after = usedMb();
            LOG.info("PlanetProbe: closed after {} ticks; {} MB now against {} MB before; {} of {} levels still in memory", took, round(after), round(before),
                    levels.stream().filter(l -> l.get() != null).count(), PLANETS);
            visit(server, 0, () -> visit(server, FLIGHT, () -> leaveOne(server)));
        });
    }

    private static final int[] CROWDS = {1, 6, 16};
    private static final int[] VIEWS = {10, 6};
    /** Ticks to let a crowd settle, then to measure. */
    private static final int SETTLE = 400, MEASURE = 400;

    /**
     * 1, 6 and 16 living planets of the galaxy, a player on each, at view distance 10 and then 6: how long a tick takes,
     * and the memory in use. Every tick is timed from its start to its end, however fast they follow each other.
     */
    private static void crowd(MinecraftServer server) {
        List<PlanetRecipe> living = new ArrayList<>();
        for (var s : dev.primordia.neoforge.voyage.Galaxies.galaxy(server).stars()) {
            if (living.size() >= CROWDS[CROWDS.length - 1]) break;
            for (PlanetRecipe r : dev.primordia.neoforge.voyage.Landings.prepare(server, s.address()).join())
                if (!r.planet().life().isNone() && living.size() < CROWDS[CROWDS.length - 1]) living.add(r);
        }
        double before = usedMb();
        List<ServerPlayer> players = new ArrayList<>();
        List<ServerLevel> levels = new ArrayList<>();
        int[] step = {0}, ticks = {0};
        long[] began = {0};
        List<Double> took = new ArrayList<>();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e) -> began[0] = System.nanoTime());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (step[0] < 0) return;
            double ms = (System.nanoTime() - began[0]) / 1e6;
            int view = VIEWS[step[0] / CROWDS.length], want = CROWDS[step[0] % CROWDS.length];
            if (ticks[0] == 0) {
                server.getPlayerList().setViewDistance(view);
                server.getPlayerList().setSimulationDistance(view);
                while (players.size() > want) server.getPlayerList().remove(players.remove(players.size() - 1));
                while (players.size() < want) {
                    PlanetRecipe r = living.get(players.size());
                    ServerLevel level = RuntimePlanets.make(server, r);
                    if (levels.size() <= players.size()) levels.add(level);
                    else levels.set(players.size(), level);
                    ServerPlayer p = join(server);
                    p.teleportTo(level, 8, level.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8) + 2, 8, 0, 0);
                    players.add(p);
                }
            }
            for (int i = 0; i < want; i++) {
                var at = players.get(i).chunkPosition();
                for (int x = -view; x <= view; x++) for (int z = -view; z <= view; z++)
                    if (ticks[0] <= 1 && levels.get(i).getChunkSource().getChunkNow(at.x + x, at.z + z) == null) {
                        ticks[0] = 1;
                        return;
                    }
            }
            if (++ticks[0] <= SETTLE) return;
            took.add(ms);
            if (took.size() < MEASURE) return;
            int mobs = 0, loaded = 0;
            for (int i = 0; i < want; i++) {
                loaded += levels.get(i).getChunkSource().getLoadedChunksCount();
                for (var x : levels.get(i).getAllEntities()) mobs++;
            }
            took.sort(null);
            LOG.info("PlanetProbe crowd: view {}, {} planets with a player each: tick {} ms mean, {} ms at 95%, {} ms most; {} MB more in use; {} chunks, {} entities", view, want,
                    round(took.stream().mapToDouble(x -> x).average().orElse(0)), round(took.get(took.size() * 95 / 100)), round(took.get(took.size() - 1)), round(usedMb() - before), loaded, mobs);
            took.clear();
            ticks[0] = 0;
            if (++step[0] == VIEWS.length * CROWDS.length) {
                step[0] = -1;
                server.halt(false);
            }
        });
    }

    private static ServerPlayer join(MinecraftServer server) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "probe-player"), false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        player.setNoGravity(true);
        return player;
    }

    /**
     * Lands a player on a new planet, flies them {@code flight} chunks east, waits a while, sends them away and prunes:
     * how much is kept of a planet where nobody touched anything? Then runs {@code next}.
     */
    private static void visit(MinecraftServer server, int flight, Runnable next) {
        server.getPlayerList().setViewDistance(RADIUS);
        server.getPlayerList().setSimulationDistance(RADIUS);
        PlanetId id = new PlanetId("probe-visit", flight);
        ServerLevel level = RuntimePlanets.make(server, TestPlanets.moon(id, 200 + flight));
        ServerPlayer player = join(server);
        int[] at = {-1}, stayed = {0}, stage = {0};
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (stage[0] == 0) {
                for (int x = -RADIUS; at[0] >= 0 && x <= RADIUS; x++) for (int z = -RADIUS; z <= RADIUS; z++)
                    if (level.getChunkSource().getChunkNow(at[0] + x, z) == null) return;
                if (at[0] < flight) {
                    at[0]++;
                    player.teleportTo(level, at[0] * 16 + 8, 200, 8, 0, 0);
                    level.getChunkSource().move(player);
                } else if (++stayed[0] >= 100) {
                    server.getPlayerList().remove(player);
                    RuntimePlanets.unload(server, id);
                    stage[0] = 1;
                }
            } else if (stage[0] == 1 && !RuntimePlanets.isOpen(id)) {
                RuntimePlanets.prune(server, id);
                stage[0] = 2;
            } else if (stage[0] == 2 && !RuntimePlanets.isFiling(id)) {
                stage[0] = 3;
                int[] did = RuntimePlanets.lastPrune(id).orElseThrow();
                LOG.info("PlanetProbe: a landing and a flight of {} blocks, nothing touched: prune kept {} chunks and removed {}", flight * 16, did[0], did[1]);
                RuntimePlanets.drop(server, id);
                next.run();
            }
        });
    }

    private static void leaveOne(MinecraftServer server) {
        ServerLevel kept = RuntimePlanets.make(server, KEPT);
        kept.setBlockAndUpdate(MARK, Blocks.GOLD_BLOCK.defaultBlockState());
        LOG.info("PlanetProbe: left {} open with a gold block; ground at {}, chunk 3,3 is {}. Run the probe again.", KEPT.id().dimension(),
                kept.getHeight(Heightmap.Types.WORLD_SURFACE, 40, 40), print(kept, 3, 3));
        server.halt(false);
    }

    private static void afterRestart(MinecraftServer server) {
        boolean closed = server.getLevel(RuntimePlanets.key(KEPT.id())) == null;
        ServerLevel kept = RuntimePlanets.open(server, KEPT.id());
        boolean same = RuntimePlanets.recipe(server, KEPT.id().dimension()).equals(java.util.Optional.of(KEPT));
        LOG.info("PlanetProbe after a restart: closed until asked for: {}; same recipe: {}; gold block still there: {}; chunk 3,3 is {}", closed, same,
                kept.getBlockState(MARK).is(Blocks.GOLD_BLOCK), print(kept, 3, 3));
        RuntimePlanets.drop(server, KEPT.id());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (!RuntimePlanets.isOpen(KEPT.id()) && !RuntimePlanets.isFiling(KEPT.id())) server.halt(false);
        });
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
