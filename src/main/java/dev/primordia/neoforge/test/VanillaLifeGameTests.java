package dev.primordia.neoforge.test;

import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.VanillaHunters;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The shared food chain between Primordia's wild life and vanilla's (vanilla bridges audit, idea 1). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class VanillaLifeGameTests {

    /** A wild starter body with a grazer's mouth: a plant-eater. */
    static CreatureEntity grazer(GameTestHelper helper, long id, BlockPos at) {
        CreatureEntity c = WildSpawnGameTests.wildOne(helper, "starter", id, at);
        var g = c.genome().orElseThrow();
        c.setGenome(g.withParts(g.parts().stream().map(p -> p.partId().equals("primordia:mouth_basic")
                ? new dev.primordia.core.genome.PartPlacement("primordia:mouth_grazer", p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape())
                : p).toList()));
        c.setHealth(c.getMaxHealth());
        return c;
    }

    /** A hungry wild meat-eater goes for a wild sheep, but never a named one, and never one on claimed land. */
    @GameTest(template = "floor", batch = "vanilla_life_prey")
    public static void huntersTakeFreeVanillaPrey(GameTestHelper helper) {
        WildSpawnGameTests.clearPreyForTests(helper);
        CreatureEntity hunter = WildSpawnGameTests.wildOne(helper, "hexapod", 6101, new BlockPos(1, 2, 1));
        hunter.setNoAi(true);
        FoodChains.starve(hunter);
        List<Sheep> flock = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Sheep s = helper.spawn(EntityType.SHEEP, new BlockPos(4 + i % 2, 2, 4 + i / 2));
            s.setNoAi(true);
            flock.add(s);
        }
        LivingEntity pick = FoodChains.pickPrey(hunter);
        helper.assertTrue(pick instanceof Sheep, "A wild sheep is prey, picked " + pick);
        for (Sheep s : flock) s.setCustomName(Component.literal("Woolly"));
        helper.assertTrue(FoodChains.pickPrey(hunter) == null, "Named sheep are somebody's and safe, picked " + FoodChains.pickPrey(hunter));
        for (Sheep s : flock) s.setCustomName(null);
        var server = helper.getLevel().getServer();
        Claimant owner = Claimant.player(UUID.randomUUID());
        var chunks = flock.stream().map(s -> Claims.chunk(helper.getLevel().dimension(), s.blockPosition())).distinct().toList();
        try {
            for (var c : chunks) Claims.claim(server, c, owner, 0, null);
            helper.assertTrue(FoodChains.pickPrey(hunter) == null, "Sheep on claimed land are safe, picked " + FoodChains.pickPrey(hunter));
        } finally {
            Claims.releaseAll(server, owner);
        }
        helper.succeed();
    }

    /** Vanilla wolves and foxes go for small wild plant-eaters only: never a meat-eater, a pet, or anything bigger. */
    @GameTest(template = "floor", batch = "vanilla_life_wolves")
    public static void wolvesHuntSmallGrazers(GameTestHelper helper) {
        WildSpawnGameTests.clearPreyForTests(helper);
        CreatureEntity grazer = grazer(helper, 6201, new BlockPos(4, 2, 4));
        CreatureEntity meatEater = WildSpawnGameTests.wildOne(helper, "hexapod", 6202, new BlockPos(6, 2, 6));
        CreatureEntity pet = grazer(helper, 6203, new BlockPos(2, 2, 6));
        pet.setTame(true, false);
        LivingEntity big = helper.spawn(EntityType.RAVAGER, new BlockPos(1, 2, 1));
        var wolf = helper.spawn(EntityType.WOLF, new BlockPos(1, 2, 4));
        for (var e : List.of(grazer, meatEater, pet)) e.setNoAi(true);
        ((net.minecraft.world.entity.Mob) big).setNoAi(true);
        wolf.setNoAi(true);
        helper.assertTrue(grazer.diet() == dev.primordia.core.progress.Diet.HERBIVORE, "The grazer eats only plants: " + grazer.diet());
        helper.assertTrue(VanillaHunters.prey(big, grazer), "A plant-eater no bigger than the hunter is prey");
        helper.assertFalse(VanillaHunters.prey(big, meatEater), "Never a meat-eater");
        helper.assertFalse(VanillaHunters.prey(big, pet), "Never a pet");
        helper.assertTrue(VanillaHunters.prey(wolf, grazer) == (grazer.getMaxHealth() <= wolf.getMaxHealth()),
                "Never anything bigger than the wolf: " + grazer.getMaxHealth() + " against " + wolf.getMaxHealth());
        helper.assertTrue(VanillaHunters.hunter(wolf), "A wild wolf's bite starts a herd's alarm");
        helper.succeed();
    }

    /** A grazing plant-eater crops a grass block to dirt, as a sheep does, but never on claimed land. */
    @GameTest(template = "floor", batch = "vanilla_life_graze")
    public static void grazersCropGrass(GameTestHelper helper) {
        WildSpawnGameTests.clearPreyForTests(helper);
        BlockPos ground = new BlockPos(4, 1, 4);
        helper.setBlock(ground, Blocks.GRASS_BLOCK);
        helper.setBlock(ground.above(), Blocks.AIR);
        CreatureEntity grazer = grazer(helper, 6301, ground.above());
        grazer.setNoAi(true);
        var server = helper.getLevel().getServer();
        Claimant owner = Claimant.player(UUID.randomUUID());
        try {
            Claims.claim(server, Claims.chunk(helper.getLevel().dimension(), helper.absolutePos(ground)), owner, 0, null);
            VanillaHunters.graze(grazer);
            helper.assertBlockPresent(Blocks.GRASS_BLOCK, ground);
        } finally {
            Claims.releaseAll(server, owner);
        }
        VanillaHunters.graze(grazer);
        helper.assertBlockPresent(Blocks.DIRT, ground);
        helper.succeed();
    }

    /** Breeding two goats teaches their horns, once; a human learns nothing by it, and a cow's calf teaches nothing. */
    @GameTest(template = "floor", batch = "vanilla_life_breeding")
    public static void breedingGentleMobsTeachesTheirPart(GameTestHelper helper) {
        String horns = "primordia:horns_goat";
        var human = TestPlayers.mock(helper);
        breed(helper, EntityType.GOAT, human);
        helper.assertTrue(!dev.primordia.neoforge.data.Evolution.get(human).unlockedParts().contains(horns), "A human learns no part from goats");
        var p = CreatureGameTests.playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        int before = dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size();
        breed(helper, EntityType.COW, p);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size() == before, "Breeding cows teaches nothing");
        breed(helper, EntityType.GOAT, p);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(horns), "Breeding two goats teaches Goat horns");
        int parts = dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size();
        breed(helper, EntityType.GOAT, p);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size() == parts, "A second time teaches nothing more");
        helper.succeed();
    }

    /** A sniffer drops an egg and has its own way to breed ({@code SnifferBreedMixin}); it teaches its snout all the same. */
    @GameTest(template = "floor", batch = "vanilla_life_sniffers")
    public static void breedingSniffersTeachesTheirSnout(GameTestHelper helper) {
        String snout = "primordia:mouth_snuffler";
        var human = TestPlayers.mock(helper);
        breed(helper, EntityType.SNIFFER, human);
        helper.assertTrue(!dev.primordia.neoforge.data.Evolution.get(human).unlockedParts().contains(snout), "A human learns no part from sniffers");
        var p = CreatureGameTests.playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        helper.assertTrue(!dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(snout), "Not known before");
        breed(helper, EntityType.SNIFFER, p);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(snout), "Breeding two sniffers teaches the snout");
        int parts = dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size();
        breed(helper, EntityType.SNIFFER, p);
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().size() == parts, "A second time teaches nothing more");
        helper.succeed();
    }

    /** Mending a hurt iron golem teaches its fists, and a whole one teaches nothing. */
    @GameTest(template = "floor", batch = "golem_mended")
    public static void mendingAGolemTeachesItsFists(GameTestHelper helper) {
        String fists = "primordia:golem_fists";
        var p = CreatureGameTests.playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        var golem = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(3, 2, 3));
        golem.setNoAi(true);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 2));
        p.interactOn(golem, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(!dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(fists), "A golem that is whole teaches nothing");
        golem.setHealth(20);
        p.interactOn(golem, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(golem.getHealth() > 20 && dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(fists), "Mending it teaches its fists");
        golem.discard();
        helper.succeed();
    }

    /** A Minecraft mob's part is earned from the mob: a creature that wears one teaches its other parts only, and loses it when it goes wild. */
    @GameTest(template = "floor", batch = "mob_parts_stay")
    public static void aMobsPartIsNotCopiedFromABody(GameTestHelper helper) {
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        String horns = "primordia:warden_horns", spikes = "primordia:spikes_back";
        var p = CreatureGameTests.playerNear(helper);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        for (String id : List.of(horns, spikes)) body = dev.primordia.core.genome.GenomeEdits.addPart(body, parts.get(id).orElseThrow());
        var c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.setGenome(body);
        c.befriendBy(p);
        var known = dev.primordia.neoforge.data.Evolution.get(p).unlockedParts();
        helper.assertTrue(c.isOwnedBy(p) && known.contains(spikes), "A friend teaches what it wears");
        helper.assertTrue(!known.contains(horns), "but not a Warden's horns");
        // Another player's species, beaten as a rival: it teaches the part that is its own, never the Warden's.
        var theirs = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        theirs = dev.primordia.core.genome.GenomeEdits.addPart(theirs, parts.get(horns).orElseThrow());
        dev.primordia.neoforge.species.SpeciesRegistry.get(helper.getLevel().getServer()).ensureWild(theirs, "Hornwalker");
        for (int i = 0; i < 6; i++) dev.primordia.neoforge.tribe.TribeUpgradeData.rivalSample(p, theirs.id());
        helper.assertTrue(!dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().contains(horns), "Nor does a beaten rival's species");
        c.dropMobParts();
        helper.assertTrue(c.genome().orElseThrow().parts().stream().noneMatch(x -> x.partId().equals(horns))
                && c.genome().orElseThrow().parts().stream().anyMatch(x -> x.partId().equals(spikes)), "Gone wild, it has lost the horns and only those");
        c.discard();
        helper.succeed();
    }

    private static void breed(GameTestHelper helper, EntityType<? extends net.minecraft.world.entity.animal.Animal> kind, net.minecraft.server.level.ServerPlayer by) {
        var a = helper.spawn(kind, new BlockPos(2, 2, 2));
        var b = helper.spawn(kind, new BlockPos(5, 2, 5));
        a.setNoAi(true);
        b.setNoAi(true);
        a.setInLove(by);
        b.setInLove(by);
        a.spawnChildFromBreeding(helper.getLevel(), b);
        a.discard();
        b.discard();
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class, new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(2, 2, 2))).inflate(3), net.minecraft.world.entity.AgeableMob::isBaby).forEach(net.minecraft.world.entity.Entity::discard);
    }
}
