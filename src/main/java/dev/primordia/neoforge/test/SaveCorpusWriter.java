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
 * player's {@code neoforge:attachments} tag), plus {@code creatures/<state>.snbt}: the fullest saved creature in each
 * state (wild, pack, downed and so on; see {@link #creatureStates}).
 *
 * <p>{@code -PwriteSaveCorpus=<folder>} writes there instead, for one group of tests out of several ({@link TestGroups}):
 * each player attachment in a file of its own ({@code player/<name>.snbt}), and {@code sizes.txt} with how full each file
 * is, from which {@code .github/ci/merge_saves.py} takes the fullest copy any group had. CI does this for each release.
 *
 * <p>Nothing here runs unless {@value #PROPERTY} is set.
 */
public final class SaveCorpusWriter {
    private SaveCorpusWriter() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String PROPERTY = "primordia.saveCorpus.write";

    /** Set when this run is one group of several. */
    public static final String PARTS = "primordia.saveCorpus.parts";

    private static final Map<String, CompoundTag> WORLD = new HashMap<>();
    private static final Map<String, Tag> PLAYER = new HashMap<>();
    /** World files that had grown past {@link #MAX_BYTES}, and the tick to look at each again. */
    private static final Map<String, Integer> LOOK_AGAIN = new HashMap<>();
    private static final Map<String, CompoundTag> CREATURES = new HashMap<>();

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
            if (server.getTickCount() < LOOK_AGAIN.getOrDefault(f.name(), 0)) continue;
            SavedData d = server.overworld().getDataStorage().get(f.factory(), f.name());
            if (d == null) continue;
            CompoundTag tag = d.save(new CompoundTag(), provider);
            keepFullest(WORLD, f.name(), tag);
            // Too big to keep: saving it every tick (the species registry, with every test's species) stalls the run.
            if (tag.sizeInBytes() > MAX_BYTES) LOOK_AGAIN.put(f.name(), server.getTickCount() + OVERSIZED_WAIT);
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            CompoundTag all = p.serializeAttachments(provider);
            if (all == null) continue;
            for (String name : SaveFiles.PLAYER.keySet()) {
                Tag t = all.get(SaveFiles.attachmentId(name));
                if (t != null) keepFullest(PLAYER, name, t);
            }
        }
        if (server.getTickCount() % 10 == 0) {
            for (var level : server.getAllLevels()) {
                for (var e : level.getAllEntities()) {
                    if (!(e instanceof dev.primordia.neoforge.entity.CreatureEntity c) || !c.isAlive()) continue;
                    java.util.List<String> states = creatureStates(c);
                    if (states.isEmpty()) continue;
                    CompoundTag tag = new CompoundTag();
                    c.saveWithoutId(tag);
                    tag.putString("id", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(c.getType()).toString());
                    for (String s : states) keepFullest(CREATURES, s, tag);
                }
            }
        }
    }

    /** The corpus states a creature shows (one creature can fill several): each gets its fullest saved copy. */
    static java.util.List<String> creatureStates(dev.primordia.neoforge.entity.CreatureEntity c) {
        java.util.List<String> out = new java.util.ArrayList<>();
        var mark = c.wildMark();
        if (mark != null) {
            out.add("wild");
            var ctx = mark.context;
            if (ctx == dev.primordia.core.wild.spawn.Niche.Context.AIR) out.add("wild-flying");
            else if (ctx != dev.primordia.core.wild.spawn.Niche.Context.LAND) out.add("wild-swimming");
        }
        if (c.isTame() && c.groupOwner().isEmpty()) out.add("pack");
        if (c.order() == dev.primordia.core.companion.Order.NEST) out.add("nest-resident");
        if (c.homeNest() != null) out.add("herd-member");
        if (c.groupOwner().isPresent() && c.work.job() != dev.primordia.core.work.Job.NONE) out.add("tribe-kin-with-job");
        if (c.isDowned()) out.add("downed");
        if (!c.alphaPart().isEmpty()) out.add("alpha");
        if (!c.guarding().isEmpty()) out.add("apex-guard");
        if (c.isBaby()) out.add("baby");
        return out;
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
    private static final int OVERSIZED_WAIT = 1200;

    private static void stopping(ServerStoppingEvent e) {
        String version = net.neoforged.fml.ModList.get().getModContainerById(Primordia.MODID).orElseThrow()
                .getModInfo().getVersion().toString();
        Path dir = Path.of(System.getProperty(PROPERTY)).resolve(version);
        try {
            Files.createDirectories(dir.resolve("world"));
            for (var w : WORLD.entrySet()) write(dir.resolve("world").resolve(w.getKey() + ".snbt"), w.getValue());
            if (System.getProperty(PARTS) == null) {
                CompoundTag player = new CompoundTag();
                for (var p : PLAYER.entrySet()) player.put(SaveFiles.attachmentId(p.getKey()), p.getValue());
                write(dir.resolve("player.snbt"), player);
            } else {
                parts(dir);
            }
            if (!CREATURES.isEmpty()) {
                Files.createDirectories(dir.resolve("creatures"));
                for (var c : CREATURES.entrySet()) write(dir.resolve("creatures").resolve(c.getKey() + ".snbt"), c.getValue());
            }
            LOG.info("Save corpus for {} written to {}: {} world files, {} player attachments", version, dir, WORLD.size(), PLAYER.size());
        } catch (Exception ex) {
            throw new IllegalStateException("Could not write the save corpus to " + dir, ex);
        }
    }

    /** What a group's saves need besides, to be put together with the other groups'. */
    private static void parts(Path dir) throws Exception {
        java.util.List<String> sizes = new java.util.ArrayList<>();
        WORLD.forEach((name, tag) -> sizes.add("world/" + name + " " + tag.sizeInBytes()));
        CREATURES.forEach((name, tag) -> sizes.add("creatures/" + name + " " + tag.sizeInBytes()));
        Files.createDirectories(dir.resolve("player"));
        for (var p : PLAYER.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.put(SaveFiles.attachmentId(p.getKey()), p.getValue());
            write(dir.resolve("player").resolve(p.getKey() + ".snbt"), one);
            sizes.add("player/" + p.getKey() + " " + p.getValue().sizeInBytes());
        }
        Files.write(dir.resolve("sizes.txt"), sizes);
    }

    private static void write(Path file, CompoundTag tag) throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        String snbt = new SnbtPrinterTagVisitor().visit(tag);
        if (!TagParser.parseTag(snbt).equals(tag)) throw new IllegalStateException("SNBT doesn't read back the same: " + file);
        Files.writeString(file, snbt + "\n", StandardCharsets.UTF_8);
    }
}
