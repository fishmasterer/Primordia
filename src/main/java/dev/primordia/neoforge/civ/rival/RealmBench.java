package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.core.civ.Town;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.CivilizationRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.Villages;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Development only: what the full map of a conquest costs a server with nobody near any of it, and how fast it changes hands
 * (docs/realm-bench.md). {@code ./gradlew runGameTestServer -PrealmBench=<days>[/<cities>/<castles>/<empires>/<reach>]} writes the
 * places down, runs that many days of the world clock as fast as it can and logs what each job took.
 */
public final class RealmBench {
    private RealmBench() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final String ASKED = System.getProperty("primordia.realmBench");
    private static final long DAY = 24_000;

    private static final dev.primordia.neoforge.util.ServerScoped<Map<String, double[]>> NOTES = dev.primordia.neoforge.util.ServerScoped.of(TreeMap::new); // memory-only: one run of the bench

    /** Something the bench counts, with a figure whose average it gives. Does nothing in a game. */
    public static void note(String what, double figure) {
        if (!asked()) return;
        double[] n = NOTES.get().computeIfAbsent(what, k -> new double[2]);
        n[0]++;
        n[1] += figure;
    }

    public static boolean asked() {
        return ASKED != null;
    }

    /** Whether it plays the full map of a conquest, and not a small one with the limits of the Civilization stage. */
    public static boolean full() {
        return asked() && !ASKED.startsWith("far") && (!ASKED.contains("/") || ASKED.startsWith("plan") || Integer.parseInt(ASKED.split("/")[1]) > 20);
    }

