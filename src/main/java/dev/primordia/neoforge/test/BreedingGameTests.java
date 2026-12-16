package dev.primordia.neoforge.test;

import dev.primordia.core.breeding.BreedingRules;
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
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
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
        ServerPlayer keeper = helper.makeMockServerPlayerInLevel();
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
}
