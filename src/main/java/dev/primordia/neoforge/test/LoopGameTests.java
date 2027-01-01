package dev.primordia.neoforge.test;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.LoopGoals;
import dev.primordia.neoforge.social.Social;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** 0.12.0 creature-stage loop: species milestones, level complexity caps and the goal tracker. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class LoopGameTests {
    private LoopGameTests() {}

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    /** A player hatched into the creature stage, where milestones count. */
    private static ServerPlayer creature(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        return p;
    }

    private static CreatureEntity wild(GameTestHelper helper, Genome g, int x) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(x, 1, 3));
        c.setGenome(g);
        c.setNoAi(true);
        return c;
    }

    /** Whether the player found a part since {@code had} was taken: finds go straight to the part list now. */
    private static boolean foundPart(ServerPlayer p, java.util.Set<String> had) {
        return !had.containsAll(Evolution.get(p).unlockedParts());
    }

    private static java.util.Set<String> parts(ServerPlayer p) {
        return java.util.Set.copyOf(Evolution.get(p).unlockedParts());
    }

    /** 0.15.7: a human gets no parts, and a stranger can't hurt another player's pack (creature PvP is off). */
    @GameTest(template = "floor", batch = "loop")
    public static void humansGetNoPartsAndPacksAreProtected(GameTestHelper helper) {
        ServerPlayer human = player(helper);
        helper.assertTrue(!dev.primordia.neoforge.progress.Progression.unlockPart(human, "primordia:mouth_spitter"), "A human unlocks no parts");
        ServerPlayer owner = creature(helper);
        CreatureEntity pet = wild(helper, Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), 3);
        pet.tame(owner);
        float before = pet.getHealth();
        pet.hurt(human.damageSources().playerAttack(human), 4);
        helper.assertTrue(pet.getHealth() == before, "A stranger can't hurt someone's pack");
        pet.invulnerableTime = 0;
        pet.hurt(owner.damageSources().playerAttack(owner), 4);
        helper.assertTrue(pet.getHealth() < before, "Its owner still can");
        helper.succeed();
    }

    /** 0.15.6: while the self-editor is open, mobs can't target or hurt you; saving ends it. */
    @GameTest(template = "floor", batch = "loop")
    public static void safeWhileEditing(GameTestHelper helper) {
        ServerPlayer p = creature(helper);
        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(3, 1, 3));
        dev.primordia.neoforge.form.EditorSafety.opened(p);
        zombie.setTarget(p);
        helper.assertTrue(zombie.getTarget() != p, "Mobs drop you while you edit");
        float before = p.getHealth();
        p.hurt(p.damageSources().mobAttack(zombie), 3);
        helper.assertTrue(p.getHealth() == before, "No damage while editing");
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().inFire(), 3);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().fall(), 3);
        helper.assertTrue(p.getHealth() == before, "Fire and falls don't hurt you while editing either");
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().fellOutOfWorld(), 1);
        helper.assertTrue(p.getHealth() < before, "The void still does");
        dev.primordia.neoforge.form.EditorSafety.closed(p);
        p.invulnerableTime = 0;
        p.hurt(p.damageSources().mobAttack(zombie), 3);
        helper.assertTrue(!dev.primordia.neoforge.form.EditorSafety.isSafe(p), "Safety ends once the edit is saved");
        helper.succeed();
    }

    /** 0.15.6: a creature can sleep in its Nest at night, like a bed. In its own batch: it changes the time of day. */
    @GameTest(template = "floor", batch = "nest_sleep")
    public static void sleepInTheNest(GameTestHelper helper) {
        var level = helper.getLevel();
        long day = level.getDayTime();
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, Primordia.NEST.get());
        ServerPlayer p = creature(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 2.5)));
        level.setDayTime(18000);
        helper.runAfterDelay(2, () -> { // the sky darkens on the next tick
            boolean slept;
            try {
                dev.primordia.neoforge.entity.NestBlock.sleep(p, helper.absolutePos(at));
                slept = p.isSleeping();
                p.stopSleeping();
            } finally {
                level.setDayTime(day); // other tests pay night DNA otherwise
            }
            helper.assertTrue(slept, "Sleeps in the Nest at night");
            helper.assertTrue(helper.absolutePos(at).above().equals(p.getRespawnPosition()), "Respawn stays at the Nest");
            helper.succeed();
        });
    }

    /** 0.15.4: every Primordia recipe has a recipe-book unlock, so the Nest shows up once you hold a stick or seeds. */
    @GameTest(template = "floor", batch = "loop")
    public static void recipesUnlockInTheRecipeBook(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        for (var recipe : server.getRecipeManager().getRecipes()) {
            var id = recipe.id();
            if (!id.getNamespace().equals(Primordia.MODID)) continue;
            var adv = server.getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "recipes/misc/" + id.getPath()));
            helper.assertTrue(adv != null, "No recipe-book unlock for " + id);
            helper.assertTrue(adv.value().rewards().recipes().contains(id), "Unlock doesn't grant " + id);
        }
        helper.succeed();
    }

    /** 0.17.2: a new player gets the journal and the Nest recipe on joining, and the goal line says what to do. */
    @GameTest(template = "floor", batch = "loop")
    public static void newPlayersAreToldToCraftANest(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        dev.primordia.neoforge.progress.Onboarding.welcome(p);
        helper.assertTrue(p.getInventory().contains(new net.minecraft.world.item.ItemStack(Primordia.JOURNAL_ITEM.get())), "Journal given on joining");
        dev.primordia.neoforge.progress.Onboarding.welcome(p);
        int books = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(Primordia.JOURNAL_ITEM.get())) books += p.getInventory().getItem(i).getCount();
        helper.assertTrue(books == 1, "Only one journal across joins: " + books);
        helper.assertTrue(p.getRecipeBook().contains(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest")), "Nest recipe known");
        var goals = LoopGoals.goals(p);
        helper.assertTrue(goals.getLast().text().startsWith("Craft a Nest"), "Craft goal: " + goals);
        p.getInventory().add(new net.minecraft.world.item.ItemStack(Primordia.NEST_ITEM.get()));
        helper.assertTrue(LoopGoals.goals(p).get(0).text().startsWith("Place your Nest"), "Place goal: " + LoopGoals.goals(p));
        var recipe = helper.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "nest"));
        helper.assertTrue(recipe.isPresent() && recipe.get().value().getIngredients().stream()
                .anyMatch(i -> i.test(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS))), "Nest takes seeds");
        helper.succeed();
    }

    /** 0.17.5: a creature gets one plain Goal Scent pouch; an old 0.17.2 compass is swapped for it; sniffs are rough. */
    @GameTest(template = "floor", batch = "loop")
    public static void goalScentIsGivenOnceAndRough(GameTestHelper helper) {
        ServerPlayer p = creature(helper);
        var old = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COMPASS);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putBoolean(dev.primordia.neoforge.progress.GoalScent.TAG, true);
        old.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        p.getInventory().add(old);
        dev.primordia.neoforge.progress.GoalScent.tick(p);
        dev.primordia.neoforge.progress.GoalScent.tick(p);
        int scents = 0, compasses = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var s = p.getInventory().getItem(i);
            if (dev.primordia.neoforge.progress.GoalScent.is(s)) scents++;
            if (s.is(net.minecraft.world.item.Items.COMPASS)) compasses++;
        }
        helper.assertTrue(scents == 1 && compasses == 0, "One pouch, the old compass swapped: " + scents + ", " + compasses);
        helper.assertTrue(!new net.minecraft.world.item.ItemStack(Primordia.GOAL_SCENT.get()).hasFoil(), "No glint");
        var GS = dev.primordia.neoforge.progress.GoalScent.class;
        helper.assertTrue(GS != null && dev.primordia.neoforge.progress.GoalScent.words(dev.primordia.neoforge.progress.GoalScent.bearing(0, 0, 10)).equals("ahead"), "+z is ahead at yaw 0");
        helper.assertTrue(dev.primordia.neoforge.progress.GoalScent.words(dev.primordia.neoforge.progress.GoalScent.bearing(0, -10, 0)).equals("to your right"), "-x is right at yaw 0");
        helper.assertTrue(dev.primordia.neoforge.progress.GoalScent.words(dev.primordia.neoforge.progress.GoalScent.bearing(0, 0, -10)).equals("behind you"), "-z is behind");
        dev.primordia.neoforge.progress.GoalScent.sniff(p);
        helper.assertTrue(p.getCooldowns().isOnCooldown(Primordia.GOAL_SCENT.get()), "A sniff needs a rest after");
        helper.succeed();
    }

    /** A body with its mouth swapped for a grazer's, so it eats only plants. */
    private static Genome herbivore(Genome g) {
        return g.withParts(g.parts().stream().map(pl -> pl.partId().contains("mouth")
                ? new dev.primordia.core.genome.PartPlacement("primordia:mouth_grazer", pl.seg(), pl.angleDeg(), pl.offset(), pl.scale(), pl.mirror(), pl.shape())
                : pl).toList());
    }

    /** 0.17.2: a herbivore sneaking with a wild plant-eating herd is taken in after 20 seconds, once a day per species. */
    @GameTest(template = "floor", batch = "loop", timeoutTicks = 200)
    public static void herbivoresGrazeWithAHerd(GameTestHelper helper) {
        LoopGoals.reset();
        ServerPlayer p = player(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(herbivore(Presets.ALL.get("starter").apply(p.getUUID()))));
        helper.assertTrue(dev.primordia.neoforge.form.Forms.diet(p) == dev.primordia.core.progress.Diet.HERBIVORE, "Player is a herbivore");
        Genome g = herbivore(Presets.ALL.get("hexapod").apply(UUID.randomUUID()));
        CreatureEntity a = wild(helper, g, 2);
        wild(helper, g, 3);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 1.5)));
        p.setShiftKeyDown(true);
        p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        helper.assertTrue(dev.primordia.neoforge.progress.HerdGrazing.blendsIn(p, a), "The herd doesn't shy from a grazing herbivore");
        for (int i = 0; i < dev.primordia.core.progress.Grazing.SECONDS / 2 - 1; i++) dev.primordia.neoforge.progress.HerdGrazing.tick(p);
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(p).species().getOrDefault(Social.species(a), null) == null
                || dev.primordia.neoforge.data.Journals.get(p).species().get(Social.species(a)).befriended() == 0, "Not yet taken in");
        dev.primordia.neoforge.progress.HerdGrazing.tick(p);
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(p).species().get(Social.species(a)).befriended() == 1, "Taken in: one befriend");
        for (int i = 0; i < dev.primordia.core.progress.Grazing.SECONDS; i++) dev.primordia.neoforge.progress.HerdGrazing.tick(p);
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(p).species().get(Social.species(a)).befriended() == 1, "Once a day per species");
        helper.succeed();
    }

    /** 0.15.2: an unhatched (human) player earns no DNA and doesn't use up a biome's discovery bonus. */
    @GameTest(template = "floor", batch = "loop")
    public static void humansEarnNoDna(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        int before = dev.primordia.neoforge.data.Evolution.get(p).dna();
        dev.primordia.neoforge.progress.Progression.giveDna(p, 50, "hunt");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).dna() == before, "A human earns no DNA");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).visitedBiomes().isEmpty(), "No biome used up");
        ServerPlayer c = creature(helper);
        int cb = dev.primordia.neoforge.data.Evolution.get(c).dna();
        dev.primordia.neoforge.progress.Progression.giveDna(c, 50, "hunt");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(c).dna() > cb, "A creature still earns DNA");
        helper.succeed();
    }

    /**
     * 0.18 exploit fix: with a full pack and no Nest room an impressed creature stays wild, and impressing it again
     * paid DNA (and bond progress) every time. Now each creature pays a player once.
     */
    @GameTest(template = "floor", batch = "loop")
    public static void sameCreatureImpressesPayOnce(GameTestHelper helper) {
        LoopGoals.reset();
        ServerPlayer p = creature(helper);
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        CreatureEntity c = wild(helper, g, 2);
        Social.impressed(p, c);
        int after = Evolution.get(p).lifetimeDna();
        helper.assertTrue(after > 0, "The first Impress pays");
        for (int i = 0; i < 5; i++) Social.impressed(p, c);
        helper.assertTrue(Evolution.get(p).lifetimeDna() == after, "Impressing the same creature again pays nothing, got "
                + (Evolution.get(p).lifetimeDna() - after));
        helper.assertTrue(dev.primordia.neoforge.data.Journals.get(p).species().get(Social.species(c)).befriended() == 1,
                "Repeat impresses don't count toward the bond");
        helper.assertTrue(c.wasImpressedBy(p.getUUID()), "The creature remembers who impressed it");
        // It remembers across a save.
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        c.addAdditionalSaveData(tag);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 3));
        copy.readAdditionalSaveData(tag);
        helper.assertTrue(copy.wasImpressedBy(p.getUUID()), "The memory is saved");
        helper.succeed();
    }

    /** Befriending a creature with a rare coat teaches its pattern, once, and from then on it can be worn. */
    @GameTest(template = "floor", batch = "loop")
    public static void befriendingTeachesACoatPattern(GameTestHelper helper) {
        LoopGoals.reset();
        ServerPlayer p = creature(helper);
        Genome own = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        java.util.function.BiFunction<Genome, String, Genome> wearing = (g, kind) -> dev.primordia.core.genome.GenomeEdits.withPaint(g,
                new dev.primordia.core.genome.Paint(g.paint().base(), g.paint().accent(), g.paint().detail(), kind));
        java.util.function.BooleanSupplier locked = () -> dev.primordia.core.part.GenomeValidator.validate(own, wearing.apply(own, "rosettes"), PartDataLoader.INSTANCE,
                new dev.primordia.core.part.GenomeValidator.PlayerContext(Evolution.get(p).unlockedParts(), 0)).stream().anyMatch(v -> v.code().equals("locked_pattern"));
        helper.assertTrue(locked.getAsBoolean(), "Rosettes can't be worn before they are learnt");
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        Social.impressed(p, wild(helper, wearing.apply(g, "stripes"), 2));
        helper.assertTrue(Evolution.get(p).unlockedParts().stream().noneMatch(dev.primordia.core.genome.CoatPatterns::isUnlock), "A pattern everybody has is nothing to learn");
        Social.impressed(p, wild(helper, wearing.apply(g, "saddle"), 4));
        helper.assertTrue(Evolution.get(p).unlockedParts().contains("pattern:saddle"), "A common one is learnt like any other");
        Social.impressed(p, wild(helper, wearing.apply(g, "rosettes"), 3));
        helper.assertTrue(Evolution.get(p).unlockedParts().contains("pattern:rosettes"), "Befriending one with rosettes teaches them");
        helper.assertFalse(locked.getAsBoolean(), "And now they can be worn");
        helper.assertFalse(dev.primordia.neoforge.progress.Progression.learnPattern(p, java.util.Optional.of(wearing.apply(g, "rosettes"))), "They are learnt once");
        helper.assertTrue(dev.primordia.neoforge.progress.Progression.learnPattern(p, java.util.Optional.of(wearing.apply(g, "calm_glow_spots"))), "A native of another planet teaches its glow spots");
        helper.succeed();
    }

    /** Befriending three of a species allies it: DNA, one of its parts, and at least Allied standing. */
    @GameTest(template = "floor", batch = "loop")
    public static void befriendingThreeAlliesASpecies(GameTestHelper helper) {
        LoopGoals.reset();
        ServerPlayer p = creature(helper);
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        // Three different creatures of the species: each creature pays its Impress once (0.18).
        CreatureEntity c = wild(helper, g, 2);
        for (int i = 0; i < CreatureGoals.ALLY_AT - 1; i++) Social.impressed(p, wild(helper, g, 3 + i));
        helper.assertTrue(LoopGoals.bond(p, c) == CreatureGoals.Bond.NONE, "Not allied before the third befriend");
        int before = Evolution.get(p).lifetimeDna();
        var had = parts(p);
        Social.impressed(p, c);
        helper.assertTrue(LoopGoals.bond(p, c) == CreatureGoals.Bond.ALLIED, "The third befriend should ally the species");
        helper.assertTrue(Evolution.get(p).lifetimeDna() - before >= CreatureGoals.BOND_DNA, "Allying pays the milestone DNA");
        helper.assertTrue(Relations.standing(p, Social.species(c)) >= 70, "An allied species sees you as Allied");
        helper.assertTrue(foundPart(p, had), "Allying gives one of the species' parts you lack");
        // Further hunting never flips an Allied species.
        for (int i = 0; i < CreatureGoals.DOMINATE_AT; i++) Social.killed(p, c, 0);
        helper.assertTrue(LoopGoals.bond(p, c) == CreatureGoals.Bond.ALLIED, "A milestone sticks");
        helper.succeed();
    }

    /** Hunting five of a species dominates it: its ordinary members fear you, its alphas don't. */
    @GameTest(template = "floor", batch = "loop")
    public static void huntingFiveDominatesASpecies(GameTestHelper helper) {
        LoopGoals.reset();
        ServerPlayer p = creature(helper);
        Genome g = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        CreatureEntity c = wild(helper, g, 2), alpha = wild(helper, g, 5);
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        for (int i = 0; i < CreatureGoals.DOMINATE_AT - 1; i++) Social.killed(p, c, 0);
        helper.assertFalse(c.dominatedBy(p), "Not dominated before the fifth hunt");
        var had = parts(p);
        Social.killed(p, c, 0);
        helper.assertTrue(LoopGoals.bond(p, c) == CreatureGoals.Bond.DOMINATED, "The fifth hunt should dominate the species");
        helper.assertTrue(c.dominatedBy(p), "Ordinary members fear you");
        helper.assertFalse(alpha.dominatedBy(p), "Alphas stand their ground");
        helper.assertTrue(foundPart(p, had), "Dominating gives one of the species' parts you lack");
        helper.succeed();
    }

    /** Your level caps how complex an edit may make a body, but a body already over it can still be edited. */
    @GameTest(template = "floor", batch = "loop")
    public static void levelCapsComplexity(GameTestHelper helper) {
        var all = PartDataLoader.INSTANCE.all().keySet();
        Genome starter = Presets.ALL.get("starter").apply(UUID.randomUUID());
        int starterC = StatCalculator.profile(starter, PartDataLoader.INSTANCE).complexity();
        helper.assertTrue(starterC <= CreatureGoals.complexityCap(1), "The starter fits the level 1 cap (" + starterC + ")");
        Genome big = Presets.ALL.get("hexapod").apply(UUID.randomUUID());
        int c = StatCalculator.profile(big, PartDataLoader.INSTANCE).complexity();
        var tight = new GenomeValidator.PlayerContext(all, 100_000, c - 1);
        helper.assertTrue(GenomeValidator.validate(null, big, PartDataLoader.INSTANCE, tight).stream()
                .anyMatch(v -> v.code().equals("over_level_cap")), "A new body over your cap is refused");
        Genome repainted = new Genome(big.format(), big.id(), "Renamed", big.author(), big.segments(), big.spineLength(),
                big.parts(), big.paint(), big.generation(), big.dnaSpent(), big.build());
        helper.assertTrue(GenomeValidator.validate(big, repainted, PartDataLoader.INSTANCE, tight).isEmpty(),
                "Editing a body already over the cap without adding complexity is fine");
        helper.succeed();
    }

    /** Before hatching the tracker leads, step by step, to the Nest; once you are a creature it shows a level goal. */
    @GameTest(template = "floor", batch = "loop")
    public static void trackerFollowsTheStage(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        var before = LoopGoals.goals(p);
        helper.assertTrue(!before.isEmpty() && before.get(before.size() - 1).text().startsWith("Craft a Nest"), "The goals before hatching end in the Nest: " + before);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        var goals = LoopGoals.goals(p);
        helper.assertTrue(!goals.isEmpty() && goals.size() <= CreatureGoals.SHOWN, "A hatched creature has goals: " + goals);
        helper.assertTrue(goals.stream().anyMatch(g -> g.text().startsWith("Reach level 2")), "A new creature aims for level 2: " + goals);
        helper.succeed();
    }

    /** "Evolve at Nest: N ready" counts parts found since you last evolved, so saving at the Nest clears it. */
    @GameTest(template = "floor", batch = "loop")
    public static void evolveHintClearsAfterEvolving(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, Primordia.NEST.get());
        ServerPlayer p = creature(helper);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 2.5)));
        var d = dev.primordia.neoforge.data.Evolution.get(p).unlock("primordia:tail_blade").unlock("primordia:body_plates");
        dev.primordia.neoforge.data.Evolution.set(p, d.withDna(d.dna() + 500));
        helper.assertTrue(LoopGoals.goals(p).stream().anyMatch(g -> g.text().startsWith("Evolve at Nest")), "New parts: " + LoopGoals.goals(p));
        Genome body = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
        var r = dev.primordia.neoforge.network.SaveGenomePayload.applySelfEdit(p, body);
        helper.assertTrue(r.ok(), "Saved at the Nest: " + r.message());
        helper.assertFalse(LoopGoals.goals(p).stream().anyMatch(g -> g.text().startsWith("Evolve at Nest")), "Cleared after evolving: " + LoopGoals.goals(p));
        var d2 = dev.primordia.neoforge.data.Evolution.get(p).unlock("primordia:snout_barb");
        dev.primordia.neoforge.data.Evolution.set(p, d2);
        helper.assertTrue(LoopGoals.goals(p).stream().anyMatch(g -> g.text().equals("Evolve at Nest: 1 ready")), "A newly found part: " + LoopGoals.goals(p));
        helper.succeed();
    }

    /** Doing today's instincts pays DNA each, and all three give a Genetic Sample. */
    @GameTest(template = "floor", batch = "loop")
    public static void instinctsPayAndCompleteTheDay(GameTestHelper helper) {
        ServerPlayer p = creature(helper);
        dev.primordia.neoforge.progress.DailyInstincts.clear(p);
        var today = dev.primordia.neoforge.progress.DailyInstincts.today(p);
        helper.assertTrue(today.size() == dev.primordia.core.progress.Instincts.PER_DAY, "Three instincts today: " + today);
        int before = Evolution.get(p).lifetimeDna();
        var first = today.get(0).kind();
        for (int i = 0; i < first.target; i++) dev.primordia.neoforge.progress.DailyInstincts.record(p, first);
        helper.assertTrue(dev.primordia.neoforge.progress.DailyInstincts.today(p).get(0).done(), "The first instinct is done");
        helper.assertTrue(Evolution.get(p).lifetimeDna() - before >= dev.primordia.core.progress.Instincts.INSTINCT_DNA, "An instinct pays DNA");
        var had = parts(p);
        helper.assertFalse(foundPart(p, had), "No sample before all three");
        for (var t : today.subList(1, today.size()))
            for (int i = 0; i < t.kind().target; i++) dev.primordia.neoforge.progress.DailyInstincts.record(p, t.kind());
        helper.assertTrue(foundPart(p, had), "All three give a part, straight into the part list");
        int after = Evolution.get(p).lifetimeDna();
        dev.primordia.neoforge.progress.DailyInstincts.record(p, first);
        helper.assertTrue(Evolution.get(p).lifetimeDna() == after, "A done instinct pays once");
        helper.succeed();
    }

    /** Players who haven't hatched have no instincts. */
    @GameTest(template = "floor", batch = "loop")
    public static void noInstinctsBeforeHatching(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        helper.assertTrue(dev.primordia.neoforge.progress.DailyInstincts.lines(p).isEmpty(), "No instincts for a human");
        helper.succeed();
    }
}
