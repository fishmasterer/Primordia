package dev.primordia.neoforge.test;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.journal.Journal;
import dev.primordia.core.progress.DnaRewards;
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
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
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
     * The Cheer bank keys its root tag by town id, so a stamped file has one key that isn't a town. Loading it must
     * skip the version, or every world with cheer banked would fail to load once the file was stamped.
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
}
