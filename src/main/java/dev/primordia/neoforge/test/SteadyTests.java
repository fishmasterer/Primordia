package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Makes a run of the game tests come out the same on a slow machine as on a fast one, and the same twice in a row.
 *
 * <p>The test server ticks as fast as it can while chunks load on other threads, so on a busy machine a test could use
 * up its ticks before the ground it had asked for was there: whatever stood on it never moved, or couldn't be found.
 * Here no tick starts until every forced chunk is loaded and ticking. In the overworld, where the arenas are, the
 * chunks round the forced ones come too, as an arena that lands by a chunk border reaches into the next chunk. A tick
 * waits for the file work on closed planets as well.
 *
 * <p>Where the arenas land, and every entity's random numbers, come from a fixed seed. {@code -PgameTestSeed=<n>} tries another.
 * To repeat what CI did, delete {@code run/world} first: a new world is what it starts from.
 */
@EventBusSubscriber(modid = Primordia.MODID)
public final class SteadyTests {
    private SteadyTests() {}

    private static final long SEED = Long.getLong("primordia.gameTestSeed", 20261222L);
    /** Holds the chunks round the forced ones; lapses by itself soon after the last test there. */
    private static final TicketType<ChunkPos> ROUND_ARENAS = TicketType.create("primordia_test_arenas", Comparator.comparingLong(ChunkPos::toLong), 40);
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** Chunks kept round each forced one: the furthest a test reaches past its arena is 36 blocks (Gloam ships). */
    private static final int ROUND = 3;
    private static final long GIVE_UP_SECONDS = 30;

    private static final Set<String> GIVEN_UP = new HashSet<>();
    private static boolean seeded;
    private static long joined;

    /** A tick this long is stuck, not slow. */
    private static final long STUCK_SECONDS = 120;
    private static volatile long ticked;

    /**
     * A test's own limit is counted in ticks, so it can't end a run whose server thread is stuck: that one sits silent
     * until CI kills it. This says what every thread was waiting for, once for each time it gets stuck.
     */
    private static void watch() {
        Thread watch = new Thread(() -> {
            long told = 0;
            while (true) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
                long last = ticked;
                if (last == told || System.nanoTime() - last < TimeUnit.SECONDS.toNanos(STUCK_SECONDS)) continue;
                told = last;
                LOG.error("Game tests: no tick for {} seconds. Every thread: {}", STUCK_SECONDS, threads());
            }
        }, "Game test watch");
        watch.setDaemon(true);
        watch.start();
    }

    /** What every thread is doing now. */
    static String threads() {
        StringBuilder out = new StringBuilder();
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            out.append("\n").append(thread.getName()).append(" (").append(thread.getState()).append(")");
            for (StackTraceElement at : stack) out.append("\n    at ").append(at);
        });
        return out.toString();
    }

    @SubscribeEvent
    static void beforeTick(ServerTickEvent.Pre e) {
        if (!(e.getServer() instanceof GameTestServer server)) return;
        ticked = System.nanoTime();
        if (!seeded) {
            watch();
            seeded = true;
            // In a world left from an earlier run the clock has moved on, so the arenas go elsewhere, not onto the old ones.
            long seed = SEED + server.overworld().getGameTime();
            for (ServerLevel level : server.getAllLevels()) level.random.setSeed(seed);
        }
        for (ServerLevel level : server.getAllLevels()) awaitForced(server, level);
        awaitFiling(server);
    }

    /** A closed planet's files are pruned or deleted on another thread: a test waiting for that could use up its ticks in a blink. */
    private static void awaitFiling(GameTestServer server) {
        if (!RuntimePlanets.forTestsFiling()) return;
        long start = System.nanoTime();
        server.managedBlock(() -> !RuntimePlanets.forTestsFiling() || System.nanoTime() - start > TimeUnit.SECONDS.toNanos(GIVE_UP_SECONDS));
        if (RuntimePlanets.forTestsFiling()) LOG.warn("Game tests: a closed planet's files are still being worked on after {} seconds", GIVE_UP_SECONDS);
    }

    @SubscribeEvent
    static void joins(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !(level.getServer() instanceof GameTestServer)) return;
        // The start button of each arena pops off as an item, which tests next door then counted or went to fetch.
        if (e.getEntity() instanceof ItemEntity i && i.getItem().is(Items.STONE_BUTTON)) e.setCanceled(true);
        e.getEntity().getRandom().setSeed(SEED * 31 + ++joined * 0x9E3779B97F4A7C15L);
    }

    private static void awaitForced(GameTestServer server, ServerLevel level) {
        // A planet's level runs or rests by who is there, so its forced chunks may rightly never tick.
        if (level instanceof PlanetLevel || level.getForcedChunks().isEmpty()) return;
        Set<ChunkPos> want = new HashSet<>();
        int round = level.dimension() == Level.OVERWORLD ? ROUND : 0;
        for (long l : level.getForcedChunks()) {
            ChunkPos c = new ChunkPos(l);
            // A ticket of distance 2 makes its own chunk tick entities; each one more, a ring of chunks round it.
            if (round > 0) level.getChunkSource().addRegionTicket(ROUND_ARENAS, c, 2 + round, c);
            ChunkPos.rangeClosed(c, round).forEach(want::add);
        }
        want.removeIf(c -> ready(level, c) || GIVEN_UP.contains(key(level, c)));
        if (want.isEmpty()) return;
        PersistentEntitySectionManager<?> entities = ObfuscationReflectionHelper.getPrivateValue(ServerLevel.class, level, "entityManager");
        long start = System.nanoTime();
        server.managedBlock(() -> {
            while (level.getChunkSource().pollTask()) {} // a server behind on its ticks leaves this for later
            entities.tick(); // takes in the entities read for the new chunks
            want.removeIf(c -> ready(level, c));
            return want.isEmpty() || System.nanoTime() - start > TimeUnit.SECONDS.toNanos(GIVE_UP_SECONDS);
        });
        for (ChunkPos c : want) {
            GIVEN_UP.add(key(level, c));
            LOG.warn("Game tests: chunk {} of {} did not load: forced {}, entities {}, ticking {}, {}", c, level.dimension().location(),
                    level.getForcedChunks().contains(c.toLong()), level.areEntitiesLoaded(c.toLong()), level.isPositionEntityTicking(c.getWorldPosition()), level.getChunkSource().getChunkDebugData(c));
        }
    }

    private static boolean ready(ServerLevel level, ChunkPos c) {
        return level.areEntitiesLoaded(c.toLong()) && level.isPositionEntityTicking(c.getWorldPosition());
    }

    private static String key(ServerLevel level, ChunkPos c) {
        return level.dimension().location() + " " + c;
    }
}
