package dev.primordia.neoforge.test;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.JournalCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import dev.primordia.neoforge.nest.NestProgress;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.TeamSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 0.12.0 foundation: every save loads from the 0.11 shape (no version field), writes its version, and round-trips;
 * the species registry and the stage transition work in a real world.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SaveGameTests {
    private SaveGameTests() {}

    private static ServerPlayer hatched(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 4)));
        NestBlock.hatch(p);
        return p;
    }

    private static int version(Tag t) {
        return ((CompoundTag) t).getInt(Versioned.FIELD);
    }

    /** 0.11 kept reputation, acts and goals at the top of the evolution data. */
    @GameTest(template = "floor", batch = "save")
    public static void oldEvolutionDataMovesIntoTheCreatureStage(GameTestHelper helper) {
        CompoundTag old = new CompoundTag();
        old.putInt("dna", 120);
        old.putInt("lifetime_dna", 900);
        ListTag unlocked = new ListTag();
        unlocked.add(StringTag.valueOf("primordia:leg_stout"));
        old.put("unlocked", unlocked);
        CompoundTag rep = new CompoundTag();
        rep.putInt("wolfish", -40);
        old.put("reputation", rep);
        old.putInt("social_acts", 7);
        old.putInt("predator_acts", 3);
        CompoundTag goals = new CompoundTag();
        goals.putBoolean("apex_dealt", true);
        goals.putString("style", "KINDRED");
        old.put("goals", goals);

        EvolutionData d = EvolutionData.CODEC.parse(NbtOps.INSTANCE, old).getOrThrow();
        helper.assertTrue(d.dna() == 120 && d.lifetimeDna() == 900 && d.unlockedParts().equals(Set.of("primordia:leg_stout")), "Shared fields kept: " + d);
        helper.assertTrue(d.legacyReputation().equals(Map.of("wolfish", -40)) && d.socialActs() == 7 && d.predatorActs() == 3,
                "Creature fields moved into stages.creature, reputation parked for the ledger: " + d);
        helper.assertTrue(d.goals().apexDealt() && d.goals().style().equals("KINDRED"), "Goals moved: " + d.goals());

        Tag saved = EvolutionData.CODEC.encodeStart(NbtOps.INSTANCE, d).getOrThrow();
        CompoundTag c = (CompoundTag) saved;
        helper.assertTrue(version(saved) == SaveFormats.EVOLUTION.current() && SaveFormats.EVOLUTION.current() >= 2, "Version written: " + saved);
        helper.assertTrue(!c.contains("reputation") && !c.contains("goals") && c.getCompound("stages").contains("creature")
                        && !c.getCompound("stages").getCompound("creature").contains("reputation"),
                "Saved in the new shape: " + saved);
        helper.assertTrue(EvolutionData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow().equals(d), "Round-trips");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "save")
    public static void playerAttachmentsAreVersioned(GameTestHelper helper) {
        ServerPlayer p = hatched(helper);
        PlayerForm form = Forms.get(p);
        Tag formTag = PlayerForm.CODEC.encodeStart(NbtOps.INSTANCE, form).getOrThrow();
        helper.assertTrue(version(formTag) == SaveFormats.FORM.current(), "Form has a version: " + formTag);
        CompoundTag legacyForm = ((CompoundTag) formTag).copy();
        legacyForm.remove(Versioned.FIELD);
        helper.assertTrue(PlayerForm.CODEC.parse(NbtOps.INSTANCE, legacyForm).getOrThrow().equals(form), "0.11 form loads");

        Journal j = Journal.EMPTY.meet("wolfish", "Wolfish", 3).giveBook();
        Tag jt = JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, j).getOrThrow();
        helper.assertTrue(version(jt) == SaveFormats.JOURNAL.current(), "Journal has a version");
        CompoundTag legacyJournal = ((CompoundTag) jt).copy();
        legacyJournal.remove(Versioned.FIELD);
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, legacyJournal).getOrThrow().equals(j), "0.11 journal loads");
        // v1 (before onboarding marks): no learned list; it loads with none, and marks round-trip.
        CompoundTag v1Journal = ((CompoundTag) jt).copy();
        v1Journal.putInt(Versioned.FIELD, 1);
        v1Journal.remove("learned");
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, v1Journal).getOrThrow().learned().isEmpty(), "v1 journal loads with no marks");
        // v2 (before the chronicle): no chronicle; it loads with an empty one, and lines round-trip.
        CompoundTag v2Journal = ((CompoundTag) jt).copy();
        v2Journal.putInt(Versioned.FIELD, 2);
        v2Journal.remove("chronicle");
        Journal fromV2 = JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, v2Journal).getOrThrow();
        helper.assertTrue(fromV2.chronicle().size() == 0 && fromV2.hasMet("wolfish"), "v2 journal loads with an empty chronicle");
        Journal storied = j.foundPart("fangs", dev.primordia.core.journal.PartFind.FOSSIL, 7);
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, storied).getOrThrow())
                .getOrThrow().chronicle().equals(storied.chronicle()) && storied.chronicle().size() == 2, "The chronicle round-trips");
        // A v3 journal from before body history has no bodies; it loads with none, and bodies round-trip.
        CompoundTag v3Journal = ((CompoundTag) jt).copy();
        v3Journal.remove("bodies");
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, v3Journal).getOrThrow().bodies().isEmpty(), "v3 journal loads with no bodies");
        Journal worn = dev.primordia.neoforge.data.Journals.get(p);
        helper.assertTrue(worn.bodies().size() == 1 && worn.bodies().get(0).body().equals(form.genome().orElseThrow()), "Hatching keeps the first body");
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, worn).getOrThrow())
                .getOrThrow().bodies().equals(worn.bodies()), "Bodies round-trip");
        var wbuf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(wbuf,
                new dev.primordia.neoforge.network.SyncJournalPayload(dev.primordia.neoforge.data.Journals.snapshot(p)));
        helper.assertTrue(dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(wbuf).snapshot().bodies().equals(worn.bodies()),
                "Bodies reach the client");
        Journal marked = j.learn("prompt:greet");
        helper.assertTrue(JournalCodecs.JOURNAL.parse(NbtOps.INSTANCE, JournalCodecs.JOURNAL.encodeStart(NbtOps.INSTANCE, marked).getOrThrow())
                .getOrThrow().hasLearned("prompt:greet"), "Marks round-trip");

        NestProgress np = NestProgress.NEW.raided(4);
        Tag nt = NestProgress.CODEC.encodeStart(NbtOps.INSTANCE, np).getOrThrow();
        helper.assertTrue(version(nt) == SaveFormats.NEST_PROGRESS.current(), "Nest progress has a version");
        CompoundTag legacyNest = ((CompoundTag) nt).copy();
        legacyNest.remove(Versioned.FIELD);
        helper.assertTrue(NestProgress.CODEC.parse(NbtOps.INSTANCE, legacyNest).getOrThrow().equals(np), "0.11 nest progress loads");

        // A world opened in an older jar: unknown version, still read rather than thrown away.
        CompoundTag future = ((CompoundTag) formTag).copy();
        future.putInt(Versioned.FIELD, 99);
        helper.assertTrue(PlayerForm.CODEC.parse(NbtOps.INSTANCE, future).getOrThrow().equals(form), "Newer data still loads");
        helper.succeed();
    }

    /**
     * The Cheer bank kept its towns at the root of the file, beside the version. Both the unstamped and the stamped
     * file from before Cheer became money must still give each town its number.
     */
    @GameTest(template = "floor", batch = "save")
    public static void cheerBankSurvivesItsVersionStamp(GameTestHelper helper) {
        UUID town = UUID.randomUUID();
        CompoundTag old = new CompoundTag();
        old.putLong(town.toString(), 7L);
        var provider = helper.getLevel().registryAccess();
        var fromOld = dev.primordia.neoforge.civ.Cheer.Data.FACTORY.deserializer().apply(old, provider);
        helper.assertTrue(fromOld.of(town) == 7L, "Unversioned bank loads");
        CompoundTag saved = fromOld.save(new CompoundTag(), provider);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.CHEER.current(), "Cheer bank gets a version: " + saved);
        CompoundTag stamped = new CompoundTag();
        stamped.putLong(town.toString(), 9L);
        stamped.putInt(Versioned.TAG, 1);
        helper.assertTrue(dev.primordia.neoforge.civ.Cheer.Data.FACTORY.deserializer().apply(stamped, provider).of(town) == 9L, "A version 1 bank loads");
        var reloaded = dev.primordia.neoforge.civ.Cheer.Data.FACTORY.deserializer().apply(saved, provider);
        helper.assertTrue(reloaded.of(town) == 7L, "Stamped bank reloads: " + saved);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "save")
    public static void teamsLoadFromTheOldFile(GameTestHelper helper) {
        UUID team = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        CompoundTag old = new CompoundTag();
        ListTag teams = new ListTag();
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", team);
        ListTag members = new ListTag();
        members.add(NbtUtils.createUUID(a));
        members.add(NbtUtils.createUUID(b));
        t.put("Members", members);
        teams.add(t);
        old.put("Teams", teams);
        var provider = helper.getLevel().registryAccess();
        TeamSavedData d = TeamSavedData.FACTORY.deserializer().apply(old, provider);
        CompoundTag saved = d.save(new CompoundTag(), provider);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.TEAMS.current(), "Teams file gets a version: " + saved);
        helper.assertTrue(saved.getList("Teams", Tag.TAG_COMPOUND).size() == 1
                && saved.getList("Teams", Tag.TAG_COMPOUND).getCompound(0).getList("Members", Tag.TAG_INT_ARRAY).size() == 2, "Team kept: " + saved);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "save")
    public static void speciesRegistrySavesAndImportsRaidSpecies(GameTestHelper helper) {
        ServerPlayer p = hatched(helper);
        PlayerForm form = Forms.get(p);
        UUID speciesId = form.speciesId().orElseThrow();
        SpeciesRegistry reg = SpeciesRegistry.get(p.server);
        var mine = reg.find(speciesId).orElseThrow(() -> new IllegalStateException("Hatching records the species"));
        helper.assertTrue(mine.ownedBy(p.getUUID()) && mine.founder().equals(Optional.of(p.getUUID())) && mine.stage().equals(Stage.CREATURE),
                "Player species: " + mine);

        int before = mine.revision();
        Genome g = GenomeEdits.addPart(form.genome().orElseThrow(), PartDataLoader.INSTANCE.get("primordia:leg_fast").orElseThrow());
        Forms.set(p, Optional.of(g));
        var evolved = reg.find(speciesId).orElseThrow();
        helper.assertTrue(evolved.revision() == before + 1 && evolved.body().equals(g), "Evolving bumps the revision: " + evolved.revision());

        // 0.11 raid species file: {Species: {<id>: {Name, Genome}}}
        Genome wild = GenomeEdits.withName(form.founderGenome().orElseThrow(), "Wolfish");
        wild = new Genome(wild.format(), UUID.randomUUID(), wild.name(), wild.author(), wild.segments(), wild.spineLength(),
                wild.parts(), wild.paint(), wild.generation(), wild.dnaSpent(), wild.build());
        CompoundTag legacy = new CompoundTag(), all = new CompoundTag(), e = new CompoundTag();
        e.putString("Name", "Wolfish");
        e.put("Genome", GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, wild).getOrThrow());
        all.put(wild.id().toString(), e);
        all.put("not-a-uuid", e.copy());
        legacy.put("Species", all);
        helper.assertTrue(reg.importLegacy(legacy) == 1, "One valid raid species imported");
        helper.assertTrue(reg.importLegacy(legacy) == 0, "Importing twice adds nothing");
        helper.assertTrue(reg.find(wild.id().toString()).map(s -> s.wild() && s.name().equals("Wolfish")).orElse(false), "Found by string id");

        var provider = helper.getLevel().registryAccess();
        CompoundTag saved = reg.save(new CompoundTag(), provider);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.SPECIES.current(), "Registry file has a version");
        SpeciesRegistry loaded = SpeciesRegistry.FACTORY.deserializer().apply(saved, provider);
        helper.assertTrue(loaded.find(speciesId).equals(reg.find(speciesId)) && loaded.find(wild.id()).equals(reg.find(wild.id())),
                "Registry round-trips");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "save")
    public static void finishingTheCreatureStageIsRecordedOnce(GameTestHelper helper) {
        ServerPlayer p = hatched(helper);
        Stages.checkCreatureGoal(p);
        helper.assertTrue(Stages.progress(p).completed().isEmpty(), "Not finished at level 1");
        EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
        Evolution.set(p, d.withGoals(d.goals().withApexDealt()));
        Stages.checkCreatureGoal(p);
        helper.assertTrue(Stages.progress(p).finished(Stage.CREATURE), "Finished: " + Stages.progress(p));
        helper.assertTrue(Stages.current(p).equals(Stage.CREATURE) && Stages.readyToEnter(p), "Stays a creature, ready to found a tribe");
        var again = Stages.completeCurrent(p);
        helper.assertTrue(!again.changed(), "A second check changes nothing");
        helper.assertTrue(Evolution.get(p).goals().apexDealt() && Evolution.get(p).level() == DnaRewards.MAX_LEVEL, "Creature progress kept");
        helper.succeed();
    }

    // ---- Golden save corpus (src/test/resources/save-corpus; see PROJECT_CONTEXT.md) --------------------------------

    /**
     * Every saved file of every release, and the hand-built older shapes, loads through its upgrade chain and loader
     * with no decode error, no newer-version data and no field lost on saving again.
     */
    @GameTest(template = "floor", batch = "save")
    public static void goldenSavesLoad(GameTestHelper helper) throws Exception {
        var provider = helper.getLevel().registryAccess();
        java.util.List<String> problems = new java.util.ArrayList<>();
        int sets = 0;
        for (var set : SaveCorpus.sets(SaveCorpus.root())) {
            sets++;
            for (String p : SaveCorpus.check(set, provider)) problems.add(set.getFileName() + "/" + p);
        }
        helper.assertTrue(sets > 0, "The save corpus is empty");
        helper.assertTrue(problems.isEmpty(), problems.size() + " save corpus problems:\n  " + String.join("\n  ", problems));
        helper.succeed();
    }

    /** Three bars: a town's old loyalty at a city it doesn't hold goes whole into one bar, and a held city keeps its own. */
    @GameTest(template = "floor", batch = "save")
    public static void oldLoyaltyBecomesOneBar(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.34-hand-built/world/primordia_rival_cities.snbt"));
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer().apply(old, helper.getLevel().registryAccess());
        var town = new java.util.UUID(0, 1L << 32);
        var want = new java.util.LinkedHashMap<Integer, dev.primordia.core.civ.rival.Bars>();
        want.put(1, new dev.primordia.core.civ.rival.Bars(60, 0, 0)); // most of it by deliveries, whatever the log says last
        want.put(2, new dev.primordia.core.civ.rival.Bars(0, 45, 0)); // most of it by festivals
        want.put(3, new dev.primordia.core.civ.rival.Bars(0, 0, 25)); // a city that rebelled
        want.put(4, new dev.primordia.core.civ.rival.Bars(0, 18, 0)); // no counts: the newest gain in the log
        want.put(5, new dev.primordia.core.civ.rival.Bars(12, 0, 0)); // nothing to go by: trade
        want.forEach((n, bars) -> {
            var s = data.existing(new java.util.UUID(0, n), town).orElseThrow();
            helper.assertTrue(s.bars().equals(bars) && s.loyalty() == 0 && !s.holds(), "City " + n + " has " + s.bars() + ", not " + bars);
        });
        var held = data.existing(new java.util.UUID(0, 6), town).orElseThrow();
        helper.assertTrue(held.holds() && held.loyalty() == 80 && held.bars().equals(dev.primordia.core.civ.rival.Bars.NONE), "A held city keeps its loyalty: " + held);
        helper.succeed();
    }

    /** One race a city: of two towns with bars of their own there, the one further along leads each bar, and the other is told once. */
    @GameTest(template = "floor", batch = "save")
    public static void oldBarsBecomeOneRaceACity(GameTestHelper helper) throws Exception {
        var loader = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer();
        var registries = helper.getLevel().registryAccess();
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.45-hand-built-races/world/primordia_rival_cities.snbt"));
        var data = loader.apply(old, registries);
        java.util.UUID a = new java.util.UUID(0, 1L << 32), b = new java.util.UUID(0, 2L << 32);
        java.util.UUID both = new java.util.UUID(0, 1), tie = new java.util.UUID(0, 2), held = new java.util.UUID(0, 3);
        var bars = java.util.Map.of("a at both", data.existing(both, a).orElseThrow().bars(), "b at both", data.existing(both, b).orElseThrow().bars(),
                "a at tie", data.existing(tie, a).orElseThrow().bars(), "b at tie", data.existing(tie, b).orElseThrow().bars(),
                "a at held", data.existing(held, a).orElseThrow().bars(), "b at held", data.existing(held, b).orElseThrow().bars());
        var want = java.util.Map.of("a at both", new dev.primordia.core.civ.rival.Bars(60, 0, 0), "b at both", new dev.primordia.core.civ.rival.Bars(0, 45, 0),
                "a at tie", new dev.primordia.core.civ.rival.Bars(30, 0, 0), "b at tie", dev.primordia.core.civ.rival.Bars.NONE,
                "a at held", dev.primordia.core.civ.rival.Bars.NONE, "b at held", new dev.primordia.core.civ.rival.Bars(0, 0, 25));
        helper.assertTrue(bars.equals(want), "Each bar has one leader: " + bars);
        helper.assertTrue(data.existing(held, a).orElseThrow().loyalty() == 80 && data.existing(held, a).orElseThrow().holds(), "The city it holds is as firm as it was");
        CompoundTag saved = data.save(new CompoundTag(), registries), moved = saved.getCompound("RacesMoved");
        helper.assertTrue(moved.getList(a.toString(), 8).size() == 1 && moved.getList(b.toString(), 8).size() == 2, "Who lost something is told of it: " + moved);
        var again = loader.apply(saved, registries);
        helper.assertTrue(again.race(both).equals(data.race(both)) && again.race(held).equals(data.race(held)), "And the race is saved");
        helper.succeed();
    }

    /** City prices: a city saved before them has its usual share of every good, and what versions before city stock sold there comes back. */
    @GameTest(template = "floor", batch = "save")
    public static void oldCitiesStartWithEvenPrices(GameTestHelper helper) throws Exception {
        var registries = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer();
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.38.0-prices/world/primordia_rival_cities.snbt"));
        helper.assertTrue(old.getInt(Versioned.TAG) == 3 && !old.getCompound("WantFilled").isEmpty(), "Saved before city prices, with a want filled");
        var data = loader.apply(old, registries);
        var c = data.all().get(0);
        helper.assertTrue(data.over(c, "minecraft:coal", 40) == 0, "Coal starts even");
        data.forTestsLegacyShelf(c.id(), "minecraft:coal", 3, 40);
        CompoundTag saved = data.save(new CompoundTag(), registries);
        helper.assertFalse(saved.contains("WantFilled"), "The old mark is gone");
        helper.assertTrue(loader.apply(saved, registries).over(c, "minecraft:coal", 40) == 3, "What was sold there comes back");
        helper.succeed();
    }

    /** The city sheet: a city saved before it had a garrison and voices is given both, the same however often it is loaded, and keeps what is saved after. */
    @GameTest(template = "floor", batch = "save")
    public static void oldCitiesGetAGarrisonAndVoices(GameTestHelper helper) throws Exception {
        var registries = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer();
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.38.0-cities/world/primordia_rival_cities.snbt"));
        helper.assertTrue(old.getInt(Versioned.TAG) == 2, "Saved before the city sheet");
        var data = loader.apply(old.copy(), registries);
        helper.assertTrue(data.all().size() == 4 && data.all().equals(loader.apply(old.copy(), registries).all()), "Loading twice gives the same people");
        for (var c : data.all()) {
            helper.assertTrue(dev.primordia.core.civ.war.SquadRules.fit(c.roster().garrison(), 40) == c.guards(40)
                    && dev.primordia.core.civ.war.SquadRules.fit(c.roster().garrison(), 42) == c.guards(42), "Its guards are its squads, and those down get up on their day: " + c);
            helper.assertTrue(c.roster().voices().size() == 4, "Four voices");
        }
        helper.assertTrue(data.all().get(1).guards(40) == data.all().get(1).guards(42) - 3, "The beaten city still has three down");
        // What has happened to them since is what comes back.
        var c = data.all().get(0);
        var s = c.roster().garrison().get(0);
        var squad = new dev.primordia.core.civ.war.Squad(s.id(), dev.primordia.core.civ.war.Squad.Rank.VETERAN, java.util.Optional.of(dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 3).findFirst().orElseThrow()),
                s.size(), java.util.List.of(), s.species(), s.home(), 1250, 0);
        var captain = new dev.primordia.core.civ.rival.Voice(dev.primordia.core.civ.rival.Voice.Role.CAPTAIN, java.util.List.of(dev.primordia.core.civ.rival.Voice.Temper.SLY, dev.primordia.core.civ.rival.Voice.Temper.GENTLE), -30);
        var voices = new java.util.ArrayList<>(c.roster().voices());
        voices.set(captain.role().ordinal(), captain);
        var changed = c.withRoster(new dev.primordia.core.civ.rival.CityRoster(java.util.List.of(squad), voices));
        data.put(changed);
        CompoundTag saved = data.save(new CompoundTag(), registries);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.RIVAL_CITIES.current() && loader.apply(saved, registries).get(c.id()).orElseThrow().equals(changed), "The city comes back whole");
        // A city laid on a plan remembers it, and one that stands keeps the ground it has.
        var plan = dev.primordia.core.civ.rival.CityGround.on(dev.primordia.core.civ.CityShape.HARBOUR_FORT, 3).seen(true);
        var planned = new dev.primordia.core.civ.rival.RivalCity(java.util.UUID.randomUUID(), "Bigholm", c.species(), 0, c.trait(), c.dim(), 0, dev.primordia.core.civ.rival.RivalCity.UNPLACED, 0,
                0, 4, 10, c.buildings(), c.stock(), 0, -1, java.util.List.of(), c.speciality(), 0, 0, false).on(plan);
        helper.assertTrue(planned.ground().equals(plan) && dev.primordia.neoforge.civ.rival.RivalCityData.readCity(dev.primordia.neoforge.civ.rival.RivalCityData.write(planned)).ground().equals(plan), "The plan comes back");
        var stands = data.all().get(1);
        helper.assertTrue(stands.placed() && !stands.ground().planned() && stands.on(plan) == stands, "A city that stands keeps its ground");
        // Saved before experience, a squad has learnt what it was on its way to.
        CompoundTag wins = saved.copy(), first = wins.getList("Cities", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).filter(x -> x.getUUID("Id").equals(c.id()))
                .findFirst().orElseThrow().getList("Garrison", Tag.TAG_COMPOUND).getCompound(0);
        wins.putInt(Versioned.TAG, 4);
        first.remove("Xp");
        first.putInt("Wins", 2);
        first.putInt("Drill", 1);
        helper.assertTrue(loader.apply(wins, registries).get(c.id()).orElseThrow().roster().garrison().get(0).xp() == 2880, "Two of five fights won are two fifths of 7,200");
        // One this version can't make sense of loses nobody.
        CompoundTag odd = dev.primordia.neoforge.civ.rival.RivalCityData.write(changed);
        odd.getList("Voices", Tag.TAG_COMPOUND).getCompound(0).putString("Role", "jester");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.readCity(odd).roster().voices().equals(changed.roster().voices()), "A missing voice is found again");
        var big = data.all().get(2);
        CompoundTag torn = dev.primordia.neoforge.civ.rival.RivalCityData.write(big);
        torn.getList("Garrison", Tag.TAG_COMPOUND).getCompound(0).putString("Home", "?");
        var mended = dev.primordia.neoforge.civ.rival.RivalCityData.readCity(torn).roster().garrison();
        helper.assertTrue(big.roster().garrison().size() > 1 && mended.equals(big.roster().garrison().subList(1, big.roster().garrison().size())), "A squad that can't be read is lost, and the others stay: " + mended);
        helper.succeed();
    }

    /** Real garrisons: a city saved while its squads followed a number has the same troops, well on the same days, and keeps no numbers beside them. */
    @GameTest(template = "floor", batch = "save")
    public static void oldGarrisonsAreWhoTheyWere(GameTestHelper helper) throws Exception {
        var registries = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer();
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.40.0/world/primordia_rival_cities.snbt"));
        helper.assertTrue(old.getInt(Versioned.TAG) == 6 && old.toString().contains("Wounds:"), "Saved with wounds beside its squads");
        var data = loader.apply(old.copy(), registries);
        for (Tag t : old.getList("Cities", Tag.TAG_COMPOUND)) {
            CompoundTag was = (CompoundTag) t;
            var now = data.get(was.getUUID("Id")).orElseThrow().roster().garrison();
            var before = dev.primordia.neoforge.civ.war.SquadNbt.readAll(was, "Garrison");
            for (int i = 0; i < before.size(); i++) {
                var a = before.get(i);
                var b = now.get(i);
                helper.assertTrue(a.id().equals(b.id()) && a.rank() == b.rank() && a.troop().equals(b.troop()) && a.xp() == b.xp() && a.hurt().equals(b.hurt()) && b.size() >= a.size(), "The same squads, with more in them: " + a.id());
            }
            helper.assertTrue(now.stream().mapToInt(dev.primordia.core.civ.war.Squad::size).sum() > before.stream().mapToInt(dev.primordia.core.civ.war.Squad::size).sum(), "and more of them: " + now.size());
        }
        CompoundTag saved = data.save(new CompoundTag(), registries);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.RIVAL_CITIES.current() && !saved.toString().contains("Wounds:") && !saved.toString().contains("GuardsDown"), "and nothing else counts them");
        helper.assertTrue(loader.apply(saved, registries).all().equals(data.all()), "They come back as they are");
        // From before squads: the guards who were down are hurt, until the day they were to be back.
        int down = 0;
        CompoundTag older = SaveCorpus.read(SaveCorpus.root().resolve("0.38.0-cities/world/primordia_rival_cities.snbt"));
        var then = loader.apply(older.copy(), registries);
        for (Tag t : older.getList("Cities", Tag.TAG_COMPOUND)) {
            CompoundTag was = (CompoundTag) t;
            var hurt = then.get(was.getUUID("Id")).orElseThrow().roster().garrison().stream().flatMap(s -> s.hurt().stream()).toList();
            helper.assertTrue(hurt.equals(java.util.Collections.nCopies(was.getInt("GuardsDown"), was.getLong("GuardsDownUntil"))), was.getString("Name") + "'s hurt: " + hurt);
            down += hurt.size();
        }
        helper.assertTrue(down > 0, "Some were down");
        helper.succeed();
    }

    /** Heroes saved before any could be sent to a city still do what they did, and one who is sent is saved as such. */
    @GameTest(template = "floor", batch = "save")
    public static void heroesFromBeforeErrandsKeepTheirDuties(GameTestHelper helper) throws Exception {
        var in = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.civ.hero.Heroes.Data.FACTORY.deserializer();
        var data = loader.apply(SaveCorpus.read(SaveCorpus.root().resolve("0.45-hand-built-errands/world/primordia_heroes.snbt")), in);
        var said = data.get().heroes().values().stream().map(h -> h.name() + " " + h.duty().asked()).sorted().toList();
        var city = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{9, 9, 9, 9});
        helper.assertTrue(said.size() == 3 && said.get(0).equals("Governs govern:" + city) && said.get(1).equals("Guards guard:100,-40") && said.get(2).startsWith("Helps help:"), "As they were: " + said);
        CompoundTag now = data.save(new CompoundTag(), in);
        helper.assertTrue(now.getInt("DataVersion") == dev.primordia.neoforge.save.SaveFormats.HEROES.current(), "Saved as the version of today: " + now.getInt("DataVersion"));
        for (var e : dev.primordia.core.civ.hero.HeroErrand.values()) {
            CompoundTag sent = now.copy();
            CompoundTag duty = sent.getList("Heroes", Tag.TAG_COMPOUND).getCompound(0).getCompound("Duty");
            duty.putString("Kind", e.duty.name());
            duty.putInt("X", 2);
            helper.assertTrue(loader.apply(sent, in).get().heroes().values().stream().anyMatch(h -> h.duty().errand().equals(java.util.Optional.of(e)) && h.duty().x() == 2), "Sent to " + e);
        }
        helper.succeed();
    }

    /** What an older world kept of a hero's skills, a player's trade rank and their carving comes to the same on their sheet. */
    @GameTest(template = "floor", batch = "save")
    public static void oldSkillsComeToTheSameOnTheSheet(GameTestHelper helper) throws Exception {
        var in = helper.getLevel().registryAccess();
        var heroes = dev.primordia.neoforge.civ.hero.Heroes.Data.FACTORY.deserializer().apply(SaveCorpus.read(SaveCorpus.root().resolve("0.41-captains/world/primordia_heroes.snbt")), in).get().heroes().values();
        var asha = heroes.stream().filter(h -> h.name().equals("Asha")).findFirst().orElseThrow();
        var pip = heroes.stream().filter(h -> h.name().equals("Pip")).findFirst().orElseThrow();
        // Leading 50.99 of 100, scouting 50.2 and fighting 2.8 as they were counted then; both talents of level 50 are still theirs.
        helper.assertTrue(asha.level(Skill.LEADING) == 152 && asha.level(Skill.SCOUTING) == 150 && asha.level(Skill.TAIL) == 8 && Math.abs(asha.fought() - 3 * Math.sqrt(8)) < 1e-9
                && asha.sheet().talents().size() == 2 && dev.primordia.core.civ.hero.HeroRules.open(asha, Skill.TAIL).stream().noneMatch(o -> o.getFirst().at == 150), "Three times what they were, and the same talents: " + asha);
        helper.assertTrue(pip.level(Skill.HEALING) == 40 && pip.fought() == 0 && pip.duty().kind() == dev.primordia.core.civ.hero.Duty.Kind.GOVERN, "and the other: " + pip);

        java.util.UUID a = new java.util.UUID(3, 1), b = new java.util.UUID(3, 2), c = new java.util.UUID(3, 3);
        CompoundTag books = new CompoundTag(), weapons = new CompoundTag(), traders = new CompoundTag(), markets = new CompoundTag();
        double[] skill = {20, 60, 100}, profit = {0, 1_500, 90_000};
        java.util.UUID[] who = {a, b, c};
        for (int i = 0; i < 3; i++) {
            CompoundTag book = new CompoundTag(), trader = new CompoundTag();
            book.putDouble("Skill", skill[i]);
            book.putDouble("Stamina", 100);
            books.put(who[i].toString(), book);
            trader.putDouble("Profit", profit[i]);
            trader.put("Lots", new CompoundTag());
            traders.put(who[i].toString(), trader);
        }
        weapons.put("Books", books);
        weapons.putInt(Versioned.TAG, 1);
        markets.put("Traders", traders);
        markets.putInt(Versioned.TAG, 2);
        var armoury = dev.primordia.neoforge.weapon.WeaponsData.FACTORY.deserializer().apply(weapons, in).get();
        helper.assertTrue(armoury.carving().equals(java.util.Map.of(b, 150.0, c, 300.0)) && armoury.books().size() == 3 && armoury.of(b).stamina() == 100, "Carving waits to be brought in: " + armoury);
        var market = dev.primordia.neoforge.civ.rival.Markets.Data.FACTORY.deserializer().apply(markets, in).save(new CompoundTag(), in);
        helper.assertTrue(market.getCompound("Trading").getDouble(b.toString()) == 112.5 && market.getCompound("Trading").getDouble(c.toString()) == 300 && !market.getCompound("Trading").contains(a.toString())
                && market.getCompound("Traders").size() == 3, "so does Trading, halfway from the first rank to the second, and a save keeps it until then: " + market);
        helper.assertTrue(dev.primordia.core.civ.rival.TradeRank.of(112.5) == 1, "at the same rank");
        helper.succeed();
    }

    /** A sheet as it was before techniques: far along in the skills of the body and in Leading, with talents of each. */
    private static CompoundTag sheetBeforeTechniques(int tail, String... talents) {
        CompoundTag sheet = new CompoundTag(), skills = new CompoundTag();
        skills.putDouble("tail", tail + 0.5);
        skills.putDouble("claws", tail + 0.5);
        for (String s : java.util.List.of("shooting", "running", "evading")) skills.putDouble(s, tail + 0.5);
        skills.putDouble("leading", 61.25);
        net.minecraft.nbt.ListTag chosen = new net.minecraft.nbt.ListTag();
        for (String t : talents) chosen.add(net.minecraft.nbt.StringTag.valueOf(t));
        sheet.put("Skills", skills);
        sheet.put("Talents", chosen);
        return sheet;
    }

    private static final java.util.Set<String> BEFORE = java.util.stream.Stream.of(dev.primordia.core.skill.Talent.BEFORE_TAIL_TECHNIQUES, dev.primordia.core.skill.Talent.BEFORE_CLAWS_TECHNIQUES,
            dev.primordia.core.skill.Talent.BEFORE_SHOOTING_TECHNIQUES, dev.primordia.core.skill.Talent.BEFORE_RUNNING_TECHNIQUES, dev.primordia.core.skill.Talent.BEFORE_EVADING_TECHNIQUES).flatMap(java.util.List::stream).collect(java.util.stream.Collectors.toSet());

    /** primordia_skills v2 to v5: the old talents of the five skills of the body are handed back, and nothing else changes. One from between has only those of the skills that came after to give back. */
    @GameTest(template = "floor", batch = "save")
    public static void playersOldTalentsAreHandedBack(GameTestHelper helper) {
        var in = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.skill.SkillsData.FACTORY.deserializer();
        java.util.UUID who = new java.util.UUID(4, 1), other = new java.util.UUID(4, 2);
        CompoundTag sheets = new CompoundTag(), book = new CompoundTag();
        sheets.put(who.toString(), sheetBeforeTechniques(300, BEFORE.toArray(String[]::new)));
        sheets.getCompound(who.toString()).getList("Talents", Tag.TAG_STRING).add(net.minecraft.nbt.StringTag.valueOf("stand_firm"));
        CompoundTag plain = new CompoundTag();
        plain.put("Skills", new CompoundTag());
        sheets.put(other.toString(), plain);
        book.put("Sheets", sheets);
        book.putBoolean("Adopted", true);
        book.putInt(Versioned.TAG, 2);
        var data = loader.apply(book, in);
        var sheet = data.get().of(who);
        helper.assertTrue(sheet.talents().equals(java.util.Set.of(dev.primordia.core.skill.Talent.STAND_FIRM)), "Only the one of Leading is left: " + sheet.talents());
        helper.assertTrue(sheet.value(Skill.TAIL) == 300 && sheet.value(Skill.LEADING) == 61.25 && data.get().adopted() && data.get().sheets().containsKey(other), "All else is as it was: " + sheet);
        for (Skill s : java.util.List.of(Skill.TAIL, Skill.CLAWS, Skill.SHOOTING, Skill.RUNNING, Skill.EVADING)) {
            var open = dev.primordia.core.skill.TalentRules.open(s, sheet.level(s), false, sheet.talents());
            helper.assertTrue(open.stream().map(o -> o.getFirst().at).toList().equals(dev.primordia.core.skill.Talent.LEVELS) && open.stream().allMatch(o -> o.stream().allMatch(dev.primordia.core.skill.Talent::technique)), "Every level is open again: " + open);
        }
        CompoundTag now = data.save(new CompoundTag(), in);
        helper.assertTrue(now.getInt(Versioned.TAG) == 5 && BEFORE.stream().noneMatch(now.toString()::contains), "Saved without them: " + now);
        helper.assertTrue(loader.apply(now.copy(), in).get().equals(data.get()), "and read back the same");
        CompoundTag between = new CompoundTag();
        sheets = new CompoundTag();
        sheets.put(who.toString(), sheetBeforeTechniques(300, "trip", "hard_hitter", "stand_firm", "champion"));
        between.put("Sheets", sheets);
        between.putInt(Versioned.TAG, 3);
        helper.assertTrue(loader.apply(between, in).get().of(who).talents().equals(java.util.Set.of(dev.primordia.core.skill.Talent.TRIP, dev.primordia.core.skill.Talent.STAND_FIRM)), "A technique of the tail chosen since stays");
        sheets.put(who.toString(), sheetBeforeTechniques(300, "trip", "rake", "never_misses", "long_wind", "duck", "like_the_wind", "stand_firm"));
        between.put("Sheets", sheets);
        between.putInt(Versioned.TAG, 4);
        helper.assertTrue(loader.apply(between, in).get().of(who).talents().equals(java.util.Set.of(dev.primordia.core.skill.Talent.TRIP, dev.primordia.core.skill.Talent.RAKE, dev.primordia.core.skill.Talent.STAND_FIRM)), "and so do those of the tail and the claws");
        helper.succeed();
    }

    /** primordia_heroes v6 to v9: the same for a hero's. */
    @GameTest(template = "floor", batch = "save")
    public static void heroesOldTalentsAreHandedBack(GameTestHelper helper) throws Exception {
        var in = helper.getLevel().registryAccess();
        var loader = dev.primordia.neoforge.civ.hero.Heroes.Data.FACTORY.deserializer();
        CompoundTag file = SaveCorpus.read(SaveCorpus.root().resolve("0.50.0/world/primordia_heroes.snbt"));
        helper.assertTrue(file.getInt(Versioned.TAG) == 6 && !file.getList("Heroes", Tag.TAG_COMPOUND).isEmpty(), "A file of before, with a hero");
        int heroes = loader.apply(file.copy(), in).get().heroes().size();
        CompoundTag hero = file.getList("Heroes", Tag.TAG_COMPOUND).getCompound(0);
        hero.put("Sheet", sheetBeforeTechniques(160, "broad_back", "ground_shaker", "big_name", "clean_kill", "thick_hide", "pack_hunter", "weak_points", "target_practice", "stand_firm"));
        var data = loader.apply(file, in);
        var h = data.get().heroes().values().stream().filter(x -> x.level(Skill.TAIL) == 160).findFirst().orElseThrow();
        helper.assertTrue(data.get().heroes().size() == heroes && h.sheet().talents().equals(java.util.Set.of(dev.primordia.core.skill.Talent.STAND_FIRM)) && h.sheet().value(Skill.TAIL) == 160.5 && h.sheet().value(Skill.LEADING) == 61.25,
                "Their points and the talent of Leading are kept: " + h);
        for (Skill s : java.util.List.of(Skill.TAIL, Skill.CLAWS, Skill.SHOOTING)) {
            var open = dev.primordia.core.skill.TalentRules.open(s, h.level(s), true, h.sheet().talents());
            helper.assertTrue(open.stream().map(o -> o.getFirst().at).toList().equals(java.util.List.of(50, 100, 150)), "Three to choose again: " + open);
        }
        CompoundTag now = data.save(new CompoundTag(), in);
        helper.assertTrue(now.getInt(Versioned.TAG) == 9 && java.util.stream.Stream.of("weak_points", "target_practice", "broad_back", "clean_kill", "thick_hide", "pack_hunter").noneMatch(now.toString()::contains), "Saved as the version of today, without them");
        helper.succeed();
    }

    /** The first start after the move brings the old skills in and leaves them where they were; the next one, with the sheets read back, clears them. */
    @GameTest(template = "floor", batch = "save_skills")
    public static void oldSkillsAreBroughtInOnce(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        java.util.UUID who = java.util.UUID.randomUUID();
        dev.primordia.neoforge.weapon.WeaponsData.forTestsOldSkill(server, java.util.Map.of(who, 60.0));
        var before = dev.primordia.neoforge.skill.SkillsData.of(server);
        helper.assertTrue(before.adopted(), "A new world has nothing to bring in, and knows it");
        dev.primordia.neoforge.skill.Skills.forTestsStart(server, false);
        helper.assertTrue(dev.primordia.neoforge.skill.Skills.value(server, who, Skill.CARVING) == 60 && !dev.primordia.neoforge.weapon.Weapons.oldSkill(server).isEmpty(), "Brought in, and still where it was");
        dev.primordia.neoforge.skill.Skills.set(server, who, Skill.CARVING, 70);
        dev.primordia.neoforge.skill.Skills.forTestsStart(server, true);
        helper.assertTrue(dev.primordia.neoforge.skill.Skills.value(server, who, Skill.CARVING) == 70 && dev.primordia.neoforge.weapon.Weapons.oldSkill(server).isEmpty(), "The next start only clears it");
        dev.primordia.neoforge.weapon.WeaponsData.forTestsOldSkill(server, java.util.Map.of(who, 90.0));
        dev.primordia.neoforge.skill.Skills.forTestsStart(server, true);
        helper.assertTrue(dev.primordia.neoforge.skill.Skills.value(server, who, Skill.CARVING) == 90 && !dev.primordia.neoforge.weapon.Weapons.oldSkill(server).isEmpty(), "An old file put back from a backup is read too");
        dev.primordia.neoforge.skill.Skills.forTestsStart(server, true);
        helper.assertTrue(dev.primordia.neoforge.weapon.Weapons.oldSkill(server).isEmpty(), "and cleared at the start after");
        dev.primordia.neoforge.skill.Skills.set(server, who, Skill.CARVING, Double.NaN);
        helper.assertTrue(dev.primordia.neoforge.skill.Skills.value(server, who, Skill.CARVING) == 90, "A number that is none changes nothing");
        helper.succeed();
    }

    /**
     * The newest release in the corpus has a file for every saved format, every format is listed in SaveFiles, and
     * every format that has been upgraded has a hand-built file at each older version.
     */
    @GameTest(template = "floor", batch = "save")
    public static void goldenSavesCoverEveryFormat(GameTestHelper helper) throws Exception {
        var before = dev.primordia.neoforge.voyage.Galaxies.Data.FACTORY.deserializer().apply(SaveCorpus.read(SaveCorpus.root().resolve("0.38.0/world/primordia_galaxy.snbt")), helper.getLevel().registryAccess());
        helper.assertTrue(before.size() > 0 && !before.empiresVary(), "A 0.38.0 world keeps the empire names and bodies it had");
        var root = SaveCorpus.root();
        var releases = SaveCorpus.releases(root);
        helper.assertTrue(!releases.isEmpty(), "No release folder in the save corpus");
        var newest = releases.get(releases.size() - 1);
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String name : dev.primordia.neoforge.save.SaveFiles.WORLD.keySet())
            if (!java.nio.file.Files.exists(newest.resolve("world").resolve(name + ".snbt"))) missing.add("world/" + name);
        CompoundTag player = java.nio.file.Files.exists(newest.resolve("player.snbt")) ? SaveCorpus.read(newest.resolve("player.snbt")) : new CompoundTag();
        for (String name : dev.primordia.neoforge.save.SaveFiles.PLAYER.keySet())
            if (!player.contains(dev.primordia.neoforge.save.SaveFiles.attachmentId(name))) missing.add("player " + name);
        for (String name : dev.primordia.neoforge.save.SaveFiles.CHUNK.keySet())
            if (!java.nio.file.Files.exists(newest.resolve("chunks").resolve(name + ".snbt"))) missing.add("chunks/" + name);
        for (var ef : dev.primordia.neoforge.save.SaveFiles.ENTITY.values())
            if (!java.nio.file.Files.isDirectory(newest.resolve(ef.folder()))) missing.add(ef.folder() + "/");
        helper.assertTrue(missing.isEmpty(), newest.getFileName() + " has no corpus file for " + missing
                + "; run ./gradlew runGameTestServer -PwriteSaveCorpus (or hand-build one if no game test saves it)");

        // Every chain in SaveFormats belongs to a listed file.
        java.util.Set<Object> listed = new java.util.HashSet<>();
        dev.primordia.neoforge.save.SaveFiles.WORLD.values().forEach(f -> listed.add(f.migrations()));
        dev.primordia.neoforge.save.SaveFiles.PLAYER.values().forEach(f -> { if (f.migrations() != null) listed.add(f.migrations()); });
        dev.primordia.neoforge.save.SaveFiles.ENTITY.values().forEach(f -> listed.add(f.migrations()));
        dev.primordia.neoforge.save.SaveFiles.CHUNK.values().forEach(f -> listed.add(f.migrations()));
        java.util.Map<String, dev.primordia.core.save.Migrations<?>> chains = new java.util.LinkedHashMap<>();
        for (var field : SaveFormats.class.getFields()) {
            if (field.get(null) instanceof dev.primordia.core.save.Migrations<?> m) {
                chains.put(field.getName(), m);
                helper.assertTrue(listed.contains(m), "SaveFormats." + field.getName() + " is not listed in SaveFiles");
            }
        }

        // Every version a chain has upgraded from (v1 and up, plus v0 when its step does real work) has a file saved at it.
        java.util.Map<String, java.util.Set<Integer>> seen = new java.util.HashMap<>();
        for (var set : SaveCorpus.sets(root)) {
            var world = set.resolve("world");
            if (java.nio.file.Files.isDirectory(world)) {
                try (var files = java.nio.file.Files.list(world)) {
                    for (var f : files.toList()) {
                        var wf = dev.primordia.neoforge.save.SaveFiles.WORLD.get(f.getFileName().toString().replaceFirst("\\.snbt$", ""));
                        if (wf != null) seen.computeIfAbsent(wf.migrations().name(), k -> new java.util.HashSet<>()).add(SaveCorpus.read(f).getInt(Versioned.TAG));
                    }
                }
            }
            for (var cf : dev.primordia.neoforge.save.SaveFiles.CHUNK.values()) {
                java.nio.file.Path chunk = set.resolve("chunks").resolve(cf.name() + ".snbt");
                if (java.nio.file.Files.exists(chunk)) seen.computeIfAbsent(cf.migrations().name(), k -> new java.util.HashSet<>()).add(SaveCorpus.read(chunk).getInt(Versioned.FIELD));
            }
            if (java.nio.file.Files.exists(set.resolve("player.snbt"))) {
                CompoundTag all = SaveCorpus.read(set.resolve("player.snbt"));
                for (var pf : dev.primordia.neoforge.save.SaveFiles.PLAYER.values()) {
                    Tag t = all.get(dev.primordia.neoforge.save.SaveFiles.attachmentId(pf.name()));
                    if (pf.migrations() != null && t instanceof CompoundTag c)
                        seen.computeIfAbsent(pf.migrations().name(), k -> new java.util.HashSet<>()).add(c.getInt(Versioned.FIELD));
                }
            }
        }
        for (var c : SaveCorpus.creatures(root).values()) {
            Tag rec = dev.primordia.neoforge.entity.CreatureRecord.recordTag(c);
            seen.computeIfAbsent(SaveFormats.CREATURE.name(), k -> new java.util.HashSet<>())
                    .add(rec instanceof CompoundTag ct ? ct.getInt(Versioned.FIELD) : 0);
        }
        java.util.List<String> unexercised = new java.util.ArrayList<>();
        for (var e : chains.entrySet()) {
            var m = e.getValue();
            for (int v = 0; v < m.current(); v++) {
                boolean introducedOnly = m.current() == 1; // a lone v0 -> v1 step only adds the version field
                if (introducedOnly) continue;
                if (!seen.getOrDefault(m.name(), java.util.Set.of()).contains(v)) unexercised.add(e.getKey() + " v" + v);
            }
        }
        helper.assertTrue(unexercised.isEmpty(), "Upgrade steps with no corpus file saved at their version (hand-build one): " + unexercised);
        helper.succeed();
    }

    // ---- Creature record (CreatureRecord, SaveFormats.CREATURE) -----------------------------------------------------

    /** The states the corpus must hold a saved creature in, by file name. */
    static final java.util.List<String> CREATURE_STATES = java.util.List.of("wild", "pack", "nest-resident", "herd-member",
            "tribe-kin-with-job", "downed", "alpha", "apex-guard", "baby", "wild-flying", "wild-swimming", "pre-spawner-wild", "every-key");

    /** Every corpus creature loads, saves and loads again with an equal record, and the corpus has every state. */
    @GameTest(template = "floor", batch = "save")
    public static void corpusCreaturesRoundTrip(GameTestHelper helper) throws Exception {
        var all = SaveCorpus.creatures(SaveCorpus.root());
        java.util.Set<String> states = new java.util.HashSet<>();
        java.util.List<String> problems = new java.util.ArrayList<>();
        for (var e : all.entrySet()) {
            states.add(e.getKey().replaceFirst(".*/", "").replaceFirst("\\.snbt$", ""));
            SaveCorpus.checkCreature(e.getKey(), e.getValue(), helper.getLevel(), problems);
        }
        var missing = new java.util.ArrayList<>(CREATURE_STATES);
        missing.removeAll(states);
        helper.assertTrue(missing.isEmpty(), "The save corpus has no creature saved as " + missing);
        helper.assertTrue(problems.isEmpty(), problems.size() + " corpus creature problems:\n  " + String.join("\n  ", problems));
        helper.succeed();
    }

    /** Version 0's loose keys each land in their place in the record, and WildSpawnVersion folds into pre_spawner. */
    @GameTest(template = "floor", batch = "save")
    public static void looseCreatureKeysGatherIntoTheRecord(GameTestHelper helper) {
        var provider = helper.getLevel().registryAccess();
        UUID a = new UUID(1, 2), b = new UUID(3, 4);
        CompoundTag v0 = new CompoundTag();
        CompoundTag genome = new CompoundTag();
        genome.putInt("format", 1);
        v0.put("Genome", genome);
        v0.putString("Order", "nest");
        v0.putLong("KeptAt", 5L);
        v0.putLong("MoultDay", 3L);
        v0.putBoolean("FedSinceMoult", true);
        v0.putInt("GrowTicks", 100);
        v0.putBoolean("Heatproof", true);
        v0.putString("PrimordiaOwner", "settlement:" + a);
        v0.putString("TribeTool", "tribe_shield");
        v0.putInt("ColourVariant", 7);
        v0.putInt("Rank", 2);
        v0.putString("AlphaPart", "primordia:horns");
        v0.putInt("DownedTicks", 40);
        ListTag guard = new ListTag();
        guard.add(NbtUtils.createUUID(a));
        v0.put("ApexGuarding", guard);
        CompoundTag mark = new CompoundTag();
        mark.putLong("Herd", 9L);
        v0.put("WildSpawn", mark);
        ListTag impressed = new ListTag();
        impressed.add(NbtUtils.createUUID(b));
        v0.put("ImpressedBy", impressed);
        v0.putLong("HerdNest", 11L);
        CompoundTag bond = new CompoundTag();
        bond.putLongArray("Times", new long[] {1, 2, 3});
        bond.putString("Want", "minecraft:apple");
        bond.putString("Favourite", "minecraft:glow_berries");
        ListTag pouch = new ListTag();
        pouch.add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOW_BERRIES, 3).save(provider));
        bond.put("Pouch", pouch);
        v0.put("PrimordiaBond", bond);
        v0.putString("Job", "gatherer");
        v0.put("JobPost", NbtUtils.writeBlockPos(new BlockPos(1, 2, 3)));
        ListTag carried = new ListTag();
        carried.add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 12).save(provider));
        v0.put("Carried", carried);
        v0.putInt("Health", 10); // vanilla's own keys stay out of the record

        var r = dev.primordia.neoforge.entity.CreatureRecord.read(v0, provider);
        helper.assertTrue(r.genome().map(g -> g.getInt("format") == 1).orElse(false), "genome");
        helper.assertTrue(r.order().equals("nest") && r.keptAt().equals(Optional.of(5L)), "order and kept-at");
        helper.assertTrue(r.moultDay() == 3 && r.fedSinceMoult(), "moult");
        helper.assertTrue(r.growTicks().equals(Optional.of(100)) && r.heatproof(), "grow ticks and heatproof");
        helper.assertTrue(r.groupOwner().equals("settlement:" + a) && r.tribeTool().equals("tribe_shield"), "group owner and tribe tool");
        helper.assertTrue(r.colourVariant().equals(Optional.of(7)), "colour");
        var c = r.combat();
        helper.assertTrue(c.rank() == 2 && c.alphaPart().equals("primordia:horns") && c.downedTicks() == 40 && c.apexGuarding().equals(java.util.List.of(a)), "combat: " + c);
        var w = r.wild();
        helper.assertTrue(w.mark().map(m -> m.getLong("Herd") == 9L).orElse(false) && w.impressedBy().equals(java.util.List.of(b))
                && w.herdNest().equals(Optional.of(11L)) && w.preSpawner(), "wild: " + w);
        var bd = r.bond().orElseThrow();
        helper.assertTrue(java.util.Arrays.equals(bd.times(), new long[] {1, 2, 3}) && bd.want().equals("minecraft:apple") && bd.favourite().equals("minecraft:glow_berries")
                && bd.pouch().size() == 1 && bd.pouch().get(0).getCount() == 3, "bond");
        var wk = r.work().orElseThrow();
        helper.assertTrue(wk.job().equals("hauler") && wk.post().equals(Optional.of(new BlockPos(1, 2, 3)))
                && wk.carried().size() == 1 && wk.carried().get(0).getCount() == 12, "work");
        CompoundTag written = new CompoundTag();
        r.write(written, provider);
        helper.assertTrue(!written.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY).contains("Health"), "Vanilla keys stay out");

        v0.putInt("WildSpawnVersion", 1);
        helper.assertTrue(!dev.primordia.neoforge.entity.CreatureRecord.read(v0, provider).wild().preSpawner(), "Saved by the spawner era: not an old-world creature");
        helper.succeed();
    }

    /**
     * Town roles v1 -> v2 (each town's saved member list): an older world gains an empty list, so everyone lives where
     * the old rule puts them, and its stewards and leaders' last visits are untouched. v2 -> v3 adds the offices, with
     * nobody in them. A file of today keeps its homes and officers.
     */
    @GameTest(template = "floor", batch = "save")
    public static void oldTownRolesGainAnEmptyMemberList(GameTestHelper helper) {
        var provider = helper.getLevel().registryAccess();
        UUID town = new UUID(7, 1), steward = new UUID(7, 2), resident = new UUID(7, 3);
        CompoundTag v1 = new CompoundTag();
        v1.putInt(Versioned.TAG, 1);
        net.minecraft.nbt.ListTag stewards = new net.minecraft.nbt.ListTag();
        CompoundTag st = new CompoundTag();
        st.putUUID("Town", town);
        st.putUUID("Steward", steward);
        st.putLong("Since", 42L);
        stewards.add(st);
        v1.put("Stewards", stewards);
        net.minecraft.nbt.ListTag seen = new net.minecraft.nbt.ListTag();
        CompoundTag at = new CompoundTag();
        at.putUUID("Town", town);
        at.putLong("At", 99L);
        seen.add(at);
        v1.put("LeaderSeen", seen);

        CompoundTag up = Versioned.upgrade(v1.copy(), SaveFormats.TOWN_ROLES);
        helper.assertTrue(up.contains("Residents") && up.getList("Residents", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty(),
                "An empty list for an old world: " + up);
        helper.assertTrue(up.getList("Offices", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty() && up.contains("Offices"), "And nobody holds an office");
        helper.assertTrue(up.get("Stewards").equals(v1.get("Stewards")) && up.get("LeaderSeen").equals(v1.get("LeaderSeen")), "Nothing else is touched");
        var old = dev.primordia.neoforge.civ.Roles.Data.FACTORY.deserializer().apply(v1.copy(), provider);
        helper.assertTrue(old.stewards(town).equals(java.util.Map.of(steward, 42L)) && old.leaderSeen(town) == 99L
                && old.home(resident).isEmpty() && old.residents(town).isEmpty(), "The old file loads with nobody's home saved");

        CompoundTag v2 = up.copy();
        v2.putInt(Versioned.TAG, 4); // as a save stamps it
        CompoundTag held = new CompoundTag();
        held.putUUID("Town", town);
        held.putString("Office", "marshal");
        held.putUUID("Player", resident);
        v2.getList("Offices", net.minecraft.nbt.Tag.TAG_COMPOUND).add(held);
        CompoundTag home = new CompoundTag();
        home.putUUID("Player", resident);
        home.putUUID("Town", town);
        v2.getList("Residents", net.minecraft.nbt.Tag.TAG_COMPOUND).add(home);
        helper.assertTrue(Versioned.upgrade(v2.copy(), SaveFormats.TOWN_ROLES).equals(v2), "Once saved, nothing is raised twice");
        var now = dev.primordia.neoforge.civ.Roles.Data.FACTORY.deserializer().apply(v2.copy(), provider);
        helper.assertTrue(now.home(resident).equals(Optional.of(town)) && now.residents(town).equals(java.util.List.of(resident)), "A saved home loads");
        helper.assertTrue(now.offices(town).equals(java.util.Map.of(dev.primordia.core.civ.TownRoles.Office.MARSHAL, resident)), "And an office");
        CompoundTag saved = now.save(new CompoundTag(), provider);
        helper.assertTrue(saved.get("Residents").equals(v2.get("Residents")) && saved.get("Stewards").equals(v2.get("Stewards")) && saved.get("Offices").equals(v2.get("Offices")) && saved.getInt(Versioned.TAG) == 4,
                "And is saved again as it was: " + saved);
        helper.succeed();
    }

    /** Tribe work v1 -> v2: a tribe saved before Auto keeps its chief's counts (Auto off); new tribes start with it on. */
    @GameTest(template = "floor", batch = "save")
    public static void oldTribeWorkKeepsItsCounts(GameTestHelper helper) {
        CompoundTag v1 = new CompoundTag();
        v1.putInt(Versioned.TAG, 1);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        CompoundTag w = new CompoundTag();
        w.putUUID("Tribe", new UUID(5, 6));
        CompoundTag targets = new CompoundTag();
        targets.putInt("builder", 4);
        w.put("Targets", targets);
        list.add(w);
        v1.put("Work", list);
        CompoundTag up = Versioned.upgrade(v1, SaveFormats.TRIBE_WORK);
        CompoundTag first = up.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(first.contains("Auto") && !first.getBoolean("Auto"), "Auto off for an old tribe: " + first);
        helper.assertTrue(dev.primordia.core.tribe.TribeWork.fresh(new UUID(1, 1), dev.primordia.core.progress.Diet.HERBIVORE).auto(), "on for a new one");
        helper.succeed();
    }

    /** Tide pool v1 -> v2 (the size ladder): 600 growth in all instead of 750, and nobody loses a step. */
    @GameTest(template = "floor", batch = "save")
    public static void oldSpawnlingGrowthKeepsItsStep(GameTestHelper helper) {
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var codec = dev.primordia.neoforge.tidepool.SpawnlingData.CODEC;
        // Half way through step 3 (150 to 285), then full grown.
        var half = codec.parse(ops, tag("{data_version:1,growth:218,food:{plant:20,meat:3},moisture:400}")).getOrThrow();
        helper.assertTrue(half.step() == 2 && Math.abs(dev.primordia.core.tidepool.TidePoolRules.stepProgress(half.growth()) - 0.5) < 0.02, "Same step and share: " + half.growth());
        helper.assertTrue(half.food().plant() == 20 && half.moisture() == 400, "The rest is kept: " + half);
        helper.assertTrue(codec.parse(ops, tag("{data_version:1,growth:750}")).getOrThrow().step() == 5, "Full size stays full size");
        // Saved again, it is not mapped twice.
        var again = codec.parse(ops, codec.encodeStart(ops, half).getOrThrow()).getOrThrow();
        helper.assertTrue(again.growth() == half.growth(), "Mapped once: " + again.growth());
        helper.succeed();
    }

    /** Nest list v1 -> v2 (Nest levels): level to be set, form "nest", the herd's counts gone, residents kept. */
    @GameTest(template = "floor", batch = "save")
    public static void oldNestListGainsLevelAndForm(GameTestHelper helper) {
        CompoundTag v1 = new CompoundTag();
        v1.putInt(Versioned.TAG, 1);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        CompoundTag n = new CompoundTag();
        n.putString("Dim", "minecraft:overworld");
        n.putLong("Pos", 0L);
        n.putUUID("Owner", new UUID(1, 2));
        n.putInt("Food", 30);
        n.putInt("Waiting", 2);
        n.putInt("WaitCap", 6);
        net.minecraft.nbt.ListTag names = new net.minecraft.nbt.ListTag();
        names.add(net.minecraft.nbt.StringTag.valueOf("Mossy"));
        n.put("Residents", names);
        n.putInt("ResidentCap", 6);
        list.add(n);
        v1.put("Nests", list);
        CompoundTag original = v1.copy();
        CompoundTag up = Versioned.upgrade(v1, SaveFormats.NESTS);
        CompoundTag first = up.getList("Nests", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        var residents = first.getList("Residents", net.minecraft.nbt.Tag.TAG_STRING);
        helper.assertTrue(first.getInt("Level") == 0 && first.getString("Form").equals("nest") && !first.contains("Waiting")
                && !first.contains("WaitCap") && first.getInt("Food") == 30, "Upgraded: " + first);
        helper.assertTrue(residents.size() == 1 && residents.getString(0).equals("Mossy"), "Residents kept: " + residents);
        var ledger = dev.primordia.neoforge.nest.NestLedger.FACTORY.deserializer().apply(original, helper.getLevel().registryAccess());
        CompoundTag again = ledger.save(new CompoundTag(), helper.getLevel().registryAccess());
        helper.assertTrue(again.getList("Nests", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).equals(first), "Loads and saves the same: " + again);
        helper.succeed();
    }

    private static CompoundTag tag(String snbt) {
        try {
            return net.minecraft.nbt.TagParser.parseTag(snbt);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(snbt, e);
        }
    }

    /** money v1 -> v2: every purse, fund and logged move is 50 times as much, once; emeralds are still emeralds. */
    @GameTest(template = "floor", batch = "save")
    public static void oldMoneyIsWorthFiftyTimesAsMuchOnce(GameTestHelper helper) {
        UUID ann = new UUID(1, 2), rich = new UUID(1, 3), town = new UUID(1, 4);
        CompoundTag v1 = tag("{DataVersion:1,Purses:{\"" + ann + "\":29,\"" + rich + "\":900000000},Funds:{\"" + town + "\":{Balance:160,Log:["
                + "{Day:3L,Who:\"\",Amount:240,Reason:\"route\",To:\"\"},{Day:4L,Who:\"Ann\",Amount:-80,Reason:\"strike\",To:\"\"}]}},"
                + "Changed:{\"" + ann + "\":{Day:4L,Emeralds:12}},Told:[\"" + ann + "\"]}");
        var reg = helper.getLevel().registryAccess();
        var data = dev.primordia.neoforge.money.MoneyData.FACTORY.deserializer().apply(v1.copy(), reg);
        var bank = data.get();
        helper.assertTrue(bank.purse(ann).balance() == 1_450 && bank.purse(rich).balance() == dev.primordia.core.money.Purse.MAX, "Purses: " + bank.purses());
        helper.assertTrue(bank.fund(town).balance() == 8_000 && bank.fund(town).log().stream().map(dev.primordia.core.money.TownFund.Move::amount).toList().equals(java.util.List.of(12_000, -4_000)),
                "The fund, and its list still adds up to it: " + bank.fund(town));
        helper.assertTrue(bank.changed().get(ann).emeralds() == 12 && bank.told().contains(ann), "Emeralds changed today are a count, not money");
        CompoundTag saved = data.save(new CompoundTag(), reg);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.MONEY.current(), "Saved as the new format");
        helper.assertTrue(dev.primordia.neoforge.money.MoneyData.FACTORY.deserializer().apply(saved, reg).get().equals(bank), "Loaded again, nothing is raised twice");
        helper.succeed();
    }

    /** sieges v1 -> v2: what a camp was assembling takes a plot each, and a gate's old meter is the same share of its health. */
    @GameTest(template = "floor", batch = "save")
    public static void oldSiegesComeIntoTheAssaultRules(GameTestHelper helper) {
        String design = dev.primordia.core.civ.vehicle.VehicleDesign.of("Test", dev.primordia.core.civ.vehicle.VehiclePart.CART,
                java.util.List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS, dev.primordia.core.civ.vehicle.VehiclePart.RAM), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).encode();
        CompoundTag old = tag("{DataVersion:1,Sieges:[{Dim:\"minecraft:overworld\",Phase:\"OPEN\",Meter:0.3d,GateNORTH:0.25d,Nights:1}]}");
        CompoundTag siege = old.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        java.util.UUID city = java.util.UUID.randomUUID(), by = java.util.UUID.randomUUID();
        siege.putUUID("City", city);
        siege.putUUID("Town", java.util.UUID.randomUUID());
        siege.put("Banner", net.minecraft.nbt.NbtUtils.writeBlockPos(net.minecraft.core.BlockPos.ZERO));
        var builds = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < 2; i++) {
            CompoundTag b = new CompoundTag();
            b.putString("Design", design);
            b.putUUID("By", by);
            b.putLong("Done", 500 + i);
            b.putBoolean("Paid", true);
            builds.add(b);
        }
        siege.put("Builds", builds);
        CompoundTag up = Versioned.upgrade(old, SaveFormats.SIEGES).getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        var plots = up.getList("Builds", net.minecraft.nbt.Tag.TAG_COMPOUND);
        helper.assertTrue(plots.getCompound(0).getInt("Plot") == 0 && plots.getCompound(1).getInt("Plot") == 1 && plots.getCompound(1).getLong("Done") == 501, "A plot each: " + plots);
        var back = dev.primordia.neoforge.civ.war.Sieges.forTestsLoad(old, helper.getLevel().registryAccess(), city);
        helper.assertTrue(back.fighting() && back.meter() == 0.3 && dev.primordia.core.civ.war.AssaultRules.gateLeft(back.gate(dev.primordia.core.civ.war.SiegeRules.Gate.NORTH), false) == 150
                && dev.primordia.core.civ.war.AssaultRules.gateLeft(back.gate(dev.primordia.core.civ.war.SiegeRules.Gate.SOUTH), true) == 400, "A gate a quarter broken has three quarters of its health: " + back.gate(dev.primordia.core.civ.war.SiegeRules.Gate.NORTH));
        helper.succeed();
    }

    /** lord_sieges v1 -> v2: a camp goes on without its rams, and with a catapult if it had nothing else. */
    @GameTest(template = "floor", batch = "save")
    public static void oldLordsCampsGoOnWithoutRams(GameTestHelper helper) {
        CompoundTag up = Versioned.upgrade(tag("{DataVersion:1,Camps:[{Plan:[\"ram\",\"tower\",\"ram\"],Built:3,Work:40},{Plan:[\"ram\"],Built:1,Work:40},{Plan:[\"tower\"],Built:1,Work:40}]}"), SaveFormats.LORD_SIEGES);
        var camps = up.getList("Camps", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < 3; i++) {
            CompoundTag want = tag(java.util.List.of("{Plan:[\"tower\"],Built:2,Work:0}", "{Plan:[\"catapult\"],Built:1,Work:0}", "{Plan:[\"tower\"],Built:1,Work:40}").get(i));
            helper.assertTrue(camps.getCompound(i).equals(want), "Without its rams: " + camps.getCompound(i));
        }
        helper.succeed();
    }

    /** sieges v2 -> v3: one from before has whole walls and full food, and what can't be read of a new one costs only that. */
    @GameTest(template = "floor", batch = "save")
    public static void aSiegeFromBeforeHungerIsWhole(GameTestHelper helper) {
        var reg = helper.getLevel().registryAccess();
        CompoundTag old = tag("{DataVersion:2,Sieges:[{Dim:\"minecraft:overworld\",Phase:\"DECLARED\",Meter:0.0d,GateNORTH:0.5d,Camp:400}]}");
        CompoundTag siege = old.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        java.util.UUID city = java.util.UUID.randomUUID();
        siege.putUUID("City", city);
        siege.putUUID("Town", java.util.UUID.randomUUID());
        siege.put("Banner", net.minecraft.nbt.NbtUtils.writeBlockPos(net.minecraft.core.BlockPos.ZERO));
        var was = dev.primordia.neoforge.civ.war.Sieges.forTestsLoad(old.copy(), reg, city);
        helper.assertTrue(was.forTestsState().equals("walls 0.0, food 4 of 4, empty 0, bombard 0, no sally") && was.gate(dev.primordia.core.civ.war.SiegeRules.Gate.NORTH) == 0.5, "Whole walls and full food: " + was.forTestsState());
        siege.putDouble("Walls", 0.25);
        siege.putIntArray("Food", new int[]{2, 6});
        siege.putString("Sally", "torn");
        siege.putString("Bombard", "torn");
        old.putInt(Versioned.TAG, 3);
        var torn = dev.primordia.neoforge.civ.war.Sieges.forTestsLoad(old, reg, city);
        helper.assertTrue(torn.forTestsState().equals("walls 0.25, food 2 of 6, empty 0, bombard 0, no sally"), "Only what is torn is gone: " + torn.forTestsState());
        helper.succeed();
    }

    /** vehicles v3 -> v4: a full book of 24 is the town's shelf, in order, and its vehicles know their designs. */
    @GameTest(template = "floor", batch = "save")
    public static void anOldBlueprintBookIsTheTownsShelf(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.40-vehicle-book/world/primordia_vehicles.snbt"));
        java.util.List<String> book = old.getList("Towns", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getList("Book", net.minecraft.nbt.Tag.TAG_STRING).stream().map(net.minecraft.nbt.Tag::getAsString).toList();
        var reg = helper.getLevel().registryAccess();
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.load(old.copy(), reg);
        java.util.UUID town = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{11, 12, 13, 14}), known = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{1, 2, 3, 4}), rig = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{1, 2, 3, 5});
        var shelf = data.shelf(town);
        helper.assertTrue(book.size() == 24 && shelf.stream().map(dev.primordia.core.civ.vehicle.DesignEntry::code).toList().equals(book), "All 24, in order, letter for letter: " + shelf.size());
        helper.assertTrue(shelf.get(2).design().isPresent() && shelf.get(3).design().isEmpty() && shelf.get(3).name().equals("Later"), "One with a part that is gone, and one that can't be read, are there too");
        helper.assertTrue(data.designOf(town, known).equals(java.util.Optional.of(shelf.stream().filter(e -> e.name().equals("Hauler 7")).findFirst().orElseThrow().id())) && data.designOf(town, rig).isEmpty(), "A vehicle has the design of its name");
        // It was called Hauler as another design is, so the book had its own as Hauler 21.
        java.util.UUID numbered = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{1, 2, 3, 6});
        var own = shelf.stream().filter(e -> e.name().equals("Hauler 21")).findFirst().orElseThrow();
        var fresh = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.load(old.copy(), reg);
        fresh.adopt(town, numbered, own.design().orElseThrow().withName("Hauler"));
        fresh.adopt(town, known, shelf.get(0).design().orElseThrow().withName("Hauler 7"));
        helper.assertTrue(fresh.designOf(town, numbered).equals(java.util.Optional.of(own.id())) && fresh.designOf(town, known).equals(data.designOf(town, known)) && fresh.shelf(town).equals(shelf), "Once it loads it has its own, and a right guess stays");
        var rigs = own.design().orElseThrow().withLooks(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).withName("Rig");
        fresh.adopt(town, rig, rigs);
        helper.assertTrue(fresh.shelf(town).size() == 25 && fresh.designOf(town, rig).equals(java.util.Optional.of(fresh.shelf(town).get(0).id())), "One that is nowhere on the shelf is put there");
        CompoundTag saved = data.save(new CompoundTag(), reg);
        var again = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.load(saved, reg);
        helper.assertTrue(saved.getInt(Versioned.TAG) == SaveFormats.VEHICLES.current() && again.shelf(town).equals(shelf), "Saved and loaded again, nothing changed");
        helper.succeed();
    }

    /** vehicles v6 -> v7: each vehicle counts as what its design goes on, whoever saved that, and as a land vehicle with none, until it loads. */
    @GameTest(template = "floor", batch = "save")
    public static void oldVehiclesCountByWhatTheyGoOn(GameTestHelper helper) throws Exception {
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.45-hand-built-vehicle-kinds/world/primordia_vehicles.snbt"));
        var reg = helper.getLevel().registryAccess();
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.load(old, reg);
        java.util.UUID town = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{0, 0, 6, 1}), stray = net.minecraft.core.UUIDUtil.uuidFromIntArray(new int[]{0, 0, 8, 4});
        java.util.function.Function<dev.primordia.neoforge.civ.vehicle.VehicleSavedData, java.util.List<Integer>> counts = d ->
                java.util.stream.Stream.concat(dev.primordia.core.civ.vehicle.FleetRules.KINDS.stream().map(k -> d.count(town, k)), java.util.stream.Stream.of(d.count(town, true))).toList();
        helper.assertTrue(data.fleet(town).size() == 5 && counts.apply(data).equals(java.util.List.of(3, 1, 1, 1)), "A cart, a stray and a build on land, a boat, a plane, and a harvester apart: " + counts.apply(data));
        data.setDomain(town, stray, dev.primordia.core.civ.vehicle.VehiclePart.Domain.SEA);
        var again = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.load(data.save(new CompoundTag(), reg), reg);
        helper.assertTrue(counts.apply(again).equals(java.util.List.of(2, 2, 1, 1)), "The stray was a boat, and that is saved: " + counts.apply(again));
        helper.succeed();
    }

    /** wellsprings v2 -> v3: a spice wellspring gets a cave still to be made, and a city that holds one has dug its days. */
    @GameTest(template = "floor", batch = "save")
    public static void oldSpiceWellspringsGetACave(GameTestHelper helper) {
        CompoundTag up = Versioned.upgrade(tag("{DataVersion:2,Sites:[{Kind:\"gold\",State:\"city\"},{Kind:\"gold\",State:\"town\"},{Kind:\"stone\",State:\"city\"}]}"), SaveFormats.WELLSPRINGS);
        var sites = up.getList("Sites", net.minecraft.nbt.Tag.TAG_COMPOUND);
        CompoundTag city = sites.getCompound(0).getCompound("Root"), town = sites.getCompound(1).getCompound("Root"), stone = sites.getCompound(2).getCompound("Root");
        helper.assertTrue(city.getString("State").equals("waiting") && city.getInt("Dug") == 3 && city.getInt("Store") == 40, "A city's: " + city);
        helper.assertTrue(town.getString("State").equals("waiting") && town.getInt("Dug") == 0, "A town's: " + town);
        helper.assertTrue(stone.getString("State").equals("none"), "No cave under stone: " + stone);
        up = Versioned.upgrade(tag("{DataVersion:3,Sites:[{Kind:\"gold\",State:\"city\",Store:50,Root:{State:\"open\"}},{Kind:\"gold\",State:\"town\",Store:50,Root:{State:\"waiting\"}},"
                + "{Kind:\"gold\",State:\"town\",Store:50,Root:{State:\"open\",Reached:1b}},{Kind:\"gold\",State:\"free\",Store:50,Root:{State:\"none\"}},{Kind:\"stone\",State:\"free\",Store:50,Root:{State:\"none\"}}]}"),
                SaveFormats.WELLSPRINGS);
        sites = up.getList("Sites", net.minecraft.nbt.Tag.TAG_COMPOUND);
        int[] above = {0, 50, 50, 50, 50};
        for (int i = 0; i < above.length; i++) helper.assertTrue(sites.getCompound(i).getInt("Store") == above[i] && sites.getCompound(i).getBoolean("Surface") == (i == 1), "Spice above and below, " + i + ": " + sites.getCompound(i));
        helper.succeed();
    }

    /** voyage v14 -> v15: the Kiln lit by anyone was lit for all, so the step marks that every town keeps it; unlit, nobody has it. */
    @GameTest(template = "floor", batch = "save")
    public static void anOldLitKilnIsMarkedForEveryTown(GameTestHelper helper) {
        String first = "Firsts:[{Player:[I;0,0,1,2],Planet:\"primordia:%s\",Firsts:[\"landed\",\"%s\"]}],Kiln:{LitBy:\"Cinderholt\",LitDay:41L,Players:{},Towns:{},Used:{}}}";
        CompoundTag lit = Versioned.upgrade(tag("{DataVersion:14," + first.formatted("kiln", "waymark")), SaveFormats.VOYAGE).getCompound("Kiln");
        helper.assertTrue(lit.getBoolean("EveryTown") && lit.getList("Lit", net.minecraft.nbt.Tag.TAG_STRING).isEmpty() && lit.getString("LitBy").equals("Cinderholt") && lit.getLong("LitDay") == 41, "Lit: " + lit);
        for (String[] not : new String[][]{{"kiln", "apex"}, {"hush", "waymark"}}) {
            CompoundTag dark = Versioned.upgrade(tag("{DataVersion:14," + first.formatted((Object[]) not)), SaveFormats.VOYAGE).getCompound("Kiln");
            helper.assertTrue(dark.contains("EveryTown") && !dark.getBoolean("EveryTown"), "Not lit: " + dark);
        }
        helper.succeed();
    }

    /** deeds v2 -> v3: a drive now takes more alliances, and whoever had one by the old count keeps it, once. */
    @GameTest(template = "floor", batch = "save")
    public static void drivesAlliancesGaveAreKept(GameTestHelper helper) {
        CompoundTag up = Versioned.upgrade(tag("{DataVersion:2,Players:{none:{Subjects:{star_charted:[\"1\"]}},one:{Subjects:{alliance:[\"a\"]}},three:{Subjects:{alliance:[\"a\",\"b\",\"c\"]}}}}"), SaveFormats.DEEDS);
        java.util.function.Function<String, java.util.List<String>> kept = who -> up.getCompound("Players").getCompound(who).getList("Drives", net.minecraft.nbt.Tag.TAG_STRING).stream().map(net.minecraft.nbt.Tag::getAsString).toList();
        helper.assertTrue(kept.apply("none").isEmpty() && kept.apply("one").equals(java.util.List.of("ring4")) && kept.apply("three").equals(java.util.List.of("ring4", "ring5")), "Kept: " + up);
        Versioned.stamp(up, SaveFormats.DEEDS);
        up.getCompound("Players").getCompound("none").getCompound("Subjects").put("alliance", up.getCompound("Players").getCompound("one").getCompound("Subjects").getList("alliance", net.minecraft.nbt.Tag.TAG_STRING).copy());
        helper.assertTrue(Versioned.upgrade(up.copy(), SaveFormats.DEEDS).equals(up), "An alliance made since gives none");
        ServerPlayer p = TestPlayers.mock(helper);
        dev.primordia.neoforge.voyage.Deeds.forTestsKept(p, java.util.List.of("ring4"));
        helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.found(p).contains("ring4") && dev.primordia.neoforge.voyage.Deeds.forTestsReload(p.server).toString().contains("ring4"), "And it is theirs to fit, and saved");
        dev.primordia.neoforge.voyage.Deeds.forTestsForget(p.server, p.getUUID(), p.getUUID());
        helper.succeed();
    }

    /** realms v8 -> v9: the sums empires had already named are 50 times as much, once, and nothing beside them moves. */
    @GameTest(template = "floor", batch = "save")
    public static void oldSumsEmpiresNamedAreWorthFiftyTimesAsMuchOnce(GameTestHelper helper) {
        String pair = new UUID(1, 4) + "|primordia:lumen";
        CompoundTag v8 = tag("{DataVersion:8,Boards:{\"" + pair + "\":{Serial:3,Done:1,Open:[{Kind:\"corsairs\",Target:\"near\",Need:3,Base:0,Done:1,Pay:24,Standing:6,Text:\"\"}]}},"
                + "Marks:{\"tribute|" + pair + "\":3L,\"tribute_sum|" + pair + "\":80L,\"purse|" + pair + "\":11L,\"purse_sum|" + pair + "\":30L,\"purse_left|" + pair + "\":7L},"
                + "Calls:{\"" + new UUID(1, 2) + "\":[{Empire:\"a\",Kind:\"sue\",Day:5L,Arg:\"40|primordia:hush\",Delta:0},{Empire:\"b\",Kind:\"demand\",Day:5L,Arg:\"80\",Delta:0},"
                + "{Empire:\"c\",Kind:\"purse\",Day:5L,Arg:\"30\",Delta:0},{Empire:\"d\",Kind:\"gift\",Day:5L,Arg:\"12\",Delta:0}]},"
                + "Means:{\"primordia:lumen\":{Quirk:\"none\",Arms:2,SueSum:300,SueChance:0.2d}}}");
        CompoundTag up = Versioned.upgrade(v8, SaveFormats.REALMS);
        CompoundTag job = up.getCompound("Boards").getCompound(pair).getList("Open", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0), marks = up.getCompound("Marks");
        helper.assertTrue(job.getInt("Pay") == 1_200 && job.getInt("Need") == 3 && job.getInt("Done") == 1 && job.getInt("Standing") == 6, "The job: " + job);
        helper.assertTrue(marks.getLong("tribute_sum|" + pair) == 4_000 && marks.getLong("purse_sum|" + pair) == 1_500 && marks.getLong("tribute|" + pair) == 3
                && marks.getLong("purse|" + pair) == 11 && marks.getLong("purse_left|" + pair) == 7, "Sums and not days: " + marks);
        var args = up.getCompound("Calls").getList(new UUID(1, 2).toString(), net.minecraft.nbt.Tag.TAG_COMPOUND).stream().map(t -> ((CompoundTag) t).getString("Arg")).toList();
        helper.assertTrue(args.equals(java.util.List.of("2000|primordia:hush", "4000", "1500", "12")), "Calls: " + args);
        helper.assertTrue(up.getCompound("Means").getCompound("primordia:lumen").getInt("SueSum") == 15_000, "What it sues with");
        Versioned.stamp(up, SaveFormats.REALMS);
        helper.assertTrue(Versioned.upgrade(up.copy(), SaveFormats.REALMS).equals(up), "Once saved, nothing is raised twice");
        helper.succeed();
    }

    /** v1 -> v2: the creature-stage gatherer job is renamed hauler; other jobs and creatures without one are untouched. */
    @GameTest(template = "floor", batch = "save")
    public static void creatureGathererBecomesHauler(GameTestHelper helper) {
        var provider = helper.getLevel().registryAccess();
        java.util.function.Function<String, CompoundTag> v1 = job -> {
            CompoundTag rec = new CompoundTag();
            rec.putInt(Versioned.FIELD, 1);
            CompoundTag work = new CompoundTag();
            work.putString("job", job);
            rec.put("work", work);
            CompoundTag entity = new CompoundTag();
            entity.put(dev.primordia.neoforge.entity.CreatureRecord.KEY, rec);
            return entity;
        };
        var hauler = dev.primordia.neoforge.entity.CreatureRecord.read(v1.apply("gatherer"), provider);
        helper.assertTrue(hauler.work().map(w -> w.job().equals("hauler")).orElse(false), "gatherer -> hauler: " + hauler.work());
        var builder = dev.primordia.neoforge.entity.CreatureRecord.read(v1.apply("builder"), provider);
        helper.assertTrue(builder.work().map(w -> w.job().equals("builder")).orElse(false), "builder stays: " + builder.work());
        helper.assertTrue(dev.primordia.core.work.Job.parse("gatherer") == dev.primordia.core.work.Job.HAULER, "the old id still parses");
        helper.succeed();
    }

    /** A creature record from a newer version of the mod logs the newer-version warning and still loads what it can. */
    @GameTest(template = "floor", batch = "save")
    public static void newerCreatureRecordWarnsAndLoads(GameTestHelper helper) {
        var level = helper.getLevel();
        var fresh = Primordia.CREATURE.get().create(level);
        CompoundTag tag = new CompoundTag();
        fresh.saveWithoutId(tag);
        CompoundTag rec = tag.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY);
        rec.putInt(Versioned.FIELD, SaveFormats.CREATURE.current() + 3);
        rec.putInt("colour_variant", 4242);
        rec.putString("from_the_future", "kept out");
        java.util.List<String> warnings = new java.util.ArrayList<>();
        var logger = (org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getLogger(Versioned.class);
        var appender = new org.apache.logging.log4j.core.appender.AbstractAppender("primordia-save-test", null, null, true,
                org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
            @Override
            public void append(org.apache.logging.log4j.core.LogEvent event) {
                if (event.getLevel() == org.apache.logging.log4j.Level.WARN) warnings.add(event.getMessage().getFormattedMessage());
            }
        };
        appender.start();
        logger.addAppender(appender);
        var back = Primordia.CREATURE.get().create(level);
        try {
            back.load(tag);
        } finally {
            logger.removeAppender(appender);
            appender.stop();
        }
        helper.assertTrue(warnings.stream().anyMatch(w -> w.contains("creature") && w.contains("newer version")), "No newer-version warning: " + warnings);
        helper.assertTrue(back.colourVariant() == 4242, "The newer record still loads: colour " + back.colourVariant());
        helper.succeed();
    }

    /** A stage that ended before the game kept how stays ended, and is known as old; one that ends now is kept with who was away. */
    @GameTest(template = "floor")
    public static void howAStageEndedIsKept(GameTestHelper helper) throws Exception {
        var reg = helper.getLevel().registryAccess();
        var factory = dev.primordia.neoforge.civ.Spire.Data.FACTORY;
        CompoundTag old = SaveCorpus.read(SaveCorpus.root().resolve("0.46-hand-built-endings/world/primordia_spire.snbt"));
        var d = factory.deserializer().apply(old, reg);
        java.util.UUID town = new java.util.UUID(1, 0), member = new java.util.UUID(3, 4);
        CompoundTag now = d.save(new CompoundTag(), reg);
        helper.assertTrue(d.raised(town) && d.stone(town).isPresent() && now.getCompound("Raised").getLong(town.toString()) == 41 && now.getCompound("Endings").isEmpty() && !now.contains("Absent"),
                "Finished on the same day, with nothing made up: " + now);
        now.getCompound("Endings").putString(town.toString(), "union");
        CompoundTag away = new CompoundTag();
        net.minecraft.nbt.ListTag ids = new net.minecraft.nbt.ListTag();
        ids.add(net.minecraft.nbt.StringTag.valueOf(member.toString()));
        away.put(town.toString(), ids);
        now.put("Absent", away);
        CompoundTag given = new CompoundTag(), one = new CompoundTag(), flown = new CompoundTag();
        flown.putInt(member.toString(), 2);
        one.put("Flown", flown);
        one.put("Taken", ids.copy());
        one.putBoolean("Pad", true);
        one.putBoolean("Welcomed", true);
        given.put(town.toString(), one);
        now.put("Gifts", given);
        CompoundTag again = factory.deserializer().apply(now.copy(), reg).save(new CompoundTag(), reg);
        helper.assertTrue(again.equals(now), "Read and written the same: " + again);
        helper.succeed();
    }
}
