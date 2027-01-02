package dev.primordia.neoforge.test;

import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.breeding.LandGift;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.breeding.Breeding;
import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.breeding.EggData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class BreedingGameTests {
    private BreedingGameTests() {}

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer owner, Genome g, int x) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(x, 1, 2));
        c.setGenome(g);
        c.tame(owner);
        return c;
    }

    /** Two courted companions of one species lay an egg of their species; different species can't mate. */
    @GameTest(template = "floor", batch = "breeding")
    public static void companionsLayEggs(GameTestHelper helper) {
        ServerPlayer owner = TestPlayers.mock(helper);
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        CreatureEntity a = companion(helper, owner, g, 1), b = companion(helper, owner, g, 3);
        CreatureEntity other = companion(helper, owner, Presets.ALL.get("hexapod").apply(UUID.randomUUID()), 4);
        a.setInLove(owner);
        b.setInLove(owner);
        other.setInLove(owner);
        helper.assertTrue(a.canMate(b), "Same species, both courted: should be able to mate");
        helper.assertFalse(a.canMate(other), "Different species must not mate");
        var eggs = Breeding.layEggs(helper.getLevel(), a, b);
        helper.assertTrue(!eggs.isEmpty() && eggs.size() <= 3, "Expected 1-3 eggs, got " + eggs.size());
        EggData d = eggs.get(0).get(Primordia.EGG_DATA.get());
        helper.assertTrue(d != null && d.genome().id().equals(g.id()), "The egg should hold the same species");
        helper.assertTrue(a.getAge() == BreedingRules.PARENT_COOLDOWN_TICKS && !a.isInLove(), "Parents rest after laying");
        helper.assertFalse(a.canMate(b), "Resting parents can't mate again");
        helper.assertTrue(!helper.getLevel().getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(3),
                e -> e.getItem().has(Primordia.EGG_DATA.get())).isEmpty(), "The egg should be dropped by the parents");
        helper.succeed();
    }

    /** A placed egg incubates, hatches a small, fragile hatchling bonded to its keeper, and survives saving. */
    @GameTest(template = "floor", batch = "breeding")
    public static void eggHatchesAndGrows(GameTestHelper helper) {
        ServerPlayer keeper = TestPlayers.mock(helper);
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        BlockPos rel = new BlockPos(2, 1, 2);
        helper.setBlock(rel, Primordia.CREATURE_EGG.get());
        BlockPos pos = helper.absolutePos(rel);
        var egg = (EggBlockEntity) helper.getLevel().getBlockEntity(pos);
        helper.assertTrue(egg != null, "Egg block entity missing");
        egg.start(new EggData(g, "A and B", java.util.List.of()), keeper);

        var tag = egg.saveWithoutMetadata(helper.getLevel().registryAccess());
        var copy = new EggBlockEntity(pos, egg.getBlockState());
        copy.loadWithComponents(tag, helper.getLevel().registryAccess());
        helper.assertTrue(copy.data() != null && copy.data().genome().equals(g), "Egg didn't survive saving");

        egg.advance(BreedingRules.INCUBATION_TICKS);
        CreatureEntity baby = egg.hatch(helper.getLevel(), pos);
        helper.assertTrue(baby != null && baby.isAlive(), "Nothing hatched");
        helper.assertBlockNotPresent(Primordia.CREATURE_EGG.get(), rel);
        helper.assertTrue(baby.isBaby(), "Hatchling should be young");
        helper.assertTrue(baby.isOwnedBy(keeper), "Hatchling should be bonded to its keeper");
        helper.assertTrue(baby.getAgeScale() < 0.5f, "Hatchling should be small, was " + baby.getAgeScale());

        CreatureEntity adult = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        adult.setGenome(g);
        adult.tame(keeper);
        helper.assertTrue(baby.getMaxHealth() < adult.getMaxHealth() * 0.6f, "Hatchling should have about half health");
        helper.assertTrue(baby.getBbWidth() < adult.getBbWidth(), "Hatchling hitbox should be smaller");

        baby.setAge(-1);
        helper.runAfterDelay(25, () -> {
            helper.assertFalse(baby.isBaby(), "Should have grown up");
            helper.assertTrue(Math.abs(baby.getMaxHealth() - adult.getMaxHealth()) < 0.01f, "Grown health should match an adult");
            helper.assertTrue(baby.getAgeScale() > 0.99f, "Grown size should be full");
            helper.succeed();
        });
    }

    private static EggBlockEntity setDown(GameTestHelper helper, BlockPos rel, Genome g, ServerPlayer keeper) {
        helper.setBlock(rel, Primordia.CREATURE_EGG.get());
        var egg = (EggBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(rel));
        egg.start(new EggData(g, "", java.util.List.of()), keeper);
        return egg;
    }

    private static boolean wears(Genome g, LandGift gift) {
        return g.parts().stream().anyMatch(p -> p.partId().equals(gift.part));
    }

    private static ServerPlayer finder(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var d = dev.primordia.neoforge.data.Evolution.get(p);
        for (LandGift g : LandGift.values()) d = d.unlock(g.part);
        dev.primordia.neoforge.data.Evolution.set(p, d);
        return p;
    }

    /** An egg in snow hatches with fur, which its own young don't have; one whose keeper hasn't found fur, or from before this, hatches as it was laid. */
    @GameTest(template = "floor", batch = "breeding")
    public static void snowGivesAnEggFur(GameTestHelper helper) {
        var level = helper.getLevel();
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        BlockPos rel = new BlockPos(2, 1, 2), pos = helper.absolutePos(rel);
        for (int i = 0; i < 4; i++) helper.setBlock(new BlockPos(1 + i % 2 * 2, 1, 1 + i / 2 * 2), Blocks.SNOW_BLOCK);
        ServerPlayer finder = finder(helper);
        var egg = setDown(helper, rel, g, finder);
        egg.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), egg);
        helper.assertTrue(egg.settled() && egg.gift().orElse(null) == LandGift.FUR, "Snow round it should settle on fur, was " + egg.gift());

        var tag = egg.saveWithoutMetadata(level.registryAccess());
        var copy = new EggBlockEntity(pos, egg.getBlockState());
        copy.loadWithComponents(tag, level.registryAccess());
        helper.assertTrue(copy.settled() && copy.gift().orElse(null) == LandGift.FUR, "What it took should survive saving");
        tag.remove("Land");
        copy.loadWithComponents(tag, level.registryAccess());
        helper.assertTrue(copy.settled() && copy.gift().isEmpty(), "An egg from before this takes nothing");

        CreatureEntity furry = egg.hatch(level, pos);
        helper.assertTrue(wears(furry.genome().orElseThrow(), LandGift.FUR), "The hatchling should have fur");
        helper.assertTrue(dev.primordia.neoforge.entity.BondGrowth.born(furry).orElseThrow().equals(g), "Its own young should be born without it");

        var other = setDown(helper, rel, g, TestPlayers.mock(helper));
        other.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), other);
        helper.assertTrue(other.hatch(level, pos).genome().orElseThrow().equals(g), "Without the part found, it hatches as it was laid");
        helper.succeed();
    }

    /** Lightning beside an egg in its first third gives it a spark gland; later it changes nothing. */
    @GameTest(template = "floor", batch = "breeding")
    public static void lightningGivesAnEggASpark(GameTestHelper helper) {
        var level = helper.getLevel();
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        ServerPlayer finder = finder(helper);
        BlockPos rel = new BlockPos(2, 1, 2), pos = helper.absolutePos(rel);
        var egg = setDown(helper, rel, g, finder);
        var bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
        bolt.moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5);
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
        helper.assertTrue(egg.gift().orElse(null) == LandGift.SPARK, "The strike should settle it");
        helper.assertTrue(wears(egg.hatch(level, pos).genome().orElseThrow(), LandGift.SPARK), "The hatchling should have a spark gland");
        var late = setDown(helper, rel, g, finder);
        late.advance(BreedingRules.INCUBATION_TICKS / 2);
        dev.primordia.neoforge.breeding.LandGifts.struck(level, pos);
        helper.assertTrue(late.gift().isEmpty(), "After its first third lightning changes nothing");
        late.hatch(level, pos);
        helper.succeed();
    }

    /** Water poured beside an egg flows round it, and gives it gills. */
    @GameTest(template = "floor", batch = "breeding")
    public static void waterFlowsRoundAnEgg(GameTestHelper helper) {
        var level = helper.getLevel();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        BlockPos rel = new BlockPos(2, 2, 2), pos = helper.absolutePos(rel);
        var egg = setDown(helper, rel, Presets.ALL.get("starter").apply(UUID.randomUUID()), finder(helper));
        helper.setBlock(new BlockPos(1, 2, 2), Blocks.WATER);
        helper.runAfterDelay(40, () -> {
            helper.assertBlockPresent(Primordia.CREATURE_EGG.get(), rel);
            helper.assertTrue(LandGift.of(dev.primordia.neoforge.breeding.LandGifts.spot(level, pos)).orElse(null) == LandGift.GILLS, "Water round it should give gills");
            helper.assertTrue(!egg.settled(), "Not before its first third is over");
            helper.setBlock(new BlockPos(1, 2, 2), Blocks.AIR);
            helper.succeed();
        });
    }

    /** A fire in its second third makes a hatchling slimmer, and it keeps the part it took before; its young are as they were laid. */
    @GameTest(template = "floor", batch = "breeding")
    public static void fireSlimsAnEggAfterSnow(GameTestHelper helper) {
        var level = helper.getLevel();
        Genome g = dev.primordia.core.genome.GenomeEdits.reshape(Presets.ALL.get("starter").apply(UUID.randomUUID()), 1.2, 0.35);
        BlockPos rel = new BlockPos(2, 1, 2), pos = helper.absolutePos(rel);
        for (int i = 0; i < 4; i++) helper.setBlock(new BlockPos(1 + i % 2 * 2, 1, 1 + i / 2 * 2), Blocks.SNOW_BLOCK);
        var egg = setDown(helper, rel, g, finder(helper));
        egg.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), egg);
        helper.assertTrue(egg.build().isEmpty(), "Its build is not settled in its first third");
        for (int i = 0; i < 4; i++) helper.setBlock(new BlockPos(1 + i % 2 * 2, 1, 1 + i / 2 * 2), Blocks.AIR);
        helper.setBlock(new BlockPos(1, 1, 2), Blocks.CAMPFIRE);

        var copy = new EggBlockEntity(pos, egg.getBlockState());
        copy.loadWithComponents(egg.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        copy.setLevel(level);
        copy.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), copy);
        helper.assertTrue(copy.build().orElse(null) == dev.primordia.core.breeding.EggBuild.SLIMMER, "The fire should settle its build, was " + copy.build());
        CreatureEntity c = copy.hatch(level, pos);
        Genome body = c.genome().orElseThrow();
        helper.assertTrue(wears(body, LandGift.FUR), "It keeps the fur from its first third");
        helper.assertTrue(body.maxRadius() <= dev.primordia.core.part.BodyTraits.SLENDER_RADIUS, "It should be slender, was " + body.maxRadius());
        Genome young = dev.primordia.neoforge.entity.BondGrowth.born(c).orElseThrow();
        helper.assertTrue(!wears(young, LandGift.FUR) && Math.abs(young.maxRadius() - g.maxRadius()) < 1e-6, "Its young take after its parents, was " + young.maxRadius());
        helper.setBlock(new BlockPos(1, 1, 2), Blocks.AIR);
        helper.succeed();
    }

    /** Bells rung near an egg in its last third call a Guard; not before that, not twice at once, and not through wool. */
    @GameTest(template = "floor", batch = "breeding_calling", timeoutTicks = 700)
    public static void aBellCallsAGuard(GameTestHelper helper) {
        var level = helper.getLevel();
        // Towns that earlier batches left standing go on laying their walls, and one laid through here takes the bell down.
        // This batch runs alone, so nobody is using them.
        var server = level.getServer();
        for (var t : java.util.List.copyOf(dev.primordia.neoforge.civ.TownSavedData.get(server).all())) {
            var tribe = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(t.id());
            if (tribe.isPresent()) TownGameTests.forget(server, tribe.get());
            else dev.primordia.neoforge.civ.TownSavedData.get(server).remove(t.id());
        }
        BlockPos rel = new BlockPos(1, 2, 2), pos = helper.absolutePos(rel), bellRel = new BlockPos(5, 2, 2), bell = helper.absolutePos(bellRel);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        helper.setBlock(bellRel, Blocks.BELL);
        var egg = setDown(helper, rel, Presets.ALL.get("starter").apply(UUID.randomUUID()), finder(helper));
        Runnable ring = () -> ((net.minecraft.world.level.block.BellBlock) Blocks.BELL).attemptToRing(level, bell, net.minecraft.core.Direction.NORTH);
        ring.run();
        helper.assertTrue(egg.hears("guard") == 0, "It hears nothing before its last third");
        egg.advance(BreedingRules.INCUBATION_TICKS / 3 * 2);
        helper.runAfterDelay(3, () -> {
            for (int y = 1; y < 5; y++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(3, y, z), Blocks.WHITE_WOOL);
            ring.run();
            helper.assertTrue(egg.hears("guard") == 0, "Wool keeps the bell out");
            for (int y = 2; y < 5; y++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(3, y, z), Blocks.AIR);
            ring.run();
            ring.run();
            helper.assertTrue(egg.hears("guard") == 1, "Twice at once counts once, was " + egg.hears("guard"));
            var copy = new EggBlockEntity(pos, egg.getBlockState());
            copy.loadWithComponents(egg.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            helper.assertTrue(copy.hears("guard") == 1, "What it heard should survive saving");
        });
        for (int i = 1; i < 10; i++) helper.runAfterDelay(3 + i * 41L, () -> ring.run()); // each its own: the game keeps one time for one Runnable
        helper.runAfterDelay(3 + 9 * 41 + 2, () -> {
            helper.assertTrue(egg.calling().orElse("").equals("guard"), "Ten rings call a Guard, heard " + egg.hears("guard"));
            CreatureEntity c = egg.hatch(level, pos);
            helper.assertTrue(c.work.days().equals(java.util.Map.of("guard", 5)), "It has five days behind it: " + c.work.days());
            helper.succeed();
        });
    }

    /** A part taken as an egg by a parent and then by its young breeds true; a comparator reads an egg's third. */
    @GameTest(template = "floor", batch = "breeding")
    public static void aPartTakenTwiceBreedsTrue(GameTestHelper helper) {
        var level = helper.getLevel();
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        ServerPlayer finder = finder(helper);
        BlockPos rel = new BlockPos(2, 1, 2), pos = helper.absolutePos(rel);
        for (int i = 0; i < 4; i++) helper.setBlock(new BlockPos(1 + i % 2 * 2, 1, 1 + i / 2 * 2), Blocks.SNOW_BLOCK);
        var egg = setDown(helper, rel, g, finder);
        helper.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 5, "A comparator reads 5 in its first third");
        egg.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), egg);
        helper.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 10, "And 10 in its second");
        CreatureEntity parent = egg.hatch(level, pos);
        CreatureEntity mate = companion(helper, finder, g, 4);
        EggData laid = Breeding.layEggs(level, parent, mate).get(0).get(Primordia.EGG_DATA.get());
        helper.assertTrue(laid.lines().equals(java.util.List.of("fur")) && !wears(laid.genome(), LandGift.FUR), "The egg knows its parent took fur, and has none itself: " + laid.lines());

        helper.setBlock(rel, Primordia.CREATURE_EGG.get());
        var second = (EggBlockEntity) level.getBlockEntity(pos);
        second.start(laid, finder);
        second.advance(BreedingRules.INCUBATION_TICKS / 3);
        EggBlockEntity.serverTick(level, pos, level.getBlockState(pos), second);
        CreatureEntity child = second.hatch(level, pos);
        helper.assertTrue(wears(dev.primordia.neoforge.entity.BondGrowth.born(child).orElseThrow(), LandGift.FUR), "Taken twice in a row, its young can be born with fur");
        helper.assertTrue(Breeding.layEggs(level, child, mate).get(0).get(Primordia.EGG_DATA.get()).lines().isEmpty(), "And the next egg can start on something new");
        helper.succeed();
    }
}
