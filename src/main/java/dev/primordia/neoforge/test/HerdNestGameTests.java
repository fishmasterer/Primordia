package dev.primordia.neoforge.test;

import dev.primordia.core.progress.CreatureGoals;
import dev.primordia.core.wild.HerdNestRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.wild.HerdNestBlockEntity;
import dev.primordia.neoforge.wild.HerdNests;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/** In-game checks for wild herd nests. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HerdNestGameTests {
    private HerdNestGameTests() {}

    private static final BlockPos NEST = new BlockPos(3, 1, 3);

    private static HerdNestBlockEntity nest(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        helper.setBlock(NEST, HerdNests.HERD_NEST.get());
        HerdNestBlockEntity nest = (HerdNestBlockEntity) helper.getBlockEntity(NEST);
        nest.resolve(helper.getLevel());
        return nest;
    }

    /** A hatched player standing two blocks from the nest, who has met its species. */
    private static ServerPlayer creature(GameTestHelper helper, HerdNestBlockEntity nest) {
        HerdNests.reset();
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        dev.primordia.neoforge.form.Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 5.5)));
        Journals.met(p, nest.species(), nest.speciesName());
        return p;
    }

    private static void bond(ServerPlayer p, HerdNestBlockEntity nest, CreatureGoals.Bond bond) {
        Journals.update(p, j -> j.withBond(nest.species(), bond));
    }

    /** The nest knows its species, raises members of it, and they stay home until befriended. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void nestRaisesAHerdThatStaysHome(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        helper.assertFalse(nest.species().isEmpty(), "The nest works out its species");
        CreatureEntity c = nest.raise(helper.getLevel());
        helper.assertTrue(c != null, "The nest raises a member");
        helper.assertTrue(dev.primordia.neoforge.social.Social.species(c).equals(nest.species()), "The member is of the nest's species");
        helper.assertTrue(nest.getBlockPos().equals(c.homeNest()) && c.hasRestriction()
                && c.getRestrictRadius() == HerdNestRules.HOME_RADIUS, "The member stays near its nest");
        helper.assertTrue(HerdNests.members(helper.getLevel(), nest.getBlockPos()).size() == 1, "One member counted");
        // Saves and loads its home.
        var tag = new net.minecraft.nbt.CompoundTag();
        c.addAdditionalSaveData(tag);
        CreatureEntity copy = Primordia.CREATURE.get().create(helper.getLevel());
        copy.readAdditionalSaveData(tag);
        helper.assertTrue(nest.getBlockPos().equals(copy.homeNest()), "The home nest is saved");
        // Befriending frees it.
        c.tame(helper.makeMockServerPlayerInLevel());
        helper.assertTrue(c.homeNest() == null && !c.hasRestriction(), "A befriended member leaves its nest behind");
        helper.succeed();
    }

    /** A nest is found with its herd already there: its first active tick raises it (0.16.0 playtest: empty nests). */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void aNewNestHasItsHerd(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        creature(helper, nest);
        helper.assertTrue(HerdNests.members(helper.getLevel(), nest.getBlockPos()).isEmpty(), "Empty before anyone comes near");
        nest.tickForTest(helper.getLevel());
        int herd = HerdNests.members(helper.getLevel(), nest.getBlockPos()).size();
        helper.assertTrue(herd + nest.eggs() == HerdNestRules.HERD_SIZE, "The herd is there at once: " + herd + " + " + nest.eggs() + " eggs");
        nest.tickForTest(helper.getLevel());
        helper.assertTrue(HerdNests.members(helper.getLevel(), nest.getBlockPos()).size() == herd, "Raised only once");
        helper.succeed();
    }

    /** Near an Allied herd's nest you heal, but not while something is attacking you. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void alliedNestHeals(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        ServerPlayer p = creature(helper, nest);
        helper.assertFalse(HerdNests.rest(p, nest, helper.getLevel()), "A stranger doesn't heal here");
        bond(p, nest, CreatureGoals.Bond.ALLIED);
        helper.assertTrue(HerdNests.rest(p, nest, helper.getLevel()) && p.hasEffect(MobEffects.REGENERATION), "An ally heals near the nest");
        p.removeEffect(MobEffects.REGENERATION);
        p.setLastHurtByMob(nest.raise(helper.getLevel()));
        helper.assertFalse(HerdNests.rest(p, nest, helper.getLevel()), "No healing while under attack");
        helper.succeed();
    }

    /** A Dominated herd's nest heals you too, and raises no more members while you're the one near it. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void dominatedNestEmptiesAndHeals(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        ServerPlayer p = creature(helper, nest);
        bond(p, nest, CreatureGoals.Bond.DOMINATED);
        helper.assertTrue(HerdNests.rest(p, nest, helper.getLevel()), "An emptied nest heals");
        helper.assertFalse(HerdNestRules.shouldLay(0, 0, Long.MIN_VALUE / 2, 0, true), "An emptied nest lays no more");
        helper.succeed();
    }

    /** A herd whose species distrusts you attacks you in its territory, plant-eaters included; neutral ones only watch. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void distrustfulHerdDefendsItsNest(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        ServerPlayer p = creature(helper, nest);
        CreatureEntity c = nest.raise(helper.getLevel());
        helper.assertFalse(c.defendsHomeAgainst(p), "A neutral herd only watches");
        Relations.changeStanding(p, nest.species(), -60);
        helper.assertTrue(c.defendsHomeAgainst(p), "A hostile herd defends its nest: standing " + Relations.standing(p, nest.species())
                + " welcome " + HerdNests.welcome(p, nest.species()) + " dist " + p.distanceToSqr(nest.getBlockPos().getCenter()) + " home " + c.homeNest());
        p.moveTo(helper.absoluteVec(new Vec3(3.5, 1, 3.5)).add(30, 0, 0));
        helper.assertFalse(c.defendsHomeAgainst(p), "Outside the territory it leaves you be");
        helper.succeed();
    }

    /** Breaking a herd's nest costs standing with its species. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void wreckingANestAngersTheHerd(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        ServerPlayer p = creature(helper, nest);
        int before = Relations.standing(p, nest.species());
        HerdNests.HERD_NEST.get().playerWillDestroy(helper.getLevel(), nest.getBlockPos(), nest.getBlockState(), p);
        helper.assertTrue(Relations.standing(p, nest.species()) == before + HerdNestRules.WRECK_PENALTY,
                "Standing drops: " + before + " -> " + Relations.standing(p, nest.species()) + " species " + nest.species() + " creative " + p.isCreative());
        helper.succeed();
    }

    /** Eggs show in the nest's model, hatch into members on time, and survive a save. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void eggsHatchIntoTheHerd(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        nest.settleForTest(); // its first herd has come and gone
        long now = dev.primordia.neoforge.clock.WorldClock.now(helper.getLevel().getServer());
        nest.lay(now - dev.primordia.core.wild.HerdNestRules.HATCH_TICKS);
        nest.lay(now);
        helper.assertTrue(nest.eggs() == 2 && helper.getBlockState(NEST).getValue(dev.primordia.neoforge.wild.HerdNestBlock.EGGS) == 2,
                "Two eggs, and the model shows two");
        var tag = nest.saveWithoutMetadata(helper.getLevel().registryAccess());
        ServerPlayer p = creature(helper, nest); // a player nearby wakes the nest
        nest.tickForTest(helper.getLevel());
        helper.assertTrue(nest.eggs() == 1, "The old egg hatched: " + nest.eggs());
        helper.assertTrue(HerdNests.members(helper.getLevel(), nest.getBlockPos()).size() == 1, "Into a herd member");
        nest.loadWithComponents(tag, helper.getLevel().registryAccess());
        helper.assertTrue(nest.eggs() == 2, "Eggs are saved");
        helper.succeed();
    }

    /** A meat-eating player can eat an egg, which costs standing and sets the herd on them; a plant-eater can't. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void meatEatersEatEggs(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        nest.lay(0);
        ServerPlayer p = creature(helper, nest);
        boolean meat = HerdNestRules.eatsEggs(dev.primordia.neoforge.form.Forms.diet(p));
        CreatureEntity guard = nest.raise(helper.getLevel());
        int before = Relations.standing(p, nest.species());
        p.getFoodData().setFoodLevel(10);
        boolean ate = HerdNests.eatEgg(p, nest, helper.getLevel());
        if (!meat) {
            helper.assertFalse(ate || nest.eggs() != 1, "A plant-eater leaves the egg");
            dev.primordia.neoforge.form.Forms.set(p, Optional.of(Presets.ALL.get("biped").apply(p.getUUID())));
            meat = HerdNestRules.eatsEggs(dev.primordia.neoforge.form.Forms.diet(p));
            if (!meat) { helper.succeed(); return; } // no meat-eating preset to try with
            ate = HerdNests.eatEgg(p, nest, helper.getLevel());
        }
        helper.assertTrue(ate && nest.eggs() == 0, "The meat-eater ate the egg");
        helper.assertTrue(p.getFoodData().getFoodLevel() > 10, "It fed them");
        helper.assertTrue(Relations.standing(p, nest.species()) == before + HerdNestRules.EGG_PENALTY, "The species remembers");
        helper.assertTrue(guard.getTarget() == p, "The herd turns on the egg thief");
        helper.succeed();
    }

    /** A wild meat-eater of another species raids the nest; the herd goes after it. */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void wildMeatEatersRaidNests(GameTestHelper helper) {
        HerdNestBlockEntity nest = nest(helper);
        nest.lay(0);
        CreatureEntity guard = nest.raise(helper.getLevel());
        CreatureEntity raider = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 1, 1));
        raider.setGenome(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        raider.setNoAi(true);
        nest.raidedBy(helper.getLevel(), raider, HerdNests.members(helper.getLevel(), nest.getBlockPos()));
        helper.assertTrue(nest.eggs() == 0, "The raider took the egg");
        helper.assertTrue(guard.getTarget() == raider, "The herd chases the raider");
        helper.succeed();
    }

    /** World generation places a herd nest on open ground (the datapack feature loads and runs). */
    @GameTest(template = "floor", batch = "herd_nest")
    public static void worldGenerationPlacesANest(GameTestHelper helper) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
        var level = helper.getLevel();
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .get(ResourceKey.create(Registries.CONFIGURED_FEATURE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "herd_nest")));
        helper.assertTrue(feature != null, "The herd nest feature is registered");
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        boolean placed = feature.place(level, level.getChunkSource().getGenerator(), level.getRandom(), at);
        int h = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        helper.assertTrue(placed, "The feature places on flat grass: at " + at + " height " + h + " below " + level.getBlockState(new BlockPos(at.getX(), h - 1, at.getZ())));
        boolean found = false;
        for (int y = 0; y < 4; y++) found |= helper.getBlockState(new BlockPos(3, y, 3)).is(HerdNests.HERD_NEST.get());
        helper.assertTrue(found, "A herd nest stands in the middle");
        helper.succeed();
    }
}
