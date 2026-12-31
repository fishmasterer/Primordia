package dev.primordia.neoforge.tribe;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.faction.Side;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.EarlyPeoplesRules;
import dev.primordia.core.tribe.LowTribeRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The peoples a world starts with (docs/early-peoples.md): three free tribes here, two villages in {@link EarlyCities}, a tribe
 * of the sea and one of the caves in {@link LowTribes}. Free tribes are ordinary rival records that face nobody
 * ({@link RivalTribe#isFree}): placed once when the server starts, built when a player first comes near, and taken on
 * as a rival by a player's tribe that settles near them.
 */
public final class EarlyPeoples {
    private EarlyPeoples() {}

    private static final org.slf4j.Logger LOG = LogUtils.getLogger();

    /**
     * What the world remembers.
     *
     * @param placed whether its early peoples were placed (once, ever)
     * @param cities its early villages, which sleep until they are on a town's Atlas
     * @param low    whether its tribes of the sea and the caves were placed, or looked for (once, ever): a world from before them gets them too
     */
    public record Early(boolean placed, List<UUID> cities, boolean low) {
        public static final Early NONE = new Early(false, List.of(), false);

        public Early {
            cities = List.copyOf(cities);
        }
    }

    /** World data {@code primordia_early_peoples}. */
    public static final class Data extends WorldStore<Early> {
        public static final String NAME = "primordia_early_peoples";
        static final Codec<Early> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.flag("Placed").forGetter(Early::placed),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Cities", List.<UUID>of()).forGetter(Early::cities),
                WorldCodecs.flag("Low").forGetter(Early::low)
        ).apply(i, Early::new));
        public static final Kind<Early, Data> KIND = WorldStore.kind(NAME, SaveFormats.EARLY_PEOPLES, CODEC, () -> Early.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Early e) {
            super(KIND, e);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    static void register() {
        // Before anyone joins, so nobody's arrival makes ground first.
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            if (!SharedTestWorld.is(e.getServer())) place(e.getServer());
        });
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVALS) && PrimordiaConfig.get(PrimordiaConfig.EARLY_PEOPLES);
    }

    // ---- placing ------------------------------------------------------------------------------------------------

    /** Places the world's early peoples if they never were. While the setting is off nothing is noted, so it can be turned on later. */
    public static void place(MinecraftServer server) {
        if (!enabled()) return;
        Made made = new Made(server);
        if (!Data.get(server).get().placed()) placeLand(server, made);
        if (!Data.get(server).get().low()) placeLow(server, made);
        MeetingStones.place(server);
    }

    private static void placeLow(MinecraftServer server, Made made) {
        ServerLevel level = server.overworld();
        List<int[]> settled = settled(level);
        int placed = LowTribes.place(level, (x, z) -> EarlyPeoplesRules.clearOf(x, z, settled, LowTribeRules.KEEP_AWAY)
                && EarlyPeoplesRules.clearOf(x, z, peoples(level), EarlyPeoplesRules.CAMPS_APART) && !made.near(x, z, EarlyPeoplesRules.CLEAR)).size();
        Data.get(server).update(e -> new Early(e.placed(), e.cities(), true));
        LOG.info("Early peoples: {} of {} tribes of the sea and the caves placed", placed, LowTribeRules.HOMES.size());
    }

    private static void placeLand(MinecraftServer server, Made made) {
        ServerLevel level = server.overworld();
        dev.primordia.neoforge.civ.rival.BigCities.begin(server);
        List<int[]> settled = settled(level);
        List<RivalTribe> tribes = placeTribes(level, made, settled);
        // A village's ground is every block it could ever grow over.
        List<RivalCity> cities = EarlyCities.place(level, (x, z, reach) -> EarlyPeoplesRules.clearOf(x, z, settled, keepAway(level))
                && EarlyPeoplesRules.clearOf(x, z, peoples(level), EarlyPeoplesRules.CAMPS_APART)
                && !made.near(x, z, reach + 16));
        Data.get(server).update(e -> new Early(true, cities.stream().map(RivalCity::id).toList(), e.low()));
        LOG.info("Early peoples: {} of {} tribes and {} of {} villages placed", tribes.size(), EarlyPeoplesRules.TRIBES.count(), cities.size(), EarlyPeoplesRules.CITIES);
    }

    /** Past the ring a town would look for its cities in, where the rings are wide. */
    private static int keepAway(ServerLevel level) {
        return Math.max(EarlyPeoplesRules.KEEP_AWAY, dev.primordia.neoforge.civ.rival.RivalCityData.get(level.getServer()).rings().edge());
    }

    private static List<RivalTribe> placeTribes(ServerLevel level, Made made, List<int[]> settled) {
        RivalSavedData data = RivalSavedData.get(level.getServer());
        List<RivalTribe> out = new ArrayList<>();
        Set<UUID> species = new HashSet<>();
        BlockPos spawn = level.getSharedSpawnPos();
        for (int i = 0; i < EarlyPeoplesRules.TRIBES.count(); i++)
            for (int n = 0; n < 2 * EarlyPeoplesRules.TRIES; n++) {
                RivalRules.Spot s = EarlyPeoplesRules.tribeSpot(level.getSeed(), i, n, spawn.getX(), spawn.getZ());
                if (!EarlyPeoplesRules.clearOf(s.x(), s.z(), settled, keepAway(level))
                        || !EarlyPeoplesRules.clearOf(s.x(), s.z(), peoples(level), EarlyPeoplesRules.CAMPS_APART)
                        || made.near(s.x(), s.z(), EarlyPeoplesRules.CLEAR)
                        || !Rivals.dry(level, s.x(), s.z())) continue;
                RivalTribe r = create(level, level.getSeed() ^ (i + 1) * 0x9E3779B97F4A7C15L, s, RivalRules.size(EarlyPeoplesRules.TRIBES, i), species);
                data.put(r);
                out.add(r);
                break;
            }
        return out;
    }

    /** A free tribe of a wild species native to the land at {@code s}, one not in {@code taken} if the land has another. */
    private static RivalTribe create(ServerLevel level, long seed, RivalRules.Spot s, int size, Set<UUID> taken) {
        return create(level, seed, s, size, taken, null);
    }

    /** @param name what it is called, or null for its species' name */
    static RivalTribe create(ServerLevel level, long seed, RivalRules.Spot s, int size, Set<UUID> taken, @org.jetbrains.annotations.Nullable String name) {
        Holder<Biome> biome = level.getUncachedNoiseBiome(s.x() >> 2, level.getSeaLevel() >> 2, s.z() >> 2);
        String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        Genome body = null;
        for (int k = 0; k < WildSpawns.SPECIES_PER_BIOME; k++) {
            body = WildSpawns.designFor(level, id, biome, Math.floorMod(seed + k, WildSpawns.SPECIES_PER_BIOME));
            if (!taken.contains(body.id())) break;
        }
        taken.add(body.id());
        return of(level, seed, s, size, body, name);
    }

    /** A free tribe of this species. */
    static RivalTribe of(ServerLevel level, long seed, RivalRules.Spot s, int size, Genome body, @org.jetbrains.annotations.Nullable String name) {
        SpeciesRegistry.get(level.getServer()).ensureWild(body, body.name());
        return RivalTribe.free(new UUID(seed, seed * 0x9E3779B97F4A7C15L + 0x7A1BE5L), name != null ? name : body.name() + " Tribe", seed, body.id(),
                Diet.of(body, PartDataLoader.INSTANCE), body.paint().base(),
                new Tribe.Totem(level.dimension().location().toString(), s.x(), RivalTribe.UNPLACED, s.z()), size);
    }

    /** Where players have settled: every Hall, Totem and Nest on this level. */
    private static List<int[]> settled(ServerLevel level) {
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        List<int[]> out = new ArrayList<>();
        for (Town t : TownSavedData.get(server).all()) if (t.hall() != null && t.hall().dim().equals(dim)) out.add(new int[]{t.hall().x(), t.hall().z()});
        for (Tribe t : TribeSavedData.get(server).all()) if (t.totem().dim().equals(dim)) out.add(new int[]{t.totem().x(), t.totem().z()});
        for (var nest : NestLedger.all(server)) if (nest.dimension() == level.dimension()) out.add(new int[]{nest.pos().getX(), nest.pos().getZ()});
        return out;
    }

    /** Where the game's own peoples are: every camp and city on this level. */
    private static List<int[]> peoples(ServerLevel level) {
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        List<int[]> out = new ArrayList<>();
        for (RivalTribe r : RivalSavedData.get(server).all()) if (r.camp().dim().equals(dim)) out.add(new int[]{r.camp().x(), r.camp().z()});
        for (RivalCity c : RivalCityData.get(server).places()) if (c.dim().equals(dim)) out.add(new int[]{c.x(), c.z()});
        return out;
    }

    /**
     * Which of the Overworld's chunks were ever made, read from the 4 KB index at the head of each region file: no
     * chunk is loaded, made or parsed, and a region with no file was never visited at all.
     */
    static final class Made {
        private final ServerLevel level;
        private final Path regions;
        private final Map<Long, int[]> heads = new HashMap<>();

        Made(MinecraftServer server) {
            this.level = server.overworld();
            this.regions = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
        }

        /** Whether any chunk within {@code reach} blocks of {@code x, z} was made. */
        boolean near(int x, int z, int reach) {
            for (int cx = (x - reach) >> 4; cx <= (x + reach) >> 4; cx++)
                for (int cz = (z - reach) >> 4; cz <= (z + reach) >> 4; cz++)
                    if (level.hasChunk(cx, cz) || head(cx >> 5, cz >> 5)[(cx & 31) + (cz & 31) * 32] != 0) return true;
            return false;
        }

        private int[] head(int rx, int rz) {
            return heads.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(rx, rz), k -> read(regions.resolve("r." + rx + "." + rz + ".mca")));
        }

        /** Each chunk's place in a region file, 0 where there is none. A file that can't be read counts as all made. */
        static int[] read(Path file) {
            int[] out = new int[1024];
            try {
                if (!Files.exists(file) || Files.size(file) < 4096) return out;
                try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file), 4096))) {
                    for (int i = 0; i < out.length; i++) out[i] = in.readInt();
                }
            } catch (IOException e) {
                java.util.Arrays.fill(out, 1);
            }
            return out;
        }
    }

    /** Whether anybody has ever been within {@code reach} blocks of {@code x, z}. */
    public static boolean visited(MinecraftServer server, int x, int z, int reach) {
        return new Made(server).near(x, z, reach);
    }

    // ---- taken on as a rival ------------------------------------------------------------------------------------

    /** The nearest free tribe of that layer that is a neighbour of this tribe's Totem, to be its next rival. */
    static Optional<RivalTribe> neighbour(MinecraftServer server, Tribe t, dev.primordia.core.dwell.Dwelling home) {
        return (home.buildable() ? Villages.onTheirOwn(server) : RivalSavedData.get(server).free().stream().filter(r -> r.dwelling() == home && r.placed()).toList()).stream()
                .filter(r -> r.camp().dim().equals(t.totem().dim()) && EarlyPeoplesRules.neighbour(Rivals.config(), distance(r, t)))
                .min(Comparator.comparingDouble(r -> distance(r, t)));
    }

    private static double distance(RivalTribe r, Tribe t) {
        return Math.hypot(r.camp().x() - t.totem().x(), r.camp().z() - t.totem().z());
    }

    /** {@code free} becomes this tribe's rival number {@code place}, with a rival's first feelings, whole again, and nothing held over from before. */
    static RivalTribe adopt(MinecraftServer server, Tribe t, RivalTribe free, int place) {
        RivalTribe r = RivalSavedData.get(server).put(free.adoptedBy(t.id(), place, RivalRules.size(Rivals.config(), place)));
        if (!free.totemStanding()) Rivals.raiseTotem(server, r);
        RivalCamps.adopted(server, r.id());
        ChiefMemory.forget(r.id());
        Relations.forget(server, Side.tribe(r.id()));
        Relations.change(server, Side.tribe(t.id()), Side.tribe(r.id()),
                r.startMeter() + EarlyDeeds.adopted(server, t, r));
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null) Notify.event(chief, "tribe", "tribe.rivals.neighbours_take_note", r.name(), Rivals.distanceWords(t, r));
        return r;
    }

    // ---- testing ------------------------------------------------------------------------------------------------

    /** For tests: the chunks a region file holds. */
    public static int[] forTestsMade(Path region) {
        return Made.read(region);
    }

    /** For tests: these cities count as the world's early villages too. */
    public static void forTestsAddCities(MinecraftServer server, List<UUID> cities) {
        Data.get(server).update(e -> {
            List<UUID> all = new ArrayList<>(e.cities());
            all.addAll(cities);
            return new Early(e.placed(), all, e.low());
        });
    }

    /** For tests: the world forgets that its early peoples were placed. */
    public static void forTestsUnplace(MinecraftServer server) {
        Data.get(server).update(e -> Early.NONE);
    }

    /** Test command: a free tribe whose camp is chosen at {@code at}, built as any camp once its ground checks out. */
    public static RivalTribe forTests(ServerLevel level, BlockPos at, int size) {
        long seed = level.getSeed() ^ at.asLong();
        RivalTribe r = create(level, seed, new RivalRules.Spot(at.getX(), at.getZ()), size, new HashSet<>());
        RivalSavedData.get(level.getServer()).put(r);
        return r;
    }
}
