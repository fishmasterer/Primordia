package dev.primordia.neoforge.worldgen;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The files of a planet whose level is closed: throwing away the chunks nobody has touched, or all of them. Never run
 * it on a planet whose level is open.
 */
final class PlanetFiles {
    private PlanetFiles() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final Pattern REGION = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    /** What a prune did. {@code gone}: nothing was worth keeping, so the planet's folder was removed. */
    record Pruned(int kept, int removed, boolean gone) {}

    /**
     * Removes every chunk that people have not changed ({@link PlanetChanges}), that holds nothing but wild creatures,
     * and that nobody has claimed. A chunk that can't be read is kept, and so is one from before chunks were marked if
     * anyone spent time in it or it has a block entity.
     *
     * @param stop asked between files: whether someone wants the planet back now. What is done stays done.
     * @param folder  the planet's dimension folder
     * @param claimed the claimed chunks, packed as {@link ChunkPos#toLong}
     */
    static Pruned prune(RegionStorageInfo info, Path folder, Set<Long> claimed, java.util.function.BooleanSupplier stop) throws IOException {
        int kept = 0, removed = 0;
        for (Path file : regions(folder.resolve("region"))) {
            Matcher m = REGION.matcher(file.getFileName().toString());
            if (!m.matches()) continue;
            if (stop.getAsBoolean()) return new Pruned(kept, removed, false);
            ChunkPos first = ChunkPos.minFromRegion(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            Set<ChunkPos> spare = new HashSet<>();
            int keptHere = 0;
            try (RegionFile chunks = open(info, file); RegionFile entities = openIfThere(info, folder.resolve("entities").resolve(file.getFileName()))) {
                for (int i = 0; i < 1024; i++) {
                    ChunkPos pos = new ChunkPos(first.x + (i & 31), first.z + (i >> 5));
                    if (!chunks.hasChunk(pos)) continue;
                    if (claimed.contains(pos.toLong()) || touched(chunks, pos) || holdsEntities(entities, pos)) keptHere++;
                    else spare.add(pos);
                }
            }
            for (String kind : List.of("region", "entities", "poi")) clear(info, folder.resolve(kind).resolve(file.getFileName()), spare, keptHere == 0);
            kept += keptHere;
            removed += spare.size();
        }
        if (kept > 0) return new Pruned(kept, removed, false);
        delete(folder);
        return new Pruned(0, removed, true);
    }

    /**
     * Which of these chunks people have changed, read from a closed planet's files: those changed, those that can't be
     * read, and those from before chunks were marked that anyone spent time in. A chunk never made is not among them.
     */
    static Set<ChunkPos> changed(RegionStorageInfo info, Path folder, java.util.Collection<ChunkPos> chunks) throws IOException {
        Set<ChunkPos> out = new HashSet<>();
        java.util.Map<Path, List<ChunkPos>> byFile = new java.util.TreeMap<>();
        for (ChunkPos pos : chunks) byFile.computeIfAbsent(folder.resolve("region").resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca"), k -> new ArrayList<>()).add(pos);
        for (var e : byFile.entrySet()) {
            try (RegionFile file = openIfThere(info, e.getKey())) {
                if (file == null) continue;
                for (ChunkPos pos : e.getValue()) if (file.hasChunk(pos) && touched(file, pos)) out.add(pos);
            }
        }
        return out;
    }

    private static boolean touched(RegionFile file, ChunkPos pos) {
        CompoundTag tag;
        try {
            tag = read(file, pos);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Primordia keeps chunk {} of {}: it can't be read", pos, file.getPath(), e);
            return true;
        }
        if (tag == null) return true;
        int mark = PlanetChanges.saved(tag);
        if (mark >= 0) return mark != PlanetChanges.UNTOUCHED;
        return tag.getLong("InhabitedTime") > 0 || !tag.getList("block_entities", Tag.TAG_COMPOUND).isEmpty();
    }

    private static boolean holdsEntities(@Nullable RegionFile file, ChunkPos pos) {
        if (file == null || !file.hasChunk(pos)) return false;
        try {
            CompoundTag tag = read(file, pos);
            return tag == null || PlanetChanges.holdsMore(tag.getList("Entities", Tag.TAG_COMPOUND));
        } catch (IOException | RuntimeException e) {
            return true;
        }
    }

    @Nullable
    private static CompoundTag read(RegionFile file, ChunkPos pos) throws IOException {
        try (DataInputStream in = file.getChunkDataInputStream(pos)) {
            return in == null ? null : NbtIo.read(in);
        }
    }

    private static void clear(RegionStorageInfo info, Path file, Set<ChunkPos> spare, boolean whole) throws IOException {
        if (!Files.exists(file)) return;
        try (RegionFile r = open(info, file)) {
            for (ChunkPos pos : spare) if (r.hasChunk(pos)) r.clear(pos);
        }
        // A cleared chunk leaves a hole in the file; a file with nothing kept goes altogether.
        if (whole) Files.deleteIfExists(file);
    }

    private static RegionFile open(RegionStorageInfo info, Path file) throws IOException {
        return new RegionFile(info, file, file.getParent(), false);
    }

    @Nullable
    private static RegionFile openIfThere(RegionStorageInfo info, Path file) throws IOException {
        return Files.exists(file) ? open(info, file) : null;
    }

    /** Every chunk a planet's files hold, by the table at the head of each. */
    static List<ChunkPos> held(Path folder) throws IOException {
        List<ChunkPos> out = new ArrayList<>();
        for (Path file : regions(folder.resolve("region"))) {
            Matcher m = REGION.matcher(file.getFileName().toString());
            if (!m.matches()) continue;
            byte[] head;
            try (java.io.InputStream in = Files.newInputStream(file)) {
                head = in.readNBytes(4096);
            }
            ChunkPos first = ChunkPos.minFromRegion(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            for (int i = 0; i + 3 < head.length; i += 4)
                if ((head[i] | head[i + 1] | head[i + 2] | head[i + 3]) != 0) out.add(new ChunkPos(first.x + (i / 4 & 31), first.z + (i / 4 >> 5)));
        }
        return out;
    }

    private static List<Path> regions(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return new ArrayList<>(files.sorted().toList());
        }
    }

    /** Removes a planet's folder with everything in it, and its star's folder if that was the last planet there. */
    static void delete(Path folder) throws IOException {
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        Path star = folder.getParent();
        if (Files.isDirectory(star)) {
            boolean empty;
            try (Stream<Path> left = Files.list(star)) {
                empty = left.findAny().isEmpty();
            }
            if (empty) Files.delete(star);
        }
    }
}
