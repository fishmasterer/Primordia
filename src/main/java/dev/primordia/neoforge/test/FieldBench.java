package dev.primordia.neoforge.test;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.crowd.FlowField;
import dev.primordia.core.crowd.WalkGrid;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/**
 * Development only: how big a field battle a server can carry (docs/field-bench.md). {@code ./gradlew runGameTestServer
 * -PfieldBench=<runs>} opens battle worlds, times making and loading their ground, then fights each run in turn and logs
 * what a tick took. Runs are separated by commas, each {@code land/side/players} with any of these after it:
 * {@code b2} (that many battles at once, each with its own players), {@code w2} (each battle in a world of its own),
 * {@code whole} (every creature thinks with its whole mind, as raiders do now), {@code profile} (also records a JFR file).
 * {@code land} is {@code meadow} or {@code forest}; {@code ground} as a run times the making of ground.
 *
 * <p>Ticks are kept 50 ms apart as on a real server, so the memory cleaner and the processor's caches behave as they
 * would there. The fallen are taken off and replaced from the back, so a battle stays at its size while it is timed.
 */
public final class FieldBench {
    private FieldBench() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String PROPERTY = "primordia.fieldBench";
    private static final TicketType<ChunkPos> FIELD = TicketType.create("primordia_field_bench", Comparator.comparingLong(ChunkPos::toLong));
    private static final long TICK_NANOS = 50_000_000;
    private static final int SETTLE = 300, MEASURE = 1200, VIEW = 10;
    /** Battlefields lie this far apart in one world. */
    private static final int APART = 1024;
    private static final int SQUAD = 8, MOST_FORMATIONS = 4, WAVE = 8, WAVE_TICKS = 40;
    private static final int LOOK_TICKS = 10, ORDER_TICKS = 40, SEE = 16, BLOW_TICKS = 25, SHOT_TICKS = 40, SHOT_RANGE = 14;
    private static final String FALLEN_TAG = "PrimordiaFieldBench";

    private static final AtomicLong fieldNanos = new AtomicLong(), fieldsMade = new AtomicLong();
    private static final Deque<BooleanSupplier> steps = new ArrayDeque<>();
    private static final List<ServerPlayer> players = new ArrayList<>();
    private static final List<EmbeddedChannel> channels = new ArrayList<>();
    private static final Map<String, Field> fields = new HashMap<>();
    private static List<Battle> battles = List.of();
    private static long began, packets;
    private static double lastTick;

    private record Run(String name, boolean forest, int side, int players, int battles, boolean worlds, boolean whole, boolean profile) {
        static Run of(String s) {
            String[] p = s.split("/");
            int b = 1;
            boolean w = false, whole = false, profile = false;
            for (int i = 3; i < p.length; i++) {
                if (p[i].startsWith("b")) b = Integer.parseInt(p[i].substring(1));
                else if (p[i].equals("w2")) w = true;
                else if (p[i].equals("whole")) whole = true;
                else if (p[i].equals("profile")) profile = true;
                else throw new IllegalArgumentException(s);
            }
            return new Run(s, p[0].equals("forest"), Integer.parseInt(p[1]), Integer.parseInt(p[2]), b, w, whole, profile);
        }
    }

