package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.save.Backups;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.ClockData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFiles;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The world store base: files saved as they were, dirty on every change, and the backup taken before an upgrade. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WorldStoreGameTests {
    private WorldStoreGameTests() {}

    /**
     * Fields a load fills in with defaults when an older file lacks them, as the hand-written load did too. Each entry
     * takes those fields off the saved-again copy where the old file had none; anything else added is a problem.
     */
    private static final java.util.Map<String, java.util.function.BiConsumer<CompoundTag, CompoundTag>> KNOWN_FILLS = java.util.Map.of(
            // Job system v2: a tribe saved before it gets no locks, no pins and the catalogue's job order.
            "primordia_tribe_work", (expected, again) -> {
                java.util.Map<java.util.UUID, CompoundTag> before = new java.util.HashMap<>();
                for (var t : expected.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND))
                    if (t instanceof CompoundTag c && c.hasUUID("Tribe")) before.put(c.getUUID("Tribe"), c);
                for (var t : again.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                    if (!(t instanceof CompoundTag c) || !c.hasUUID("Tribe")) continue;
                    CompoundTag old = before.get(c.getUUID("Tribe"));
                    if (old == null) continue;
                    for (String k : List.of("Locked", "Pins", "JobOrder")) if (!old.contains(k)) c.remove(k);
                }
            });

    /**
     * Every corpus file of a store on the base saves back exactly as it was (after its upgrade steps): nothing lost,
     * and nothing added either, so the move to codecs changed no file's shape.
     */
    @GameTest(template = "floor", batch = "save")
    public static void storesSaveTheirFilesUnchanged(GameTestHelper helper) throws Exception {
        var provider = helper.getLevel().registryAccess();
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (var set : SaveCorpus.sets(SaveCorpus.root())) {
            var world = set.resolve("world");
            if (!Files.isDirectory(world)) continue;
            for (SaveFiles.WorldFile wf : SaveFiles.WORLD.values()) {
                var file = world.resolve(wf.name() + ".snbt");
                if (!Files.exists(file)) continue;
                CompoundTag saved = SaveCorpus.read(file);
                var loaded = wf.factory().deserializer().apply(saved.copy(), provider);
                if (!(loaded instanceof WorldStore<?>)) continue;
                checked++;
                CompoundTag expected = wf.migrations().upgrade(saved.getInt(Versioned.TAG), saved.copy());
                CompoundTag again = loaded.save(new CompoundTag(), provider);
                helper.assertTrue(again.getInt(Versioned.TAG) == wf.migrations().current(), wf.name() + " is stamped with its version");
                expected.remove(Versioned.TAG);
                again.remove(Versioned.TAG);
                String where = set.getFileName() + "/" + wf.name();
                var filled = KNOWN_FILLS.get(wf.name());
                if (filled != null) filled.accept(expected, again);
                SaveCorpus.kept(where, expected, again, problems);
                SaveCorpus.kept(where + " (added)", again, expected, problems);
            }
        }
        List<String> notStores = new ArrayList<>();
        for (SaveFiles.WorldFile wf : SaveFiles.WORLD.values())
            if (!(wf.factory().constructor().get() instanceof WorldStore<?>)) notStores.add(wf.name());
        helper.assertTrue(notStores.isEmpty(), "Every world file is a store: " + notStores);
        helper.assertTrue(checked >= SaveFiles.WORLD.size(), "Every store has a corpus file to check (" + checked + " of " + SaveFiles.WORLD.size() + ")");
        helper.assertTrue(problems.isEmpty(), problems.size() + " stores saved a file differently:\n  " + String.join("\n  ", problems));
        helper.succeed();
    }

    /** An edit made by code another edit runs (a siege's step ending the siege) lands in the same copy, not lost. */
    @GameTest(template = "floor", batch = "save")
    public static void anEditInsideAnEditKeepsBoth(GameTestHelper helper) {
        var claims = dev.primordia.neoforge.claim.ClaimData.FACTORY.constructor().get();
        var a = dev.primordia.core.claim.Claimant.player(UUID.randomUUID());
        claims.edit(m -> {
            m.claim(new dev.primordia.core.claim.ChunkRef("minecraft:overworld", 0, 0), a, 0);
            helper.assertTrue(claims.map().total() == 1, "Code inside the edit sees the edit's own change");
            return claims.edit(n -> n.claim(new dev.primordia.core.claim.ChunkRef("minecraft:overworld", 1, 0), a, 0));
        });
        helper.assertTrue(claims.map().total() == 2, "Both claims kept: " + claims.map().total());
        helper.assertTrue(claims.isDirty(), "The edit marked the store");
        helper.succeed();
    }

    /** A change marks the store dirty by itself; an update that changes nothing doesn't. */
    @GameTest(template = "floor", batch = "save")
    public static void changesMarkTheStoreDirty(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        TownSavedData towns = TownSavedData.FACTORY.constructor().get();
        helper.assertFalse(towns.isDirty(), "A new store starts clean");
        UUID id = UUID.randomUUID();
        towns.put(new Town(id, UUID.randomUUID(), "Testmere", new Town.Hall("minecraft:overworld", 0, 64, 0), TownStyle.parse(""), 3, 1, 1));
        helper.assertTrue(towns.isDirty(), "Adding a town marks the store dirty");
        towns.setDirty(false);
        towns.removePost(id, UUID.randomUUID());
        towns.update(d -> d);
        towns.setLook(id, CityKit.Look.HEARTH);
        helper.assertFalse(towns.isDirty(), "Changes that change nothing leave it clean");
        towns.setLook(id, CityKit.Look.MERCHANT);
        helper.assertTrue(towns.isDirty(), "Setting a look marks it dirty");

        OwnershipData owners = OwnershipData.FACTORY.constructor().get();
        helper.assertTrue(owners.removeMember(UUID.randomUUID()).isEmpty() && !owners.isDirty(), "Removing no one leaves ownership clean");

        ClockData clock = ClockData.get(server);
        clock.setDirty(false);
        WorldClock.schedule(server, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "store_test"), "k", 1_000_000, new CompoundTag());
        helper.assertTrue(clock.isDirty(), "Scheduling a job marks the clock dirty");
        var before = clock.get();
        WorldClock.cancel(server, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "store_test"), "k");
        helper.assertTrue(before.find(Primordia.MODID + ":store_test", "k").isPresent() && clock.get().find(Primordia.MODID + ":store_test", "k").isEmpty(),
                "An edit changes a copy, so a value read earlier stays as it was");
        helper.succeed();
    }

    /**
     * A restart, for one store: saves it as the game would, reads the file back into a fresh store and puts that in the
     * world's data in place of the old one. Returns the fresh store.
     */
    public static <S extends WorldStore<?>> S reload(net.minecraft.server.MinecraftServer server, WorldStore.Kind<?, S> kind) {
        var registries = server.registryAccess();
        CompoundTag saved = kind.get(server).save(new CompoundTag(), registries);
        S back = kind.factory().deserializer().apply(saved, registries);
        server.overworld().getDataStorage().set(kind.name(), back);
        return back;
    }

    /** A backup zips this world's Primordia files into primordia-backups. */
    @GameTest(template = "floor", batch = "save")
    public static void backupZipsTheWorldFiles(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer();
        // Data files are written on an IO thread, so the test writes its own file rather than wait for one.
        var mine = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/primordia_backup_test.dat");
        Files.createDirectories(mine.getParent());
        Files.writeString(mine, "test");
        try {
            var zip = SaveBackups.take(server, "for a test");
            helper.assertTrue(zip != null && Files.exists(zip), "The backup was written");
            helper.assertTrue(zip.getParent().getFileName().toString().equals(Backups.FOLDER), "It is in the backups folder: " + zip);
            try (var z = new java.util.zip.ZipFile(zip.toFile())) {
                helper.assertTrue(z.getEntry("data/primordia_backup_test.dat") != null, "It holds the world's Primordia files");
                helper.assertTrue(z.stream().noneMatch(e -> e.getName().startsWith("region/")), "It holds nothing else of the world");
            }
        } finally {
            Files.deleteIfExists(mine);
        }
        helper.succeed();
    }
}
