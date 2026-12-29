package dev.primordia.neoforge.test;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.rival.BigCities;
import dev.primordia.neoforge.civ.rival.RealmBench;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.WildSpawns;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Development only: everything big at once, in one world of natural land (docs/war-bench.md). {@code ./gradlew runServer -PwarBench=1}
 * on a new world adds one thing after another, with stand-in players at each, and logs what a tick took: wild land, a city with its people
 * out, a map of 8 empires at war, field battles, and a siege; then all of it, a save in the middle of it, and a new day.
 */
public final class WarBench {
    private WarBench() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final String PROPERTY = "primordia.warBench";
    private static final int VIEW = 10, MINUTE = 1200, LONG = 60;

    private static final Deque<BooleanSupplier> steps = new ArrayDeque<>();
    private static final List<ServerPlayer> players = new ArrayList<>();
    private static final List<EmbeddedChannel> channels = new ArrayList<>();
    private static MinecraftServer server;
    private static long began, sent, sweptBefore;
    private static double lastTick;
    private static Looks looks;
    private static RivalCity crowd, target;
    private static boolean rides;
    private static Town town;

    public static void registerIfAsked() {
        if (System.getProperty(PROPERTY) == null) return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            server = e.getServer();
            looks = new Looks(Thread.currentThread());
            looks.start();
            plan();
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ServerTickEvent.Pre e) -> {
            for (int i = 0; i < channels.size(); i++) {
                EmbeddedChannel c = channels.get(i);
                sent += c.outboundMessages().size();
                for (Object o : c.outboundMessages()) if (o instanceof ClientboundKeepAlivePacket k) players.get(i).connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
                c.releaseOutbound();
                // As a client does on getting its chunks: without it the server sends no more.
                players.get(i).connection.chunkSender.onChunkBatchReceivedByClient(64);
            }
            // What a client's own movements tell the server: where it is, so that the land round it is loaded and seen.
            if (rides) {
                ServerPlayer p = players.get(4);
                p.setNoGravity(true);
                p.getAbilities().flying = true;
                p.moveTo(p.getX() + 0.4, 120, p.getZ()); // a fast mount, on its way over land nobody has seen
            }
            for (ServerPlayer p : players) p.serverLevel().getChunkSource().move(p);
            sweptBefore = gcMillis();
            looks.clear();
            began = System.nanoTime();
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ServerTickEvent.Post e) -> {
            lastTick = (System.nanoTime() - began) / 1e6;
            if (!steps.isEmpty()) try {
                if (steps.peek().getAsBoolean()) steps.poll();
            } catch (RuntimeException x) {
                LOG.error("WarBench: a step failed", x);
                steps.poll();
            }
        });
    }

    // ---- the plan ----------------------------------------------------------------------------------------------------

    private static void plan() {
        then(() -> {
            server.getPlayerList().setViewDistance(VIEW);
            server.overworld().setDayTime(1000);
            server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false, server);
            for (int i = 0; i < 5; i++) join();
            // Each in a place of their own, far from the others and from the empires.
            for (int i = 0; i < 5; i++) stand(players.get(i), -9000 + i * 600, -14000);
        });
        rest(600);
        measure("five players on wild land, far apart", MINUTE, false);
        then(() -> rides = true);
        rest(100);
        measure("and one of them rides", MINUTE, false);
        then(WarBench::cities);
        then(WarBench::empires);
        rest(100);
        then(WarBench::lords);
        rest(200);
        measure("and 8 empires at war on 53 cities and 67 castles, 6 lords beside a player", MINUTE, true);
        then(() -> above(players.get(0), crowd));
        rest(900);
        measure("and one of them in a city, its people out", MINUTE, true);
        battle(2, 300);
        rest(400);
        measure("and a battle of 300 a side", MINUTE, true);
        then(WarBench::siege);
        rest(500);
        then(() -> LOG.info("WarBench siege: {} of theirs stand, {} wait, {} of ours are in", Sieges.forTestsDefenders(server.overworld(), target.id()).size(), Storm.forTestsReserve(target.id()), Sieges.forTestsStormers(target.id()).size()));
        measure("and a siege", MINUTE / 2, true);
        battle(3, 300);
        rest(400);
        measure("all of it, with a second battle", MINUTE, true);
        for (int i = 0; i < 3; i++) {
            int n = i;
            then(() -> save(n));
            rest(200);
        }
        then(() -> RealmBench.forBenchSaving(server));
        rest(60);
        then(() -> server.overworld().setDayTime(Math.floorDiv(server.overworld().getDayTime(), 24000L) * 24000L + 23900));
        measure("over a dawn", 600, false);
        then(() -> {
            LOG.info("WarBench: done");
            server.halt(false);
        });
    }

    private static void then(Runnable r) {
        steps.add(() -> {
            long t = System.nanoTime();
            r.run();
            long ms = (System.nanoTime() - t) / 1_000_000;
            if (ms > 20) LOG.info("WarBench: a step of the set-up took {} ms", ms);
            return true;
        });
    }

    private static void rest(int ticks) {
        for (int i = 0; i < ticks; i++) steps.add(() -> true);
    }

    private static void measure(String what, int ticks, boolean film) {
        List<Double> took = new ArrayList<>();
        long[] base = new long[4];
        jdk.jfr.Recording[] rec = {null};
        steps.add(() -> {
            base[0] = sent;
            base[1] = gcMillis();
            base[2] = bytes();
            looks.all.clear();
            looks.slow = 0;
            if (film) {
                rec[0] = new jdk.jfr.Recording();
                rec[0].enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10));
                rec[0].enable("jdk.ObjectAllocationSample");
                rec[0].start();
            }
            return true;
        });
        steps.add(() -> {
            took.add(lastTick);
            if (lastTick > LONG) {
                LOG.info("WarBench: a tick of {} ms, {} of them clearing memory, {} after a save; {}", round(lastTick), gcMillis() - sweptBefore, server.getTickCount() % 6000, looks.top(45));
            }
            if (took.size() < ticks) return false;
            List<Double> s = new ArrayList<>(took);
            s.sort(null);
            LOG.info("WarBench run \"{}\": mean {} ms, median {}, p95 {}, p99 {}, longest {}, over 50: {} of {}; clearing memory {} ms in all, {} MB new a second; {} packets a second in all; {}", what,
                    round(s.stream().mapToDouble(x -> x).average().orElse(0)), round(at(s, 0.5)), round(at(s, 0.95)), round(at(s, 0.99)), round(s.getLast()), s.stream().filter(x -> x > 50).count(), s.size(),
                    gcMillis() - base[1], (bytes() - base[2]) / 1_048_576 * 20 / ticks, (sent - base[0]) * 20 / ticks, creatures());
            if (rec[0] != null) try {
                rec[0].dump(java.nio.file.Path.of(System.getProperty(PROPERTY + ".to"), "war-" + what.replaceAll("[^a-z0-9]+", "-") + ".jfr"));
                rec[0].close();
            } catch (java.io.IOException e) {
                LOG.error("WarBench: no recording", e);
            }
            return true;
        });
        steps.add(() -> {
            System.gc();
            LOG.info("WarBench memory after \"{}\": {} MB in use", what, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() / 1_048_576);
            return true;
        });
        rest(40);
    }

    private static String creatures() {
        StringBuilder out = new StringBuilder();
        for (ServerLevel l : server.getAllLevels()) {
            int c = 0, n = 0;
            for (var e : l.getAllEntities()) {
                n++;
                if (e instanceof CreatureEntity) c++;
            }
            if (n > 0) out.append(l.dimension().location().getPath()).append(' ').append(c).append(" creatures of ").append(n).append(" entities, ").append(l.getChunkSource().getLoadedChunksCount()).append(" chunks; ");
        }
        return out.toString();
    }

    // ---- what stands in it -------------------------------------------------------------------------------------------

    /** Two whole cities of a town's ring: one to walk about in, one to besiege. */
    private static void cities() {
        ServerLevel level = server.overworld();
        ServerPlayer p = players.get(1);
        town = new Town(UUID.randomUUID(), p.getUUID(), "Bench", new Town.Hall(level.dimension().location().toString(), -9000, 64, -9000), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(town);
        List<RivalCity> whole = wholeCities(server, town, 2);
        if (!whole.isEmpty()) crowd = whole.getFirst();
        if (whole.size() > 1) target = whole.get(1);
    }

    /** Cities of a town's ring, built whole at the size of a city: as many as are asked for, if so many stand. */
    static List<RivalCity> wholeCities(MinecraftServer server, Town town, int want) {
        ServerLevel level = server.overworld();
        List<RivalCity> out = new ArrayList<>();
        RivalCityData data = RivalCityData.get(server);
        var s = RivalCityRules.start(4);
        for (UUID id : RivalCities.ensureRing(server, town)) {
            if (out.size() >= want) break;
            data.put(data.get(id).orElseThrow().grown(4, 40, s.buildings(), s.stock()));
            BigCities.forTestsSettle(level, data.get(id).orElseThrow());
            if (RivalCityWorld.buildNow(level, id).isEmpty()) continue;
            RivalCity c = data.get(id).orElseThrow();
            if (c.size() != CitySize.CITY) continue;
            LOG.info("WarBench: {} stands at {}, {}, on the plan {}", c.name(), c.x(), c.z(), c.ground().shape());
            out.add(c);
        }
        return out;
    }

    /** The full map of a conquest, after 12 days of its wars. */
    private static void empires() {
        RealmBench.forBenchFound(server);
        WorldClock.forTestsRun(server, 12 * 24_000L, (who, nanos) -> {}, () -> {});
        LOG.info("WarBench: {} parties on the roads, {} wars, {} sieges by lords", Roamers.all(server).size(), RealmWars.state(server).wars().size(), LordSieges.forTestsCount(server));
    }

    /** Lords and their columns pass the last player. */
    private static void lords() {
        ServerPlayer p = players.get(3);
        RivalCityData.get(server).all().stream().filter(c -> c.placed() && !c.castle() && RivalCityData.get(server).lord(c.id()).isEmpty()).sorted(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).limit(6)
                .forEach(c -> Roamers.forTestsLord(server, c.id(), p.getX() + 6, p.getZ() + 6));
    }

    private static void battle(int who, int side) {
        then(() -> {
            ServerPlayer p = players.get(who);
            p.setNoGravity(false);
            p.getAbilities().flying = false;
            p.moveTo(p.getX(), server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()), p.getZ());
            p.setOnGround(true);
            var plains = server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
            Genome a = WildSpawns.designFor(20261226L, "minecraft:plains", plains, 0), b = WildSpawns.designFor(20261226L, "minecraft:plains", plains, 1);
            LOG.info("WarBench: a battle of {} a side: {}", side, Fields.fight(p, who == 2 ? FieldLand.MEADOW : FieldLand.values()[1],
                    FieldForce.sample(a, 0x3060ff, Plan.Nature.player(), side, 2), FieldForce.sample(b, 0xff4040, Plan.Nature.player(), side, 2)));
        });
        int[] waited = {0};
        steps.add(() -> players.get(who).level() instanceof FieldLevel || ++waited[0] > 1200);
        rest(200);
        then(() -> {
            ServerPlayer p = players.get(who);
            p.setNoGravity(true);
            p.getAbilities().flying = true;
            p.teleportTo(p.serverLevel(), p.getX(), p.getY() + 14, p.getZ(), 0, 0);
            LOG.info("WarBench: the horn: {}", Fields.soundHorn(p));
        });
    }

    private static void siege() {
        RivalCityData data = RivalCityData.get(server);
        ServerPlayer p = players.get(1);
        RivalCity c = data.get(target.id()).orElseThrow();
        data.put(c.withGarrison(List.of(Squad.trained(UUID.randomUUID(), Squad.Rank.at(2), java.util.Optional.empty(), 150, c.species(), RivalCityWorld.claimant(c.id())))));
        c = data.get(target.id()).orElseThrow();
        String dim = server.overworld().dimension().location().toString();
        BlockPos banner = Sieges.forTestsBefore(server, c, 30).getFirst(), at = Sieges.forTestsBefore(server, c, 12).getFirst();
        Sieges.forTestsDeclared(server, c.id(), town.id(), dim, banner);
        p.setNoGravity(false);
        p.setGameMode(GameType.SURVIVAL);
        stand(p, at.getX(), at.getZ());
        Genome body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        Garrisons.look(server, body);
        Troop troop = Troop.all().stream().filter(t -> t.tier() == 2 && !t.elite()).findFirst().orElseThrow();
        Armies.forTestsPut(server, new Party(UUID.randomUUID(), town.id(), Party.Leader.player(p.getUUID()),
                new Roster(List.of(Squad.trained(UUID.randomUUID(), Squad.Rank.GUARD, java.util.Optional.of(troop), 150, body.id(), new Claimant(Claimant.SETTLEMENT, town.id())))),
                Party.State.MARCH, dim, p.getX(), p.getZ(), 1000, 0, 0, Captives.NONE));
        // The wall is breached, so that they get at each other.
        Sieges.forTestsWear(server, c.id(), 1);
        Storm.forTestsAssault(server, c.id());
    }

    /** What the server's own save costs, as it does it every five minutes. */
    private static void save(int n) {
        long t = System.nanoTime();
        server.overworld().getDataStorage().save();
        double files = (System.nanoTime() - t) / 1e6;
        t = System.nanoTime();
        server.getPlayerList().saveAll();
        double people = (System.nanoTime() - t) / 1e6;
        StringBuilder land = new StringBuilder();
        for (ServerLevel l : server.getAllLevels()) {
            t = System.nanoTime();
            l.save(null, false, l.noSave);
            double ms = (System.nanoTime() - t) / 1e6;
            if (ms > 1) land.append(l.dimension().location().getPath()).append(' ').append(round(ms)).append(" ms, ");
        }
        LOG.info("WarBench: {} creatures are on the list of whose they are", dev.primordia.neoforge.ownership.OwnershipData.get(server).roster().size());
        LOG.info("WarBench save {}: the mod's and the world's files {} ms, players {} ms, land and creatures: {}", n + 1, round(files), round(people), land);
    }

    // ---- stand-in players --------------------------------------------------------------------------------------------

    private static void join() {
        CommonListenerCookie cookie = new CommonListenerCookie(new GameProfile(UUID.randomUUID(), "bench-" + players.size()), 0,
                new ClientInformation("en_us", VIEW, ChatVisiblity.FULL, true, 0, HumanoidArm.RIGHT, false, false), false);
        ServerPlayer p = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        server.getConnection().getConnections().add(connection);
        p.setGameMode(GameType.CREATIVE);
        p.setInvulnerable(true);
        players.add(p);
    }

    private static void stand(ServerPlayer p, int x, int z) {
        ServerLevel level = server.overworld();
        level.getChunk(x >> 4, z >> 4);
        p.teleportTo(level, x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0, 0);
    }

    private static void above(ServerPlayer p, RivalCity c) {
        p.setNoGravity(true);
        p.getAbilities().flying = true;
        p.teleportTo(server.overworld(), c.x() + 4.5, c.y() + 6, c.z() + 4.5, 0, 0);
    }

    // ---- figures -----------------------------------------------------------------------------------------------------

    private static long gcMillis() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().filter(b -> !b.getName().contains("Concurrent")).mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    /** Memory asked for by the server thread so far. */
    private static long bytes() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
    }

    static double at(List<Double> sorted, double share) {
        return sorted.get(Math.min(sorted.size() - 1, (int) Math.ceil(share * sorted.size()) - 1));
    }

    static double round(double d) {
        return Math.round(d * 100) / 100.0;
    }

    /** Looks at what the server thread is doing every few milliseconds, to say what a long tick was busy with. */
    private static final class Looks extends Thread {
        private final Thread of;
        private final List<StackTraceElement[]> all = new ArrayList<>();
        int slow;

        Looks(Thread of) {
            super("WarBench looks");
            this.of = of;
            setDaemon(true);
        }

        @Override public void run() {
            while (true) try {
                Thread.sleep(3);
                if (System.nanoTime() - began < 15_000_000) continue; // an ordinary tick is left alone
                StackTraceElement[] stack = of.getStackTrace();
                synchronized (all) { if (all.size() < 5000) all.add(stack); }
            } catch (InterruptedException e) {
                return;
            }
        }

        void clear() {
            synchronized (all) { all.clear(); }
        }

        String top(int n) {
            Map<String, Integer> in = new HashMap<>();
            synchronized (all) {
                for (StackTraceElement[] stack : all) {
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (StackTraceElement e : stack) if (!e.getClassName().startsWith("java.") && !e.getClassName().contains("WarBench") && !e.getClassName().contains("Lambda"))
                        seen.add(e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName());
                    seen.forEach(w -> in.merge(w, 1, Integer::sum));
                }
            }
            return all.size() + " looks: " + in.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(n).map(e -> e.getValue() + " " + e.getKey()).toList();
        }
    }
}
