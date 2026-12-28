package dev.primordia.neoforge.test;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.save.Migrations;
import dev.primordia.neoforge.save.SaveFiles;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Loads the golden save corpus ({@code src/test/resources/save-corpus}) through the real migrations and loaders and
 * reports what went wrong. Layout, one folder per release plus hand-built shapes of older formats:
 * <pre>
 *   save-corpus/&lt;release&gt;/world/primordia_*.snbt   the tag each world file's loader receives
 *   save-corpus/&lt;release&gt;/player.snbt               a player's neoforge:attachments tag
 *   save-corpus/&lt;release&gt;/creatures/&lt;state&gt;.snbt    a whole saved creature in that state (see {@link #checkEntities})
 * </pre>
 * Every file must load with no decode error, no NEWER version, and keep every field: loading and saving again must
 * give back everything the (upgraded) file had.
 */
public final class SaveCorpus {
    private SaveCorpus() {}

    public static final String PROPERTY = "primordia.saveCorpus";

    /**
     * Loads that knowingly drop something that carries no information, or that they put elsewhere. Each entry says what it drops; anything else a
     * load drops is a problem.
     */
    private static final java.util.Map<String, java.util.function.Consumer<CompoundTag>> KNOWN_TRIMS = java.util.Map.of(
            // A city from before squads: its guards who were down are the hurt of the squads it is given (SaveGameTests.oldGarrisonsAreWhoTheyWere).
            "primordia_rival_cities", tag -> tag.getList("Cities", Tag.TAG_COMPOUND).forEach(t -> {
                if (t instanceof CompoundTag c && !c.contains("Garrison")) for (String key : List.of("GuardsDown", "GuardsDownUntil")) c.remove(key);
                // A garrison from before December 2026 grows to the size it has today (the same test).
                if (t instanceof CompoundTag c && !tag.contains(dev.primordia.neoforge.civ.rival.RivalCityData.GARRISONS)) c.remove("Garrison");
            }),
            // A town that has no vehicle, design, build or lost vehicle left is saved with empty lists and not read back. A player's own ("Own") is.
            "primordia_vehicles", tag -> tag.getList("Towns", Tag.TAG_COMPOUND).removeIf(t -> t instanceof CompoundTag c && !c.getBoolean("Own")
                    && java.util.stream.Stream.of("Shelf", "Fleet", "Builds", "Lost", "Wrecks").allMatch(k -> c.getList(k, Tag.TAG_COMPOUND).isEmpty())));

    public static Path root() {
        String p = System.getProperty(PROPERTY);
        Path dir = p != null ? Path.of(p) : Path.of("..", "src", "test", "resources", "save-corpus");
        if (!Files.isDirectory(dir)) throw new IllegalStateException("No save corpus at " + dir.toAbsolutePath());
        return dir;
    }

    public static List<Path> sets(Path root) throws IOException {
        try (Stream<Path> s = Files.list(root)) {
            return s.filter(Files::isDirectory).sorted().toList();
        }
    }

    /** Release folders (named like {@code 0.24.6}), oldest first. */
    public static List<Path> releases(Path root) throws IOException {
        return sets(root).stream().filter(d -> d.getFileName().toString().matches("\\d+(\\.\\d+)+"))
                .sorted(Comparator.comparing(d -> versionKey(d.getFileName().toString()))).toList();
    }

    private static String versionKey(String v) {
        StringBuilder b = new StringBuilder();
        for (String part : v.split("\\.")) b.append(String.format("%06d.", Integer.parseInt(part)));
        return b.toString();
    }

    public static CompoundTag read(Path file) throws Exception {
        return TagParser.parseTag(Files.readString(file, StandardCharsets.UTF_8));
    }

    /** Problems found loading one set; empty when it all loads. */
    public static List<String> check(Path set, HolderLookup.Provider provider) throws Exception {
        List<String> problems = new ArrayList<>();
        Path world = set.resolve("world");
        if (Files.isDirectory(world)) {
            try (Stream<Path> files = Files.list(world)) {
                for (Path f : files.sorted().toList()) {
                    String name = f.getFileName().toString().replaceFirst("\\.snbt$", "");
                    SaveFiles.WorldFile wf = SaveFiles.WORLD.get(name);
                    if (wf == null) {
                        problems.add(name + ": not a known world file (add it to SaveFiles)");
                        continue;
                    }
                    checkWorld(wf, read(f), provider, problems);
                }
            }
        }
        Path player = set.resolve("player.snbt");
        if (Files.exists(player)) {
            CompoundTag all = read(player);
            for (String id : all.getAllKeys()) {
                SaveFiles.PlayerFile pf = SaveFiles.PLAYER.values().stream()
                        .filter(x -> SaveFiles.attachmentId(x.name()).equals(id)).findFirst().orElse(null);
                if (pf == null) {
                    problems.add(id + ": not a known player attachment (add it to SaveFiles)");
                    continue;
                }
                checkPlayer(pf, all.get(id), problems);
            }
        }
        for (SaveFiles.PlayerFile cf : SaveFiles.CHUNK.values()) {
            Path chunk = set.resolve("chunks").resolve(cf.name() + ".snbt");
            if (Files.exists(chunk)) checkPlayer(cf, read(chunk), problems);
        }
        return problems;
    }

    private static void checkWorld(SaveFiles.WorldFile wf, CompoundTag saved, HolderLookup.Provider provider, List<String> problems) {
        String where = wf.name();
        int version = saved.getInt(Versioned.TAG);
        if (wf.migrations().outcome(version) == Migrations.Outcome.NEWER) {
            problems.add(where + ": v" + version + " is newer than this code's v" + wf.migrations().current());
        }
        CompoundTag expected = wf.migrations().upgrade(version, saved.copy());
        CompoundTag again;
        try {
            var loaded = wf.factory().deserializer().apply(saved.copy(), provider);
            again = loaded.save(new CompoundTag(), provider);
        } catch (RuntimeException e) {
            problems.add(where + ": failed to load: " + e);
            return;
        }
        expected.remove(Versioned.TAG);
        again.remove(Versioned.TAG);
        var known = KNOWN_TRIMS.get(wf.name());
        if (known != null) known.accept(expected);
        kept(where, expected, again, problems);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void checkPlayer(SaveFiles.PlayerFile pf, Tag saved, List<String> problems) {
        String where = SaveFiles.attachmentId(pf.name());
        Tag expected = saved.copy();
        if (pf.migrations() != null) {
            Dynamic<Tag> in = new Dynamic<>(NbtOps.INSTANCE, saved.copy());
            int version = in.get(Versioned.FIELD).asInt(0);
            if (pf.migrations().outcome(version) == Migrations.Outcome.NEWER) {
                problems.add(where + ": v" + version + " is newer than this code's v" + pf.migrations().current());
            }
            expected = ((Dynamic<Tag>) pf.migrations().upgrade(version, in)).remove(Versioned.FIELD).getValue();
        }
        var decoded = ((com.mojang.serialization.Codec) pf.codec()).parse(NbtOps.INSTANCE, saved.copy());
        if (decoded.error().isPresent()) {
            problems.add(where + ": failed to decode: " + ((com.mojang.serialization.DataResult.Error<?>) decoded.error().get()).message());
            return;
        }
        var encoded = ((com.mojang.serialization.Codec) pf.codec()).encodeStart(NbtOps.INSTANCE, decoded.getOrThrow());
        Tag again = (Tag) encoded.getOrThrow();
        if (again instanceof CompoundTag c) c.remove(Versioned.FIELD);
        kept(where, expected, again, problems);
    }

    /** The keys a creature wrote at the top level of its tag before {@code CreatureRecord} (v0). */
    static final List<String> LOOSE_CREATURE_KEYS = List.of("Genome", "Order", "KeptAt", "MoultDay", "FedSinceMoult", "GrowTicks",
            "Heatproof", "PrimordiaOwner", "TribeTool", "ColourVariant", "Rank", "AlphaPart", "DownedTicks", "ApexGuarding", "WildSpawn",
            "WildSpawnVersion", "ImpressedBy", "HerdNest", "PrimordiaBond", "Job", "JobPost", "Carried");

    /** The saved creatures of every set ({@code <set>/creatures/*.snbt}), as {@code folder/file} to tag. */
    public static java.util.Map<String, CompoundTag> creatures(Path root) throws Exception {
        java.util.Map<String, CompoundTag> out = new java.util.TreeMap<>();
        for (Path set : sets(root)) {
            for (SaveFiles.EntityFile ef : SaveFiles.ENTITY.values()) {
                Path dir = set.resolve(ef.folder());
                if (!Files.isDirectory(dir)) continue;
                try (Stream<Path> files = Files.list(dir)) {
                    for (Path f : files.sorted().toList()) out.put(set.getFileName() + "/" + ef.folder() + "/" + f.getFileName(), read(f));
                }
            }
        }
        return out;
    }

    /**
     * Checks one saved creature: its record reads with no error and no newer version; a creature loads it and saves
     * every field the record held (loading may add some, such as a wild mark's amphibious flag); the save holds none
     * of the v0 loose keys; and loading that save and saving again gives an equal record (the round trip).
     */
    public static void checkCreature(String where, CompoundTag saved, net.minecraft.server.level.ServerLevel level, List<String> problems) {
        var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag recordTag = dev.primordia.neoforge.entity.CreatureRecord.recordTag(saved);
        int version = new Dynamic<>(NbtOps.INSTANCE, recordTag).get(Versioned.FIELD).asInt(0);
        var chain = dev.primordia.neoforge.save.SaveFormats.CREATURE;
        if (chain.outcome(version) == Migrations.Outcome.NEWER) problems.add(where + ": v" + version + " is newer than this code's v" + chain.current());
        var read = dev.primordia.neoforge.entity.CreatureRecord.CODEC.parse(ops, recordTag);
        if (read.error().isPresent()) {
            problems.add(where + ": record failed to decode: " + read.error().get().message());
            return;
        }
        CompoundTag expected = (CompoundTag) dev.primordia.neoforge.entity.CreatureRecord.CODEC.encodeStart(ops, read.getOrThrow()).getOrThrow();
        // Spent on load: an old-world creature either takes its drain mark (kept below as wild.mark) or stays for good.
        if (expected.get("wild") instanceof CompoundTag w) w.remove("pre_spawner");
        CompoundTag once, twice;
        try {
            once = saveAgain(saved, level);
            twice = saveAgain(once, level);
        } catch (RuntimeException e) {
            problems.add(where + ": failed to load: " + e);
            return;
        }
        for (String k : LOOSE_CREATURE_KEYS) if (once.contains(k)) problems.add(where + ": saved the loose key " + k + " again");
        Tag first = once.get(dev.primordia.neoforge.entity.CreatureRecord.KEY), second = twice.get(dev.primordia.neoforge.entity.CreatureRecord.KEY);
        if (first == null || second == null) {
            problems.add(where + ": saved no " + dev.primordia.neoforge.entity.CreatureRecord.KEY);
            return;
        }
        kept(where, expected, first, problems);
        kept(where + " (round trip)", first, second, problems);
        kept(where + " (round trip, back)", second, first, problems);
    }

    private static CompoundTag saveAgain(CompoundTag tag, net.minecraft.server.level.ServerLevel level) {
        var e = net.minecraft.world.entity.EntityType.create(tag.copy(), level)
                .orElseThrow(() -> new IllegalStateException("no entity for id " + tag.getString("id")));
        CompoundTag out = new CompoundTag();
        e.saveWithoutId(out);
        out.putString("id", tag.getString("id"));
        return out;
    }

    /** Adds a problem for every field or value in {@code expected} that {@code actual} lost or changed. */
    static void kept(String path, Tag expected, Tag actual, List<String> problems) {
        if (expected instanceof CompoundTag e) {
            if (!(actual instanceof CompoundTag a)) {
                problems.add(path + ": was a compound, saved again as " + actual);
                return;
            }
            for (String k : e.getAllKeys()) {
                // Codecs leave out an optional field at its default, so an empty list or compound may come back absent.
                if (!a.contains(k) && e.get(k) instanceof CollectionTag<?> l && l.isEmpty()) continue;
                if (!a.contains(k) && e.get(k) instanceof CompoundTag c && c.isEmpty()) continue;
                if (!a.contains(k)) problems.add(path + "." + k + ": dropped");
                else kept(path + "." + k, e.get(k), a.get(k), problems);
            }
        } else if (expected instanceof CollectionTag<?> e) {
            if (!(actual instanceof CollectionTag<?> a) || a.size() != e.size()) {
                problems.add(path + ": " + e.size() + " entries, saved again with "
                        + (actual instanceof CollectionTag<?> a2 ? a2.size() : actual));
                return;
            }
            // Entries can come back in another order (maps saved as lists), so match each one to an unused entry.
            List<Tag> left = new ArrayList<>(a);
            for (int i = 0; i < e.size(); i++) {
                Tag want = e.get(i);
                Tag match = null;
                for (Tag t : left) {
                    List<String> sub = new ArrayList<>();
                    kept(path, want, t, sub);
                    if (sub.isEmpty()) { match = t; break; }
                }
                if (match != null) left.remove(match);
                else if (left.size() == 1) kept(path + "[" + i + "]", want, left.remove(0), problems);
                else problems.add(path + "[" + i + "]: no entry saved again matches " + want);
            }
        } else if (!expected.equals(actual)) {
            problems.add(path + ": " + expected + " saved again as " + actual);
        }
    }
}
