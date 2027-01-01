package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.api.event.CityEvent;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.TownChests;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.core.civ.vehicle.PreachRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.NeoForge;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival cities in the world (rival-cities foundation design): each town's ring of rivals, their daily life, meeting
 * them, and the hooks the three routes use. Cities are records here; building them in the world comes next.
 */
public final class RivalCities {
    private RivalCities() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((WorldClockEvent.NewDay e) -> {
            if (dev.primordia.neoforge.util.SharedTestWorld.is(e.getServer())) newDay(e.getServer());
            else WorldClock.spread(dawn(e.getServer()));
        });
        Markets.register();
        WorldClock.every(200, RivalCities::ensureRings);
        WorldClock.every(1, RivalCities::searchOn);
        WorldClock.every(1, Castles::look);
        Conquest.register();
        WorldClock.everyPlayer(100, RivalCities::meet);
        TradeRoutes.register();
        Dealings.register();
        CityAsks.register();
        CityShoo.register();
        Listeners.register();
    }

    public static boolean enabled() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVALS);
    }

    // ---- who's who --------------------------------------------------------------------------------------------

    /**
     * The players who live in a town: its leader, and their teammates who lead no town of their own, unless an older
     * town of the team has them. Read through {@link Teams#membersWith}, so a server on scoreboard teams gets the same.
     */
    /** Tells every town that holds a city something about it. */
    /** Tells the town that holds a city, if any does. */
    public static void tellHolderOf(MinecraftServer server, UUID city, String key, Object... args) {
        RivalCityData.get(server).get(city).ifPresent(c -> tellHolder(server, c, key, args));
    }

    static void tellHolder(MinecraftServer server, RivalCity c, String key, Object... args) {
        for (CityStanding s : RivalCityData.get(server).standingsOf(c.id()))
            if (s.holds()) TownSavedData.get(server).get(s.town()).ifPresent(t -> Notify.eventAll(server, members(server, t), "town", key, args));
    }

    public static List<UUID> members(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        List<UUID> out = new ArrayList<>();
        out.add(t.leader());
        // Those with a saved home here, whether or not they are on the leader's team (civ.Residents).
        for (UUID r : dev.primordia.neoforge.civ.Residents.of(server, t)) if (!out.contains(r)) out.add(r);
        List<UUID> team = Teams.membersWith(server, t.leader());
        for (UUID m : team) if (data.ledBy(m).filter(o -> OLDEST.compare(o, t) < 0).isPresent()) return out; // an older town has the rest
        for (UUID m : team)
            if (!out.contains(m) && data.ledBy(m).isEmpty() && dev.primordia.neoforge.civ.Residents.saved(server, m).isEmpty()) out.add(m);
        return out;
    }

    /** Which of a team's towns its players who lead none, and chose none, live in: the oldest. */
    private static final java.util.Comparator<Town> OLDEST = java.util.Comparator.comparing(Town::foundedDay).thenComparing(Town::id);

    /**
     * The town a player belongs to, if any: the one they lead, else the one they have a saved home in, else the oldest
     * a teammate leads. Teammates may each lead a town; {@link #members} of a town are its leader, those with a saved
     * home there and, for the oldest, the teammates who lead none and chose none.
     */
    public static Optional<Town> townOf(MinecraftServer server, UUID player) {
        TownSavedData data = TownSavedData.get(server);
        return data.ledBy(player).or(() -> dev.primordia.neoforge.civ.Residents.saved(server, player))
                .or(() -> data.all().stream().filter(t -> Teams.allied(server, t.leader(), player)).min(OLDEST));
    }

    public static Optional<ServerLevel> level(MinecraftServer server, String dim) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(dim))));
    }

    // ---- the ring ---------------------------------------------------------------------------------------------

    /** town id → game time its ring is next filled, where the land had no room for all of it: a long look, not one for every 10 seconds. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> ringAfter = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.HashMap<>()); // memory-only: a retry timer, a restart just retries sooner

    static void ensureRings(MinecraftServer server) {
        if (!enabled() || dev.primordia.neoforge.util.SharedTestWorld.is(server)) return; // cities would land on other tests
        Races.tellMoved(server);
        long now = server.overworld().getGameTime();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (Stage.order(Stages.holdings(p).furthest()) >= Stage.order(Stage.CIVILIZATION)) Roles.Data.get(server).grew(p.getUUID());
        if (search.get().get() != null) return; // what comes next deals with whole rings
        for (Town t : TownSavedData.get(server).all()) {
            if (now >= ringAfter.get().getOrDefault(t.id(), 0L)) {
                RingSearch s = new RingSearch(t.id(), RivalCityData.get(server).stageAtlas(t.id()).isEmpty());
                if (!search(server, t, s)) {
                    search.get().set(s);
                    return;
                }
                searched(server, t);
            }
            WellspringWorld.ensure(server, t);
        }
        FreeCities.ensure(server);
        LowCities.ensure(server);
        Civilizations.ensure(server);
        FarCities.ensure(server);
        for (Town t : TownSavedData.get(server).all()) Castles.ensure(server, t);
    }

    /** The search that waits for land to be read, if any. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.concurrent.atomic.AtomicReference<RingSearch>> search =
            dev.primordia.neoforge.util.ServerScoped.of(java.util.concurrent.atomic.AtomicReference::new); // memory-only: a restart looks at the same spots again

    /** Goes on with the search as soon as its land is read, and with the rest of {@link #ensureRings} once the ring stands. */
    private static void searchOn(MinecraftServer server) {
        RingSearch s = search.get().get();
        if (s == null || !s.land.ready()) return;
        Optional<Town> t = TownSavedData.get(server).get(s.town);
        if (t.isPresent() && enabled()) {
            if (!search(server, t.get(), s)) return;
            searched(server, t.get());
        }
        search.get().set(null);
        ensureRings(server);
    }

    /** A ring that came out short isn't tried again for a day. */
    private static void searched(MinecraftServer server, Town t) {
        long there = RivalCityData.get(server).atlas(t.id()).stream().filter(id -> !FreeCities.is(server, id)).count();
        if (there < RivalCityRules.count(grown(server, t))) ringAfter.get().put(t.id(), server.overworld().getGameTime() + 24_000);
    }

    /** A town's ring as the game fills it: true once it is done (tests). */
    public static java.util.function.BooleanSupplier forTestsSearch(MinecraftServer server, Town town) {
        RingSearch s = new RingSearch(town.id(), RivalCityData.get(server).stageAtlas(town.id()).isEmpty());
        return () -> s.land.ready() && search(server, town, s);
    }

    public static int forTestsGrown(MinecraftServer server, Town t) { return grown(server, t); }

    /** Players of the town who have come to Civilization, its leader always among them. A friend still in an earlier stage doesn't make its Atlas longer. */
    static int grown(MinecraftServer server, Town t) {
        Roles.Data roles = Roles.Data.get(server);
        return (int) members(server, t).stream().filter(m -> m.equals(t.leader()) || roles.grown(m)).count();
    }

    /**
     * Fills a town's Atlas band by band: cities already in a band join it nearest first, and only the band's
     * shortfall is generated. The Atlas only grows (a member leaving never removes a city). The server waits for all of
     * it, which takes seconds for a new town: the game itself does it a spot at a time ({@link RingSearch}).
     */
    public static List<UUID> ensureRing(MinecraftServer server, Town town) {
        RingSearch s = search.get().get();
        if (s == null || !s.town.equals(town.id())) s = new RingSearch(town.id(), RivalCityData.get(server).stageAtlas(town.id()).isEmpty());
        s.land.wait = true;
        search(server, town, s);
        s.land.wait = false;
        return RivalCityData.get(server).atlas(town.id());
    }

    /** Fills a ring from where the search is, as far as its land is read. True once it is done. */
    private static boolean search(MinecraftServer server, Town town, RingSearch s) {
        try {
            fill(server, town, s);
            return true;
        } catch (dev.primordia.neoforge.util.LandReads.NotYet e) {
            return false;
        }
    }

    private static void fill(MinecraftServer server, Town town, RingSearch s) {
        BigCities.begin(server);
        RivalCityData data = RivalCityData.get(server);
        Optional<ServerLevel> lvl = level(server, town.hall().dim());
        if (lvl.isEmpty()) return;
        ServerLevel level = lvl.get();
        int want = RivalCityRules.count(grown(server, town));
        int[] quota = RivalCityRules.quota(want);
        dev.primordia.core.civ.rival.Rings rings = data.rings();
        int hx = town.hall().x(), hz = town.hall().z();
        long today = WorldClock.day(server);
        for (int b = s.band; b < quota.length; b++) {
            RivalCityRules.Band band = rings.bands().get(b);
            List<UUID> mine = data.stageAtlas(town.id());
            int have = 0;
            for (UUID id : mine) {
                var c = data.get(id);
                if (c.isPresent() && !FreeCities.is(server, id) && EarlyCities.band(server, c.get(), hx, hz).filter(band::equals).isPresent()) have++;
            }
            if (have >= quota[b]) continue;
            // Reuse cities already in this band, nearest first.
            List<RivalCity> near = new ArrayList<>();
            for (RivalCity c : data.all())
                if (c.dim().equals(town.hall().dim()) && !mine.contains(c.id()) && !data.isCharter(c.id()) && !FreeCities.is(server, c.id()) && !data.conquest(c.id())
                        && rings.at(c.distanceTo(hx, hz)).filter(band::equals).isPresent()) near.add(c);
            // The early villages first: they come together, so both must find their places free.
            near.sort(java.util.Comparator.<RivalCity, Boolean>comparing(c -> !EarlyCities.is(server, c.id())).thenComparingDouble(c -> c.distanceTo(hx, hz)));
            for (RivalCity c : near) {
                if (have >= quota[b]) break;
                if (data.atlas(town.id()).contains(c.id())) { have++; continue; } // it came with the other early village
                EarlyCities.adopted(server, c, band);
                data.addToAtlas(town.id(), c.id());
                EarlyCities.partner(server, town, c);
                have++;
            }
            // Generate the shortfall.
            boolean goesOn = b == s.band;
            for (int k = goesOn ? s.spot : 0, big = goesOn ? s.big : BigCities.LOOKS; have < quota[b] && k < (BigCities.on() ? 48 + quota[b] * BigCities.LOOKS : 48); k++) {
                s.at(b, k, big);
                int at = k;
                long seed = level.getSeed() ^ town.id().getMostSignificantBits() * 31 + b * 1_000_003L + k * 0x9E3779B97F4A7C15L;
                Optional<RivalCity> made = data.get(idOf(seed));
                if (made.isPresent()) { // never made over; one that stands outside the band it was made for still fills its place there
                    if (data.atlas(town.id()).contains(made.get().id()) && EarlyCities.band(server, made.get(), hx, hz).filter(band::equals).isEmpty()) have++;
                    continue;
                }
                Optional<Site> planned = BigCities.on() && big-- > 0 ? bigSite(server, level, town, seed, band, k, s) : Optional.empty();
                // While there are looks left a spot that only takes the square city is passed over for the next.
                if (planned.isEmpty() && BigCities.on() && big > 0) continue;
                Optional<Site> site = planned.or(() -> site(server, level, town, seed, band, at, s).map(xz -> new Site(xz, dev.primordia.core.civ.rival.CityGround.SQUARE)));
                if (site.isEmpty()) continue;
                RivalCity c = create(level, seed, site.get().xz(), band.level(), today).on(site.get().ground());
                if (s.first && b == 0) c = c.dealt( // a town that has its cities keeps them as they were dealt
                        dev.primordia.core.civ.rival.DealRules.trait(seed, data.stageAtlas(town.id()).stream().map(data::get).flatMap(Optional::stream).map(RivalCity::trait).toList()));
                data.put(c);
                if (BigCities.on() && !c.ground().planned()) data.settle(c.id());
                big = BigCities.LOOKS;
                data.addToAtlas(town.id(), c.id());
                have++;
            }
        }
    }

    /** Where a new city goes, and the plan it is laid on there. */
    record Site(int[] xz, dev.primordia.core.civ.rival.CityGround ground) {}

    /** The first spot near the k-th candidate in a band that there is room round for a city on a plan, and its plan; empty if its land takes none. */
    private static Optional<Site> bigSite(MinecraftServer server, ServerLevel level, Town town, long seed, RivalCityRules.Band band, int k, RingSearch s) {
        int[] first = RivalCityRules.candidate(seed, band, k, town.hall().x(), town.hall().z());
        for (int n = 0; n < 8; n++) {
            int[] xz = n == 0 ? first : RivalCityRules.resite(first, n);
            double d = Math.hypot(xz[0] - town.hall().x(), xz[1] - town.hall().z());
            if (!band.has(d) || !BigCities.roomy(server, level, town.hall().dim(), xz[0], xz[1], null, List.of())) continue;
            return BigCities.plan(server, level, town.hall().dim(), xz[0], xz[1], seed, s).map(g -> new Site(xz, g));
        }
        return Optional.empty();
    }

    /** A site for the k-th candidate in a band, or a nearby one within the resite range; empty if none fits. */
    static Optional<int[]> site(MinecraftServer server, ServerLevel level, Town town, long seed, RivalCityRules.Band band, int k, RingSearch s) {
        int[] first = RivalCityRules.candidate(seed, band, k, town.hall().x(), town.hall().z());
        for (int n = 0; n < 8; n++) {
            int[] xz = n == 0 ? first : RivalCityRules.resite(first, n);
            // A re-pick stays in its band, so distance keeps meaning difficulty.
            double d = Math.hypot(xz[0] - town.hall().x(), xz[1] - town.hall().z());
            if (!band.has(d)) continue;
            if (fits(level, town.hall().dim(), xz[0], xz[1], s)) return Optional.of(CoastRules.prefers(seed) ? byTheSea(level, town, band, xz, s) : xz);
        }
        return Optional.empty();
    }

    /** A site by the sea near {@code first} that fits as well, or {@code first} if there is none. */
    private static int[] byTheSea(ServerLevel level, Town town, RivalCityRules.Band band, int[] first, RingSearch s) {
        CoastRules.Land land = land(level);
        List<int[]> shores = s.land.ask(List.of("shores", first[0], first[1]), List.of(), () -> {
            List<int[]> all = new ArrayList<>();
            CoastRules.site(first, land, (x, z) -> {
                all.add(new int[] {x, z});
                return false;
            });
            return all;
        });
        for (int[] at : shores)
            if (band.has(Math.hypot(at[0] - town.hall().x(), at[1] - town.hall().z())) && fits(level, town.hall().dim(), at[0], at[1], s)) return at;
        return first;
    }

    /** As {@link #fits(MinecraftServer, ServerLevel, String, int, int)}, with the land read by a search. */
    private static boolean fits(ServerLevel level, String dim, int x, int z, RingSearch s) {
        int half = dev.primordia.core.civ.rival.RivalCityLayout.maxFootprint();
        if (!apart(level.getServer(), dim, x, z, null, half, List.of()) || waterBiome(level, x, z)
                || !unclaimed(level.getServer(), RivalCityWorld.chunks(dim, x, z, half), null) || nearVillage(level, x, z, VILLAGE_BUFFER)) return false;
        CoastRules.Land land = land(level);
        return s.land.ask(List.of("dry", x, z), false, () -> DryLand.city(land, x, z, half, DryLand.NEW_SHARE));
    }

    /** Blocks between the first looks for the surface, how far it lies over where the noise turns solid, and the density from which the game takes a column for solid ({@code NoiseChunk}). */
    private static final int ROUGH_STEP = 32, UNDER = 8;
    private static final double SOLID = 0.390625;

    /** The land as the world's noise makes it, before anything is built or loaded. */
    public static CoastRules.Land land(net.minecraft.world.level.chunk.ChunkGenerator gen, net.minecraft.world.level.levelgen.RandomState random,
                                       net.minecraft.world.level.LevelHeightAccessor heights) {
        return new CoastRules.Land() {
            @Override
            public boolean sea(int x, int z) {
                var b = gen.getBiomeSource().getNoiseBiome(x >> 2, seaLevel() >> 2, z >> 2, random.sampler());
                return b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN);
            }

            @Override
            public int ground(int x, int z) {
                return gen.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
            }

            @Override
            public int seaLevel() {
                return gen.getSeaLevel();
            }

            /** Ground at the water's level is dry land. Reading that one block takes a fraction of a whole column's time; air there may be a cave, so then the column tells. */
            @Override
            public boolean dry(int x, int z) {
                return gen instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator && random.router().finalDensity().compute(
                        new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, seaLevel() - 1, z)) > 0 || ground(x, z) >= seaLevel();
            }

            /** Where the noise turns solid before caves and peaks are cut into it, which is what the game itself reckons its water levels by. A whole column takes a hundred times as long. */
            @Override
            public int rough(int x, int z) {
                if (!(gen instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator)) return ground(x, z);
                var solid = random.router().initialDensityWithoutJaggedness();
                int high = heights.getMaxBuildHeight() - ROUGH_STEP, low = high;
                while (low > heights.getMinBuildHeight() && solid.compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, low, z)) <= SOLID) {
                    high = low;
                    low -= ROUGH_STEP;
                }
                while (high - low > 4) {
                    int mid = (high + low) / 2;
                    if (solid.compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, mid, z)) > SOLID) low = mid; else high = mid;
                }
                return high + UNDER;
            }

            @Override
            public boolean roughWet(int x, int z) {
                if (!(gen instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator)) return !dry(x, z);
                return rough(x, z) <= seaLevel() + UNDER && random.router().finalDensity().compute(
                        new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x, seaLevel() - 1, z)) <= 0;
            }

            @Override
            public boolean marsh(int x, int z) {
                var b = gen.getBiomeSource().getNoiseBiome(x >> 2, seaLevel() >> 2, z >> 2, random.sampler());
                return b.is(net.minecraft.world.level.biome.Biomes.SWAMP) || b.is(net.minecraft.world.level.biome.Biomes.MANGROVE_SWAMP);
            }
        };
    }

    /** The land of a level as its noise makes it. */
    public static CoastRules.Land land(ServerLevel level) {
        return land(level.getChunkSource().getGenerator(), level.getChunkSource().randomState(), level);
    }

    /** Whether a full-grown city would stand dry here, by the land's noise: no ground is loaded. */
    static boolean dry(ServerLevel level, int x, int z) {
        return dry(level, x, z, dev.primordia.core.civ.rival.RivalCityLayout.maxFootprint());
    }

    static boolean dry(ServerLevel level, int x, int z, int half) {
        return DryLand.city(land(level), x, z, half, DryLand.NEW_SHARE);
    }

    /** Ground near {@code x, z} for a place {@code half} its width, wider than cities were: dry, free, and as flat as can be had. None is loaded. */
    static Optional<int[]> wideSite(MinecraftServer server, ServerLevel level, String dim, int x, int z, UUID self, int half, List<int[]> failed, DryLand.Spot may) {
        CoastRules.Land land = land(level);
        int steep = dev.primordia.core.civ.rival.RivalCityLayout.WIDE_STEEP;
        return DryLand.flattest(x, z, failed, (a, b) -> may.at(a, b) && fits(server, level, dim, a, b, self, half), (a, b) -> DryLand.relief(land, a, b, half, steep),
                dev.primordia.core.civ.rival.RivalCityLayout.WIDE_FLAT, steep, dev.primordia.core.civ.rival.RivalCityLayout.WIDE_LOOKS);
    }

    /** Sites keep this far from a vanilla village and from a tribe's Totem (foundation design, research 8 fixes 2 and 5). */
    public static final int VILLAGE_BUFFER = 128, TOTEM_BUFFER = 32;

    static boolean fits(MinecraftServer server, ServerLevel level, String dim, int x, int z) {
        return fits(server, level, dim, x, z, null);
    }

    /**
     * Spaced from other cities, Town Halls, rival camps and Totems; dry, by the biome and the land's noise; no claim
     * on the ground a full-grown city would cover; not near a vanilla village. {@code self} is a city being moved.
     */
    static boolean fits(MinecraftServer server, ServerLevel level, String dim, int x, int z, UUID self) {
        return fits(server, level, dim, x, z, self, dev.primordia.core.civ.rival.RivalCityLayout.maxFootprint());
    }

    /** As above for a place {@code half} its width. */
    static boolean fits(MinecraftServer server, ServerLevel level, String dim, int x, int z, UUID self, int half) {
        if (!apart(server, dim, x, z, self, half, List.of()) || waterBiome(level, x, z)) return false;
        return unclaimed(server, RivalCityWorld.chunks(dim, x, z, half), self) && dry(level, x, z, half) && !nearVillage(level, x, z, VILLAGE_BUFFER);
    }

    /** Whether nobody else has a claim on any of these chunks. */
    static boolean unclaimed(MinecraftServer server, List<dev.primordia.core.claim.ChunkRef> chunks, UUID self) {
        var claim = Claims.map(server);
        for (var ch : chunks) if (claim.ownerAt(ch).filter(o -> self == null || !o.equals(RivalCityWorld.claimant(self))).isPresent()) return false;
        return true;
    }

    static boolean waterBiome(ServerLevel level, int x, int z) {
        Holder<Biome> biome = level.getBiome(new BlockPos(x, 64, z));
        return biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER);
    }

    /** Whether a place {@code half} its width keeps its distance here from every other: cities, Halls, camps, Totems. {@code more} are cities not on record yet, as {x, z, half}. */
    static boolean apart(MinecraftServer server, String dim, int x, int z, UUID self, int half, List<int[]> more) {
        List<int[]> cities = new ArrayList<>(more), halls = new ArrayList<>(), camps = new ArrayList<>();
        for (RivalCity c : RivalCityData.get(server).places()) if (c.dim().equals(dim) && !c.id().equals(self)) cities.add(new int[]{c.x(), c.z(), RivalCityData.get(server).half(c)});
        for (Town t : TownSavedData.get(server).all()) if (t.hall().dim().equals(dim)) halls.add(new int[]{t.hall().x(), t.hall().z()});
        for (RivalTribe r : RivalSavedData.get(server).all()) if (r.camp().dim().equals(dim)) camps.add(new int[]{r.camp().x(), r.camp().z()});
        if (!RivalCityRules.spaced(x, z, half, cities, halls, camps) || dev.primordia.neoforge.tribe.Villages.near(server, dim, x, z)) return false;
        for (var t : dev.primordia.neoforge.tribe.TribeSavedData.get(server).all())
            if (t.totem().dim().equals(dim) && Math.hypot(t.totem().x() - x, t.totem().z() - z) < TOTEM_BUFFER + half) return false;
        return true;
    }

    /** Whether a vanilla village starts within {@code reach} blocks (by structure placement; no ground is made). */
    static boolean nearVillage(ServerLevel level, int x, int z, int reach) {
        return EarlyCities.villageStarts(level, x, z, reach);
    }

    /**
     * For the Test menu only: a new city of its own, standing in the world within this city's reach, on the town's Atlas. It is put into a
     * civilization by itself, so the city it stands near is not of its own and could be set against it. The world's own cities are dealt
     * as they always were; this one is extra. Empty where no ground near enough would take one.
     */
    public static Optional<RivalCity> forTestsNeighbour(ServerLevel level, Town town, RivalCity near) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        long today = WorldClock.day(server);
        String dim = level.dimension().location().toString();
        for (int away : new int[]{420, 520, 340, 620, 260, 720}) {
            if (!dev.primordia.core.civ.rival.CityDealings.canRaid(Integer.MAX_VALUE, 0, data.rings().usual(away))) continue;
            for (int k = 0; k < 12; k++) {
                double turn = Math.PI * 2 * k / 12;
                int[] xz = {near.x() + (int) Math.round(Math.cos(turn) * away), near.z() + (int) Math.round(Math.sin(turn) * away)};
                long seed = level.getSeed() ^ town.id().getLeastSignificantBits() * 31 + away * 1_000_003L + k * 0x9E3779B97F4A7C15L + 0x7E57_BA26L;
                if (data.get(idOf(seed)).isPresent()) continue;
                RivalCity c = create(level, seed, xz, 1, today).on(dev.primordia.core.civ.rival.CityGround.SQUARE);
                if (!fits(server, level, dim, xz[0], xz[1], null, data.half(c))) continue;
                data.put(c);
                if (BigCities.on() && !c.ground().planned()) data.settle(c.id());
                data.addToAtlas(town.id(), c.id());
                Civilizations.ensure(server, List.of(c));
                Optional<RivalCity> stands = RivalCityWorld.buildNow(level, c.id());
                if (stands.isPresent()) return stands;
                // It found no ground after all: it stays on the Atlas as any city that isn't built yet, and the next place is tried.
            }
        }
        return Optional.empty();
    }

    static UUID idOf(long seed) {
        return new UUID(seed, seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
    }

    /** A new city: a wild species native to its site, its trait, name and starting state from the seed. */
    static RivalCity create(ServerLevel level, long seed, int[] xz, int ringLevel, long today) {
        Holder<Biome> biome = level.getBiome(new BlockPos(xz[0], 64, xz[1]));
        Genome body = people(level, biome, seed);
        RivalCityRules.Start start = RivalCityRules.start(ringLevel);
        UUID id = idOf(seed);
        BodyNeeds who = BodyNeeds.of(body, PartDataLoader.INSTANCE, dev.primordia.core.dwell.Dwelling.LAND, CityPeople.cold(biome));
        RivalCityRules.Board board = RivalCityRules.board(seed, today / RivalCityRules.WANTS_ROTATE, who.makes(local(biome)), dev.primordia.core.dwell.Dwelling.LAND, who);
        return new RivalCity(id, RivalCityRules.name(seed), body.id(), body.paint().base(), RivalCityRules.trait(seed),
                level.dimension().location().toString(), xz[0], RivalCity.UNPLACED, xz[1], ringLevel, ringLevel, start.citizens(),
                start.buildings(), start.stock(), 0, -1, board.wants(), board.speciality(), today, today, false);
    }

    /** A city's own species, drawn from its seed and the land it stands on, registered as a wild species. */
    public static Genome people(ServerLevel level, Holder<Biome> biome, long seed) {
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        Genome body = WildSpawns.designForCity(level, biomeId, biome, seed);
        SpeciesRegistry.get(level.getServer()).ensureWild(body, body.name());
        return body;
    }

    /**
     * Before 0.24.7 a city's people were one of its biome's four wild species, so two cities on the same kind of
     * land looked the same. A city that still shares its species with another city is given its own, once, the
     * first time it is shown; the first city of the pair keeps the old one. Its colour stays (its banners are up).
     */
    static Optional<RivalCity> ownPeople(ServerLevel level, RivalCity c) {
        if (LowCities.is(c)) return Optional.empty(); // no land's people
        RivalCityData data = RivalCityData.get(level.getServer());
        boolean shared = false;
        for (RivalCity o : data.all()) {
            if (o.id().equals(c.id())) break; // only cities ahead of it in the list make it the one to change
            if (o.species().equals(c.species())) { shared = true; break; }
        }
        if (!shared) return Optional.empty();
        Genome body = people(level, level.getBiome(new BlockPos(c.x(), c.y(), c.z())), c.id().getMostSignificantBits());
        if (body.id().equals(c.species())) return Optional.empty();
        RivalCity now = c.withSpecies(body.id());
        data.put(now);
        return Optional.of(now);
    }

    /** The goods a biome gives, which its city never wants and may sell. */
    public static List<String> local(Holder<Biome> b) {
        List<String> out = new ArrayList<>();
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_JUNGLE)) out.addAll(List.of("minecraft:oak_log", "minecraft:spruce_log"));
        if (b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.HAS_DESERT_PYRAMID) || b.is(BiomeTags.IS_BADLANDS)) out.addAll(List.of("minecraft:sand", "minecraft:clay_ball"));
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) out.addAll(List.of("minecraft:cobblestone", "minecraft:iron_ingot", "minecraft:coal"));
        if (b.is(BiomeTags.HAS_VILLAGE_PLAINS) || b.is(BiomeTags.HAS_VILLAGE_SAVANNA)) out.addAll(List.of("minecraft:wheat", "minecraft:leather", "minecraft:white_wool"));
        if (b.is(BiomeTags.IS_TAIGA)) out.add("minecraft:pumpkin");
        if (out.isEmpty()) out.add("minecraft:wheat");
        return out;
    }

    /** What a city makes: what the land round it gives, and what its people do ({@link BodyNeeds#makes}). */
    static List<String> landGoods(MinecraftServer server, RivalCity c) {
        if (LowCities.is(c)) return dev.primordia.core.civ.rival.LayerGoods.made(c.dwelling());
        return CityPeople.needs(server, c).makes(level(server, c.dim()).map(l -> local(l.getBiome(new BlockPos(c.x(), 64, c.z())))).orElse(List.of()));
    }

    // ---- meeting ----------------------------------------------------------------------------------------------

    /** A town member within {@link RivalCityRules#MEET_RANGE} of one of the town's cities meets it and visits it. */
    public static void meet(ServerPlayer p) {
        Optional<Town> town = townOf(p.server, p.getUUID());
        if (town.isEmpty()) return;
        RivalCityData data = RivalCityData.get(p.server);
        String dim = p.level().dimension().location().toString();
        // Other teams' towns: met the same way, and then shown on the Atlas.
        for (Town other : TownSavedData.get(p.server).all()) {
            if (other.id().equals(town.get().id()) || !other.hall().dim().equals(dim)) continue;
            double ox = p.getX() - other.hall().x(), oz = p.getZ() - other.hall().z();
            if (ox * ox + oz * oz <= (double) RivalCityRules.MEET_RANGE * RivalCityRules.MEET_RANGE && data.meetTown(town.get().id(), other.id()))
                Notify.event(p, "rival", "civ.rival_cities.have_come_upon_another", other.name());
        }
        long online = TownSavedData.get(p.server).onlineDays(town.get().id());
        Castles.meet(p, town.get(), online);
        for (UUID id : data.atlas(town.get().id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || !c.get().dim().equals(dim)) continue;
            if (!c.get().within(p.getX(), p.getZ(), RivalCityRules.MEET_RANGE)) continue;
            if (RivalCityWorld.missing(p.serverLevel(), c.get())) continue; // nobody to meet on bare ground
            CityStanding s = data.standing(id, town.get().id(), online);
            boolean first = !s.met();
            data.put(s.metNow().visited(online));
            if (!c.get().met()) data.put(c.get().metNow());
            if (first) {
                Notify.event(p, "rival", "civ.rival_cities.have_met", c.get().name(), c.get().trait().displayName, c.get().size().displayName.toLowerCase(), c.get().trait().description);
                EarlyCarts.remembered(p.server, c.get(), town.get());
                Civilizations.line(p.server, c.get(), town.get()).ifPresent(l -> Notify.news(p, Notify.Tone.NEWS, "civ.civilizations.met", l));
                NeoForge.EVENT_BUS.post(new CityEvent.Met(p.server, id, town.get().id()));
            }
        }
    }

    // ---- the day ----------------------------------------------------------------------------------------------

    /** A new day for every city, castle and town, all at once. */
    public static void newDay(MinecraftServer server) {
        dawn(server).forEach(Runnable::run);
    }

    /** The same as many small jobs, to be done in this order: a big world does a few each tick ({@link WorldClock#spread}). */
    static List<Runnable> dawn(MinecraftServer server) {
        List<Runnable> jobs = new ArrayList<>();
        if (!enabled()) return jobs;
        RivalCityData data = RivalCityData.get(server);
        long today = WorldClock.day(server);
        jobs.add(() -> AtlasLands.Data.get(server).prune(server));
        for (RivalCity c : data.all()) jobs.add(() -> data.get(c.id()).ifPresent(now -> cityDawn(server, now, today)));
        Castles.dawn(server, today, jobs);
        Markets.dawn(server, jobs);
        dev.primordia.neoforge.tribe.Villages.dawn(server, jobs);
        for (RivalCity c : data.all()) jobs.add(() -> Troubles.dawn(server, c.id())); // after everything that may cause or end one
        for (RivalCity c : data.all()) jobs.add(() -> Unrest.dawn(server, c.id())); // after what they have to eat and how safe they are
        for (Town t : TownSavedData.get(server).all()) jobs.add(() -> TownSavedData.get(server).get(t.id()).ifPresent(now -> townDawn(server, now)));
        jobs.add(() -> Fiefs.tidy(server));
        jobs.add(() -> FreeCities.newDay(server));
        jobs.add(() -> Doors.dawn(server));
        jobs.add(() -> Contest.newDay(server));
        jobs.add(() -> RivalMoves.dawn(server));
        jobs.add(() -> dev.primordia.neoforge.civ.war.TownWars.newDay(server));
        RivalActs.dawn(server, jobs);
        jobs.add(() -> dev.primordia.neoforge.civ.act.GrandActs.newDay(server));
        jobs.add(() -> WellspringWorld.newDay(server));
        dev.primordia.neoforge.civ.road.RivalRoads.dawn(server, jobs); // civilizations, Merchants and partners pave their roads (docs/roads.md)
        return jobs;
    }

    private static void cityDawn(MinecraftServer server, RivalCity c, long today) {
        RivalCityData data = RivalCityData.get(server);
        boolean shutIn = dev.primordia.neoforge.civ.war.Sieges.shutIn(server, c.id());
        RivalCity next = dev.primordia.neoforge.civ.act.GrandActs.calm(server, c.id()) || EarlyCities.asleep(server, c.id()) ? c.withLastDay(today) : dev.primordia.neoforge.civ.war.CityTroops.dawn(server, RivalCityRules.catchUp(c, today, shutIn, dev.primordia.neoforge.tribe.Villages.share(server, c.id()), Markets.fed(server, c), Safety.of(server, c), RivalActs.mostLevel(server, c)), today - c.lastDay());
        if (today - next.wantsDay() >= RivalCityRules.WANTS_ROTATE) {
            List<String> local = landGoods(server, c);
            long seed = c.id().getMostSignificantBits();
            RivalCityRules.Board b = RivalCityRules.board(seed, today / RivalCityRules.WANTS_ROTATE, local, c.dwelling(), CityPeople.needs(server, c));
            next = next.withWants(b.wants(), b.speciality(), today);
        }
        double safe = Safety.of(server, c);
        RealmBench.note("city safety", safe);
        if (safe < dev.primordia.core.civ.rival.CitySafety.UNEASY) RealmBench.note("city safety, " + dev.primordia.core.civ.rival.CitySafety.band(safe), safe);
        if (RealmBench.asked() && safe < dev.primordia.core.civ.rival.CitySafety.UNSAFE) RealmBench.note("city safety under 40: " + Safety.why(server, c), safe);
        if (!next.equals(c)) data.put(next);
        Races.tidy(server, c.id());
        data.evenOut(next, today);
        dev.primordia.neoforge.civ.war.Sieges.dayOver(server, next, shutIn);
    }

    private static void townDawn(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        dev.primordia.neoforge.civ.BodyGoods.dawn(server, t); // before the crews, who may sell it the same day
        TradeRoutes.crews(server, t);
        dev.primordia.neoforge.civ.road.Roads.dawn(server, t); // the Earthworks crew paves on (roads design)
        long online = towns.onlineDays(t.id());
        int money = 0;
        java.util.Set<UUID> drifted = new java.util.HashSet<>(); // each nation once, however many of its cities the town knows
        for (UUID id : data.citiesOf(t.id())) {
            Optional<RivalCity> c = data.get(id);
            Optional<CityStanding> s0 = data.existing(id, t.id());
            if (c.isEmpty() || s0.isEmpty()) continue;
            CityStanding s = dev.primordia.core.civ.rival.CityDealings.pausedDay(s0.get(), online);
            if (drifted.add(Opinions.nation(server, id))) driftRelation(server, c.get(), t);
            CityStanding after = keep(server, c.get(), t, s, online).after();
            if (after != s) {
                keepBars(data, after);
                if (s.holds() && !after.holds()) left(server, c.get(), t, "it rebelled", null, null);
                else if (s.loyalty() > RivalCityRules.RESTLESS && after.loyalty() <= RivalCityRules.RESTLESS && after.held().filter(h -> h.kind() == HeldKind.OCCUPIED).isPresent())
                    Notify.eventAll(server, members(server, t), "town", "civ.garrison.restless", c.get().name(), dev.primordia.core.civ.war.HeldRules.needs(c.get().citizens()));
            }
            if (after.holds() && !c.get().castle()) CityPlanning.governorBuilds(server, c.get(), t, after, online);
            if (after.holds()) money += Fiefs.dawn(server, t, id, payTribute(server, c.get(), t, after.held().orElseThrow(), online), dev.primordia.neoforge.civ.Moods.payWithoutParty(server, t));
        }
        Money.earnFund(server, t.id(), dev.primordia.core.civ.TownIncome.paid(money, dev.primordia.neoforge.civ.Moods.payWithoutParty(server, t)), MoneyRules.HELD_CITIES);
        mopUp(server, t);
        Dealings.dawn(server, t);
        dev.primordia.neoforge.civ.Union.dawn(server, t);
    }

    static void driftRelation(MinecraftServer server, RivalCity c, Town t) {
        int d = RivalCityRules.drift(Opinions.of(server, c.id(), t.id()));
        if (d != 0) Opinions.change(server, c.id(), t.id(), d);
    }

    /**
     * What a city's day with a town does to its loyalty, and the parts of it: what a visit gives, what guards or a governor
     * who keep order do (never both; a hero who governs adds to it), the quiet ways of its people, how what the town placed there suits them,
     * and what it costs that it isn't safe ({@link Safety}).
     */
    record Keep(CityStanding after, boolean visited, int guards, int governor, int ways, int placed, int unsafe) {}

    static Keep keep(MinecraftServer server, RivalCity c, Town t, CityStanding s, long online) {
        boolean visited = s.lastVisitDay() >= online;
        boolean route = online - s.progress("trade", "lastDelivery") < RivalCityRules.PARTNER_CUT_DAYS;
        boolean guarded = s.held().map(h -> h.kind() == HeldKind.OCCUPIED).orElse(false)
                && dev.primordia.neoforge.civ.war.GuardPosts.manned(server, t, RivalCityWorld.claimant(c.id())) >= RivalCityRules.GUARDS_TO_HOLD;
        boolean governed = Governors.governed(s, online);
        int order = dev.primordia.core.civ.rival.GovernorRules.upkeep(guarded, governed, true), guards = guarded ? Math.min(order, RivalCityRules.GUARDED) : 0;
        int ways = s.holds() && order > 0 ? dev.primordia.core.civ.rival.CityWays.peace(c.trait()) : 0;
        int placed = s.holds() ? CityPlanning.mood(server, c) : 0; // how what you placed there suits its people
        int hero = governed ? Heroes.loyalty(server, t, c.id()) : 0;
        int upkeep = order + hero + ways + placed;
        String words = governed && upkeep > (guarded ? RivalCityRules.GUARDED : 0) ? "your governor keeps order" : "your guards keep order";
        CityStanding after = RivalCityRules.onlineDay(s, online, visited, route, upkeep, words);
        int unsafe = c.castle() ? 0 : s.held().map(h -> dev.primordia.core.civ.rival.CitySafety.loyalty(Safety.of(server, c), h.kind(), online - h.since())).orElse(0);
        if (after != s && unsafe != 0) after = after.withLoyalty(after.loyalty() + unsafe).logged(online, unsafe, "it isn't safe there", false);
        // A garrison only stops the rising: it never lifts the loyalty. It is asked again every day.
        if (after != s && RivalCityRules.ready(after) && !dev.primordia.neoforge.civ.war.HeldCities.kept(server, c, t) && RivalCityRules.rises(c.id(), t.id(), online))
            after = RivalCityRules.rebelled(after, online);
        return new Keep(after, visited, guards, order - guards + hero, ways, placed, unsafe);
    }

    /** What a held city's day would make of it, for the tests. */
    public static CityStanding forTestsKeep(MinecraftServer server, RivalCity c, Town t, CityStanding s, long online) {
        return keep(server, c, t, s, online).after();
    }

    /** A held city's day: goods into the town's stores. Returns the money it pays, before the town's mood. */
    static int payTribute(MinecraftServer server, RivalCity c, Town t, CityStanding.Held h, long online) {
        if (c.castle()) return pays(server, c, t, RivalCityData.get(server).existing(c.id(), t.id()).orElseThrow(), online); // its tribes feed it, and it makes nothing to send
        RivalCityData data = RivalCityData.get(server);
        int over = over(server, t);
        // A Charter city is the town's own: it never counts toward the cap, nor takes the over-cap cut.
        Map<Resource, Long> pay = RivalCityRules.tribute(h.kind(), c.level(), online - h.since(), h.kind() == HeldKind.CHARTERED ? 0 : over);
        CityStanding s = data.existing(c.id(), t.id()).orElseThrow();
        pay = dev.primordia.core.civ.rival.CityWays.tribute(pay, c.trait());
        double works = dev.primordia.core.civ.rival.CityRuins.pay(CityLooks.standing(server, c)); // a wrecked city earns less until it is rebuilt
        if (works < 1) { pay = new java.util.EnumMap<>(pay); pay.replaceAll((r, n) -> Math.round(n * works)); }
        var split = dev.primordia.core.civ.rival.GovernorRules.split(pay, Governors.focus(s), Governors.governed(s, online));
        for (var e : split.town().entrySet()) dev.primordia.neoforge.civ.TownStores.add(server, t.id(), e.getKey(), e.getValue(), dev.primordia.core.money.MoneyRules.HELD_CITIES);
        for (var e : split.city().entrySet()) payStock(server, c.id(), e.getKey(), e.getValue());
        return pays(server, c, t, s, online);
    }

    /** How many cities a town holds past the most that pay in full. */
    private static int over(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        int held = 0;
        for (UUID id : data.atlas(t.id())) if (data.existing(id, t.id()).map(CityStanding::holds).orElse(false)) held++;
        return Math.max(0, held - RivalCityRules.wonCap(TownChests.players(server, t.id())));
    }

    /** The money a held city pays a day, before the town's mood. */
    static int pays(MinecraftServer server, RivalCity c, Town t, CityStanding s, long online) {
        CityStanding.Held h = s.held().orElseThrow();
        if (c.castle()) return dev.primordia.core.civ.CivTuning.money((int) Math.round(RivalCityRules.CASTLE_PAYS * dev.primordia.core.civ.rival.CityRuins.pay(CityLooks.standing(server, c))));
        double works = dev.primordia.core.civ.rival.CityRuins.pay(CityLooks.standing(server, c)), ways = dev.primordia.core.civ.TownIncome.ways(c.trait() == RivalTrait.MERCHANT,
                Governors.governed(s, online) && Governors.focus(s) == dev.primordia.core.civ.rival.GovernorRules.Focus.TRADE);
        double hero = 1 + (Governors.governed(s, online) ? Heroes.income(server, t, c.id()) : 0);
        return (int) Math.round(RivalCityRules.pays(s.loyalty()) * dev.primordia.core.civ.rival.CitySafety.income(Safety.of(server, c)) * hero * works * ways * dev.primordia.core.civ.TownIncome.city(h.kind(), CityPlanning.base(server, c), online - h.since(), h.kind() == HeldKind.CHARTERED ? 0 : over(server, t)));
    }

    /** What all of a town's cities will pay at the next dawn if nothing changes, before its mood. */
    public static int pay(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        int sum = 0;
        for (UUID id : data.citiesOf(t.id())) {
            Optional<RivalCity> c = data.get(id);
            Optional<CityStanding> s = data.existing(id, t.id()).filter(CityStanding::holds);
            if (c.isPresent() && s.isPresent()) sum += Fiefs.left(server, t, id, pays(server, c.get(), t, s.get(), online));
        }
        return sum;
    }

    /**
     * Surrender (research 8): at three quarters of a town's Atlas held, the cities it never attacked and that no other town
     * stands by hand themselves over after 2 online days, marked with the route the town has used most.
     */
    static void mopUp(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> atlas = new ArrayList<>(data.stageAtlas(t.id()));
        atlas.removeIf(id -> FreeCities.is(server, id));
        if (atlas.isEmpty()) return;
        long online = TownSavedData.get(server).onlineDays(t.id());
        int held = 0;
        for (UUID id : atlas) if (data.existing(id, t.id()).map(CityStanding::holds).orElse(false)) held++;
        Optional<long[]> started = data.mopUp(t.id());
        int threshold = started.map(v -> (int) v[1]).orElse((int) Math.ceil(atlas.size() * 0.75));
        if (held < threshold) { if (started.isPresent()) data.setMopUp(t.id(), null); return; }
        if (started.isEmpty()) { data.setMopUp(t.id(), new long[]{online, threshold}); return; }
        if (online - started.get()[0] < 2) return;
        for (UUID id : atlas) {
            CityStanding s = data.standing(id, t.id(), online);
            if (s.holds() || s.attacked() || heldByAnother(server, id, t.id()) || Dealings.hasAlly(server, id, t.id())) continue;
            if (join(server, id, t.id(), HeldKind.JOINED, Math.max(s.footing(), RivalCityRules.FORCE_JOIN))) Dealings.surrendered(server, id, t);
        }
    }

    public static void forTestsMopUp(MinecraftServer server, Town t) {
        mopUp(server, t);
    }

    // ---- hooks for the routes -----------------------------------------------------------------------------------

    /** The relation shown for a town: the ledger meter plus the standing modifiers. */
    public static int relation(MinecraftServer server, RivalCity c, Town t) {
        return dev.primordia.neoforge.civ.act.GrandActs.relation(server, c.id(), t.id(), trueRelation(server, c, t));
    }

    /** How it feels about the town and why, for the face's tooltip ({@link dev.primordia.core.civ.rival.AtlasView#feeling}). */
    public static List<String> feeling(MinecraftServer server, RivalCity c, Town t) {
        return dev.primordia.core.civ.rival.AtlasView.feeling(relation(server, c, t),
                Opinions.of(server, c.id(), t.id()), standing(server, c, t));
    }

    /** What it thinks of the town beneath a Good Word: a pact, which outlasts one, goes by this. */
    static int trueRelation(MinecraftServer server, RivalCity c, Town t) {
        int meter = Opinions.of(server, c.id(), t.id());
        return RivalCityRules.relation(meter, standing(server, c, t));
    }

    /** The trait a city's Standing goes by: its nation's, so of the capital, as a nation thinks as one ({@link Opinions}). A city the town holds goes by its own. */
    private static dev.primordia.core.civ.rival.RivalTrait nature(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        if (data.existing(c.id(), t.id()).filter(CityStanding::holds).isPresent()) return c.trait();
        return data.get(Civilizations.seat(server, Civilizations.lordly(server, c.id()))).map(RivalCity::trait).orElse(c.trait());
    }

    /** The standing modifiers that apply to a town now. */
    public static List<RivalCityRules.Modifier> standing(MinecraftServer server, RivalCity c, Town t) {
        boolean near = false;
        for (var post : TownSavedData.get(server).posts(t.id()))
            if (post.dim().equals(c.dim()) && c.within(post.x(), post.z(), RivalCityRules.CLAIM_NEAR)) near = true;
        List<RivalCityRules.Modifier> out = RivalCityRules.standing(nature(server, c, t), near);
        int cities = RivalMinds.enabled() ? RivalMinds.held(server, t) : 0, resent = RivalMinds.resentment(server, t);
        if (resent != 0 && !RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false))
            {
            int springs = RivalMinds.springs(server, t);
            out.add(new RivalCityRules.Modifier("You hold " + (cities == 1 ? "a city" : cities + " cities") + (springs == 0 ? "" : springs == 1 ? " and a wellspring" : " and " + springs + " wellsprings"), resent));
        }
        CityChain.modifier(server, c, t).ifPresent(out::add);
        out.addAll(Demands.modifiers(server, c, t));
        TownNames.modifier(server, c, t).ifPresent(out::add);
        int without = RivalCityRules.relation(Opinions.of(server, c.id(), t.id()), out);
        Offers.sharedEnemy(server, c, t, without).ifPresent(o -> out.add(RivalCityRules.sharedEnemy(o.name())));
        return out;
    }

    /**
     * Whether another town holds this city, which closes every route to it (trade, influence, mop-up). War opens it only
     * to the siege of a war declared for it ({@code war.TownWars.cityWar}), whose winner first makes the holder leave.
     */
    public static boolean heldByAnother(MinecraftServer server, UUID city, UUID town) {
        return holder(server, city).filter(h -> !h.equals(town)).isPresent();
    }

    /** The town that holds this city, if one does. */
    public static Optional<UUID> holder(MinecraftServer server, UUID city) {
        for (CityStanding s : RivalCityData.get(server).standingsOf(city)) if (s.holds()) return Optional.of(s.town());
        return Optional.empty();
    }

    static boolean seatFree(MinecraftServer server, UUID city) {
        for (CityStanding s : RivalCityData.get(server).standingsOf(city)) if (s.held().map(CityStanding.Held::seat).orElse(false)) return false;
        return true;
    }

    /** Whether the city can't join this town however well it stands there: a free city, one another town holds, or one a rival city took in. */
    static boolean closed(MinecraftServer server, UUID city, UUID town) {
        return FreeCities.is(server, city) || heldByAnother(server, city, town) || RivalActs.absorbedAway(server, city, town)
                || ConquestTowns.refusal(server, town, city).isPresent();
    }

    /**
     * A change from a route, tagged by its source: to the loyalty of a city the town holds, else to the source's bar
     * ({@link RivalCityRules#addLoyalty}). Returns the change applied.
     */
    public static int addLoyalty(MinecraftServer server, UUID city, UUID town, int amount, LoyaltySource source) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city);
        Optional<Town> t = TownSavedData.get(server).get(town);
        if (c.isEmpty() || t.isEmpty()) return 0;
        return add(server, c.get(), t.get(), amount * CityRace.POINT, source);
    }

    /** {@link #addLoyalty} of an amount in hundredths of a point. Nothing if the town's ally leads there: allies don't pull each other down. */
    static int add(MinecraftServer server, RivalCity c, Town t, int hundredths, LoyaltySource source) {
        RivalCityData data = RivalCityData.get(server);
        UUID city = c.id(), town = t.id();
        long online = TownSavedData.get(server).onlineDays(town);
        CityStanding s = data.standing(city, town, online);
        if (hundredths > 0 && !s.holds() && Races.leadsAnAlly(server, c, source.bar, town, true)) return 0;
        if (hundredths > 0 && !s.holds() && source.bar == Bar.TRADE && dev.primordia.neoforge.civ.act.GrandActs.paidOff(server, city, town)) return 0; // another town's Fat Purse
        // Courting a city another town holds: each bar stops at the challenge cap (rival multiplayer design, step 6).
        int most = !s.holds() && Contest.courtingHeld(server, city, town) ? dev.primordia.core.civ.rival.ContestRules.CHALLENGE_CAP : RivalCityRules.JOIN;
        RivalCityRules.Applied a = RivalCityRules.add(s, data.race(city), hundredths, source, relation(server, c, t), most,
                closed(server, city, town), seatFree(server, city), online);
        data.setRace(city, a.race());
        data.put(a.standing());
        a.passed().ifPresent(was -> Races.passed(server, city, source.bar, was, town));
        if (a.delta() != 0)
            NeoForge.EVENT_BUS.post(new CityEvent.LoyaltyChanged(server, city, town, a.delta(),
                    s.holds() || a.joined() ? a.standing().loyalty() : a.standing().bar(source.bar), source.name(), s.holds() ? "" : source.bar.name()));
        if (a.joined()) {
            joined(server, c, t, a.standing().held().orElseThrow().kind());
            if (a.standing().held().orElseThrow().kind() == HeldKind.OCCUPIED) CityLooks.wreck(server, city);
        }
        if (a.forSale()) Notify.eventAll(server, members(server, t), "town", "civ.trade_deals.for_sale", c.name());
        return a.delta();
    }

    /** How far a storm's Force moves at once, in points: each step is a line on the city's card. */
    private static final int STORM_STEP = 5;

    /**
     * A town storms a city: its Force rises to {@code points} and never falls while it does. It stops a point short of full, since the storm
     * itself takes the city. What it had from the city's tribes counts, and above that nothing moves until the storm has come so far.
     */
    public static void storms(MinecraftServer server, RivalCity c, Town t, int points) {
        CityRace race = RivalCityData.get(server).race(c.id());
        int at = race.at(Bar.FORCE, t.id()), to = Math.min(points, RivalCityRules.JOIN - 1) * CityRace.POINT;
        if (to >= at + STORM_STEP * CityRace.POINT || to > at && points >= RivalCityRules.JOIN)
            add(server, c, t, to - at + race.lead(Bar.FORCE).filter(l -> !l.who().equals(t.id())).map(CityRace.Lead::at).orElse(0), LoyaltySource.SIEGE); // whoever else leads falls back first
    }

    /** The storm is beaten off or called off: the town's Force falls back to what the city's tribes gave it. */
    public static void stormOver(MinecraftServer server, UUID city, UUID town) {
        RivalCity c = RivalCityData.get(server).get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (c == null || t == null) return;
        double share = dev.primordia.neoforge.tribe.Pledges.share(server, city, town, Bar.FORCE);
        int at = RivalCityData.get(server).race(city).at(Bar.FORCE, town), keeps = (int) Math.round(share * dev.primordia.core.civ.CivTuning.now().bars().tribes() * CityRace.POINT);
        if (at > keeps) add(server, c, t, keeps - at, LoyaltySource.SIEGE);
    }

    /** How many cities a town holds, its first town not counted. */
    public static int held(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return (int) data.atlas(t.id()).stream().filter(id -> data.existing(id, t.id()).map(CityStanding::holds).orElse(false)).count();
    }

    /** How far the Influence bar of a town that doesn't hold a city can go now. */
    public static int influenceCap(MinecraftServer server, RivalCity c, Town t) {
        int cap = relation(server, c, t) <= RivalCityRules.HOSTILE ? RivalCityRules.HOSTILE_LOYALTY_CAP : RivalCityRules.JOIN;
        return Contest.courtingHeld(server, c.id(), t.id()) ? Math.min(cap, dev.primordia.core.civ.rival.ContestRules.CHALLENGE_CAP) : cap;
    }

    /**
     * A tick of preaching, or of drifting back: the town has {@code swayed} hundredths of a citizen there now, and its Influence
     * bar moves by the points between. A full bar wins the city as any other gain of Influence does. Returns whether it did.
     */
    public static boolean preached(MinecraftServer server, UUID city, UUID town, int swayed) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElse(null);
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (c == null || t == null) return false;
        long online = TownSavedData.get(server).onlineDays(town);
        CityStanding s = data.standing(city, town, online);
        CityRace race = data.race(city);
        int had = race.at(Bar.SWAY, town), kept = s.progress(PreachRules.ROUTE, PreachRules.SWAYED), was = PreachRules.left(kept, had, c.citizens());
        if (s.holds() || kept == swayed && was == kept) return false;
        int by = PreachRules.exact(swayed, c.citizens()) - PreachRules.exact(was, c.citizens());
        if (by > 0 && Races.leadsAnAlly(server, c, Bar.SWAY, town, false)) return false;
        CityRace.Push push = race.push(Bar.SWAY, town, by, influenceCap(server, c, t) * CityRace.POINT);
        CityRace after = by < 0 ? race.fall(Bar.SWAY, town, -by) : push.race();
        int bar = s.bar(Bar.SWAY), now = after.at(Bar.SWAY, town) / CityRace.POINT;
        // Those won over while somebody else still leads only took from what the other had: none of them are the town's to lose.
        int mine = PreachRules.left(swayed, after.at(Bar.SWAY, town), c.citizens());
        CityStanding next = s.withProgress(PreachRules.ROUTE, PreachRules.SWAYED, mine);
        if (now != bar) next = next.tallied(online, now - bar, now > bar ? LoyaltySource.PREACHING.words : "preached to, and drifted back", false);
        boolean joins = now >= RivalCityRules.JOIN && !closed(server, city, town);
        if (joins) next = next.withProgress(PreachRules.ROUTE, PreachRules.SWAYED, 0)
                .won(new CityStanding.Held(HeldKind.KINDRED, online, seatFree(server, city), true), RivalCityRules.JOIN);
        // Each citizen won over makes the city think less of the town, as in Spore. One that drifts back changes nothing.
        int cost = joins ? 0 : Math.max(0, swayed / 100 - was / 100) * RivalCityRules.PREACHED;
        if (cost != 0) {
            Opinions.change(server, city, town, cost);
            next = next.tallied(online, cost, "you won its people over", true);
        }
        data.setRace(city, joins ? CityRace.NONE : after);
        data.put(next);
        if (!joins) push.passed().ifPresent(p -> Races.passed(server, city, Bar.SWAY, p, town));
        if (now != bar) NeoForge.EVENT_BUS.post(new CityEvent.LoyaltyChanged(server, city, town, now - bar, joins ? next.loyalty() : now, LoyaltySource.PREACHING.name(), joins ? "" : Bar.SWAY.name()));
        if (joins) joined(server, c, t, HeldKind.KINDRED);
        return joins;
    }

    /** An event change to the relation meter, logged for the card. */
    public static void addRelation(MinecraftServer server, UUID of, UUID town, int amount, String reason) {
        UUID city = dev.primordia.neoforge.civ.war.Clans.place(server, of); // of a lord without a city, whoever they serve
        Opinions.change(server, city, town, amount);
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        data.put(data.standing(city, town, online).logged(online, amount, reason, true));
    }

    /** A deed of its own people wins a town so much: more with its leader's Befriending, while they are on. Returns how much it was. */
    public static int warm(MinecraftServer server, UUID city, UUID town, int amount, String reason) {
        int by = PartySkills.warmth(TownSavedData.get(server).get(town).map(t -> server.getPlayerList().getPlayer(t.leader())).orElse(null), amount);
        addRelation(server, city, town, by, reason);
        return by;
    }

    /** Sets how a town stands with a city outright: its loyalty if the town holds it, else its fullest bar. */
    public static void setLoyalty(MinecraftServer server, UUID city, UUID town, int loyalty, String reason) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        CityStanding s = data.standing(city, town, online);
        if (s.holds()) data.put(s.withLoyalty(loyalty).logged(online, loyalty - s.footing(), reason, false));
        else setBar(server, city, town, s.bars().lead(), loyalty, reason);
    }

    /** Sets one bar of a town outright, whoever led it, or its loyalty if it holds the city. */
    public static void setBar(MinecraftServer server, UUID city, UUID town, Bar bar, int value, String reason) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        CityStanding s = data.standing(city, town, online);
        if (s.holds()) setLoyalty(server, city, town, value, reason);
        else {
            CityRace race = data.race(city);
            if (value > 0 || race.at(bar, town) > 0) data.setRace(city, race.set(bar, town, value * CityRace.POINT));
            data.put(s.logged(online, value - s.bar(bar), reason, false));
        }
    }

    /** The city joins the town as {@code kind}, at {@code loyalty}. Refused while another town holds it. */
    public static boolean join(MinecraftServer server, UUID city, UUID town, HeldKind kind, int loyalty) {
        if (closed(server, city, town)) return false;
        RivalActs.Data.get(server).free(city); // a city that joins its absorber's holder answers to the town now
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city);
        Optional<Town> t = TownSavedData.get(server).get(town);
        if (c.isEmpty() || t.isEmpty()) return false;
        long online = TownSavedData.get(server).onlineDays(town);
        CityStanding s = data.standing(city, town, online);
        if (s.holds()) return false;
        data.setRace(city, CityRace.NONE);
        data.put(s.won(new CityStanding.Held(kind, online, seatFree(server, city), true), loyalty));
        joined(server, c.get(), t.get(), kind);
        return true;
    }

    /** The town no longer holds the city; {@code left} stays in the bar it was won by. The seat passes on. */
    public static void leave(MinecraftServer server, UUID city, UUID town, int left, String why) {
        leave(server, city, town, left, why, null, null);
    }

    /** The same, to the nation {@code by} ({@link Races#nation}), which took it by {@code way}. */
    public static void leave(MinecraftServer server, UUID city, UUID town, int left, String why, @Nullable UUID by, @Nullable Bar way) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city);
        Optional<Town> t = TownSavedData.get(server).get(town);
        Optional<CityStanding> s = data.existing(city, town);
        if (c.isEmpty() || t.isEmpty() || s.isEmpty() || !s.get().holds()) return;
        long online = TownSavedData.get(server).onlineDays(town);
        keepBars(data, s.get().released(left).logged(online, 0, why, false));
        left(server, c.get(), t.get(), why, by, way);
    }

    /** Keeps a standing whose own bars a day or a release changed: they go into the race wherever nobody else is further. */
    private static void keepBars(RivalCityData data, CityStanding s) {
        CityRace race = data.race(s.city());
        for (Bar b : Bar.values()) {
            int at = s.bar(b) * CityRace.POINT, had = race.at(b, s.town());
            if (s.bar(b) == had / CityRace.POINT || had == 0 && race.lead(b).filter(l -> l.at() >= at).isPresent()) continue;
            race = race.set(b, s.town(), at);
        }
        data.setRace(s.city(), race);
        data.put(s);
    }

    /** Takes up to {@code n} of a good from the city's stockpile (a siege's fifth, a Merchant's pay-off). Returns what was taken. */
    public static long takeStock(MinecraftServer server, UUID city, Resource r, long n) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> c = data.get(city);
        if (c.isEmpty()) return 0;
        long take = Math.min(n, c.get().amount(r));
        if (take > 0) data.put(c.get().withStock(c.get().stock().add(r, -take)));
        return take;
    }

    /** Adds to the city's stockpile. */
    public static void payStock(MinecraftServer server, UUID city, Resource r, long n) {
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> data.put(c.withStock(c.stock().add(r, n))));
    }

    /** The city lost a siege, and who fell is written down already: it recovers by its next actions. */
    public static void beaten(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> data.put(c.beaten(WorldClock.day(server))));
    }

    /** The city lost a fight: guards down until a day, and it recovers by its next actions. */
    public static void defeated(MinecraftServer server, UUID city, int guardsDown, long downUntil) {
        RivalCityData data = RivalCityData.get(server);
        long today = WorldClock.day(server);
        data.get(city).ifPresent(c -> data.put(c.withHurt(guardsDown, downUntil, today).beaten(today)));
    }

    /** A route's own progress number for a town and city. */
    public static int progress(MinecraftServer server, UUID city, UUID town, String route, String key) {
        return RivalCityData.get(server).existing(city, town).map(s -> s.progress(route, key)).orElse(0);
    }

    public static void putProgress(MinecraftServer server, UUID city, UUID town, String route, String key, int value) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        data.put(data.standing(city, town, online).withProgress(route, key, value));
    }

    /** Marks the town as having attacked the city (it can't join by the mop-up rule). */
    public static void attacked(MinecraftServer server, UUID city, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        data.put(data.standing(city, town, online).attackedNow());
        putProgress(server, city, town, STRUCK, STRUCK, (int) WorldClock.day(server) + 1);
        Dealings.attacked(server, city, town);
    }

    /** What {@link #struck} keeps its day under. */
    private static final String STRUCK = "struck";

    /** Whether the town raided or besieged this city within so many dawns. */
    public static boolean struck(MinecraftServer server, UUID city, UUID town, int within) {
        int kept = progress(server, city, town, STRUCK, STRUCK);
        return kept > 0 && WorldClock.day(server) <= kept - 1 + within;
    }

    /** No visitors come to the town until this online day (after a siege). */
    public static void noVisitorsUntil(MinecraftServer server, UUID city, UUID town, long onlineDay) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(town);
        data.put(data.standing(city, town, online).withNoVisitorsUntil(onlineDay));
    }

    private static boolean seatIs(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).existing(city, town).flatMap(CityStanding::held).map(CityStanding.Held::seat).orElse(false);
    }

    static void joined(MinecraftServer server, RivalCity c, Town t, HeldKind kind) {
        for (UUID m : members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) {
                Notify.toast(p, "civ.toast.city_won", Notify.text("civ.rival_cities.has_joined", c.name(), t.name(), kind.how));
                if (dev.primordia.neoforge.civ.Roles.may(server, t, m, dev.primordia.core.civ.TownRoles.Act.LEAD) && seatIs(server, c.id(), t.id()) && !c.castle())
                    Notify.chat(p, Notify.Tone.HINT, "civ.rival_cities.choose_ways", c.name(), c.trait().displayName);
                dev.primordia.neoforge.stage.Transitions.award(p, "discover/city_won");
                dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.CITY, c.name(), kind.how);
            }
        }
        CityLooks.handedOver(server, c.id());
        if (c.castle()) {
            Opinions.apart(server, c.id());
            RivalCityData.get(server).setLord(c.id(), null); // the town is its lord now
        }
        Contest.recordWin(server, t.id(), c.id());
        NeoForge.EVENT_BUS.post(new CityEvent.Joined(server, c.id(), t.id(), kind.name()));
        RivalActs.joinedWith(server, c.id(), t.id(), kind);
        Civilizations.update(server); // once its cities are all in, so that none of them is a ruler for a moment
        dev.primordia.neoforge.civ.Anthems.play(server, t.id());
    }

    static void left(MinecraftServer server, RivalCity c, Town t, String why, @Nullable UUID by, @Nullable Bar way) {
        for (UUID m : members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) Notify.alert(p, "civ.rival_cities.no_longer_answers", c.name(), t.name(), why);
        }
        RivalCityData data = RivalCityData.get(server);
        // The seat passes to the holder with the highest loyalty.
        CityStanding best = null;
        for (CityStanding s : data.standingsOf(c.id())) if (s.holds() && (best == null || s.loyalty() > best.loyalty())) best = s;
        if (best != null && !best.held().get().seat() && seatFree(server, c.id())) {
            var h = best.held().get();
            data.put(best.withHeld(Optional.of(new CityStanding.Held(h.kind(), h.since(), true, h.ownWin()))));
        }
        Civilizations.update(server);
        CityLooks.handedOver(server, c.id());
        NeoForge.EVENT_BUS.post(new CityEvent.Left(server, c.id(), t.id(), why, by, way == null ? "" : way.name()));
    }
}
