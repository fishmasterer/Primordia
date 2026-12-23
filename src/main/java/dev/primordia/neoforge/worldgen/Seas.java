package dev.primordia.neoforge.worldgen;

import com.mojang.logging.LogUtils;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * How high the sea stands in each chunk of the planets that have one ({@link WaterRules}): world data
 * {@code primordia_seas}. A chunk gets its sea once, as its ground is laid, by the planet's water gauge on that day, and
 * keeps it for good, even through a prune. So land that is there never changes, and a coast nobody has seen follows the gauge.
 *
 * <p>Ground is laid on many threads at once, so everything about one planet's sea is guarded by that sea's own lock.
 */
public final class Seas extends SavedData {
    public static final String NAME = "primordia_seas";
    public static final Factory<Seas> FACTORY = new Factory<>(Seas::new, Seas::load, null);
    private static final org.slf4j.Logger LOG = LogUtils.getLogger();
    /** Chunks in a region file. */
    private static final int REGION = 32 * 32;

    /** A generator whose sea can be told to follow a planet's. */
    public interface Host {
        void primordia$seas(Aquifer.FluidPicker picker);
    }

    private final Map<String, Sea> seas = new HashMap<>();

    public static Seas get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** One planet's sea. */
    private static final class Sea {
        /** By region: each chunk's shift, {@link WaterRules#MOST} added and one more, so that 0 is a chunk not made; and its lips. */
        final Map<Long, byte[]> shifts = new HashMap<>(), lips = new HashMap<>();
        /** Whether every chunk so far stands where the planet was made with it, and so will the next. */
        volatile boolean flat = true;
        /** What the gauge asks of new land. Worked out again when the planet's level opens. */
        private int want;
        /** Chunks nobody has made yet whose sea is settled all the same: something of the planet's own stands there. */
        private BiPredicate<Integer, Integer> anchored = (x, z) -> false;
        /** What a chunk not made yet would get now, by its place; emptied whenever that could change. */
        private final Map<Long, Integer> guesses = new HashMap<>();

        private static long region(int cx, int cz) {
            return ChunkPos.asLong(cx >> 5, cz >> 5);
        }

        private static int cell(int cx, int cz) {
            return (cz & 31) << 5 | cx & 31;
        }

        private int made(int cx, int cz) {
            byte[] r = shifts.get(region(cx, cz));
            int v = r == null ? 0 : r[cell(cx, cz)];
            return v != 0 ? v - 1 - WaterRules.MOST : anchored.test(cx, cz) ? 0 : WaterRules.Around.UNMADE;
        }

        private void put(int cx, int cz, int shift, int lip) {
            shifts.computeIfAbsent(region(cx, cz), k -> new byte[REGION])[cell(cx, cz)] = (byte) (shift + 1 + WaterRules.MOST);
            if (lip != 0) lips.computeIfAbsent(region(cx, cz), k -> new byte[REGION])[cell(cx, cz)] = (byte) lip;
            if (shift != 0) flat = false;
            guesses.clear();
        }

        /** The chunk's shift and lips, as {@code shift << 8 | lips}: what it was made with, or would be now. */
        private int packed(int cx, int cz) {
            byte[] r = shifts.get(region(cx, cz));
            int v = r == null ? 0 : r[cell(cx, cz)];
            if (v != 0) {
                byte[] l = lips.get(region(cx, cz));
                return v - 1 - WaterRules.MOST << 8 | (l == null ? 0 : l[cell(cx, cz)] & 255);
            }
            return guesses.computeIfAbsent(ChunkPos.asLong(cx, cz), k -> {
                int shift = anchored.test(cx, cz) ? 0 : WaterRules.settle(want, (dx, dz) -> made(cx + dx, cz + dz));
                return shift << 8 | WaterRules.lips(shift, (dx, dz) -> made(cx + dx, cz + dz));
            });
        }