    public static void registerIfAsked() {
        if (!asked()) return;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (AddReloadListenerEvent e) -> {
            var tests = GameTestRegistry.getAllTestFunctions();
            if (tests.isEmpty()) return;
            String floor = tests.iterator().next().structureName();
            tests.clear();
            tests.add(new TestFunction("realm_bench", "realm_bench", floor, Integer.MAX_VALUE, 0, true, helper -> {}));
        });
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            try {
                run(e.getServer());
            } catch (RuntimeException x) {
                LOG.error("RealmBench failed", x);
            }
            e.getServer().halt(false);
        });
    }

    /**
     * What planning and opening it cost in real land, for towns far apart: {@code JAVA_TOOL_OPTIONS=-Dprimordia.realmBench=plan ./gradlew runServer}
     * on a new world, as game tests are played in a flat one.
     */
    private static void plan(MinecraftServer server) {
        Town had = TownSavedData.get(server).all().stream().filter(t -> dev.primordia.neoforge.civ.Spire.raised(server, t.id())).findFirst().orElse(null);
        if (had != null) {
            planFor(server, had);
            return;
        }
        String dim = server.overworld().dimension().location().toString();
        int[][] halls = {{0, 0}, {20_000, 0}};
        for (int[] at : halls) {
            Town t = new Town(UUID.randomUUID(), UUID.randomUUID(), "Bench", new Town.Hall(dim, at[0], 64, at[1]), dev.primordia.core.civ.TownStyle.MERCANTILE, 14, 0);
            TownSavedData.get(server).put(t);
            RivalCities.ensureRing(server, t);
            long began = System.nanoTime();
            Conquest.ask(server, t);
            long[] took = Conquest.forBenchPlan(server);
            var c = Conquest.state(server);
            LOG.info("RealmBench: at {}, {} it found {} of {} cities and {} of {} castles in {} looks and {} ms, {} ms of them on the server's thread, at most {} ms at once", at[0], at[1],
                    c.count(false), c.cities(), c.count(true), c.castles(), c.cursor(), ms(System.nanoTime() - began), ms(took[0]), ms(took[1]));
            NOTES.get().forEach((k, n) -> LOG.info("RealmBench:   {}: {} times, {} on average", k, (long) n[0], String.format("%.3f", n[1] / n[0])));
            NOTES.get().clear();
            if (at != halls[halls.length - 1]) Conquest.dismiss(server);
        }
        long began = System.nanoTime();
        boolean open = Conquest.begin(server);
        var c = Conquest.state(server);
        LOG.info("RealmBench: opened ({}, {}) in {} ms with {} cities, {} castles and {} empires", open, c.stage(), ms(System.nanoTime() - began), c.count(false), c.count(true), c.empires().size());
        if (ASKED.contains("/")) {
            for (RivalCity x : RivalCityData.get(server).places()) Villages.forTestsSettle(server, x);
            someone(server);
            play(server, Integer.parseInt(ASKED.split("/")[1]));
        }
    }

    /** A town's own map in real land, its far cities and all, and days on it: {@code -Dprimordia.realmBench=far/30} on a new world, or {@code far/30/ring} without them. */
    private static void far(MinecraftServer server) {
        String[] p = ASKED.split("/");
        RivalCityData data = RivalCityData.get(server);
        Long seed = Long.getLong("primordia.benchSeed");
        if (seed != null) dev.primordia.core.util.Ids.forTestsSeed(seed);
        Town t = new Town(new UUID(seed == null ? 1 : seed, 7), new UUID(1, 8), "Bench", new Town.Hall(server.overworld().dimension().location().toString(), 0, 64, 0), dev.primordia.core.civ.TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        long began = System.nanoTime();
        RivalCities.ensureRing(server, t);
        LOG.info("RealmBench: the ring took {} ms", ms(System.nanoTime() - began));
        Civilizations.ensure(server);
        if (p.length > 2) data.forBenchNoFar();
        else LOG.info("RealmBench: a look for a far city took {} ms at most", ms(FarCities.forBench(server, t)));
        Castles.forBench(server, t);
        for (RivalCity c : data.places()) if (!data.onMap(c)) data.put(c.at(c.x(), 64, c.z())); // as if somebody had been to each of the ring
        for (RivalCity c : data.places()) Villages.forTestsSettle(server, c);
        LOG.info("RealmBench: {} cities of the stage, {} far ones, {} castles", data.stageAtlas(t.id()).size(), data.far(t.id()).size(), data.castles().size());
        for (Civilization c : Civilizations.all(server))
            LOG.info("RealmBench:   {}: {}", c.name(), c.cities().stream().map(data::get).flatMap(Optional::stream).map(x -> x.x() + "," + x.z() + (data.outer(x.id()) ? " far" : "") + (x.id().equals(c.capital()) ? " capital" : "")).toList());
        someone(server);
        if (seed != null) server.overworld().getRandom().setSeed(seed);
        play(server, Integer.parseInt(p[1]));
    }

    /** The same for a world that has a town whose stage is over already: an old save. Started again, it says what still stands. */
    private static void planFor(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        stands(server, t, "found");
        if (Conquest.state(server).stage() == dev.primordia.core.civ.rival.ConquestRules.Stage.NONE) {
            Conquest.ask(server, t);
            Conquest.forBenchPlan(server);
            LOG.info("RealmBench: opened: {}", Conquest.begin(server));
            for (RivalCity c : data.places()) Villages.forTestsSettle(server, c);
            stands(server, t, "after opening");
        }
        if (ASKED.contains("/")) {
            someone(server);
            play(server, Integer.parseInt(ASKED.split("/")[1]));
            stands(server, t, "after those days");
        }
    }

    private static void stands(MinecraftServer server, Town t, String when) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> own = data.stageAtlas(t.id()).stream().map(data::get).flatMap(Optional::stream).toList();
        LOG.info("RealmBench: {}: {} has {} cities of its own at {}, holds {} places and is {}in the conquest ({}), which has {} cities and {} castles; {} civilizations, {} tribes in all", when, t.name(), own.size(),
                own.stream().map(c -> c.x() + "," + c.z() + (c.placed() ? "" : "?")).toList(), data.places().stream().filter(c -> RivalActs.holder(server, c.id()).filter(h -> h.id().equals(t.id())).isPresent()).count(),
                ConquestTowns.in(server, t.id()) ? "" : "not ", Conquest.state(server).stage(), data.all().stream().filter(c -> data.conquest(c.id())).count(),
                data.castles().stream().filter(c -> data.conquest(c.id())).count(), Civilizations.all(server).size(), Villages.state(server).villages().size());
    }

    private static void run(MinecraftServer server) {
        if (ASKED.startsWith("plan")) {
            plan(server);
            return;
        }
        if (ASKED.startsWith("far")) {
            far(server);
            return;
        }
        int[] n = {10, 53, 67, 8, 4500};
        String[] p = ASKED.split("/");
        for (int i = 0; i < p.length; i++) n[i] = Integer.parseInt(p[i]);
        Long seed = Long.getLong("primordia.benchSeed");
        if (seed != null) {
            dev.primordia.core.util.Ids.forTestsSeed(seed);
            WorldClock.forTestsSpreadEvenly(4);
        }
        someone(server);
        if (seed != null) server.overworld().getRandom().setSeed(seed);
        long t = System.nanoTime();
        found(server, n[1], n[2], n[3], n[4]);
        LOG.info("RealmBench: {} cities, {} castles, {} tribes written down in {} ms", n[1], n[2], Villages.state(server).villages().size(), ms(System.nanoTime() - t));
        play(server, n[0]);
    }

    /** Lords stand still while nobody is on: somebody is, far from everything. */
    private static void someone(MinecraftServer server) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "bench"), false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
    }

    // ---- the map ----------------------------------------------------------------------------------------------------

    /** The same map for another bench (WarBench). */
    public static void forBenchFound(MinecraftServer server) {
        found(server, 53, 67, 8, 4500);
    }

    private static void found(MinecraftServer server, int cities, int castles, int empires, int reach) {
        ServerLevel level = server.overworld();
        RivalCityData data = RivalCityData.get(server);
        Random luck = new Random(7);
        List<int[]> spots = new ArrayList<>();
        double from = Math.min(1200, reach / 3.0); // a conquest leaves the middle to the stage before it
        while (spots.size() < cities + castles) { // each as far from the others as the best of 30 tries is
            int[] best = null;
            double far = -1;
            for (int k = 0; k < 30; k++) {
                double r = Math.sqrt(from * from + luck.nextDouble() * ((double) reach * reach - from * from)), a = luck.nextDouble() * 2 * Math.PI;
                int[] at = {(int) (r * Math.cos(a)), (int) (r * Math.sin(a))};
                double near = spots.stream().mapToDouble(o -> Math.hypot(o[0] - at[0], o[1] - at[1])).min().orElse(1e9);
                if (near > far) {
                    far = near;
                    best = at;
                }
            }
            spots.add(best);
        }
        List<RivalCity> made = new ArrayList<>();
        for (int i = 0; i < cities; i++) {
            int[] at = spots.get(i);
            int ring = i % 9 == 0 ? 4 : i % 3 == 0 ? 3 : 2;
            RivalCity c = RivalCities.create(level, new Random(i * 77L + 5).nextLong(), at, ring, WorldClock.day(server)).at(at[0], 64, at[1]);
            data.put(c);
            made.add(c);
        }
        // Each empire a slice of the ring, so that it borders two others and lies in one piece.
        made.sort(Comparator.comparingDouble(c -> Math.atan2(c.z(), c.x())));
        List<Civilization> all = new ArrayList<>();
        for (int e = 0; e < empires; e++) all.add(CivilizationRules.found(made.subList(e * cities / empires, (e + 1) * cities / empires), all));
        Civilizations.forTestsKeep(server, all);
        for (int i = 0; i < castles; i++) {
            int[] at = spots.get(cities + i);
            RivalCity lord = made.stream().min(Comparator.comparingDouble(c -> c.distanceTo(at[0], at[1]) + 400 * Castles.of(server, c.id()).size())).orElseThrow();
            RivalCityRules.Start s = RivalCityRules.castleStart(3);
            RivalCity c = new RivalCity(new UUID(i, 99), "Keep " + i, lord.species(), lord.colour(), lord.trait(), lord.dim(), at[0], 64, at[1], 3, 3, s.citizens(), s.buildings(), s.stock(), 0, -1,
                    lord.wants(), lord.speciality(), 0, 0, false).newCastle();
            data.put(c);
            data.setLord(c.id(), lord.id());
        }
        for (RivalCity c : data.places()) Villages.forTestsSettle(server, c);
    }

    // ---- the days ---------------------------------------------------------------------------------------------------

    /** What one job took: in all, and its worst run. */
    private static final class Cost {
        long sum, worst, runs;
    }

    private static void play(MinecraftServer server, int days) {
        Map<String, Cost> costs = new HashMap<>();
        Map<UUID, String> before = holders(server);
        List<Double> saves = new ArrayList<>();
        Hot hot = new Hot(Thread.currentThread());
        hot.start();
        for (int d = 1; d <= days; d++) {
            if (d == 3) costs.values().forEach(c -> c.worst = 0); // the first days are Java warming up
            long[] tick = {0};
            int d0 = d;
            int[] i = {0};
            double[] all = new double[(int) DAY];
            long[] swept = {sweeps()};
            int[] sweeping = {0};
            WorldClock.forTestsRun(server, DAY, (who, nanos) -> {
                Cost c = costs.computeIfAbsent(who, k -> new Cost());
                c.sum += nanos;
                c.worst = Math.max(c.worst, nanos);
                c.runs++;
                tick[0] += nanos;
            }, () -> {
                if (sweeps() != swept[0]) { // Java cleared its memory within this tick: that pause is no work of ours
                    swept[0] = sweeps();
                    sweeping[0]++;
                    tick[0] = 0;
                }
                hot.tickOver(d0 > 2 && tick[0] > 8_000_000);
                all[i[0]++] = tick[0] / 1e6;
                if (i[0] % 1000 == 0) trouble(server);
                if (i[0] % 6000 == 0) { // as the world saves itself, every 5 minutes; no part of a tick's cost above
                    long t = System.nanoTime();
                    server.overworld().getDataStorage().save();
                    saves.add((System.nanoTime() - t) / 1e6);
                    swept[0] = sweeps();
                }
                tick[0] = 0;
            });
            Map<UUID, String> now = holders(server);
            int cities = 0, castles = 0;
            for (var e : now.entrySet()) if (!e.getValue().equals(before.get(e.getKey()))) {
                if (RivalCityData.get(server).get(e.getKey()).filter(RivalCity::castle).isPresent()) castles++;
                else cities++;
            }
            Map<String, Integer> sides = new TreeMap<>();
            for (RivalCity c : RivalCityData.get(server).all()) sides.merge(now.get(c.id()), 1, Integer::sum);
            var out = Roamers.all(server);
            Arrays.sort(all);
            LOG.info("RealmBench day {}: mean {} ms, 99% {} ms, worst {} ms, {} over 10, {} left out for memory; {} lords, {} bands, {} caravans, {} carts, {} wars, {} sieges; {} cities and {} castles in other hands; cities {}", d,
                    round(Arrays.stream(all).average().orElse(0)), round(all[(int) (DAY * 0.99)]), round(all[(int) DAY - 1]), Arrays.stream(all).filter(m -> m > 10).count(), sweeping[0], out.stream().filter(Roamer::lord).count(), out.stream().filter(Roamer::band).count(),
                    out.stream().filter(Roamer::caravan).count(), out.stream().filter(Roamer::cart).count(), RealmWars.state(server).wars().size(), LordSieges.forTestsCount(server), cities, castles, sides.values().stream().sorted(Comparator.reverseOrder()).toList());
            hungry(server, d);
            tribes(server, d);
        }
        hot.done = true;
        costs.entrySet().stream().sorted(Comparator.comparingLong(e -> -e.getValue().sum)).limit(14).forEach(e ->
                LOG.info("RealmBench job {}: {} ms a tick on average, {} ms a run, worst {} ms", e.getKey(), round(e.getValue().sum / 1e6 / DAY / days), round(e.getValue().sum / 1e6 / e.getValue().runs), ms(e.getValue().worst)));
        hot.tell();
        NOTES.get().forEach((k, v) -> LOG.info("RealmBench note {}: {} times, {} on average", k, (long) v[0], round(v[1] / v[0])));
        LOG.info("RealmBench saves, every 5 minutes, ms: {}", saves.stream().map(Math::round).toList());
        saving(server);
        LOG.info("RealmBench: done");
    }

    /** The last hour each place was besieged or had less from its tribes, by the world clock. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, dev.primordia.core.civ.war.HeldRules.Spoils>> TOOK = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a bench's notes

    /** Notes how lords treated a city they conquered, and, with nothing, that the city they treated so has risen. */
    static void took(UUID city, Optional<dev.primordia.core.civ.war.HeldRules.Spoils> how) {
        if (!asked()) return;
        var was = how.isPresent() ? TOOK.get().put(city, how.get()) : TOOK.get().remove(city);
        if (how.isPresent()) note("city conquered, " + how.get().key(), 1);
        else if (was != null) note("conquered city rises, " + was.key(), 1);
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> TROUBLED = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a bench's notes

    private static void trouble(MinecraftServer server) {
        long now = WorldClock.now(server);
        for (RivalCity c : RivalCityData.get(server).places())
            if (dev.primordia.neoforge.civ.war.Sieges.shut(server, c.id()) || Villages.share(server, c.id()) < 1) TROUBLED.get().put(c.id(), now);
    }

    /** Who goes short of food after a day (by the same measure as RivalCityRules.day), and why, and how many troops all places have at home. */
    private static void hungry(MinecraftServer server, int day) {
        int cities = 0, castles = 0, besieged = 0, carts = 0, troops = 0, short_ = 0;
        List<String> none = new ArrayList<>(), refilling = new ArrayList<>();
        double shelves = 1;
        for (RivalCity c : RivalCityData.get(server).places()) {
            troops += c.roster().size();
            double market = Markets.fed(server, c);
            shelves = Math.min(shelves, market);
            if (market < 1) short_++;
            if (c.amount(dev.primordia.core.sim.Resource.FOOD) >= (c.castle() ? 1 : 2) * RivalCityRules.upkeep(c)) continue;
            if (c.castle()) castles++;
            else cities++;
            if (dev.primordia.neoforge.civ.war.Sieges.shut(server, c.id())) besieged++;
            else if (Villages.share(server, c.id()) < 1) carts++;
            else if (TROUBLED.get().containsKey(c.id())) refilling.add(c.name() + " " + c.amount(dev.primordia.core.sim.Resource.FOOD) + " of " + RivalCityRules.upkeep(c) + ", " + (WorldClock.now(server) - TROUBLED.get().get(c.id())) / DAY + " days");
            else none.add(c.name() + " " + c.amount(dev.primordia.core.sim.Resource.FOOD) + " of " + RivalCityRules.upkeep(c) + (c.castle() ? " castle" : ""));
        }
        LOG.info("RealmBench food {}: {} cities and {} castles hungry, {} of them besieged, {} with tribes that bring less, filling up again since that ended {}, with nothing wrong {}; {} markets short, the worst {}; {} troops", day, cities, castles, besieged, carts, refilling, none, short_, round(shelves), troops);
    }

    /** How large the cities' tribes are after a day. */
    private static void tribes(MinecraftServer server, int day) {
        int[] of = new int[3];
        int people = 0, mend = 0;
        for (var v : Villages.state(server).villages()) {
            var r = dev.primordia.neoforge.tribe.RivalSavedData.get(server).get(v.tribe()).orElse(null);
            if (r == null) continue;
            of[dev.primordia.core.civ.rival.VillageRules.level(r.size())]++;
            people += r.size();
            if (Villages.mends(server, r.id()) > 0) mend++;
        }
        LOG.info("RealmBench tribes {}: {} small, {} ordinary, {} large, {} people, {} mending from a raid", day, of[0], of[1], of[2], people, mend);
    }

    /** The cost of each file, for another bench. */
    public static void forBenchSaving(MinecraftServer server) {
        saving(server);
    }

    /** What each of our files costs the server as it saves: as Java meets it first, and once it is warm. */
    private static void saving(MinecraftServer server) {
        long t = System.nanoTime();
        server.overworld().getDataStorage().save();
        LOG.info("RealmBench: writing it all down took {} ms", round((System.nanoTime() - t) / 1e6));
        List<Map.Entry<String, double[]>> all = new ArrayList<>();
        for (var f : dev.primordia.neoforge.save.SaveFiles.WORLD.values()) {
            var data = server.overworld().getDataStorage().get(f.factory(), f.name());
            if (data == null) continue;
            double[] took = new double[4];
            for (int i = 0; i < 40; i++) {
                long a = System.nanoTime();
                var tag = data.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
                long b = System.nanoTime();
                tag.copy();
                long c = System.nanoTime();
                if (i == 0) took[0] = (c - a) / 1e6;
                if (i >= 30) {
                    took[1] += (b - a) / 1e7;
                    took[2] += (c - b) / 1e7;
                }
                if (i == 39) took[3] = tag.sizeInBytes() / 1024.0;
            }
            all.add(Map.entry(f.name(), took));
        }
        all.sort(Comparator.comparingDouble(e -> -e.getValue()[1] - e.getValue()[2]));
        LOG.info("RealmBench: warm, all of it takes {} ms", round(all.stream().mapToDouble(e -> e.getValue()[1] + e.getValue()[2]).sum()));
        all.stream().limit(12).forEach(e -> LOG.info("RealmBench file {}: first {} ms, warm {} ms and {} ms to copy, {} KB", e.getKey(), round(e.getValue()[0]), round(e.getValue()[1]), round(e.getValue()[2]), Math.round(e.getValue()[3])));
    }

    /** Whose each place is: its civilization, by its lord if it is a castle. */
    private static Map<UUID, String> holders(MinecraftServer server) {
        Map<UUID, String> out = new HashMap<>();
        for (RivalCity c : RivalCityData.get(server).places()) out.put(c.id(), RealmWars.side(server, c.id()).toString());
        return out;
    }

    private static long sweeps() {
        return java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(java.lang.management.GarbageCollectorMXBean::getCollectionCount).sum();
    }

    private static long ms(long nanos) {
        return Math.round(nanos / 1e6);
    }

    private static double round(double d) {
        return Math.round(d * 1000) / 1000.0;
    }

    /** Looks at what the server thread is doing every millisecond, and says where it was found most often in the slow ticks. */
    private static final class Hot extends Thread {
        private final Thread of;
        private final Map<String, Integer> in = new HashMap<>(), at = new HashMap<>();
        private final List<StackTraceElement[]> now = new ArrayList<>();
        private int looks;
        volatile boolean done;

        Hot(Thread of) {
            super("RealmBench looks");
            this.of = of;
            setDaemon(true);
        }

        @Override public void run() {
            while (!done) {
                StackTraceElement[] stack = of.getStackTrace();
                synchronized (now) {
                    now.add(stack);
                }
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        /** Only the slow ticks are looked into. */
        void tickOver(boolean slow) {
            synchronized (now) {
                if (slow) now.forEach(this::count);
                now.clear();
            }
        }

        private void count(StackTraceElement[] stack) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            String when = Arrays.stream(stack).anyMatch(e -> e.getMethodName().equals("dayAndNight")) ? "dawn: " : "";
            boolean first = true;
            for (StackTraceElement e : stack) {
                if (!e.getClassName().startsWith("dev.primordia") || e.getClassName().contains("RealmBench") || e.getClassName().contains("WorldClock")) continue;
                String s = when + e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName();
                if (first) at.merge(s + ":" + e.getLineNumber(), 1, Integer::sum);
                first = false;
                if (seen.add(s)) in.merge(s, 1, Integer::sum);
            }
            if (!first) looks++;
        }

        void tell() {
            LOG.info("RealmBench within: {}", top(in, 70));
            LOG.info("RealmBench at: {}", top(at, 25));
        }

        private String top(Map<String, Integer> m, int n) {
            StringBuilder out = new StringBuilder();
            m.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(n)
                    .forEach(e -> out.append("\n    ").append(Math.round(1000.0 * e.getValue() / Math.max(1, looks)) / 10.0).append("% ").append(e.getKey()));
            return out.toString();
        }
    }
}
