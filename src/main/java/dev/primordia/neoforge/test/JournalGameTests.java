package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.journal.DnaSource;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.journal.LifeStats;
import dev.primordia.core.journal.LifeStats.Stat;
import dev.primordia.core.journal.PartFind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.JournalCodecs;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.SyncStatsPayload;
import dev.primordia.neoforge.progress.PlayerStats;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.voyage.Deeds;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for the creature journal (0.9.0): what the game records, and that it saves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class JournalGameTests {
    private JournalGameTests() {}

    private static CreatureEntity wild(GameTestHelper helper) {
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 5));
        wild.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(wild.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        wild.setNoAi(true);
        return wild;
    }

    /** An alpha is one of its herd's species wherever the species is kept, and still reads as an alpha itself. */
    @GameTest(template = "floor", batch = "journal")
    public static void anAlphaCountsAsItsHerdsSpecies(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        CreatureEntity alpha = wild(helper), other = wild(helper);
        other.setGenome(alpha.genome().orElseThrow());
        var plainBody = alpha.genome().orElseThrow();
        String species = Social.species(alpha), name = plainBody.name();
        alpha.makeAlpha(java.util.List.of(dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:spikes_back").orElseThrow()));
        helper.assertTrue(alpha.getName().getString().equals("Alpha " + name) && alpha.speciesName().equals(name), "Shown as an alpha, of its herd's species: "
                + alpha.getName().getString() + " / " + alpha.speciesName());
        helper.assertTrue(!alpha.genome().orElseThrow().equals(plainBody) && alpha.speciesBody().orElseThrow().equals(plainBody), "Its extra part isn't its species'");

        Social.killed(p, alpha, 5);
        Social.killed(p, other, 5);
        Journal j = Journals.get(p);
        helper.assertTrue(j.species().size() == 1 && j.species().get(species).hunted() == 2 && j.species().get(species).name().equals(name),
                "The alpha first, then its herd: one entry under the species' name: " + j.species());
        helper.assertTrue(j.chronicle().entries().stream().noneMatch(e -> e.subject().startsWith("Alpha ")), "Nor in the chronicle: " + j.chronicle());

        // A journal and a registry from before: the alpha's name was kept as the species'.
        var registry = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server);
        registry.ensureWild(plainBody, name);
        p.setData(Primordia.JOURNAL, Journal.EMPTY.hunt(species, "Alpha " + name, 1).hunt(species, name, 2));
        Journals.plainNames(p);
        var mended = Journals.get(p).species().get(species);
        helper.assertTrue(mended.name().equals(name) && mended.hunted() == 2 && mended.firstMetDay() == 1, "Joining puts it right and loses nothing: " + mended);
        p.setData(Primordia.JOURNAL, Journal.EMPTY.hunt(species, "Alpha " + name, 1));
        p.moveTo(alpha.getX(), alpha.getY(), alpha.getZ());
        Journals.spotTick(p);
        helper.assertTrue(Journals.get(p).species().get(species).name().equals(name), "So does seeing one");
        var kept = dev.primordia.core.species.Species.wild(plainBody, "Alpha " + name);
        helper.assertTrue(dev.primordia.neoforge.species.SpeciesRegistry.plainName(kept).name().equals(name), "And the world's own list of species");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "journal")
    public static void journalRecordsHuntsDnaAndParts(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()))); // DNA needs a hatched creature (0.15.2)
        CreatureEntity wild = wild(helper);
        String species = Social.species(wild);
        helper.assertTrue(!species.isEmpty(), "A wild creature has a species");
        helper.assertTrue(Journals.get(p).species().isEmpty(), "A new player's journal is empty");

        Social.killed(p, wild, 5);
        Journal j = Journals.get(p);
        helper.assertTrue(j.hasMet(species) && j.species().get(species).hunted() == 1, "A kill is a hunt: " + j.species());
        helper.assertTrue(j.dnaFrom(DnaSource.NEW_SPECIES) > 0, "The first-meeting bonus is filed under new species: " + j.dnaBySource());
        helper.assertTrue(Journals.species(p).get(0).reputation() == dev.primordia.neoforge.faction.Relations.standing(p, species),
                "The species page reads reputation from evolution data");

        Progression.giveDna(p, 12, "hunt");
        helper.assertTrue(Journals.get(p).dnaFrom(DnaSource.HUNTING) == 12, "Hunting DNA is recorded");

        String part = "primordia:mouth_crusher";
        Evolution.set(p, Evolution.get(p).withDna(0));
        helper.assertTrue(Progression.unlockPart(p, part, PartFind.FOSSIL), "Part unlocks");
        helper.assertTrue(Journals.get(p).parts().get(part) == PartFind.FOSSIL, "Part find recorded");
        helper.assertTrue(Journals.parts(p).stream().anyMatch(r -> r.id().equals(part) && r.found() && r.note().equals("Dug from a fossil")),
                "Parts page shows the find");
        helper.assertTrue(Journals.parts(p).stream().anyMatch(r -> !r.found() && !r.note().isEmpty()), "Locked parts have a hint");
        helper.assertTrue(Journals.progress(p).speciesMet() == 1, "Stage page counts species met");

        // Saves and loads.
        Journal saved = Journals.get(p);
        var tag = JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
        Journal loaded = JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, tag).getOrThrow();
        helper.assertTrue(loaded.equals(saved), "Journal round-trips: " + saved + " vs " + loaded);

        // The pages survive the trip to the client.
        var snap = Journals.snapshot(p);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf, new dev.primordia.neoforge.network.SyncJournalPayload(snap));
        var back = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf).snapshot();
        helper.assertTrue(back.equals(snap), "Journal pages round-trip over the network: " + snap + " vs " + back);

        // The Tribe or Town tab (cohesion step 6): hidden for a creature, and its page survives the trip.
        helper.assertTrue(Journals.home(p).isEmpty(), "No Tribe or Town tab before founding a tribe");
        var home = new dev.primordia.core.journal.HomePage("town", "Mossford", "Village",
                java.util.List.of(new dev.primordia.core.journal.HomePage.Fact("citizens", "15")),
                java.util.List.of(new dev.primordia.core.journal.HomePage.Rival("Reedholm", 42, "kindred", "Town, loyalty 60")));
        var hbuf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncHomePayload.STREAM_CODEC.encode(hbuf, new dev.primordia.neoforge.network.SyncHomePayload(home));
        helper.assertTrue(dev.primordia.neoforge.network.SyncHomePayload.STREAM_CODEC.decode(hbuf).page().equals(home), "Home page round-trips");

        // The You page's goal place and stage road survive the trip too.
        var full = snap.withGoal(new dev.primordia.core.journal.JournalPages.GoalPlace(true, -12, 64, 300, "the Reed skitter", "social"))
                .withRoad(dev.primordia.core.journal.JournalPages.StageRoad.tribe("Mossback", 9, 1, 2, 11, 14));
        var buf2 = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf2, new dev.primordia.neoforge.network.SyncJournalPayload(full));
        var back2 = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf2).snapshot();
        helper.assertTrue(back2.equals(full), "Goal place and stage road round-trip: " + full + " vs " + back2);

        // Journal redesign: a creature's snapshot carries its stage, a road and the DNA ledger, and the stage's card,
        // rivals, ledger and lessons done all survive the trip.
        helper.assertTrue(snap.stage().equals(dev.primordia.core.stage.Stage.CREATURE) && !snap.road().isEmpty(),
                "A creature's journal has the creature road: " + snap.road());
        helper.assertTrue(snap.ledger().next() != null && snap.ledger().next().what().equals("found_tribe"), "The ledger shows founding a tribe next");
        helper.assertTrue(snap.lessonsDone().contains("nest"), "Hatching counts the Nest lesson as done: " + snap.lessonsDone());
        var redesign = full.withRoad(dev.primordia.core.journal.JournalPages.StageRoad.civilization("Riverbend", 16, 1, 1, 2,
                        java.util.List.of(new dev.primordia.core.journal.JournalPages.Rival("Saltmarsh", "partner", "", 100, 100),
                                new dev.primordia.core.journal.JournalPages.Rival("Ironreach", "met", "", 30, 100))))
                .withStage(dev.primordia.core.stage.Stage.CIVILIZATION, new dev.primordia.core.journal.JournalPages.YouCard("Riverbend", "Town",
                        java.util.List.of(new dev.primordia.core.journal.JournalPages.Chip("food", "food", "36"),
                                new dev.primordia.core.journal.JournalPages.Chip("heart_social", "citizens", "16")), "Raid: Ironreach at dusk today", true))
                .withLedger(new dev.primordia.core.journal.JournalPages.Ledger(540, 25, java.util.List.of(
                        new dev.primordia.core.journal.JournalPages.Buy("primordia:claws", 60, true)), null))
                .withLessonsDone(java.util.Set.of("town", "journal"));
        var buf3 = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf3, new dev.primordia.neoforge.network.SyncJournalPayload(redesign));
        var back3 = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf3).snapshot();
        helper.assertTrue(back3.equals(redesign), "Stage, card, rivals, ledger and lessons round-trip: " + redesign + " vs " + back3);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "journal")
    public static void companionsPageShowsYourPack(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 2, 4)));
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.tame(p);
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        c.bond.add(50);
        c.bond.setFavourite("minecraft:apple");
        CreatureEntity wild = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 2, 1));
        var rows = Journals.snapshot(p).companions();
        helper.assertTrue(rows.size() == 1 && rows.get(0).id().equals(c.getUUID().toString()), "Only your own companion is listed: " + rows);
        var row = rows.get(0);
        helper.assertTrue(row.loaded() && row.bond() == 50 && row.tier() == dev.primordia.core.companion.Bond.Tier.TRUSTED
                && row.body().isPresent() && row.maxHealth() > 0 && row.favourite().equals("minecraft:apple") && row.order().equals("follow"),
                "Live details: " + row);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var snap = Journals.snapshot(p);
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf, new dev.primordia.neoforge.network.SyncJournalPayload(snap));
        var back = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf).snapshot();
        helper.assertTrue(back.companions().equals(snap.companions()), "Companions round-trip: " + back.companions());
        wild.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "journal")
    public static void catalogueListsVisitedBiomesAndSpottedSpecies(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Evolution.set(p, Evolution.get(p).visit("minecraft:plains"));
        var cat = Journals.snapshot(p).catalogue();
        helper.assertTrue(cat.size() == dev.primordia.neoforge.progress.WildSpawns.SPECIES_PER_BIOME, "Three plains species: " + cat);
        helper.assertTrue(cat.stream().allMatch(e -> e.known() == dev.primordia.core.journal.JournalPages.Known.UNKNOWN && e.name().isEmpty()),
                "Unvisited species stay unknown and unnamed");
        String first = cat.get(0).id();
        Journals.update(p, j -> j.see(first));
        var seen = Journals.snapshot(p).catalogue();
        helper.assertTrue(seen.get(0).id().equals(first) && seen.get(0).known() == dev.primordia.core.journal.JournalPages.Known.SEEN
                && seen.get(0).body().isPresent(), "A seen species shows its shape first");
        Evolution.set(p, Evolution.get(p).visit("minecraft:the_nether"));
        helper.assertTrue(Journals.snapshot(p).catalogue().size() == cat.size(), "Non-overworld biomes add no wild species");
        // Saves with the seen set.
        var tag = JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, Journals.get(p)).getOrThrow();
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, tag).getOrThrow().hasSeen(first), "Seen species are saved");
        // A met species' last sighting is saved and reaches the client's pages.
        Journal sighted = Journal.EMPTY.meet("grazer", "Grazer", 2).sighted("grazer", 4, 120, -40, "minecraft:overworld");
        var sightedTag = JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, sighted).getOrThrow();
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, sightedTag).getOrThrow().equals(sighted), "A sighting is saved");
        ServerPlayer watcher = TestPlayers.mock(helper);
        Journals.update(watcher, j -> sighted);
        var sbuf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(sbuf, new dev.primordia.neoforge.network.SyncJournalPayload(Journals.snapshot(watcher)));
        var shown = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(sbuf).snapshot().met("grazer");
        helper.assertTrue(shown.isPresent() && shown.get().seen().equals(sighted.species().get("grazer").seen()), "A sighting reaches the client: " + shown);
        // New-dots: a met species is new until the client says the player looked; the mark is saved and synced.
        String key = dev.primordia.core.journal.JournalExtras.speciesKey("grazer");
        helper.assertTrue(Journals.get(watcher).extras().isUnread(key), "A species just met is new");
        var marked = JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, Journals.get(watcher)).getOrThrow()).getOrThrow();
        helper.assertTrue(marked.extras().equals(Journals.get(watcher).extras()), "Extras are saved");
        var xbuf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(xbuf, new dev.primordia.neoforge.network.SyncJournalPayload(Journals.snapshot(watcher)));
        helper.assertTrue(dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(xbuf).snapshot().extras().equals(Journals.get(watcher).extras()),
                "Extras reach the client");
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, dev.primordia.neoforge.network.JournalMarkPayload.read(key));
        helper.assertTrue(!Journals.get(watcher).extras().isUnread(key), "Looking at it clears the dot");
        // Notes and pins: kept for a species the player has met, refused for one they have not.
        var M = dev.primordia.neoforge.network.JournalMarkPayload.class;
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, new dev.primordia.neoforge.network.JournalMarkPayload(
                dev.primordia.neoforge.network.JournalMarkPayload.NOTE, key, "  Herd by the river  "));
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, new dev.primordia.neoforge.network.JournalMarkPayload(
                dev.primordia.neoforge.network.JournalMarkPayload.PIN, key, ""));
        helper.assertTrue(Journals.get(watcher).extras().note(key).equals("Herd by the river") && Journals.get(watcher).extras().pinned(key),
                "A note and a pin are kept: " + Journals.get(watcher).extras());
        String stranger = dev.primordia.core.journal.JournalExtras.speciesKey("never_met");
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, new dev.primordia.neoforge.network.JournalMarkPayload(
                dev.primordia.neoforge.network.JournalMarkPayload.NOTE, stranger, "made up"));
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, new dev.primordia.neoforge.network.JournalMarkPayload(
                dev.primordia.neoforge.network.JournalMarkPayload.PIN, stranger, ""));
        helper.assertTrue(Journals.get(watcher).extras().note(stranger).isEmpty() && !Journals.get(watcher).extras().pinned(stranger),
                "No note or pin on a species never met (" + M.getSimpleName() + ")");
        dev.primordia.neoforge.network.JournalMarkPayload.apply(watcher, new dev.primordia.neoforge.network.JournalMarkPayload(
                dev.primordia.neoforge.network.JournalMarkPayload.PIN, key, ""));
        helper.assertTrue(!Journals.get(watcher).extras().pinned(key), "Pinning again unpins");
        // Deaths: a line every time and a count for Records.
        Journals.fell(watcher, "Wolfish", true);
        Journals.fell(watcher, "magic", false);
        Journals.lost(watcher, "Pip", "Grazer");
        var sad = Journals.get(watcher);
        helper.assertTrue(sad.extras().tally(dev.primordia.core.journal.JournalExtras.DEATHS) == 2
                && sad.extras().tally(dev.primordia.core.journal.JournalExtras.COMPANIONS_LOST) == 1, "Deaths and lost companions are counted");
        helper.assertTrue(sad.chronicle().entries().stream().anyMatch(e -> e.kind() == dev.primordia.core.journal.Chronicle.Kind.FELL && e.subject().equals("cause:other"))
                && sad.chronicle().entries().stream().anyMatch(e -> e.kind() == dev.primordia.core.journal.Chronicle.Kind.LOST && e.subject().equals("Pip")),
                "The Chronicle has the sad lines: " + sad.chronicle().entries());
        // Tracking only works for a species you have met, and shows on the You page's goal place.
        dev.primordia.neoforge.progress.GoalScent.track(p, first);
        helper.assertTrue(dev.primordia.neoforge.progress.GoalScent.tracked(p).isEmpty(), "Can't track a species only seen");
        Journals.update(p, j -> j.meet(first, "Plains grazer", 1));
        dev.primordia.neoforge.progress.GoalScent.track(p, first);
        helper.assertTrue(Journals.snapshot(p).goal().tracking().equals(first), "Tracking a met species is sent with the pages");
        dev.primordia.neoforge.progress.GoalScent.track(p, "");
        helper.assertTrue(Journals.snapshot(p).goal().tracking().isEmpty(), "Tracking stops");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "journal")
    public static void howToScenesUseRealItems(GameTestHelper helper) {
        for (String id : dev.primordia.core.journal.JournalScenes.itemIds()) {
            var rl = net.minecraft.resources.ResourceLocation.parse(id);
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl), "Scene item exists: " + id);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "journal")
    public static void journalBookGivenOnceOnHatch(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        // Since 0.17.2 joining unhatched already gives it (Onboarding), so hatching later doesn't give a second.
        helper.assertTrue(Journals.get(p).bookGiven(), "Joining gives the book");
        helper.assertTrue(!Journals.giveBookOnce(p), "Hatching doesn't give another");
        helper.assertTrue(p.getInventory().countItem(Primordia.JOURNAL_ITEM.get()) == 1, "Exactly one journal in the inventory");
        helper.succeed();
    }

    /**
     * Feature discovery: every registered Primordia item opens a How-to page from its tooltip, or is listed as having
     * none on purpose. A new item must get a page (or a reason) before it ships.
     */
    @GameTest(template = "floor", batch = "journal")
    public static void everyItemHasAHowToPage(GameTestHelper helper) {
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (var id : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
            if (!Primordia.MODID.equals(id.getNamespace())) continue;
            String path = id.getPath();
            if (!dev.primordia.core.journal.ItemLessons.PAGES.containsKey(path) && !dev.primordia.core.journal.ItemLessons.NO_PAGE.containsKey(path))
                missing.add(path);
        }
        helper.assertTrue(missing.isEmpty(), "Items with no How-to page: " + missing + " (add them to ItemLessons)");
        for (String path : dev.primordia.core.journal.ItemLessons.PAGES.keySet())
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path)), "ItemLessons names an item that isn't registered: " + path);
        helper.succeed();
    }

    /** Feature discovery: the advancement map loads, every page of it hangs off the stage tree, and code awards land. */
    @GameTest(template = "floor", batch = "journal")
    public static void discoveryAdvancementsLoad(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        int found = 0;
        for (var holder : server.getAdvancements().getAllAdvancements()) {
            var id = holder.id();
            if (!Primordia.MODID.equals(id.getNamespace()) || !id.getPath().startsWith("discover/")) continue;
            found++;
            helper.assertTrue(holder.value().parent().isPresent() && server.getAdvancements().get(holder.value().parent().get()) != null,
                    id + " hangs off a loaded parent");
        }
        helper.assertTrue(found >= 20, "The discovery map loaded (" + found + ")");
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.stage.Transitions.award(p, "discover/befriend");
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, "discover/befriend"), "A code-awarded discovery is granted");
        // The chronicle: the milestone is a dated line under its title, written once, and reaches the client's pages.
        var lines = Journals.get(p).chronicle().entries();
        helper.assertTrue(lines.stream().filter(e -> e.kind() == dev.primordia.core.journal.Chronicle.Kind.MILESTONE
                && e.detail().equals("discover/befriend") && !e.subject().isEmpty()).count() == 1, "The discovery is in the chronicle: " + lines);
        helper.assertTrue(lines.stream().noneMatch(e -> e.detail().equals("stages/root")), "The tab's root is not a line");
        dev.primordia.neoforge.stage.Transitions.award(p, "discover/befriend");
        helper.assertTrue(Journals.get(p).chronicle().size() == lines.size(), "A milestone is written once");
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var sent = new dev.primordia.neoforge.network.SyncJournalPayload(Journals.snapshot(p));
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf, sent);
        helper.assertTrue(dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf).snapshot().chronicle().equals(lines),
                "The chronicle reaches the client");
        helper.succeed();
    }

    /** The Records page: what is newly counted, that a badge's last tier doesn't stop a count, what a new player isn't told, and the trip to the client. */
    @GameTest(template = "floor")
    public static void recordsTellOfEveryStage(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        try {
            helper.assertTrue(stats(p).of(LifeStats.Group.CIVILIZATION).stream().noneMatch(r -> r.stat().counted), "Nothing is counted yet");
            PlayerStats.forTestsBegin(p);
            helper.assertTrue(stats(p).since() == -1, "A new player has had it all counted");
            Money.earn(p, 500, "test");
            helper.assertTrue(Money.pay(p, 120, "test"), "Paid");
            Money.earn(p, 40, dev.primordia.core.money.MoneyRules.PAID_OUT);
            helper.assertTrue(n(p, Stat.MONEY_EARNED) == 500 && n(p, Stat.MONEY_SPENT) == 120, "Earned and spent, without the town's own: " + stats(p).rows());
            PlayerStats.one(p, Stat.BATTLES_WON);
            helper.assertTrue(n(p, Stat.BATTLES_WON) == 1 && n(p, Stat.BATTLES_LOST) == 0, "A battle");
            for (int i = 0; i < 2; i++) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.SPICE_SOLD, "red", 400));
            helper.assertTrue(Deeds.count(p, DeedEvent.SPICE_SOLD) == 500 && n(p, Stat.SPICE) == 800, "Spice goes on past the badge: " + n(p, Stat.SPICE));
            p.awardStat(net.minecraft.stats.Stats.WALK_ONE_CM, 12_000);
            p.awardStat(net.minecraft.stats.Stats.BLOCK_MINED.get(net.minecraft.world.level.block.Blocks.STONE), 3);
            helper.assertTrue(n(p, Stat.ON_FOOT) >= 12_000 && n(p, Stat.BLOCKS_DUG) == 3, "What Minecraft counts");
            var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
            long about = n(p, Stat.COMPANIONS);
            storage.add(p.getUUID(), new net.minecraft.nbt.CompoundTag(), true);
            storage.add(p.getUUID(), new net.minecraft.nbt.CompoundTag(), true);
            helper.assertTrue(n(p, Stat.COMPANIONS) == about + 2, "Companions in storage count too: " + n(p, Stat.COMPANIONS));
            var page = stats(p);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            SyncStatsPayload.STREAM_CODEC.encode(buf, new SyncStatsPayload(page));
            helper.assertTrue(SyncStatsPayload.STREAM_CODEC.decode(buf).stats().equals(page) && buf.readableBytes() == 0, "It arrives whole");
        } finally {
            var stored = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
            while (stored.size(p.getUUID()) > 0) stored.take(p.getUUID(), stored.newest(p.getUUID()));
            Deeds.forTestsForget(p.server, p.getUUID(), p.getUUID());
        }
        helper.succeed();
    }

    private static LifeStats stats(ServerPlayer p) { return PlayerStats.page(p, Journals.snapshot(p)); }

    private static long n(ServerPlayer p, Stat s) {
        return stats(p).rows().stream().filter(r -> r.stat() == s).mapToLong(LifeStats.Row::n).findFirst().orElse(0);
    }
}
