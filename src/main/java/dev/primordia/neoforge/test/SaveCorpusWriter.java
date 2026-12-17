package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.save.SaveFiles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Development only: writes the golden save corpus for this release. Run
 * {@code ./gradlew runGameTestServer -PwriteSaveCorpus}; while the game tests play, it looks at every Primordia world
 * file and every mock player's attachments every tick and keeps the fullest copy of each, as the real save code
 * writes it. When the server stops it writes them to {@code src/test/resources/save-corpus/<mod version>/} as SNBT,
 * one {@code world/<file>.snbt} per world file (the tag the file's loader receives) and one {@code player.snbt} (a
 * player's {@code neoforge:attachments} tag).
 *
 * <p>Nothing here runs unless {@value #PROPERTY} is set.
 */
public final class SaveCorpusWriter {
    private SaveCorpusWriter() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String PROPERTY = "primordia.saveCorpus.write";

    private static final Map<String, CompoundTag> WORLD = new HashMap<>();
    private static final Map<String, Tag> PLAYER = new HashMap<>();

    public static void registerIfAsked() {
        if (System.getProperty(PROPERTY) == null) return;
        NeoForge.EVENT_BUS.addListener(SaveCorpusWriter::tick);
        NeoForge.EVENT_BUS.addListener(SaveCorpusWriter::stopping);
    }

    private static void tick(ServerTickEvent.Post e) {
        snapshot(e.getServer());
    }

    /**
     * Looks at every file now. Game tests that tidy their towns and tribes away call this first, so data that lives
     * only within one test still reaches the corpus. Does nothing unless the corpus is being written.
     */
    public static void snapshot(MinecraftServer server) {
        if (System.getProperty(PROPERTY) == null) return;
        var provider = server.registryAccess();
        for (SaveFiles.WorldFile f : SaveFiles.WORLD.values()) {
            SavedData d = server.overworld().getDataStorage().get(f.factory(), f.name());
            if (d != null) keepFullest(WORLD, f.name(), d.save(new CompoundTag(), provider));
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CompoundTag all = p.serializeAttachments(provider);
            if (all == null) continue;
            for (String name : SaveFiles.PLAYER.keySet()) {
                Tag t = all.get(SaveFiles.attachmentId(name));
                if (t != null) keepFullest(PLAYER, name, t);
            }
        }
    }

    /**
     * Keeps the fullest copy that stays under {@link #MAX_BYTES}: the species registry, for one, grows past a megabyte
     * over a whole run, and an earlier, smaller copy is just as real.
     */
    private static <T extends Tag> void keepFullest(Map<String, T> into, String name, T tag) {
        T had = into.get(name);
        int size = tag.sizeInBytes();
        boolean fits = size <= MAX_BYTES;
        if (had == null || (fits && (size > had.sizeInBytes() || had.sizeInBytes() > MAX_BYTES))) into.put(name, tag);
    }

    private static final int MAX_BYTES = 24 * 1024;

    private static void stopping(ServerStoppingEvent e) {
        String version = net.neoforged.fml.ModList.get().getModContainerById(Primordia.MODID).orElseThrow()
                .getModInfo().getVersion().toString();
        Path dir = Path.of(System.getProperty(PROPERTY)).resolve(version);
        try {
            Files.createDirectories(dir.resolve("world"));
            for (var w : WORLD.entrySet()) write(dir.resolve("world").resolve(w.getKey() + ".snbt"), w.getValue());
            CompoundTag player = new CompoundTag();
            for (var p : PLAYER.entrySet()) player.put(SaveFiles.attachmentId(p.getKey()), p.getValue());
            write(dir.resolve("player.snbt"), player);
            LOG.info("Save corpus for {} written to {}: {} world files, {} player attachments", version, dir, WORLD.size(), PLAYER.size());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not write the save corpus to " + dir, ex);
        }
    }

    private static void write(Path file, CompoundTag tag) throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        String snbt = new SnbtPrinterTagVisitor().visit(tag);
        if (!TagParser.parseTag(snbt).equals(tag)) throw new IllegalStateException("SNBT doesn't read back the same: " + file);
        Files.writeString(file, snbt + "\n", StandardCharsets.UTF_8);
    }
}
