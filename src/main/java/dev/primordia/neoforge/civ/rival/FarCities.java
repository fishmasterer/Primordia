package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CitySites;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The cities past a town's ring (docs/roaming-parties.md): more lords for every side, in worlds that began with them. They are on the town's Atlas and may be
 * won like any other, but no town needs them for its stage. Like the places of the conquest their lords ride from the first day, and each is only built when
 * somebody first comes near.
 */
public final class FarCities {
    private FarCities() {}

    /** How many spots are looked at for a town, one each time it is asked. In the first half a city on a plan is held out for. */
    private static final int LOOKS = 120;
    private static final long SALT = 0xFA2C17L;

    /** town id → spots looked at. */
    private static final ServerScoped<Map<UUID, Integer>> LOOKED = ServerScoped.of(HashMap::new); // memory-only: after a restart the same spots are looked at again, and those with a city on record passed over

    /** Whether a town has all the far cities it will get for now. */
    static boolean done(MinecraftServer server, Town t) {
        return found(server, t).size() >= RivalCityRules.FAR_CITIES || LOOKED.get().getOrDefault(t.id(), 0) >= LOOKS && LOOKING.get().get() == null;
    }

    private static List<RivalCity> found(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.far(t.id()).stream().map(data::get).flatMap(Optional::stream).toList();
    }

    /** One look for each town whose ring stands. Once all are found they take sides. */
    static void ensure(MinecraftServer server) {
        if (!RivalCityData.get(server).farOn()) return;
        Look last = LOOKING.get().get();
        if (last != null && dev.primordia.neoforge.civ.TownSavedData.get(server).get(last.town()).isEmpty()) LOOKING.get().set(null); // its town is no more
        for (Town t : dev.primordia.neoforge.civ.TownSavedData.get(server).all()) {
            if (RivalCityData.get(server).stageAtlas(t.id()).isEmpty()) continue;
            if (!done(server, t)) look(server, t);
            if (done(server, t)) Civilizations.join(server, found(server, t).stream().filter(c -> RivalCityData.get(server).outer(c.id())).toList());
        }
    }

    /** Ground that is being read, off the server's thread: for a city on a plan, or a square one. Empty if it takes none. */
    private record Look(UUID town, long seed, int[] at, boolean planned, CompletableFuture<Optional<CityGround>> ground) {}

    private static final ServerScoped<AtomicReference<Look>> LOOKING = ServerScoped.of(AtomicReference::new); // memory-only: a restart looks at that spot again

    private static void look(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        ServerLevel level = RivalCities.level(server, t.hall().dim()).orElse(null);
        if (level == null) return;
        RivalCityRules.Band band = data.rings().far();
        // Another town's cities may lie there already.
        for (RivalCity c : data.all())
            if (!done(server, t) && c.dim().equals(t.hall().dim()) && band.has(c.distanceTo(t.hall().x(), t.hall().z())) && !data.atlas(t.id()).contains(c.id()) && !data.isCharter(c.id())
                    && !FreeCities.is(server, c.id()) && !data.conquest(c.id()) && !EarlyCities.is(server, c.id())) data.addFar(t.id(), c.id());
        Look look = LOOKING.get().get();
        if (look != null) {
            if (!look.town().equals(t.id()) || !look.ground().isDone()) return;
            LOOKING.get().set(null);
            if (!done(server, t)) found(level, t, look);
        }
        if (!done(server, t)) next(server, level, t, band);
    }

    /** Begins to read the ground of the next spot that is free. */
    private static void next(MinecraftServer server, ServerLevel level, Town t, RivalCityRules.Band band) {
        int k = LOOKED.get().merge(t.id(), 1, Integer::sum) - 1;
        long seed = level.getSeed() ^ t.id().getMostSignificantBits() * 31 + SALT + k * 0x9E3779B97F4A7C15L;
        if (RivalCityData.get(server).get(RivalCities.idOf(seed)).isPresent()) return;
        boolean planned = BigCities.on() && k < LOOKS / 2;
        int[] first = RivalCityRules.candidate(seed, band, k, t.hall().x(), t.hall().z());
        for (int n = 0; n < 8; n++) {
            int[] at = n == 0 ? first : RivalCityRules.resite(first, n);
            if (!band.has(Math.hypot(at[0] - t.hall().x(), at[1] - t.hall().z())) || !free(level, at, planned ? BigCities.LEAST : RivalCityLayout.maxFootprint())) continue;
            CoastRules.Land land = RivalCities.land(level);
            Set<CityShape> may = planned ? BigCities.fitting(server, t.hall().dim(), at[0], at[1]) : Set.of();
            LOOKING.get().set(new Look(t.id(), seed, at, planned, CompletableFuture.supplyAsync(() -> planned ? CitySites.choose(land, at[0], at[1], seed, may::contains)
                    : DryLand.city(land, at[0], at[1], RivalCityLayout.maxFootprint(), DryLand.NEW_SHARE) ? Optional.of(CityGround.SQUARE) : Optional.<CityGround>empty(), Util.backgroundExecutor()).exceptionally(e -> Optional.empty())));
            return;
        }
    }

    private static boolean free(ServerLevel level, int[] at, int half) {
        String dim = level.dimension().location().toString();
        return RivalCities.apart(level.getServer(), dim, at[0], at[1], null, half, List.of()) && !RivalCities.waterBiome(level, at[0], at[1])
                && RivalCities.unclaimed(level.getServer(), RivalCityWorld.chunks(dim, at[0], at[1], half), null);
    }

    /** What a look came back with: a new city, if its spot is still free. */
    private static void found(ServerLevel level, Town t, Look look) {
        CityGround ground = look.ground().join().orElse(null);
        if (ground == null) return;
        MinecraftServer server = level.getServer();
        int half = look.planned() ? ground.reach(CitySize.CITY) : RivalCityLayout.maxFootprint();
        if (!free(level, look.at(), half) || EarlyCities.villageStarts(level, look.at()[0], look.at()[1], look.planned() ? BigCities.edge(ground) : RivalCities.VILLAGE_BUFFER)) return;
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = RivalCities.create(level, look.seed(), look.at(), data.rings().far().level(), WorldClock.day(server)).on(ground);
        data.put(c);
        if (BigCities.on() && !ground.planned()) data.settle(c.id());
        data.addFar(t.id(), c.id());
    }

    /** All the looks at once (RealmBench, tests): how long the server was at one at most, in nanoseconds. */
    static long forBench(MinecraftServer server, Town t) {
        long worst = 0;
        while (!done(server, t) || LOOKING.get().get() != null) {
            Look look = LOOKING.get().get();
            if (look != null) look.ground().join();
            long from = System.nanoTime();
            look(server, t);
            worst = Math.max(worst, System.nanoTime() - from);
        }
        ensure(server);
        return worst;
    }

    /** Finds them all at once (tests). */
    public static void forTestsFind(MinecraftServer server, Town t) {
        forBench(server, t);
    }
}
