package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.CityWorth;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.FiefRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.Util;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Castles of rival lords (docs/castles.md): where they stand, whose they are and who watches from their walls. A castle is a {@link RivalCity}
 * with {@link RivalCity#castle}, kept apart from the cities ({@link RivalCityData#castles}); the ground and the building are
 * {@link RivalCityWorld}'s. It belongs to the lord of a city, and fights on that city's side.
 */
public final class Castles {
    private Castles() {}

    /** town id → game time its castles are looked for again, after a search that found no room. */
    private static final ServerScoped<Map<UUID, Long>> after = ServerScoped.of(HashMap::new); // memory-only: a retry timer, a restart just retries sooner
    private static final int WAIT = 24_000, TRIES = 6;
    /** lord's city → game time they are asked again, after a search all round them that found no ground: the land won't have changed the next day. */
    private static final ServerScoped<Map<UUID, Long>> barren = ServerScoped.of(HashMap::new); // memory-only: a restart just looks once more
    private static final int BARREN = 10 * 24_000;
    /** The search going on, if any. */
    private static final ServerScoped<java.util.concurrent.atomic.AtomicReference<Hunt>> hunt = ServerScoped.of(java.util.concurrent.atomic.AtomicReference::new); // memory-only: begun again after a restart
    /** Spots weighed in one tick; the ground of one of them is read at a time, off the server's thread. */
    private static final int SPOTS = 6;

    // ---- where they stand -------------------------------------------------------------------------------------------

    /** Begins the search for one more castle near a town ({@link #look} goes on with it), once its cities stand on its Atlas and until it has all of them. */
    static void ensure(MinecraftServer server, Town town) {
        long now = server.overworld().getGameTime();
        Optional<ServerLevel> level = RivalCities.level(server, town.hall().dim());
        if (level.isEmpty() || hunt.get().get() != null || now < after.get().getOrDefault(town.id(), 0L)) return;
        RivalCityData data = RivalCityData.get(server);
        int hx = town.hall().x(), hz = town.hall().z();
        List<RivalCity> far = data.far(town.id()).stream().map(data::get).flatMap(Optional::stream).filter(c -> c.dim().equals(town.hall().dim())).toList();
        List<RivalCity> cities = data.stageAtlas(town.id()).stream().map(data::get).flatMap(Optional::stream).filter(c -> !FreeCities.is(server, c.id()) && c.dim().equals(town.hall().dim())).toList();
        int[] quota = RivalCityRules.castleQuota(RivalCityRules.castles(cities.size()));
        for (int b = 0; b < quota.length; b++) if (hunt(server, level.get(), cities, data.rings().bands().get(b), quota[b], hx, hz)) return;
        if (FarCities.done(server, town) && hunt(server, level.get(), far, data.rings().far(), Math.min(RivalCityRules.FAR_CASTLES, far.size()), hx, hz)) return;
        after.get().put(town.id(), now + WAIT);
    }

    /** Begins the search for one more castle in a band that has fewer than {@code quota}, for whoever has the fewest. False if it has them, or there is nobody to ask: then the next band gets its own. */
    private static boolean hunt(MinecraftServer server, ServerLevel level, List<RivalCity> cities, RivalCityRules.Band band, int quota, int hx, int hz) {
        RivalCityData data = RivalCityData.get(server);
        String dim = level.dimension().location().toString();
        long have = data.castles().stream().filter(c -> c.dim().equals(dim) && !data.conquest(c.id()) && band.has(c.distanceTo(hx, hz))).count();
        if (have >= quota) return false;
        Optional<RivalCity> lord = lords(server, cities, band, hx, hz);
        lord.ifPresent(l -> hunt.get().set(new Hunt(server, level, l, band, (x, z) -> band.has(Math.hypot(x - hx, z - hz)))));
        return lord.isPresent();
    }

    /** The lord who gets the next castle in a band: one with a free city there, whose side has the fewest castles, and then who has. */
    private static Optional<RivalCity> lords(MinecraftServer server, List<RivalCity> cities, RivalCityRules.Band band, int hx, int hz) {
        RivalCityData data = RivalCityData.get(server);
        return cities.stream().filter(c -> band.has(c.distanceTo(hx, hz)))
                .filter(c -> barren.get().getOrDefault(c.id(), 0L) <= server.overworld().getGameTime() && RivalActs.free(server, c.id()) && !EarlyCities.asleep(server, c.id()) && !data.isCharter(c.id()))
                .min(Comparator.<RivalCity>comparingLong(c -> data.castles().stream().filter(o -> Civilizations.together(server, c.id(), o.id())).count())
                        .thenComparingLong(c -> of(server, c.id()).size()).thenComparing(RivalCity::id));
    }

    /** Goes on with the search for a castle's ground, a little each tick. */
    static void look(MinecraftServer server) {
        Hunt h = hunt.get().get();
        if (h == null) return;
        if (h.reading != null && !h.reading.isDone()) return;
        for (int n = 0; !h.over(); n++) if (n == SPOTS || !h.step()) return;
        hunt.get().set(null);
        RivalCityData data = RivalCityData.get(server);
        // The world went on meanwhile: the lord may have fallen, and somebody may have settled there. Then the next pass asks again.
        RivalCity lord = data.get(h.lord.id()).filter(c -> RivalActs.free(server, c.id())).orElse(null);
        if (lord == null) return;
        if (h.site == null) barren.get().put(lord.id(), server.overworld().getGameTime() + BARREN);
        else if (h.stillFits()) {
            RivalCity made = create(server, lord, h.seed, h.site, h.band.level());
            if (data.outer(lord.id())) data.markFarCastle(made.id());
        }
    }

    /** The search for ground for a castle of a city's lord: from a few spots near the city, one after the other. */
    private static final class Hunt {
        private final MinecraftServer server;
        private final ServerLevel level;
        private final RivalCity lord;
        private final RivalCityRules.Band band;
        private final DryLand.Spot may;
        private final int half = RivalCityLayout.extent(CitySize.CASTLE).most();
        private final long seed;
        private int k;
        private DryLand.Search at;
        private final dev.primordia.core.civ.rival.CoastRules.Land land;
        /** The spot whose ground is being read, and what comes of it. */
        private int[] spot;
        private CompletableFuture<Integer> reading;
        private int[] site;

        /** {@code may}: where it may stand, beside near enough to its lord. */
        Hunt(MinecraftServer server, ServerLevel level, RivalCity lord, RivalCityRules.Band band, DryLand.Spot may) {
            this.server = server;
            this.level = level;
            this.land = RivalCities.land(level);
            this.lord = lord;
            this.band = band;
            this.may = (x, z) -> may.at(x, z) && lord.distanceTo(x, z) <= RivalCityData.get(server).rings().wide(RivalCityRules.CASTLE_REACH);
            this.seed = lord.id().getMostSignificantBits() * 31 + 0xCA571EL + of(server, lord.id()).size() * 0x9E3779B97F4A7C15L;
        }

        boolean over() {
            return site != null || reading == null && at == null && (k >= TRIES || RivalCityData.get(server).get(RivalCities.idOf(seed)).isPresent());
        }

        /** Goes on to the next spot. False if its ground is being read now. */
        boolean step() {
            if (reading != null) {
                at.saw(spot, reading.join());
                reading = null;
            } else if (at == null) {
                int[] first = RivalCityRules.castleSite(seed, k++, lord.x(), lord.z(), RivalCityRules.apart(half, RivalCityData.get(server).half(lord)));
                if (may.at(first[0], first[1])) at = new DryLand.Search(first[0], first[1], List.of(), this::free, RivalCityLayout.WIDE_FLAT, RivalCityLayout.WIDE_STEEP, RivalCityLayout.WIDE_LOOKS);
            } else {
                spot = at.next().orElse(null);
                if (spot != null) {
                    int x = spot[0], z = spot[1];
                    reading = CompletableFuture.supplyAsync(() -> DryLand.ground(land, x, z, half, RivalCityLayout.WIDE_STEEP), Util.backgroundExecutor()).exceptionally(e -> DryLand.WET);
                    return false;
                }
            }
            if (at != null && at.over()) {
                site = at.found().orElse(null);
                at = null;
            }
            return true;
        }

        /** All but the ground itself, which takes the time. */
        private boolean free(int x, int z) {
            return may.at(x, z) && RivalCities.apart(server, lord.dim(), x, z, null, half, List.of()) && !RivalCities.waterBiome(level, x, z)
                    && RivalCities.unclaimed(server, RivalCityWorld.chunks(lord.dim(), x, z, half), null) && !EarlyCities.villageStarts(level, x, z, RivalCities.VILLAGE_BUFFER);
        }

        boolean stillFits() {
            return free(site[0], site[1]);
        }
    }

    /** A new castle of a city's lord, on record. */
    static RivalCity create(MinecraftServer server, RivalCity lord, long seed, int[] xz, int level) {
        RivalCityRules.Start s = RivalCityRules.castleStart(level);
        long today = WorldClock.day(server);
        UUID id = RivalCities.idOf(seed);
        RivalCity c = new RivalCity(id, RivalCityRules.name(seed) + " Castle", lord.species(), lord.colour(), lord.trait(), lord.dim(), xz[0], RivalCity.UNPLACED, xz[1],
                level, level, s.citizens(), s.buildings(), s.stock(), 0, -1, lord.wants(), lord.speciality(), today, today, false).newCastle();
        RivalCityData data = RivalCityData.get(server);
        data.put(c);
        data.setLord(id, lord.id());
        return c;
    }

    /** All the castles of a town at once (RealmBench). */
    static void forBench(MinecraftServer server, Town t) {
        for (ensure(server, t); hunt.get().get() != null; ) {
            CompletableFuture<Integer> read = hunt.get().get().reading;
            if (read != null) read.join();
            look(server);
            if (hunt.get().get() == null) ensure(server, t);
        }
    }

    /** Founds one for a city's lord anywhere near it (tests). */
    public static Optional<RivalCity> forTestsFound(ServerLevel level, RivalCity lord) {
        Hunt h = new Hunt(level.getServer(), level, lord, RivalCityRules.BANDS.get(1), (x, z) -> true);
        while (!h.over()) h.step();
        return Optional.ofNullable(h.site).map(site -> create(level.getServer(), lord, h.seed, site, h.band.level()));
    }

    public static void forTestsDay(MinecraftServer server, long day) {
        List<Runnable> jobs = new ArrayList<>();
        dawn(server, day, jobs);
        jobs.forEach(Runnable::run);
    }

    /** Where a castle may be moved to when its ground turns out bad: as far from its lord's city as it could have been founded. */
    static DryLand.Spot mayStand(MinecraftServer server, RivalCity castle) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> lord = data.lord(castle.id()).flatMap(data::get);
        return (x, z) -> lord.map(l -> l.distanceTo(x, z) <= data.rings().wide(RivalCityRules.CASTLE_REACH)).orElse(true);
    }

    // ---- whose they are ---------------------------------------------------------------------------------------------

    /** The castles a city's lord holds. */
    public static List<RivalCity> of(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        return data.castles().stream().filter(c -> data.lord(c.id()).filter(city::equals).isPresent()).toList();
    }

    /** A dawn: castles eat and fill their garrisons, and one whose lord has lost their city goes to the nearest other lord of its side. */
    static void dawn(MinecraftServer server, long today, List<Runnable> jobs) {
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : data.castles()) jobs.add(() -> data.get(c.id()).ifPresent(now -> dawn(server, now, today)));
    }

    private static void dawn(MinecraftServer server, RivalCity c, long today) {
        RivalCityData data = RivalCityData.get(server);
        boolean shutIn = dev.primordia.neoforge.civ.war.Sieges.shutIn(server, c.id());
        RivalCity next = dev.primordia.neoforge.civ.war.CityTroops.dawn(server, RivalCityRules.catchUp(c, today, shutIn, dev.primordia.neoforge.tribe.Villages.share(server, c.id())), today - c.lastDay());
        if (!next.equals(c)) data.put(next);
        dev.primordia.neoforge.civ.war.Sieges.dayOver(server, next, shutIn);
        data.lord(c.id()).filter(l -> data.get(l).isEmpty() || !RivalActs.free(server, l)).ifPresent(l -> {
            if (heir(server, c, l).isEmpty()) data.setLord(c.id(), null);
        });
        // One that nobody holds any more, as when a town lets it go, is the nearest lord's by dawn.
        if (data.lord(c.id()).isEmpty() && RivalActs.holder(server, c.id()).isEmpty()) nearest(server, c).ifPresent(l -> award(server, c, l, Optional.empty()));
    }

    private static Optional<UUID> nearest(MinecraftServer server, RivalCity castle) {
        return RivalCityData.get(server).all().stream().filter(o -> o.placed() && o.dim().equals(castle.dim()) && RivalActs.free(server, o.id()) && !RivalCityData.get(server).isCharter(o.id()))
                .min(Comparator.comparingDouble(o -> o.distanceTo(castle.x(), castle.z()))).map(RivalCity::id);
    }

    /**
     * Gives a castle to whichever lord on the side of {@code side} has the best claim ({@link FiefRules#merit}): who it is given to.
     *
     * @param took the city of the lord who took it
     */
    public static Optional<RivalCity> award(MinecraftServer server, RivalCity castle, UUID side, Optional<UUID> took) {
        return award(server, castle, Civilizations.of(server, side).map(Civilization::cities).orElse(List.of(side)), took);
    }

    private static Optional<RivalCity> award(MinecraftServer server, RivalCity castle, List<UUID> cities, Optional<UUID> took) {
        RivalCityData data = RivalCityData.get(server);
        double gap = dev.primordia.core.civ.roam.RoamRules.gap(data.all().stream().filter(c -> c.placed() && c.dim().equals(castle.dim())).map(c -> new double[]{c.x(), c.z()}).toList());
        double worth = worth(server, castle);
        Optional<RivalCity> to = cities.stream().filter(id -> RivalActs.free(server, id)).map(data::get).flatMap(Optional::stream).filter(c -> c.placed() && c.dim().equals(castle.dim()))
                .max(Comparator.<RivalCity>comparingDouble(c -> FiefRules.merit(claim(server, castle, c, took), worth, gap)).thenComparing(RivalCity::id));
        to.ifPresent(c -> data.setLord(castle.id(), c.id()));
        return to;
    }

    /**
     * How good the claim of a lord of a side is to a place it took (docs/clans.md, "Who gets a place").
     *
     * @param lord what they go by, which for whoever leads a city already is that city: it isn't counted as theirs if it is the place itself
     */
    public static double merit(MinecraftServer server, RivalCity place, UUID lord, RivalCity capital, UUID took) {
        RivalCityData data = RivalCityData.get(server);
        double gap = dev.primordia.core.civ.roam.RoamRules.gap(data.all().stream().filter(c -> c.placed() && c.dim().equals(place.dim())).map(c -> new double[]{c.x(), c.z()}).toList());
        List<RivalCity> holds = holds(server, place, lord), near = holds.isEmpty() ? List.of(capital) : holds;
        return FiefRules.merit(new FiefRules.Claim(ClanRules.tier(Clans.standing(server, lord).renown()), dev.primordia.neoforge.civ.war.Roamers.leads(server, lord),
                (int) holds.stream().filter(RivalCity::castle).count(), lord.equals(took), lord.equals(capital.id()), holds.stream().mapToDouble(c -> worth(server, c)).sum(),
                FiefRules.away(near.stream().map(c -> c.distanceTo(place.x(), place.z())).toList())), worth(server, place), gap);
    }

    /** The places a lord holds besides one. */
    public static List<RivalCity> holds(MinecraftServer server, RivalCity but, UUID lord) {
        List<RivalCity> out = new ArrayList<>(of(server, lord));
        RivalCityData.get(server).get(lord).ifPresent(out::add);
        out.removeIf(c -> c.id().equals(but.id()));
        return out;
    }

    private static FiefRules.Claim claim(MinecraftServer server, RivalCity castle, RivalCity city, Optional<UUID> took) {
        List<RivalCity> holds = new ArrayList<>(of(server, city.id()));
        holds.removeIf(c -> c.id().equals(castle.id()));
        int castles = holds.size();
        holds.add(city);
        return new FiefRules.Claim(city.level(), dev.primordia.neoforge.civ.war.Roamers.leads(server, city.id()), castles, took.filter(city.id()::equals).isPresent(), Civilizations.isSeat(server, city.id()),
                holds.stream().mapToDouble(c -> worth(server, c)).sum(), FiefRules.away(holds.stream().map(c -> c.distanceTo(castle.x(), castle.z())).toList()));
    }

    /** What a place and its tribes are worth. */
    public static double worth(MinecraftServer server, RivalCity c) {
        return CityWorth.base(c.castle(), c.level(), dev.primordia.neoforge.tribe.Villages.of(server, c.id()).stream().filter(r -> r.totemStanding())
                .map(r -> new CityWorth.Tribe(r.members(), dev.primordia.neoforge.tribe.Villages.mends(server, r.id()) > 0)).toList());
    }

    /** The lord with the best claim of the side a city was on when it was lost, for what its lord held. */
    private static Optional<RivalCity> heir(MinecraftServer server, RivalCity castle, UUID lost) {
        return award(server, castle, Civilizations.all(server).stream().filter(c -> c.has(lost) || c.lost().contains(lost)).findFirst().map(Civilization::cities).orElse(List.of())
                .stream().filter(id -> !id.equals(lost)).toList(), Optional.empty());
    }

    /** A member who comes near a castle puts it on the town's Atlas. */
    static void meet(ServerPlayer p, Town t, long online) {
        RivalCityData data = RivalCityData.get(p.server);
        String dim = p.level().dimension().location().toString();
        for (RivalCity c : data.castles()) {
            if (!c.placed() || !c.dim().equals(dim) || c.distanceTo(p.getBlockX(), p.getBlockZ()) > data.half(c) + RivalCityRules.MEET_RANGE / 2.0) continue;
            CityStanding s = data.standing(c.id(), t.id(), online);
            if (s.met()) continue;
            data.put(s.metNow());
            Optional<RivalCity> lord = data.lord(c.id()).flatMap(data::get);
            Notify.event(p, "rival", "civ.castles.found", c.name(), AtlasView.castleLine(false, RivalActs.holder(p.server, c.id()).map(Town::name).orElse(""),
                    lord.map(RivalCity::name).orElse(""), lord.map(l -> Civilizations.label(p.server, l)).orElse("")));
        }
    }

    /** Whether a castle's guards keep robbers from a spot, whoever holds it. */
    public static boolean watched(MinecraftServer server, String dim, double x, double z) {
        long today = WorldClock.day(server);
        return RivalCityData.get(server).castles().stream().anyMatch(c -> c.placed() && c.dim().equals(dim) && Math.hypot(c.x() - x, c.z() - z) <= RivalCityRules.CASTLE_WATCH && c.guards(today) > 0);
    }

    // ---- who watches ------------------------------------------------------------------------------------------------

    /** The role of a guard shown on its walls. */
    static final String WATCH = "guard";
    private static final int WATCHERS = 10;

    /** Guards on the attacked wall's towers and its gatehouse, then on the others: some of its garrison, there day and night. A siege brings its own. */
    static void watch(ServerLevel level, RivalCity c, List<UUID> list) {
        if (dev.primordia.neoforge.civ.war.Sieges.on(level.getServer(), c.id()).isPresent()) return;
        List<int[]> posts = new ArrayList<>(SiegeHooks.wallPosts(CitySize.CASTLE));
        posts.sort(Comparator.comparingInt((int[] p) -> SiegeHooks.gatePost(p) ? 0 : 1).thenComparingInt(p -> -p[1])); // the gatehouse, and then from the attacked side back
        int n = Math.min(Math.min(WATCHERS, posts.size()), c.guards(WorldClock.day(level.getServer())));
        for (int i = 0; i < n; i++) {
            int[] p = posts.get(i);
            BlockPos at = new BlockPos(c.x() + p[0], c.y() + CityBuilder.perch(RivalCityWorld.kit(level, c), CitySize.CASTLE, SiegeHooks.gatePost(p)), c.z() + p[1]);
            CreatureEntity e = watcher(level, list, i);
            if (e == null) {
                e = RivalCityWorld.spawn(level, c, WATCH, at);
                if (e == null) continue;
                e.getPersistentData().putInt(RivalCityWorld.TAG_INDEX, i);
            }
            e.restrictTo(at, 1);
            if (e.blockPosition().distManhattan(at) > 4) e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5); // off its tower
        }
    }

    private static CreatureEntity watcher(ServerLevel level, List<UUID> list, int i) {
        for (UUID id : list) if (level.getEntity(id) instanceof CreatureEntity e && WATCH.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE)) && e.getPersistentData().getInt(RivalCityWorld.TAG_INDEX) == i) return e;
        return null;
    }
}
