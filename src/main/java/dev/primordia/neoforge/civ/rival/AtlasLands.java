package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.AtlasLand;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The land a town's Atlas has painted: what its members have walked within {@link #SIGHT} chunks of, read from the
 * chunks already loaded round them and never by loading one. Land round places a town knew before this was kept is
 * guessed from its biomes until someone goes back.
 */
public final class AtlasLands {
    private AtlasLands() {}

    /** Chunks round a player that go on the map: as far as a city is met from. */
    static final int SIGHT = 6;
    /** Chunks read for one player in one go, every {@link #EVERY} ticks; and guessed for one opening of the Atlas. */
    static final int READS = 12, EVERY = 20, GUESSES = 1000;
    /** Chunks kept for one town (about 2.5 MB); past it the map stops growing. */
    static final int MAX_CHUNKS = 65536;

    /** The chunks in sight of one, as steps from it, nearest first. */
    private static final int[][] ROUND = java.util.stream.IntStream.range(0, (2 * SIGHT + 1) * (2 * SIGHT + 1))
            .mapToObj(i -> new int[]{i % (2 * SIGHT + 1) - SIGHT, i / (2 * SIGHT + 1) - SIGHT})
            .filter(o -> o[0] * o[0] + o[1] * o[1] <= SIGHT * SIGHT)
            .sorted(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1])).toArray(int[][]::new);

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % EVERY == 0 && p.isAlive()) look(p);
        });
    }

    /** Puts the land round a player on their town's map, nearest first; returns how many chunks were read. */
    public static int look(ServerPlayer p) {
        var town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty() || !town.get().hall().dim().equals(p.level().dimension().location().toString())) return 0;
        Data d = Data.get(p.server);
        Map<Long, byte[]> land = d.land(town.get());
        ServerLevel level = p.serverLevel();
        int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4, read = 0;
        for (int[] o : ROUND) {
            long key = AtlasLand.key(cx + o[0], cz + o[1]);
            boolean here = o[0] == 0 && o[1] == 0; // the ground underfoot is read again, for what has been built or dug
            byte[] was = land.get(key);
            if (!here && !AtlasLand.unseen(was) || was == null && land.size() >= MAX_CHUNKS) continue;
            LevelChunk chunk = level.getChunkSource().getChunkNow(cx + o[0], cz + o[1]);
            if (chunk == null) continue;
            byte[] now = read(chunk);
            if (was == null || !AtlasLand.same(was, now)) {
                land.put(key, now);
                d.setDirty();
            }
            if (++read >= READS) break;
        }
        return read;
    }

    /** The town's land for its map, after guessing at what it should already know. */
    static AtlasLand.Grid view(MinecraftServer server, Town t, String dim, int radius, List<int[]> known) {
        Data d = Data.get(server);
        Map<Long, byte[]> land = d.land(t);
        RivalCities.level(server, dim).ifPresent(level -> {
            int left = GUESSES;
            left = guess(d, land, level, t.hall().x(), t.hall().z(), 128, left);
            for (int[] k : known) left = guess(d, land, level, k[0], k[1], k[2], left);
        });
        // The map is wider than it is tall, so it shows land past the farthest mark.
        return AtlasLand.grid(land, t.hall().x(), t.hall().z(), radius * 3 / 2);
    }

    private static int guess(Data d, Map<Long, byte[]> land, ServerLevel level, int x, int z, int reach, int left) {
        int cx = x >> 4, cz = z >> 4, r = reach >> 4;
        for (int dz = -r; dz <= r; dz++)
            for (int dx = -r; dx <= r; dx++) {
                if (left <= 0 || land.size() >= MAX_CHUNKS) return left;
                long key = AtlasLand.key(cx + dx, cz + dz);
                if (dx * dx + dz * dz > r * r || land.containsKey(key)) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
                land.put(key, chunk != null ? read(chunk) : guess(level, cx + dx, cz + dz));
                d.setDirty();
                left--;
            }
        return left;
    }

    /** A chunk nobody has loaded, from its biomes alone: one look for every 8 blocks, high up so no cave biome answers. */
    private static byte[] guess(ServerLevel level, int cx, int cz) {
        byte[] out = new byte[AtlasLand.PER_CHUNK];
        int n = AtlasLand.SIDE;
        for (int j = 0; j < n; j += 2)
            for (int i = 0; i < n; i += 2) {
                byte c = AtlasLand.cell(kind(level.getUncachedNoiseBiome(cx * 4 + i, 50, cz * 4 + j)), AtlasLand.FLAT, true);
                out[j * n + i] = out[j * n + i + 1] = out[(j + 1) * n + i] = out[(j + 1) * n + i + 1] = c;
            }
        return out;
    }

    /** A loaded chunk as it stands. */
    static byte[] read(LevelChunk chunk) {
        int n = AtlasLand.SIDE;
        int[] top = new int[n * n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) top[j * n + i] = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i * 4 + 2, j * 4 + 2);
        byte[] out = new byte[AtlasLand.KEPT];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                int x = i * 4 + 2, z = j * 4 + 2, y = top[j * n + i];
                BlockState s = chunk.getBlockState(at.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z));
                AtlasLand.Kind kind;
                if (s.getFluidState().is(FluidTags.WATER))
                    kind = y - chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) > 10 ? AtlasLand.Kind.DEEP : AtlasLand.Kind.WATER;
                else {
                    kind = kind(chunk.getNoiseBiome(chunk.getPos().x * 4 + i, y >> 2, chunk.getPos().z * 4 + j));
                    if (kind.water()) kind = AtlasLand.Kind.SAND; // a bank or an island in a river's or sea's biome
                }
                int rise = top[Math.min(n - 1, j + 1) * n + Math.min(n - 1, i + 1)] - top[Math.max(0, j - 1) * n + Math.max(0, i - 1)];
                if (i == 0 || i == n - 1 || j == 0 || j == n - 1) rise = Math.round(rise * 1.5f); // a shorter run at the chunk's rim
                out[j * n + i] = AtlasLand.cell(kind, kind.water() ? AtlasLand.FLAT : AtlasLand.shadeOf(rise), false);
                out[AtlasLand.PER_CHUNK + j * n + i] = AtlasLand.height(y);
            }
        return out;
    }

    static AtlasLand.Kind kind(Holder<Biome> b) {
        if (b.is(BiomeTags.IS_DEEP_OCEAN)) return AtlasLand.Kind.DEEP;
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER)) return AtlasLand.Kind.WATER;
        if (b.is(Tags.Biomes.IS_SNOWY)) return AtlasLand.Kind.SNOW;
        if (b.is(BiomeTags.IS_BEACH)) return AtlasLand.Kind.SAND;
        if (b.is(BiomeTags.IS_BADLANDS)) return AtlasLand.Kind.BADLANDS;
        if (b.is(Tags.Biomes.IS_DESERT)) return AtlasLand.Kind.DESERT;
        if (b.is(Tags.Biomes.IS_SWAMP)) return AtlasLand.Kind.SWAMP;
        if (b.is(BiomeTags.IS_JUNGLE)) return AtlasLand.Kind.JUNGLE;
        if (b.is(BiomeTags.IS_SAVANNA)) return AtlasLand.Kind.SAVANNA;
        if (b.is(BiomeTags.IS_TAIGA)) return AtlasLand.Kind.CONIFER;
        if (b.is(BiomeTags.IS_FOREST)) return AtlasLand.Kind.FOREST;
        if (b.is(Biomes.MEADOW)) return AtlasLand.Kind.MEADOW;
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) return AtlasLand.Kind.ROCK;
        return AtlasLand.Kind.MEADOW;
    }

    /** World data {@code primordia_atlas_land}: each town's explored chunks. */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_atlas_land";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        private record Land(String dim, Map<Long, byte[]> chunks) {}

        private final Map<UUID, Land> towns = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        /** A town's land; it starts again if its Hall stands in another dimension now. */
        Map<Long, byte[]> land(Town t) {
            Land l = towns.get(t.id());
            if (l == null || !l.dim.equals(t.hall().dim())) towns.put(t.id(), l = new Land(t.hall().dim(), new HashMap<>()));
            return l.chunks;
        }

        /** Drops the land of towns that are gone. */
        void prune(MinecraftServer server) {
            TownSavedData all = TownSavedData.get(server);
            if (towns.keySet().removeIf(id -> all.get(id).isEmpty())) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            CompoundTag out = new CompoundTag();
            towns.forEach((id, l) -> {
                long[] keys = l.chunks.keySet().stream().mapToLong(Long::longValue).sorted().toArray();
                byte[] cells = new byte[keys.length * AtlasLand.PER_CHUNK], heights = new byte[cells.length];
                for (int n = 0; n < keys.length; n++) {
                    byte[] c = l.chunks.get(keys[n]);
                    System.arraycopy(c, 0, cells, n * AtlasLand.PER_CHUNK, AtlasLand.PER_CHUNK);
                    if (c.length == AtlasLand.KEPT) System.arraycopy(c, AtlasLand.PER_CHUNK, heights, n * AtlasLand.PER_CHUNK, AtlasLand.PER_CHUNK);
                }
                CompoundTag t = new CompoundTag();
                t.putString("Dim", l.dim);
                t.putLongArray("Chunks", keys);
                t.putByteArray("Cells", cells);
                t.putByteArray("Heights", heights);
                out.put(id.toString(), t);
            });
            tag.put("Towns", out);
            return Versioned.stamp(tag, SaveFormats.ATLAS_LAND);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag towns = Versioned.upgrade(saved, SaveFormats.ATLAS_LAND).getCompound("Towns");
            Data d = new Data();
            for (String id : towns.getAllKeys()) {
                CompoundTag t = towns.getCompound(id);
                long[] keys = t.getLongArray("Chunks");
                byte[] cells = t.getByteArray("Cells"), heights = t.getByteArray("Heights"); // no heights in worlds from before they were kept
                Map<Long, byte[]> chunks = new HashMap<>();
                for (int i = 0; i < keys.length && (i + 1) * AtlasLand.PER_CHUNK <= cells.length; i++) {
                    int from = i * AtlasLand.PER_CHUNK, to = from + AtlasLand.PER_CHUNK;
                    byte[] c = java.util.Arrays.copyOfRange(cells, from, to);
                    if (to <= heights.length && heights[from] != 0) {
                        c = java.util.Arrays.copyOf(c, AtlasLand.KEPT);
                        System.arraycopy(heights, from, c, AtlasLand.PER_CHUNK, AtlasLand.PER_CHUNK);
                    }
                    chunks.put(keys[i], c);
                }
                d.towns.put(UUID.fromString(id), new Land(t.getString("Dim"), chunks));
            }
            return d;
        }
    }
}
