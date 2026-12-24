package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.vanilla.PackRations;
import dev.primordia.neoforge.vanilla.Paleontology;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The fossil villager and pack rations (vanilla bridges audit, ideas 7 and 8). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class VillageBridgeGameTests {

    /** A ration heals your own hurt pet and nothing else: not a well pet, not someone else's, not a wild one. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void rationsHealOnlyYourHurtPets(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        CreatureEntity pet = VanillaLifeGameTests.grazer(helper, 7201, new BlockPos(2, 2, 2));
        CreatureEntity wild = VanillaLifeGameTests.grazer(helper, 7202, new BlockPos(5, 2, 5));
        pet.setNoAi(true);
        wild.setNoAi(true);
        pet.tame(p);
        ItemStack rations = new ItemStack(PackRations.RATION.get(), 3);
        p.setItemInHand(InteractionHand.MAIN_HAND, rations);
        helper.assertFalse(PackRations.mayFeed(p, pet), "A pet at full health takes no ration");
        pet.setHealth(pet.getMaxHealth() / 2);
        wild.setHealth(wild.getMaxHealth() / 2);
        helper.assertFalse(PackRations.mayFeed(p, wild), "A wild creature takes no ration");
        float before = pet.getHealth();
        rations.getItem().interactLivingEntity(rations, p, pet, InteractionHand.MAIN_HAND);
        helper.assertTrue(pet.getHealth() == Math.min(pet.getMaxHealth(), before + PackRations.HEAL), "The ration heals by its amount");
        helper.assertTrue(rations.getCount() == 2, "One ration is eaten");
        helper.assertTrue(p.getCooldowns().isOnCooldown(PackRations.RATION.get()), "Rations have a short cooldown");
        helper.succeed();
    }

    /** The bench is the paleontologist's work site, and every trade is vanilla goods or ours: no DNA, no samples. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void paleontologistWorksTheBench(GameTestHelper helper) {
        var poi = PoiTypes.forState(Paleontology.FOSSIL_BENCH.get().defaultBlockState());
        helper.assertTrue(poi.isPresent() && poi.get().is(Paleontology.BENCH_POI.getKey()), "The fossil bench is a work site");
        var v = helper.spawn(EntityType.VILLAGER, new BlockPos(3, 2, 3));
        v.setNoAi(true);
        v.setVillagerData(v.getVillagerData().setType(VillagerType.PLAINS).setProfession(Paleontology.PALEONTOLOGIST.get()).setLevel(1));
        var offers = v.getOffers();
        helper.assertFalse(offers.isEmpty(), "A paleontologist has trades");
        for (var o : offers) {
            String id = BuiltInRegistries.ITEM.getKey(o.getResult().getItem()).getPath();
            helper.assertFalse(id.contains("dna") || id.contains("sample"), "No trade sells DNA or samples: " + id);
        }
        helper.succeed();
    }

    /** A fresh player can't read a Lair Rumour yet: it keeps the fossil's own stage gate. */
    @GameTest(template = "floor", batch = "vanilla_bridges")
    public static void lairRumourWaitsForItsStage(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        helper.assertFalse(Paleontology.LairRumourItem.mayRead(p), "Too early for the lair map");
        helper.succeed();
    }
}