    public static void registerIfAsked() {
        String asked = System.getProperty(PROPERTY);
        if (asked == null) return;
        // No test runs beside a battle: one that never ends stands in for them all, or the server would stop.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (AddReloadListenerEvent e) -> {
            var tests = GameTestRegistry.getAllTestFunctions();
            String floor = tests.iterator().next().structureName();
            tests.clear();
            tests.add(new TestFunction("field_bench", "field_bench", floor, Integer.MAX_VALUE, 0, true, helper -> {}));
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> plan(e.getServer(), asked));
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            if (e.getEntity().getPersistentData().getBoolean(FALLEN_TAG)) e.setCanceled(true); // the runner takes it off the field
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ServerTickEvent.Pre e) -> {
            for (EmbeddedChannel c : channels) {
                packets += c.outboundMessages().size();
                c.releaseOutbound();
            }
            // As a client does on getting its chunks: without it the server sends no more, and hides whatever stands on the rest.
            for (ServerPlayer p : players) p.connection.chunkSender.onChunkBatchReceivedByClient(64);
            // Between ticks a server finishes chunks other threads have made ready; so does this one.
            while (System.nanoTime() - began < TICK_NANOS) {
                boolean busy = false;
                for (ServerLevel l : e.getServer().getAllLevels()) busy |= l.getChunkSource().pollTask();
                if (!busy) LockSupport.parkNanos(200_000);
            }
            began = System.nanoTime();
        });
        // The runner's own work for a battle is counted with the tick it belongs to.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ServerTickEvent.Post e) -> {
            for (Battle b : battles) b.tick();
            lastTick = (System.nanoTime() - began) / 1e6;
            if (!steps.isEmpty() && steps.peek().getAsBoolean()) steps.poll();
        });
    }

    private static void plan(MinecraftServer server, String asked) {
        server.getPlayerList().setViewDistance(VIEW);
        server.getPlayerList().setSimulationDistance(VIEW);
        for (int i = 0; i < 40; i++) steps.add(() -> true);
        for (String s : asked.split(",")) {
            if (s.equals("ground")) ground(server);
            else fight(server, Run.of(s));
        }
        steps.add(() -> {
            LOG.info("FieldBench: done");
            server.halt(false);
            return true;
        });
    }

    // ---- the ground --------------------------------------------------------------------------------------------------

    /** Where the fights are the ground is a landing pad as wide as the field: level, and with no cave mouths to fall into. */
    private static PlanetRecipe recipe(String name, int index) {
        List<TerrainScript.Pad> pads = new ArrayList<>();
        if (name.startsWith("ground")) pads.add(new TerrainScript.Pad(20000, 20000, 16, 28, 40));
        else for (int i = 0; i < 3; i++) pads.add(new TerrainScript.Pad(i * APART, 0, 230, 40, 60));
        return new PlanetRecipe(new PlanetId("fieldbench2-" + name, index), "Bench " + name, 4000 + index, PlanetFamily.BARREN, 1, List.of(), -64, "minecraft:air",
                new PlanetRecipe.Palette("minecraft:stone", "minecraft:grass_block", "minecraft:dirt"), 0x78A7FF, 0xC0D8FF,
                new PlanetRecipe.Ground(76, 4, 2, 0), new TerrainScript(List.of(), pads));
    }

    private static List<ChunkPos> square(int middleX, int chunks) {
        List<ChunkPos> out = new ArrayList<>();
        int c = middleX >> 4, half = chunks / 2;
        for (int x = -half; x < chunks - half; x++) for (int z = -half; z < chunks - half; z++) out.add(new ChunkPos(c + x, z));
        return out;
    }

    private static boolean loaded(ServerLevel level, List<ChunkPos> chunks) {
        for (ChunkPos c : chunks) if (level.getChunkSource().getChunkNow(c.x, c.z) == null) return false;
        return true;
    }

    /** Asks for chunks, and on the next steps waits for them; {@code done} gets how long that took and the longest tick meanwhile. */
    private static BooleanSupplier await(java.util.function.Supplier<ServerLevel> at, List<ChunkPos> chunks, java.util.function.BiConsumer<Double, Double> done) {
        long[] start = {0};
        double[] worst = {0};
        return () -> {
            ServerLevel level = at.get();
            if (start[0] == 0) {
                start[0] = System.nanoTime();
                for (ChunkPos c : chunks) level.getChunkSource().addRegionTicket(FIELD, c, 2, c);
                return false;
            }
            worst[0] = Math.max(worst[0], lastTick);
            if (!loaded(level, chunks)) return false;
            done.accept((System.nanoTime() - start[0]) / 1e6, worst[0]);
            return true;
        };
    }

    private static void ground(MinecraftServer server) {
        int[] sizes = {12, 12, 16, 20, 32, 40}; // the first only warms the machine up
        ServerLevel[] level = {null};
        steps.add(() -> {
            long t = System.nanoTime();
            level[0] = RuntimePlanets.make(server, recipe("ground-" + System.currentTimeMillis(), 0));
            LOG.info("FieldBench ground: opening a new battle world took {} ms", round((System.nanoTime() - t) / 1e6));
            level[0].setChunkForced(-1000, 0, true); // or it would close after a while with nobody in it
            return true;
        });
        for (int i = 0; i < sizes.length; i++) {
            List<ChunkPos> want = square(i * 2048, sizes[i]);
            int blocks = sizes[i] * 16;
            steps.add(await(() -> level[0], want, (ms, worst) -> LOG.info("FieldBench ground: made {} by {} ({} chunks) in {} ms, {} ms a chunk, longest tick {} ms",
                    blocks, blocks, want.size(), round(ms), round(ms / want.size()), round(worst))));
            steps.add(() -> {
                double ms = trees(level[0], want);
                LOG.info("FieldBench ground: a full wood on {} by {} took {} ms, {} ms a chunk", blocks, blocks, round(ms), round(ms / want.size()));
                for (ChunkPos c : want) level[0].getChunkSource().removeRegionTicket(FIELD, c, 2, c);
                return true;
            });
            steps.add(() -> want.stream().allMatch(c -> level[0].getChunkSource().getChunkNow(c.x, c.z) == null));
            for (int w = 0; w < 100; w++) steps.add(() -> true);
            steps.add(() -> { // written out, so that it is read from the disk again
                level[0].save(null, true, false);
                return true;
            });
            for (int w = 0; w < 20; w++) steps.add(() -> true);
            steps.add(await(() -> level[0], want, (ms, worst) -> LOG.info("FieldBench ground: loaded {} by {} from disk in {} ms, {} ms a chunk, longest tick {} ms",
                    blocks, blocks, round(ms), round(ms / want.size()), round(worst))));
            steps.add(() -> {
                for (ChunkPos c : want) level[0].getChunkSource().removeRegionTicket(FIELD, c, 2, c);
                return true;
            });
        }
    }

    /** A wood as thick as the overworld's forest, about nine trees a chunk. Returns the milliseconds it took. */
    private static double trees(ServerLevel level, List<ChunkPos> chunks) {
        var oak = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(TreeFeatures.OAK).value();
        long t = System.nanoTime();
        RandomSource rng = RandomSource.create(7);
        for (ChunkPos c : chunks) for (int gx = 0; gx < 3; gx++) for (int gz = 0; gz < 3; gz++) {
            int x = c.getMinBlockX() + gx * 5 + rng.nextInt(5), z = c.getMinBlockZ() + gz * 5 + rng.nextInt(5);
            oak.place(level, level.getChunkSource().getGenerator(), rng, new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), z));
        }
        return (System.nanoTime() - t) / 1e6;
    }

    /** One prepared battlefield: 320 blocks a side, kept loaded, with its walkable ground read once. */
    private static final class Field {
        ServerLevel level;
        int middleX, middleY;
        final Map<Integer, WalkGrid> grids = new HashMap<>();

        WalkGrid grid(int half) {
            return grids.computeIfAbsent(half, h -> {
                long t = System.nanoTime();
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                WalkGrid g = new WalkGrid(h, (dx, dz) -> {
                    int x = middleX + dx, top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, dz);
                    return level.getBlockState(at.set(x, top - 1, dz)).is(BlockTags.LOGS) ? WalkGrid.BLOCKED : top - middleY;
                });
                LOG.info("FieldBench: reading the ground of {} by {} took {} ms", 2 * h, 2 * h, round((System.nanoTime() - t) / 1e6));
                return g;
            });
        }
    }

    private static String key(Run r, int battle) {
        return (r.forest() ? "forest-" : "meadow-") + (r.worlds() ? battle : 0) + "@" + (r.worlds() ? 0 : battle);
    }

    private static void prepare(MinecraftServer server, Run r, int battle) {
        String key = key(r, battle);
        if (fields.containsKey(key)) return;
        Field f = new Field();
        fields.put(key, f);
        f.middleX = r.worlds() ? 0 : battle * APART;
        steps.add(() -> {
            f.level = RuntimePlanets.make(server, recipe(r.forest() ? "forest" : "meadow", r.worlds() ? battle : 0));
            return true;
        });
        List<ChunkPos> want = square(f.middleX, 20);
        steps.add(await(() -> f.level, want, (ms, worst) -> {
            if (r.forest() && !f.level.getBlockState(new BlockPos(f.middleX, -63, 0)).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK)) {
                trees(f.level, want);
                f.level.setBlockAndUpdate(new BlockPos(f.middleX, -63, 0), net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState()); // planted once
            }
            f.middleY = f.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.middleX, 0);
        }));
    }

    // ---- a run -------------------------------------------------------------------------------------------------------

    private static void fight(MinecraftServer server, Run r) {
        for (int i = 0; i < r.battles(); i++) prepare(server, r, i);
        List<Battle> here = new ArrayList<>();
        double[] trip = new double[2];
        steps.add(() -> {
            long t = System.nanoTime();
            while (players.size() > r.players() * r.battles()) {
                server.getPlayerList().remove(players.removeLast());
                channels.removeLast();
            }
            while (players.size() < r.players() * r.battles()) join(server);
            for (int i = 0; i < players.size(); i++) {
                Field f = fields.get(key(r, i / r.players()));
                int x = f.middleX + (i % 2 == 0 ? -10 : 10), z = (i % r.players() / 2) * 16 - 8;
                players.get(i).teleportTo(f.level, x, f.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1, z, 0, 0);
            }
            trip[0] = (System.nanoTime() - t) / 1e6;
            return true;
        });
        // Everything the players see is there before anyone fights.
        steps.add(() -> {
            for (ServerPlayer p : players) for (int x = -VIEW; x <= VIEW; x++) for (int z = -VIEW; z <= VIEW; z++)
                if (p.serverLevel().getChunkSource().getChunkNow(p.chunkPosition().x + x, p.chunkPosition().z + z) == null
                        || p.connection.chunkSender.isPending(ChunkPos.asLong(p.chunkPosition().x + x, p.chunkPosition().z + z))) return false;
            return true;
        });
        for (int w = 0; w < 60; w++) steps.add(() -> true);
        steps.add(() -> {
            for (int i = 0; i < r.battles(); i++) here.add(new Battle(fields.get(key(r, i)), r));
            long t = System.nanoTime();
            for (Battle b : here) b.muster();
            trip[1] = (System.nanoTime() - t) / 1e6;
            battles = here;
            return true;
        });
        for (int w = 0; w < SETTLE; w++) steps.add(() -> true);
        jdk.jfr.Recording[] film = {null};
        long[] base = new long[4];
        steps.add(() -> {
            packets = 0;
            base[0] = here.stream().mapToLong(b -> b.fallen).sum();
            base[1] = here.stream().mapToLong(b -> b.searches).sum();
            base[2] = gcMillis();
            fieldNanos.set(0);
            fieldsMade.set(0);
            for (Battle b : here) b.fought = 0;
            if (r.profile()) {
                film[0] = new jdk.jfr.Recording();
                film[0].enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10));
                film[0].start();
            }
            return true;
        });
        List<Double> took = new ArrayList<>();
        double[] standing = {0};
        steps.add(() -> {
            took.add(lastTick);
            if (lastTick > 50) LOG.info("FieldBench: a tick of {} ms, {} ticks after the server's last autosave", round(lastTick), server.getTickCount() % 6000);
            for (Battle b : here) standing[0] += b.standing();
            if (took.size() < MEASURE) return false;
            took.sort(null);
            LOG.info("FieldBench run {}: mean {} ms, median {} ms, p95 {} ms, p99 {} ms, longest {} ms, over 50 ms: {} of {}; standing {} of {}, in reach of a foe {}%; fallen {}, own path searches {}, "
                            + "shared ways {} at {} ms each off the main thread, {} packets a second for each player, GC {} ms; muster {} ms, players' trip {} ms",
                    r.name(), round2(took.stream().mapToDouble(x -> x).average().orElse(0)), round2(at(took, 0.5)), round2(at(took, 0.95)), round2(at(took, 0.99)), round2(took.getLast()),
                    took.stream().filter(x -> x > 50).count(), took.size(), round(standing[0] / MEASURE), 2 * r.side() * r.battles(),
                    round(100.0 * here.stream().mapToLong(b -> b.fought).sum() / Math.max(1, standing[0])),
                    here.stream().mapToLong(b -> b.fallen).sum() - base[0], here.stream().mapToLong(b -> b.searches).sum() - base[1],
                    fieldsMade.get(), round2(fieldNanos.get() / 1e6 / Math.max(1, fieldsMade.get())), packets / Math.max(1, players.size()) * 20 / MEASURE, gcMillis() - base[2], round(trip[1]), round(trip[0]));
            if (film[0] != null) try {
                film[0].dump(java.nio.file.Path.of(System.getProperty(PROPERTY + ".to"), r.name().replace('/', '-') + ".jfr"));
                film[0].close();
            } catch (java.io.IOException e) {
                LOG.error("FieldBench: no recording", e);
            }
            battles = List.of();
            here.forEach(Battle::clear);
            return true;
        });
        for (int w = 0; w < 40; w++) steps.add(() -> true);
    }

    private static long gcMillis() {
        return java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().filter(b -> !b.getName().contains("Concurrent")).mapToLong(b -> b.getCollectionTime()).sum();
    }

    private static double at(List<Double> sorted, double share) {
        return sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(share * sorted.size()) - 1));
    }

    private static void join(MinecraftServer server) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "bench-" + players.size()), false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        player.setNoGravity(true);
        players.add(player);
    }

    // ---- a battle ----------------------------------------------------------------------------------------------------

    private static final class Formation {
        final int side;
        final boolean shooters;
        final List<Troop> troops = new ArrayList<>();
        Formation enemy;
        volatile FlowField way;
        double x, z;

        Formation(int side, boolean shooters) {
            this.side = side;
            this.shooters = shooters;
        }
    }

    private static final class Battle {
        final Field field;
        final Run run;
        final int half;
        final WalkGrid grid;
        final List<Formation> formations = new ArrayList<>();
        final Genome[] body = new Genome[2];
        final Owner[] owner = {Owner.settlement(UUID.randomUUID()), Owner.settlement(UUID.randomUUID())};
        long clock, fallen, searches, fought;

        Battle(Field field, Run run) {
            this.field = field;
            this.run = run;
            half = run.side() < 20 ? 96 : run.side() <= 40 ? 128 : 160;
            grid = field.grid(half);
            var plains = field.level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
            int each = Math.min(MOST_FORMATIONS, Math.ceilDiv(run.side(), SQUAD));
            for (int s = 0; s < 2; s++) {
                body[s] = WildSpawns.designFor(20261226L, "minecraft:plains", plains, s);
                // One formation in four shoots, once there are enough of them.
                for (int i = 0; i < each; i++) formations.add(new Formation(s, i == 3));
            }
        }

        /** Both lines, 30 blocks apart, so that they meet soon. */
        void muster() {
            for (int s = 0; s < 2; s++) for (int i = 0; i < run.side(); i++) enter(s, i, 15 + 2.0 * (i / 16));
        }

        void enter(int side, int n, double back) {
            List<Formation> own = formations.stream().filter(f -> f.side == side).toList();
            Formation f = own.stream().min(Comparator.comparingInt(o -> o.troops.size())).orElseThrow();
            int dx = (int) Math.round(side == 0 ? -back : back), dz = (n % 16 - 8) * 2;
            int[] at = grid.nearest(dx, dz, 6);
            if (at == null) return;
            CreatureEntity c = Primordia.CREATURE.get().create(field.level);
            c.setGenome(body[side]);
            c.moveTo(field.middleX + at[0] + 0.5, field.middleY + grid.height(at[0], at[1]), at[1] + 0.5, side == 0 ? -90 : 90, 0);
            c.setGroupOwner(owner[side]);
            c.setPersistenceRequired();
            c.getPersistentData().putBoolean(FALLEN_TAG, true);
            if (!field.level.addFreshEntity(c)) throw new IllegalStateException("FieldBench: a fighter was kept out of the world");
            if (run.whole()) c.addTag(dev.primordia.neoforge.nest.Raids.RAIDER_TAG); // after it is in: a raider nobody sent is turned away
            f.troops.add(new Troop(this, f, c));
        }

        int standing() {
            int n = 0;
            for (Formation f : formations) n += f.troops.size();
            return n;
        }

        void clear() {
            for (Formation f : formations) for (Troop t : f.troops) t.body.discard();
        }

        void tick() {
            clock++;
            for (Formation f : formations) f.troops.removeIf(t -> {
                if (t.body.isAlive() && t.body.getHealth() > 0 && !t.body.isDowned()) return false;
                t.body.discard();
                fallen++;
                return true;
            });
            if (clock % WAVE_TICKS == 0) for (int s = 0; s < 2; s++) {
                int side = s, there = formations.stream().filter(f -> f.side == side).mapToInt(f -> f.troops.size()).sum();
                for (int i = 0; i < Math.min(WAVE, run.side() - there); i++) enter(s, i + 4, 40);
            }
            if (clock == 900 && !formations.isEmpty()) state();
            for (int i = 0; i < formations.size(); i++) if ((clock + i * 5L) % ORDER_TICKS == 0 || clock == 1) order(formations.get(i));
            for (Formation f : formations) for (Troop t : f.troops) {
                if (run.whole() && (clock + t.body.getId()) % 20 == 0) t.raider();
                if (t.foe != null && t.body.distanceToSqr(t.foe) < 16) fought++;
            }
        }

        /** What everyone is doing, to see that a battle is one. */
        private void state() {
            StringBuilder out = new StringBuilder();
            for (Formation f : formations) {
                int foes = 0, near = 0, moving = 0;
                for (Troop t : f.troops) {
                    if (t.foe != null) foes++;
                    if (t.foe != null && t.body.isWithinMeleeAttackRange(t.foe)) near++;
                    if (t.body.getDeltaMovement().horizontalDistanceSqr() > 1e-4) moving++;
                }
                out.append(String.format(" | side %d%s at %.0f,%.0f: %d stand, %d have a foe, %d in reach, %d moving", f.side, f.shooters ? " shooters" : "",
                        f.x - field.middleX, f.z, f.troops.size(), foes, near, moving));
            }
            Troop any = formations.getFirst().troops.isEmpty() ? null : formations.getFirst().troops.getFirst();
            LOG.info("FieldBench state at {}{}{}", clock, out, any == null ? "" : String.format(" | body %.1f wide, %.0f health, %.2f speed, %.1f attack", any.body.getBbWidth(),
                    any.body.getMaxHealth(), any.body.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED), any.body.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)));
        }

        /** Picks the nearest enemy formation and has the one way to it worked out on another thread. */
        void order(Formation f) {
            for (Formation o : formations) {
                double x = 0, z = 0;
                for (Troop t : o.troops) { x += t.body.getX(); z += t.body.getZ(); }
                if (!o.troops.isEmpty()) { o.x = x / o.troops.size(); o.z = z / o.troops.size(); }
            }
            f.enemy = formations.stream().filter(o -> o.side != f.side && !o.troops.isEmpty())
                    .min(Comparator.comparingDouble(o -> (o.x - f.x) * (o.x - f.x) + (o.z - f.z) * (o.z - f.z))).orElse(null);
            if (f.enemy == null || run.whole()) return;
            int[] goal = grid.nearest((int) f.enemy.x - field.middleX, (int) f.enemy.z, 12);
            if (goal == null || f.way != null && Math.abs(f.way.x - goal[0]) + Math.abs(f.way.z - goal[1]) < 3) return;
            CompletableFuture.runAsync(() -> {
                long t = System.nanoTime();
                f.way = FlowField.to(grid, goal[0], goal[1]);
                fieldNanos.addAndGet(System.nanoTime() - t);
                fieldsMade.incrementAndGet();
            }, Util.backgroundExecutor());
        }
    }

    /** One fighter, and the battle mind it thinks with. */
    private static final class Troop {
        final Battle battle;
        final Formation formation;
        final CreatureEntity body;
        LivingEntity foe;
        int ready;

        Troop(Battle battle, Formation formation, CreatureEntity body) {
            this.battle = battle;
            this.formation = formation;
            this.body = body;
            if (battle.run.whole()) return;
            body.joinCrowd(); // a crowd's light shoving, and none of a creature's own goals
            body.goals().removeAllGoals(g -> true);
            body.goals().addGoal(1, new FloatGoal(body));
            body.goals().addGoal(2, new Fight());
            body.goals().addGoal(9, new RandomLookAroundGoal(body));
        }

        /** The nearest foe of the formation it was sent against, or failing that of anyone close by. */
        LivingEntity nearest(double reach) {
            LivingEntity best = null;
            double least = reach * reach;
            if (formation.enemy != null) for (Troop t : formation.enemy.troops) {
                double d = t.body.distanceToSqr(body);
                if (d < least && t.body.isAlive()) { least = d; best = t.body; }
            }
            if (best != null) return best;
            for (Formation f : battle.formations) if (f.side != formation.side) for (Troop t : f.troops) {
                double d = t.body.distanceToSqr(body);
                if (d < least && t.body.isAlive()) { least = d; best = t.body; }
            }
            return best;
        }

        /** With its whole mind it is run as a town's raiders are: given a target, and its own goals do the rest. */
        void raider() {
            foe = nearest(64);
            if (body.getTarget() != foe) body.setTarget(foe);
        }

        final class Fight extends Goal {
            Fight() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

            @Override
            public boolean canUse() { return true; }

            @Override
            public boolean requiresUpdateEveryTick() { return true; }

            @Override
            public void tick() {
                if (ready > 0) ready--;
                boolean look = (body.tickCount + body.getId()) % LOOK_TICKS == 0;
                if (look || foe != null && !foe.isAlive()) {
                    LivingEntity before = foe;
                    foe = nearest(SEE);
                    if (body.getTarget() != foe) body.setTarget(foe);
                    if (before == null && foe != null) body.getNavigation().stop(); // the march ends where the fight begins
                }
                if (foe == null) {
                    if (look) march();
                    return;
                }
                body.getLookControl().setLookAt(foe, 30, 30);
                if (formation.shooters) shoot(look);
                else close(look);
            }

            private void close(boolean look) {
                if (body.isWithinMeleeAttackRange(foe)) {
                    body.getNavigation().stop();
                    if (ready > 0) return;
                    ready = BLOW_TICKS + body.getRandom().nextInt(6);
                    body.swing(InteractionHand.MAIN_HAND);
                    body.doHurtTarget(foe);
                } else approach(look);
            }

            /** Straight at the foe, and round whatever stands in the way by a search of its own. */
            private void approach(boolean look) {
                if (!body.getNavigation().isDone()) {
                    if (look && body.distanceToSqr(foe) < 9) body.getNavigation().stop();
                    return;
                }
                if (body.horizontalCollision && look) {
                    battle.searches++;
                    if (body.getNavigation().moveTo(foe, 1.2)) return;
                }
                body.getMoveControl().setWantedPosition(foe.getX(), foe.getY(), foe.getZ(), 1.2);
            }

            private void shoot(boolean look) {
                if (body.distanceToSqr(foe) > SHOT_RANGE * SHOT_RANGE) {
                    approach(look);
                    return;
                }
                body.getNavigation().stop();
                if (ready > 0) return;
                ready = SHOT_TICKS + body.getRandom().nextInt(10);
                ServerLevel level = battle.field.level;
                Vec3 from = body.getEyePosition(), to = foe.getEyePosition();
                if (level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body)).getType() != HitResult.Type.MISS) return;
                body.swing(InteractionHand.MAIN_HAND);
                for (int i = 1; i <= 6; i++) {
                    Vec3 p = from.lerp(to, i / 6.0);
                    level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0, 0, 0, 0);
                }
                foe.hurt(body.damageSources().mobAttack(body), 3);
            }

            /** Along the formation's shared way, the next dozen steps of it. */
            private void march() {
                FlowField way = formation.way;
                if (way == null || !body.getNavigation().isDone() && (body.tickCount + body.getId()) % (2 * LOOK_TICKS) != 0) return;
                int[] from = battle.grid.nearest(body.getBlockX() - battle.field.middleX, body.getBlockZ(), 3);
                if (from == null) return;
                List<int[]> cells = way.path(from[0], from[1]);
                if (cells.isEmpty()) return;
                int back = Math.max(0, (int) (body.getBbWidth() + 1) / 2 - ((int) (body.getBbWidth() + 1) % 2 == 0 ? 1 : 0));
                List<Node> nodes = new ArrayList<>();
                BlockPos last = body.blockPosition();
                for (int[] c : cells.subList(0, Math.min(12, cells.size()))) {
                    last = new BlockPos(battle.field.middleX + c[0], battle.field.middleY + battle.grid.height(c[0], c[1]), c[1]);
                    Node n = new Node(last.getX() - back, last.getY(), last.getZ() - back);
                    n.type = PathType.WALKABLE;
                    nodes.add(n);
                }
                body.getNavigation().moveTo(new Path(nodes, last, true), 1.15);
            }
        }
    }

    private static double round(double v) { return Math.round(v * 10) / 10.0; }

    private static double round2(double v) { return Math.round(v * 100) / 100.0; }
}
