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
 * is. {@code .github/ci/merge_saves.py} takes the fullest copy any group had, and others that show fields it lacks: so a group
 * also keeps each copy that showed a field for the first time ({@code <file>~<n>.snbt}). CI does this for each release.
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
            else if (mark.aquatic()) out.add("wild-swimming");
        }
        if (c.isTame() && c.getOwnerUUID() != null && c.groupOwner().isEmpty()) out.add("pack"); // some tests tame one for nobody, which the game lets go on load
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
        if (!asText(tag)) return;
        T had = into.get(name);
        int size = tag.sizeInBytes();
        boolean fits = size <= MAX_BYTES;
        if (fits && System.getProperty(PARTS) != null) keepNewFields(folder(into) + name, tag, size);
        if (had == null || (fits && (size > had.sizeInBytes() || had.sizeInBytes() > MAX_BYTES))) into.put(name, tag);
    }

    /**
     * Whether a tag can be written as text and read back. A list of a number and a word, as in a line with both that waits
     * for someone, is kept with a nameless field round each, which a saved world holds but SNBT has no way to say.
     */
    private static boolean asText(Tag tag) {
        if (tag instanceof CompoundTag c) return !c.contains("") && c.getAllKeys().stream().allMatch(k -> asText(c.get(k)));
        return !(tag instanceof net.minecraft.nbt.ListTag l) || l.stream().allMatch(SaveCorpusWriter::asText);
    }

    /** Copies that showed a field no earlier copy of the file had, by the file's place in the group's folder. */
    private static final Map<String, java.util.List<Tag>> SHOWED = new java.util.TreeMap<>();
    private static final Map<String, java.util.Set<String>> FIELDS = new HashMap<>();
    private static final Map<String, Integer> LAST_SIZE = new HashMap<>();
    /** Enough for any file; a file with names for keys would go on for ever. */
    private static final int MAX_COPIES = 40;

    private static String folder(Map<String, ?> of) {
        return of == WORLD ? "world/" : of == PLAYER ? "player/" : "creatures/";
    }

    private static void keepNewFields(String file, Tag tag, int size) {
        Integer last = LAST_SIZE.put(file, size);
        if (last != null && last == size) return; // most ticks change nothing
        java.util.List<Tag> kept = SHOWED.computeIfAbsent(file, k -> new java.util.ArrayList<>());
        if (kept.size() < MAX_COPIES && addFields(tag, FIELDS.computeIfAbsent(file, k -> new java.util.HashSet<>()))) kept.add(tag.copy());
    }

    /** Adds the names of the tag's fields; true if any was new. Keys that aren't plain words are ids, not fields. */
    private static boolean addFields(Tag tag, java.util.Set<String> into) {
        boolean added = false;
        if (tag instanceof CompoundTag c) {
            for (String k : c.getAllKeys()) {
                if (FIELD.matcher(k).matches()) added |= into.add(k);
                added |= addFields(c.get(k), into);
            }
        } else if (tag instanceof net.minecraft.nbt.ListTag l) {
            for (Tag t : l) added |= addFields(t, into);
        }
        return added;
    }

    private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile("[A-Za-z_]\\w*");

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
        for (String folder : new String[]{"player", "creatures"}) Files.createDirectories(dir.resolve(folder));
        for (var p : PLAYER.entrySet()) {
            write(dir.resolve("player").resolve(p.getKey() + ".snbt"), attachment(p.getKey(), p.getValue()));
            sizes.add("player/" + p.getKey() + " " + p.getValue().sizeInBytes());
        }
        for (var s : SHOWED.entrySet()) {
            int n = 0;
            for (Tag tag : s.getValue()) {
                String name = s.getKey() + "~" + ++n;
                String player = s.getKey().startsWith("player/") ? s.getKey().substring("player/".length()) : null;
                write(dir.resolve(name + ".snbt"), player != null ? attachment(player, tag) : (CompoundTag) tag);
                sizes.add(name + " " + tag.sizeInBytes());
            }
        }
        Files.write(dir.resolve("sizes.txt"), sizes);
    }

    private static CompoundTag attachment(String name, Tag value) {
        CompoundTag one = new CompoundTag();
        one.put(SaveFiles.attachmentId(name), value);
        return one;
    }

    private static void write(Path file, CompoundTag tag) throws IOException {
        String snbt = new SnbtPrinterTagVisitor().visit(tag);
        try {
            if (!TagParser.parseTag(snbt).equals(tag)) throw new IllegalStateException("SNBT doesn't read back the same: " + file);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            int at = Math.max(0, e.getCursor() - 200);
            throw new IllegalStateException("SNBT can't be read back: " + file + ", after " + snbt.substring(at, Math.min(snbt.length(), e.getCursor() + 80)), e);
        }
        Files.writeString(file, snbt + "\n", StandardCharsets.UTF_8);
    }
}