        /** How far the sea stands above or below the planet's own at a column. */
        synchronized int at(int x, int z) {
            if (flat) return 0;
            int p = packed(x >> 4, z >> 4);
            return (p >> 8) - (WaterRules.onLip(p & 255, x & 15, z & 15) ? 1 : 0);
        }

        /** The chunk's ground is being laid: it keeps the sea it gets now. Whether that is news. */
        synchronized boolean fix(int cx, int cz) {
            byte[] r = shifts.get(region(cx, cz));
            if (r != null && r[cell(cx, cz)] != 0) return false;
            int p = flat ? 0 : packed(cx, cz);
            put(cx, cz, p >> 8, p & 255);
            return true;
        }

        synchronized void follow(int shift) {
            if (shift == want) return;
            want = shift;
            if (shift != 0) flat = false;
            guesses.clear();
        }

        synchronized void anchor(BiPredicate<Integer, Integer> what) {
            anchored = what;
            guesses.clear();
        }
    }

    // ---- giving a planet its sea ------------------------------------------------------------------------------

    /**
     * A planet's level has opened and none of its chunks has: from here on its generator asks this for the sea.
     *
     * @param shift what the planet's gauge asks of new land today
     */
    public static void open(ServerLevel level, String planet, Planet about, int shift) {
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise) || !(noise instanceof Host host)) return;
        var settings = noise.generatorSettings().value();
        if (!settings.defaultFluid().is(Blocks.WATER)) return;
        for (ServerLevel other : level.getServer().getAllLevels())
            if (other != level && other.getChunkSource().getGenerator() == noise)
                throw new IllegalStateException(level.dimension().location() + " shares its generator with " + other.dimension().location() + ", so one's sea would follow the other's");
        Seas d = get(level.getServer());
        Sea sea = d.seas.get(planet);
        if (sea == null) {
            sea = new Sea();
            d.seas.put(planet, sea);
            alreadyMade(level, sea);
            d.setDirty();
        }
        PlanetRecipe recipe = level instanceof PlanetLevel made ? made.recipe() : null;
        sea.anchor((cx, cz) -> standsAt(about, recipe, (cx << 4) + 8, (cz << 4) + 8));
        sea.follow(shift);
        host.primordia$seas(new Picker(d, sea, settings.seaLevel(), settings.defaultFluid()));
    }

    /** A planet from before seas were kept: every chunk its files hold has the sea it was made with. Once a planet, and
     * only the 4 KB table at the head of each region file is read, never a chunk. */
    private static void alreadyMade(ServerLevel level, Sea sea) {
        Path folder = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        try {
            for (ChunkPos at : PlanetFiles.held(folder)) sea.put(at.x, at.z, 0, 0);
        } catch (IOException e) {
            LOG.error("Primordia could not read which chunks of {} are made", level.dimension().location(), e);
        }
    }

    /** Whether something the planet was made with stands on or by this spot, chosen to be dry by the planet's own sea. */
    private static boolean standsAt(Planet about, @Nullable PlanetRecipe r, int x, int z) {
        for (List<Integer> zone : about.zones()) if (Math.hypot(zone.get(0) - x, zone.get(1) - z) < 64) return true;
        var life = about.life();
        if (life.hasWaymark() && Math.hypot(life.waymark().get(0) - x, life.waymark().get(1) - z) < 64) return true;
        if (r == null) return false;
        for (var pad : r.script().pads()) if (Math.hypot(pad.x() - x, pad.z() - z) < 64) return true;
        for (var site : r.sites()) if (site.covers(x, z, 24)) return true;
        return r.character().people().map(p -> p.places().stream().anyMatch(at -> Math.hypot(at.x() - x, at.z() - z) < at.size() + 24)).orElse(false);
    }

    /** The planet's gauge has moved: land made from now on follows it. */
    public static void follow(MinecraftServer server, String planet, int shift) {
        Sea sea = get(server).seas.get(planet);
        if (sea != null) sea.follow(shift);
    }

    /** A planet is gone for good, and its sea with it. */
    static void forget(MinecraftServer server, String planet) {
        Seas d = get(server);
        if (d.seas.remove(planet) != null) d.setDirty();
    }

    // ---- asking -----------------------------------------------------------------------------------------------

    /** How far the sea at a column stands above or below the planet's own: as it was made, or as it would be now. */
    public static int shift(MinecraftServer server, String planet, int x, int z) {
        Sea sea = get(server).seas.get(planet);
        return sea == null ? 0 : sea.at(x, z);
    }

    /** The y of the first block above the sea at a column of this level, or its generator's sea level where the sea never moves. Any thread. */
    public static int level(net.minecraft.world.level.chunk.ChunkGenerator generator, int x, int z) {
        return generator.getSeaLevel() + (generator instanceof Asked a && a.primordia$picker() instanceof Picker p ? p.sea.at(x, z) : 0);
    }

    /** The other half of {@link Host}: what the generator asks now. */
    public interface Asked {
        @Nullable Aquifer.FluidPicker primordia$picker();
    }

    /** What a planet's generator asks for the fluid at a spot: the game's own answer, with the sea where this planet has it. */
    public static final class Picker implements Aquifer.FluidPicker {
        /** Below this open space holds lava, as the game has it. */
        private static final int LAVA = -54;
        private final Seas data;
        private final Sea sea;
        private final int own, lava;
        private final Aquifer.FluidStatus deep;
        private final Aquifer.FluidStatus[] by = new Aquifer.FluidStatus[2 * WaterRules.MOST + 2];

        Picker(Seas data, Sea sea, int seaLevel, BlockState fluid) {
            this.data = data;
            this.sea = sea;
            own = seaLevel;
            lava = Math.min(LAVA, seaLevel);
            deep = new Aquifer.FluidStatus(LAVA, Blocks.LAVA.defaultBlockState());
            for (int i = 0; i < by.length; i++) by[i] = new Aquifer.FluidStatus(seaLevel + i - WaterRules.MOST - 1, fluid);
        }

        @Override
        public Aquifer.FluidStatus computeFluid(int x, int y, int z) {
            if (y < lava) return deep;
            // Far above or below any sea it makes no difference which, and nearly every ask is.
            return by[(sea.flat || y > own + WaterRules.MOST ? 0 : sea.at(x, z)) + WaterRules.MOST + 1];
        }

        /** The ground of a chunk is about to be laid. */
        public void lay(ChunkPos at) {
            if (sea.fix(at.x, at.z)) data.setDirty();
        }
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    static Seas load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.SEAS);
        Seas d = new Seas();
        for (Tag t : tag.getList("Seas", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            Sea sea = new Sea();
            for (Tag u : e.getList("Regions", Tag.TAG_COMPOUND)) {
                CompoundTag r = (CompoundTag) u;
                byte[] shifts = r.getByteArray("Shifts"), lips = r.getByteArray("Lips");
                if (shifts.length != REGION) continue;
                long at = ChunkPos.asLong(r.getInt("X"), r.getInt("Z"));
                sea.shifts.put(at, shifts);
                if (lips.length == REGION) sea.lips.put(at, lips);
                for (byte v : shifts) if (v != 0 && v != 1 + WaterRules.MOST) sea.flat = false;
            }
            d.seas.put(e.getString("Planet"), sea);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        seas.forEach((planet, sea) -> {
            CompoundTag e = new CompoundTag();
            e.putString("Planet", planet);
            ListTag regions = new ListTag();
            synchronized (sea) {
                sea.shifts.forEach((at, shifts) -> {
                    CompoundTag r = new CompoundTag();
                    r.putInt("X", ChunkPos.getX(at));
                    r.putInt("Z", ChunkPos.getZ(at));
                    r.putByteArray("Shifts", shifts.clone());
                    if (sea.lips.containsKey(at)) r.putByteArray("Lips", sea.lips.get(at).clone());
                    regions.add(r);
                });
            }
            e.put("Regions", regions);
            list.add(e);
        });
        tag.put("Seas", list);
        return Versioned.stamp(tag, SaveFormats.SEAS);
    }
}
